package ru.tamada.app.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.tamada.app.domain.PartyLanguage.CS
import ru.tamada.app.domain.PartyLanguage.DE
import ru.tamada.app.domain.PartyLanguage.EN
import ru.tamada.app.domain.PartyLanguage.NL
import ru.tamada.app.domain.PartyLanguage.RU
import ru.tamada.app.ipc.SpeechText
import kotlin.random.Random

class WordGamesTest {
    private val all = PartyLanguage.entries
    private val games = WordGames(Random(1))

    private fun judge(card: GameCard, said: String, vararg languages: PartyLanguage, mayAskAgain: Boolean = true) =
        OfflineAnswerJudge.judge(said, card, languages.toList().ifEmpty { all }, mayAskAgain)

    @Test
    fun theWordBankIsCompleteAndUnambiguous() {
        WordTheme.entries.forEach { theme ->
            assertTrue("$theme", theme.words.size >= 15)
            all.forEach { lang ->
                assertTrue(theme.manyOf(lang).isNotBlank())
                val names = theme.words.flatMap { it.variants.getValue(lang) }
                assertTrue("$theme $lang", names.all { it.isNotBlank() && it == it.trim() })
                assertEquals("$theme $lang", names.size, names.map(AnswerMatcher::fold).toSet().size)
            }
        }
    }

    @Test
    fun everyWordOfAThemeIsCountedAsItself() {
        WordTheme.entries.forEach { theme ->
            theme.words.forEach { word ->
                all.forEach { lang ->
                    word.variants.getValue(lang).forEach {
                        assertEquals("$lang $it", listOf(word), WordCounter.namedIn(it, theme, listOf(lang)))
                    }
                }
            }
        }
    }

    @Test
    fun namesAreCountedOnceInAnyFormAndOrder() {
        fun named(said: String, theme: WordTheme, lang: PartyLanguage) = WordCounter.namedIn(said, theme, listOf(lang)).map { it.inLanguage(lang) }
        assertEquals(listOf("яблоко", "груша", "лимон"), named("Ну, яблоки, э-э, груша и ещё лимоны, яблоко.", WordTheme.FRUITS, RU))
        assertEquals(listOf("cat", "dog", "horse"), named("Cats, dogs and, um, horses.", WordTheme.ANIMALS, EN))
        assertEquals(listOf("цветная капуста", "капуста"), named("Цветная капуста, просто капуста.", WordTheme.VEGETABLES, RU))
        assertEquals(listOf("Velká Británie", "Česko"), named("Velká Británie, Česká republika", WordTheme.COUNTRIES, CS))
        assertEquals(emptyList<String>(), named("Я даже не знаю, что сказать.", WordTheme.FRUITS, RU))
    }

    @Test
    fun enoughThingsWinAndTooFewDoNot() {
        val card = games.nameMany(level = 0)
        val rule = card.polyglot!!.rule as AnswerRule.ManyOf
        all.forEach { lang ->
            val names = rule.theme.words.map { it.inLanguage(lang) }
            assertEquals(AnswerVerdict.CORRECT, judge(card, names.take(rule.goal).joinToString(", "), lang).verdict)
            assertEquals(AnswerVerdict.WRONG, judge(card, names.take(rule.goal - 1).joinToString(", "), lang).verdict)
        }
        val reply = judge(card, rule.theme.words.take(2).joinToString(" ") { it.inLanguage(RU) }, RU).reply
        assertTrue(reply, "Засчитано: 2" in reply)
    }

    @Test
    fun theWholeChainInTheRightOrderIsNeeded() {
        repeat(30) { n ->
            val card = WordGames(Random(n)).memory(level = n % 5)
            val lists = (card.polyglot!!.rule as AnswerRule.InOrder).words
            all.forEach { lang ->
                val words = lists.getValue(lang)
                assertEquals(3 + n % 5, words.size)
                assertEquals(AnswerVerdict.CORRECT, judge(card, words.joinToString(", "), lang).verdict)
                assertEquals(AnswerVerdict.CORRECT, judge(card, "Так, " + words.joinToString(" э-э "), lang).verdict)
                assertNull(judge(card, words.drop(1).joinToString(" "), lang).verdict)
                assertEquals(AnswerVerdict.WRONG, judge(card, words.drop(1).joinToString(" "), lang, mayAskAgain = false).verdict)
                assertEquals("$lang $words", AnswerVerdict.WRONG, judge(card, words.reversed().joinToString(" "), lang).verdict)
            }
        }
    }

