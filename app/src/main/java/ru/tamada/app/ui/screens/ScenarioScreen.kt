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
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import ru.tamada.app.domain.PartyAtmosphere
import ru.tamada.app.domain.PartyOccasion
import ru.tamada.app.domain.ScenarioSettings
import ru.tamada.app.ui.TamadaUiState
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ScenarioScreen(
    state: TamadaUiState,
    onUpdateScenario: (ScenarioSettings) -> Unit,
    onGenerateScenario: () -> Unit
) {
    val sc = state.plan.scenario

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text("Сценарий вечера", style = MaterialTheme.typography.headlineMedium)
        Text(
            "Задайте контекст встречи — нейросеть будет точно понимать стиль компании, частоту тостов и допустимый юмор.",
            style = MaterialTheme.typography.bodySmall
        )

        // 1. Occasion / company type
        Text("Кто собрался (повод и компания)", style = MaterialTheme.typography.titleMedium)
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            PartyOccasion.entries.forEach { occasion ->
                FilterChip(
                    selected = sc.occasion == occasion,
                    onClick = { onUpdateScenario(sc.copy(occasion = occasion)) },
                    label = { Text(occasion.titleRu) }
                )
            }
        }

        // 2. Atmosphere
        Text("Какую атмосферу держим", style = MaterialTheme.typography.titleMedium)
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            PartyAtmosphere.entries.forEach { atm ->
                FilterChip(
                    selected = sc.atmosphere == atm,
                    onClick = { onUpdateScenario(sc.copy(atmosphere = atm)) },
                    label = { Text(atm.titleRu) }
                )
            }
        }

        // 3. Toasts: Toggle (OFF by default) + Slider (minutes) + Random interval switch
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                ToggleRow(
                    title = "🥂 Тосты по ходу вечера",
                    subtitle = if (sc.enableToasts) sc.toastSummaryRu() else "По умолчанию выключено (без тостов)",
                    checked = sc.enableToasts,
                    onCheckedChange = { onUpdateScenario(sc.copy(enableToasts = it)) }
                )
                if (sc.enableToasts) {
                    ToggleRow(
                        title = "Случайный интервал",
                        subtitle = "Не по часам, а естественно (от минимума и чуть реже)",
                        checked = sc.randomToastInterval,
                        onCheckedChange = { onUpdateScenario(sc.copy(randomToastInterval = it)) }
                    )
                    val label = if (sc.randomToastInterval) {
                        "Минимальный интервал: ${sc.toastIntervalMinutes} мин"
                    } else {
                        "Интервал между тостами: ${sc.toastIntervalMinutes} мин"
                    }
                    Text(label, style = MaterialTheme.typography.bodyMedium)
                    Slider(
                        value = sc.toastIntervalMinutes.toFloat(),
                        onValueChange = { onUpdateScenario(sc.copy(toastIntervalMinutes = it.roundToInt())) },
                        valueRange = 5f..60f,
                        steps = 10
                    )
                }
            }
        }

        // 4. Boundaries & 18+ toggles
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Границы юмора и формат", style = MaterialTheme.typography.titleMedium)
                ToggleRow(
                    title = "Вечеринка 18+",
                    subtitle = "Взрослые темы и конкурсы",
                    checked = sc.isAdult18Plus,
                    onCheckedChange = { enabled ->
                        onUpdateScenario(
                            sc.copy(
                                isAdult18Plus = enabled,
                                allowSpicyJokes = if (!enabled) false else sc.allowSpicyJokes,
                                allowProfanity = if (!enabled) false else sc.allowProfanity
                            )
                        )
                    }
                )
                ToggleRow(
                    title = "Пошлые / пикантные шутки",
                    subtitle = "Разрешить озорной юмор",
                    checked = sc.allowSpicyJokes,
                    onCheckedChange = { enabled ->
                        onUpdateScenario(
                            sc.copy(
                                isAdult18Plus = if (enabled) true else sc.isAdult18Plus,
                                allowSpicyJokes = enabled
                            )
                        )
                    }
                )
                ToggleRow(
                    title = "Допускается мат / крепкое словцо",
                    subtitle = "Только к месту в шутках",
                    checked = sc.allowProfanity,
                    onCheckedChange = { enabled ->
                        onUpdateScenario(
                            sc.copy(
                                isAdult18Plus = if (enabled) true else sc.isAdult18Plus,
                                allowProfanity = enabled
                            )
                        )
                    }
                )
                ToggleRow(
                    title = "Музыка и танцы",
                    subtitle = "Предлагать танцевальные паузы",
                    checked = sc.allowMusicAndDance,
                    onCheckedChange = { onUpdateScenario(sc.copy(allowMusicAndDance = it)) }
                )
                ToggleRow(
                    title = "Будут дарить подарки",
                    subtitle = "Выделить время в сценарии на вручение подарков",
                    checked = sc.hasGifts,
                    onCheckedChange = { onUpdateScenario(sc.copy(hasGifts = it)) }
                )
            }
        }

        // 5. Custom description for the brain
        OutlinedTextField(
            value = sc.customDescription,
            onValueChange = { onUpdateScenario(sc.copy(customDescription = it)) },
            label = { Text("Описание вечера и гостей (для мозга ИИ)") },
            placeholder = { Text("Напр.: Новый год дома, 6 друзей, Саша любит рок, Маша не пьёт алкоголь, хотим пару весёлых игр без кринжа...") },
            minLines = 3,
            maxLines = 5,
            modifier = Modifier.fillMaxWidth()
        )

        // 6. Generate scenario button + editable script
        Button(
            onClick = onGenerateScenario,
            enabled = !state.isGeneratingScenario,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                if (state.isGeneratingScenario) "✨ Генерируем сценарий..." else "✨ Сгенерировать сценарий вечера"
            )
        }

        OutlinedTextField(
            value = sc.scenarioScript,
            onValueChange = { onUpdateScenario(sc.copy(scenarioScript = it)) },
            label = { Text("Готовый сценарий (можно вставить свой или править)") },
            placeholder = { Text("Нажмите «Сгенерировать сценарий» или вставьте сюда свой план по времени...") },
            minLines = 5,
            maxLines = 12,
            modifier = Modifier.fillMaxWidth()
        )

        Spacer(Modifier.height(12.dp))
    }
}

@Composable
private fun ToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyMedium)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f))
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
