package ru.tamada.app.ipc

import android.content.ContentProvider
import android.content.ContentValues
import android.net.Uri
import android.os.Binder
import android.os.Bundle
import android.os.SystemClock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONException
import org.json.JSONObject
import ru.tamada.app.domain.HostCommand
import ru.tamada.app.domain.VoiceIntents

/**
 * «Рая, скажи Тамаде…»: what the owner says to Raya reaches the host here. Only Raya is let in.
 * `say` with `{"text", "named"}` answers `{"ok", "open", "live", "handled", "reply", "show"}`.
 */
class PartyCommands : ContentProvider() {

    /** @param reply for Raya to say aloud; empty when the host answers itself
     *  @param mustShow Android lets a party begin only on the screen, so Raya has to open Tamada */
    class Outcome(val isHandled: Boolean, val reply: String = "", val mustShow: Boolean = false)

    interface Host {
        val isLive: Boolean

        /** @param isNamed the phrase was addressed to the host, otherwise only a plain command may be taken. Main thread. */
        fun onPhrase(text: String, isNamed: Boolean): Outcome
    }

    override fun onCreate() = true

    override fun call(method: String, arg: String?, extras: Bundle?): Bundle {
        val app = context
        val answer = when {
            app == null || !HelperApp.RAYA.isCaller(app, Binder.getCallingUid()) -> refused("not_allowed")
            else -> try {
                answer(method, JSONObject(arg.orEmpty().ifBlank { "{}" }))
            } catch (e: JSONException) {
                refused("bad_request")
            }
        }
        return Bundle().apply { putString("json", answer.toString()) }
    }

    private fun answer(method: String, args: JSONObject): JSONObject {
        val answer = JSONObject().put("ok", true).put("open", host != null).put("live", host?.isLive == true)
        return when (method) {
            "info" -> answer.put("version", 1)
            "say" -> {
                val text = args.optString("text").trim().take(LONGEST_PHRASE)
                if (text.isEmpty()) return refused("bad_request")
                val isNamed = args.optBoolean("named")
                val outcome = runBlocking {
                    withTimeoutOrNull(PATIENCE_MS) { withContext(Dispatchers.Main) { host?.onPhrase(text, isNamed) } }
                } ?: if (host == null && isNamed && VoiceIntents.hostCommand(VoiceIntents.withoutWakeWord(text)) == HostCommand.START) {
                    startWhenShown()
                } else {
                    Outcome(isHandled = false)
                }
                answer.put("handled", outcome.isHandled).put("reply", outcome.reply).put("show", outcome.mustShow)
            }
            else -> refused("unknown_method")
        }
    }

    private fun refused(code: String) = JSONObject().put("ok", false).put("error", code)

    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, args: Array<out String>?, order: String?) = null
    override fun getType(uri: Uri): String? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, args: Array<out String>?) = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, args: Array<out String>?) = 0

    companion object {
        private const val PATIENCE_MS = 4_000L
        private const val LONGEST_PHRASE = 500

        private const val START_FRESH_MS = 30_000L

        /** The party on the screen; null while Tamada is closed. */
        @Volatile
        var host: Host? = null

        @Volatile
        private var startAskedAtMs = Long.MIN_VALUE

        fun startWhenShown(): Outcome {
            startAskedAtMs = SystemClock.elapsedRealtime()
            return Outcome(isHandled = true, mustShow = true)
        }

        /** True once after [startWhenShown], if Tamada has come to the screen soon enough. */
        fun takeStart(): Boolean {
            val askedAt = startAskedAtMs
            startAskedAtMs = Long.MIN_VALUE
            return askedAt != Long.MIN_VALUE && SystemClock.elapsedRealtime() - askedAt < START_FRESH_MS
        }
    }
}
