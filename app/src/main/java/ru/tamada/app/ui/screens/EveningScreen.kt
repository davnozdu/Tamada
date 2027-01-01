package ru.tamada.app.ui.screens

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
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import ru.tamada.app.domain.CompanionInitiative
import ru.tamada.app.domain.PartyAtmosphere
import ru.tamada.app.domain.PartyLanguage
import ru.tamada.app.domain.PartyOccasion
import ru.tamada.app.domain.ScenarioSettings
import ru.tamada.app.domain.SoloProfile
import ru.tamada.app.speech.Listening
import ru.tamada.app.ui.TamadaUiState
import kotlin.math.roundToInt

/** Everything decided about the evening beforehand: the main questions in sight, the rest in sections. */
@Composable
fun EveningScreen(
    state: TamadaUiState,
    onUpdateEventTitle: (String) -> Unit,
    onChangeHours: (Int) -> Unit,
    onUpdateTableMenuText: (String) -> Unit,
    onUpdateScenario: (ScenarioSettings) -> Unit,
    onUpdateSoloProfile: (SoloProfile) -> Unit,
    onDictatedSoloInfo: (String) -> Unit,
    onListen: OnDeviceListener,
    onGenerateScenario: () -> Unit,
    onNext: () -> Unit
) {
    val sc = state.plan.scenario

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        OutlinedTextField(
            value = state.eventTitle,
            onValueChange = onUpdateEventTitle,
            label = { Text("Название") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )

        Panel("Кто собрался") {
            Choice(
                PartyOccasion.entries, { it.titleRu }, { it == sc.occasion },
                onSelect = { onUpdateScenario(sc.copy(occasion = it)) }
            )
        }

        Panel("На каких языках говорим") {
            Choice(
                PartyLanguage.entries, { it.label }, { it in sc.languages },
                onSelect = { lang ->
                    val next = if (lang in sc.languages) (sc.languages - lang).ifEmpty { listOf(lang) } else sc.languages + lang
                    onUpdateScenario(sc.copy(languages = next))
                }
            )
        }

        Panel("Настроение и время") {
            Choice(
                PartyAtmosphere.entries, { it.titleRu }, { it == sc.atmosphere },
                onSelect = { onUpdateScenario(sc.copy(atmosphere = it)) }
            )
            val hours = (state.plan.durationMinutes / 60).coerceIn(1, 8)
            Text("Сколько продлится: $hours ч.", style = MaterialTheme.typography.bodyMedium)
            Slider(
                value = hours.toFloat(),
                onValueChange = { onChangeHours(it.roundToInt()) },
                valueRange = 1f..8f,
                steps = 6
            )
        }

        if (state.plan.isSolo) {
            AboutYou(state.soloProfile, onUpdateSoloProfile, onDictatedSoloInfo, onListen)
            Initiative(sc, onUpdateScenario)
        }
        Programme(sc, onUpdateScenario)
        Humour(state, onUpdateScenario)

        Section("🍽 Что на столе", state.plan.tableMenuText.trim().ifEmpty { "Не указано" }.oneLine()) {
            OutlinedTextField(
                value = state.plan.tableMenuText,
                onValueChange = onUpdateTableMenuText,
                label = { Text("Блюда и напитки") },
                placeholder = { Text("Оливье, горячее с картошкой, 4 бутылки вина, 2 шампанского, соки…") },
                minLines = 3,
                maxLines = 8,
                modifier = Modifier.fillMaxWidth()
            )
        }

        Section(
            "📜 Сценарий",
            if (sc.scenarioScript.isBlank()) "Не обязателен: без него Тамада ведёт вечер сам" else "Готов, можно править"
        ) {
            OutlinedTextField(
                value = sc.customDescription,
                onValueChange = { onUpdateScenario(sc.copy(customDescription = it)) },
                label = { Text("Что Тамаде важно знать") },
                placeholder = { Text("6 друзей, Саша любит рок, Маша не пьёт, хотим пару весёлых игр…") },
                minLines = 3,
                maxLines = 5,
                modifier = Modifier.fillMaxWidth()
            )
            Button(
                onClick = onGenerateScenario,
                enabled = !state.isGeneratingScenario,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(if (state.isGeneratingScenario) "✨ Пишем сценарий…" else "✨ Написать сценарий")
            }
            OutlinedTextField(
                value = sc.scenarioScript,
                onValueChange = { onUpdateScenario(sc.copy(scenarioScript = it)) },
                label = { Text("Сценарий (можно вставить свой)") },
                minLines = 5,
                maxLines = 12,
                modifier = Modifier.fillMaxWidth()
            )
        }

        Button(onClick = onNext, modifier = Modifier.fillMaxWidth()) {
            Text(if (state.plan.isSolo) "Дальше: игры" else "Дальше: гости")
        }
        Spacer(Modifier.height(12.dp))
    }
}

