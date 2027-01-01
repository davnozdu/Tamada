package ru.tamada.app.speech

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Build
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.util.concurrent.Executors

/** Speech recognition inside Tamada: no internet, no Google app, and the sound never leaves the phone. */
class OnDeviceSpeech(context: Context) {
    data class Models(
        /** The library is built for 64-bit ARM only; other phones use their own dictation. */
        val isSupported: Boolean = false,
        val ready: Set<SpeechPack> = emptySet(),
        val downloading: SpeechPack? = null,
        val percent: Int = 0,
        val problem: String? = null
    )

    private val files = SpeechFiles(File(context.filesDir, "speech"))

    // The library wants one thread, and it moves that thread to the fast cores for good.
    private val thread = Executors.newSingleThreadExecutor { Thread(it, "speech") }
    private val onSpeechThread = thread.asCoroutineDispatcher()
    private var loaded: Pair<SpeechPack, NativeSpeech>? = null

    private val _models = MutableStateFlow(
        Models(isSupported = "arm64-v8a" in Build.SUPPORTED_ABIS, ready = readyPacks())
    )
    val models: StateFlow<Models> = _models.asStateFlow()

    @Volatile
    private var finishNow = false

    private fun readyPacks() = SpeechPack.entries.filter { files.isReady(it.files) }.toSet()

    suspend fun download(packs: List<SpeechPack>) = withContext(Dispatchers.IO) {
        try {
            packs.filter { it !in _models.value.ready }.forEach { pack ->
                _models.update { it.copy(downloading = pack, percent = 0, problem = null) }
                val total = pack.files.sumOf { it.packedBytes }
                files.download(pack.files) { done ->
                    _models.update { it.copy(percent = (done * 100 / total).toInt()) }
                }
                _models.update { it.copy(ready = readyPacks()) }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            _models.update { it.copy(problem = e.message ?: "нет связи") }
        } finally {
            _models.update { it.copy(downloading = null) }
        }
    }

    suspend fun delete(pack: SpeechPack) = withContext(onSpeechThread) {
        if (loaded?.first == pack) unload()
        files.delete(pack.file)
        val left = readyPacks()
        // A download in progress counts on the common file too.
        if (left.isEmpty() && _models.value.downloading == null) files.delete(SpeechFile.VAD)
        _models.update { it.copy(ready = left) }
    }

    /** Stops listening and takes what has been said so far. */
    fun finish() {
        finishNow = true
    }

    /** Gives the memory of the model back once the current recognition is over. */
    fun release() {
        thread.execute { unload() }
    }

    /** The object cannot be used afterwards. */
    fun close() {
        release()
        thread.shutdown()
    }

    private fun unload() {
        loaded?.second?.close()
        loaded = null
    }

    private fun model(pack: SpeechPack): NativeSpeech {
        loaded?.let { (ready, native) -> if (ready == pack) return native }
        unload()
        return NativeSpeech(files.path(pack.file), files.path(SpeechFile.VAD)).also { loaded = pack to it }
    }

    /**
     * Listens until the speaker has finished and returns what was said; empty when nobody spoke.
     * @param languageTag such as "cs-CZ"
     * @param long a story with pauses for thought instead of a short answer
     * @param onHeard the words so far, for the screen
     */
    suspend fun listen(languageTag: String, long: Boolean, onHeard: (String) -> Unit): String =
        withContext(onSpeechThread) {
            val pack = SpeechPack.of(languageTag) ?: throw IOException("язык $languageTag не поддерживается")
            finishNow = false
            val recorder = startRecorder()
            try {
                val chunk = ShortArray(NativeSpeech.RATE / 10)
                model(pack).listen(
                    language = languageTag.substringBefore('-').lowercase(),
                    end = if (long) EndOfSpeech.ofStory() else EndOfSpeech.ofAnswer(),
                    onHeard = onHeard
                ) {
                    currentCoroutineContext().ensureActive()
                    if (finishNow) null else recorder.nextChunk(chunk)
                }
            } finally {
                runCatching { recorder.stop() }
                recorder.release()
            }
        }

    @SuppressLint("MissingPermission")
    private fun startRecorder(): AudioRecord {
        // Three seconds of room: speech goes on while the model is being loaded.
        val recorder = AudioRecord(
            MediaRecorder.AudioSource.VOICE_RECOGNITION, NativeSpeech.RATE,
            AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, NativeSpeech.RATE * 2 * 3
        )
        if (recorder.state != AudioRecord.STATE_INITIALIZED) {
            recorder.release()
            throw IOException("нет доступа к микрофону")
        }
        recorder.startRecording()
        return recorder
    }

    private fun AudioRecord.nextChunk(chunk: ShortArray): FloatArray {
        var filled = 0
        while (filled < chunk.size) {
            val n = read(chunk, filled, chunk.size - filled)
            if (n <= 0) throw IOException("микрофон занят другим приложением")
            filled += n
        }
        return FloatArray(chunk.size) { chunk[it] / 32768f }
    }
}
