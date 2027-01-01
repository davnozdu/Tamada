package ru.tamada.app.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import ru.tamada.app.domain.AnswerRule
import ru.tamada.app.domain.CellState
import ru.tamada.app.domain.GameCard
import ru.tamada.app.domain.GameCategory
import ru.tamada.app.domain.GameCompetitionMode
import ru.tamada.app.domain.Guest
import ru.tamada.app.domain.PartyLanguage
import ru.tamada.app.domain.VoiceBattleshipEngine
import ru.tamada.app.domain.WordCounter
import ru.tamada.app.ipc.SpeechText
import ru.tamada.app.speech.Listening
import ru.tamada.app.speech.SpeechPack
import ru.tamada.app.ui.TamadaUiState

@OptIn(ExperimentalLayoutApi::class)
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
    onFireBattleship: (Int, Int) -> Unit
) {
    val selectedCategory = state.selectedGameCategory
    val card = state.activeGameCard
    var secretOverlayOpen by remember { mutableStateOf(false) }
    var secretRevealed by remember { mutableStateOf(false) }
    val bookPickerLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) onImportBook(uri)
    }

    // Fullscreen "Secret Card" mode so one guest can peek without others seeing
    if (secretOverlayOpen && card != null) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xFF0E1318))
                .clickable {
                    if (!secretRevealed) {
                        secretRevealed = true
                    } else {
                        secretRevealed = false
                        secretOverlayOpen = false
                    }
                }
                .padding(24.dp),
            contentAlignment = Alignment.Center
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                if (!secretRevealed) {
                    Text("🙈 Секретная карточка", style = MaterialTheme.typography.headlineMedium)
                    Text(
                        "Подойди к экрану (остальные отворачиваются!) и нажми в любое место, чтобы увидеть задание.",
                        style = MaterialTheme.typography.bodyLarge
                    )
                } else {
                    Text(
                        "${card.category.emoji} ${card.category.titleRu}",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(SpeechText.forScreen(card.prompt), style = MaterialTheme.typography.headlineSmall)
                    Text(
                        "Нажми ещё раз, чтобы спрятать карточку",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        }
        return
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        val isSolo = state.plan.mode == ru.tamada.app.domain.PartyMode.SOLO_COMPANION ||
            state.plan.scenario.occasion == ru.tamada.app.domain.PartyOccasion.SOLO_EVENING
        Text(
            if (isSolo) "Игры вдвоём с телефоном" else "Застольные игры и танцы",
            style = MaterialTheme.typography.headlineMedium
        )
        Text(
            if (isSolo) {
                "Подборка игр 1-на-1 с Тамадой: викторины, правда/ложь, дилеммы, данетки и загадки."
            } else {
                "Простые игры прямо за столом без реквизита и беготни. Тамада зачитывает задания и ответы голосом."
            },
            style = MaterialTheme.typography.bodySmall
        )

        // Quick language selector right in Games so bilingual/multilingual play is 1 tap!
        val selectedLangs = state.plan.scenario.languages.ifEmpty { listOf(PartyLanguage.RU) }
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
        ) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("🌐 Языки озвучки и проверки ответов", style = MaterialTheme.typography.titleSmall)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    PartyLanguage.entries.forEach { lang ->
                        FilterChip(
                            selected = selectedLangs.contains(lang),
                            onClick = { onToggleLanguage(lang) },
                            label = { Text(lang.label) }
                        )
                    }
                }
            }
        }

        // Competition mode & Live Scoreboard (Team vs Phone OR Individual Turns!)
        val sb = state.scoreboard
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
        ) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("🏆 Формат и счёт игры", style = MaterialTheme.typography.titleSmall)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    GameCompetitionMode.entries.forEach { m ->
                        FilterChip(
                            selected = sb.mode == m,
                            onClick = { onSetCompetitionMode(m) },
                            label = { Text("${m.emoji} ${m.titleRu}") }
                        )
                    }
                }
                if (sb.mode == GameCompetitionMode.INDIVIDUAL_TURNS) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Игроков за столом: ${sb.playerCount}", style = MaterialTheme.typography.bodyMedium)
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            OutlinedButton(onClick = { onSetPlayerCount(sb.playerCount - 1) }) { Text("−") }
                            OutlinedButton(onClick = { onSetPlayerCount(sb.playerCount + 1) }) { Text("+") }
                        }
                    }
                    Text("Язык каждого игрока (нажмите, чтобы сменить):", style = MaterialTheme.typography.bodySmall)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        sb.players.forEachIndexed { seat, name ->
                            FilterChip(
                                selected = seat == sb.currentPlayerIndex,
                                onClick = { onCyclePlayerLanguage(seat) },
                                label = { Text("$name: ${sb.playerLanguages[seat]?.label ?: "🌐 все языки"}") }
                            )
                        }
                    }
                    Text(
                        "🎙 Сейчас отвечает: ${sb.activePlayerName} (чтобы не перебивать друг друга)",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                } else {
                    Text(
                        "Правильный ответ → очко вашей команде • Ошибка → очко телефону",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
                Text(
                    sb.leaderboardText(),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.secondary
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(
                        onClick = onAnnounceWinner,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("🏁 Озвучить итоги")
                    }
                    OutlinedButton(
                        onClick = onResetScoreboard
                    ) {
                        Text("🔄 Сброс")
                    }
                }
            }
        }

        // Category chips (automatically filtered for Solo 1-on-1 & 18+ mode!)
        val allow18 = state.plan.scenario.safeFor(state.guests).isAdult18Plus
        val visibleCategories = GameCategory.entries.filter { cat ->
            (!isSolo || cat.soloFriendly) &&
                (allow18 || cat != GameCategory.DRINKING_GAMES)
        }
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            FilterChip(
                selected = selectedCategory == null,
                onClick = { onSelectCategory(null) },
                label = { Text("🎲 Все") }
            )
            visibleCategories.forEach { cat ->
                FilterChip(
                    selected = selectedCategory == cat,
                    onClick = { onSelectCategory(cat) },
                    label = { Text("${cat.emoji} ${cat.titleRu}") }
                )
            }
        }

        // Active Game Card
        if (card != null) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "${card.category.emoji} ${card.category.titleRu}" +
                            if (card.isAdult18Plus) " • 18+" else "",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        SpeechText.forScreen(card.screenPrompt),
                        style = MaterialTheme.typography.titleMedium
                    )

                    if (state.showGameAnswer && !card.answerOrHint.isNullOrBlank()) {
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.secondary.copy(alpha = 0.18f)
                            )
                        ) {
                            Text(
                                "💡 ${SpeechText.forScreen(card.answerOrHint)}",
                                modifier = Modifier.padding(12.dp),
                                style = MaterialTheme.typography.bodyMedium
                            )
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        Button(
                            onClick = onSpeakCurrentCard,
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("🔊 Озвучить")
                        }
                        OutlinedButton(
                            onClick = onNextCard,
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("🎲 Следующий")
                        }
                    }

                    if (card.category == GameCategory.TRUTH_OR_FAKE) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            OutlinedButton(
                                onClick = { onSpokenGameAnswer("Not Fake", null) },
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("✅ Not Fake")
                            }
                            OutlinedButton(
                                onClick = { onSpokenGameAnswer("Fake", null) },
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("❌ Fake")
                            }
                        }
                    }

                    if (card.isContest) {
                        ContestWinner(state, onContestWon, onSetCompetitionMode)
                    } else {
                        SpokenAnswer(card, state, onListen, onSpokenGameAnswer)
                    }

                    if (!card.answerOrHint.isNullOrBlank()) {
                        OutlinedButton(
                            onClick = onRevealAndSpeakAnswer,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("💡 Показать и озвучить ответ")
                        }
                    }

                    OutlinedButton(
                        onClick = {
                            secretRevealed = false
                            secretOverlayOpen = true
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("🙈 Секретная карточка на экране (для 1 гостя)")
                    }

                    val tgGuests = state.guests.filter { it.telegramChatId != null }
                    if (tgGuests.isNotEmpty()) {
                        Text("✈️ Отправить секретно в личку Telegram:", style = MaterialTheme.typography.labelMedium)
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            tgGuests.forEach { g ->
                                AssistChip(
                                    onClick = { onSendSecretToGuest(g) },
                                    label = { Text("✈️ ${g.name}") }
                                )
                            }
                        }
                    }
                    state.telegramStatus?.let {
                        Text(it, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }

        // Fair voice dice & coin randomizer (SecureRandom + Skaz sound)
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
        ) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("🎲 Честный голосовой бросок (можно сказать «кинь кубики»)", style = MaterialTheme.typography.titleSmall)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    AssistChip(onClick = { onRollDice(1) }, label = { Text("🎲 1 кубик (1–6)") })
                    AssistChip(onClick = { onRollDice(2) }, label = { Text("🎲🎲 2 кубика (2–12)") })
                    AssistChip(onClick = onFlipCoin, label = { Text("🪙 Орёл / Решка") })
                }
                if (!isSolo) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "✈️ Коллективный жребий в Telegram (кто в магазин?):",
                        style = MaterialTheme.typography.labelMedium
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton(
                            onClick = onStartTelegramLottery,
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(if (state.telegramLotteryActive) "🎲 Ждём броски..." else "🎲 Запустить жребий")
                        }
                        if (state.telegramDiceRolls.isNotEmpty()) {
                            Button(onClick = onFinishTelegramLottery) {
                                Text("🏁 Итог (${state.telegramDiceRolls.size})")
                            }
                        }
                    }
                    if (state.telegramDiceRolls.isNotEmpty()) {
                        val board = state.telegramDiceRolls.entries
                            .sortedByDescending { it.value }
                            .joinToString(" • ") { "${it.key}: ${it.value}" }
                        Text("Броски: $board", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                    }
                }
            }
        }

        // AI endless round generator + Flight/Cruise Offline Pack Generator (no internet needed!)
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
        ) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("✈️ Запас игр в дорогу (самолёт / круиз без интернета)", style = MaterialTheme.typography.titleSmall)
                Text(
                    state.offlinePackStatus
                        ?: "📦 В офлайн-запасе от ИИ: ${state.customOfflineGamesCount} раундов. Генерируйте заранее — сохраняется после каждой пачки.",
                    style = MaterialTheme.typography.bodySmall
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    FilterChip(
                        selected = state.useWikipediaFacts,
                        onClick = { onToggleWikipediaFacts(!state.useWikipediaFacts) },
                        label = { Text("🌐 Факты из Википедии") }
                    )
                    AssistChip(
                        onClick = { bookPickerLauncher.launch(arrayOf("text/plain", "text/markdown", "*/*")) },
                        label = { Text("📖 Загрузить книгу (.txt)") }
                    )
                    if (state.importedBooks.isNotEmpty()) {
                        AssistChip(
                            onClick = onClearBooks,
                            label = { Text("🗑 Книги (${state.importedBooks.size})") }
                        )
                    }
                }
                if (state.importedBooks.isNotEmpty()) {
                    Text(
                        "📚 Загруженные источники: ${state.importedBooks.joinToString(", ")}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    AssistChip(
                        onClick = onGenerateAiRound,
                        enabled = !state.isGeneratingGameRound,
                        label = { Text("✨ +1 сейчас") }
                    )
                    AssistChip(
                        onClick = { onGenerateOfflinePack(25) },
                        enabled = !state.isGeneratingGameRound,
                        label = { Text("📦 +25 раундов") }
                    )
                    AssistChip(
                        onClick = { onGenerateOfflinePack(50) },
                        enabled = !state.isGeneratingGameRound,
                        label = { Text("📦 +50 раундов") }
                    )
                    AssistChip(
                        onClick = { onGenerateOfflinePack(100) },
                        enabled = !state.isGeneratingGameRound,
                        label = { Text("📦 +100 раундов") }
                    )
                }
                if (state.isGeneratingGameRound) {
                    OutlinedButton(
                        onClick = onStopOfflinePack,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("⏹ Стоп (уже готовое сохранено)")
                    }
                } else {
                    Button(
                        onClick = onGenerateFlightMegaPack,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("✈️ Мега-пак в дорогу (~150+ раундов по всем играм)")
                    }
                }
            }
        }

        // Voice Battleship 5x5 (1-on-1 with Tamada!)
        val bs = state.battleship
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
        ) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("🚢 Голосовой Морской бой (5×5)", style = MaterialTheme.typography.titleSmall)
                    OutlinedButton(onClick = onStartBattleship) {
                        Text(if (bs.active) "Новая партия" else "▶ Играть")
                    }
                }
                Text(bs.lastCommentary, style = MaterialTheme.typography.bodySmall)

                if (bs.active && bs.aiBoard.size == VoiceBattleshipEngine.SIZE) {
                    // Compact 5x5 grid: tap a cell OR say "Б3" via the voice button!
                    for (r in 0 until VoiceBattleshipEngine.SIZE) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            for (c in 0 until VoiceBattleshipEngine.SIZE) {
                                val cell = bs.aiBoard[r][c]
                                val label = when (cell) {
                                    CellState.HIT -> "💥"
                                    CellState.MISS -> "•"
                                    else -> "${VoiceBattleshipEngine.COLS_RU[c]}${r + 1}"
                                }
                                OutlinedButton(
                                    onClick = { onFireBattleship(r, c) },
                                    enabled = bs.winner == null && cell != CellState.HIT && cell != CellState.MISS,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text(label, style = MaterialTheme.typography.labelSmall)
                                }
                            }
                        }
                    }
                }
            }
        }

        // Quick Dance Pause button (plays energetic music via Skaz + invites dance lovers)
        Button(
            onClick = onStartDanceBreak,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                if (state.isMusicPlaying) "💃 Объявить танцевальную паузу (музыка играет)"
                else "💃 Включить танцы и музыку (Skaz)"
            )
        }

        Spacer(Modifier.height(12.dp))
    }
}

