package ru.tamada.app.ui.screens

import android.Manifest
import android.bluetooth.BluetoothAdapter
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.video.FallbackStrategy
import androidx.camera.video.MediaStoreOutputOptions
import androidx.camera.video.Quality
import androidx.camera.video.QualitySelector
import androidx.camera.video.Recorder
import androidx.camera.video.Recording
import androidx.camera.video.VideoCapture
import androidx.camera.video.VideoRecordEvent
import androidx.camera.view.PreviewView
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import ru.tamada.app.domain.PacingMode
import ru.tamada.app.domain.PartyDirector
import ru.tamada.app.domain.ReminderTarget
import ru.tamada.app.ipc.SpeechText
import ru.tamada.app.ui.FloorState
import ru.tamada.app.ui.TamadaUiState
import ru.tamada.app.vision.LocalVisionMetrics
import ru.tamada.app.vision.TableVisionAnalyzer
import java.util.concurrent.Executors

@Composable
fun LiveHostScreen(
    state: TamadaUiState,
    hasCameraPermission: Boolean,
    onVisionMetrics: (Float, Float, LocalVisionMetrics, String) -> Unit,
    onVisionSnapshot: (String) -> Unit,
    onTriggerAction: (PartyDirector.ActionType) -> Unit,
    onCycleGuestMood: (String) -> Unit,
    onToggleSlowMode: () -> Unit,
    onToggleDimScreen: () -> Unit,
    onStartParty: () -> Unit,
    onStopParty: () -> Unit,
    onInterruptHost: () -> Unit,
    onAskOpenFloor: () -> Unit,
    onConfirmGuestFloor: (String) -> Unit,
    onFinishGuestFloor: () -> Unit,
    onDeclineGuestFloor: () -> Unit,
    onCancelFloor: () -> Unit,
    onTriggerSfx: (sfxId: String, query: String, label: String) -> Unit,
    onToggleMusic: () -> Unit,
    onSetZoom: (Float) -> Unit,
    onFlipCamera: () -> Unit,
    onToggleAutoPhoto: (Boolean) -> Unit,
    onCapturePhotoNow: () -> Unit,
    onSendPhotoAlbum: () -> Unit,
    onToggleAutoVolume: (Boolean) -> Unit,
    onDistributeMissions: () -> Unit,
    onRevealMissions: () -> Unit,
    onAddQuickReminder: (Int, String, ReminderTarget) -> Unit,
    onAddNewYearChimes: () -> Unit,
    onRemoveReminder: (String) -> Unit,
    onAnnounceOscars: () -> Unit,
    onApproveMusic: (Int) -> Unit,
    onRejectMusic: (Int) -> Unit,
    onCycleDanceLimit: () -> Unit,
    onToggleAutoVideo: (Boolean) -> Unit,
    onToastVideoSaved: (String) -> Unit,
    onStartChildPoem: () -> Unit,
    onCycleCloudMusic: () -> Unit,
    onCycleMusicTimeout: () -> Unit
) {
    Box(modifier = Modifier.fillMaxSize()) {
        LivePanel(
            state = state,
            hasCameraPermission = hasCameraPermission,
            onVisionMetrics = onVisionMetrics,
            onVisionSnapshot = onVisionSnapshot,
            onTriggerAction = onTriggerAction,
            onCycleGuestMood = onCycleGuestMood,
            onToggleSlowMode = onToggleSlowMode,
            onToggleDimScreen = onToggleDimScreen,
            onStartParty = onStartParty,
            onStopParty = onStopParty,
            onInterruptHost = onInterruptHost,
            onAskOpenFloor = onAskOpenFloor,
            onConfirmGuestFloor = onConfirmGuestFloor,
            onFinishGuestFloor = onFinishGuestFloor,
            onDeclineGuestFloor = onDeclineGuestFloor,
            onCancelFloor = onCancelFloor,
            onTriggerSfx = onTriggerSfx,
            onToggleMusic = onToggleMusic,
            onSetZoom = onSetZoom,
            onFlipCamera = onFlipCamera,
            onToggleAutoPhoto = onToggleAutoPhoto,
            onCapturePhotoNow = onCapturePhotoNow,
            onSendPhotoAlbum = onSendPhotoAlbum,
            onToggleAutoVolume = onToggleAutoVolume,
            onDistributeMissions = onDistributeMissions,
            onRevealMissions = onRevealMissions,
            onAddQuickReminder = onAddQuickReminder,
            onAddNewYearChimes = onAddNewYearChimes,
            onRemoveReminder = onRemoveReminder,
            onAnnounceOscars = onAnnounceOscars,
            onApproveMusic = onApproveMusic,
            onRejectMusic = onRejectMusic,
            onCycleDanceLimit = onCycleDanceLimit,
            onToggleAutoVideo = onToggleAutoVideo,
            onToastVideoSaved = onToastVideoSaved,
            onStartChildPoem = onStartChildPoem,
            onCycleCloudMusic = onCycleCloudMusic,
            onCycleMusicTimeout = onCycleMusicTimeout
        )
        // Drawn over the panel, not instead of it: the camera keeps watching the table while the screen is dark.
        if (state.dimScreenForTripod) DimOverlay(state, onToggleDimScreen)
    }
}

