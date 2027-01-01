package ru.tamada.app.ui.screens

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import ru.tamada.app.domain.CellState
import ru.tamada.app.domain.GameCategory
import ru.tamada.app.domain.GameCompetitionMode
import ru.tamada.app.domain.GameShelf
import ru.tamada.app.domain.Guest
import ru.tamada.app.domain.PartyLanguage
import ru.tamada.app.domain.VoiceBattleshipEngine
import ru.tamada.app.ipc.SpeechText
import ru.tamada.app.ui.TamadaUiState

private enum class GamesPage { SHELVES, ROUND, BATTLESHIP, DICE }

/** First the shelves with all the games, then the chosen game alone on the screen. */
@Composable
fun GamesScreen(
    state: TamadaUiState,
    onSelectCategory: (GameCategory?) -> Unit,
    onNextCard: () -> Unit,
    onSpeakCurrentCard: () -> Unit,
    onRevealAndSpeakAnswer: () -> Unit,
    onGenerateAiRound: () -> Unit,
    onStartDanceBreak: () -> Unit,
    onSendSecretToGuest: (Guest) -> Unit,
    onRollDice: (Int) -> Unit,
    onFlipCoin: () -> Unit,
    onSpokenGameAnswer: (String, PartyLanguage?) -> Unit,
    onStartTelegramLottery: () -> Unit,
    onFinishTelegramLottery: () -> Unit,
    onGenerateOfflinePack: (Int) -> Unit,
    onGenerateFlightMegaPack: () -> Unit,
    onStopOfflinePack: () -> Unit,
    onToggleWikipediaFacts: (Boolean) -> Unit,
    onImportBook: (Uri) -> Unit,
    onClearBooks: () -> Unit,
    onSetCompetitionMode: (GameCompetitionMode) -> Unit,
    onSetPlayerCount: (Int) -> Unit,
    onCyclePlayerLanguage: (seat: Int) -> Unit,
    onListen: OnDeviceListener,
    onResetScoreboard: () -> Unit,
    onAnnounceWinner: () -> Unit,
    onContestWon: (winner: String?) -> Unit,
    onToggleLanguage: (PartyLanguage) -> Unit,
    onStartBattleship: () -> Unit,
    onFireBattleship: (Int, Int) -> Unit,
    onOpenSpeechSettings: () -> Unit
) {
    var page by rememberSaveable { mutableStateOf(GamesPage.SHELVES) }
    val backToShelves = { page = GamesPage.SHELVES }
    BackHandler(enabled = page != GamesPage.SHELVES, onBack = backToShelves)
    // The shelves stay scrolled to the game that was played.
    val pageStates = rememberSaveableStateHolder()

    pageStates.SaveableStateProvider(page) {
        when (page) {
            GamesPage.SHELVES -> Shelves(
                state = state,
                onPlay = { category ->
                    onSelectCategory(category)
                    page = GamesPage.ROUND
                },
                onOpenBattleship = { page = GamesPage.BATTLESHIP },
                onOpenDice = { page = GamesPage.DICE },
                rules = {
                    HowWePlay(state, onToggleLanguage, onSetCompetitionMode, onSetPlayerCount, onCyclePlayerLanguage)
                },
                supply = {
                    RoundSupply(
                        state, onGenerateOfflinePack, onGenerateFlightMegaPack, onStopOfflinePack, onToggleWikipediaFacts,
                        onImportBook, onClearBooks
                    )
                }
            )
            GamesPage.ROUND -> GameRound(
                state = state,
                onBack = backToShelves,
                onNextCard = onNextCard,
                onSpeak = onSpeakCurrentCard,
                onRevealAnswer = onRevealAndSpeakAnswer,
                onGenerateAiRound = onGenerateAiRound,
                onStartDanceBreak = onStartDanceBreak,
                onSendSecretToGuest = onSendSecretToGuest,
                onAnswer = onSpokenGameAnswer,
                onSetCompetitionMode = onSetCompetitionMode,
                onListen = onListen,
                onResetScoreboard = onResetScoreboard,
                onAnnounceWinner = onAnnounceWinner,
                onContestWon = onContestWon,
                onOpenSpeechSettings = onOpenSpeechSettings
            )
            GamesPage.BATTLESHIP -> GamePage("🚢 Морской бой", backToShelves) {
                Battleship(state, onStartBattleship, onFireBattleship, onListen) { onSpokenGameAnswer(it, null) }
            }
            GamesPage.DICE -> GamePage("🎲 Кубики и монетка", backToShelves) {
                Dice(state, onRollDice, onFlipCoin, onStartTelegramLottery, onFinishTelegramLottery)
            }
        }    }
}

@Composable
internal fun GamePage(title: String, onBack: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(role = Role.Button, onClick = onBack)
                .padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Все игры") }
            Text(title, style = MaterialTheme.typography.titleLarge)
        }
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            content = content
        )
    }
}

