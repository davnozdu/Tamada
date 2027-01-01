package ru.tamada.app.storage

import android.content.ContextWrapper
import android.content.SharedPreferences
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.json.JSONObject
import ru.tamada.app.audio.CloudMusicService
import ru.tamada.app.audio.PlexConfig
import ru.tamada.app.domain.EventCard
import ru.tamada.app.domain.Guest
import ru.tamada.app.domain.PartyOccasion
import ru.tamada.app.domain.PartyPlan
import ru.tamada.app.domain.ScenarioSettings
import java.io.File
import java.lang.reflect.Proxy

class EventStorageTest {
    @get:Rule
    val tmp = TemporaryFolder()
    private lateinit var storage: EventStorage

    @Before
    fun setUp() {
        val prefs = memoryPrefs()
        storage = EventStorage(object : ContextWrapper(null) {
            override fun getFilesDir(): File = tmp.root
            override fun getCacheDir(): File = tmp.root
            override fun getSharedPreferences(name: String?, mode: Int): SharedPreferences = prefs
        })
    }

    private fun memoryPrefs(): SharedPreferences {
        val values = HashMap<String, String?>()
        val loader = javaClass.classLoader
        lateinit var editor: SharedPreferences.Editor
        editor = Proxy.newProxyInstance(loader, arrayOf(SharedPreferences.Editor::class.java)) { _, m, args ->
            if (m.name == "putString") values[args[0] as String] = args[1] as String?
            if (m.returnType == SharedPreferences.Editor::class.java) editor else if (m.name == "commit") true else null
        } as SharedPreferences.Editor
        return Proxy.newProxyInstance(loader, arrayOf(SharedPreferences::class.java)) { _, m, args ->
            when (m.name) {
                "getString" -> values[args[0] as String] ?: args[1]
                "edit" -> editor
                else -> null
            }
        } as SharedPreferences
    }

    private fun guest(id: String, name: String): Guest {
        val voice = File(tmp.root, "$id.m4a").apply { writeText("voice") }
        val face = File(tmp.root, "${id}_face.jpg").apply { writeText("face") }
        return Guest(
            id = id, name = name, voiceEnrolled = true, faceCaptured = true,
            voiceSamplePath = voice.absolutePath, facePhotoPath = face.absolutePath
        ).also { storage.upsertGuestInDirectory(it) }
    }

    private fun exists(id: String) = File(tmp.root, "$id.m4a").exists() && File(tmp.root, "${id}_face.jpg").exists()

    @Test
    fun samplesGoWithTheLastEventOfAGuestAndTheNameStays() {
        val once = guest("g1", "Аня")
        val regular = guest("g2", "Пётр")
        storage.saveEvent(EventCard(id = "e1", guests = listOf(once, regular)))
        storage.saveEvent(EventCard(id = "e2", guests = listOf(regular)))

        storage.deleteEvent("e1")
        assertEquals(setOf("g1"), storage.forgetSamplesOf(listOf(once, regular)))

        assertFalse(File(tmp.root, "g1.m4a").exists() || File(tmp.root, "g1_face.jpg").exists())
        assertTrue(exists("g2"))
        val directory = storage.loadGuestDirectory().associateBy { it.name }
        assertNull(directory.getValue("Аня").voiceSamplePath)
        assertFalse(directory.getValue("Аня").faceCaptured)
        assertTrue(directory.getValue("Пётр").voiceEnrolled)
    }

    @Test
    fun samplesSharedByNameWithAnotherEventSurvive() {
        val first = guest("g1", "Аня")
        storage.saveEvent(EventCard(id = "e1", guests = listOf(first)))
        // Added by hand under the same name: a new id, but the directory hands over the samples on file.
        val again = Guest(id = "g9", name = "Аня")
        storage.upsertGuestInDirectory(again)

        storage.forgetSamplesOf(listOf(again))

        assertTrue(exists("g1"))
        assertEquals(first.voiceSamplePath, storage.loadGuestDirectory().single().voiceSamplePath)
    }

    /** Until 0.30 a solo or a children's evening could be chosen as the format, next to quite another occasion. */
    @Test
    fun theOldFormatOfAnEveningBecomesItsOccasion() {
        fun occasionOf(mode: String): PartyOccasion {
            val file = storage.exportEventToFile(EventCard(id = "e1", plan = PartyPlan(scenario = ScenarioSettings(occasion = PartyOccasion.OLD_FRIENDS))))
            val old = JSONObject(file.readText())
            old.getJSONObject("plan").put("mode", mode)
            return storage.importEventFromJson(old.toString()).getOrThrow().plan.scenario.occasion
        }
        assertEquals(PartyOccasion.SOLO_EVENING, occasionOf("SOLO_COMPANION"))
        assertEquals(PartyOccasion.KIDS_PARTY, occasionOf("KIDS"))
        assertEquals(PartyOccasion.OLD_FRIENDS, occasionOf("ADULT"))
    }

    @Test
    fun exportedCopyIsErasedWithTheEvent() {
        val event = EventCard(id = "e1", title = "Юбилей")
        storage.saveEvent(event)
        val copy = storage.exportEventToFile(event)
        assertTrue(copy.exists())
        storage.deleteEvent("e1")
        assertFalse(copy.exists())
    }

    @Test
    fun remotePinLastsForOneEvent() {
        val pin = storage.remotePin("e1")
        assertEquals(pin, storage.remotePin("e1"))
        // A new evening gets a new PIN; 1 in 10 000 could coincide, so several are compared.
        assertTrue((2..6).map { storage.remotePin("e$it") }.toSet().size > 1)
    }

    @Test
    fun musicThatCoversTamadaIsNeverTheDefault() {
        assertEquals(CloudMusicService.NONE, CloudMusicService.default(PlexConfig()))
        assertEquals(CloudMusicService.NONE, CloudMusicService.default(PlexConfig(serverUrl = "http://plex")))
        assertEquals(CloudMusicService.PLEX, CloudMusicService.default(PlexConfig("http://plex", "t")))
    }
}
