package ru.tamada.app.speech

import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/** Files of Whisper small (MIT, int8) for sherpa-onnx, pinned to one revision and checked after the download. */
internal class SpeechModel(private val dir: File, private val parts: List<Part> = WHISPER_SMALL) {
    data class Part(val name: String, val url: String, val bytes: Long, val sha256: String)

    val totalBytes = parts.sumOf { it.bytes }
    val encoder get() = File(dir, parts[0].name)
    val decoder get() = File(dir, parts[1].name)
    val tokens get() = File(dir, parts[2].name)

    /** A file gets its final name only after the check, so its size is enough here. */
    fun isReady() = parts.all { File(dir, it.name).length() == it.bytes }

    fun delete() {
        dir.deleteRecursively()
    }

    /** Continues where an interrupted download stopped. */
    suspend fun download(onProgress: (Long) -> Unit) {
        dir.mkdirs()
        val missing = parts.filter { File(dir, it.name).length() != it.bytes }
        val needed = missing.sumOf { it.bytes - partial(it).length() }
        if (dir.usableSpace < needed + SPARE_BYTES) {
            throw IOException("не хватает места: нужно ещё ${(needed + SPARE_BYTES) / MB} МБ")
        }
        var done = totalBytes - missing.sumOf { it.bytes }
        missing.forEach { part ->
            fetch(part) { onProgress(done + it) }
            verify(part)
            done += part.bytes
        }
    }

    private fun partial(part: Part) = File(dir, part.name + ".part")

    private suspend fun fetch(part: Part, onProgress: (Long) -> Unit) {
        val file = partial(part)
        if (file.length() > part.bytes) file.delete()
        var have = file.length()
        if (have == part.bytes) return
        val conn = URL(part.url).openConnection() as HttpURLConnection
        try {
            conn.connectTimeout = 15_000
            conn.readTimeout = 30_000
            if (have > 0) conn.setRequestProperty("Range", "bytes=$have-")
            when (conn.responseCode) {
                206 -> Unit
                200 -> have = 0
                else -> throw IOException("сервер ответил ${conn.responseCode}")
            }
            conn.inputStream.use { input ->
                FileOutputStream(file, have > 0).use { out ->
                    val buffer = ByteArray(1 shl 16)
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val n = input.read(buffer)
                        if (n < 0) break
                        out.write(buffer, 0, n)
                        have += n
                        if (have > part.bytes) throw IOException("файл больше ожидаемого")
                        onProgress(have)
                    }
                }
            }
        } finally {
            conn.disconnect()
        }
        if (have != part.bytes) throw IOException("связь прервалась, нажмите «Скачать» ещё раз — продолжим с этого места")
    }

    private suspend fun verify(part: Part) {
        val file = partial(part)
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(1 shl 16)
            while (true) {
                currentCoroutineContext().ensureActive()
                val n = input.read(buffer)
                if (n < 0) break
                digest.update(buffer, 0, n)
            }
        }
        if (digest.digest().joinToString("") { "%02x".format(it) } != part.sha256) {
            file.delete()
            throw IOException("файл повреждён при загрузке, попробуйте ещё раз")
        }
        if (!file.renameTo(File(dir, part.name))) throw IOException("не удалось сохранить файл")
    }

    companion object {
        const val MB = 1_000_000L
        private const val SPARE_BYTES = 200 * MB
        private const val BASE =
            "https://huggingface.co/csukuangfj/sherpa-onnx-whisper-small/resolve/8f3c18b358db4d1f2fc1eae49d75cd20989e4309"

        val WHISPER_SMALL = listOf(
            Part(
                "small-encoder.int8.onnx", "$BASE/small-encoder.int8.onnx", 112_442_483,
                "4cbe7b22fa9026b843b60a68640c747de05bafb1a11b57edc0e66c232d9f33a9"
            ),
            Part(
                "small-decoder.int8.onnx", "$BASE/small-decoder.int8.onnx", 262_226_114,
                "acad50b5c782696e91b55914cc5ab4f756f1532f76e22aa6fc615f39fb69a8ee"
            ),
            Part(
                "small-tokens.txt", "$BASE/small-tokens.txt", 816_730,
                "b34b360dbb493e781e479794586d661700670d65564001f23024971d1f2fa126"
            )
        )
    }
}
