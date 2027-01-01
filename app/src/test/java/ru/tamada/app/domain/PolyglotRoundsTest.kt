package ru.tamada.app.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.tamada.app.ipc.SpeechText

class PolyglotRoundsTest {
    private fun card(id: String) = PolyglotRounds.rounds.single { it.id == "poly_$id" }
    private fun verdict(id: String, said: String, mayAskAgain: Boolean = true) =
        OfflineAnswerJudge.judge(said, card(id), listOf(PartyLanguage.RU), mayAskAgain).verdict

    @Test
    fun everyRoundIsCompleteInEveryLanguage() {
        assertEquals(PolyglotRounds.rounds.size, PolyglotRounds.rounds.map { it.id }.toSet().size)
        PolyglotRounds.rounds.forEach { card ->
            val text = card.polyglot!!
            PartyLanguage.entries.forEach { lang ->
                assertTrue("${card.id} $lang", text.prompts.getValue(lang).isNotBlank())
                assertTrue("${card.id} $lang", text.answers.getValue(lang).all { it.isNotBlank() })
            }
        }
        val beliefs = PolyglotRounds.rounds.mapNotNull { it.polyglot!!.isTrue }
        assertTrue("true and false in balance", beliefs.count { it } in beliefs.size / 3..beliefs.size * 2 / 3)
    }

    @Test
    fun everyListedAnswerIsAcceptedAndOtherRoundsAnswersAreNot() {
        val quizzes = PolyglotRounds.rounds.filter { it.polyglot!!.isTrue == null }
        quizzes.forEach { card ->
            val own = card.polyglot!!.allAnswers
            own.forEach { assertEquals("${card.id}: $it", AnswerMatcher.Match.YES, AnswerMatcher.match(it, own)) }
            // «König» and «Honig» differ in one letter, but nobody takes honey for a king.
            quizzes.filter { it !== card && setOf(it.id, card.id) != setOf("poly_honey", "poly_lionking") }.flatMap { it.polyglot!!.allAnswers }.filter { it !in own }.forEach { foreign ->
                assertTrue("${card.id} took «$foreign»", AnswerMatcher.match(foreign, own) != AnswerMatcher.Match.YES)
            }
        }
    }

    /** What speech recognizers really wrote for spoken answers. */
    @Test
    fun slipsOfSpeechRecognitionAreForgiven() {
        assertEquals(AnswerVerdict.CORRECT, verdict("canberra", "Канбира"))
        assertEquals(AnswerVerdict.CORRECT, verdict("towel", "Полотенский."))
        assertEquals(AnswerVerdict.CORRECT, verdict("towel", "Ruchnik."))
        assertEquals(AnswerVerdict.CORRECT, verdict("diehard", "Stürb langsam."))
        assertEquals(AnswerVerdict.CORRECT, verdict("diehard", "smrtonos nápast"))
        assertEquals(AnswerVerdict.CORRECT, verdict("juliet", "To já shake spíre."))
        assertEquals(AnswerVerdict.CORRECT, verdict("dozen", "144."))
    }

    @Test
    fun answerInAnotherLanguageCounts() {
        assertEquals(AnswerVerdict.CORRECT, verdict("vltava", "die Moldau"))
        assertEquals(AnswerVerdict.CORRECT, verdict("horse", "ну это же конь"))
        assertEquals(AnswerVerdict.CORRECT, verdict("planets", "osm"))
        assertEquals(AnswerVerdict.CORRECT, verdict("homealone", "Kevin allein zu Haus"))
    }

    @Test
    fun wrongAnswersStayWrong() {
        assertEquals(AnswerVerdict.WRONG, verdict("canberra", "Сидней"))
        assertEquals(AnswerVerdict.WRONG, verdict("diehard", "Home Alone"))
        assertEquals(AnswerVerdict.WRONG, verdict("wall", "в 1988 году"))
        assertEquals(AnswerVerdict.WRONG, verdict("wall", "тысяча девятьсот восемьдесят восьмой", mayAskAgain = false))
        assertEquals(AnswerVerdict.WRONG, verdict("dozen", "one hundred twenty four", mayAskAgain = false))
        assertEquals(AnswerVerdict.WRONG, verdict("towel", "не знаю, сдаюсь"))
        assertEquals(AnswerVerdict.WRONG, verdict("horse", "Die Hard", mayAskAgain = false))
    }

