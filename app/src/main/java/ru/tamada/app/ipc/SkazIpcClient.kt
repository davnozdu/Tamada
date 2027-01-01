package ru.tamada.app.ipc

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.IBinder
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import ru.tamada.app.audio.BuiltInSfx
import ru.tamada.ipc.ISkazCallback
import ru.tamada.ipc.ISkazService
import ru.tamada.ipc.IpcConstants
import ru.tamada.ipc.SkazSpeakRequest
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

enum class IpcConnectionState(val labelRu: String) {
    CONNECTED("Подключено по IPC"),
    CONNECTING("Подключение..."),
    FALLBACK("Локальный фоллбэк (сервис не найден)")
}

/**
 * AIDL client for Skaz (reader / TTS + SFX app).
 * Automatically discovers Skaz via ACTION_SKAZ_SERVICE. If Skaz hasn't exported the AIDL
 * service yet, seamlessly falls back to Android system TextToSpeech so Tamada works on day 1.
 */
class SkazIpcClient(private val context: Context) {

    private var skazService: ISkazService? = null
    private var isBound = false
    private var fallbackTts: TextToSpeech? = null
    private var fallbackReady = false
    private val builtInSfx = BuiltInSfx(context)

    /** Voice for untagged Latin text: the first non-Russian language of the company. */
    var latinLanguageTag: String = "en-US"

    // Requests being spoken right now. A late "finished" of a cancelled line must not mute the next one.
    private val activeRequests = ConcurrentHashMap.newKeySet<String>()

    private val queuedSfx = ConcurrentHashMap<String, String>()

    private val _connectionState = MutableStateFlow(IpcConnectionState.FALLBACK)
    val connectionState: StateFlow<IpcConnectionState> = _connectionState.asStateFlow()

    private val _isSpeaking = MutableStateFlow(false)
    val isSpeaking: StateFlow<Boolean> = _isSpeaking.asStateFlow()

    private fun markStarted(requestId: String) {
        activeRequests.add(requestId)
        _isSpeaking.value = true
    }

    private fun markFinished(requestId: String) {
        activeRequests.remove(requestId)
        _isSpeaking.value = activeRequests.isNotEmpty()
    }

    private fun markAllFinished() {
        activeRequests.clear()
        _isSpeaking.value = false
    }

    private val skazCallback = object : ISkazCallback.Stub() {
        override fun onSpeechStarted(requestId: String) = markStarted(requestId)

        override fun onSpeechFinished(requestId: String) = markFinished(requestId)

        override fun onError(requestId: String, errorMessage: String) {
            Log.w(TAG, "Skaz error ($requestId): $errorMessage")
            markFinished(requestId)
        }
    }

