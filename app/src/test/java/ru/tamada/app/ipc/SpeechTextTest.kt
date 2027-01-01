package ru.tamada.app.ipc

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SpeechTextTest {
    @Test
    fun emojiAndMarkdownAreNotReadAloud() {
        assertEquals("Внимание, друзья! 5 минут!", SpeechText.clean("🥂 Внимание, **друзья**! 5 минут! 🇷🇺❤️"))
        assertEquals("Итоги:\nАнна — мастер", SpeechText.clean("🏆 Итоги:\n• Анна — мастер"))
        assertEquals("Минус 24 °C, дом № 5", SpeechText.clean("Минус 24 °C, дом № 5"))
    }

    @Test
    fun everyLanguageGetsItsOwnVoice() {
        val s = SpeechText.segments("Отвечает Анна! [RU] Столица? / [EN] Capital? / [CS] Hlavní město?")
        assertEquals(listOf("ru-RU", "ru-RU", "en-US", "cs-CZ"), s.map { it.languageTag })
        assertEquals(listOf("Отвечает Анна!", "Столица?", "Capital?", "Hlavní město?"), s.map { it.text })
    }

    @Test
    fun untaggedTextIsMatchedByScript() {
        assertEquals("ru-RU", SpeechText.segments("Смотрим Die Hard сегодня вечером").single().languageTag)
        assertEquals("nl-NL", SpeechText.segments("Goedenavond allemaal!", "nl-NL").single().languageTag)
        assertTrue(SpeechText.segments("🥂🎉").isEmpty())
    }
}
