package ru.tamada.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import ru.tamada.app.domain.GameCard
import ru.tamada.app.domain.GameCategory
import ru.tamada.app.domain.GameCompetitionMode
import ru.tamada.app.domain.Guest
import ru.tamada.app.domain.PartyLanguage
import ru.tamada.app.domain.WordCounter
import ru.tamada.app.ipc.SpeechText
import ru.tamada.app.speech.Listening
import ru.tamada.app.speech.SpeechPack
import ru.tamada.app.ui.TamadaUiState

/** One round on the screen: the task, the answer and the way to the next one. */
@Composable
internal fun GameRound(
    state: TamadaUiState,
    onBack: () -> Unit,
    onNextCard: () -> Unit,
    onSpeak: () -> Unit,
    onRevealAnswer: () -> Unit,
    onGenerateAiRound: () -> Unit,
    onStartDanceBreak: () -> Unit,
    onSendSecretToGuest: (Guest) -> Unit,
    onAnswer: (String, PartyLanguage?) -> Unit,
    onSetCompetitionMode: (GameCompetitionMode) -> Unit,
    onListen: OnDeviceListener,
    onResetScoreboard: () -> Unit,
    onAnnounceWinner: () -> Unit,
    onContestWon: (winner: String?) -> Unit,
    onOpenSpeechSettings: () -> Unit
) {
    val card = state.activeGameCard
    var isSecret by remember { mutableStateOf(false) }
    if (isSecret && card != null) {
        SecretCard(card) { isSecret = false }
        return
    }

    val title = state.selectedGameCategory?.let { "${it.emoji} ${it.titleRu}" } ?: "🎲 Все игры подряд"
    GamePage(title, onBack) {
        Score(state, onAnnounceWinner, onResetScoreboard)
        if (card == null) {
            Text("Для этой игры пока нет заданий на ваших языках.")
            return@GamePage
        }

        val hasAnswer = !card.answerOrHint.isNullOrBlank()
        val isOver = state.showGameAnswer && (hasAnswer || card.polyglot != null)
        Panel {
            if (state.selectedGameCategory == null) {
                Text(
                    "${card.category.emoji} ${card.category.titleRu}",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            Text(SpeechText.forScreen(card.screenPrompt), style = MaterialTheme.typography.titleLarge)
            val reply = state.gameReply?.takeIf { it.cardId == card.id }?.text
            if (reply != null) {
                Text(SpeechText.forScreen(reply), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.secondary)
            } else if (isOver && hasAnswer) {
                Text(
                    "💡 ${SpeechText.forScreen(card.answerOrHint.orEmpty())}",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.secondary
                )
            }
        }

        when {
            card.isContest -> ContestWinner(state, onContestWon, onSetCompetitionMode)
            card.category == GameCategory.DANCE_PAUSE -> {
                Button(onClick = onStartDanceBreak, modifier = Modifier.fillMaxWidth()) { Text("💃 Включить музыку") }
                state.extrasStatus?.let { Hint(it) }
            }
            !isOver -> {
                if (card.category == GameCategory.TRUTH_OR_FAKE) TrueOrFake(state, onAnswer)
                SpokenAnswer(card, state, onListen, onAnswer, onOpenSpeechSettings)
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            OutlinedButton(onClick = onSpeak, modifier = Modifier.weight(1f)) { Text("🔊 Прочитать") }
            if (hasAnswer && !isOver) {
                OutlinedButton(onClick = onRevealAnswer, modifier = Modifier.weight(1f)) { Text("💡 Ответ") }
            }
        }
        if (isOver) {
            Button(onClick = onNextCard, modifier = Modifier.fillMaxWidth()) { Text("Дальше") }
        } else {
            OutlinedButton(onClick = onNextCard, modifier = Modifier.fillMaxWidth()) { Text("Другое задание") }
        }

        // A charade is for one pair of eyes only, so there the secret card is the main thing.
        Section("🙈 Показать или отправить одному", initiallyOpen = card.category == GameCategory.SEATED_CHARADES) {
            OutlinedButton(onClick = { isSecret = true }, modifier = Modifier.fillMaxWidth()) {
                Text("Показать на экране, пока остальные отвернулись")
            }
            val reachable = state.guests.filter { it.telegramChatId != null }
            if (reachable.isNotEmpty()) {
                Text("Отправить в Telegram", style = MaterialTheme.typography.labelLarge)
                Chips {
                    reachable.forEach { guest ->
                        AssistChip(onClick = { onSendSecretToGuest(guest) }, label = { Text("✈️ ${guest.name}") })
                    }
                }
                state.telegramStatus?.let { Hint(it) }
            }
        }
        if (!card.category.madeByTamada) {
            TextButton(onClick = onGenerateAiRound, enabled = !state.isGeneratingGameRound, modifier = Modifier.fillMaxWidth()) {
                Text(if (state.isGeneratingGameRound) "✨ ИИ придумывает…" else "✨ Пусть ИИ придумает новое")
            }
        }
    }
}

@Composable
private fun Score(state: TamadaUiState, onAnnounceWinner: () -> Unit, onReset: () -> Unit) {
    val board = state.scoreboard
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(modifier = Modifier.weight(1f)) {
            Text(board.leaderboardText(), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.secondary)
            if (board.mode == GameCompetitionMode.INDIVIDUAL_TURNS) Hint("Отвечает ${board.activePlayerName}")
        }
        if (board.roundsPlayed > 0) {
            TextButton(onClick = onAnnounceWinner) { Text("Итоги") }
            TextButton(onClick = onReset) { Text("Сбросить") }
        }
    }
}

/** One guest looks while the others turn away: a tap shows the task, another one hides it. */
@Composable
private fun SecretCard(card: GameCard, onClose: () -> Unit) {
    var isShown by remember { mutableStateOf(false) }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF0E1318))
            .clickable { if (isShown) onClose() else isShown = true }
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
            if (isShown) {
                Text(SpeechText.forScreen(card.prompt), style = MaterialTheme.typography.headlineSmall)
                Hint("Нажмите ещё раз, чтобы спрятать.")
            } else {
                Text("🙈 Секретное задание", style = MaterialTheme.typography.headlineMedium)
                Text("Остальные отвернулись? Нажмите, чтобы посмотреть.", style = MaterialTheme.typography.bodyLarge)
            }
        }
    }
}

