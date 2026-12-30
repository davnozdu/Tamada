package ru.tamada.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import ru.tamada.app.ui.TamadaUiState

@Composable
fun GuestCheckInScreen(
    state: TamadaUiState,
    onRecordAndAddGuest: (name: String, isChild: Boolean, preferredDrink: String) -> Unit,
    onQuickAddGuest: (name: String, isChild: Boolean, preferredDrink: String) -> Unit,
    onStartLive: () -> Unit
) {
    var name by remember { mutableStateOf("") }
    var preferredDrink by remember { mutableStateOf("Вино") }
    var isChild by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("Гости на входе", style = MaterialTheme.typography.headlineMedium)
        Text(
            "Пусть каждый гость представится за 10 секунд — образец голоса уйдёт в «Раю» для персонального обращения по имени.",
            style = MaterialTheme.typography.bodySmall
        )

        OutlinedTextField(
            value = name,
            onValueChange = { name = it },
            label = { Text("Имя гостя (например, Саша)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )

        Row(verticalAlignment = Alignment.CenterVertically) {
            Checkbox(checked = isChild, onCheckedChange = { isChild = it })
            Text("Ребёнок (включает детские игры и голос Деда Мороза)")
        }

        if (!isChild) {
            OutlinedTextField(
                value = preferredDrink,
                onValueChange = { preferredDrink = it },
                label = { Text("Что пьёт сегодня (Вино / Пиво / Водка / Б/а)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            Button(
                onClick = {
                    onRecordAndAddGuest(name, isChild, preferredDrink)
                    name = ""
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
                    onQuickAddGuest(name, isChild, preferredDrink)
                    name = ""
                },
                enabled = name.isNotBlank() && !state.isRecordingSample
            ) {
                Icon(Icons.Default.PersonAdd, contentDescription = null)
                Spacer(Modifier.padding(2.dp))
                Text("Без записи")
            }
        }

        Text("Зарегистрировано: ${state.guests.size}", style = MaterialTheme.typography.titleMedium)

        LazyColumn(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(state.guests, key = { it.id }) { guest ->
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            val badge = if (guest.isChild) "🧒 Ребёнок" else "🥂 ${guest.preferredDrink}"
                            Text("${guest.name}  •  $badge", style = MaterialTheme.typography.titleSmall)
                            val voiceLabel = if (guest.voiceEnrolled) "Голос записан" else "Без голосового слепка"
                            Text(voiceLabel, style = MaterialTheme.typography.bodySmall)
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
    }
}
