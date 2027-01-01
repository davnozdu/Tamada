package ru.tamada.app.ipc

import org.junit.Assert.assertEquals
import org.junit.Test
import ru.tamada.app.FakePrefs
import ru.tamada.ipc.IpcConstants.MusicMoods
import ru.tamada.ipc.IpcConstants.Voices.DED_MOROZ
import ru.tamada.ipc.IpcConstants.Voices.TAMADA

class VoiceCastingTest {
    private val casting = VoiceCasting(FakePrefs())
    private val installed = listOf("Skaz Мультиголос", "Skaz Один голос", "ru-supertonic-F3", "ru-supertonic-M1", "ru-supertonic-my_Виктор")

    @Test
    fun `the host speaks as chosen in Skaz and Father Frost with a man's voice`() {
        val voices = casting.named(installed)
        assertEquals("Skaz Один голос", casting.voiceOf(TAMADA, voices))
        assertEquals("ru-supertonic-M1", casting.voiceOf(DED_MOROZ, voices))
    }

    @Test
    fun `Father Frost and the host differ when there is a choice`() {
        val voices = casting.named(installed + "ru-supertonic-M2")
        casting.set(TAMADA, "ru-supertonic-M1")
        assertEquals("ru-supertonic-M2", casting.voiceOf(DED_MOROZ, voices))
    }

    @Test
    fun `a chosen voice that was deleted in Skaz is not asked for`() {
        casting.set(TAMADA, "ru-supertonic-my_Виктор")
        assertEquals("ru-supertonic-my_Виктор", casting.voiceOf(TAMADA, casting.named(installed)))
        assertEquals("Skaz Один голос", casting.voiceOf(TAMADA, casting.named(installed - "ru-supertonic-my_Виктор")))
    }

    @Test
    fun `without men's voices Father Frost speaks like the host`() {
        assertEquals("Skaz Один голос", casting.voiceOf(DED_MOROZ, casting.named(listOf("ru-supertonic-F3"))))
    }

    @Test
    fun `names from Skaz replace those guessed from the voice`() {
        assertEquals(listOf("Как выбрано в Skaz", "F3", "M1", "Виктор"), casting.named(installed).map { it.title })
        casting.learn(listOf(SkazVoice("ru-supertonic-F3", "Света", "f")))
        assertEquals("Света", casting.named(installed).single { it.name == "ru-supertonic-F3" }.title)
    }

    @Test
    fun `carols are for the holidays only`() {
        assertEquals("newyear", SkazBridge.themesFor(MusicMoods.JOYFUL_PARTY, 12).first())
        assertEquals("newyear", SkazBridge.themesFor(MusicMoods.JOYFUL_PARTY, 1).first())
        for (mood in listOf(MusicMoods.JOYFUL_PARTY, MusicMoods.COZY_FESTIVE, MusicMoods.DANCE_ENERGY, MusicMoods.KIDS_FUN)) {
            val themes = SkazBridge.themesFor(mood, 7)
            assertEquals(mood, emptyList<String>(), themes.filter { it == "newyear" || it == "winter" })
        }
    }
}
