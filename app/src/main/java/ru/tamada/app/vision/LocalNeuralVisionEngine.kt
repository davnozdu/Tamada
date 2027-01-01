package ru.tamada.app.vision

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.os.Build
import android.os.SystemClock
import android.util.Log
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.core.Delegate
import com.google.mediapipe.tasks.vision.core.RunningMode
import com.google.mediapipe.tasks.vision.facedetector.FaceDetector
import com.google.mediapipe.tasks.vision.objectdetector.ObjectDetector
import com.google.mediapipe.tasks.vision.poselandmarker.PoseLandmarker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream

data class LocalVisionMetrics(
    val facesCount: Int = 0,
    val peopleCount: Int = 0,
    val raisedHandsCount: Int = 0,
    val detectedObjects: Map<String, Int> = emptyMap(),
    val bottlesCount: Int = 0,
    val glassesCount: Int = 0,
    val phonesCount: Int = 0,
    val faceMs: Float = 0f,
    val poseMs: Float = 0f,
    val objectMs: Float = 0f,
    val delegateName: String = "INIT"
) {
    val totalMs: Float get() = faceMs + poseMs + objectMs

    fun objectsSummaryRu(): String {
        if (detectedObjects.isEmpty()) return "предметы не распознаны"
        return detectedObjects.entries
            .sortedByDescending { it.value }
            .take(5)
            .joinToString(", ") { (name, count) -> if (count > 1) "$name ×$count" else name }
    }
}

/**
 * On-device MediaPipe Vision engine:
 * 1) FaceDetector (blaze_face_short_range.tflite)
 * 2) Multi-Person PoseLandmarker (pose_landmarker_lite.task)
 * 3) ObjectDetector (efficientdet_lite0.tflite INT8 — bottles, glasses, cups, phones, food, people)
 * Automatically prefers GPU delegate with graceful CPU fallback.
 */
class LocalNeuralVisionEngine(private val context: Context) {

    private var faceDetector: FaceDetector? = null
    private var poseLandmarker: PoseLandmarker? = null
    private var objectDetector: ObjectDetector? = null
    var activeDelegate: String = "NONE"
        private set

    fun initIfNeeded() {
        if (faceDetector != null && poseLandmarker != null && objectDetector != null) return
        if (!tryInitWithDelegate(Delegate.GPU)) {
            tryInitWithDelegate(Delegate.CPU)
        }
    }

    private fun tryInitWithDelegate(delegate: Delegate): Boolean {
        return try {
            close()
            faceDetector = FaceDetector.createFromOptions(
                context,
                FaceDetector.FaceDetectorOptions.builder()
                    .setBaseOptions(
                        BaseOptions.builder()
                            .setModelAssetPath(FACE_MODEL)
                            .setDelegate(delegate)
                            .build()
                    )
                    .setRunningMode(RunningMode.IMAGE)
                    .setMinDetectionConfidence(0.45f)
                    .build()
            )

            poseLandmarker = PoseLandmarker.createFromOptions(
                context,
                PoseLandmarker.PoseLandmarkerOptions.builder()
                    .setBaseOptions(
                        BaseOptions.builder()
                            .setModelAssetPath(POSE_MODEL)
                            .setDelegate(delegate)
                            .build()
                    )
                    .setRunningMode(RunningMode.IMAGE)
                    .setNumPoses(6)
                    .setMinPoseDetectionConfidence(0.45f)
                    .build()
            )

            // EfficientDet-Lite0 is INT8; run on requested delegate (fallback to CPU if GPU rejects INT8)
            objectDetector = runCatching {
                createObjectDetector(context, delegate)
            }.getOrElse {
                createObjectDetector(context, Delegate.CPU)
            }

            activeDelegate = delegate.name
            Log.i(TAG, "MediaPipe Vision (Face + Pose + Objects) initialized on delegate=${delegate.name}")
            true
        } catch (e: Exception) {
            Log.w(TAG, "Failed to init MediaPipe on ${delegate.name}: ${e.message}")
            close()
            false
        }
    }