@Composable
private fun Shelves(
    state: TamadaUiState,
    onPlay: (GameCategory?) -> Unit,
    onOpenBattleship: () -> Unit,
    onOpenDice: () -> Unit,
    rules: @Composable () -> Unit,
    supply: @Composable () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Button(onClick = { onPlay(null) }, modifier = Modifier.fillMaxWidth()) { Text("🎲 Сыграть во что-нибудь") }
        rules()

        val allow18Plus = state.plan.scenario.safeFor(state.guests).isAdult18Plus
        GameShelf.stocked(state.plan.isSolo, allow18Plus).forEach { (shelf, games) ->
            Text(shelf.titleRu, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 6.dp))
            Tiles(games.map { game -> Tile("${game.emoji} ${game.titleRu}", game.aboutRu) { onPlay(game) } })
        }
        Text("🎯 Ещё", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 6.dp))
        Tiles(
            listOf(
                Tile("🚢 Морской бой", "Поле 5×5 против Тамады", onOpenBattleship),
                Tile("🎲 Кубики и монетка", "Честный жребий голосом", onOpenDice)
            )
        )
        Spacer(Modifier.height(2.dp))
        supply()
    }
}

private class Tile(val title: String, val about: String, val onClick: () -> Unit)

@Composable
private fun Tiles(tiles: List<Tile>) {
    tiles.chunked(2).forEach { pair ->
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Min),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            pair.forEach { tile ->
                Card(
                    onClick = tile.onClick,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(tile.title, style = MaterialTheme.typography.titleSmall)
                        Hint(tile.about)
                    }
                }
            }
            if (pair.size == 1) Spacer(Modifier.weight(1f))
        }
    }
}

/** Languages, teams and players: chosen once for all the games. */
@Composable
private fun HowWePlay(
    state: TamadaUiState,
    onToggleLanguage: (PartyLanguage) -> Unit,
    onSetCompetitionMode: (GameCompetitionMode) -> Unit,
    onSetPlayerCount: (Int) -> Unit,
    onCyclePlayerLanguage: (seat: Int) -> Unit
) {
    val board = state.scoreboard
    val languages = state.plan.scenario.languages.ifEmpty { listOf(PartyLanguage.RU) }
    val isEachForThemselves = board.mode == GameCompetitionMode.INDIVIDUAL_TURNS
    val who = if (isEachForThemselves) "каждый за себя, игроков: ${board.playerCount}" else "все вместе против телефона"
    Section("⚙️ Как играем", languages.joinToString(", ") { it.label } + " • " + who) {
        Text("Языки вопросов и ответов", style = MaterialTheme.typography.labelLarge)
        Choice(PartyLanguage.entries, { it.label }, { it in languages }, onToggleLanguage)
        Text("Кому идут очки", style = MaterialTheme.typography.labelLarge)
        Choice(GameCompetitionMode.entries, { "${it.emoji} ${it.titleRu}" }, { it == board.mode }, onSetCompetitionMode)
        if (isEachForThemselves) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Игроков: ${board.playerCount}", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                OutlinedButton(onClick = { onSetPlayerCount(board.playerCount - 1) }) { Text("−") }
                OutlinedButton(onClick = { onSetPlayerCount(board.playerCount + 1) }) { Text("+") }
            }
            Text("Язык каждого игрока", style = MaterialTheme.typography.labelLarge)
            Hint("Нажимайте на имя, чтобы сменить язык.")
            Chips {
                board.players.forEachIndexed { seat, name ->
                    AssistChip(
                        onClick = { onCyclePlayerLanguage(seat) },
                        label = { Text("$name: ${board.playerLanguages[seat]?.label ?: "🌐 любой"}") }
                    )
                }
            }
        }
    }
}

/** Rounds written by AI beforehand, for a plane or a ship without the internet. */
@Composable
private fun RoundSupply(
    state: TamadaUiState,
    onGeneratePack: (Int) -> Unit,
    onGenerateMegaPack: () -> Unit,
    onStop: () -> Unit,
    onToggleWikipediaFacts: (Boolean) -> Unit,
    onImportBook: (Uri) -> Unit,
    onClearBooks: () -> Unit
) {
    val bookPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) onImportBook(uri)
    }
    Section("✈️ Запас игр в дорогу", "Новые раунды от ИИ, в запасе: ${state.customOfflineGamesCount}") {
        Hint("Все игры и так работают без интернета. Здесь ИИ заранее придумывает к ним новые раунды.")
        state.offlinePackStatus?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
        if (state.isGeneratingGameRound) {
            OutlinedButton(onClick = onStop, modifier = Modifier.fillMaxWidth()) { Text("⏹ Хватит (готовое сохранено)") }
        } else {
            Button(onClick = onGenerateMegaPack, modifier = Modifier.fillMaxWidth()) { Text("✨ Пополнить все игры") }
            val game = state.selectedGameCategory ?: GameCategory.TRUTH_OR_FAKE
            if (!game.madeByTamada) {
                Text("Или только «${game.titleRu}»", style = MaterialTheme.typography.labelLarge)
                Chips {
                    listOf(25, 50, 100).forEach { count ->
                        AssistChip(onClick = { onGeneratePack(count) }, label = { Text("+$count раундов") })
                    }
                }
            }
        }
        ToggleRow("Брать факты из Википедии", checked = state.useWikipediaFacts, onCheckedChange = onToggleWikipediaFacts)
        Chips {
            AssistChip(
                onClick = { bookPicker.launch(arrayOf("text/plain", "text/markdown", "*/*")) },
                label = { Text("📖 Вопросы по своей книге (.txt)") }
            )
            if (state.importedBooks.isNotEmpty()) {
                AssistChip(onClick = onClearBooks, label = { Text("🗑 Убрать книги (${state.importedBooks.size})") })
            }
        }
        if (state.importedBooks.isNotEmpty()) Hint("📚 ${state.importedBooks.joinToString(", ")}")
    }
}