private fun String.oneLine() = lineSequence().first().let { if (it.length > 60) it.take(60) + "…" else it }

@Composable
private fun Programme(sc: ScenarioSettings, onUpdate: (ScenarioSettings) -> Unit) {
    val summary = listOf(
        if (sc.enableToasts) "тосты" else "без тостов",
        if (sc.allowMusicAndDance) "танцы" else "без танцев",
        if (sc.hasGifts) "подарки" else "без подарков"
    ).joinToString(", ").replaceFirstChar { it.uppercase() }

    Section("🥂 Тосты, танцы, подарки", summary) {
        ToggleRow("Тосты по ходу вечера", "Тамада сам предлагает сказать тост", sc.enableToasts) {
            onUpdate(sc.copy(enableToasts = it))
        }
        if (sc.enableToasts) {
            Text(
                (if (sc.randomToastInterval) "Не чаще чем раз в " else "Раз в ") + "${sc.toastIntervalMinutes} мин",
                style = MaterialTheme.typography.bodyMedium
            )
            Slider(
                value = sc.toastIntervalMinutes.toFloat(),
                onValueChange = { onUpdate(sc.copy(toastIntervalMinutes = it.roundToInt())) },
                valueRange = 5f..60f,
                steps = 10
            )
            ToggleRow("Не по часам", "Паузы между тостами разные, как у живого ведущего", sc.randomToastInterval) {
                onUpdate(sc.copy(randomToastInterval = it))
            }
        }
        ToggleRow("Музыка и танцы", "Предлагать танцевальные паузы", sc.allowMusicAndDance) {
            onUpdate(sc.copy(allowMusicAndDance = it))
        }
        ToggleRow("Будут дарить подарки", "Оставить для них время", sc.hasGifts) { onUpdate(sc.copy(hasGifts = it)) }
    }
}

@Composable
private fun Humour(state: TamadaUiState, onUpdate: (ScenarioSettings) -> Unit) {
    val sc = state.plan.scenario
    val isHeldBack = sc.safeFor(state.guests) != sc
    val summary = when {
        isHeldBack -> "За столом ребёнок, поэтому взрослое выключено"
        !sc.isAdult18Plus -> "Без взрослых тем и мата"
        else -> listOfNotNull("18+", "пикантные шутки".takeIf { sc.allowSpicyJokes }, "мат".takeIf { sc.allowProfanity }).joinToString(", ")
    }
    Section("🌶 Юмор", summary) {
        ToggleRow("Вечеринка 18+", "Взрослые темы и игры", sc.isAdult18Plus) {
            onUpdate(sc.copy(isAdult18Plus = it, allowSpicyJokes = it && sc.allowSpicyJokes, allowProfanity = it && sc.allowProfanity))
        }
        ToggleRow("Пикантные шутки", checked = sc.allowSpicyJokes) {
            onUpdate(sc.copy(isAdult18Plus = it || sc.isAdult18Plus, allowSpicyJokes = it))
        }
        ToggleRow("Крепкое словцо", "Только к месту", sc.allowProfanity) {
            onUpdate(sc.copy(isAdult18Plus = it || sc.isAdult18Plus, allowProfanity = it))
        }
    }
}

