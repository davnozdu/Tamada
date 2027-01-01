package ru.tamada.app.domain

import org.junit.Assert.assertEquals
import org.junit.Test

class OfflineAnswerJudgeTest {
    private fun verdict(spoken: String, answer: String?, category: GameCategory = GameCategory.TRUTH_OR_FAKE) =
        OfflineAnswerJudge.judge(spoken, GameCard("t", category, "?", answer)).first

    @Test
    fun dontBelieveIsNotBelieve() {
        assertEquals(AnswerVerdict.WRONG, verdict("не верю", "ПРАВДА! Так и есть."))
        assertEquals(AnswerVerdict.CORRECT, verdict("верю", "ПРАВДА! Так и есть."))
        assertEquals(AnswerVerdict.CORRECT, verdict("не верю", "НЕПРАВДА! Его рост был 168 см."))
        assertEquals(AnswerVerdict.WRONG, verdict("Правда", "ЛОЖЬ! Замерзает при минус 24."))
    }

    @Test
    fun fakeButtonsAndOtherLanguages() {
        assertEquals(AnswerVerdict.CORRECT, verdict("Not Fake", "ПРАВДА!"))
        assertEquals(AnswerVerdict.CORRECT, verdict("Fake", "[RU] ЛОЖЬ / [EN] FALSE"))
        assertEquals(AnswerVerdict.WRONG, verdict("niet waar", "[NL] WAAR / [EN] TRUE"))
        assertEquals(AnswerVerdict.CORRECT, verdict("není pravda", "ФЕЙК!"))
    }

    @Test
    fun namedAnswersAreRecognised() {
        assertEquals(AnswerVerdict.CORRECT, verdict("это Венера", "Венера! На ней Солнце встаёт на западе.", GameCategory.SOLO_TRIVIA))
        assertEquals(AnswerVerdict.CORRECT, verdict("один дома", "«Один дома»!", GameCategory.GUESS_MOVIE))
        assertEquals(AnswerVerdict.CORRECT, verdict("Die Hard", "Крепкий орешек / Die Hard", GameCategory.GUESS_MOVIE))
        assertEquals(AnswerVerdict.CORRECT, verdict("наверное чемодан", "Загаданное слово: ЧЕМОДАН (или загранпаспорт).", GameCategory.TWENTY_QUESTIONS))
        assertEquals(AnswerVerdict.NEUTRAL, verdict("Марс", "Венера! На ней Солнце встаёт на западе.", GameCategory.SOLO_TRIVIA))
    }

    @Test
    fun everyBuiltInTrueFalseCardIsScored() {
        PartyGamesCatalog.allCards.filter { it.category == GameCategory.TRUTH_OR_FAKE }.forEach { card ->
            val isTrue = card.answerOrHint!!.startsWith("ПРАВДА")
            val right = if (isTrue) "верю" else "не верю"
            val wrong = if (isTrue) "не верю" else "верю"
            assertEquals(card.id, AnswerVerdict.CORRECT, OfflineAnswerJudge.judge(right, card).first)
            assertEquals(card.id, AnswerVerdict.WRONG, OfflineAnswerJudge.judge(wrong, card).first)
        }
    }
}
