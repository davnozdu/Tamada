package ru.tamada.app.vision

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.os.Build
import android.os.SystemClock
import android.util.Log
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.core.Delegate
import com.google.mediapipe.tasks.vision.core.RunningMode
import com.google.mediapipe.tasks.vision.facedetector.FaceDetector
import com.google.mediapipe.tasks.vision.poselandmarker.PoseLandmarker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream

data class LocalVisionMetrics(
    val facesCount: Int = 0,
    val peopleCount: Int = 0,
    val raisedHandsCount: Int = 0,
    val faceMs: Float = 0f,
    val poseMs: Float = 0f,
    val delegateName: String = "INIT"
)

/**
 * On-device MediaPipe Vision engine (Face Detector + Multi-Person Pose Landmarker)
 * with automatic GPU -> CPU delegate fallback and built-in speed benchmark.
 */
class LocalNeuralVisionEngine(private val context: Context) {

    private var faceDetector: FaceDetector? = null
    private var poseLandmarker: PoseLandmarker? = null
    var activeDelegate: String = "NONE"
        private set

    fun initIfNeeded() {
        if (faceDetector != null && poseLandmarker != null) return
        // Try GPU delegate first for Snapdragon Adreno / OpenCL acceleration, fallback to CPU
        if (!tryInitWithDelegate(Delegate.GPU)) {
            tryInitWithDelegate(Delegate.CPU)
        }
    }

    private fun tryInitWithDelegate(delegate: Delegate): Boolean {
        return try {
            close()
            val faceOpts = FaceDetector.FaceDetectorOptions.builder()
                .setBaseOptions(
                    BaseOptions.builder()
                        .setModelAssetPath(FACE_MODEL)
                        .setDelegate(delegate)
                        .build()
                )
                .setRunningMode(RunningMode.IMAGE)
                .setMinDetectionConfidence(0.45f)
                .build()

            val poseOpts = PoseLandmarker.PoseLandmarkerOptions.builder()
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

            faceDetector = FaceDetector.createFromOptions(context, faceOpts)
            poseLandmarker = PoseLandmarker.createFromOptions(context, poseOpts)
            activeDelegate = delegate.name
            Log.i(TAG, "MediaPipe Vision initialized on delegate=${delegate.name}")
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
        if (fd == null || pl == null) {
            return LocalVisionMetrics(delegateName = "UNAVAILABLE")
        }

        val mpImage = BitmapImageBuilder(bitmap).build()

        val t0 = SystemClock.elapsedRealtimeNanos()
        val faceRes = runCatching { fd.detect(mpImage) }.getOrNull()
        val t1 = SystemClock.elapsedRealtimeNanos()
        val poseRes = runCatching { pl.detect(mpImage) }.getOrNull()
        val t2 = SystemClock.elapsedRealtimeNanos()

        val faces = faceRes?.detections()?.size ?: 0
        val poses = poseRes?.landmarks() ?: emptyList()
        var raisedHands = 0
        for (landmarks in poses) {
            if (landmarks.size > 16) {
                val noseY = landmarks[0].y()
                val leftWristY = landmarks[15].y()
                val rightWristY = landmarks[16].y()
                // In image coordinates, smaller Y is higher (hand/glass raised near or above face)
                if (leftWristY < noseY + 0.08f || rightWristY < noseY + 0.08f) {
                    raisedHands++
                }
            }
        }

        return LocalVisionMetrics(
            facesCount = faces,
            peopleCount = maxOf(faces, poses.size),
            raisedHandsCount = raisedHands,
            faceMs = (t1 - t0) / 1_000_000f,
            poseMs = (t2 - t1) / 1_000_000f,
            delegateName = activeDelegate
        )
    }

    fun close() {
        runCatching { faceDetector?.close() }
        runCatching { poseLandmarker?.close() }
        faceDetector = null
        poseLandmarker = null
    }

    companion object {
        private const val TAG = "LocalNeuralVision"
        private const val FACE_MODEL = "models/blaze_face_short_range.tflite"
        private const val POSE_MODEL = "models/pose_landmarker_lite.task"

        /**
         * Benchmarks both CPU and GPU delegates on a synthetic 512x512 frame (15 runs each)
         * plus JPEG compression timing for Vision API snapshots.
         */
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

            // JPEG 512px encode timing
            val j0 = SystemClock.elapsedRealtimeNanos()
            val out = ByteArrayOutputStream()
            repeat(10) {
                out.reset()
                bmp.compress(Bitmap.CompressFormat.JPEG, 70, out)
            }
            val jpegMs = (SystemClock.elapsedRealtimeNanos() - j0) / 10_000_000f
            sb.appendLine("🖼 JPEG 512px: ${"%.1f".format(jpegMs)} мс (${out.size() / 1024} КБ)")

            for (delegate in listOf(Delegate.CPU, Delegate.GPU)) {
                val res = benchmarkDelegate(context, bmp, delegate)
                sb.appendLine(res)
            }

            bmp.recycle()
            sb.toString().trim()
        }

        private fun benchmarkDelegate(context: Context, bmp: Bitmap, delegate: Delegate): String {
            var fd: FaceDetector? = null
            var pl: PoseLandmarker? = null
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

                val mpImg = BitmapImageBuilder(bmp).build()
                // Warmup 3 runs
                repeat(3) {
                    fd.detect(mpImg)
                    pl.detect(mpImg)
                }

                val runs = 15
                val f0 = SystemClock.elapsedRealtimeNanos()
                repeat(runs) { fd.detect(mpImg) }
                val faceMs = (SystemClock.elapsedRealtimeNanos() - f0) / (runs * 1_000_000f)

                val p0 = SystemClock.elapsedRealtimeNanos()
                repeat(runs) { pl.detect(mpImg) }
                val poseMs = (SystemClock.elapsedRealtimeNanos() - p0) / (runs * 1_000_000f)

                val totalMs = faceMs + poseMs
                val fps = if (totalMs > 0f) 1000f / totalMs else 0f
                "⚡ ${delegate.name}: Face ${"%.1f".format(faceMs)}мс + Pose ${"%.1f".format(poseMs)}мс = ${"%.1f".format(totalMs)}мс (${"%.1f".format(fps)} FPS)"
            } catch (e: Exception) {
                "⚠️ ${delegate.name}: недоступен (${e.message?.take(60)})"
            } finally {
                runCatching { fd?.close() }
                runCatching { pl?.close() }
            }
        }
    }
}
