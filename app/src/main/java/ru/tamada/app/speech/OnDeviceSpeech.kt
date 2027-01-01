package ru.tamada.app.speech

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Build
import com.k2fsa.sherpa.onnx.SileroVadModelConfig
import com.k2fsa.sherpa.onnx.Vad
import com.k2fsa.sherpa.onnx.VadModelConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

/** Speech recognition inside Tamada: no internet, no Google app, and the sound never leaves the phone. */
class OnDeviceSpeech(private val context: Context) {
    sealed interface State {
        /** The library is packed for 64-bit ARM only; on others the phone's own dictation is used. */
        data object Unsupported : State
        data class Absent(val problem: String? = null) : State
        data class Downloading(val percent: Int) : State
        data object Ready : State
    }

    enum class Phase { LISTENING, RECOGNIZING }

    private val model = SpeechModel(File(context.filesDir, "speech_model"))
    private val whisper = WhisperEngine(model)

    private val _state = MutableStateFlow(
        when {
            "arm64-v8a" !in Build.SUPPORTED_ABIS -> State.Unsupported
            model.isReady() -> State.Ready
            else -> State.Absent()
        }
    )
    val state: StateFlow<State> = _state.asStateFlow()

    val downloadMegabytes: Long get() = model.totalBytes / SpeechModel.MB

    @Volatile
    private var finishNow = false

    suspend fun download() = withContext(Dispatchers.IO) {
        if (_state.value !is State.Absent) return@withContext
        _state.value = State.Downloading(0)
        try {
            model.download { done -> _state.value = State.Downloading((done * 100 / model.totalBytes).toInt()) }
            _state.value = State.Ready
        } catch (e: CancellationException) {
            _state.value = State.Absent("Загрузка остановлена, продолжится с этого места")
            throw e
        } catch (e: Exception) {
            _state.value = State.Absent(e.message ?: "нет связи")
        }
    }

    suspend fun delete() = withContext(Dispatchers.IO) {
        whisper.release()
        model.delete()
        if (_state.value != State.Unsupported) _state.value = State.Absent()
    }

    /** Stops listening and recognizes what has been said so far. */
    fun finish() {
        finishNow = true
    }

    fun release() = whisper.release()

    /**
     * Listens until the speaker pauses and returns what was said; empty when nobody spoke.
     * @param languageTag such as "cs-CZ"
     * @param long a story with pauses for thought instead of a short answer
     */
    suspend fun listen(languageTag: String, long: Boolean, onPhase: (Phase) -> Unit): String =
        withContext(Dispatchers.IO) {
            finishNow = false
            onPhase(Phase.LISTENING)
            val samples = record(if (long) EndOfSpeech(2_500, 28_000) else EndOfSpeech(900, 8_000))
            if (samples.isEmpty()) return@withContext ""
            onPhase(Phase.RECOGNIZING)
            whisper.recognize(samples, languageTag.substringBefore('-'))
        }

    @SuppressLint("MissingPermission")
    private suspend fun record(end: EndOfSpeech): FloatArray {
        val minBuffer = AudioRecord.getMinBufferSize(
            EndOfSpeech.RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT
        )
        val recorder = AudioRecord(
            MediaRecorder.AudioSource.VOICE_RECOGNITION, EndOfSpeech.RATE,
            AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, maxOf(minBuffer, EndOfSpeech.RATE)
        )
        var vad: Vad? = null
        try {
            if (recorder.state != AudioRecord.STATE_INITIALIZED) throw IOException("нет доступа к микрофону")
            vad = Vad(
                context.assets,
                VadModelConfig(sileroVadModelConfig = SileroVadModelConfig(model = "silero_vad.onnx"))
            )
            recorder.startRecording()
            val heard = ArrayList<FloatArray>()
            val chunk = ShortArray(EndOfSpeech.WINDOW)
            while (!finishNow) {
                currentCoroutineContext().ensureActive()
                var filled = 0
                while (filled < chunk.size) {
                    val n = recorder.read(chunk, filled, chunk.size - filled)
                    if (n <= 0) throw IOException("микрофон занят другим приложением")
                    filled += n
                }
                val window = FloatArray(chunk.size) { chunk[it] / 32768f }
                heard += window
                when (end.onWindow(vad.compute(window))) {
                    EndOfSpeech.Verdict.LISTENING -> Unit
                    EndOfSpeech.Verdict.FINISHED -> break
                    EndOfSpeech.Verdict.NOBODY_SPOKE -> return FloatArray(0)
                }
            }
            val start = end.speechStart ?: return FloatArray(0)
            val all = FloatArray(heard.size * EndOfSpeech.WINDOW)
            heard.forEachIndexed { i, window -> window.copyInto(all, i * EndOfSpeech.WINDOW) }
            return all.copyOfRange(start, all.size)
        } finally {
            runCatching { recorder.stop() }
            recorder.release()
            vad?.release()
        }
    }
}
