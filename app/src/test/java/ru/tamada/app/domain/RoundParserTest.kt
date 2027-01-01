package ru.tamada.app.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RoundParserTest {
    @Test
    fun yearAtTheStartOfAQuestionSurvives() {
        val rounds = RoundParser.parsePack("1. 1912 год: какой корабль утонул? | «Титаник»\n1961 год прославил кого? | Гагарин")
        assertEquals("1912 год: какой корабль утонул?", rounds[0].prompt)
        assertEquals("1961 год прославил кого?", rounds[1].prompt)
        assertEquals("Гагарин", rounds[1].answer)
    }

    @Test
    fun introAndTableDecorationsAreNotRounds() {
        val reply = "Вот 2 раунда для вашей игры:\n| ВОПРОС | ОТВЕТ |\n|---|---|\n| **Сколько** сердец у осьминога? | Ответ: три |\n- Назови три вещи на пляже"
        val rounds = RoundParser.parsePack(reply)
        assertEquals(listOf("Сколько сердец у осьминога?", "Назови три вещи на пляже"), rounds.map { it.prompt })
        assertEquals(listOf("три", null), rounds.map { it.answer })
    }

    @Test
    fun singleRoundOnSeveralLanguages() {
        val r = RoundParser.parseSingle("[RU] Столица Чехии?\n[EN] Capital of Czechia?\nОтвет: Прага / Prague")
        assertEquals("[RU] Столица Чехии? [EN] Capital of Czechia?", r.prompt)
        assertEquals("Прага / Prague", r.answer)
        assertNull(RoundParser.parseSingle("Назови три фрукта!").answer)
    }
}