/** A black screen saves heat and battery on the tripod. */
@Composable
private fun DimOverlay(state: TamadaUiState, onWake: () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .clickable { onWake() },
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Тамада в эфире (режим экономии тепла)", color = Color(0xFF666666))
            Text(
                "${state.elapsedMinutes} / ${state.plan.durationMinutes} мин • ${state.currentPhase.titleRu}",
                color = Color(0xFF444444)
            )
            Text("Коснитесь экрана, чтобы вернуть панель", color = Color(0xFF333333))
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LivePanel(
    state: TamadaUiState,
    hasCameraPermission: Boolean,
    onVisionMetrics: (Float, Float, LocalVisionMetrics, String) -> Unit,
    onVisionSnapshot: (String) -> Unit,
    onTriggerAction: (PartyDirector.ActionType) -> Unit,
    onCycleGuestMood: (String) -> Unit,
    onToggleSlowMode: () -> Unit,
    onToggleDimScreen: () -> Unit,
    onStartParty: () -> Unit,
    onStopParty: () -> Unit,
    onInterruptHost: () -> Unit,
    onAskOpenFloor: () -> Unit,
    onConfirmGuestFloor: (String) -> Unit,
    onFinishGuestFloor: () -> Unit,
    onDeclineGuestFloor: () -> Unit,
    onCancelFloor: () -> Unit,
    onTriggerSfx: (sfxId: String, query: String, label: String) -> Unit,
    onToggleMusic: () -> Unit,
    onSetZoom: (Float) -> Unit,
    onFlipCamera: () -> Unit,
    onToggleAutoPhoto: (Boolean) -> Unit,
    onCapturePhotoNow: () -> Unit,
    onSendPhotoAlbum: () -> Unit,
    onToggleAutoVolume: (Boolean) -> Unit,
    onDistributeMissions: () -> Unit,
    onRevealMissions: () -> Unit,
    onAddQuickReminder: (Int, String, ReminderTarget) -> Unit,
    onAddNewYearChimes: () -> Unit,
    onRemoveReminder: (String) -> Unit,
    onAnnounceOscars: () -> Unit,
    onApproveMusic: (Int) -> Unit,
    onRejectMusic: (Int) -> Unit,
    onCycleDanceLimit: () -> Unit,
    onToggleAutoVideo: (Boolean) -> Unit,
    onToastVideoSaved: (String) -> Unit,
    onStartChildPoem: () -> Unit,
    onCycleCloudMusic: () -> Unit,
    onCycleMusicTimeout: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Header + Timer
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(
                    if (state.isLive) "🔴 В эфире • ${state.elapsedMinutes}/${state.plan.durationMinutes} мин" else "Остановлено",
                    style = MaterialTheme.typography.titleMedium
                )
                Text(state.currentPhase.titleRu, style = MaterialTheme.typography.bodySmall)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (state.isLive) {
                    OutlinedButton(onClick = onToggleDimScreen) { Text("Затемнить") }
                    Button(
                        onClick = onStopParty,
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.tertiary)
                    ) {
                        Text("Стоп")
                    }
                } else {
                    Button(onClick = onStartParty) {
                        Text("▶ Старт эфира")
                    }
                }
            }
        }

        // CameraX tripod preview + optical zoom controls + selective toast video recorder
        if (hasCameraPermission) {
            val speakingName = (state.floorState as? FloorState.GuestSpeaking)?.guestName ?: "Гость"
            TripodCameraPreview(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(170.dp),
                snapshotIntervalMs = state.llmConfig.visionIntervalSeconds * 1000L,
                zoomRatio = state.cameraZoomRatio,
                useFrontCamera = state.useFrontCamera,
                shouldRecordVideo = state.isRecordingToastVideo,
                recordingGuestName = speakingName,
                onSetZoom = onSetZoom,
                onFlipCamera = onFlipCamera,
                onVisionMetrics = onVisionMetrics,
                onVisionSnapshot = onVisionSnapshot,
                onToastVideoSaved = onToastVideoSaved
            )
        } else {
            Card(modifier = Modifier.fillMaxWidth()) {
                Text(
                    "Нет разрешения на камеру — Тамада работает только по таймеру и микрофону.",
                    modifier = Modifier.padding(12.dp),
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }

        // Interactive open-floor banner when a guest is taking the word
        when (val fl = state.floorState) {
            is FloorState.AskingOpenFloor -> {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                ) {
                    Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(if (fl.forChildPoem) "🎅 Кто из детей читает стих?" else "🎤 Ждём желающего взять слово / подарить подарок...", style = MaterialTheme.typography.labelMedium)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            val present = state.guests.filter { it.isPresent }
                            val candidates = (if (fl.forChildPoem) present.filter { it.isChild } else present)
                                .map { it.name }.ifEmpty { listOf("Гость") }
                            candidates.forEach { name ->
                                AssistChip(
                                    onClick = { onConfirmGuestFloor(name) },
                                    label = { Text("Слово: $name") }
                                )
                            }
                            AssistChip(onClick = onCancelFloor, label = { Text("✕ Никто") })
                        }
                    }
                }
            }
            is FloorState.ConfirmingGuest -> {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Слово берёт ${fl.candidateName}?", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            OutlinedButton(onClick = onDeclineGuestFloor) { Text("Нет") }
                            Button(onClick = { onConfirmGuestFloor(fl.candidateName) }) { Text("Да") }
                        }
                    }
                }
            }
            is FloorState.GuestSpeaking -> {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondary.copy(alpha = 0.2f))
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("🎙 Говорит ${fl.guestName} (Тамада не перебивает)", style = MaterialTheme.typography.labelMedium)
                        OutlinedButton(onClick = onFinishGuestFloor) {
                            Text("Закончил 👏")
                        }
                    }
                }
            }
            is FloorState.Idle -> Unit
        }

        // Everything below the camera scrolls: on a small screen the controls used to push the feed out of sight.
        LazyColumn(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            item {
                // Live Vision & Microphone telemetry card
                val lv = state.localVision
                val obs = state.observation
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                ) {
                    Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            "👁 Людей: ${lv.peopleCount} (лиц: ${lv.facesCount}) • 🍾 ${lv.bottlesCount} • 🥂 ${lv.glassesCount} • 📱 ${lv.phonesCount} • ${lv.delegateName} ${"%.0f".format(lv.totalMs)}мс",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                        if (lv.detectedObjects.isNotEmpty()) {
                            Text(
                                "На столе: ${lv.objectsSummaryRu()}",
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                        Text(
                            "🎤 ${obs.audioVibeLabel} (${"%.0f".format(obs.roomEnergyDb)} дБ) • Тишина: ${obs.silenceSeconds}с • Темп: ${state.plan.pacingMode.titleRu}",
                            style = MaterialTheme.typography.bodySmall
                        )
                        state.hostRemoteAddress?.let { addr ->
                            val btLabel = if (state.hostBluetoothActive) " • 🔵 Bluetooth готов" else ""
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    "📡 Пульт: $addr • PIN ${state.hostRemotePin}$btLabel",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.secondary,
                                    modifier = Modifier.weight(1f)
                                )
                                val ctx = LocalContext.current
                                AssistChip(
                                    onClick = {
                                        val intent = Intent(BluetoothAdapter.ACTION_REQUEST_DISCOVERABLE).apply {
                                            putExtra(BluetoothAdapter.EXTRA_DISCOVERABLE_DURATION, 180)
                                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                        }
                                        runCatching { ctx.startActivity(intent) }
                                    },
                                    label = { Text("🔵 Подключить пульт") }
                                )
                            }
                        }
                    }
                }
            }
            item {
                // Quick Host Controls (adapts cleanly for Solo Companion mode!)
                val isSolo = state.plan.mode == ru.tamada.app.domain.PartyMode.SOLO_COMPANION ||
                    state.plan.scenario.occasion == ru.tamada.app.domain.PartyOccasion.SOLO_EVENING
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    AssistChip(
                        onClick = { onTriggerAction(PartyDirector.ActionType.TOAST) },
                        label = { Text(if (isSolo) "🥂 Чокнуться вдвоём" else "🥂 Тост") }
                    )
                    if (isSolo) {
                        AssistChip(
                            onClick = { onTriggerAction(PartyDirector.ActionType.SILENCE_BREAKER) },
                            label = { Text("💬 Поболтать") }
                        )
                    } else {
                        AssistChip(
                            onClick = onAskOpenFloor,
                            label = { Text("🎤 Кто хочет слово?") }
                        )
                        if (state.plan.scenario.hasGifts) {
                            AssistChip(
                                onClick = { onTriggerAction(PartyDirector.ActionType.GIFT_TIME) },
                                label = { Text("🎁 Подарки") }
                            )
                        }
                        AssistChip(
                            onClick = { onTriggerAction(PartyDirector.ActionType.GAME_ADULT) },
                            label = { Text("🎭 Шарада") }
                        )
                        AssistChip(
                            onClick = { onTriggerAction(PartyDirector.ActionType.GAME_KIDS) },
                            label = { Text("🎅 Детям") }
                        )
                    }
                    AssistChip(
                        onClick = { onTriggerAction(PartyDirector.ActionType.PACE_SLOWDOWN_WATER) },
                        label = { Text("💧 Пауза") }
                    )
                    AssistChip(
                        onClick = onInterruptHost,
                        label = { Text("🤫 Тихо!") }
                    )
                    if (!isSolo) {
                        AssistChip(
                            onClick = onToggleSlowMode,
                            label = {
                                Text(
                                    if (state.plan.pacingMode == PacingMode.SLOWED) "⚡ Обычный темп" else "🐢 Замедлить"
                                )
                            }
                        )
                    }
                }
            }
            item {
                // Skaz Live Sound & Music Director bar
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    AssistChip(
                        onClick = onToggleMusic,
                        label = { Text(if (state.isMusicPlaying) "🔇 Стоп музыка" else "🎵 Музыка") }
                    )
                    AssistChip(
                        onClick = { onTriggerSfx("glass_clink", "clinking wine glasses cheers", "Звон бокалов") },
                        label = { Text("🥂 Чокнуться") }
                    )
                    AssistChip(
                        onClick = { onTriggerSfx("applause", "warm crowd applause", "Аплодисменты") },
                        label = { Text("👏 Хлопки") }
                    )
                    AssistChip(
                        onClick = { onTriggerSfx("laughter", "friendly party laughter", "Смех") },
                        label = { Text("😂 Смех") }
                    )
                    AssistChip(
                        onClick = { onTriggerSfx("drumroll", "short drumroll fanfare", "Барабанная дробь") },
                        label = { Text("🥁 Дробь") }
                    )
                }
            }
            if (state.guests.isNotEmpty()) {
                item {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        state.guests.forEach { guest ->
                            AssistChip(
                                onClick = { onCycleGuestMood(guest.id) },
                                label = { Text("${guest.name}: ${guest.toastsCount}т (${guest.mood.labelRu})") }
                            )
                        }
                    }
                }
            }
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                ) {
                    Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("✨ Фишки вечера: фото, миссии, таймеры, Оскары", style = MaterialTheme.typography.titleSmall)
                        state.extrasStatus?.let {
                            Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                        }
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            FilterChip(
                                selected = state.autoPhotographerEnabled,
                                onClick = { onToggleAutoPhoto(!state.autoPhotographerEnabled) },
                                label = { Text("📸 Авто-фото (${state.capturedPhotosCount})") }
                            )
                            FilterChip(
                                selected = state.autoRecordToastVideo,
                                onClick = { onToggleAutoVideo(!state.autoRecordToastVideo) },
                                label = { Text("🎥 Видео тостов (${state.recordedToastVideosCount})") }
                            )
                            val hasKids = state.plan.mode == ru.tamada.app.domain.PartyMode.KIDS ||
                                state.guests.any { it.isChild && it.isPresent }
                            if (hasKids) {
                                AssistChip(
                                    onClick = onStartChildPoem,
                                    label = { Text("🎅 Стих Деду Морозу (под присмотром)") }
                                )
                            }
                            AssistChip(
                                onClick = onCapturePhotoNow,
                                label = { Text("📷 Снять кадр") }
                            )
                            if (state.capturedPhotosCount > 0) {
                                AssistChip(
                                    onClick = onSendPhotoAlbum,
                                    label = { Text("📤 Альбом в TG") }
                                )
                            }
                            FilterChip(
                                selected = state.autoVolumeEnabled,
                                onClick = { onToggleAutoVolume(!state.autoVolumeEnabled) },
                                label = { Text("🔊 Авто-громкость") }
                            )
                        }
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            AssistChip(
                                onClick = onDistributeMissions,
                                label = { Text("🕵️ Раздать миссии") }
                            )
                            if (state.secretMissions.isNotEmpty()) {
                                AssistChip(
                                    onClick = onRevealMissions,
                                    label = { Text("🎭 Раскрыть миссии") }
                                )
                            }
                            AssistChip(
                                onClick = onAnnounceOscars,
                                label = { Text("🏆 Оскары вечера") }
                            )
                            AssistChip(
                                onClick = onCycleDanceLimit,
                                label = {
                                    Text(
                                        if (state.danceLimitMinutes > 0) "⏱ Танцы: ${state.danceLimitMinutes}м"
                                        else "⏱ Танцы: без лимита"
                                    )
                                }
                            )
                            AssistChip(
                                onClick = onCycleCloudMusic,
                                label = { Text(state.cloudMusicService.labelRu) }
                            )
                            AssistChip(
                                onClick = onCycleMusicTimeout,
                                label = { Text(state.musicTimeoutPolicy.labelRu) }
                            )
                        }
                        if (state.pendingMusicRequests.isNotEmpty()) {
                            Text(
                                "🎵 Заявки на музыку (на согласовании модератора):",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.secondary
                            )
                            state.pendingMusicRequests.forEach { req ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        "#${req.id} ${req.guestName}: «${req.requestLabel}»",
                                        style = MaterialTheme.typography.bodySmall,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                        AssistChip(
                                            onClick = { onApproveMusic(req.id) },
                                            label = { Text("✅") }
                                        )
                                        AssistChip(
                                            onClick = { onRejectMusic(req.id) },
                                            label = { Text("❌") }
                                        )
                                    }
                                }
                            }
                        }
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            AssistChip(
                                onClick = onAddNewYearChimes,
                                label = { Text("🥂 Куранты 23:55") }
                            )
                            AssistChip(
                                onClick = { onAddQuickReminder(45, "Пора подавать горячее!", ReminderTarget.PRIVATE_MODERATOR) },
                                label = { Text("🍽 Горячее +45м (TG)") }
                            )
                            AssistChip(
                                onClick = { onAddQuickReminder(90, "Пора выносить торт!", ReminderTarget.PRIVATE_MODERATOR) },
                                label = { Text("🎂 Торт +90м (TG)") }
                            )
                        }
                        if (state.reminders.isNotEmpty()) {
                            state.reminders.forEach { r ->
                                val status = if (r.fired) "✅" else "⏰"
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        "$status ${r.formattedTime()} — ${r.title}",
                                        style = MaterialTheme.typography.bodySmall,
                                        modifier = Modifier.weight(1f)
                                    )
                                    AssistChip(
                                        onClick = { onRemoveReminder(r.id) },
                                        label = { Text("✕") }
                                    )
                                }
                            }
                        }
                    }
                }
            }
            item {
                Text("Лента Тамады (Skaz + Рая)", style = MaterialTheme.typography.titleSmall)
            }
            items(state.feed, key = { it.id }) { item ->
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                ) {
                    Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        val sfxBadge = item.preSfxId?.let { "[sfx:$it] " } ?: ""
                        Text(
                            "$sfxBadge[voice:${item.voiceId}] • ${item.source}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(SpeechText.forScreen(item.text), style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }
    }
}

