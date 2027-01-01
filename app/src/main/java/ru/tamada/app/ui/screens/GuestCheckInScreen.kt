package ru.tamada.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import ru.tamada.app.domain.Guest
import ru.tamada.app.domain.GuestTemperament
import ru.tamada.app.ui.TamadaUiState

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun GuestCheckInScreen(
    state: TamadaUiState,
    onRecordAndAddGuest: (
        name: String,
        isChild: Boolean,
        preferredDrink: String,
        temperament: GuestTemperament,
        likesToasts: Boolean,
        likesDancing: Boolean,
        likesSpotlight: Boolean,
        characterNote: String
    ) -> Unit,
    onQuickAddGuest: (
        name: String,
        isChild: Boolean,
        preferredDrink: String,
        temperament: GuestTemperament,
        likesToasts: Boolean,
        likesDancing: Boolean,
        likesSpotlight: Boolean,
        characterNote: String
    ) -> Unit,
    onRemoveGuest: (String) -> Unit,
    onCallGuestViaTelegram: (Guest) -> Unit,
    onToggleTelegramOnboarding: () -> Unit,
    onAddGuestFromDirectory: (Guest) -> Unit,
    onToggleGuestPresence: (String) -> Unit,
    onToggleGuestAlcohol: (String) -> Unit,
    onToggleGuestModerator: (String) -> Unit,
    onToggleGuestDj: (String) -> Unit,
    onStartLive: () -> Unit
) {
    var name by remember { mutableStateOf("") }
    var preferredDrink by remember { mutableStateOf("Вино") }
    var isChild by remember { mutableStateOf(false) }
    var temperament by remember { mutableStateOf(GuestTemperament.BALANCED) }
    var likesToasts by remember { mutableStateOf(true) }
    var likesDancing by remember { mutableStateOf(true) }
    var likesSpotlight by remember { mutableStateOf(true) }
    var characterNote by remember { mutableStateOf("") }

    fun resetForm() {
        name = ""
        characterNote = ""
        isChild = false
        temperament = GuestTemperament.BALANCED
        likesToasts = true
        likesDancing = true
        likesSpotlight = true
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text("Гости и характер", style = MaterialTheme.typography.headlineMedium)
        Text(
            "Укажите темперамент и личные границы гостя — Тамада будет доброжелательным и не станет дёргать тех, кто хочет спокойно посидеть.",
            style = MaterialTheme.typography.bodySmall
        )

        // Reusable Permanent Guest Directory (1-tap add returning friends!)
        val availableFromDir = state.guestDirectory.filter { saved ->
            state.guests.none { it.name.equals(saved.name, ignoreCase = true) }
        }
        if (availableFromDir.isNotEmpty()) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("📚 База постоянных гостей (добавить в 1 клик)", style = MaterialTheme.typography.titleSmall)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        availableFromDir.forEach { saved ->
                            FilterChip(
                                selected = false,
                                onClick = { onAddGuestFromDirectory(saved) },
                                label = { Text("+ ${saved.name}") }
                            )
                        }
                    }
                }
            }
        }

        // Automatic Telegram onboarding (Selfie + 10s voice message from each guest's own phone!)
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
        ) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("🤖 Авто-сбор гостей через Telegram", style = MaterialTheme.typography.titleSmall)
                Text(
                    "Гости нажимают /start боту на своих телефонах -> бот просит селфи и 10-сек голосовое с фразой -> карточки создаются сами!",
                    style = MaterialTheme.typography.bodySmall
                )
                Button(
                    onClick = onToggleTelegramOnboarding,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        if (state.isTelegramOnboardingActive) "⏹ Остановить приём в Telegram"
                        else "▶ Запустить приём гостей в Telegram"
                    )
                }
                state.telegramStatus?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
            }
        }

        OutlinedTextField(
            value = name,
            onValueChange = { name = it },
            label = { Text("Имя гостя (например, Виктор)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )

        Row(verticalAlignment = Alignment.CenterVertically) {
            Checkbox(checked = isChild, onCheckedChange = {
                isChild = it
                if (it) likesToasts = false
            })
            Text("Ребёнок (детские игры и голос Деда Мороза)")
        }

        if (!isChild) {
            OutlinedTextField(
                value = preferredDrink,
                onValueChange = { preferredDrink = it },
                label = { Text("Что пьёт (Вино / Пиво / Водка / Чай / Сок)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        }

        // Temperament quick selector
        Text("Темперамент", style = MaterialTheme.typography.titleSmall)
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            GuestTemperament.entries.forEach { temp ->
                FilterChip(
                    selected = temperament == temp,
                    onClick = {
                        temperament = temp
                        likesToasts = if (isChild) false else temp.defaultLikesToasts
                        likesDancing = temp.defaultLikesDancing
                        likesSpotlight = temp.defaultLikesSpotlight
                    },
                    label = { Text(temp.titleRu) }
                )
            }
        }

        // Quick comfort toggles
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
        ) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                if (!isChild) {
                    GuestToggleRow("Предлагать говорить тосты", likesToasts) { likesToasts = it }
                }
                GuestToggleRow("Любит танцевать", likesDancing) { likesDancing = it }
                GuestToggleRow("Можно уделять внимание и звать в игры", likesSpotlight) { likesSpotlight = it }
            }
        }

        OutlinedTextField(
            value = characterNote,
            onValueChange = { characterNote = it },
            label = { Text("Характер / интересы словами (необязательно)") },
            placeholder = { Text("Напр.: любит гитару и шутки, не любит вставать при всех") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            Button(
                onClick = {
                    onRecordAndAddGuest(
                        name, isChild, preferredDrink,
                        temperament, likesToasts, likesDancing, likesSpotlight, characterNote
                    )
                    resetForm()
                },
                enabled = name.isNotBlank() && !state.isRecordingSample,
                modifier = Modifier.weight(1f)
            ) {
                Icon(Icons.Default.Mic, contentDescription = null)
                Spacer(Modifier.padding(4.dp))
                Text(
                    if (state.isRecordingSample) {
                        "Запись: ${state.recordingSecondsLeft} сек..."
                    } else {
                        "Записать 10 сек"
                    }
                )
            }

            OutlinedButton(
                onClick = {
                    onQuickAddGuest(
                        name, isChild, preferredDrink,
                        temperament, likesToasts, likesDancing, likesSpotlight, characterNote
                    )
                    resetForm()
                },
                enabled = name.isNotBlank() && !state.isRecordingSample
            ) {
                Icon(Icons.Default.PersonAdd, contentDescription = null)
                Spacer(Modifier.padding(2.dp))
                Text("Добавить")
            }
        }

        Text(
            "Список гостей (${state.guests.count { it.isPresent }} из ${state.guests.size} присутствуют)",
            style = MaterialTheme.typography.titleMedium
        )

        state.guests.forEach { guest ->
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(
                    containerColor = if (guest.isPresent) {
                        MaterialTheme.colorScheme.surface
                    } else {
                        MaterialTheme.colorScheme.surface.copy(alpha = 0.45f)
                    }
                )
            ) {
                Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            val badge = when {
                                guest.isChild -> "🧒 Ребёнок"
                                !guest.drinksAlcohol -> "🧃 Без алкоголя"
                                else -> "🥂 ${guest.preferredDrink}"
                            }
                            val statusPrefix = buildString {
                                if (!guest.isPresent) append("[Нет сегодня] ")
                                if (guest.isModerator) append("👑 ")
                                if (guest.isDj) append("🎧 ")
                            }
                            Text("$statusPrefix${guest.name} • $badge", style = MaterialTheme.typography.titleSmall)
                            val traits = buildList {
                                add(guest.temperament.titleRu)
                                if (guest.likesToasts) add("тосты ✓") else if (!guest.isChild) add("без тостов")
                                if (guest.likesDancing) add("танцы ✓")
                                if (!guest.likesSpotlight) add("не дёргать")
                                if (guest.faceCaptured) add("📸 фото ✓")
                                if (guest.voiceEnrolled) add("🎤 голос ✓")
                                if (guest.telegramChatId != null) add("✈️ TG ✓")
                            }.joinToString(" • ")
                            Text(traits, style = MaterialTheme.typography.bodySmall)
                            if (guest.characterNote.isNotBlank()) {
                                Text(
                                    "«${guest.characterNote}»",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                        DeleteButton(
                            question = "Убрать гостя ${guest.name}?",
                            explanation = "Гость исчезнет из этого мероприятия, но имя останется в общем справочнике. Образцы голоса и лица сотрутся, если гостя нет в других мероприятиях.",
                            onConfirmed = { onRemoveGuest(guest.id) }
                        )
                    }

                    // Quick inline controls: Presence toggle + Alcohol toggle + Telegram ping
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        FilterChip(
                            selected = guest.isPresent,
                            onClick = { onToggleGuestPresence(guest.id) },
                            label = { Text(if (guest.isPresent) "✅ Пришёл" else "⏸ Не пришёл") }
                        )
                        if (!guest.isChild) {
                            FilterChip(
                                selected = guest.drinksAlcohol,
                                onClick = { onToggleGuestAlcohol(guest.id) },
                                label = { Text(if (guest.drinksAlcohol) "🍷 Пьёт алко" else "🧃 Без алко") }
                            )
                            FilterChip(
                                selected = guest.isModerator,
                                onClick = { onToggleGuestModerator(guest.id) },
                                label = { Text(if (guest.isModerator) "👑 Модератор ✓" else "👑 Модератор") }
                            )
                            FilterChip(
                                selected = guest.isDj,
                                onClick = { onToggleGuestDj(guest.id) },
                                label = { Text(if (guest.isDj) "🎧 Диджей ✓" else "🎧 Диджей") }
                            )
                        }
                        if (guest.telegramChatId != null && guest.isPresent) {
                            OutlinedButton(onClick = { onCallGuestViaTelegram(guest) }) {
                                Text("📣 Позвать")
                            }
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(4.dp))
        Button(
            onClick = onStartLive,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("Поставить на штатив и запустить Тамаду")
        }
        Spacer(Modifier.height(12.dp))
    }
}

@Composable
private fun GuestToggleRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
