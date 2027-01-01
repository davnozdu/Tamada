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
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.draw.clip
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

/** The evening itself: the camera, what Tamada does now, and the rest in sections. */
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
    onStartDanceBreak: () -> Unit,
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
    onToggleAutoVideo: (Boolean) -> Unit,
    onToastVideoSaved: (String) -> Unit,
    onStartChildPoem: () -> Unit,
    onOpenMusicSettings: () -> Unit
) {
    Box(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(start = 14.dp, end = 14.dp, top = 10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            StartOrStop(state, onToggleDimScreen, onStartParty, onStopParty)

            if (hasCameraPermission) {
                TripodCameraPreview(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(170.dp),
                    snapshotIntervalMs = state.llmConfig.visionIntervalSeconds * 1000L,
                    zoomRatio = state.cameraZoomRatio,
                    useFrontCamera = state.useFrontCamera,
                    shouldRecordVideo = state.isRecordingToastVideo,
                    recordingGuestName = (state.floorState as? FloorState.GuestSpeaking)?.guestName ?: "Гость",
                    onSetZoom = onSetZoom,
                    onFlipCamera = onFlipCamera,
                    onVisionMetrics = onVisionMetrics,
                    onVisionSnapshot = onVisionSnapshot,
                    onToastVideoSaved = onToastVideoSaved
                )
            } else {
                Panel { Hint("Камера не разрешена, поэтому Тамада ориентируется по времени и на слух.") }
            }

            WhoHasTheFloor(state, onConfirmGuestFloor, onFinishGuestFloor, onDeclineGuestFloor, onCancelFloor)
            state.extrasStatus?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
            }

            // Everything below the camera scrolls: on a small screen the controls used to push the feed out of sight.
            LazyColumn(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (state.pendingMusicRequests.isNotEmpty()) {
                    item(key = "requests") { MusicRequests(state, onApproveMusic, onRejectMusic) }
                }
                item(key = "now") {
                    HostNow(state, onTriggerAction, onAskOpenFloor, onInterruptHost, onToggleSlowMode)
                }
                item(key = "music") {
                    Music(state, onToggleMusic, onStartDanceBreak, onTriggerSfx, onToggleAutoVolume, onOpenMusicSettings)
                }
                item(key = "photo") {
                    Photos(state, onToggleAutoPhoto, onToggleAutoVideo, onCapturePhotoNow, onSendPhotoAlbum)
                }
                if (!state.plan.isSolo) {
                    item(key = "surprises") {
                        Surprises(state, onDistributeMissions, onRevealMissions, onAnnounceOscars, onStartChildPoem)
                    }
                }
                item(key = "reminders") { Reminders(state, onAddNewYearChimes, onAddQuickReminder, onRemoveReminder) }
                if (state.guests.isNotEmpty() && !state.plan.isSolo) {
                    item(key = "moods") { Moods(state, onCycleGuestMood) }
                }
                state.hostRemoteAddress?.let { address ->
                    item(key = "remote") { RemoteAccess(address, state.hostRemotePin, state.hostBluetoothActive) }
                }
                item(key = "senses") { Senses(state) }
                if (state.feed.isNotEmpty()) {
                    item(key = "feed") { Text("💬 Что говорил Тамада", style = MaterialTheme.typography.titleMedium) }
                }
                items(state.feed, key = { it.id }) { line ->
                    Panel {
                        Hint(line.source)
                        Text(SpeechText.forScreen(line.text), style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }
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
            Text("Тамада ведёт вечер, экран погашен", color = Color(0xFF666666))
            Text(
                "${state.elapsedMinutes} / ${state.plan.durationMinutes} мин • ${state.currentPhase.titleRu}",
                color = Color(0xFF444444)
            )
            Text("Коснитесь, чтобы вернуть кнопки", color = Color(0xFF333333))
        }
    }
}

@Composable
private fun StartOrStop(state: TamadaUiState, onDim: () -> Unit, onStart: () -> Unit, onStop: () -> Unit) {
    if (!state.isLive) {
        Button(onClick = onStart, modifier = Modifier.fillMaxWidth()) { Text("▶ Начать вечер") }
        Hint("Поставьте телефон так, чтобы камера видела стол.")
        return
    }
    var isStopping by remember { mutableStateOf(false) }
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text("🔴 В эфире, ${state.elapsedMinutes} мин", style = MaterialTheme.typography.titleMedium)
            Hint(state.currentPhase.titleRu)
        }
        OutlinedButton(onClick = onDim) { Text("Погасить") }
        Button(
            onClick = { isStopping = true },
            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.tertiary)
        ) {
            Text("Стоп")
        }
    }
    if (isStopping) {
        AlertDialog(
            onDismissRequest = { isStopping = false },
            title = { Text("Завершить вечер?") },
            text = { Text("Тамада замолчит, музыка и пульт отключатся.") },
            confirmButton = {
                Button(onClick = {
                    isStopping = false
                    onStop()
                }) { Text("Завершить") }
            },
            dismissButton = { TextButton(onClick = { isStopping = false }) { Text("Остаться") } }
        )
    }
}

