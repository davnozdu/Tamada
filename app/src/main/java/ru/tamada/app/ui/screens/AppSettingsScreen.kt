package ru.tamada.app.ui.screens

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import ru.tamada.app.BuildConfig
import ru.tamada.app.audio.CloudMusicService
import ru.tamada.app.domain.MusicApprovalTimeoutPolicy
import ru.tamada.app.ipc.HelperApp
import ru.tamada.app.ipc.HelperLink
import ru.tamada.app.ipc.SkazVoice
import ru.tamada.app.llm.LlmProviderType
import ru.tamada.app.llm.ReasoningEffort
import ru.tamada.app.speech.OnDeviceSpeech
import ru.tamada.app.speech.SpeechPack
import ru.tamada.app.telegram.TelegramDiscoveredChat
import ru.tamada.app.ui.TamadaUiState
import ru.tamada.ipc.IpcConstants

/** A section that another screen may lead to. */
enum class SettingsSection { SPEECH, TELEGRAM, MUSIC }

/** Settings of the app itself, the same for every party: closed sections that say what is set in them. */
@Composable
fun AppSettingsScreen(
    state: TamadaUiState,
    openedOn: SettingsSection?,
    onSelectMusicService: (CloudMusicService) -> Unit,
    onSelectMusicPolicy: (MusicApprovalTimeoutPolicy) -> Unit,
    onSelectDanceLimit: (Int) -> Unit,
    onSelectVoice: (personaId: String, voiceName: String) -> Unit,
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
        if (state.speechModels.isSupported) {
            SpeechModels(
                state.speechModels, openedOn == SettingsSection.SPEECH, onDownloadSpeech, onCancelSpeechDownload, onDeleteSpeech
            )
        }

        val llm = state.llmConfig
        val isLlmReady = when (llm.provider) {
            LlmProviderType.RAYA_LOCAL -> state.rayaHasAi
            LlmProviderType.CHATGPT_SUBSCRIPTION -> state.chatGptSubSignedIn
            else -> llm.apiKey.isNotBlank() || !llm.provider.requiresApiKey
        }
        Section(
            "🧠 Искусственный интеллект",
            when {
                isLlmReady -> llm.provider.titleRu
                state.rayaHasAi -> "${llm.provider.titleRu}: не подключён, отвечает Рая"
                else -> "${llm.provider.titleRu}: не подключён"
            }
        ) {
            Hint("Пишет сценарий, придумывает раунды и отвечает гостям. Игры из запаса идут и без него.")
            Choice(LlmProviderType.entries, { it.titleRu }, { it == llm.provider }, onSelectLlmProvider)
            if (llm.provider == LlmProviderType.RAYA_LOCAL) {
                Hint("Отвечает тот ИИ, который выбран в настройках Раи. Ключ вводить второй раз не нужно.")
            }

            if (llm.provider == LlmProviderType.CHATGPT_SUBSCRIPTION) {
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
                                state.isSigningInChatGpt -> "Ждём вход в браузере…"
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
                    value = llm.model,
                    onValueChange = onUpdateLlmModel,
                    label = { Text("Выбранная модель подписки") },
                    placeholder = { Text("Нажмите «Показать модели» после входа") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            } else if (llm.provider != LlmProviderType.RAYA_LOCAL) {
                OutlinedTextField(
                    value = llm.baseUrl,
                    onValueChange = onUpdateLlmBaseUrl,
                    label = { Text("Адрес сервера (Base URL)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = llm.model,
                    onValueChange = onUpdateLlmModel,
                    label = { Text("Модель (например, ${llm.provider.defaultModel})") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = llm.apiKey,
                    onValueChange = onUpdateLlmApiKey,
                    label = { Text("API-ключ") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth()
                )
            }

            if (llm.provider != LlmProviderType.RAYA_LOCAL) {
                if (state.availableModels.isNotEmpty()) {
                    Text("Доступные модели", style = MaterialTheme.typography.labelMedium)
                    Choice(state.availableModels.take(12), { it }, { it == llm.model }, onUpdateLlmModel)
                }

                Text("Насколько долго думать", style = MaterialTheme.typography.labelMedium)
                Choice(ReasoningEffort.entries, { it.titleRu }, { it == llm.reasoningEffort }, onSelectReasoningEffort)

                if (llm.provider.supportsVision) {
                    ToggleRow("Показывать ИИ снимок стола", "Уменьшенный, чтобы тратить меньше", llm.enableCloudVision, onToggleCloudVision)
                    if (llm.enableCloudVision) {
                        Choice(listOf(10, 15, 30), { "Раз в $it с" }, { it == llm.visionIntervalSeconds }, onSelectVisionInterval)
                    }
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (llm.provider != LlmProviderType.RAYA_LOCAL) {
                    OutlinedButton(
                        onClick = onFetchModels,
                        enabled = !state.isFetchingModels
                    ) {
                        Text(if (state.isFetchingModels) "Загружаем…" else "Показать модели")
                    }
                }
                OutlinedButton(
                    onClick = onTestLlm,
                    enabled = !state.isTestingLlm
                ) {
                    Text(if (state.isTestingLlm) "Проверяем…" else "Проверить связь")
                }
            }

            state.llmTestStatus?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
        }

        Section("🎵 Музыка", state.cloudMusicService.labelRu, initiallyOpen = openedOn == SettingsSection.MUSIC) {
            Text("Чем включать", style = MaterialTheme.typography.labelLarge)
            Choice(CloudMusicService.entries, { it.labelRu }, { it == state.cloudMusicService }, onSelectMusicService)
            if (state.cloudMusicService.opensAnotherApp) {
                Hint("⚠️ ${state.cloudMusicService.labelRu} открывается поверх Тамады: пока он на экране, камера и микрофон не работают.")
            }
            Text("Если никто не ответил на заявку гостя", style = MaterialTheme.typography.labelLarge)
            Choice(MusicApprovalTimeoutPolicy.entries, { it.labelRu }, { it == state.musicTimeoutPolicy }, onSelectMusicPolicy)
            Text("Остановить танцы", style = MaterialTheme.typography.labelLarge)
            Choice(
                listOf(10, 15, 25, 0), { if (it == 0) "Не останавливать" else "Через $it мин" }, { it == state.danceLimitMinutes },
                onSelectDanceLimit
            )
            Text("Свой сервер Plex", style = MaterialTheme.typography.labelLarge)
            Hint("Тамада находит треки в вашей коллекции и играет их сам, не занимая экран.")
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

        Section(
            "✈️ Telegram-бот",
            state.telegramConfig.botUsername ?: if (state.telegramConfig.botToken.isBlank()) "Не подключён" else "Токен указан",
            initiallyOpen = openedOn == SettingsSection.TELEGRAM
        ) {
            Hint("Бот встречает гостей, раздаёт им тайные миссии, принимает заявки на музыку и зовёт к столу.")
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
                Chips {
                    state.discoveredTelegramChats.forEach { chat ->
                        AssistChip(
                            onClick = { onBindTelegramChat(chat) },
                            label = { Text("${if (chat.isGroup) "👥" else "👤"} + ${chat.displayName}") }
                        )
                    }
                }
            }
        }

        val helpers = listOf(HelperApp.SKAZ to state.skaz, HelperApp.RAYA to state.raya)
        Section(
            "🔊 Голос и помощники",
            helpers.joinToString(", ") { (app, link) -> if (link.state == HelperLink.State.CONNECTED) "${app.titleRu} на связи" else "${app.titleRu} не на связи" }
        ) {
            Hint("Тамада сам находит эти приложения на телефоне. Без них он тоже работает: говорит голосом телефона.")
            helpers.forEach { (app, link) -> HelperRow(app, link) }
            if (state.skaz.state == HelperLink.State.CONNECTED && state.skazVoices.size > 1) {
                VoiceRow("Голос Тамады", state.skazVoices, state.hostVoice) { onSelectVoice(IpcConstants.Voices.TAMADA, it) }
                VoiceRow("Голос Деда Мороза", state.skazVoices, state.dedMorozVoice) { onSelectVoice(IpcConstants.Voices.DED_MOROZ, it) }
            }
            if (state.raya.state == HelperLink.State.CONNECTED) {
                Hint("Скажите Рае: «Тамада, начинай вечер», «Тамада, объяви тост», «Тамада, включи музыку», «Тамада, следующая игра».")
            }
        }

        Section("📦 Обновления", "Установлена версия ${BuildConfig.VERSION_NAME}") {
            OutlinedButton(onClick = onCheckUpdate, enabled = !state.isCheckingUpdate) {
                Text(if (state.isCheckingUpdate) "Проверяем…" else "Проверить обновление")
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

        Section("⚡ Скорость камеры", "Проверка нейросетей на этом телефоне") {
            Hint("Измеряет, как быстро телефон находит на кадре лица, позы и предметы.")
            OutlinedButton(onClick = onRunBenchmark, enabled = !state.isRunningBenchmark) {
                Text(if (state.isRunningBenchmark) "Измеряем…" else "Измерить")
            }
            state.benchmarkReport?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
        }

        Spacer(Modifier.height(16.dp))
    }
}

/** A helper that is missing can be fetched, one that lacks something is opened to put it right. */
@Composable
private fun HelperRow(app: HelperApp, link: HelperLink) {
    val context = LocalContext.current
    val dot = when (link.state) {
        HelperLink.State.CONNECTED -> "🟢"
        HelperLink.State.CONNECTING -> "🟡"
        HelperLink.State.LIMITED -> "🟠"
        HelperLink.State.MISSING -> "⚪"
    }
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text("$dot ${app.titleRu}: ${link.detailRu}", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        when (link.state) {
            HelperLink.State.MISSING -> TextButton(onClick = {
                context.openOrExplain(Intent(Intent.ACTION_VIEW, Uri.parse(app.downloadUrl)))
            }) { Text("Скачать") }
            HelperLink.State.CONNECTING -> Unit
            else -> TextButton(onClick = {
                context.openOrExplain(context.packageManager.getLaunchIntentForPackage(app.packageName))
            }) { Text("Открыть") }
        }
    }
}

private fun Context.openOrExplain(intent: Intent?) {
    try {
        startActivity(intent ?: throw ActivityNotFoundException())
    } catch (e: ActivityNotFoundException) {
        Toast.makeText(this, "Не получилось открыть", Toast.LENGTH_SHORT).show()
    }
}

/** Choosing a voice also lets it be heard. */
@Composable
private fun VoiceRow(label: String, voices: List<SkazVoice>, chosen: String, onSelect: (String) -> Unit) {
    var isOpen by remember { mutableStateOf(false) }
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        Box {
            OutlinedButton(onClick = { isOpen = true }) {
                Text((voices.firstOrNull { it.name == chosen } ?: voices.first()).title)
                Icon(Icons.Default.ExpandMore, contentDescription = null)
            }
            DropdownMenu(expanded = isOpen, onDismissRequest = { isOpen = false }) {
                voices.forEach { voice ->
                    DropdownMenuItem(
                        text = { Text(if (voice.name == chosen) "✓ ${voice.title}" else voice.title) },
                        onClick = {
                            isOpen = false
                            onSelect(voice.name)
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun SpeechModels(
    models: OnDeviceSpeech.Models,
    initiallyOpen: Boolean,
    onDownload: (List<SpeechPack>) -> Unit,
    onCancel: () -> Unit,
    onDelete: (SpeechPack) -> Unit
) {
    val ready = SpeechPack.entries.filter { it in models.ready }
    Section(
        "🎙 Распознавание речи",
        if (ready.isEmpty()) "Не скачано: слушать ответы будет голосовой ввод телефона" else "Скачано: " + ready.joinToString(", ") { it.titleRu.lowercase() },
        initiallyOpen = initiallyOpen || ready.isEmpty()
    ) {
        Hint("Нейросети TinyASR от Telegram слушают ответы в играх прямо на телефоне, без интернета.")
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