@Composable
private fun TripodCameraPreview(
    modifier: Modifier = Modifier,
    snapshotIntervalMs: Long,
    zoomRatio: Float,
    useFrontCamera: Boolean,
    shouldRecordVideo: Boolean,
    recordingGuestName: String,
    onSetZoom: (Float) -> Unit,
    onFlipCamera: () -> Unit,
    onVisionMetrics: (Float, Float, LocalVisionMetrics, String) -> Unit,
    onVisionSnapshot: (String) -> Unit,
    onToastVideoSaved: (String) -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val mainExecutor = remember { ContextCompat.getMainExecutor(context) }
    val analysisExecutor = remember { Executors.newSingleThreadExecutor() }
    val currentSnapshotInterval by rememberUpdatedState(snapshotIntervalMs)
    val analyzer = remember {
        TableVisionAnalyzer(
            context = context,
            snapshotIntervalMsProvider = { currentSnapshotInterval },
            onMetrics = onVisionMetrics,
            onSnapshotBase64 = onVisionSnapshot
        )
    }
    var cameraProvider by remember { mutableStateOf<ProcessCameraProvider?>(null) }
    var boundCamera by remember { mutableStateOf<Camera?>(null) }
    var videoCapture by remember { mutableStateOf<VideoCapture<Recorder>?>(null) }
    var activeRecording by remember { mutableStateOf<Recording?>(null) }
    val previewView = remember { PreviewView(context) }

    DisposableEffect(Unit) {
        val future = ProcessCameraProvider.getInstance(context)
        var disposed = false
        future.addListener({
            // The camera service may answer after the screen has been closed.
            if (!disposed) cameraProvider = runCatching { future.get() }.getOrNull()
        }, mainExecutor)
        onDispose {
            disposed = true
            runCatching { activeRecording?.stop() }
            // Order matters: no new frames first, then the models are closed on the thread that uses them.
            runCatching { cameraProvider?.unbindAll() }
            analysisExecutor.execute { analyzer.close() }
            analysisExecutor.shutdown()
        }
    }

    LaunchedEffect(zoomRatio, boundCamera) {
        val cam = boundCamera ?: return@LaunchedEffect
        val maxZoom = cam.cameraInfo.zoomState.value?.maxZoomRatio ?: 3f
        cam.cameraControl.setZoomRatio(zoomRatio.coerceIn(1f, maxZoom))
    }

    // Selective toast video recording: starts when guest takes the floor, stops & saves MP4 to Movies/Tamada!
    // Restarts for the next speaker and after a camera flip, each time into a file of its own.
    LaunchedEffect(if (shouldRecordVideo) recordingGuestName else null, videoCapture) {
        runCatching { activeRecording?.stop() }
        activeRecording = null
        val capture = videoCapture
        if (shouldRecordVideo && capture != null) {
            activeRecording = runCatching {
                startToastRecording(context, capture, recordingGuestName) { finished, saved ->
                    if (activeRecording === finished) activeRecording = null
                    if (saved) onToastVideoSaved(recordingGuestName)
                }
            }.getOrNull()
        }
    }

    LaunchedEffect(useFrontCamera, cameraProvider) {
        val provider = cameraProvider ?: return@LaunchedEffect
        val preview = Preview.Builder().build().also {
            it.surfaceProvider = previewView.surfaceProvider
        }
        val analysis = ImageAnalysis.Builder()
            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
            .build()
            .also { it.setAnalyzer(analysisExecutor, analyzer) }
        val recorder = Recorder.Builder()
            .setQualitySelector(
                QualitySelector.from(Quality.HD, FallbackStrategy.lowerQualityOrHigherThan(Quality.HD))
            )
            .build()
        val capture = VideoCapture.withOutput(recorder)
        fun has(selector: CameraSelector) = runCatching { provider.hasCamera(selector) }.getOrDefault(false)
        val preferred = if (useFrontCamera) CameraSelector.DEFAULT_FRONT_CAMERA else CameraSelector.DEFAULT_BACK_CAMERA
        val other = if (useFrontCamera) CameraSelector.DEFAULT_BACK_CAMERA else CameraSelector.DEFAULT_FRONT_CAMERA
        val selector = if (has(preferred) || !has(other)) preferred else other
        runCatching {
            provider.unbindAll()
            boundCamera = provider.bindToLifecycle(lifecycleOwner, selector, preview, analysis, capture)
            videoCapture = capture
        }.onFailure {
            // Fallback if device camera doesn't support 3 simultaneous streams
            videoCapture = null
            runCatching {
                provider.unbindAll()
                boundCamera = provider.bindToLifecycle(lifecycleOwner, selector, preview, analysis)
            }.onFailure { boundCamera = null }
        }
    }

    Box(modifier = modifier) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { previewView }
        )

        if (activeRecording != null) {
            Text(
                text = "🔴 Запись тоста ($recordingGuestName)",
                color = Color.White,
                style = MaterialTheme.typography.labelSmall,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(6.dp)
                    .background(Color(0xCCAA1111))
                    .padding(horizontal = 8.dp, vertical = 4.dp)
            )
        }

        // Camera switch (Front <-> Back) + Optical zoom overlay (1x / 2x / 3x)
        Row(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(6.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            AssistChip(
                onClick = onFlipCamera,
                label = { Text(if (useFrontCamera) "🔄 Фронт" else "🔄 Тыл") }
            )
            listOf(1f, 2f, 3f).forEach { targetZoom ->
                AssistChip(
                    onClick = { onSetZoom(targetZoom) },
                    label = {
                        Text(
                            if (zoomRatio == targetZoom) "[${targetZoom.toInt()}x]" else "${targetZoom.toInt()}x"
                        )
                    }
                )
            }
        }
    }
}