@Composable
private fun AboutYou(
    profile: SoloProfile,
    onUpdate: (SoloProfile) -> Unit,
    onDictated: (String) -> Unit,
    onListen: OnDeviceListener
) {
    val dictate = rememberDictation(onListen, { Listening(isStory = true) }, onText = onDictated)
    Section(
        "👤 О себе",
        profile.name.ifBlank { "Расскажи, чтобы было о чём поговорить" },
        initiallyOpen = profile.name.isBlank()
    ) {
        Hint("Запоминается для всех вечеров наедине.")
        Button(
            onClick = { dictate("ru-RU", "Расскажи о себе: характер, интересы, как любишь отдыхать") },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("🎤 Рассказать голосом")
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            OutlinedTextField(
                value = profile.name,
                onValueChange = { onUpdate(profile.copy(name = it)) },
                label = { Text("Имя") },
                singleLine = true,
                modifier = Modifier.weight(1.4f)
            )
            OutlinedTextField(
                value = profile.age,
                onValueChange = { onUpdate(profile.copy(age = it)) },
                label = { Text("Возраст") },
                singleLine = true,
                modifier = Modifier.weight(0.8f)
            )
        }
        OutlinedTextField(
            value = profile.birthday,
            onValueChange = { onUpdate(profile.copy(birthday = it)) },
            label = { Text("День рождения") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
            value = profile.eveningStyle,
            onValueChange = { onUpdate(profile.copy(eveningStyle = it)) },
            label = { Text("Как любишь проводить вечера") },
            minLines = 2,
            maxLines = 4,
            modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
            value = profile.characterAndTopics,
            onValueChange = { onUpdate(profile.copy(characterAndTopics = it)) },
            label = { Text("Характер, интересы, любимые темы") },
            minLines = 3,
            maxLines = 6,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@Composable
private fun Initiative(sc: ScenarioSettings, onUpdate: (ScenarioSettings) -> Unit) {
    Section(
        "🌙 Когда Тамада заговаривает сам",
        if (sc.soloInitiativeEnabled) "Не чаще чем раз в ${sc.soloInitiativeMinutes} мин" else "Никогда, только отвечает"
    ) {
        ToggleRow("Заговаривать самому", checked = sc.soloInitiativeEnabled) {
            onUpdate(sc.copy(soloInitiativeEnabled = it))
        }
        if (sc.soloInitiativeEnabled) {
            Choice(
                CompanionInitiative.entries, { it.titleRu }, { it == sc.companionInitiative },
                onSelect = { onUpdate(sc.copy(companionInitiative = it, soloInitiativeMinutes = it.defaultMinutes)) }
            )
            Text("Не чаще чем раз в ${sc.soloInitiativeMinutes} мин", style = MaterialTheme.typography.bodyMedium)
            Slider(
                value = sc.soloInitiativeMinutes.toFloat(),
                onValueChange = { onUpdate(sc.copy(soloInitiativeMinutes = it.roundToInt())) },
                valueRange = 2f..20f,
                steps = 17
            )
            ToggleRow("Спрашивать о делах и настроении", checked = sc.soloAskEmotionsAndNews) {
                onUpdate(sc.copy(soloAskEmotionsAndNews = it))
            }
            ToggleRow("Подкидывать темы, если повисла пауза", checked = sc.soloKeepConversation) {
                onUpdate(sc.copy(soloKeepConversation = it))
            }
            ToggleRow("Предлагать сыграть вдвоём", checked = sc.soloSuggestGames) {
                onUpdate(sc.copy(soloSuggestGames = it))
            }
        }
    }
}
