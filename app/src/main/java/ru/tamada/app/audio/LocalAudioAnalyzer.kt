package ru.tamada.app.audio

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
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

    fun setPausedForSpeech(paused: Boolean) {
        pausedForSpeech = paused
    }

    @SuppressLint("MissingPermission")
    fun start(
        scope: CoroutineScope,
        onMetrics: (LocalAudioMetrics) -> Unit,
        onBargeIn: () -> Unit = {}
    ) {
        if (recordJob?.isActive == true) return

        recordJob = scope.launch(Dispatchers.IO) {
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
                if (recorder.state != AudioRecord.STATE_INITIALIZED) {
                    onMetrics(LocalAudioMetrics(atmosphereLabel = "Нет доступа к микрофону"))
                    return@launch
                }

                recorder.startRecording()
                val buffer = ShortArray(1600) // 100 ms chunks
                var silenceChunks = 0
                var bargeInChunks = 0
                var reportCounter = 0

                while (isActive) {
                    val read = recorder.read(buffer, 0, buffer.size)
                    if (read <= 0) continue

                    var sumSq = 0.0
                    for (i in 0 until read) {
                        val s = buffer[i].toDouble() / 32768.0
                        sumSq += s * s
                    }
                    val rms = sqrt(sumSq / read).coerceAtLeast(1e-6)
                    val db = (20.0 * log10(rms)).toFloat().coerceIn(-70f, 0f)

                    if (pausedForSpeech) {
                        silenceChunks = 0
                        // Barge-in detection: if a guest speaks loudly over Tamada for >=300ms, stop speaking immediately
                        if (db > -18f) {
                            bargeInChunks++
                            if (bargeInChunks >= 3) {
                                bargeInChunks = 0
                                onBargeIn()
                            }
                        } else {
                            bargeInChunks = 0
                        }
                        continue
                    }
                    bargeInChunks = 0

                    val speakingNow = db > -38f
                    if (speakingNow) {
                        silenceChunks = 0
                    } else {
                        silenceChunks++
                    }

                    reportCounter++
                    // Emit UI/Director update every ~500 ms (5 chunks)
                    if (reportCounter >= 5) {
                        reportCounter = 0
                        val silenceSec = silenceChunks / 10
                        val label = when {
                            db > -20f -> "Шумно / смех"
                            db > -34f -> "Живой разговор"
                            silenceSec >= 15 -> "Затянувшаяся пауза"
                            else -> "Тихо за столом"
                        }
                        onMetrics(
                            LocalAudioMetrics(
                                roomEnergyDb = db,
                                silenceSeconds = silenceSec,
                                isVoiceDetected = speakingNow,
                                atmosphereLabel = label
                            )
                        )
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG, "LocalAudioAnalyzer error: ${e.message}")
                onMetrics(LocalAudioMetrics(atmosphereLabel = "Микрофон недоступен"))
            } finally {
                runCatching { recorder?.stop() }
                runCatching { recorder?.release() }
            }
        }
    }

    fun stop() {
        recordJob?.cancel()
        recordJob = null
    }

    companion object {
        private const val TAG = "LocalAudioAnalyzer"
    }
}
