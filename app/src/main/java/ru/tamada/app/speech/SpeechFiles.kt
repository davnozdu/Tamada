package ru.tamada.app.speech

import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.zip.GZIPInputStream

/** Keeps the models on the phone: downloads with continuation, checks and unpacks them. */
internal class SpeechFiles(private val dir: File, private val baseUrl: String = TELEGRAM_MODELS) {

    fun path(file: SpeechFile) = File(dir, file.name)

    /** A file gets its final name only after the check, so its size is enough here. */
    fun isReady(files: List<SpeechFile>) = files.all { path(it).length() == it.bytes }

    fun delete(file: SpeechFile) {
        path(file).delete()
        packed(file).delete()
    }

    /** @param onProgress packed bytes on the phone so far, out of the sum for [files] */
    suspend fun download(files: List<SpeechFile>, onProgress: (Long) -> Unit) {
        dir.mkdirs()
        val (ready, missing) = files.partition { isReady(listOf(it)) }
        val needed = missing.sumOf { it.packedBytes - packed(it).length() + it.bytes } + SPARE_BYTES
        if (dir.usableSpace < needed) throw IOException("не хватает места: нужно ещё ${needed / 1_000_000} МБ")
        var done = ready.sumOf { it.packedBytes }
        missing.forEach { file ->
            fetch(file) { onProgress(done + it) }
            verify(file)
            unpack(file)
            done += file.packedBytes
        }
    }

    private fun packed(file: SpeechFile) = File(dir, file.name + ".gz")

    private suspend fun fetch(file: SpeechFile, onProgress: (Long) -> Unit) {
        val target = packed(file)
        if (target.length() > file.packedBytes) target.delete()
        var have = target.length()
        if (have == file.packedBytes) return
        val conn = URL("$baseUrl/${file.name}.gz").openConnection() as HttpURLConnection
        try {
            conn.connectTimeout = 15_000
            conn.readTimeout = 30_000
            // The file is gzip itself; the connection must not unpack it on the way.
            conn.setRequestProperty("Accept-Encoding", "identity")
            if (have > 0) conn.setRequestProperty("Range", "bytes=$have-")
            when (conn.responseCode) {
                206 -> Unit
                200 -> have = 0
                else -> throw IOException("сервер ответил ${conn.responseCode}")
            }
            FileOutputStream(target, have > 0).use { out ->
                conn.inputStream.forEachBlock { block, n ->
                    out.write(block, 0, n)
                    have += n
                    if (have > file.packedBytes) throw IOException("файл больше ожидаемого")
                    onProgress(have)
                }
            }
        } finally {
            conn.disconnect()
        }
        if (have != file.packedBytes) throw IOException("связь прервалась, нажмите «Скачать» ещё раз — продолжим с этого места")
    }

    private suspend fun verify(file: SpeechFile) {
        val digest = MessageDigest.getInstance("SHA-256")
        packed(file).inputStream().forEachBlock { block, n -> digest.update(block, 0, n) }
        if (digest.digest().joinToString("") { "%02x".format(it) } != file.sha256) {
            packed(file).delete()
            throw IOException("файл повреждён при загрузке, попробуйте ещё раз")
        }
    }

    private suspend fun unpack(file: SpeechFile) {
        val unpacked = File(dir, file.name + ".tmp")
        try {
            unpacked.outputStream().use { out ->
                GZIPInputStream(packed(file).inputStream()).forEachBlock { block, n -> out.write(block, 0, n) }
            }
            if (unpacked.length() != file.bytes || !unpacked.renameTo(path(file))) throw IOException("не удалось распаковать файл")
        } finally {
            unpacked.delete()
        }
        packed(file).delete()
    }

    private suspend inline fun InputStream.forEachBlock(action: (ByteArray, Int) -> Unit) = use { input ->
        val block = ByteArray(1 shl 16)
        while (true) {
            currentCoroutineContext().ensureActive()
            val n = input.read(block)
            if (n < 0) break
            action(block, n)
        }
    }

    private companion object {
        const val SPARE_BYTES = 100_000_000L

        /** Pinned to one revision: a newer model may need a newer library. */
        const val TELEGRAM_MODELS =
            "https://huggingface.co/TelegramMessenger/TinyASR/resolve/e536ec4abc61625b162a37275b9bdb6b23c1cc5d/models"
    }
}