@Composable
private fun TrueOrFake(state: TamadaUiState, onAnswer: (String, PartyLanguage?) -> Unit) {
    val isRussianTable = state.plan.scenario.languages.all { it == PartyLanguage.RU }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
        Button(onClick = { onAnswer("Not Fake", null) }, modifier = Modifier.weight(1f)) {
            Text(if (isRussianTable) "✅ Верю" else "✅ Not Fake")
        }
        Button(onClick = { onAnswer("Fake", null) }, modifier = Modifier.weight(1f)) {
            Text(if (isRussianTable) "❌ Не верю" else "❌ Fake")
        }
    }
}

/** Microphone buttons, one for each language of whoever answers now. */
@Composable
private fun SpokenAnswer(
    card: GameCard,
    state: TamadaUiState,
    onListen: OnDeviceListener,
    onAnswer: (String, PartyLanguage?) -> Unit,
    onOpenSpeechSettings: () -> Unit
) {
    // Saveable: the dictation dialog is another app and may outlive this screen.
    var pendingSpeechLang by rememberSaveable { mutableStateOf<PartyLanguage?>(null) }
    val players = state.scoreboard.activePlayerLanguage?.let { listOf(it) }
        ?: state.plan.scenario.languages.ifEmpty { listOf(PartyLanguage.RU) }
    val languages = card.answerIn?.let { listOf(it) } ?: players
    val dictate = rememberDictation(onListen, { listeningTo(card, it, players) }) { onAnswer(it, pendingSpeechLang) }

    fun listenIn(lang: PartyLanguage) {
        pendingSpeechLang = lang
        dictate(lang.bcp47, if (lang == PartyLanguage.RU) "Говорите ответ" else "Говорите ответ: ${lang.label}")
    }
    if (languages.size == 1) {
        val lang = languages.first()
        Button(onClick = { listenIn(lang) }, modifier = Modifier.fillMaxWidth()) {
            Text(if (lang == PartyLanguage.RU) "🎙 Ответить голосом" else "🎙 Ответить голосом: ${lang.label}")
        }
    } else {
        Text("🎙 Ответить голосом", style = MaterialTheme.typography.labelLarge)
        Chips {
            languages.forEach { lang -> Button(onClick = { listenIn(lang) }) { Text(lang.label) } }
        }
    }
    val speech = state.speechModels
    if (speech.isSupported && languages.any { SpeechPack.of(it.bcp47) !in speech.ready }) {
        TextButton(onClick = onOpenSpeechSettings) { Text("⬇️ Скачать распознавание речи, чтобы отвечать без интернета") }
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
@Composable
private fun ContestWinner(
    state: TamadaUiState,
    onWon: (String?) -> Unit,
    onSetCompetitionMode: (GameCompetitionMode) -> Unit
) {
    if (state.scoreboard.mode != GameCompetitionMode.INDIVIDUAL_TURNS) {
        Hint("В конкурсах люди соревнуются друг с другом, поэтому очки получает каждый сам.")
        Button(onClick = { onSetCompetitionMode(GameCompetitionMode.INDIVIDUAL_TURNS) }, modifier = Modifier.fillMaxWidth()) {
            Text("🏆 Считать очки каждому")
        }
        return
    }
    if (state.showGameAnswer) return
    Text("🏅 Кто победил?", style = MaterialTheme.typography.labelLarge)
    Chips {
        state.scoreboard.players.forEach { name -> Button(onClick = { onWon(name) }) { Text(name) } }
        OutlinedButton(onClick = { onWon(null) }) { Text("🤝 Ничья") }
    }
}
