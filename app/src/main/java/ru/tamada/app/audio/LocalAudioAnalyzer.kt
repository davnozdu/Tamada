package ru.tamada.app.audio

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.log10
import kotlin.math.sqrt

data class LocalAudioMetrics(
    val roomEnergyDb: Float = -60f,
    val silenceSeconds: Int = 0,
    val isVoiceDetected: Boolean = false,
    val atmosphereLabel: String = "Микрофон выкл."
)

/**
 * Lightweight on-device microphone energy & silence tracker (16 kHz mono PCM).
 * Computes real-time dBFS, consecutive silence seconds, and room sound vibe
 * when Raya IPC isn't providing ambient stats yet.
 * Automatically pauses while Tamada/Skaz is speaking to avoid self-echo.
 */
class LocalAudioAnalyzer {

    private var recordJob: Job? = null
    @Volatile
    private var pausedForSpeech: Boolean = false

    @Volatile
    private var newHostLine: Boolean = false

    fun setPausedForSpeech(paused: Boolean) {
        if (paused && !pausedForSpeech) newHostLine = true
        pausedForSpeech = paused
    }

    /** Callbacks are delivered on the main thread. */
    fun start(
        scope: CoroutineScope,
        onMetrics: (LocalAudioMetrics) -> Unit,
        onBargeIn: () -> Unit = {}
    ) {
        if (recordJob?.isActive == true) return

        recordJob = scope.launch(Dispatchers.IO) {
            val report: (LocalAudioMetrics) -> Unit = { m -> launch(Dispatchers.Main) { onMetrics(m) } }
            // The microphone can be taken away (a call, another app) and given back later.
            while (isActive) {
                val problem = record(report) { launch(Dispatchers.Main) { onBargeIn() } }
                report(LocalAudioMetrics(atmosphereLabel = problem))
                delay(RETRY_MS)
            }
        }
    }

    /** Listens until the microphone fails or the job is cancelled; returns what to show in the meantime. */
    @SuppressLint("MissingPermission")
    private suspend fun record(onMetrics: (LocalAudioMetrics) -> Unit, onBargeIn: () -> Unit): String {
        val sampleRate = 16_000
        val minBuf = AudioRecord.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(3200)

        var recorder: AudioRecord? = null
        try {
            recorder = AudioRecord(
                MediaRecorder.AudioSource.VOICE_RECOGNITION,
                sampleRate,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                minBuf * 2
            )
            if (recorder.state != AudioRecord.STATE_INITIALIZED) return "Нет доступа к микрофону"

            recorder.startRecording()
            val buffer = ShortArray(1600) // 100 ms chunks
            val bargeIn = BargeInDetector()
            val room = RoomSoundMeter()

            while (currentCoroutineContext().isActive) {
                val read = recorder.read(buffer, 0, buffer.size)
                if (read < 0) return "Микрофон недоступен"
                if (read == 0) {
                    delay(50)
                    continue
                }

                var sumSq = 0.0
                for (i in 0 until read) {
                    val s = buffer[i].toDouble() / 32768.0
                    sumSq += s * s
                }
                val rms = sqrt(sumSq / read).coerceAtLeast(3e-5)
                val db = (20.0 * log10(rms)).toFloat().coerceIn(-90f, 0f)

                if (pausedForSpeech) {
                    room.restartSilence()
                    if (newHostLine) {
                        newHostLine = false
                        bargeIn.reset()
                    }
                    if (bargeIn.onChunk(db)) onBargeIn()
                    continue
                }

                // Emit UI/Director update every ~500 ms
                room.onChunk(db)?.let(onMetrics)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "LocalAudioAnalyzer error: ${e.message}")
        } finally {
            runCatching { recorder?.stop() }
            runCatching { recorder?.release() }
        }
        return "Микрофон недоступен"
    }

    fun stop() {
        recordJob?.cancel()
        recordJob = null
    }

    /** Returns when the microphone is free for somebody else. */
    suspend fun stopAndRelease() {
        val job = recordJob
        stop()
        job?.join()
    }

    companion object {
        private const val TAG = "LocalAudioAnalyzer"
        private const val RETRY_MS = 3_000L
    }
}
