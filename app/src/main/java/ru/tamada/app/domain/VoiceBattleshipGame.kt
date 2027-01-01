package ru.tamada.app.domain

import java.security.SecureRandom

enum class CellState {
    EMPTY,
    SHIP,
    MISS,
    HIT
}

data class BattleshipState(
    val active: Boolean = false,
    val aiBoard: List<List<CellState>> = emptyList(),      // Player fires here (ships hidden in UI)
    val playerBoard: List<List<CellState>> = emptyList(),  // AI fires here
    val lastCommentary: String = "Нажмите «Новая партия», чтобы сыграть в Морской бой 5×5 с Тамадой!",
    val winner: String? = null // "Игрок" or "Тамада"
)

/**
 * Fast, voice-friendly 5x5 Battleship (А1–Д5) for 1-on-1 play with Tamada!
 * Each side gets 5 ship cells (one 2-cell ship + three 1-cell boats) for snappy 3-5 minute matches.
 * Supports Russian/Latin voice coordinates like "Б3", "б 3", "B3", "А1", "Д5".
 */
object VoiceBattleshipEngine {
    const val SIZE = 5
    val COLS_RU = listOf("А", "Б", "В", "Г", "Д")
    private val rng = SecureRandom()

    fun newGame(): BattleshipState {
        return BattleshipState(
            active = true,
            aiBoard = generateBoard(),
            playerBoard = generateBoard(),
            lastCommentary = "Корабли расставлены на поле 5×5 (А1–Д5)! Твой ход — назови координату голосом (например «Б3») или нажми на клетку.",
            winner = null
        )
    }

    private val coordinateToken = Regex("\\p{L}+|\\d+")
    private val columnNames = mapOf(
        "а" to 0, "a" to 0,
        "б" to 1, "бэ" to 1, "бе" to 1, "b" to 1, "би" to 1,
        "в" to 2, "вэ" to 2, "ве" to 2, "c" to 2, "си" to 2,
        "г" to 3, "гэ" to 3, "ге" to 3, "d" to 3, "ди" to 3,
        "д" to 4, "дэ" to 4, "де" to 4, "e" to 4
    )
    private val rowNames = mapOf(
        "1" to 0, "один" to 0, "one" to 0,
        "2" to 1, "два" to 1, "two" to 1,
        "3" to 2, "три" to 2, "three" to 2,
        "4" to 3, "четыре" to 3, "four" to 3,
        "5" to 4, "пять" to 4, "five" to 4
    )

    /**
     * Finds a coordinate in a short phrase: «Б3», «стреляю в Б3», «бэ три».
     * The column must be a word of its own right before the row, so letters inside other words don't count.
     * A coordinate said as two words has to close the phrase: «в три часа» is not a shot.
     */
    fun parseCoordinate(raw: String): Pair<Int, Int>? {
        val text = raw.lowercase()
        val tokens = coordinateToken.findAll(text).toList()
        if (tokens.size > 7) return null
        return tokens.zipWithNext()
            .mapNotNull { (column, row) ->
                val c = columnNames[column.value]
                val r = rowNames[row.value]
                val glued = text.substring(column.range.last + 1, row.range.first) in setOf("", "-")
                if (c != null && r != null && (glued || row === tokens.last())) r to c else null
            }
            .lastOrNull()
    }

    fun fireAtAi(state: BattleshipState, row: Int, col: Int): BattleshipState {
        if (!state.active || state.winner != null) return state
        if (row !in 0 until SIZE || col !in 0 until SIZE) return state

        val coordLabel = "${COLS_RU[col]}${row + 1}"
        val aiMutable = state.aiBoard.map { it.toMutableList() }
        val target = aiMutable[row][col]
        if (target == CellState.HIT || target == CellState.MISS) {
            return state.copy(lastCommentary = "В клетку $coordLabel ты уже стрелял! Выбери другую.")
        }

        val playerHit = target == CellState.SHIP
        aiMutable[row][col] = if (playerHit) CellState.HIT else CellState.MISS

        val aiShipsLeft = aiMutable.sumOf { r -> r.count { it == CellState.SHIP } }
        if (aiShipsLeft == 0) {
            return state.copy(
                aiBoard = aiMutable,
                winner = "Игрок",
                lastCommentary = "$coordLabel — ПОПАЛ и ПОТОПИЛ последний корабль! Поздравляю, чистая победа!"
            )
        }

        // AI takes its turn
        val playerMutable = state.playerBoard.map { it.toMutableList() }
        val available = buildList {
            for (r in 0 until SIZE) {
                for (c in 0 until SIZE) {
                    val cell = playerMutable[r][c]
                    if (cell == CellState.EMPTY || cell == CellState.SHIP) add(r to c)
                }
            }
        }
        val (ar, ac) = available[rng.nextInt(available.size)]
        val aiCoord = "${COLS_RU[ac]}${ar + 1}"
        val aiHit = playerMutable[ar][ac] == CellState.SHIP
        playerMutable[ar][ac] = if (aiHit) CellState.HIT else CellState.MISS

        val playerShipsLeft = playerMutable.sumOf { r -> r.count { it == CellState.SHIP } }
        if (playerShipsLeft == 0) {
            return state.copy(
                aiBoard = aiMutable,
                playerBoard = playerMutable,
                winner = "Тамада",
                lastCommentary = "$coordLabel — ${if (playerHit) "ПОПАЛ!" else "мимо."} Мой ответ $aiCoord — ПОПАЛ и потопил твой последний корабль! Я победил, реванш?"
            )
        }

        val playerMsg = if (playerHit) "$coordLabel — ПОПАЛ! (у меня осталось $aiShipsLeft)" else "$coordLabel — мимо."
        val aiMsg = if (aiHit) "Мой выстрел $aiCoord — ПОПАЛ в твой корабль!" else "Мой выстрел $aiCoord — мимо."
        return state.copy(
            aiBoard = aiMutable,
            playerBoard = playerMutable,
            lastCommentary = "$playerMsg $aiMsg Твой ход!"
        )
    }

    private fun generateBoard(): List<List<CellState>> {
        val grid = MutableList(SIZE) { MutableList(SIZE) { CellState.EMPTY } }
        // Place one 2-cell ship
        val horiz = rng.nextBoolean()
        val r0 = rng.nextInt(if (horiz) SIZE else SIZE - 1)
        val c0 = rng.nextInt(if (horiz) SIZE - 1 else SIZE)
        grid[r0][c0] = CellState.SHIP
        if (horiz) grid[r0][c0 + 1] = CellState.SHIP else grid[r0 + 1][c0] = CellState.SHIP

        // Place three 1-cell boats
        var placed = 0
        var attempts = 0
        while (placed < 3 && attempts < 100) {
            attempts++
            val r = rng.nextInt(SIZE)
            val c = rng.nextInt(SIZE)
            if (grid[r][c] == CellState.EMPTY) {
                grid[r][c] = CellState.SHIP
                placed++
            }
        }
        return grid
    }
}
