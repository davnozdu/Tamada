package ru.tamada.app.speech

import java.io.File
import java.io.IOException

/** TinyASR by Telegram with one language pack loaded (about 110 MB of memory). One thread for all the calls. */
internal class NativeSpeech(model: File, vad: File) : AutoCloseable {
    private var handle = nativeOpen(model.absolutePath, vad.absolutePath)

    /**
     * Recognizes sound as it comes and returns everything that was said.
     * @param words the recognizer prefers these to others that sound alike
     * @param nextChunk 16 kHz mono sound in [-1, 1]; null when there is no more
     * @param onHeard the words so far, the latest of them may still change
     */
    inline fun listen(
        language: String,
        words: List<String>,
        end: EndOfSpeech,
        onHeard: (String) -> Unit,
        nextChunk: () -> FloatArray?
    ): String {
        start(language, words)
        val transcript = Transcript()
        var samples = 0L
        while (true) {
            val chunk = nextChunk() ?: break
            samples += chunk.size
            transcript.apply(push(chunk))
            onHeard(transcript.text)
            when (end.onHeard((samples * 1000 / RATE).toInt(), transcript.text, transcript.isSettled)) {
                EndOfSpeech.Verdict.LISTENING -> Unit
                EndOfSpeech.Verdict.FINISHED -> break
                EndOfSpeech.Verdict.NOBODY_SPOKE -> return ""
            }
        }
        transcript.apply(finish())
        return transcript.text
    }

    /** UTF-8 for the same reason as in [text]. */
    fun start(language: String, words: List<String>) =
        nativeStart(handle, language, words.joinToString(", ").toByteArray())

    fun push(pcm: FloatArray): String = text(nativePush(handle, pcm))

    fun finish(): String = text(nativeFinish(handle))

    override fun close() {
        if (handle != 0L) nativeClose(handle)
        handle = 0L
    }

    private fun text(utf8: ByteArray?) = utf8?.toString(Charsets.UTF_8) ?: throw IOException("не хватило памяти")

    companion object {
        const val RATE = 16_000

        init {
            System.loadLibrary("tamada_speech")
        }

        @JvmStatic
        private external fun nativeOpen(model: String, vad: String): Long

        @JvmStatic
        private external fun nativeStart(handle: Long, language: String, words: ByteArray)

        @JvmStatic
        private external fun nativePush(handle: Long, pcm: FloatArray): ByteArray?

        @JvmStatic
        private external fun nativeFinish(handle: Long): ByteArray?

        @JvmStatic
        private external fun nativeClose(handle: Long)
    }
}
