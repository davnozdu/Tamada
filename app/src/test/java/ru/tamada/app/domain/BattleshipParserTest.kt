package ru.tamada.app.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BattleshipParserTest {
    private fun parse(s: String) = VoiceBattleshipEngine.parseCoordinate(s)

    @Test
    fun plainCoordinates() {
        assertEquals(2 to 1, parse("Б3"))
        assertEquals(2 to 1, parse("б 3"))
        assertEquals(2 to 1, parse("B3"))
        assertEquals(4 to 4, parse("д-5"))
    }

    @Test
    fun lettersInOtherWordsAreIgnored() {
        assertEquals(2 to 1, parse("стреляю в Б3"))
        assertEquals(0 to 0, parse("давай А1"))
    }

    @Test
    fun spokenLettersAndNumbers() {
        assertEquals(2 to 1, parse("бэ три"))
        assertEquals(1 to 2, parse("вэ два"))
        assertEquals(0 to 0, parse("а один"))
    }

    @Test
    fun ordinarySpeechIsNotAShot() {
        assertNull(parse("давайте выпьем 2 бокала"))
        assertNull(parse("мне завтра к 5 часам"))
        assertNull(parse("приходите в три часа"))
        assertNull(parse("а один из нас спит"))
        assertNull(parse("Б9"))
    }
}
