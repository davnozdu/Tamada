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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import ru.tamada.app.domain.EventCard
import ru.tamada.app.ui.TamadaUiState
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun EventsHomeScreen(
    state: TamadaUiState,
    onCreateNewEvent: (title: String) -> Unit,
    onOpenEvent: (EventCard) -> Unit,
    onExportEvent: (EventCard) -> Unit,
    onDeleteEvent: (String) -> Unit,
    onImportEventClick: () -> Unit,
    onOpenRemoteMode: () -> Unit,
    onStartSoloMode: () -> Unit
) {
    var showCreateDialog by remember { mutableStateOf(false) }
    var newEventTitle by remember { mutableStateOf("") }
    val dateFmt = remember { SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.getDefault()) }

    if (showCreateDialog) {
        AlertDialog(
            onDismissRequest = { showCreateDialog = false },
            title = { Text("Новое мероприятие") },
            text = {
                OutlinedTextField(
                    value = newEventTitle,
                    onValueChange = { newEventTitle = it },
                    label = { Text("Название (напр. Новый год 2027)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        val title = newEventTitle.trim().ifBlank { "Праздник ${state.savedEvents.size + 1}" }
                        newEventTitle = ""
                        showCreateDialog = false
                        onCreateNewEvent(title)
                    }
                ) {
                    Text("Создать и открыть")
                }
            },
            dismissButton = {
                TextButton(onClick = { showCreateDialog = false }) {
                    Text("Отмена")
                }
            }
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("🎉 Мои мероприятия", style = MaterialTheme.typography.headlineMedium)
        Text(
            "Выберите готовую карточку праздника или создайте новую — внутри хранятся сценарий, стол, гости, фото/голос и игры.",
            style = MaterialTheme.typography.bodySmall
        )

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            Button(
                onClick = { showCreateDialog = true },
                modifier = Modifier.weight(1f)
            ) {
                Icon(Icons.Default.Add, contentDescription = null)
                Spacer(Modifier.padding(3.dp))
                Text("Добавить мероприятие")
            }
            OutlinedButton(onClick = onImportEventClick) {
                Text("📥 Импорт")
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            OutlinedButton(
                onClick = onStartSoloMode,
                modifier = Modifier.weight(1f)
            ) {
                Text("🌙 Вечер одному")
            }
            OutlinedButton(
                onClick = onOpenRemoteMode,
                modifier = Modifier.weight(1f)
            ) {
                Text("📱 Пульт (2-й тел.)")
            }
        }

        state.eventStatusMessage?.let {
            Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
        }

        if (state.savedEvents.isEmpty()) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Text(
                    "Пока нет ни одного мероприятия. Нажмите «Добавить мероприятие», чтобы создать первую карточку!",
                    modifier = Modifier.padding(16.dp),
                    style = MaterialTheme.typography.bodyMedium
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(state.savedEvents, key = { it.id }) { event ->
                    val presentCount = event.guests.count { it.isPresent }
                    val hours = (event.plan.durationMinutes / 60).coerceAtLeast(1)
                    val updatedStr = dateFmt.format(Date(event.updatedAtMs))

                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onOpenEvent(event) },
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(event.title, style = MaterialTheme.typography.titleMedium)
                                    Text(
                                        "${event.plan.scenario.occasion.titleRu} • $hours ч.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                                Row {
                                    IconButton(onClick = { onExportEvent(event) }) {
                                        Icon(Icons.Default.Share, contentDescription = "Экспорт JSON")
                                    }
                                    if (state.savedEvents.size > 1) {
                                        DeleteButton(
                                            question = "Удалить «${event.title}»?",
                                            explanation = "План, список гостей и снимки этого мероприятия будет не вернуть. Образцы голоса и лица сотрутся у тех, кого нет в других мероприятиях; имена останутся в справочнике. Копии снимков в Галерее удаляются там же, в Галерее.",
                                            onConfirmed = { onDeleteEvent(event.id) }
                                        )
                                    }
                                }
                            }

                            Text(
                                "👥 Гостей: $presentCount/${event.guests.size} • Тосты: ${event.plan.scenario.toastSummaryRu()}" +
                                    if (event.plan.scenario.isAdult18Plus) " • 18+" else "",
                                style = MaterialTheme.typography.bodySmall
                            )
                            Text(
                                "Обновлено: $updatedStr",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                            )
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(4.dp))
    }
}
