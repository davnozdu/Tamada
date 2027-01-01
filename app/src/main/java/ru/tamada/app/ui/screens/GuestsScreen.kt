package ru.tamada.app.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import ru.tamada.app.domain.Guest
import ru.tamada.app.domain.GuestTemperament
import ru.tamada.app.ui.TamadaUiState

typealias GuestAdder = (
    name: String,
    isChild: Boolean,
    preferredDrink: String,
    temperament: GuestTemperament,
    likesToasts: Boolean,
    likesDancing: Boolean,
    likesSpotlight: Boolean,
    characterNote: String
) -> Unit

@Composable
fun GuestsScreen(
    state: TamadaUiState,
    onRecordAndAddGuest: GuestAdder,
    onQuickAddGuest: GuestAdder,
    onRemoveGuest: (String) -> Unit,
    onCallGuestViaTelegram: (Guest) -> Unit,
    onToggleTelegramOnboarding: () -> Unit,
    onAddGuestFromDirectory: (Guest) -> Unit,
    onToggleGuestPresence: (String) -> Unit,
    onToggleGuestAlcohol: (String) -> Unit,
    onToggleGuestModerator: (String) -> Unit,
    onToggleGuestDj: (String) -> Unit,
    onOpenTelegramSettings: () -> Unit,
    onNext: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (state.isRecordingSample) {
            Panel { Text("🎤 Говорите, записываем голос: ${state.recordingSecondsLeft} с", style = MaterialTheme.typography.titleMedium) }
        }

        NewGuest(state, onRecordAndAddGuest, onQuickAddGuest)

        val regulars = state.guestDirectory.filter { saved -> state.guests.none { it.name.equals(saved.name, ignoreCase = true) } }
        if (regulars.isNotEmpty()) {
            Section("📚 Уже бывали у вас", "Добавить одним нажатием: ${regulars.size}", initiallyOpen = state.guests.isEmpty()) {
                Chips {
                    regulars.forEach { saved ->
                        AssistChip(onClick = { onAddGuestFromDirectory(saved) }, label = { Text("+ ${saved.name}") })
                    }
                }
            }
        }

        val hasBot = state.telegramConfig.botToken.isNotBlank()
        Section(
            "✈️ Гости записываются сами",
            when {
                !hasBot -> "Через Telegram-бота, он пока не подключён"
                state.isTelegramOnboardingActive -> "Бот ждёт гостей"
                else -> "Через Telegram-бота"
            }
        ) {
            Hint("Гость нажимает /start у бота на своём телефоне, присылает селфи и голосовое на 10 секунд, и его карточка появляется здесь сама.")
            if (hasBot) {
                Button(onClick = onToggleTelegramOnboarding, modifier = Modifier.fillMaxWidth()) {
                    Text(if (state.isTelegramOnboardingActive) "⏹ Больше никого не ждать" else "▶ Ждать гостей в Telegram")
                }
            } else {
                OutlinedButton(onClick = onOpenTelegramSettings, modifier = Modifier.fillMaxWidth()) {
                    Text("Подключить бота")
                }
            }
        }
        state.telegramStatus?.let { Hint(it) }

        if (state.guests.isNotEmpty()) {
            Text(
                "За столом ${state.guests.count { it.isPresent }} из ${state.guests.size}",
                style = MaterialTheme.typography.titleMedium
            )
            state.guests.forEach { guest ->
                key(guest.id) {
                    GuestCard(
                        guest, onToggleGuestPresence, onToggleGuestAlcohol, onToggleGuestModerator, onToggleGuestDj,
                        onCallGuestViaTelegram, onRemoveGuest
                    )
                }
            }
        }

        Button(onClick = onNext, modifier = Modifier.fillMaxWidth()) { Text("Дальше: игры") }
        Spacer(Modifier.height(12.dp))
    }
}

