package ru.tamada.app.vision

import android.graphics.Bitmap
import android.util.Base64
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import java.io.ByteArrayOutputStream
import kotlin.math.abs

/**
 * Thermal-friendly CameraX analyzer (~1 FPS for cheap luminance/motion metrics)
 * plus periodic 512px JPEG snapshot capture (e.g., every 10-30s) for multimodal
 * Vision LLMs (ChatGPT / Gemini) using detail="low" (~85 tokens/frame on OpenAI).
 */
class TableVisionAnalyzer(
    private val minIntervalMs: Long = 1000L,
    private val snapshotIntervalMsProvider: () -> Long = { 15_000L },
    private val onMetrics: (luminance: Float, motionScore: Float, summary: String) -> Unit,
    private val onSnapshotBase64: (String) -> Unit = {}
) : ImageAnalysis.Analyzer {

    private var lastAnalyzedAtMs = 0L
    private var lastSnapshotAtMs = 0L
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

            // Periodic low-res JPEG snapshot for multimodal Vision (ChatGPT / Gemini)
            val snapshotInterval = snapshotIntervalMsProvider().coerceAtLeast(5_000L)
            if (now - lastSnapshotAtMs >= snapshotInterval) {
                lastSnapshotAtMs = now
                val base64 = encodeCompactJpegBase64(image)
                if (base64 != null) {
                    onSnapshotBase64(base64)
                }
            }
        } finally {
            image.close()
        }
    }

    private fun encodeCompactJpegBase64(image: ImageProxy): String? {
        return runCatching {
            val bitmap = image.toBitmap()
            val maxSide = 512
            val scale = maxSide.toFloat() / maxOf(bitmap.width, bitmap.height).coerceAtLeast(1)
            val scaled = if (scale < 1f) {
                Bitmap.createScaledBitmap(
                    bitmap,
                    (bitmap.width * scale).toInt().coerceAtLeast(1),
                    (bitmap.height * scale).toInt().coerceAtLeast(1),
                    true
                )
            } else {
                bitmap
            }
            val out = ByteArrayOutputStream()
            scaled.compress(Bitmap.CompressFormat.JPEG, 70, out)
            if (scaled !== bitmap) scaled.recycle()
            bitmap.recycle()
            Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
        }.getOrNull()
    }
}
