package ru.tamada.app.vision

import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Base64
import ru.tamada.app.audio.RoomSoundMeter
import java.io.File

data class CapturedMoment(
    val file: File,
    val timestampMs: Long,
    val caption: String
)

/**
 * Silent auto-photographer: saves lively moments (people/faces + cheers/laughter dB peaks)
 * without flash both to app storage (for Telegram album sharing) AND directly into the
 * Android system Gallery (Pictures/Tamada/) via MediaStore (zero extra permissions on Android 10+).
 */
class AutoPhotographer(private val context: Context) {

    private val rootDir = File(context.filesDir, "party_photos").apply { mkdirs() }
    private var lastAutoCaptureMs: Long = 0L

    fun shouldAutoCapture(
        enabled: Boolean,
        peopleCount: Int,
        roomEnergyDb: Float,
        nowMs: Long = System.currentTimeMillis()
    ): Boolean {
        if (!enabled) return false
        if (peopleCount < 1) return false
        // Lively chatter / laughter / toast peak + 3-minute cooldown so we don't spam photos
        if (roomEnergyDb < RoomSoundMeter.LIVELY_DB) return false
        return (nowMs - lastAutoCaptureMs) >= 180_000L
    }

    fun saveSnapshotBase64(
        eventId: String,
        base64Jpeg: String,
        caption: String,
        isAuto: Boolean = true
    ): File? {
        return runCatching {
            val bytes = Base64.decode(base64Jpeg, Base64.DEFAULT)
            if (bytes.isEmpty()) return@runCatching null
            val safeEvent = eventId.replace(Regex("[^a-zA-Z0-9_-]"), "_").ifBlank { "default" }
            val dir = File(rootDir, safeEvent).apply { mkdirs() }
            val ts = System.currentTimeMillis()
            val fileName = "tamada_moment_${ts}.jpg"
            val file = File(dir, fileName)
            file.writeBytes(bytes)
            if (isAuto) lastAutoCaptureMs = ts

            // Also save directly to Android Gallery (Pictures/Tamada/) so moments appear in Photos!
            saveToSystemGallery(bytes, fileName)
            file
        }.getOrNull()
    }

    private fun saveToSystemGallery(jpegBytes: ByteArray, displayName: String) {
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Images.Media.DISPLAY_NAME, displayName)
                    put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                    put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/Tamada")
                    put(MediaStore.Images.Media.IS_PENDING, 1)
                }
                val resolver = context.contentResolver
                val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return
                resolver.openOutputStream(uri)?.use { out ->
                    out.write(jpegBytes)
                    out.flush()
                }
                values.clear()
                values.put(MediaStore.Images.Media.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
            }
        }
    }

    fun listPhotos(eventId: String): List<File> {
        val safeEvent = eventId.replace(Regex("[^a-zA-Z0-9_-]"), "_").ifBlank { "default" }
        val dir = File(rootDir, safeEvent)
        if (!dir.exists()) return emptyList()
        return dir.listFiles()
            ?.filter { it.isFile && it.name.endsWith(".jpg") }
            ?.sortedBy { it.lastModified() }
            .orEmpty()
    }

    fun clearPhotos(eventId: String) {
        listPhotos(eventId).forEach { runCatching { it.delete() } }
    }
}
