package ru.tamada.app.domain

enum class GameCompetitionMode(val titleRu: String, val emoji: String) {
    TEAM_VS_PHONE("Командой против телефона", "🤝"),
    INDIVIDUAL_TURNS("Каждый за себя (по очереди)", "🏆")
}

enum class AnswerVerdict {
    CORRECT,
    WRONG,
    NEUTRAL
}

data class GameScoreboardState(
    val mode: GameCompetitionMode = GameCompetitionMode.TEAM_VS_PHONE,
    val playerCount: Int = 3,
    val players: List<String> = listOf("Игрок 1", "Игрок 2", "Игрок 3"),
    val currentPlayerIndex: Int = 0,
    val playerScores: Map<String, Int> = emptyMap(),
    val teamScore: Int = 0,
    val phoneScore: Int = 0,
    val roundsPlayed: Int = 0,
    val targetRounds: Int = 10,
    /** Seat number to the language that player hears and answers in; empty seats use the languages of the table. */
    val playerLanguages: Map<Int, PartyLanguage> = emptyMap()
) {
    /** The language of whoever answers now, when players take turns and have chosen one. */
    val activePlayerLanguage: PartyLanguage?
        get() = if (mode == GameCompetitionMode.INDIVIDUAL_TURNS) playerLanguages[currentPlayerIndex] else null

    val activePlayerName: String
        get() = players.getOrElse(currentPlayerIndex.coerceIn(0, (players.size - 1).coerceAtLeast(0))) { "Игрок 1" }

    val isFinished: Boolean get() = roundsPlayed >= targetRounds

    /** How much harder the rounds have become since the match began, from 0. */
    val level: Int
        get() = if (isFinished) 0
        else roundsPlayed / if (mode == GameCompetitionMode.INDIVIDUAL_TURNS) players.size.coerceAtLeast(1) else 2

    /** All the languages heard at the table: of the players who have chosen one and [common] for the others. */
    fun tableLanguages(common: List<PartyLanguage>): List<PartyLanguage> {
        if (mode != GameCompetitionMode.INDIVIDUAL_TURNS) return common
        return players.indices.flatMap { seat -> playerLanguages[seat]?.let { listOf(it) } ?: common }.distinct().ifEmpty { common }
    }

    /** Counts a played round. The round after a finished match opens a new one from zero. */
    fun afterRound(verdict: AnswerVerdict): GameScoreboardState {
        val current = if (isFinished) fresh() else this
        return when (mode) {
            GameCompetitionMode.TEAM_VS_PHONE -> current.copy(
                teamScore = current.teamScore + if (verdict == AnswerVerdict.CORRECT) 1 else 0,
                phoneScore = current.phoneScore + if (verdict == AnswerVerdict.WRONG) 1 else 0,
                roundsPlayed = current.roundsPlayed + 1
            )
            GameCompetitionMode.INDIVIDUAL_TURNS -> {
                val player = current.activePlayerName
                val point = if (verdict == AnswerVerdict.CORRECT) 1 else 0
                current.copy(
                    playerScores = current.playerScores + (player to (current.playerScores[player] ?: 0) + point),
                    currentPlayerIndex = (current.currentPlayerIndex + 1) % current.players.size.coerceAtLeast(1),
                    roundsPlayed = current.roundsPlayed + 1
                )
            }
        }
    }

    /** A contest of people: the table names the winner, null is a draw. The turn stays where it was. */
    fun afterContest(winner: String?): GameScoreboardState {
        val current = if (isFinished) fresh() else this
        val scores = if (winner == null) current.playerScores
        else current.playerScores + (winner to (current.playerScores[winner] ?: 0) + 1)
        return current.copy(playerScores = scores, roundsPlayed = current.roundsPlayed + 1)
    }

    /** The same mode and players with an empty score. */
    fun fresh(players: List<String> = this.players): GameScoreboardState = copy(
        players = players,
        currentPlayerIndex = 0,
        playerScores = emptyMap(),
        teamScore = 0,
        phoneScore = 0,
        roundsPlayed = 0
    )

    fun leaderboardText(): String {
        return when (mode) {
            GameCompetitionMode.TEAM_VS_PHONE ->
                "👥 Команда: $teamScore  —  📱 Телефон: $phoneScore (раунд $roundsPlayed/$targetRounds)"
            GameCompetitionMode.INDIVIDUAL_TURNS -> {
                val ranking = players.sortedByDescending { playerScores[it] ?: 0 }
                    .joinToString(" • ") { "$it: ${playerScores[it] ?: 0}" }
                "$ranking (раунд $roundsPlayed/$targetRounds)"
            }
        }
    }

    /** For the voice, in every language of the table. */
    fun finalResult(languages: List<PartyLanguage>): String = PolyglotPhrases.inEach(languages) { lang ->
        when (mode) {
            GameCompetitionMode.TEAM_VS_PHONE -> PolyglotPhrases.teamResult(lang, teamScore, phoneScore)
            GameCompetitionMode.INDIVIDUAL_TURNS -> PolyglotPhrases.playersResult(
                lang, players.map { it to (playerScores[it] ?: 0) }.sortedByDescending { it.second }
            )
        }
    }
}
