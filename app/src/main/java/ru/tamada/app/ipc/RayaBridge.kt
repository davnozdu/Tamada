package ru.tamada.app.ipc

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject

/**
 * Raya, the voice assistant: her AI answers for Tamada when it has none of its own, her translator works without the
 * internet, and during a party she leaves the microphone to Tamada.
 */
class RayaBridge(private val context: Context) {

    /** @param aiRu who answers for her, empty while no AI is set up
     *  @param translates her translator is on the phone */
    class Info(val aiRu: String, val translates: Boolean)

    // A question outlives the one who asked: a binder call cannot be broken off.
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private suspend fun ask(method: String, timeoutMs: Long, args: JSONObject = JSONObject()): JSONObject? {
        val answer = scope.async { HelperApp.RAYA.call(context, method, args) }
        return withTimeoutOrNull(timeoutMs) { answer.await() }?.takeIf { it.isOk }?.json
    }

    /** @return null for a Raya that is missing or does not know Tamada yet */
    suspend fun info(): Info? = ask("info", SHORT_MS)?.let { Info(it.optString("ai"), it.optBoolean("translator")) }

    suspend fun generateReply(
        systemPrompt: String,
        userPrompt: String,
        maxTokens: Int = 180,
        timeoutMs: Long = 25_000L + maxOf(0, maxTokens - 180) * 60L
    ): String? = ask(
        "ask", timeoutMs,
        JSONObject().put("system", systemPrompt).put("user", userPrompt).put("patience_ms", timeoutMs)
    )?.optString("text")?.trim()?.ifEmpty { null }

    /** @param languageCode one of the languages of the party, such as "cs" */
    suspend fun translate(text: String, languageCode: String): String? =
        ask("translate", TRANSLATION_MS, JSONObject().put("text", text).put("to", languageCode))
            ?.optString("text")?.trim()?.ifEmpty { null }

    /** To be repeated while the party goes on: if Tamada dies, Raya gets her microphone back by herself. */
    fun holdMicrophone(isParty: Boolean) {
        scope.launch {
            HelperApp.RAYA.call(context, "party", JSONObject().put("on", isParty).put("seconds", if (isParty) HOLD_SECONDS else 0))
        }
    }

    companion object {
        private const val SHORT_MS = 10_000L
        private const val TRANSLATION_MS = 60_000L
        private const val HOLD_SECONDS = 180

        const val HOLD_AGAIN_MS = 60_000L
    }
}