private fun startToastRecording(
    context: Context,
    capture: VideoCapture<Recorder>,
    guestName: String,
    onFinished: (recording: Recording?, saved: Boolean) -> Unit
): Recording {
    val safeGuest = guestName.replace(Regex("[^a-zA-Zа-яА-ЯёЁ0-9_-]"), "_").ifBlank { "toast" }
    val contentValues = ContentValues().apply {
        put(MediaStore.MediaColumns.DISPLAY_NAME, "tamada_toast_${safeGuest}_${System.currentTimeMillis()}.mp4")
        put(MediaStore.MediaColumns.MIME_TYPE, "video/mp4")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            put(MediaStore.Video.Media.RELATIVE_PATH, "${Environment.DIRECTORY_MOVIES}/Tamada")
        }
    }
    val output = MediaStoreOutputOptions.Builder(context.contentResolver, MediaStore.Video.Media.EXTERNAL_CONTENT_URI)
        .setContentValues(contentValues)
        .build()
    val hasAudio = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
        PackageManager.PERMISSION_GRANTED
    var recording: Recording? = null
    recording = capture.output.prepareRecording(context, output)
        .let { if (hasAudio) it.withAudioEnabled() else it }
        .start(ContextCompat.getMainExecutor(context)) { event ->
            if (event is VideoRecordEvent.Finalize) {
                // A camera flip or a closed screen ends the recording early, yet the file is complete.
                val saved = !event.hasError() || event.error == VideoRecordEvent.Finalize.ERROR_SOURCE_INACTIVE
                onFinished(recording, saved)
            }
        }
    return recording
}
