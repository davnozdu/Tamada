package ru.tamada.app.storage

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import ru.tamada.app.FakeContext
import ru.tamada.app.domain.EventCard
import ru.tamada.app.domain.Guest
import java.io.File
import java.nio.charset.Charset

class StorageTest {
    @get:Rule val tmp = TemporaryFolder()
    private lateinit var storage: EventStorage

    @Before
    fun setUp() {
        storage = EventStorage(FakeContext(tmp.root))
    }

    @Test
    fun eventSurvivesARoundTrip() {
        val event = EventCard(title = "Новый год", guests = listOf(Guest(name = "Анна", telegramChatId = "42", isDj = true)))
        storage.saveEvent(event)
        val loaded = storage.loadAllEvents().single()
        assertEquals(event.plan, loaded.plan)
        assertEquals(event.createdAtMs, loaded.createdAtMs)
        assertEquals("42", loaded.guests.single().telegramChatId)
        assertTrue(File(tmp.root, "files/events").listFiles()!!.none { it.name.endsWith(".tmp") })
    }

    @Test
    fun onlyEventCardsAreImported() {
        assertTrue(storage.importEventFromJson("{}").isFailure)
        assertTrue(storage.importEventFromJson("не json").isFailure)
        assertTrue(storage.loadAllEvents().isEmpty())
    }

    @Test
    fun samplesOfAnotherPhoneAreNotClaimed() {
        val exported = storage.exportEventToFile(
            EventCard(guests = listOf(Guest(name = "Анна", voiceEnrolled = true, voiceSamplePath = "/other/phone.ogg")))
        )
        val guest = storage.importEventFromJson(exported.readText()).getOrThrow().guests.single()
        assertFalse(guest.voiceEnrolled)
        assertNull(guest.voiceSamplePath)
    }

    @Test
    fun retypedNameKeepsWhatIsKnownAboutTheGuest() {
        storage.upsertGuestInDirectory(Guest(name = "Анна", telegramChatId = "42", voiceEnrolled = true))
        storage.upsertGuestInDirectory(Guest(name = "анна", preferredDrink = "Чай"))
        val anna = storage.loadGuestDirectory().single()
        assertEquals("42", anna.telegramChatId)
        assertEquals("Чай", anna.preferredDrink)
        assertTrue(anna.voiceEnrolled)
    }

    @Test
    fun oldRussianBooksAreReadable() {
        val text = "Война и мир. Том первый."
        assertEquals(text, KnowledgeSourceManager.decodeText(text.toByteArray(Charset.forName("windows-1251"))))
        assertEquals(text, KnowledgeSourceManager.decodeText(text.toByteArray()))
        assertEquals(text, KnowledgeSourceManager.decodeText(("\uFEFF$text").toByteArray()))
    }
}
