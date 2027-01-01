package ru.tamada.app.speech

import org.json.JSONArray
import org.json.JSONObject

/** What has been said so far, put together from the events of TinyASR. */
internal class Transcript {
    private val final = StringBuilder()
    private var open = ""

    val text: String get() = (final.toString() + open).trim()

    /** Everything heard is final: no word is still being guessed. */
    val isSettled: Boolean get() = open.isBlank()

    fun apply(eventsJson: String) {
        if (eventsJson.isBlank()) return
        val events = JSONArray(eventsJson)
        for (i in 0 until events.length()) {
            val event = events.getJSONObject(i)
            when (event.getString("type")) {
                "commit" -> {
                    final.append(words(event, "words"))
                    open = ""
                }
                "partial" -> open = words(event, "open") + words(event, "tail")
            }
        }
    }

    private fun words(event: JSONObject, key: String): String {
        val list = event.optJSONArray(key) ?: return ""
        return buildString {
            for (i in 0 until list.length()) {
                val word = list.getJSONObject(i)
                if (!word.optBoolean("join")) append(' ')
                append(word.getString("text"))
            }
        }
    }
}
