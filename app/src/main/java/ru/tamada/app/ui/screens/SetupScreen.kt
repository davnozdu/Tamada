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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import ru.tamada.app.domain.PartyMode
import ru.tamada.app.ipc.IpcConnectionState
import ru.tamada.app.ui.TamadaUiState
import kotlin.math.roundToInt

@Composable
fun SetupScreen(
    state: TamadaUiState,
    onSelectMode: (PartyMode) -> Unit,
    onChangeHours: (Int) -> Unit,
    onUpdateBottles: (String, Int) -> Unit,
    onReconnectIpc: () -> Unit,
    onNextToGuests: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text("План праздника", style = MaterialTheme.typography.headlineMedium)

        // IPC status card for Skaz + Raya
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Связка приложений (AIDL IPC)", style = MaterialTheme.typography.titleMedium)
                    IconButton(onClick = onReconnectIpc) {
                        Icon(Icons.Default.Refresh, contentDescription = "Переподключить IPC")
                    }
                }
                IpcStatusRow("Skaz (Голос + Звуки)", state.skazState)
                IpcStatusRow("Рая (Уши + STT + LLM)", state.rayaState)
            }
        }

        // Format selector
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

        // Duration slider
        val hours = (state.plan.durationMinutes / 60).coerceIn(1, 8)
        Text("Длительность застолья: $hours ч.", style = MaterialTheme.typography.titleMedium)
        Slider(
            value = hours.toFloat(),
            onValueChange = { onChangeHours(it.roundToInt()) },
            valueRange = 1f..8f,
            steps = 6
        )

        // Drink inventory
        if (state.plan.mode != PartyMode.KIDS) {
            Text("Запас напитков (для расчёта темпа тостов)", style = MaterialTheme.typography.titleMedium)
            state.plan.drinks.forEach { drink ->
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(drink.name, style = MaterialTheme.typography.titleSmall)
                            Text(
                                "${drink.totalBottles} бут. (~${drink.totalServings} порций)",
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(onClick = { onUpdateBottles(drink.id, -1) }) {
                                Icon(Icons.Default.Remove, contentDescription = "Уменьшить")
                            }
                            Text("${drink.totalBottles}", style = MaterialTheme.typography.titleMedium)
                            IconButton(onClick = { onUpdateBottles(drink.id, +1) }) {
                                Icon(Icons.Default.Add, contentDescription = "Увеличить")
                            }
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(8.dp))
        Button(
            onClick = onNextToGuests,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("Далее: Регистрация гостей (${state.guests.size})")
        }
    }
}

@Composable
private fun IpcStatusRow(label: String, state: IpcConnectionState) {
    val dot = when (state) {
        IpcConnectionState.CONNECTED -> "🟢"
        IpcConnectionState.CONNECTING -> "🟡"
        IpcConnectionState.FALLBACK -> "🟠"
    }
    Text("$dot $label: ${state.labelRu}", style = MaterialTheme.typography.bodySmall)
}