@Composable
private fun NewGuest(state: TamadaUiState, onRecordAndAdd: GuestAdder, onAdd: GuestAdder) {
    var name by rememberSaveable { mutableStateOf("") }
    var preferredDrink by rememberSaveable { mutableStateOf("Вино") }
    var isChild by rememberSaveable { mutableStateOf(false) }
    var temperament by rememberSaveable { mutableStateOf(GuestTemperament.BALANCED) }
    var likesToasts by rememberSaveable { mutableStateOf(true) }
    var likesDancing by rememberSaveable { mutableStateOf(true) }
    var likesSpotlight by rememberSaveable { mutableStateOf(true) }
    var characterNote by rememberSaveable { mutableStateOf("") }
    var hasDetails by rememberSaveable { mutableStateOf(false) }

    fun addWith(add: GuestAdder) {
        add(name, isChild, preferredDrink, temperament, likesToasts, likesDancing, likesSpotlight, characterNote)
        name = ""
        characterNote = ""
        isChild = false
        temperament = GuestTemperament.BALANCED
        likesToasts = true
        likesDancing = true
        likesSpotlight = true
    }

    Section("➕ Новый гость", "Достаточно имени", initiallyOpen = state.guests.isEmpty()) {
        OutlinedTextField(
            value = name,
            onValueChange = { name = it },
            label = { Text("Имя") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        ToggleRow("Это ребёнок", "Детские игры, никаких тостов и взрослых тем", isChild) {
            isChild = it
            if (it) likesToasts = false
        }
        if (hasDetails) {
            if (!isChild) {
                OutlinedTextField(
                    value = preferredDrink,
                    onValueChange = { preferredDrink = it },
                    label = { Text("Что пьёт") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
            Choice(
                GuestTemperament.entries, { it.titleRu }, { it == temperament },
                onSelect = {
                    temperament = it
                    likesToasts = !isChild && it.defaultLikesToasts
                    likesDancing = it.defaultLikesDancing
                    likesSpotlight = it.defaultLikesSpotlight
                }
            )
            if (!isChild) ToggleRow("Предлагать тосты", checked = likesToasts) { likesToasts = it }
            ToggleRow("Звать танцевать", checked = likesDancing) { likesDancing = it }
            ToggleRow("Звать в игры", checked = likesSpotlight) { likesSpotlight = it }
            OutlinedTextField(
                value = characterNote,
                onValueChange = { characterNote = it },
                label = { Text("Что ещё знать о госте (необязательно)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        } else {
            TextButton(onClick = { hasDetails = true }) { Text("Рассказать о госте подробнее") }
        }
        val canAdd = name.isNotBlank() && !state.isRecordingSample
        Button(onClick = { addWith(onAdd) }, enabled = canAdd, modifier = Modifier.fillMaxWidth()) { Text("Добавить") }
        OutlinedButton(onClick = { addWith(onRecordAndAdd) }, enabled = canAdd, modifier = Modifier.fillMaxWidth()) {
            Text("🎤 Добавить и записать голос (10 с)")
        }
        Hint("С образцом голоса Тамада узнаёт, кто говорит.")
    }
}

@Composable
private fun GuestCard(
    guest: Guest,
    onTogglePresence: (String) -> Unit,
    onToggleAlcohol: (String) -> Unit,
    onToggleModerator: (String) -> Unit,
    onToggleDj: (String) -> Unit,
    onCallViaTelegram: (Guest) -> Unit,
    onRemove: (String) -> Unit
) {
    var isOpen by rememberSaveable { mutableStateOf(false) }
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface.copy(alpha = if (guest.isPresent) 1f else 0.45f)
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(role = Role.Button) { isOpen = !isOpen }
                .padding(horizontal = 14.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                val roles = (if (guest.isModerator) " 👑" else "") + (if (guest.isDj) " 🎧" else "")
                Text(guest.name + roles, style = MaterialTheme.typography.titleMedium)
                Hint(
                    when {
                        guest.isChild -> "🧒 Ребёнок"
                        !guest.drinksAlcohol -> "🧃 Без алкоголя"
                        else -> "🥂 ${guest.preferredDrink}"
                    }
                )
            }
            FilterChip(
                selected = guest.isPresent,
                onClick = { onTogglePresence(guest.id) },
                label = { Text(if (guest.isPresent) "✅ За столом" else "Не пришёл") }
            )
            Icon(
                if (isOpen) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                contentDescription = if (isOpen) "Свернуть" else "Развернуть"
            )
        }
        if (isOpen) {
            Column(
                modifier = Modifier.padding(start = 14.dp, end = 14.dp, bottom = 10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                val traits = listOfNotNull(
                    guest.temperament.titleRu,
                    when {
                        guest.isChild -> null
                        guest.likesToasts -> "говорит тосты"
                        else -> "без тостов"
                    },
                    "танцует".takeIf { guest.likesDancing },
                    "в игры не звать".takeIf { !guest.likesSpotlight },
                    "есть фото".takeIf { guest.faceCaptured },
                    "есть голос".takeIf { guest.voiceEnrolled },
                    "есть в Telegram".takeIf { guest.telegramChatId != null },
                    guest.characterNote.takeIf { it.isNotBlank() }?.let { "«$it»" }
                )
                Hint(traits.joinToString(" • "))
                if (!guest.isChild) {
                    ToggleRow("Пьёт алкоголь", checked = guest.drinksAlcohol) { onToggleAlcohol(guest.id) }
                    ToggleRow("👑 Модератор", "Получает в Telegram напоминания и вопросы гостей", guest.isModerator) { onToggleModerator(guest.id) }
                    ToggleRow("🎧 Диджей", "Решает, какую музыку из заявок включить", guest.isDj) { onToggleDj(guest.id) }
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    if (guest.telegramChatId != null && guest.isPresent) {
                        OutlinedButton(onClick = { onCallViaTelegram(guest) }) { Text("📣 Позвать к столу") }
                    } else {
                        Spacer(Modifier)
                    }
                    DeleteButton(
                        question = "Убрать гостя ${guest.name}?",
                        explanation = "Гость исчезнет из этого праздника, но имя останется в общем справочнике. Образцы голоса и лица сотрутся, если гостя нет в других праздниках.",
                        onConfirmed = { onRemove(guest.id) }
                    )
                }
            }
        }
    }
}
