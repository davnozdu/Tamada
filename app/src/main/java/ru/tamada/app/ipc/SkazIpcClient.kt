package ru.tamada.app.ipc

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.IBinder
import android.speech.tts.TextToSpeech
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import ru.tamada.ipc.ISkazCallback
import ru.tamada.ipc.ISkazService
import ru.tamada.ipc.IpcConstants
import ru.tamada.ipc.SkazSpeakRequest
import java.util.Locale
import java.util.UUID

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

    private val _connectionState = MutableStateFlow(IpcConnectionState.FALLBACK)
    val connectionState: StateFlow<IpcConnectionState> = _connectionState.asStateFlow()

    private val _isSpeaking = MutableStateFlow(false)
    val isSpeaking: StateFlow<Boolean> = _isSpeaking.asStateFlow()

    private val skazCallback = object : ISkazCallback.Stub() {
        override fun onSpeechStarted(requestId: String) {
            _isSpeaking.value = true
        }

        override fun onSpeechFinished(requestId: String) {
            _isSpeaking.value = false
        }

        override fun onError(requestId: String, errorMessage: String) {
            Log.w(TAG, "Skaz error ($requestId): $errorMessage")
            _isSpeaking.value = false
        }
    }

    private val serviceConnection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
            skazService = ISkazService.Stub.asInterface(service)
            _connectionState.value = IpcConnectionState.CONNECTED
            Log.i(TAG, "Connected to Skaz AIDL service: $name")
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            skazService = null
            _connectionState.value = IpcConnectionState.FALLBACK
            Log.w(TAG, "Disconnected from Skaz AIDL service")
        }
    }

    fun connect() {
        initFallbackTts()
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
                _connectionState.value = IpcConnectionState.FALLBACK
            }
        } catch (e: SecurityException) {
            Log.e(TAG, "Missing IPC permission for Skaz", e)
            _connectionState.value = IpcConnectionState.FALLBACK
        }
    }

    fun speak(
        text: String,
        voiceId: String = IpcConstants.Voices.TAMADA,
        preSfxId: String? = null,
        postSfxId: String? = null,
        interruptCurrent: Boolean = false
    ) {
        val req = SkazSpeakRequest(
            requestId = UUID.randomUUID().toString(),
            text = text,
            voiceId = voiceId,
            preSfxId = preSfxId,
            postSfxId = postSfxId,
            interruptCurrent = interruptCurrent
        )

        val remote = skazService
        if (remote != null) {
            try {
                remote.speak(req.toJson(), skazCallback)
                return
            } catch (e: Exception) {
                Log.e(TAG, "Skaz IPC call failed, falling back to local TTS", e)
            }
        }

        // Fallback: Android system TTS
        if (fallbackReady) {
            val queueMode = if (interruptCurrent) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD
            fallbackTts?.speak(text, queueMode, null, req.requestId)
        }
    }

    fun playSfx(sfxId: String, volume: Float = 0.9f) {
        try {
            skazService?.playSfx(sfxId, volume)
        } catch (e: Exception) {
            Log.w(TAG, "playSfx failed: ${e.message}")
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
        _isSpeaking.value = false
    }

    fun disconnect() {
        if (isBound) {
            runCatching { context.unbindService(serviceConnection) }
            isBound = false
        }
        skazService = null
        fallbackTts?.shutdown()
        fallbackTts = null
    }

    private fun initFallbackTts() {
        if (fallbackTts != null) return
        fallbackTts = TextToSpeech(context) { status ->
            if (status == TextToSpeech.SUCCESS) {
                fallbackTts?.language = Locale("ru", "RU")
                fallbackReady = true
            }
        }
    }

    companion object {
        private const val TAG = "SkazIpcClient"
    }
}
