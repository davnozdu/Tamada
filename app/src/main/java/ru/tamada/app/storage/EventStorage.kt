package ru.tamada.app.storage

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import ru.tamada.app.domain.CompanionInitiative
import ru.tamada.app.domain.DrinkInventoryItem
import ru.tamada.app.domain.EventCard
import ru.tamada.app.domain.Guest
import ru.tamada.app.domain.GuestMood
import ru.tamada.app.domain.GuestTemperament
import ru.tamada.app.domain.PacingMode
import ru.tamada.app.domain.PartyAtmosphere
import ru.tamada.app.domain.PartyLanguage
import ru.tamada.app.domain.PartyOccasion
import ru.tamada.app.domain.PartyPlan
import ru.tamada.app.domain.ScenarioSettings
import ru.tamada.app.domain.SoloProfile
import ru.tamada.app.domain.ToastFrequency
import ru.tamada.app.remote.PinGate
import java.io.File
import java.util.UUID

/**
 * Local JSON persistence for:
 * 1) Event Cards (auto-saved under filesDir/events/<id>.json + JSON export/import)
 * 2) Permanent Reusable Guest Directory (filesDir/guests_directory.json)
 */
class EventStorage(private val context: Context) {

    private val prefs = context.getSharedPreferences("tamada_events_meta", Context.MODE_PRIVATE)
    private val eventsDir = File(context.filesDir, "events").apply { mkdirs() }
    private val guestDirFile = File(context.filesDir, "guests_directory.json")
    private val soloProfileFile = File(context.filesDir, "solo_profile.json")

    fun saveSoloProfile(profile: SoloProfile) {
        val obj = JSONObject().apply {
            put("name", profile.name)
            put("age", profile.age)
            put("birthday", profile.birthday)
            put("eveningStyle", profile.eveningStyle)
            put("characterAndTopics", profile.characterAndTopics)
        }
        runCatching { soloProfileFile.writeAtomically(obj.toString(2)) }
    }

    fun loadSoloProfile(): SoloProfile {
        if (!soloProfileFile.exists()) return SoloProfile()
        return runCatching {
            val obj = JSONObject(soloProfileFile.readText(Charsets.UTF_8))
            SoloProfile(
                name = obj.optString("name", ""),
                age = obj.optString("age", ""),
                birthday = obj.optString("birthday", ""),
                eveningStyle = obj.optString("eveningStyle", ""),
                characterAndTopics = obj.optString("characterAndTopics", "")
            )
        }.getOrDefault(SoloProfile())
    }

    fun getActiveEventId(): String? = prefs.getString("active_event_id", null)

    fun setActiveEventId(id: String) {
        prefs.edit().putString("active_event_id", id).apply()
    }

    fun saveEvent(event: EventCard) {
        val updated = event.copy(updatedAtMs = System.currentTimeMillis())
        val file = File(eventsDir, "${updated.id}.json")
        runCatching {
            file.writeAtomically(eventToJson(updated).toString(2))
            setActiveEventId(updated.id)
        }
    }

    fun loadAllEvents(): List<EventCard> {
        val files = eventsDir.listFiles { f -> f.extension == "json" } ?: return emptyList()
        return files.mapNotNull { f ->
            runCatching { eventFromJson(JSONObject(f.readText(Charsets.UTF_8))) }.getOrNull()
        }.sortedByDescending { it.updatedAtMs }
    }

    fun deleteEvent(eventId: String) {
        loadAllEvents().firstOrNull { it.id == eventId }?.let { exportFile(it).delete() }
        File(eventsDir, "$eventId.json").delete()
    }

    private fun exportFile(event: EventCard): File {
        val safeName = event.title.replace(Regex("[^a-zA-Zа-яА-Я0-9_-]"), "_").take(32).ifBlank { "event" }
        return File(File(context.cacheDir, "updates"), "tamada_${safeName}.json")
    }

    /** The PIN stays the same through the evening, so a restarted broadcast does not cut the remotes off. */
    fun remotePin(eventId: String): String {
        val stored = prefs.getString("remote_pin", null)?.split(':')
        if (stored?.size == 2 && stored[0] == eventId) return stored[1]
        return PinGate.newPin().also { prefs.edit().putString("remote_pin", "$eventId:$it").apply() }
    }

    fun exportEventToFile(event: EventCard): File {
        val file = exportFile(event)
        file.parentFile?.mkdirs()
        file.writeText(eventToJson(event).toString(2), Charsets.UTF_8)
        return file
    }

