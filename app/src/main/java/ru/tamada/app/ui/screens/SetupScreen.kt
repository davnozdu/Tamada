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
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import ru.tamada.app.domain.EventCard
import ru.tamada.app.domain.PartyMode
import ru.tamada.app.ipc.IpcConnectionState
import ru.tamada.app.llm.LlmProviderType
import ru.tamada.app.llm.ReasoningEffort
import ru.tamada.app.telegram.TelegramDiscoveredChat
import ru.tamada.app.ui.TamadaUiState
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SetupScreen(
    state: TamadaUiState,
    onUpdateEventTitle: (String) -> Unit,
    onCreateNewEvent: () -> Unit,
    onSelectEvent: (EventCard) -> Unit,
    onExportEvent: () -> Unit,
    onImportEventClick: () -> Unit,
    onSelectMode: (PartyMode) -> Unit,
    onChangeHours: (Int) -> Unit,
    onUpdateBottles: (String, Int) -> Unit,
    onUpdateTableMenuText: (String) -> Unit,
    onReconnectIpc: () -> Unit,
    onSelectLlmProvider: (LlmProviderType) -> Unit,
    onUpdateLlmBaseUrl: (String) -> Unit,
    onUpdateLlmModel: (String) -> Unit,
    onUpdateLlmApiKey: (String) -> Unit,
    onSelectReasoningEffort: (ReasoningEffort) -> Unit,
    onToggleCloudVision: (Boolean) -> Unit,
    onSelectVisionInterval: (Int) -> Unit,
    onFetchModels: () -> Unit,
    onTestLlm: () -> Unit,
    onCheckUpdate: () -> Unit,
    onInstallUpdate: () -> Unit,
    onRunBenchmark: () -> Unit,
    onUpdateTelegramToken: (String) -> Unit,
    onVerifyTelegramBot: () -> Unit,
    onDiscoverTelegramGuests: () -> Unit,
    onBindTelegramChat: (TelegramDiscoveredChat) -> Unit,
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

        // Event Card Manager (auto-saved, switchable, export/import JSON)
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("📁 Карточка мероприятия (авто-сохранение)", style = MaterialTheme.typography.titleMedium)
                OutlinedTextField(
                    value = state.eventTitle,
                    onValueChange = onUpdateEventTitle,
                    label = { Text("Название мероприятия") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                if (state.savedEvents.isNotEmpty()) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        state.savedEvents.forEach { ev ->
                            FilterChip(
                                selected = ev.id == state.activeEventId,
                                onClick = { onSelectEvent(ev) },
                                label = { Text("${ev.title} (${ev.guests.size})") }
                            )
                        }
                    }
                }
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    OutlinedButton(onClick = onCreateNewEvent) { Text("+ Новое") }
                    OutlinedButton(onClick = onExportEvent) { Text("📤 Экспорт JSON") }
                    OutlinedButton(onClick = onImportEventClick) { Text("📥 Импорт JSON") }
                }
                state.eventStatusMessage?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
            }
        }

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

        // LLM Provider card (ChatGPT / DeepSeek / Gemini / Custom OpenAI / Local Raya)
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Мозг конференсье (тосты и игры)", style = MaterialTheme.typography.titleMedium)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    LlmProviderType.entries.forEach { provider ->
                        FilterChip(
                            selected = state.llmConfig.provider == provider,
                            onClick = { onSelectLlmProvider(provider) },
                            label = { Text(provider.titleRu) }
                        )
                    }
                }

                if (state.llmConfig.provider != LlmProviderType.RAYA_LOCAL) {
                    OutlinedTextField(
                        value = state.llmConfig.baseUrl,
                        onValueChange = onUpdateLlmBaseUrl,
                        label = { Text("OpenAI-совместимый Base URL") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = state.llmConfig.model,
                        onValueChange = onUpdateLlmModel,
                        label = { Text("Модель (напр. gpt-4o-mini / deepseek-chat / gemini-2.5-flash)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = state.llmConfig.apiKey,
                        onValueChange = onUpdateLlmApiKey,
                        label = { Text("API-ключ") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth()
                    )

                    if (state.availableModels.isNotEmpty()) {
                        Text("Доступные модели (нажмите для выбора):", style = MaterialTheme.typography.labelMedium)
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            state.availableModels.take(12).forEach { modelId ->
                                FilterChip(
                                    selected = state.llmConfig.model == modelId,
                                    onClick = { onUpdateLlmModel(modelId) },
                                    label = { Text(modelId) }
                                )
                            }
                        }
                    }

                    Text("Уровень мышления (reasoning_effort):", style = MaterialTheme.typography.labelMedium)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        ReasoningEffort.entries.forEach { effort ->
                            FilterChip(
                                selected = state.llmConfig.reasoningEffort == effort,
                                onClick = { onSelectReasoningEffort(effort) },
                                label = { Text(effort.titleRu) }
                            )
                        }
                    }

                    if (state.llmConfig.provider.supportsVision) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(
                                checked = state.llmConfig.enableCloudVision,
                                onCheckedChange = onToggleCloudVision
                            )
                            Text("Анализ фото стола через Vision (512px, экономно)", style = MaterialTheme.typography.bodySmall)
                        }
                        if (state.llmConfig.enableCloudVision) {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                listOf(10, 15, 30).forEach { sec ->
                                    FilterChip(
                                        selected = state.llmConfig.visionIntervalSeconds == sec,
                                        onClick = { onSelectVisionInterval(sec) },
                                        label = { Text("Кадр раз в $sec сек") }
                                    )
                                }
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (state.llmConfig.provider != LlmProviderType.RAYA_LOCAL) {
                        OutlinedButton(
                            onClick = onFetchModels,
                            enabled = !state.isFetchingModels
                        ) {
                            Text(if (state.isFetchingModels) "Загрузка..." else "Загрузить модели")
                        }
                    }
                    OutlinedButton(
                        onClick = onTestLlm,
                        enabled = !state.isTestingLlm
                    ) {
                        Text(if (state.isTestingLlm) "Проверяем..." else "Проверить связь")
                    }
                }

                state.llmTestStatus?.let { statusText ->
                    Text(statusText, style = MaterialTheme.typography.bodySmall)
                }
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

        // Free-form table description (salads, food, alcohol, quantities)
        Text("Что на столе (еда, салаты, напитки)", style = MaterialTheme.typography.titleMedium)
        OutlinedTextField(
            value = state.plan.tableMenuText,
            onValueChange = onUpdateTableMenuText,
            label = { Text("Опишите стол своими словами") },
            placeholder = { Text("Напр.: Оливье, селёдка под шубой, нарезка, 5 бут. вина, 3 пива, 3 водки, сок для детей...") },
            minLines = 3,
            maxLines = 5,
            modifier = Modifier.fillMaxWidth()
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

        Spacer(Modifier.height(4.dp))

        // Telegram Bot card (personal secret cards & calling guests back to table)
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "✈️ Telegram-бот вечера" + (state.telegramConfig.botUsername?.let { " ($it)" } ?: ""),
                    style = MaterialTheme.typography.titleSmall
                )
                Text(
                    "Позволяет слать гостям секретные задания в личку и звать пропавших к столу.",
                    style = MaterialTheme.typography.bodySmall
                )
                OutlinedTextField(
                    value = state.telegramConfig.botToken,
                    onValueChange = onUpdateTelegramToken,
                    label = { Text("Токен бота от @BotFather") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = onVerifyTelegramBot,
                        enabled = !state.isBusyTelegram
                    ) {
                        Text("Проверить бота")
                    }
                    OutlinedButton(
                        onClick = onDiscoverTelegramGuests,
                        enabled = !state.isBusyTelegram
                    ) {
                        Text("🔍 Найти гостей (/start)")
                    }
                }
                state.telegramStatus?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                if (state.discoveredTelegramChats.isNotEmpty()) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        state.discoveredTelegramChats.forEach { chat ->
                            val prefix = if (chat.isGroup) "👥 " else "👤 "
                            FilterChip(
                                selected = false,
                                onClick = { onBindTelegramChat(chat) },
                                label = { Text("$prefix+ ${chat.displayName}") }
                            )
                        }
                    }
                }
            }
        }

        // Local Neural Network Benchmark card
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
                    Text("Локальные нейросети (3 модели)", style = MaterialTheme.typography.titleSmall)
                    OutlinedButton(
                        onClick = onRunBenchmark,
                        enabled = !state.isRunningBenchmark
                    ) {
                        Text(if (state.isRunningBenchmark) "Замер..." else "Бенчмарк")
                    }
                }
                state.benchmarkReport?.let { report ->
                    Text(report, style = MaterialTheme.typography.bodySmall)
                } ?: Text(
                    "Замерит FaceDetector + PoseLandmarker + ObjectDetector (EfficientDet INT8) на CPU и GPU + JPEG 512px.",
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }

        // Auto-update card (GitHub Releases)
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
                    Text("Обновления (GitHub Releases)", style = MaterialTheme.typography.titleSmall)
                    OutlinedButton(
                        onClick = onCheckUpdate,
                        enabled = !state.isCheckingUpdate
                    ) {
                        Text(if (state.isCheckingUpdate) "Проверка..." else "Проверить")
                    }
                }
                state.updateStatus?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                val update = state.availableUpdate
                if (update != null && update.apkDownloadUrl != null) {
                    Button(
                        onClick = onInstallUpdate,
                        enabled = state.updateDownloadProgress == null,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        val pct = state.updateDownloadProgress
                        Text(if (pct != null) "Загрузка: $pct%" else "Скачать и установить ${update.tagName}")
                    }
                }
            }
        }

        Spacer(Modifier.height(4.dp))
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