/** Microphone buttons, one for each language of whoever answers now. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SpokenAnswer(
    card: GameCard,
    state: TamadaUiState,
    onListen: OnDeviceListener,
    onAnswer: (String, PartyLanguage?) -> Unit
) {
    // Saveable: the dictation dialog is another app and may outlive this screen.
    var pendingSpeechLang by rememberSaveable { mutableStateOf<PartyLanguage?>(null) }
    val players = state.scoreboard.activePlayerLanguage?.let { listOf(it) }
        ?: state.plan.scenario.languages.ifEmpty { listOf(PartyLanguage.RU) }
    val languages = card.answerIn?.let { listOf(it) } ?: players
    val dictate = rememberDictation(onListen, { listeningTo(card, it, players) }) { onAnswer(it, pendingSpeechLang) }

    val speech = state.speechModels
    if (speech.isSupported && languages.any { SpeechPack.of(it.bcp47) !in speech.ready }) {
        Text(
            "Чтобы Тамада сам слышал ответы без интернета, скачайте языки в ⚙️ Настройках → «Распознавание речи».",
            style = MaterialTheme.typography.bodySmall
        )
    }
    if (languages.size == 1) {
        val lang = languages.first()
        Button(
            onClick = {
                pendingSpeechLang = lang
                dictate(lang.bcp47, "Скажи ответ (${lang.label}) или «кинь кубики»")
            },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("🎙 Ответить голосом (${lang.code.uppercase()})")
        }
    } else {
        Text(
            "🎙 Ответить голосом на своём языке (проверка работает на всех языках):",
            style = MaterialTheme.typography.labelMedium
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            languages.forEach { lang ->
                Button(
                    onClick = {
                        pendingSpeechLang = lang
                        dictate(lang.bcp47, "Speak answer (${lang.label})")
                    }
                ) {
                    Text("🎙 ${lang.label}")
                }
            }
        }
    }
}

private fun listeningTo(card: GameCard, languageTag: String, players: List<PartyLanguage>): Listening {
    val text = card.polyglot ?: return Listening()
    val spoken = PartyLanguage.entries.first { it.bcp47 == languageTag }
    val rule = text.rule as? AnswerRule.ManyOf
    return Listening(
        seconds = rule?.seconds,
        words = card.wordsToExpect(spoken),
        progress = rule?.let { { heard -> "Засчитано: ${WordCounter.namedIn(heard, it.theme, players).size} из ${it.goal}" } }
    )
}

/** In a contest people compete with each other, and the table sees who has won. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ContestWinner(
    state: TamadaUiState,
    onWon: (String?) -> Unit,
    onSetCompetitionMode: (GameCompetitionMode) -> Unit
) {
    if (state.scoreboard.mode != GameCompetitionMode.INDIVIDUAL_TURNS) {
        Text("В конкурсах люди соревнуются друг с другом, поэтому очки получает каждый сам.", style = MaterialTheme.typography.bodySmall)
        OutlinedButton(
            onClick = { onSetCompetitionMode(GameCompetitionMode.INDIVIDUAL_TURNS) },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("${GameCompetitionMode.INDIVIDUAL_TURNS.emoji} Считать очки каждому")
        }
        return
    }
    Text("🏅 Кто победил?", style = MaterialTheme.typography.labelMedium)
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        state.scoreboard.players.forEach { name ->
            Button(onClick = { onWon(name) }, enabled = !state.showGameAnswer) { Text(name) }
        }
        OutlinedButton(onClick = { onWon(null) }, enabled = !state.showGameAnswer) { Text("🤝 Ничья") }
    }
}