@Composable
private fun WhoHasTheFloor(
    state: TamadaUiState,
    onConfirm: (String) -> Unit,
    onFinish: () -> Unit,
    onDecline: () -> Unit,
    onCancel: () -> Unit
) {
    when (val floor = state.floorState) {
        is FloorState.AskingOpenFloor -> Panel(if (floor.forChildPoem) "🎅 Кто из детей читает стих?" else "🎤 Кто берёт слово?") {
            val present = state.guests.filter { it.isPresent }
            val candidates = (if (floor.forChildPoem) present.filter { it.isChild } else present)
                .map { it.name }.ifEmpty { listOf("Гость") }
            Chips {
                candidates.forEach { name -> AssistChip(onClick = { onConfirm(name) }, label = { Text(name) }) }
                AssistChip(onClick = onCancel, label = { Text("✕ Никто") })
            }
        }
        is FloorState.ConfirmingGuest -> Panel("Слово берёт ${floor.candidateName}?") {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { onConfirm(floor.candidateName) }) { Text("Да") }
                OutlinedButton(onClick = onDecline) { Text("Нет") }
            }
        }
        is FloorState.GuestSpeaking -> Panel("🎙 Говорит ${floor.guestName}") {
            Hint("Тамада молчит и не перебивает.")
            Button(onClick = onFinish, modifier = Modifier.fillMaxWidth()) { Text("Закончил 👏") }
        }
        is FloorState.Idle -> Unit
    }
}

@Composable
private fun MusicRequests(state: TamadaUiState, onApprove: (Int) -> Unit, onReject: (Int) -> Unit) {
    Panel("🎵 Гости просят музыку") {
        state.pendingMusicRequests.forEach { request ->
            Text("${request.guestName}: «${request.requestLabel}»", style = MaterialTheme.typography.bodyMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { onApprove(request.id) }) { Text("Включить") }
                OutlinedButton(onClick = { onReject(request.id) }) { Text("Отказать") }
            }
        }
    }
}

@Composable
private fun HostNow(
    state: TamadaUiState,
    onAction: (PartyDirector.ActionType) -> Unit,
    onAskOpenFloor: () -> Unit,
    onInterrupt: () -> Unit,
    onToggleSlowMode: () -> Unit
) {
    Section("🎤 Попросить Тамаду", initiallyOpen = true) {
        Button(
            onClick = onInterrupt,
            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.tertiary),
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("🤫 Замолчать")
        }
        Chips {
            if (state.plan.isSolo) {
                AssistChip(onClick = { onAction(PartyDirector.ActionType.SILENCE_BREAKER) }, label = { Text("💬 Поболтать") })
                AssistChip(onClick = { onAction(PartyDirector.ActionType.TOAST) }, label = { Text("🥂 Чокнуться вдвоём") })
            } else {
                AssistChip(onClick = { onAction(PartyDirector.ActionType.TOAST) }, label = { Text("🥂 Сказать тост") })
                AssistChip(onClick = onAskOpenFloor, label = { Text("🎤 Дать слово гостю") })
                if (state.plan.scenario.hasGifts) {
                    AssistChip(onClick = { onAction(PartyDirector.ActionType.GIFT_TIME) }, label = { Text("🎁 Вручить подарки") })
                }
                AssistChip(onClick = { onAction(PartyDirector.ActionType.GAME_ADULT) }, label = { Text("🎭 Загадать шараду") })
                AssistChip(onClick = { onAction(PartyDirector.ActionType.GAME_KIDS) }, label = { Text("🎅 Занять детей") })
            }
            AssistChip(onClick = { onAction(PartyDirector.ActionType.PACE_SLOWDOWN_WATER) }, label = { Text("💧 Сделать паузу") })
        }
        if (!state.plan.isSolo) {
            ToggleRow("🐢 Вести спокойнее", "Реже предлагать тосты", state.plan.pacingMode == PacingMode.SLOWED) { onToggleSlowMode() }
        }
    }
}