@Composable
private fun Battleship(
    state: TamadaUiState,
    onStart: () -> Unit,
    onFire: (Int, Int) -> Unit,
    onListen: OnDeviceListener,
    onShot: (String) -> Unit
) {
    val game = state.battleship
    val isOn = game.active && game.aiBoard.size == VoiceBattleshipEngine.SIZE
    if (!isOn) {
        Text("Тамада спрятал корабли на поле 5×5. Стреляйте по очереди: нажимайте на клетку или говорите «Б3».")
        Button(onClick = onStart, modifier = Modifier.fillMaxWidth()) { Text("▶ Начать партию") }
        return
    }
    val dictate = rememberDictation(onListen, onText = onShot)
    Text(game.lastCommentary, style = MaterialTheme.typography.bodyLarge)
    for (row in 0 until VoiceBattleshipEngine.SIZE) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            for (column in 0 until VoiceBattleshipEngine.SIZE) {
                val cell = game.aiBoard[row][column]
                OutlinedButton(
                    onClick = { onFire(row, column) },
                    enabled = game.winner == null && cell != CellState.HIT && cell != CellState.MISS,
                    contentPadding = PaddingValues(0.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Text(
                        when (cell) {
                            CellState.HIT -> "💥"
                            CellState.MISS -> "•"
                            else -> "${VoiceBattleshipEngine.COLS_RU[column]}${row + 1}"
                        }
                    )
                }
            }
        }
    }
    if (game.winner == null) {
        Button(onClick = { dictate("ru-RU", "Назови клетку, например «Б3»") }, modifier = Modifier.fillMaxWidth()) {
            Text("🎙 Выстрелить голосом")
        }
        OutlinedButton(onClick = onStart, modifier = Modifier.fillMaxWidth()) { Text("Начать заново") }
    } else {
        Button(onClick = onStart, modifier = Modifier.fillMaxWidth()) { Text("▶ Ещё партию") }
    }
}

@Composable
private fun Dice(
    state: TamadaUiState,
    onRoll: (Int) -> Unit,
    onFlipCoin: () -> Unit,
    onStartLottery: () -> Unit,
    onFinishLottery: () -> Unit
) {
    Hint("Тамада объявляет результат вслух. Во время игры можно просто сказать «кинь кубики» или «подбрось монетку».")
    Button(onClick = { onRoll(1) }, modifier = Modifier.fillMaxWidth()) { Text("🎲 Один кубик") }
    Button(onClick = { onRoll(2) }, modifier = Modifier.fillMaxWidth()) { Text("🎲🎲 Два кубика") }
    Button(onClick = onFlipCoin, modifier = Modifier.fillMaxWidth()) { Text("🪙 Монетка") }
    state.lastRoll?.let { Text(SpeechText.forScreen(it), style = MaterialTheme.typography.titleLarge) }

    if (!state.plan.isSolo) {
        Panel("✈️ Жребий в Telegram") {
            Hint("Кому бежать в магазин? Гости бросают кубик в чате с ботом.")
            if (state.telegramDiceRolls.isNotEmpty()) {
                Text(
                    state.telegramDiceRolls.entries.sortedByDescending { it.value }.joinToString(" • ") { "${it.key}: ${it.value}" },
                    style = MaterialTheme.typography.bodyMedium
                )
            }
            OutlinedButton(onClick = onStartLottery, modifier = Modifier.fillMaxWidth()) {
                Text(if (state.telegramLotteryActive) "Ждём броски…" else "Начать жребий")
            }
            if (state.telegramDiceRolls.isNotEmpty()) {
                Button(onClick = onFinishLottery, modifier = Modifier.fillMaxWidth()) {
                    Text("🏁 Объявить, кому выпало (${state.telegramDiceRolls.size})")
                }
            }
            state.telegramStatus?.let { Hint(it) }
        }
    }
}
