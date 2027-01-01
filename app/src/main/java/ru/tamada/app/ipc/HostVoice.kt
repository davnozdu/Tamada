package ru.tamada.app.ipc

import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import ru.tamada.app.audio.BuiltInSfx
import ru.tamada.app.ipc.SpeechQueue.Engine
import ru.tamada.app.ipc.SpeechQueue.Utterance
import ru.tamada.ipc.IpcConstants
import java.util.Locale
import java.util.UUID

/**
 * The voice of the host: Skaz, and where it is missing or silent, the phone's own speech engine.
 * Skaz is an ordinary Android speech engine, so it needs neither a setting nor to be the default one.
 */
class HostVoice(private val context: Context, private val sfx: BuiltInSfx) {

    /** Voice for untagged Latin text: the first non-Russian language of the company. */
    var latinLanguageTag: String = "en-US"

    private val main = Handler(Looper.getMainLooper())
    private val audio = context.getSystemService(AudioManager::class.java)
    private val casting = VoiceCasting(context.getSharedPreferences("host_voice", Context.MODE_PRIVATE))

    private val _skazState = MutableStateFlow(HelperLink.State.MISSING)
    val skazState: StateFlow<HelperLink.State> = _skazState.asStateFlow()

    private val _isSpeaking = MutableStateFlow(false)
    val isSpeaking: StateFlow<Boolean> = _isSpeaking.asStateFlow()

    private val _voices = MutableStateFlow<List<SkazVoice>>(emptyList())
    /** Russian voices of Skaz that a role can be given to. */
    val voices: StateFlow<List<SkazVoice>> = _voices.asStateFlow()

    private val skaz = Mouth(Engine.SKAZ)
    private val phone = Mouth(Engine.PHONE)

    private val queue = SpeechQueue(
        send = { mouth(it.engine).say(it) },
        stopEngine = { mouth(it).stop() },
        isCall = { audio.mode != AudioManager.MODE_NORMAL },
        onSpeaking = { _isSpeaking.value = it },
        now = android.os.SystemClock::elapsedRealtime
    )

    private val afterCall = object : Runnable {
        override fun run() {
            main.removeCallbacks(this)
            if (queue.retry()) main.postDelayed(this, CALL_CHECK_MS)
        }
    }

    private fun mouth(engine: Engine) = if (engine == Engine.SKAZ) skaz else phone

    /** Finds the engines; those that are connected already stay so. Main thread. */
    fun connect() {
        phone.open(phoneEngine())
        if (HelperApp.SKAZ.isInstalled(context)) {
            // Either it has no voice yet, or it was updated and this connection is dead.
            if (skaz.isReady && !skaz.canSpeak(RUSSIAN_TAG)) skaz.close()
            skaz.open(HelperApp.SKAZ.packageName)
        } else {
            skaz.close()
        }
        refreshSkaz()
    }

    /** Skaz as the phone's default engine must still leave a second one for what it cannot say. */
    private fun phoneEngine(): String? {
        val skazName = HelperApp.SKAZ.packageName
        @Suppress("DEPRECATION")
        val default = Settings.Secure.getString(context.contentResolver, Settings.Secure.TTS_DEFAULT_SYNTH)
        if (default != skazName) return null
        return context.packageManager.queryIntentServices(Intent(TextToSpeech.Engine.INTENT_ACTION_TTS_SERVICE), 0)
            .map { it.serviceInfo.packageName }.firstOrNull { it != skazName }
    }

    private fun refreshSkaz() {
        _skazState.value = when {
            !skaz.isOpen -> HelperLink.State.MISSING
            !skaz.isReady -> HelperLink.State.CONNECTING
            skaz.canSpeak(RUSSIAN_TAG) -> HelperLink.State.CONNECTED
            else -> HelperLink.State.LIMITED
        }
        if (skaz.isReady) _voices.value = skaz.russianVoices().let { found -> casting.named(found) }
    }

    /** Names and genders that only Skaz itself knows. */
    fun describeVoices(known: List<SkazVoice>) {
        casting.learn(known)
        _voices.value = casting.named(_voices.value.map { it.name })
    }

    fun voiceOf(personaId: String): String = casting.voiceOf(personaId, _voices.value)

    fun setVoice(personaId: String, voiceName: String) = casting.set(personaId, voiceName)

    /** @return false when there is no voice at all: neither Skaz nor a speech engine of the phone. */
    fun speak(
        text: String,
        voiceId: String = IpcConstants.Voices.TAMADA,
        preSfxId: String? = null,
        postSfxId: String? = null
    ): Boolean {
        val segments = SpeechText.segments(text, latinLanguageTag)
        if (segments.isEmpty()) return true
        if (!skaz.isReady && !phone.isReady) {
            preSfxId?.let { sfx.play(it) }
            return false
        }
        val lineId = UUID.randomUUID().toString()
        val words = segments.flatMap { segment ->
            val engine = if (skaz.isReady && (skaz.canSpeak(segment.languageTag) || !phone.isReady)) Engine.SKAZ else Engine.PHONE
            segment.text.chunked(TextToSpeech.getMaxSpeechInputLength() - 1).map { engine to (it to segment.languageTag) }
        }.mapIndexed { idx, (engine, part) -> Utterance("$lineId#$idx", engine, part.first, part.second, voiceId) }
        queue.say(
            listOfNotNull(pauseFor(preSfxId, "$lineId#before", words.first())) + words +
                listOfNotNull(pauseFor(postSfxId, "$lineId#after", words.last()))
        )
        main.post(afterCall)
        return true
    }