    fun analyzeBitmap(bitmap: Bitmap): LocalVisionMetrics {
        initIfNeeded()
        val fd = faceDetector
        val pl = poseLandmarker
        val od = objectDetector
        if (fd == null || pl == null || od == null) {
            return LocalVisionMetrics(delegateName = "UNAVAILABLE")
        }

        val mpImage = BitmapImageBuilder(bitmap).build()

        val t0 = SystemClock.elapsedRealtimeNanos()
        val objRes = runCatching { od.detect(mpImage) }.getOrNull()
        val t1 = SystemClock.elapsedRealtimeNanos()
        val people = objRes?.detections().orEmpty()
            .filter { it.categories().firstOrNull()?.categoryName().equals("person", ignoreCase = true) }
            .map { it.boundingBox().toPixelBox() }
        val faces = countFaces(fd, bitmap, people)
        val t2 = SystemClock.elapsedRealtimeNanos()
        val poseRes = runCatching { pl.detect(mpImage) }.getOrNull()
        val t3 = SystemClock.elapsedRealtimeNanos()

        val poses = poseRes?.landmarks() ?: emptyList()
        var raisedHands = 0
        for (landmarks in poses) {
            if (landmarks.size > 16) {
                // 0 is the nose; 11/12 are the shoulders and 15/16 the wrists, left and right.
                val raised = listOf(11 to 15, 12 to 16).any { (shoulder, wrist) ->
                    landmarks[wrist].visibility().orElse(0f) > 0.5f &&
                        FaceSearch.isHandRaised(landmarks[0].y(), landmarks[shoulder].y(), landmarks[wrist].y())
                }
                if (raised) {
                    raisedHands++
                }
            }
        }

        val objCounts = linkedMapOf<String, Int>()
        var personObjCount = 0
        var bottles = 0
        var glasses = 0
        var phones = 0

        objRes?.detections()?.forEach { det ->
            val rawLabel = det.categories().firstOrNull()?.categoryName()?.lowercase().orEmpty()
            if (rawLabel.isBlank()) return@forEach
            when (rawLabel) {
                "person" -> personObjCount++
                "bottle" -> bottles++
                "wine glass", "cup" -> glasses++
                "cell phone" -> phones++
            }
            val ruLabel = translateCocoLabel(rawLabel)
            objCounts[ruLabel] = (objCounts[ruLabel] ?: 0) + 1
        }

        return LocalVisionMetrics(
            facesCount = faces,
            peopleCount = maxOf(faces, poses.size, personObjCount),
            raisedHandsCount = raisedHands,
            detectedObjects = objCounts,
            bottlesCount = bottles,
            glassesCount = glasses,
            phonesCount = phones,
            faceMs = (t2 - t1) / 1_000_000f,
            poseMs = (t3 - t2) / 1_000_000f,
            objectMs = (t1 - t0) / 1_000_000f,
            delegateName = activeDelegate
        )
    }

    private fun countFaces(detector: FaceDetector, bitmap: Bitmap, people: List<PixelBox>): Int {
        // A face right in front of the phone leaves no body in the frame for the object detector to find.
        val areas = people.mapNotNull { FaceSearch.headArea(it, bitmap.width, bitmap.height) }
            .ifEmpty { listOf(PixelBox(0, 0, bitmap.width, bitmap.height)) }
        val found = areas.flatMap { area ->
            runCatching {
                val crop = Bitmap.createBitmap(bitmap, area.left, area.top, area.width, area.height)
                val faces = detector.detect(BitmapImageBuilder(crop).build()).detections().map {
                    val box = it.boundingBox().toPixelBox()
                    box.copy(left = box.left + area.left, top = box.top + area.top)
                }
                if (crop !== bitmap) crop.recycle()
                if (people.isEmpty()) faces else faces.take(1)
            }.getOrDefault(emptyList())
        }
        return FaceSearch.countDistinct(found)
    }

    private fun RectF.toPixelBox() = PixelBox(left.toInt(), top.toInt(), width().toInt(), height().toInt())

    fun close() {
        runCatching { faceDetector?.close() }
        runCatching { poseLandmarker?.close() }
        runCatching { objectDetector?.close() }
        faceDetector = null
        poseLandmarker = null
        objectDetector = null
    }