    @Test
    fun theWordsToRememberAreOnlyHeard() {
        val card = games.memory(0).inLanguages(listOf(RU, EN))
        val word = (card.polyglot!!.rule as AnswerRule.InOrder).words.getValue(RU).first()
        assertTrue(word in card.prompt)
        assertFalse(word in card.screenPrompt)
        assertTrue(word in card.answerOrHint!!)
    }

    @Test
    fun theOddOneIsAcceptedAndNothingElse() {
        repeat(200) { n ->
            val card = WordGames(Random(n)).oddOne()
            val text = card.polyglot!!
            all.forEach { lang ->
                val odd = text.answers.getValue(lang).first()
                val others = (text.rule as AnswerRule.Named).decoys.getValue(lang)
                assertEquals("$odd of $others", AnswerVerdict.CORRECT, judge(card, "$odd.", lang).verdict)
                others.forEach { assertTrue("$it for $odd", judge(card, it, lang).verdict != AnswerVerdict.CORRECT) }
                assertTrue(judge(card, others.joinToString(" ") + " $odd", lang).verdict != AnswerVerdict.CORRECT)
            }
        }
    }

    @Test
    fun theLastNumberIsTheAnswer() {
        repeat(200) { n ->
            val card = WordGames(Random(n)).math(level = n % 6)
            val value = (card.polyglot!!.rule as AnswerRule.Number).value
            assertTrue("$value", value in 21..199 && value % 10 != 0)
            all.forEach { lang ->
                NumberWords.of(value, lang).forEach { assertEquals(it, AnswerVerdict.CORRECT, judge(card, it, lang).verdict) }
                assertEquals(AnswerVerdict.CORRECT, judge(card, "${NumberWords.of(77, lang).first()}… $value.", lang).verdict)
                assertEquals(AnswerVerdict.WRONG, judge(card, NumberWords.of(value - 1, lang).first(), lang).verdict)
            }
            assertNull(judge(card, "сейчас подумаю", RU).verdict)
        }
    }

    @Test
    fun theTranslationIsAskedOfWhoeverDoesNotSpeakTheLanguage() {
        repeat(200) { n ->
            val g = WordGames(Random(n))
            val alone = g.translator(inPlay = listOf(CS), atTable = listOf(CS, RU))
            assertEquals(RU, alone.answerIn)
            val shown = alone.inLanguages(listOf(CS))
            val word = alone.polyglot!!.answers.getValue(CS).first()
            assertFalse("the answer is in the question: ${shown.prompt}", word in shown.prompt)
            assertEquals(AnswerVerdict.CORRECT, judge(alone, word, CS).verdict)
            // The answer is read by a voice of its own language.
            assertEquals(listOf("cs-CZ", "ru-RU"), SpeechText.segments(shown.answerOrHint!!).map { it.languageTag })

            val table = g.translator(inPlay = listOf(RU, DE), atTable = listOf(RU, DE))
            assertTrue(table.answerIn in listOf(RU, DE))
            assertFalse("[${table.answerIn!!.code.uppercase()}]" in table.inLanguages(listOf(RU, DE)).prompt)
        }
        assertEquals(EN, games.translator(listOf(NL), listOf(NL)).answerIn)
        assertTrue(games.translator(listOf(EN), listOf(EN)).answerIn != EN)
    }

    @Test
    fun theRecognizerIsNotToldTheAnswer() {
        val translation = games.translator(listOf(RU), listOf(RU, EN))
        assertTrue(translation.wordsToExpect(EN).size > 10)
        assertTrue(games.oddOne().wordsToExpect(DE).size >= 4)
        assertTrue(games.math(0).wordsToExpect(DE).isEmpty())
        (PolyglotRounds.rounds + FolkRounds.rounds).filter { it.polyglot!!.rule is AnswerRule.Named }.forEach { card ->
            val others = card.wordsToExpect(CS) - card.polyglot!!.answers.getValue(CS).toSet()
            assertTrue(card.id, others.size >= 5)
        }
    }

    @Test
    fun roundsNeverRepeatTheirIdAndGetHarder() {
        val cards = List(20) { games.cards(listOf(RU), listOf(RU), level = 0) }.flatten()
        assertEquals(cards.size, cards.map { it.id }.toSet().size)
        assertEquals(GameCategory.entries.filter { it.madeByTamada } - GameCategory.TONGUE_TWISTERS, cards.map { it.category }.distinct())
        assertEquals(7, (games.memory(9).polyglot!!.rule as AnswerRule.InOrder).words.getValue(RU).size)
        assertEquals(9, (games.nameMany(9).polyglot!!.rule as AnswerRule.ManyOf).goal)
    }
}
