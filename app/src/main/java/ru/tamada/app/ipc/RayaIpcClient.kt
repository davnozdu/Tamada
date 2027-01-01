package ru.tamada.app.ipc

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.net.Uri
import android.os.IBinder
import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withTimeoutOrNull
import ru.tamada.ipc.IRayaCallback
import ru.tamada.ipc.IRayaService
import ru.tamada.ipc.IpcConstants
import ru.tamada.ipc.RayaAmbientStats
import ru.tamada.ipc.RayaListenConfig
import ru.tamada.ipc.RayaLlmRequest
import ru.tamada.ipc.RayaTranscriptEvent
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * AIDL client for Raya (voice assistant: Mic + VAD + STT + Speaker ID + local LLM).
 * Automatically discovers Raya via ACTION_RAYA_SERVICE.
 */
class RayaIpcClient(private val context: Context) {

    private var rayaService: IRayaService? = null
    private var rayaPackage: String? = null
    private var isBound = false
    private var listenConfig = RayaListenConfig()

    private val pendingLlmRequests = ConcurrentHashMap<String, CompletableDeferred<String?>>()

    private val _connectionState = MutableStateFlow(IpcConnectionState.FALLBACK)
    val connectionState: StateFlow<IpcConnectionState> = _connectionState.asStateFlow()

    private val _transcripts = MutableSharedFlow<RayaTranscriptEvent>(extraBufferCapacity = 16)
    val transcripts: SharedFlow<RayaTranscriptEvent> = _transcripts.asSharedFlow()

    private val _ambientStats = MutableStateFlow(
        RayaAmbientStats(silenceSeconds = 0, roomEnergyDb = -40f, speechRateDelta = 0f, timestampMs = 0L)
    )
    val ambientStats: StateFlow<RayaAmbientStats> = _ambientStats.asStateFlow()

    private val rayaCallback = object : IRayaCallback.Stub() {
        override fun onTranscript(eventJson: String) {
            runCatching { RayaTranscriptEvent.fromJson(eventJson) }
                .onSuccess { _transcripts.tryEmit(it) }
                .onFailure { Log.w(TAG, "Failed to parse Raya transcript", it) }
        }

        override fun onAmbientStats(statsJson: String) {
            runCatching { RayaAmbientStats.fromJson(statsJson) }
                .onSuccess { _ambientStats.value = it }
                .onFailure { Log.w(TAG, "Failed to parse Raya ambient stats", it) }
        }

        override fun onSpeakerEnrolled(guestId: String, success: Boolean, message: String) {
            Log.i(TAG, "Raya speaker enroll ($guestId): success=$success msg=$message")
        }

        override fun onLlmResponse(
            requestId: String,
            responseText: String,
            success: Boolean,
            errorMessage: String
        ) {
            val deferred = pendingLlmRequests.remove(requestId)
            if (success && responseText.isNotBlank()) {
                deferred?.complete(responseText.trim())
            } else {
                Log.w(TAG, "Raya LLM error ($requestId): $errorMessage")
                deferred?.complete(null)
            }
        }

        override fun onError(code: String, message: String) {
            Log.w(TAG, "Raya error [$code]: $message")
        }
    }

    private val serviceConnection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
            val remote = IRayaService.Stub.asInterface(service)
            rayaService = remote
            runCatching { remote.registerCallback(rayaCallback) }
            _connectionState.value = IpcConnectionState.CONNECTED
            Log.i(TAG, "Connected to Raya AIDL service: $name")
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            onRayaLost()
            Log.w(TAG, "Disconnected from Raya AIDL service")
        }

        override fun onNullBinding(name: ComponentName?) = onRayaLost()

        // Raya was updated or reinstalled: this binding never comes back by itself.
        override fun onBindingDied(name: ComponentName?) {
            onRayaLost()
            connect()
        }
    }

    private fun onRayaLost() {
        rayaService = null
        pendingLlmRequests.values.forEach { it.complete(null) }
        pendingLlmRequests.clear()
        _connectionState.value = IpcConnectionState.FALLBACK
    }

    fun connect() {
        unbind()
        val intent = Intent(IpcConstants.ACTION_RAYA_SERVICE)
        val resolveInfo = context.packageManager.resolveService(intent, 0)
        if (resolveInfo == null) {
            _connectionState.value = IpcConnectionState.FALLBACK
            Log.i(TAG, "Raya AIDL service not installed yet; running in standalone prototype mode")
            return
        }

        rayaPackage = resolveInfo.serviceInfo.packageName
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
            Log.e(TAG, "Missing IPC permission for Raya", e)
            _connectionState.value = IpcConnectionState.FALLBACK
        }
    }

    /** Resuming after the host's own speech keeps the language the party was started with. */
    fun startListening(config: RayaListenConfig = listenConfig) {
        listenConfig = config
        runCatching { rayaService?.startListening(config.toJson()) }
    }

    fun stopListening() {
        runCatching { rayaService?.stopListening() }
    }

    fun enrollSpeaker(guestId: String, guestName: String, audioUriOrPath: String): Boolean {
        val remote = rayaService ?: return false
        return runCatching {
            // The FileProvider is not exported: without this grant Raya can't open the sample.
            val target = rayaPackage
            if (target != null && audioUriOrPath.startsWith("content://")) {
                context.grantUriPermission(target, Uri.parse(audioUriOrPath), Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            remote.enrollSpeaker(guestId, guestName, audioUriOrPath)
            true
        }.getOrDefault(false)
    }

    /**
     * Asks Raya's local LLM to generate a host reply.
     * Returns null if Raya is not connected or times out (caller uses built-in fallback).
     */
    suspend fun generateReply(
        systemPrompt: String,
        userPrompt: String,
        maxTokens: Int = 180,
        timeoutMs: Long = 12_000L + maxOf(0, maxTokens - 180) * 60L
    ): String? {
        val remote = rayaService ?: return null
        val requestId = UUID.randomUUID().toString()
        val deferred = CompletableDeferred<String?>()
        pendingLlmRequests[requestId] = deferred

        val request = RayaLlmRequest(
            requestId = requestId,
            systemPrompt = systemPrompt,
            userPrompt = userPrompt,
            maxTokens = maxTokens
        )

        return try {
            remote.generateReply(request.toJson())
            withTimeoutOrNull(timeoutMs) { deferred.await() }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Raya generateReply failed", e)
            null
        } finally {
            pendingLlmRequests.remove(requestId)
        }
    }

    fun disconnect() = unbind()

    private fun unbind() {
        runCatching { rayaService?.unregisterCallback(rayaCallback) }
        if (isBound) {
            runCatching { context.unbindService(serviceConnection) }
            isBound = false
        }
        rayaService = null
    }

    companion object {
        private const val TAG = "RayaIpcClient"
    }
}