    companion object {
        private const val TAG = "LocalNeuralVision"
        private const val FACE_MODEL = "models/blaze_face_short_range.tflite"
        private const val POSE_MODEL = "models/pose_landmarker_lite.task"
        private const val OBJECT_MODEL = "models/efficientdet_lite0.tflite"

        private fun createObjectDetector(context: Context, delegate: Delegate): ObjectDetector {
            return ObjectDetector.createFromOptions(
                context,
                ObjectDetector.ObjectDetectorOptions.builder()
                    .setBaseOptions(
                        BaseOptions.builder()
                            .setModelAssetPath(OBJECT_MODEL)
                            .setDelegate(delegate)
                            .build()
                    )
                    .setRunningMode(RunningMode.IMAGE)
                    .setMaxResults(25)
                    .setScoreThreshold(0.35f)
                    .build()
            )
        }

        private fun translateCocoLabel(label: String): String = when (label) {
            "person" -> "человек"
            "bottle" -> "бутылка"
            "wine glass" -> "бокал"
            "cup" -> "кружка/стакан"
            "bowl" -> "тарелка/салатник"
            "fork" -> "вилка"
            "knife" -> "нож"
            "spoon" -> "ложка"
            "dining table" -> "стол"
            "chair" -> "стул"
            "couch" -> "диван"
            "cell phone" -> "телефон"
            "cake" -> "торт"
            "pizza" -> "пицца"
            "apple", "orange", "banana" -> "фрукты"
            "tv" -> "экран/ТВ"
            "laptop" -> "ноутбук"
            "potted plant" -> "растение/ёлка"
            else -> label
        }

        suspend fun runBenchmark(context: Context): String = withContext(Dispatchers.Default) {
            val bmp = Bitmap.createBitmap(512, 512, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bmp)
            canvas.drawColor(Color.rgb(32, 38, 46))
            val paint = Paint().apply { color = Color.rgb(220, 185, 150) }
            canvas.drawCircle(256f, 190f, 60f, paint)
            canvas.drawRect(196f, 250f, 316f, 440f, paint)

            val soc = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) Build.SOC_MODEL else Build.HARDWARE
            val sb = StringBuilder()
            sb.appendLine("📱 Чип: $soc | Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")

            val j0 = SystemClock.elapsedRealtimeNanos()
            val out = ByteArrayOutputStream()
            repeat(10) {
                out.reset()
                bmp.compress(Bitmap.CompressFormat.JPEG, 70, out)
            }
            val jpegMs = (SystemClock.elapsedRealtimeNanos() - j0) / 10_000_000f
            sb.appendLine("🖼 JPEG 512px: ${"%.1f".format(jpegMs)} мс (${out.size() / 1024} КБ)")

            for (delegate in listOf(Delegate.CPU, Delegate.GPU)) {
                sb.appendLine(benchmarkDelegate(context, bmp, delegate))
            }

            bmp.recycle()
            sb.toString().trim()
        }

        private fun benchmarkDelegate(context: Context, bmp: Bitmap, delegate: Delegate): String {
            var fd: FaceDetector? = null
            var pl: PoseLandmarker? = null
            var od: ObjectDetector? = null
            return try {
                fd = FaceDetector.createFromOptions(
                    context,
                    FaceDetector.FaceDetectorOptions.builder()
                        .setBaseOptions(
                            BaseOptions.builder()
                                .setModelAssetPath(FACE_MODEL)
                                .setDelegate(delegate)
                                .build()
                        )
                        .setRunningMode(RunningMode.IMAGE)
                        .build()
                )
                pl = PoseLandmarker.createFromOptions(
                    context,
                    PoseLandmarker.PoseLandmarkerOptions.builder()
                        .setBaseOptions(
                            BaseOptions.builder()
                                .setModelAssetPath(POSE_MODEL)
                                .setDelegate(delegate)
                                .build()
                        )
                        .setRunningMode(RunningMode.IMAGE)
                        .setNumPoses(6)
                        .build()
                )
                od = createObjectDetector(context, delegate)

                val mpImg = BitmapImageBuilder(bmp).build()
                repeat(3) {
                    fd.detect(mpImg)
                    pl.detect(mpImg)
                    od.detect(mpImg)
                }

                val runs = 12
                val f0 = SystemClock.elapsedRealtimeNanos()
                repeat(runs) { fd.detect(mpImg) }
                val faceMs = (SystemClock.elapsedRealtimeNanos() - f0) / (runs * 1_000_000f)

                val p0 = SystemClock.elapsedRealtimeNanos()
                repeat(runs) { pl.detect(mpImg) }
                val poseMs = (SystemClock.elapsedRealtimeNanos() - p0) / (runs * 1_000_000f)

                val o0 = SystemClock.elapsedRealtimeNanos()
                repeat(runs) { od.detect(mpImg) }
                val objMs = (SystemClock.elapsedRealtimeNanos() - o0) / (runs * 1_000_000f)

                val totalMs = faceMs + poseMs + objMs
                val fps = if (totalMs > 0f) 1000f / totalMs else 0f
                "⚡ ${delegate.name}: Face ${"%.1f".format(faceMs)} + Pose ${"%.1f".format(poseMs)} + Obj ${"%.1f".format(objMs)} = ${"%.1f".format(totalMs)}мс (${"%.1f".format(fps)} FPS)"
            } catch (e: Exception) {
                "⚠️ ${delegate.name}: недоступен (${e.message?.take(60)})"
            } finally {
                runCatching { fd?.close() }
                runCatching { pl?.close() }
                runCatching { od?.close() }
            }
        }
    }
}
