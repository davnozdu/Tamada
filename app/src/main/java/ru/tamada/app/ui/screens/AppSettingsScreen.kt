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
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import ru.tamada.app.ipc.IpcConnectionState
import ru.tamada.app.llm.LlmProviderType
import ru.tamada.app.llm.ReasoningEffort
import ru.tamada.app.speech.OnDeviceSpeech
import ru.tamada.app.speech.SpeechPack
import ru.tamada.app.telegram.TelegramDiscoveredChat
import ru.tamada.app.ui.TamadaUiState

/**
 * Dedicated Global App Settings screen (accessible from Home TopAppBar):
 * LLM provider / keys / models / reasoning / Vision, Telegram Bot, Skaz & Raya IPC,
 * Local Neural Benchmark, and GitHub Auto-Updates.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AppSettingsScreen(
    state: TamadaUiState,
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
    onSignInChatGptSub: () -> Unit,
    onSignOutChatGptSub: () -> Unit,
    onUpdateTelegramToken: (String) -> Unit,
    onVerifyTelegramBot: () -> Unit,
    onDiscoverTelegramGuests: () -> Unit,
    onBindTelegramChat: (TelegramDiscoveredChat) -> Unit,
    onRunBenchmark: () -> Unit,
    onCheckUpdate: () -> Unit,
    onInstallUpdate: () -> Unit,
    onUpdatePlexUrl: (String) -> Unit,
    onUpdatePlexToken: (String) -> Unit,
    onTestPlex: () -> Unit,
    onDownloadSpeech: (List<SpeechPack>) -> Unit,
    onCancelSpeechDownload: () -> Unit,
    onDeleteSpeech: (SpeechPack) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // 1. LLM Provider & Keys
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("🧠 Мозг конференсье (LLM и ключи)", style = MaterialTheme.typography.titleMedium)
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

                if (state.llmConfig.provider == LlmProviderType.CHATGPT_SUBSCRIPTION) {
                    Text(
                        if (state.chatGptSubSignedIn) {
                            "🟢 Подписка ChatGPT подключена (${state.chatGptSubEmail ?: "аккаунт активен"})"
                        } else {
                            "Войдите через официальный «Sign in with ChatGPT» — токены берутся из вашей подписки, лимит управляется в chatgpt.com/settings/usage."
                        },
                        style = MaterialTheme.typography.bodySmall
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = onSignInChatGptSub,
                            enabled = !state.isSigningInChatGpt
                        ) {
                            Text(
                                when {
                                    state.isSigningInChatGpt -> "Ждём вход в браузере..."
                                    state.chatGptSubSignedIn -> "🔄 Переподключить"
                                    else -> "🔐 Войти через подписку ChatGPT"
                                }
                            )
                        }
                        if (state.chatGptSubSignedIn) {
                            OutlinedButton(onClick = onSignOutChatGptSub) {
                                Text("Выйти")
                            }
                        }
                    }
                    OutlinedTextField(
                        value = state.llmConfig.model,
                        onValueChange = onUpdateLlmModel,
                        label = { Text("Выбранная модель подписки") },
                        placeholder = { Text("Нажмите «Загрузить модели» после входа") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                } else if (state.llmConfig.provider != LlmProviderType.RAYA_LOCAL) {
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
                        label = { Text("Модель (например, ${state.llmConfig.provider.defaultModel})") },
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
                }

                if (state.llmConfig.provider != LlmProviderType.RAYA_LOCAL) {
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

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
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

                state.llmTestStatus?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
            }
        }

        // 2. Telegram Bot
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "✈️ Telegram-бот" + (state.telegramConfig.botUsername?.let { " ($it)" } ?: ""),
                    style = MaterialTheme.typography.titleMedium
                )
                Text(
                    "Авто-сбор гостей (селфи + голос), секретные задания в личку и вызов к столу.",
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
                Text(
                    "В общей группе сделайте бота администратором: иначе Telegram не покажет ему кубики и обычные сообщения гостей.",
                    style = MaterialTheme.typography.bodySmall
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
                        Text("🔍 Найти гостей")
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

        // 3. IPC Status (Skaz + Raya)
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
                    Text("🔗 Связка приложений (AIDL IPC)", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                    IconButton(onClick = onReconnectIpc) {
                        Icon(Icons.Default.Refresh, contentDescription = "Переподключить IPC")
                    }
                }
                SettingsIpcRow("Skaz (Голос + Freesound + Музыка)", state.skazState)
                SettingsIpcRow("Рая (Уши + STT + LLM)", state.rayaState)
            }
        }

        // Speech recognition inside Tamada
        if (state.speechModels.isSupported) {
            SpeechModelsCard(state.speechModels, onDownloadSpeech, onCancelSpeechDownload, onDeleteSpeech)
        }

        // 4. Local Neural Benchmark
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
                    Text("⚡ Локальные нейросети (3 модели)", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                    OutlinedButton(
                        onClick = onRunBenchmark,
                        enabled = !state.isRunningBenchmark
                    ) {
                        Text(if (state.isRunningBenchmark) "Замер..." else "Бенчмарк")
                    }
                }
                state.benchmarkReport?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall)
                } ?: Text(
                    "Замерит FaceDetector + PoseLandmarker + ObjectDetector (EfficientDet INT8) на CPU и GPU + JPEG 512px.",
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }

        // 5. Plex Media Server (personal cloud music played 100% in background!)
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("🟠 Plex Media Server (своя музыка в фоне)", style = MaterialTheme.typography.titleMedium)
                Text(
                    "Подключите свой сервер Plex — Тамада будет искать треки по вашей коллекции и играть их 100% в фоне без включения экрана.",
                    style = MaterialTheme.typography.bodySmall
                )
                OutlinedTextField(
                    value = state.plexServerUrl,
                    onValueChange = onUpdatePlexUrl,
                    label = { Text("URL сервера (например, http://192.168.1.50:32400)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = state.plexToken,
                    onValueChange = onUpdatePlexToken,
                    label = { Text("X-Plex-Token") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedButton(
                    onClick = onTestPlex,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("🔍 Проверить подключение к Plex")
                }
                state.plexStatus?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                }
            }
        }

        // 6. GitHub Releases Auto-Update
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
                    Text("📦 Обновления (GitHub Releases)", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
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

        Spacer(Modifier.height(16.dp))
    }
}

@Composable
private fun SettingsIpcRow(label: String, state: IpcConnectionState) {
    val dot = when (state) {
        IpcConnectionState.CONNECTED -> "🟢"
        IpcConnectionState.CONNECTING -> "🟡"
        IpcConnectionState.FALLBACK -> "🟠"
    }
    Text("$dot $label: ${state.labelRu}", style = MaterialTheme.typography.bodySmall)
}

@Composable
private fun SpeechModelsCard(
    models: OnDeviceSpeech.Models,
    onDownload: (List<SpeechPack>) -> Unit,
    onCancel: () -> Unit,
    onDelete: (SpeechPack) -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("🎙 Распознавание речи без интернета", style = MaterialTheme.typography.titleMedium)
            Text(
                "Модели TinyASR от Telegram: слушают ответы в играх, звук не покидает телефон. Для языка без модели Тамада открывает голосовой ввод телефона.",
                style = MaterialTheme.typography.bodySmall
            )
            models.problem?.let { Text("⚠️ $it", style = MaterialTheme.typography.bodySmall) }
            SpeechPack.entries.forEach { pack ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val isReady = pack in models.ready
                    Text(
                        (if (isReady) "🟢 " else "") + "${pack.titleRu} (${pack.megabytes} МБ)",
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f)
                    )
                    when {
                        isReady -> DeleteButton(
                            question = "Удалить распознавание: ${pack.titleRu.lowercase()}?",
                            explanation = "Модель можно скачать снова.",
                            onConfirmed = { onDelete(pack) }
                        )
                        models.downloading == pack -> Text("${models.percent} %", style = MaterialTheme.typography.bodyMedium)
                        models.downloading == null -> OutlinedButton(onClick = { onDownload(listOf(pack)) }) { Text("Скачать") }
                    }
                }
            }
            val missing = SpeechPack.entries.filter { it !in models.ready }
            when {
                models.downloading != null -> {
                    LinearProgressIndicator(progress = { models.percent / 100f }, modifier = Modifier.fillMaxWidth())
                    OutlinedButton(onClick = onCancel) { Text("Остановить") }
                }
                missing.size > 1 -> Button(onClick = { onDownload(missing) }) {
                    Text("Скачать все (${missing.sumOf { it.megabytes }} МБ)")
                }
            }
        }
    }
}
