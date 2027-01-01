package ru.tamada.app.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GameRulesTest {
    private val danetka = GameCard("d", GameCategory.DANETKI, "Человек вошёл в бар и попросил воды…", "У него была икота")
    private val trivia = GameCard("t", GameCategory.SOLO_TRIVIA, "Столица Австралии?", "Канберра")

    @Test
    fun everyGameStandsOnExactlyOneShelf() {
        assertEquals(GameCategory.entries.sorted(), GameShelf.entries.flatMap { it.games.toList() }.sorted())
        assertEquals(GameShelf.entries.toSet(), GameShelf.stocked(isSolo = false, allow18Plus = false).keys)
        assertFalse(GameShelf.stocked(isSolo = false, allow18Plus = false).values.flatten().contains(GameCategory.DRINKING_GAMES))
    }

    @Test
    fun aloneThereIsNoEmptyShelf() {
        val alone = GameShelf.stocked(isSolo = true, allow18Plus = false)
        assertTrue(alone.values.all { it.isNotEmpty() })
        assertEquals(GameCategory.entries.filter { it.soloFriendly }.toSet(), alone.values.flatten().toSet())
    }

    @Test
    fun yesNoQuestionKeepsTheRiddleGoing() {
        val judged = GameJudge.parse("[QUESTION] Да! Спрашивайте дальше.", danetka)
        assertNull(judged.verdict)
        assertEquals("Да! Спрашивайте дальше.", judged.reply)
        // A model that forgets the new tag must not end the round either.
        assertNull(GameJudge.parse("[WRONG] Нет, не поэтому.", danetka).verdict)
        assertNull(GameJudge.parse("Нет.", danetka).verdict)
        assertEquals(AnswerVerdict.CORRECT, GameJudge.parse("[CORRECT] Точно, икота!", danetka).verdict)
    }

    @Test
    fun ordinaryAnswersAreScored() {
        assertEquals(AnswerVerdict.WRONG, GameJudge.parse("[wrong] Это Канберра", trivia).verdict)
        assertEquals(AnswerVerdict.NEUTRAL, GameJudge.parse("Интересно!", trivia).verdict)
    }

    @Test
    fun offlineQuestionDoesNotRevealTheRiddle() {
        val judged = GameJudge.offline(danetka, "он хотел пить")
        assertNull(judged.verdict)
        assertFalse(judged.reply.contains("икота"))
        assertEquals(AnswerVerdict.CORRECT, GameJudge.offline(danetka, "у него была икота").verdict)
    }

    @Test
    fun nextRoundAfterTheFinalStartsANewMatch() {
        var sb = GameScoreboardState(targetRounds = 2)
        sb = sb.afterRound(AnswerVerdict.CORRECT)
        assertFalse(sb.isFinished)
        sb = sb.afterRound(AnswerVerdict.WRONG)
        assertTrue(sb.isFinished)
        sb = sb.afterRound(AnswerVerdict.CORRECT)
        assertEquals(listOf(1, 0, 1), listOf(sb.teamScore, sb.phoneScore, sb.roundsPlayed))
    }

    @Test
    fun turnsPassAround() {
        val sb = GameScoreboardState(mode = GameCompetitionMode.INDIVIDUAL_TURNS, players = listOf("Аня", "Борис"))
            .afterRound(AnswerVerdict.CORRECT)
            .afterRound(AnswerVerdict.WRONG)
            .afterRound(AnswerVerdict.CORRECT)
        assertEquals(mapOf("Аня" to 2, "Борис" to 0), sb.playerScores)
        assertEquals("Борис", sb.activePlayerName)
    }

    @Test
    fun musicFilterComparesWholeWords() {
        assertFalse(isUnsuitableMusicRequest("Математика любви"))
        assertFalse(isUnsuitableMusicRequest("Мата Хари — Матадор"))
        assertTrue(isUnsuitableMusicRequest("песня с матом"))
        assertTrue(isUnsuitableMusicRequest("Похоронный марш"))
    }
}
