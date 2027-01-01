package ru.tamada.app.ipc

import android.content.SharedPreferences
import ru.tamada.ipc.IpcConstants

/** @param gender "m", "f" or empty when nobody has said */
data class SkazVoice(val name: String, val title: String, val gender: String = "")

/** Who of Skaz's voices plays which role. */
internal class VoiceCasting(private val prefs: SharedPreferences) {

    fun voiceOf(personaId: String, voices: List<SkazVoice>): String {
        prefs.getString(personaId, null)?.let { chosen -> if (voices.any { it.name == chosen }) return chosen }
        if (personaId != IpcConstants.Voices.DED_MOROZ) return AS_IN_SKAZ
        // Father Frost is not a woman, unless the owner has decided so.
        val host = prefs.getString(IpcConstants.Voices.TAMADA, null)
        return voices.firstOrNull { it.gender == "m" && it.name != host }?.name
            ?: voices.firstOrNull { it.gender == "m" }?.name
            ?: voiceOf(IpcConstants.Voices.TAMADA, voices)
    }

    fun set(personaId: String, voiceName: String) = prefs.edit().putString(personaId, voiceName).apply()

    private val known = mutableMapOf<String, SkazVoice>()

    fun learn(voices: List<SkazVoice>) = voices.forEach { known[it.name] = it }

    /** «Skaz Мультиголос» gives every character of a book its own voice, which a host does not need. */
    fun named(names: List<String>): List<SkazVoice> {
        val own = names.filterNot { it.startsWith("Skaz ") }.distinct()
        return listOf(SkazVoice(AS_IN_SKAZ, "Как выбрано в Skaz")) +
            own.map { known[it] ?: SkazVoice(it, plainTitle(it), plainGender(it)) }.sortedBy { it.title.lowercase() }
    }

    private fun plainTitle(name: String) =
        name.substringAfter("-supertonic-").removePrefix("my_").replace('_', ' ').replaceFirstChar { it.uppercase() }

    /** «M1» and «F3» say it themselves. */
    private fun plainGender(name: String): String {
        val match = Regex("([MF])\\d").matchEntire(name.substringAfter("-supertonic-")) ?: return ""
        return match.groupValues[1].lowercase()
    }

    companion object {
        const val AS_IN_SKAZ = "Skaz Один голос"
    }
}