    /** A pause in the speech keeps the sound in its place among the lines; the sound starts with the pause. */
    private fun pauseFor(sfxId: String?, id: String, beside: Utterance): Utterance? {
        val leadMs = sfx.leadMs(sfxId) ?: return null
        return beside.copy(id = id, text = "", sfxId = sfxId, pauseMs = leadMs)
    }

    fun stop() {
        queue.clear()
        skaz.stop()
        phone.stop()
        sfx.stop()
    }

    fun disconnect() {
        queue.clear()
        main.removeCallbacks(afterCall)
        skaz.close()
        phone.close()
        sfx.stop()
    }

    private inner class Mouth(private val engine: Engine) {
        private var tts: TextToSpeech? = null
        private var packageName: String? = null
        @Volatile
        var isReady = false
            private set
        val isOpen get() = tts != null

        private val pendingSfx = java.util.concurrent.ConcurrentHashMap<String, String>()

        fun open(engineName: String?) {
            if (tts != null && packageName == engineName) return
            close()
            packageName = engineName
            lateinit var opened: TextToSpeech
            opened = TextToSpeech(context, { status ->
                // The answer may come before the constructor returns.
                main.post {
                    if (tts !== opened) return@post
                    if (status == TextToSpeech.SUCCESS) {
                        opened.setOnUtteranceProgressListener(progress)
                        isReady = true
                    } else {
                        Log.w(TAG, "$engine: not started ($status)")
                        close()
                    }
                    refreshSkaz()
                }
            }, engineName)
            tts = opened
        }

        fun close() {
            isReady = false
            pendingSfx.clear()
            tts?.shutdown()
            tts = null
        }

        fun canSpeak(languageTag: String): Boolean =
            (tts?.isLanguageAvailable(Locale.forLanguageTag(languageTag)) ?: TextToSpeech.LANG_NOT_SUPPORTED) >= TextToSpeech.LANG_AVAILABLE

        fun russianVoices(): List<String> = runCatching {
            tts?.voices.orEmpty().filter { it.locale.language == "ru" && it.name.length > 2 }.map { it.name }.sorted()
        }.getOrDefault(emptyList())

        fun say(said: Utterance): Boolean {
            val speaker = tts?.takeIf { isReady } ?: return false
            val result = if (said.sfxId != null) {
                pendingSfx[said.id] = said.sfxId
                speaker.playSilentUtterance(said.pauseMs, TextToSpeech.QUEUE_ADD, said.id)
            } else {
                // The voice is taken down with each utterance, so queued lines keep their own.
                chooseVoice(speaker, said)
                speaker.speak(said.text, TextToSpeech.QUEUE_ADD, null, said.id)
            }
            if (result == TextToSpeech.SUCCESS) return true
            pendingSfx -= said.id
            // The engine was updated or has died, and Android does not bring the connection back.
            val name = packageName
            main.post {
                if (tts !== speaker) return@post
                close()
                if (engine == Engine.PHONE || HelperApp.SKAZ.isInstalled(context)) open(name)
                refreshSkaz()
            }
            return false
        }

        private fun chooseVoice(speaker: TextToSpeech, said: Utterance) {
            val locale = Locale.forLanguageTag(said.languageTag)
            if (engine == Engine.SKAZ && locale.language == "ru") {
                val voice = Voice(
                    voiceOf(said.personaId), Locale.forLanguageTag("ru"), Voice.QUALITY_VERY_HIGH, Voice.LATENCY_NORMAL, false, emptySet()
                )
                if (speaker.setVoice(voice) == TextToSpeech.SUCCESS) return
            }
            if (speaker.setLanguage(locale) < TextToSpeech.LANG_AVAILABLE) speaker.setLanguage(Locale.forLanguageTag(RUSSIAN_TAG))
        }

        fun stop() {
            pendingSfx.clear()
            tts?.stop()
        }

        private val progress = object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String) {
                pendingSfx.remove(utteranceId)?.let { sfx.play(it) }
                queue.started(engine, utteranceId)
            }

            override fun onDone(utteranceId: String) = queue.finished(engine, utteranceId)

            override fun onStop(utteranceId: String, interrupted: Boolean) {
                pendingSfx -= utteranceId
                queue.finished(engine, utteranceId)
            }

            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String) = onError(utteranceId, TextToSpeech.ERROR)

            override fun onError(utteranceId: String, errorCode: Int) {
                Log.w(TAG, "$engine: error $errorCode")
                pendingSfx -= utteranceId
                queue.failed(engine, utteranceId)
                main.post(afterCall)
            }
        }
    }

    private companion object {
        const val TAG = "HostVoice"
        const val RUSSIAN_TAG = "ru-RU"
        const val CALL_CHECK_MS = 500L
    }
}
