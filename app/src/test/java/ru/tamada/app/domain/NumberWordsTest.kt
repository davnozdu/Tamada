package ru.tamada.app.domain

import org.junit.Assert.assertEquals
import org.junit.Test

class NumberWordsTest {
    @Test
    fun everyNumberIsUnderstoodInEveryLanguage() {
        PartyLanguage.entries.forEach { lang ->
            (0..199).filter { it != 1 }.forEach { n ->
                NumberWords.of(n, lang).forEach { assertEquals("$lang $it", listOf(n), NumberWords.saidIn(it, listOf(lang))) }
                assertEquals(listOf(n), NumberWords.saidIn("$n.", listOf(lang)))
            }
        }
    }

    @Test
    fun hostSaysNumbersProperly() {
        fun said(n: Int) = PartyLanguage.entries.map { NumberWords.of(n, it).first() }
        assertEquals(listOf("сорок два", "forty two", "čtyřicet dva", "zweiundvierzig", "tweeënveertig"), said(42))
        assertEquals(listOf("двадцать один", "twenty one", "dvacet jedna", "einundzwanzig", "eenentwintig"), said(21))
        assertEquals(listOf("сто семь", "one hundred seven", "sto sedm", "hundertsieben", "honderdzeven"), said(107))
    }

    @Test
    fun numbersAreFoundInASentence() {
        assertEquals(listOf(17, 25, 42), NumberWords.saidIn("17 плюс двадцать пять — сорок два", listOf(PartyLanguage.RU)))
        assertEquals(listOf(142), NumberWords.saidIn("That's one hundred and forty-two!", listOf(PartyLanguage.EN)))
        assertEquals(listOf(42), NumberWords.saidIn("dvaačtyřicet", listOf(PartyLanguage.CS)))
        assertEquals(listOf(42), NumberWords.saidIn("Zwei und vierzig", listOf(PartyLanguage.DE)))
        assertEquals(listOf(18), NumberWords.saidIn("dat is acht tien", listOf(PartyLanguage.NL)))
        assertEquals(emptyList<Int>(), NumberWords.saidIn("dat is een moeilijke", listOf(PartyLanguage.NL)))
    }

    /** What TinyASR really wrote. */
    @Test
    fun numbersWrittenHalfInDigitsAreUnderstood() {
        mapOf("42 en veertig" to 42, "7 en vijftig." to 57, "54 of vijftig" to 54, "85 en tachtig" to 85, "Zeven en vijftig." to 57)
            .forEach { (text, n) -> assertEquals(text, listOf(n), NumberWords.saidIn(text, listOf(PartyLanguage.NL))) }
        assertEquals(listOf(94), NumberWords.saidIn("Девяносто 4.", listOf(PartyLanguage.RU)))
        assertEquals(listOf(142), NumberWords.saidIn("Сто 42", listOf(PartyLanguage.RU)))
        assertEquals(listOf(2, 40), NumberWords.saidIn("Не 2, а 40", listOf(PartyLanguage.RU)))
        assertEquals(listOf(40, 20, 60), NumberWords.saidIn("40 plus 20 ist 60", listOf(PartyLanguage.DE)))
    }
}