    fun importEventFromJson(rawJson: String): Result<EventCard> = runCatching {
        val json = JSONObject(rawJson)
        require(json.has("plan") && json.has("guests")) { "это не карточка мероприятия Тамады" }
        val parsed = eventFromJson(json)
        val imported = parsed.copy(
            id = UUID.randomUUID().toString(),
            updatedAtMs = System.currentTimeMillis(),
            // Voice and face samples stayed on the phone the card was exported from.
            guests = parsed.guests.map {
                it.withoutSamples()
            }
        )
        saveEvent(imported)
        imported.guests.forEach { upsertGuestInDirectory(it) }
        imported
    }

    // === Permanent Guest Directory ===

    fun loadGuestDirectory(): List<Guest> {
        if (!guestDirFile.exists()) return emptyList()
        return runCatching {
            val arr = JSONArray(guestDirFile.readText(Charsets.UTF_8))
            buildList {
                for (i in 0 until arr.length()) {
                    add(guestFromJson(arr.getJSONObject(i)))
                }
            }
        }.getOrDefault(emptyList())
    }

    fun upsertGuestInDirectory(guest: Guest) {
        val current = loadGuestDirectory().toMutableList()
        val idx = current.indexOfFirst {
            it.id == guest.id || it.name.equals(guest.name, ignoreCase = true)
        }
        val clean = guest.copy(isPresent = true, toastsCount = 0, mood = GuestMood.ACTIVE)
        if (idx >= 0) {
            // Adding a familiar name by hand must not erase the Telegram, voice and face already on file.
            val known = current[idx]
            current[idx] = clean.copy(
                telegramChatId = clean.telegramChatId ?: known.telegramChatId,
                voiceEnrolled = clean.voiceEnrolled || known.voiceEnrolled,
                voiceSamplePath = clean.voiceSamplePath ?: known.voiceSamplePath,
                faceCaptured = clean.faceCaptured || known.faceCaptured,
                facePhotoPath = clean.facePhotoPath ?: known.facePhotoPath
            )
        } else {
            current.add(clean)
        }
        writeGuestDirectory(current)
    }

    private fun writeGuestDirectory(guests: List<Guest>) {
        val arr = JSONArray()
        guests.forEach { arr.put(guestToJson(it)) }
        runCatching { guestDirFile.writeAtomically(arr.toString(2)) }
    }

    /**
     * Erases the voice and face samples of [guests] who are in no remaining event; their names stay in the directory.
     * @return ids of the guests whose samples are gone
     */
    fun forgetSamplesOf(guests: List<Guest>): Set<String> {
        val stillInvited = loadAllEvents().flatMap { it.guests }.map { it.id }.toSet()
        val gone = guests.filter { it.id !in stillInvited }
        if (gone.isEmpty()) return emptySet()
        val ids = gone.map { it.id }.toSet()
        // The name decides too: a guest added by hand takes over the samples already on file for that name.
        val (forgotten, kept) = loadGuestDirectory().partition { it.id in ids }
        val inUse = (kept + loadAllEvents().flatMap { it.guests }).flatMap { it.samplePaths() }.toSet()
        (gone + forgotten).flatMap { it.samplePaths() }.filter { it !in inUse }.forEach { File(it).delete() }
        writeGuestDirectory(
            loadGuestDirectory().map { g ->
                if (g.id in ids && g.samplePaths().none { it in inUse }) g.withoutSamples() else g
            }
        )
        return ids
    }

    private fun Guest.samplePaths() = listOfNotNull(voiceSamplePath, facePhotoPath)

    private fun Guest.withoutSamples() =
        copy(voiceEnrolled = false, faceCaptured = false, voiceSamplePath = null, facePhotoPath = null)

    // === JSON Serialization ===

    private fun eventToJson(e: EventCard): JSONObject = JSONObject().apply {
        put("id", e.id)
        put("title", e.title)
        put("createdAtMs", e.createdAtMs)
        put("updatedAtMs", e.updatedAtMs)
        put("plan", planToJson(e.plan))
        put("guests", JSONArray().apply { e.guests.forEach { put(guestToJson(it)) } })
    }

