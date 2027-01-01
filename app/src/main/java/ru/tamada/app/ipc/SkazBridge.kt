package ru.tamada.app.ipc

import android.content.Context
import android.os.Build
import android.os.ParcelFileDescriptor
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import ru.tamada.app.audio.LentSounds
import ru.tamada.ipc.IpcConstants
import java.io.IOException
import java.time.LocalDate

/** What Skaz lends besides its voice: music for the party and real recordings of applause, glasses and dice. */
class SkazBridge(private val context: Context, private val sounds: LentSounds) {

    class Info(val lendsMusic: Boolean)

    /** @param file an open track; whoever plays it closes it */
    class Track(val file: ParcelFileDescriptor, val title: String)

    private suspend fun ask(method: String, args: JSONObject = JSONObject()) =
        withContext(Dispatchers.IO) { HelperApp.SKAZ.call(context, method, args) }

    /** @return null for a Skaz that does not know Tamada yet: it speaks, and that is all */
    suspend fun info(): Info? = ask("info")?.takeIf { it.isOk }?.let { Info(lendsMusic = it.json.optInt("version") >= 2) }

    suspend fun voices(): List<SkazVoice> {
        val found = ask("voices")?.takeIf { it.isOk }?.json?.optJSONArray("voices") ?: return emptyList()
        return (0 until found.length()).mapNotNull { found.optJSONObject(it) }
            .map { SkazVoice(it.optString("voice"), it.optString("title"), it.optString("gender")) }
            .filter { it.name.isNotBlank() && it.title.isNotBlank() }
    }

    /** @param turn grows with every track, so the same one does not play over and over */
    suspend fun music(mood: String, turn: Int): Track? {
        val themes = themesFor(mood, LocalDate.now().monthValue)
        val answer = ask("music", JSONObject().put("themes", JSONArray(themes)).put("turn", turn)) ?: return null
        val file = answer.file()
        if (!answer.isOk || file == null) {
            Log.i(TAG, "no music: ${answer.error}")
            file?.close()
            return null
        }
        return Track(file, answer.json.optString("credit").substringBefore(", http").ifBlank { "музыка Skaz" })
    }

    /** Fetches the recordings that are not here yet; they stay, so the party needs neither Skaz nor the internet for them. */
    suspend fun borrowSounds() {
        for ((sfxId, wanted) in SOUNDS) {
            if (sounds.has(sfxId)) continue
            val answer = ask("sound", wanted()) ?: return
            val file = answer.file() ?: continue
            try {
                withContext(Dispatchers.IO) {
                    ParcelFileDescriptor.AutoCloseInputStream(file).use { sounds.keep(sfxId, answer.json.optLong("lead_ms", 800L), it) }
                }
            } catch (e: IOException) {
                Log.w(TAG, "$sfxId: ${e.message}")
            }
        }
    }

    private fun HelperApp.Answer.file(): ParcelFileDescriptor? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            extras.getParcelable("file", ParcelFileDescriptor::class.java)
        } else {
            @Suppress("DEPRECATION")
            extras.getParcelable("file")
        }

    companion object {
        private const val TAG = "SkazBridge"

        private fun cue(name: String): () -> JSONObject = { JSONObject().put("cue", name) }
        private fun event(kind: String, sound: String): () -> JSONObject = { JSONObject().put("kind", kind).put("sound", sound) }

        internal val SOUNDS: Map<String, () -> JSONObject> = mapOf(
            IpcConstants.Sfx.APPLAUSE to cue("аплодисменты"),
            IpcConstants.Sfx.GLASS_CLINK to cue("чокаются"),
            IpcConstants.Sfx.LAUGHTER to cue("смех"),
            IpcConstants.Sfx.CHEERS to cue("ура"),
            IpcConstants.Sfx.DRUMROLL to cue("барабанная дробь"),
            IpcConstants.Sfx.FANFARE to cue("фанфары"),
            IpcConstants.Sfx.MAGIC_CHIME to cue("волшебные искры"),
            IpcConstants.Sfx.DICE to event("dice_roll", "dice rolling and clicking on a wooden table"),
            IpcConstants.Sfx.COIN to event("coin_flip", "one coin flipped, spins and lands on a table")
        )

        /** Skaz's own names of its music, the most fitting first. */
        internal fun themesFor(mood: String, month: Int): List<String> {
            val isHoliday = month == 12 || month == 1
            return when (mood) {
                IpcConstants.MusicMoods.COZY_FESTIVE -> if (isHoliday) listOf("winter", "party", "warm") else listOf("party", "warm")
                IpcConstants.MusicMoods.KIDS_FUN -> if (isHoliday) listOf("fun", "newyear") else listOf("fun")
                IpcConstants.MusicMoods.DANCE_ENERGY -> if (isHoliday) listOf("newyear", "fun", "party") else listOf("fun", "party")
                else -> if (isHoliday) listOf("newyear", "party", "fun") else listOf("party", "fun")
            }
        }
    }
}
