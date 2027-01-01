package ru.tamada.app.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FolkRoundsTest {
    private val rounds = FolkRounds.rounds
    private fun judge(card: GameCard, said: String, lang: PartyLanguage) = OfflineAnswerJudge.judge(said, card, listOf(lang), mayAskAgain = false)

    @Test
    fun everyRoundIsCompleteInEveryLanguage() {
        assertEquals(rounds.size, rounds.map { it.id }.toSet().size)
        assertEquals(setOf(GameCategory.PROVERBS, GameCategory.TONGUE_TWISTERS, GameCategory.TABLE_CONTESTS), rounds.map { it.category }.toSet())
        rounds.forEach { card -> PartyLanguage.entries.forEach { assertTrue("${card.id} $it", card.polyglot!!.prompts.getValue(it).length > 15) } }
    }

    @Test
    fun theEndingOfAProverbIsEnoughAndSoIsTheWholeOfIt() {
        val proverbs = rounds.filter { it.category == GameCategory.PROVERBS }
        proverbs.forEach { card ->
            PartyLanguage.entries.forEach { lang ->
                card.polyglot!!.answers.getValue(lang).forEach {
                    assertEquals("${card.id} $it", AnswerVerdict.CORRECT, judge(card, it, lang).verdict)
                    assertEquals("${card.id} $it", AnswerVerdict.CORRECT, judge(card, card.polyglot!!.prompts.getValue(lang) + " $it", lang).verdict)
                }
                // Repeating the beginning is not an answer.
                assertEquals("${card.id} $lang", AnswerVerdict.WRONG, judge(card, card.polyglot!!.prompts.getValue(lang).substringAfter(": "), lang).verdict)
            }
        }
    }

    @Test
    fun aTwisterIsJudgedByHowMuchOfItWasSaid() {
        rounds.filter { it.category == GameCategory.TONGUE_TWISTERS }.forEach { card ->
            (card.polyglot!!.rule as AnswerRule.Repeat).phrases.forEach { (lang, text) ->
                assertEquals(AnswerVerdict.CORRECT, judge(card, text.lowercase(), lang).verdict)
                assertEquals(text, AnswerVerdict.WRONG, judge(card, text.take(text.length / 3), lang).verdict)
            }
            assertNull("nothing to reveal", card.inLanguages(listOf(PartyLanguage.RU)).answerOrHint)
        }
    }

    @Test
    fun aContestGivesAPointToTheWinnerAndKeepsTheTurn() {
        val board = GameScoreboardState(mode = GameCompetitionMode.INDIVIDUAL_TURNS, players = listOf("Аня", "Petr"), currentPlayerIndex = 1)
        val after = board.afterContest("Аня").afterContest(null)
        assertEquals(mapOf("Аня" to 1), after.playerScores)
        assertEquals(2, after.roundsPlayed)
        assertEquals(1, after.currentPlayerIndex)
        assertTrue(rounds.filter { it.category == GameCategory.TABLE_CONTESTS }.all { it.isContest })
        assertFalse(GameCategory.TABLE_CONTESTS.soloFriendly)
    }

    @Test
    fun resultsAreAnnouncedInTheLanguagesOfThePlayers() {
        val board = GameScoreboardState(
            mode = GameCompetitionMode.INDIVIDUAL_TURNS, players = listOf("Аня", "Petr"),
            playerScores = mapOf("Аня" to 2, "Petr" to 3), playerLanguages = mapOf(1 to PartyLanguage.CS)
        )
        val languages = board.tableLanguages(common = listOf(PartyLanguage.RU))
        assertEquals(listOf(PartyLanguage.RU, PartyLanguage.CS), languages)
        val result = board.finalResult(languages)
        assertTrue(result, "[CS] Konec hry! Vítězem je Petr" in result)
        assertTrue(result, "[RU] Игра окончена! Победитель: Petr. Итоги: Petr — 3, Аня — 2." in result)

        val team = GameScoreboardState(teamScore = 4, phoneScore = 6)
        assertEquals(listOf(PartyLanguage.EN), team.tableLanguages(listOf(PartyLanguage.EN)))
        assertTrue(team.finalResult(listOf(PartyLanguage.EN)).startsWith("[EN] Game over! The score is 4 : 6."))
        assertTrue("дружба" in board.copy(playerScores = emptyMap()).finalResult(listOf(PartyLanguage.RU)))
    }

    @Test
    fun roundsGetHarderThroughTheMatch() {
        val team = GameScoreboardState()
        assertEquals(listOf(0, 0, 1, 4, 0), listOf(0, 1, 2, 9, 10).map { team.copy(roundsPlayed = it).level })
        val two = team.copy(mode = GameCompetitionMode.INDIVIDUAL_TURNS, players = listOf("А", "Б", "В"))
        assertEquals(listOf(0, 1), listOf(2, 3).map { two.copy(roundsPlayed = it).level })
    }
}