    private fun eventFromJson(obj: JSONObject): EventCard {
        val guestsArr = obj.optJSONArray("guests") ?: JSONArray()
        val guests = buildList {
            for (i in 0 until guestsArr.length()) {
                add(guestFromJson(guestsArr.getJSONObject(i)))
            }
        }
        return EventCard(
            id = obj.optString("id").ifBlank { UUID.randomUUID().toString() },
            title = obj.optString("title", "Мероприятие"),
            createdAtMs = obj.optLong("createdAtMs", System.currentTimeMillis()),
            updatedAtMs = obj.optLong("updatedAtMs", System.currentTimeMillis()),
            plan = obj.optJSONObject("plan")?.let { planFromJson(it) } ?: PartyPlan(),
            guests = guests
        )
    }

    private fun planToJson(p: PartyPlan): JSONObject = JSONObject().apply {
        put("title", p.title)
        put("durationMinutes", p.durationMinutes)
        put("tableMenuText", p.tableMenuText)
        put("pacingMode", p.pacingMode.name)
        put("drinks", JSONArray().apply {
            p.drinks.forEach { d ->
                put(JSONObject().apply {
                    put("id", d.id)
                    put("name", d.name)
                    put("totalBottles", d.totalBottles)
                    put("servingsPerBottle", d.servingsPerBottle)
                    put("consumedServings", d.consumedServings)
                })
            }
        })
        put("scenario", JSONObject().apply {
            val s = p.scenario
            put("occasion", s.occasion.name)
            put("atmosphere", s.atmosphere.name)
            put("enableToasts", s.enableToasts)
            put("toastIntervalMinutes", s.toastIntervalMinutes)
            put("randomToastInterval", s.randomToastInterval)
            put("toastFrequency", s.toastFrequency.name)
            put("soloInitiativeEnabled", s.soloInitiativeEnabled)
            put("soloInitiativeMinutes", s.soloInitiativeMinutes)
            put("companionInitiative", s.companionInitiative.name)
            put("soloAskEmotionsAndNews", s.soloAskEmotionsAndNews)
            put("soloKeepConversation", s.soloKeepConversation)
            put("soloSuggestGames", s.soloSuggestGames)
            put("languages", JSONArray(s.languages.map { it.name }))
            put("isAdult18Plus", s.isAdult18Plus)
            put("allowSpicyJokes", s.allowSpicyJokes)
            put("allowProfanity", s.allowProfanity)
            put("allowMusicAndDance", s.allowMusicAndDance)
            put("hasGifts", s.hasGifts)
            put("customDescription", s.customDescription)
            put("scenarioScript", s.scenarioScript)
        })
    }

    private fun planFromJson(obj: JSONObject): PartyPlan {
        val drinksArr = obj.optJSONArray("drinks")
        val drinks = if (drinksArr != null) {
            buildList {
                for (i in 0 until drinksArr.length()) {
                    val d = drinksArr.getJSONObject(i)
                    add(
                        DrinkInventoryItem(
                            id = d.optString("id", UUID.randomUUID().toString()),
                            name = d.optString("name", "Напиток"),
                            totalBottles = d.optInt("totalBottles", 1),
                            servingsPerBottle = d.optInt("servingsPerBottle", 5),
                            consumedServings = d.optInt("consumedServings", 0)
                        )
                    )
                }
            }
        } else {
            PartyPlan().drinks
        }

        val sObj = obj.optJSONObject("scenario")
        // Until 0.30 the format of the evening was a question of its own, and these two answers changed it.
        val occasionByFormat = when (obj.optString("mode")) {
            "SOLO_COMPANION" -> PartyOccasion.SOLO_EVENING
            "KIDS" -> PartyOccasion.KIDS_PARTY
            else -> null
        }
        val scenario = if (sObj != null) {
            ScenarioSettings(
                occasion = occasionByFormat ?: enumOrDefault(sObj.optString("occasion"), PartyOccasion.OLD_FRIENDS),
                atmosphere = enumOrDefault(sObj.optString("atmosphere"), PartyAtmosphere.JOYFUL),
                enableToasts = sObj.optBoolean("enableToasts", false),
                toastIntervalMinutes = sObj.optInt("toastIntervalMinutes", 20).coerceIn(5, 60),
                randomToastInterval = sObj.optBoolean("randomToastInterval", true),
                toastFrequency = enumOrDefault(sObj.optString("toastFrequency"), ToastFrequency.NONE),
                soloInitiativeEnabled = sObj.optBoolean("soloInitiativeEnabled", true),
                soloInitiativeMinutes = sObj.optInt("soloInitiativeMinutes", 5).coerceIn(2, 20),
                companionInitiative = enumOrDefault(sObj.optString("companionInitiative"), CompanionInitiative.BALANCED),
                soloAskEmotionsAndNews = sObj.optBoolean("soloAskEmotionsAndNews", true),
                soloKeepConversation = sObj.optBoolean("soloKeepConversation", true),
                soloSuggestGames = sObj.optBoolean("soloSuggestGames", true),
                languages = sObj.optJSONArray("languages")?.let { arr ->
                    buildList {
                        for (i in 0 until arr.length()) {
                            runCatching { PartyLanguage.valueOf(arr.getString(i)) }.getOrNull()?.let { add(it) }
                        }
                    }.ifEmpty { listOf(PartyLanguage.RU) }
                } ?: listOf(PartyLanguage.RU),
                isAdult18Plus = sObj.optBoolean("isAdult18Plus", false),
                allowSpicyJokes = sObj.optBoolean("allowSpicyJokes", false),
                allowProfanity = sObj.optBoolean("allowProfanity", false),
                allowMusicAndDance = sObj.optBoolean("allowMusicAndDance", true),
                hasGifts = sObj.optBoolean("hasGifts", true),
                customDescription = sObj.optString("customDescription", ""),
                scenarioScript = sObj.optString("scenarioScript", "")
            )
        } else {
            ScenarioSettings(occasion = occasionByFormat ?: PartyOccasion.OLD_FRIENDS)
        }

        return PartyPlan(
            title = obj.optString("title", "Новогодний вечер"),
            durationMinutes = obj.optInt("durationMinutes", 180).coerceIn(60, 480),
            drinks = drinks,
            tableMenuText = obj.optString("tableMenuText", ""),
            pacingMode = enumOrDefault(obj.optString("pacingMode"), PacingMode.NORMAL),
            scenario = scenario
        )
    }