@Composable
private fun Music(
    state: TamadaUiState,
    onToggleMusic: () -> Unit,
    onDance: () -> Unit,
    onSfx: (sfxId: String, query: String, label: String) -> Unit,
    onToggleAutoVolume: (Boolean) -> Unit,
    onOpenSettings: () -> Unit
) {
    Section("🎵 Музыка и звуки", if (state.isMusicPlaying) "Играет" else "Тихо", initiallyOpen = true) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = onToggleMusic, modifier = Modifier.weight(1f)) {
                Text(if (state.isMusicPlaying) "🔇 Выключить" else "🎵 Включить")
            }
            OutlinedButton(onClick = onDance, modifier = Modifier.weight(1f)) { Text("💃 Танцы") }
        }
        Chips {
            listOf(
                Triple("glass_clink", "clinking wine glasses cheers", "🥂 Звон бокалов"),
                Triple("applause", "warm crowd applause", "👏 Аплодисменты"),
                Triple("laughter", "friendly party laughter", "😂 Смех"),
                Triple("drumroll", "short drumroll fanfare", "🥁 Барабанная дробь")
            ).forEach { (id, query, label) ->
                AssistChip(onClick = { onSfx(id, query, label.substringAfter(' ')) }, label = { Text(label) })
            }
        }
        ToggleRow("Подстраивать громкость под шум", checked = state.autoVolumeEnabled, onCheckedChange = onToggleAutoVolume)
        TextButton(onClick = onOpenSettings) { Text("⚙️ Откуда брать музыку") }
    }
}

@Composable
private fun Photos(
    state: TamadaUiState,
    onToggleAutoPhoto: (Boolean) -> Unit,
    onToggleAutoVideo: (Boolean) -> Unit,
    onCaptureNow: () -> Unit,
    onSendAlbum: () -> Unit
) {
    Section("📷 Фото и видео", "Снимков: ${state.capturedPhotosCount}, видео: ${state.recordedToastVideosCount}") {
        OutlinedButton(onClick = onCaptureNow, modifier = Modifier.fillMaxWidth()) { Text("📷 Снять сейчас") }
        if (state.capturedPhotosCount > 0) {
            OutlinedButton(onClick = onSendAlbum, modifier = Modifier.fillMaxWidth()) { Text("✈️ Отправить альбом гостям в Telegram") }
        }
        ToggleRow("Самому снимать удачные моменты", checked = state.autoPhotographerEnabled, onCheckedChange = onToggleAutoPhoto)
        ToggleRow("Записывать тосты на видео", checked = state.autoRecordToastVideo, onCheckedChange = onToggleAutoVideo)
    }
}

@Composable
private fun Surprises(
    state: TamadaUiState,
    onDistributeMissions: () -> Unit,
    onRevealMissions: () -> Unit,
    onOscars: () -> Unit,
    onChildPoem: () -> Unit
) {
    val hasKids = state.plan.isForKids || state.guests.any { it.isChild && it.isPresent }
    Section("🎁 Сюрпризы", if (hasKids) "Тайные миссии, стих Деду Морозу, «Оскары»" else "Тайные миссии и «Оскары» вечера") {
        OutlinedButton(onClick = onDistributeMissions, modifier = Modifier.fillMaxWidth()) { Text("🕵️ Раздать тайные миссии") }
        Hint("Каждый гость получит в Telegram своё задание на вечер.")
        if (state.secretMissions.isNotEmpty()) {
            OutlinedButton(onClick = onRevealMissions, modifier = Modifier.fillMaxWidth()) { Text("🎭 Раскрыть миссии") }
        }
        if (hasKids) {
            OutlinedButton(onClick = onChildPoem, modifier = Modifier.fillMaxWidth()) { Text("🎅 Стих Деду Морозу") }
            Hint("Ребёнок читает, а взрослый рядом.")
        }
        OutlinedButton(onClick = onOscars, modifier = Modifier.fillMaxWidth()) { Text("🏆 Вручить «Оскары» вечера") }
        Hint("Шуточные награды гостям, хороши под конец.")
    }
}

