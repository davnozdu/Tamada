package ru.tamada.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import ru.tamada.app.domain.PartyMode
import ru.tamada.app.ui.TamadaUiState
import kotlin.math.roundToInt

/**
 * Per-Event Plan tab (clean — only settings specific to THIS event:
 * title, format, duration, and free-form table description for food, menu, alcohol & drinks).
 */
@Composable
fun SetupScreen(
    state: TamadaUiState,
    onUpdateEventTitle: (String) -> Unit,
    onExportEvent: () -> Unit,
    onSelectMode: (PartyMode) -> Unit,
    onChangeHours: (Int) -> Unit,
    onUpdateTableMenuText: (String) -> Unit,
    onNextToGuests: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text("План и стол", style = MaterialTheme.typography.headlineMedium)

        OutlinedTextField(
            value = state.eventTitle,
            onValueChange = onUpdateEventTitle,
            label = { Text("Название мероприятия") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )

        Text("Формат вечера", style = MaterialTheme.typography.titleMedium)
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            PartyMode.entries.forEach { mode ->
                FilterChip(
                    selected = state.plan.mode == mode,
                    onClick = { onSelectMode(mode) },
                    label = { Text(mode.titleRu) }
                )
            }
        }

        val hours = (state.plan.durationMinutes / 60).coerceIn(1, 8)
        Text("Длительность застолья: $hours ч.", style = MaterialTheme.typography.titleMedium)
        Slider(
            value = hours.toFloat(),
            onValueChange = { onChangeHours(it.roundToInt()) },
            valueRange = 1f..8f,
            steps = 6
        )

        // Free-form table description (replaces rigid bottle counters)
        Text("Стол своими словами", style = MaterialTheme.typography.titleMedium)
        Text(
            "Напишите блюда, меню, количество алкоголя и других напитков для планирования вечера.",
            style = MaterialTheme.typography.bodySmall
        )
        OutlinedTextField(
            value = state.plan.tableMenuText,
            onValueChange = onUpdateTableMenuText,
            label = { Text("Меню, блюда, алкоголь и другие напитки") },
            placeholder = {
                Text("Напр.: Оливье, селёдка под шубой, горячее с картошкой, 4 бутылки вина, 2 шампанского, виски, соки и минералка...")
            },
            minLines = 4,
            maxLines = 8,
            modifier = Modifier.fillMaxWidth()
        )

        OutlinedButton(
            onClick = onExportEvent,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("📤 Экспортировать карточку мероприятия (JSON)")
        }

        Button(
            onClick = onNextToGuests,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("Далее: Гости (${state.guests.count { it.isPresent }})")
        }
        Spacer(Modifier.height(12.dp))
    }
}