    private fun guestToJson(g: Guest): JSONObject = JSONObject().apply {
        put("id", g.id)
        put("name", g.name)
        put("isChild", g.isChild)
        put("isPresent", g.isPresent)
        put("isModerator", g.isModerator)
        put("isDj", g.isDj)
        put("drinksAlcohol", g.drinksAlcohol)
        put("preferredDrink", g.preferredDrink)
        put("temperament", g.temperament.name)
        put("likesToasts", g.likesToasts)
        put("likesDancing", g.likesDancing)
        put("likesSpotlight", g.likesSpotlight)
        put("characterNote", g.characterNote)
        put("toastsCount", g.toastsCount)
        put("mood", g.mood.name)
        put("voiceEnrolled", g.voiceEnrolled)
        put("faceCaptured", g.faceCaptured)
        if (g.voiceSamplePath != null) put("voiceSamplePath", g.voiceSamplePath)
        if (g.facePhotoPath != null) put("facePhotoPath", g.facePhotoPath)
        if (g.telegramChatId != null) put("telegramChatId", g.telegramChatId)
    }

    private fun guestFromJson(obj: JSONObject): Guest = Guest(
        id = obj.optString("id", UUID.randomUUID().toString()),
        name = obj.optString("name", "Гость"),
        isChild = obj.optBoolean("isChild", false),
        isPresent = obj.optBoolean("isPresent", true),
        isModerator = obj.optBoolean("isModerator", false),
        isDj = obj.optBoolean("isDj", false),
        drinksAlcohol = obj.optBoolean("drinksAlcohol", true),
        preferredDrink = obj.optString("preferredDrink", "Вино"),
        temperament = enumOrDefault(obj.optString("temperament"), GuestTemperament.BALANCED),
        likesToasts = obj.optBoolean("likesToasts", true),
        likesDancing = obj.optBoolean("likesDancing", true),
        likesSpotlight = obj.optBoolean("likesSpotlight", true),
        characterNote = obj.optString("characterNote", ""),
        toastsCount = obj.optInt("toastsCount", 0),
        mood = enumOrDefault(obj.optString("mood"), GuestMood.ACTIVE),
        voiceEnrolled = obj.optBoolean("voiceEnrolled", false),
        faceCaptured = obj.optBoolean("faceCaptured", false),
        voiceSamplePath = obj.optString("voiceSamplePath", "").ifBlank { null },
        facePhotoPath = obj.optString("facePhotoPath", "").ifBlank { null },
        telegramChatId = obj.optString("telegramChatId", "").ifBlank { null }
    )

    private inline fun <reified T : Enum<T>> enumOrDefault(name: String, default: T): T {
        return runCatching { enumValueOf<T>(name) }.getOrDefault(default)
    }
}
