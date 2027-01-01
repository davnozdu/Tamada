package ru.tamada.app.audio

import java.io.File
import java.io.IOException
import java.io.InputStream

/** Recordings lent by Skaz. How long the speech waits for a sound is kept in the name of its file. */
class LentSounds(private val dir: File) {

    class Recording(val file: File, val leadMs: Long)

    fun find(sfxId: String): Recording? = dir.listFiles().orEmpty().firstNotNullOfOrNull { file ->
        val (id, lead) = NAME.matchEntire(file.name)?.destructured ?: return@firstNotNullOfOrNull null
        if (id == sfxId) Recording(file, lead.toLong()) else null
    }

    fun has(sfxId: String) = find(sfxId) != null

    fun keep(sfxId: String, leadMs: Long, sound: InputStream) {
        if (!dir.isDirectory && !dir.mkdirs()) throw IOException("no folder for sounds")
        val part = File(dir, "$sfxId.part")
        try {
            part.outputStream().use { sound.copyTo(it) }
            if (part.length() < SHORTEST_BYTES) throw IOException("$sfxId is empty")
            find(sfxId)?.file?.delete()
            if (!part.renameTo(File(dir, "$sfxId@${leadMs.coerceIn(0L, LONGEST_LEAD_MS)}.wav"))) throw IOException("$sfxId was not kept")
        } finally {
            part.delete()
        }
    }

    private companion object {
        val NAME = Regex("([a-z_]+)@(\\d+)\\.wav")
        const val SHORTEST_BYTES = 1_000L
        const val LONGEST_LEAD_MS = 3_000L
    }
}
