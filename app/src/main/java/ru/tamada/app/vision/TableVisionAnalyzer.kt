package ru.tamada.app.vision

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Matrix
import android.util.Base64
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import java.io.ByteArrayOutputStream
import kotlin.math.abs

/**
 * Thermal-friendly CameraX analyzer (~1 FPS):
 * 1) Computes cheap luminance/motion metrics on Y-plane.
 * 2) Runs local MediaPipe FaceDetector + PoseLandmarker (people count, raised hands/glasses, ms timing).
 * 3) Periodically emits a 512px JPEG Base64 snapshot for multimodal Vision LLMs (ChatGPT / Gemini).
 */
class TableVisionAnalyzer(
    context: Context,
    private val minIntervalMs: Long = 1000L,
    private val snapshotIntervalMsProvider: () -> Long = { 15_000L },
    private val onMetrics: (
        luminance: Float,
        motionScore: Float,
        localVision: LocalVisionMetrics,
        summary: String
    ) -> Unit,
    private val onSnapshotBase64: (String) -> Unit = {}
) : ImageAnalysis.Analyzer {

    private val neuralEngine = LocalNeuralVisionEngine(context.applicationContext)
    private var lastAnalyzedAtMs = 0L
    private var lastSnapshotAtMs = 0L
    private var previousSample: ByteArray? = null

    fun close() {
        neuralEngine.close()
    }

    override fun analyze(image: ImageProxy) {
        val now = System.currentTimeMillis()
        if (now - lastAnalyzedAtMs < minIntervalMs) {
            image.close()
            return
        }
        lastAnalyzedAtMs = now

        try {
            val yPlane = image.planes[0].buffer
            val totalBytes = yPlane.remaining()
            if (totalBytes <= 0) return

            val step = (totalBytes / 512).coerceAtLeast(1)
            val sampleSize = totalBytes / step
            val currentSample = ByteArray(sampleSize)

            var lumaSum = 0L
            var idx = 0
            var pos = 0
            while (pos < totalBytes && idx < sampleSize) {
                val b = yPlane.get(pos)
                currentSample[idx] = b
                lumaSum += (b.toInt() and 0xFF)
                pos += step
                idx++
            }

            val avgLuma = if (idx > 0) lumaSum.toFloat() / idx else 0f
            val prev = previousSample
            var motion = 0f
            if (prev != null && prev.size == currentSample.size) {
                var diffSum = 0L
                for (i in currentSample.indices) {
                    diffSum += abs((currentSample[i].toInt() and 0xFF) - (prev[i].toInt() and 0xFF))
                }
                motion = (diffSum.toFloat() / currentSample.size).coerceIn(0f, 100f)
            }
            previousSample = currentSample

            // Convert once to compact 512px bitmap for both MediaPipe and optional Cloud Vision JPEG
            val scaledBitmap = toCompactBitmap(image, maxSide = 512)
            val visionMetrics = if (scaledBitmap != null) {
                neuralEngine.analyzeBitmap(scaledBitmap)
            } else {
                LocalVisionMetrics()
            }

            val lightDesc = when {
                avgLuma < 45f -> "полумрак"
                avgLuma < 120f -> "комнатный свет"
                else -> "ярко"
            }
            val peopleDesc = when {
                visionMetrics.peopleCount == 0 -> "в кадре никого нет"
                visionMetrics.raisedHandsCount > 0 -> "людей: ${visionMetrics.peopleCount}, подняты руки/бокалы: ${visionMetrics.raisedHandsCount}"
                else -> "людей: ${visionMetrics.peopleCount} (лиц: ${visionMetrics.facesCount})"
            }
            val objDesc = if (visionMetrics.detectedObjects.isNotEmpty()) {
                " • стол: ${visionMetrics.objectsSummaryRu()}"
            } else {
                ""
            }
            val timingDesc = "${visionMetrics.delegateName} ${"%.0f".format(visionMetrics.totalMs)}мс"

            onMetrics(avgLuma, motion, visionMetrics, "$peopleDesc$objDesc • $lightDesc • $timingDesc")

            val snapshotInterval = snapshotIntervalMsProvider().coerceAtLeast(5_000L)
            if (scaledBitmap != null && now - lastSnapshotAtMs >= snapshotInterval) {
                lastSnapshotAtMs = now
                val base64 = encodeJpegBase64(scaledBitmap)
                if (base64 != null) {
                    onSnapshotBase64(base64)
                }
            }
            scaledBitmap?.recycle()
        } finally {
            image.close()
        }
    }

    private fun toCompactBitmap(image: ImageProxy, maxSide: Int): Bitmap? {
        return runCatching {
            val bitmap = image.toBitmap()
            val scale = (maxSide.toFloat() / maxOf(bitmap.width, bitmap.height).coerceAtLeast(1)).coerceAtMost(1f)
            val rotation = image.imageInfo.rotationDegrees
            if (scale == 1f && rotation == 0) return@runCatching bitmap
            // The sensor is mounted sideways: without the turn faces, raised hands and photos all lie on their side.
            val upright = Matrix().apply {
                postScale(scale, scale)
                postRotate(rotation.toFloat())
            }
            Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, upright, true)
                .also { if (it !== bitmap) bitmap.recycle() }
        }.getOrNull()
    }

    private fun encodeJpegBase64(bitmap: Bitmap): String? {
        return runCatching {
            val out = ByteArrayOutputStream()
            bitmap.compress(Bitmap.CompressFormat.JPEG, 70, out)
            Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
        }.getOrNull()
    }
}