    @Test
    fun aWordIsNotTakenForALookalikeInAnotherLanguage() {
        // «Měsíc», «Brambory»
        assertTrue(verdict("moon", "Мексика") != AnswerVerdict.CORRECT)
        assertTrue(verdict("potatoes", "Kramberry") != AnswerVerdict.CORRECT)
        assertEquals(AnswerVerdict.CORRECT, verdict("moon", "měsíc"))
    }

    @Test
    fun indistinctAnswerIsAskedForOnce() {
        assertNull(verdict("towel", "Палатенс"))
        assertEquals(AnswerVerdict.WRONG, verdict("towel", "Палатенс", mayAskAgain = false))
    }

    @Test
    fun beliefIsUnderstoodInEveryLanguage() {
        val yes = listOf("верю", "I believe it", "věřím tomu", "das glaube ich", "dat klopt", "it's true")
        val no = listOf("не верю", "I don't believe it", "I do not believe it", "nevěřím tomu", "není pravda", "das glaube ich nicht", "stimmt nicht", "dat klopt niet", "dat geloof ik niet")
        val longer = mapOf(
            true to listOf("Думаю, что это правда.", "I think it's true.", "Правильно.", "Ano, věřím.", "Не знаю, наверное, правда.", "Не думаю, что это ложь.", "It's not a lie."),
            false to listOf(
                "Не думаю, что это правда.", "Это не совсем правда.", "Неверно.", "Неверю.", "Не верится.", "Врёшь!", "I don't think it's true.",
                "It's not really true.", "That's wrong.", "Není to pravda.", "Nemyslím si, že je to pravda.", "Je to nesmysl.",
                "Das ist nicht ganz richtig.", "Das ist gelogen.", "Ich glaube nicht, dass das stimmt.", "Ik denk niet dat het klopt.",
                "Я не знаю, это ложь.", "Ich weiß nicht, falsch.", "Нет, не правда."
            )
        )
        longer.forEach { (belief, phrases) -> phrases.forEach { assertEquals(it, belief, OfflineAnswerJudge.belief(it)) } }
        yes.forEach { assertEquals(it, AnswerVerdict.CORRECT, verdict("octopus", it)); assertEquals(it, AnswerVerdict.WRONG, verdict("brain", it)) }
        no.forEach { assertEquals(it, AnswerVerdict.WRONG, verdict("octopus", it)); assertEquals(it, AnswerVerdict.CORRECT, verdict("brain", it)) }
    }

    @Test
    fun eachLanguageIsReadByItsOwnVoice() {
        val shown = card("honey").inLanguages(listOf(PartyLanguage.CS, PartyLanguage.NL))
        assertEquals(listOf("cs-CZ", "nl-NL"), SpeechText.segments(shown.prompt).map { it.languageTag })
        assertFalse(shown.prompt.contains("пчёлы"))
        assertEquals(listOf("cs-CZ"), SpeechText.segments(card("honey").inLanguages(listOf(PartyLanguage.CS)).prompt).map { it.languageTag })
        assertNotNull(shown.polyglot)
    }

    @Test
    fun marksForTheVoiceAreNotShown() {
        val one = card("honey").inLanguages(listOf(PartyLanguage.CS)).prompt
        assertEquals(card("honey").polyglot!!.prompts[PartyLanguage.CS], SpeechText.forScreen(one))
        assertEquals("Na řadě je Petr! Kdo?", SpeechText.forScreen("[CS] Na řadě je Petr! [CS] Kdo?"))
        assertEquals("[RU] Мёд\n[DE] Honig", SpeechText.forScreen("[RU] Мёд / [DE] Honig"))
        assertEquals("км / ч", SpeechText.forScreen("км / ч"))
    }

    @Test
    fun eachPlayerKeepsTheirLanguageAsTurnsPass() {
        val board = GameScoreboardState(
            mode = GameCompetitionMode.INDIVIDUAL_TURNS,
            players = listOf("Аня", "Petr"),
            playerLanguages = mapOf(0 to PartyLanguage.RU, 1 to PartyLanguage.CS)
        )
        assertEquals(PartyLanguage.RU, board.activePlayerLanguage)
        assertEquals(PartyLanguage.CS, board.afterRound(AnswerVerdict.CORRECT).activePlayerLanguage)
        assertEquals(PartyLanguage.CS, board.fresh().copy(currentPlayerIndex = 1).activePlayerLanguage)
        assertNull(board.copy(mode = GameCompetitionMode.TEAM_VS_PHONE).activePlayerLanguage)
    }
}