@Composable
private fun Reminders(
    state: TamadaUiState,
    onAddChimes: () -> Unit,
    onAdd: (Int, String, ReminderTarget) -> Unit,
    onRemove: (String) -> Unit
) {
    val next = state.reminders.filter { !it.fired }.minByOrNull { it.dueAtMs }
    Section("⏰ Напоминания", next?.let { "Ближайшее: ${it.formattedTime()}, ${it.title}" } ?: "Пока нет") {
        Chips {
            AssistChip(onClick = onAddChimes, label = { Text("🥂 Куранты в 23:55") })
            AssistChip(
                onClick = { onAdd(45, "Пора подавать горячее!", ReminderTarget.PRIVATE_MODERATOR) },
                label = { Text("🍽 Горячее через 45 мин") }
            )
            AssistChip(
                onClick = { onAdd(90, "Пора выносить торт!", ReminderTarget.PRIVATE_MODERATOR) },
                label = { Text("🎂 Торт через 90 мин") }
            )
        }
        Hint("О горячем и торте Тамада напишет модератору в Telegram, а куранты объявит всем.")
        state.reminders.forEach { reminder ->
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "${if (reminder.fired) "✅" else "⏰"} ${reminder.formattedTime()} ${reminder.title}",
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.weight(1f)
                )
                TextButton(onClick = { onRemove(reminder.id) }) { Text("Убрать") }
            }
        }
    }
}

@Composable
private fun Moods(state: TamadaUiState, onCycle: (String) -> Unit) {
    Section("👥 Как гости", "Уставших и отошедших Тамада не дёргает") {
        Hint("Нажимайте на гостя, чтобы сменить настроение.")
        Chips {
            state.guests.filter { it.isPresent }.forEach { guest ->
                AssistChip(
                    onClick = { onCycle(guest.id) },
                    label = {
                        Text("${guest.name}: ${guest.mood.labelRu.lowercase()}" + if (guest.toastsCount > 0) ", тостов ${guest.toastsCount}" else "")
                    }
                )
            }
        }
    }
}

@Composable
private fun RemoteAccess(address: String, pin: String, isBluetoothReady: Boolean) {
    val context = LocalContext.current
    Section("📱 Пульт на втором телефоне", "PIN $pin") {
        Hint("На втором телефоне откройте Тамаду и нажмите «Пульт».")
        Text("Wi-Fi: $address\nPIN: $pin", style = MaterialTheme.typography.bodyMedium)
        if (isBluetoothReady) {
            OutlinedButton(
                onClick = {
                    val intent = Intent(BluetoothAdapter.ACTION_REQUEST_DISCOVERABLE).apply {
                        putExtra(BluetoothAdapter.EXTRA_DISCOVERABLE_DURATION, 180)
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    runCatching { context.startActivity(intent) }
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Подключить по Bluetooth")
            }
        }
    }
}

/** Numbers for whoever wants to know why Tamada does what it does. */
@Composable
private fun Senses(state: TamadaUiState) {
    val seen = state.localVision
    val heard = state.observation
    Section("👁 Что видит и слышит Тамада", "Людей: ${seen.peopleCount} • ${heard.audioVibeLabel}") {
        Text(
            "Лиц: ${seen.facesCount}, бутылок: ${seen.bottlesCount}, бокалов: ${seen.glassesCount}, телефонов: ${seen.phonesCount}",
            style = MaterialTheme.typography.bodyMedium
        )
        if (seen.detectedObjects.isNotEmpty()) {
            Text("На столе: ${seen.objectsSummaryRu()}", style = MaterialTheme.typography.bodyMedium)
        }
        Text(
            "Громкость: ${"%.0f".format(heard.roomEnergyDb)} дБ, тишина ${heard.silenceSeconds} с",
            style = MaterialTheme.typography.bodyMedium
        )
        Hint("Кадр разобран за ${"%.0f".format(seen.totalMs)} мс (${seen.delegateName})")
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
    // A texture, unlike a separate surface, stays inside the frame: the picture is larger than the preview.
    val previewView = remember {
        PreviewView(context).apply { implementationMode = PreviewView.ImplementationMode.COMPATIBLE }
    }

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

    Box(modifier = modifier.clip(RoundedCornerShape(12.dp))) {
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
            // Opaque: on a bright picture bare letters cannot be read.
            val colors = AssistChipDefaults.assistChipColors(containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.8f))
            AssistChip(
                onClick = onFlipCamera,
                label = { Text(if (useFrontCamera) "🔄 Передняя" else "🔄 Задняя") },
                colors = colors
            )
            listOf(1f, 2f, 3f).forEach { targetZoom ->
                AssistChip(
                    onClick = { onSetZoom(targetZoom) },
                    label = {
                        Text(
                            "${targetZoom.toInt()}x",
                            color = if (zoomRatio == targetZoom) MaterialTheme.colorScheme.primary else Color.Unspecified
                        )
                    },
                    colors = colors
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
