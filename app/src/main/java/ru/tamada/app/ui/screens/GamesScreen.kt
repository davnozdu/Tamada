package ru.tamada.app.ui.screens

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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import ru.tamada.app.domain.GameCategory
import ru.tamada.app.domain.Guest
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
    onSendSecretToGuest: (Guest) -> Unit
) {
    val selectedCategory = state.selectedGameCategory
    val card = state.activeGameCard
    var secretOverlayOpen by remember { mutableStateOf(false) }
    var secretRevealed by remember { mutableStateOf(false) }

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
                    Text(card.prompt, style = MaterialTheme.typography.headlineSmall)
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

        // Category chips (automatically filtered for Solo 1-on-1 mode!)
        val visibleCategories = if (isSolo) {
            GameCategory.entries.filter { it.soloFriendly }
        } else {
            GameCategory.entries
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
                        card.prompt,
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
                                "💡 ${card.answerOrHint}",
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

        // AI endless round generator
        OutlinedButton(
            onClick = onGenerateAiRound,
            enabled = !state.isGeneratingGameRound,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                if (state.isGeneratingGameRound) {
                    "✨ Придумываем новый раунд..."
                } else {
                    "✨ Придумать свежий раунд через ИИ"
                }
            )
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
