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
    val targetRounds: Int = 10
) {
    val activePlayerName: String
        get() = players.getOrElse(currentPlayerIndex.coerceIn(0, (players.size - 1).coerceAtLeast(0))) { "Игрок 1" }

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

    fun buildWinnerAnnouncement(): String {
        return when (mode) {
            GameCompetitionMode.TEAM_VS_PHONE -> when {
                teamScore > phoneScore ->
                    "Финал игры! Счёт $teamScore : $phoneScore в пользу вашей команды! Поздравляю, вы обыграли телефон!"
                phoneScore > teamScore ->
                    "Финал игры! Счёт $phoneScore : $teamScore в пользу телефона! В следующий раз точно возьмёте реванш!"
                else ->
                    "Финал игры! Боевая ничья $teamScore : $teamScore! Отличная партия!"
            }
            GameCompetitionMode.INDIVIDUAL_TURNS -> {
                val sorted = players.map { it to (playerScores[it] ?: 0) }.sortedByDescending { it.second }
                val topScore = sorted.firstOrNull()?.second ?: 0
                val winners = sorted.filter { it.second == topScore }.map { it.first }
                val table = sorted.joinToString(", ") { "${it.first} — ${it.second}" }
                if (winners.size == 1) {
                    "Игра окончена! Победитель — ${winners.first()} с результатом $topScore! Итоги: $table."
                } else {
                    "Игра окончена! Победила дружба — лидируют ${winners.joinToString(" и ")} ($topScore)! Итоги: $table."
                }
            }
        }
    }
}
