package ru.tamada.app.vision

import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import kotlin.math.abs

/**
 * Thermal-friendly CameraX analyzer (~1 FPS).
 * Computes room lighting and motion/activity score directly on the Y-plane with almost zero CPU.
 * Extension hook: plug in MediaPipe Pose/Face + MobileFaceNet embeddings + periodic VLM snapshot here.
 */
class TableVisionAnalyzer(
    private val minIntervalMs: Long = 1000L,
    private val onMetrics: (luminance: Float, motionScore: Float, summary: String) -> Unit
) : ImageAnalysis.Analyzer {

    private var lastAnalyzedAtMs = 0L
    private var previousSample: ByteArray? = null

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

            // Downsample stride for ultra-low thermal footprint on tripod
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

            val lightDesc = when {
                avgLuma < 45f -> "полумрак (гирлянды/свечи)"
                avgLuma < 120f -> "уютный комнатный свет"
                else -> "яркое освещение"
            }
            val activityDesc = when {
                motion < 4f -> "за столом спокойно"
                motion < 12f -> "умеренное движение"
                else -> "активное оживление в кадре"
            }

            onMetrics(avgLuma, motion, "$activityDesc, $lightDesc")
        } finally {
            image.close()
        }
    }
}