    private val serviceConnection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
            skazService = ISkazService.Stub.asInterface(service)
            _connectionState.value = IpcConnectionState.CONNECTED
            Log.i(TAG, "Connected to Skaz AIDL service: $name")
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            onSkazLost()
            Log.w(TAG, "Disconnected from Skaz AIDL service")
        }

        override fun onNullBinding(name: ComponentName?) = onSkazLost()

        // Skaz was updated or reinstalled: this binding never comes back by itself.
        override fun onBindingDied(name: ComponentName?) {
            onSkazLost()
            connect()
        }
    }

    private fun onSkazLost() {
        skazService = null
        markAllFinished() // nobody is left to report the end of the line
        _connectionState.value = IpcConnectionState.FALLBACK
    }

    fun connect() {
        initFallbackTts()
        unbind()
        val intent = Intent(IpcConstants.ACTION_SKAZ_SERVICE)
        val resolveInfo = context.packageManager.resolveService(intent, 0)
        if (resolveInfo == null) {
            _connectionState.value = IpcConnectionState.FALLBACK
            Log.i(TAG, "Skaz AIDL service not installed yet; using built-in TTS fallback")
            return
        }

        // Explicit component required by Android for bindService()
        intent.component = ComponentName(
            resolveInfo.serviceInfo.packageName,
            resolveInfo.serviceInfo.name
        )
        _connectionState.value = IpcConnectionState.CONNECTING
        try {
            isBound = context.bindService(intent, serviceConnection, Context.BIND_AUTO_CREATE)
            if (!isBound) {
                runCatching { context.unbindService(serviceConnection) }
                _connectionState.value = IpcConnectionState.FALLBACK
            }
        } catch (e: SecurityException) {
            Log.e(TAG, "Missing IPC permission for Skaz", e)
            _connectionState.value = IpcConnectionState.FALLBACK
        }
    }

    /** @return false when there is no voice at all: neither Skaz nor a system speech engine. */
    fun speak(
        text: String,
        voiceId: String = IpcConstants.Voices.TAMADA,
        preSfxId: String? = null,
        postSfxId: String? = null,
        interruptCurrent: Boolean = false
    ): Boolean {
        val segments = SpeechText.segments(text, latinLanguageTag)
        if (segments.isEmpty()) return true
        val req = SkazSpeakRequest(
            requestId = UUID.randomUUID().toString(),
            text = segments.joinToString("\n") { it.text },
            voiceId = voiceId,
            preSfxId = preSfxId,
            postSfxId = postSfxId,
            interruptCurrent = interruptCurrent
        )

        val remote = skazService
        if (remote != null) {
            try {
                remote.speak(req.toJson(), skazCallback)
                return true
            } catch (e: Exception) {
                Log.e(TAG, "Skaz IPC call failed, falling back to local TTS", e)
            }
        }
        return speakWithSystemTts(req, segments)
    }

    private fun speakWithSystemTts(req: SkazSpeakRequest, segments: List<SpeechText.Segment>): Boolean {
        val tts = fallbackTts?.takeIf { fallbackReady } ?: run {
            req.preSfxId?.let { builtInSfx.play(it) }
            return false
        }
        val requestId = req.requestId
        val parts = segments.flatMap { seg ->
            seg.text.chunked(TextToSpeech.getMaxSpeechInputLength() - 1).map { it to seg.languageTag }
        }
        if (req.interruptCurrent) {
            tts.stop()
            builtInSfx.stop()
            markAllFinished()
        }
        queueSfx(tts, req.preSfxId, "$requestId$BEFORE")
        parts.forEachIndexed { idx, (part, languageTag) ->
            // The language is captured per utterance, so queued lines keep their own voice.
            if (tts.setLanguage(Locale.forLanguageTag(languageTag)) < TextToSpeech.LANG_AVAILABLE) {
                tts.setLanguage(RUSSIAN)
            }
            val utteranceId = if (idx == parts.lastIndex) "$requestId$LAST_PART" else "$requestId#$idx"
            tts.speak(part, TextToSpeech.QUEUE_ADD, null, utteranceId)
        }
        queueSfx(tts, req.postSfxId, "$requestId$AFTER")
        return true
    }

    /** A pause in the speech queue keeps the sound in its place among the lines; the sound starts with the pause. */
    private fun queueSfx(tts: TextToSpeech, sfxId: String?, utteranceId: String) {
        val sound = BuiltInSfx.find(sfxId) ?: return
        queuedSfx[utteranceId] = sound.id
        tts.playSilentUtterance(sound.leadMs, TextToSpeech.QUEUE_ADD, utteranceId)
    }

    private val ttsProgress = object : UtteranceProgressListener() {
        private fun requestOf(utteranceId: String) = utteranceId.substringBefore('#')

        override fun onStart(utteranceId: String) {
            queuedSfx.remove(utteranceId)?.let { builtInSfx.play(it) }
            markStarted(requestOf(utteranceId))
        }

        override fun onDone(utteranceId: String) {
            if (utteranceId.endsWith(LAST_PART) || utteranceId.endsWith(AFTER)) markFinished(requestOf(utteranceId))
        }

        override fun onStop(utteranceId: String, interrupted: Boolean) {
            queuedSfx.remove(utteranceId)
            markFinished(requestOf(utteranceId))
        }

        @Deprecated("Deprecated in Java")
        override fun onError(utteranceId: String) = markFinished(requestOf(utteranceId))

        override fun onError(utteranceId: String, errorCode: Int) {
            Log.w(TAG, "System TTS error $errorCode")
            markFinished(requestOf(utteranceId))
        }
    }

    fun playSfx(sfxId: String, volume: Float = 0.9f) {
        try {
            skazService?.playSfx(sfxId, volume) ?: builtInSfx.play(sfxId, volume)
        } catch (e: Exception) {
            Log.w(TAG, "playSfx failed: ${e.message}")
            builtInSfx.play(sfxId, volume)
        }
    }

    fun playSfxByQuery(query: String, volume: Float = 0.9f) {
        try {
            skazService?.playSfxByQuery(query, volume)
        } catch (e: Exception) {
            Log.w(TAG, "playSfxByQuery failed: ${e.message}")
        }
    }

    fun playBackgroundMusic(moodQuery: String, volume: Float = 0.5f) {
        try {
            skazService?.playBackgroundMusic(moodQuery, volume)
        } catch (e: Exception) {
            Log.w(TAG, "playBackgroundMusic failed: ${e.message}")
        }
    }

    fun setBackgroundMusicVolume(volume: Float) {
        try {
            skazService?.setBackgroundMusicVolume(volume.coerceIn(0f, 1f))
        } catch (e: Exception) {
            Log.w(TAG, "setBackgroundMusicVolume failed: ${e.message}")
        }
    }

    fun stopBackgroundMusic() {
        try {
            skazService?.stopBackgroundMusic()
        } catch (e: Exception) {
            Log.w(TAG, "stopBackgroundMusic failed: ${e.message}")
        }
    }

    fun stop() {
        try {
            skazService?.stop()
        } catch (_: Exception) {
        }
        fallbackTts?.stop()
        queuedSfx.clear()
        builtInSfx.stop()
        markAllFinished()
    }

    fun disconnect() {
        unbind()
        builtInSfx.stop()
        fallbackTts?.shutdown()
        fallbackTts = null
        fallbackReady = false
        markAllFinished()
    }

    private fun unbind() {
        if (isBound) {
            runCatching { context.unbindService(serviceConnection) }
            isBound = false
        }
        skazService = null
    }

    private fun initFallbackTts() {
        if (fallbackTts != null) return
        fallbackTts = TextToSpeech(context) { status ->
            if (status == TextToSpeech.SUCCESS) {
                fallbackTts?.language = RUSSIAN
                fallbackTts?.setOnUtteranceProgressListener(ttsProgress)
                fallbackReady = true
            }
        }
    }

    companion object {
        private const val TAG = "SkazIpcClient"
        private const val LAST_PART = "#last"
        private const val BEFORE = "#before"
        private const val AFTER = "#after"
        private val RUSSIAN: Locale = Locale.forLanguageTag("ru-RU")
    }
}
