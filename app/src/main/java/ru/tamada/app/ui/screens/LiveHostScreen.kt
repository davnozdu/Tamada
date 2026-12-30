package ru.tamada.app.ui.screens

import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import ru.tamada.app.ui.TamadaUiState
import ru.tamada.app.vision.LocalVisionMetrics
import ru.tamada.app.vision.TableVisionAnalyzer
import java.util.concurrent.Executors

@OptIn(ExperimentalLayoutApi::class)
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
    onStopParty: () -> Unit
) {
    // Low-heat tripod dim overlay
    if (state.dimScreenForTripod) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
                .clickable { onToggleDimScreen() },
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
        return
    }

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
                OutlinedButton(onClick = onToggleDimScreen) { Text("Затемнить") }
                Button(
                    onClick = onStopParty,
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.tertiary)
                ) {
                    Text("Стоп")
                }
            }
        }

        // CameraX tripod preview + optical zoom controls + live telemetry
        if (hasCameraPermission) {
            TripodCameraPreview(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(170.dp),
                snapshotIntervalMs = state.llmConfig.visionIntervalSeconds * 1000L,
                onVisionMetrics = onVisionMetrics,
                onVisionSnapshot = onVisionSnapshot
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

        Text(
            "Камера: ${state.observation.summaryText} • Тишина: ${state.observation.silenceSeconds}с • Темп: ${state.plan.pacingMode.titleRu}",
            style = MaterialTheme.typography.bodySmall
        )

        // Quick Host Controls
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            AssistChip(
                onClick = { onTriggerAction(PartyDirector.ActionType.TOAST) },
                label = { Text("🥂 Тост") }
            )
            AssistChip(
                onClick = { onTriggerAction(PartyDirector.ActionType.GAME_ADULT) },
                label = { Text("🎭 Шарада") }
            )
            AssistChip(
                onClick = { onTriggerAction(PartyDirector.ActionType.GAME_KIDS) },
                label = { Text("🎅 Детям") }
            )
            AssistChip(
                onClick = { onTriggerAction(PartyDirector.ActionType.PACE_SLOWDOWN_WATER) },
                label = { Text("💧 Пауза / вода") }
            )
            AssistChip(
                onClick = onToggleSlowMode,
                label = {
                    Text(
                        if (state.plan.pacingMode == PacingMode.SLOWED) "⚡ Обычный темп" else "🐢 Замедлить"
                    )
                }
            )
        }

        // Guest status chips (tap to simulate/override mood)
        if (state.guests.isNotEmpty()) {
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

        // Host speech feed
        Text("Лента Тамады (Skaz + Рая)", style = MaterialTheme.typography.titleSmall)
        LazyColumn(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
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
                        Text(item.text, style = MaterialTheme.typography.bodyMedium)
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
    onVisionMetrics: (Float, Float, LocalVisionMetrics, String) -> Unit,
    onVisionSnapshot: (String) -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val analysisExecutor = remember { Executors.newSingleThreadExecutor() }
    val analyzer = remember {
        TableVisionAnalyzer(
            context = context,
            snapshotIntervalMsProvider = { snapshotIntervalMs },
            onMetrics = onVisionMetrics,
            onSnapshotBase64 = onVisionSnapshot
        )
    }
    var boundCamera by remember { mutableStateOf<Camera?>(null) }
    var zoomRatio by remember { mutableFloatStateOf(1f) }

    DisposableEffect(Unit) {
        onDispose {
            analyzer.close()
            analysisExecutor.shutdown()
        }
    }

    Box(modifier = modifier) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                val previewView = PreviewView(ctx)
                val cameraProviderFuture = ProcessCameraProvider.getInstance(ctx)
                cameraProviderFuture.addListener({
                    val provider = cameraProviderFuture.get()
                    val preview = Preview.Builder().build().also {
                        it.surfaceProvider = previewView.surfaceProvider
                    }
                    val analysis = ImageAnalysis.Builder()
                        .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                        .build()
                        .also {
                            it.setAnalyzer(analysisExecutor, analyzer)
                        }
                    val selector = if (provider.hasCamera(CameraSelector.DEFAULT_BACK_CAMERA)) {
                        CameraSelector.DEFAULT_BACK_CAMERA
                    } else {
                        CameraSelector.DEFAULT_FRONT_CAMERA
                    }
                    runCatching {
                        provider.unbindAll()
                        boundCamera = provider.bindToLifecycle(lifecycleOwner, selector, preview, analysis)
                    }
                }, ContextCompat.getMainExecutor(ctx))
                previewView
            }
        )

        // Optical zoom overlay buttons (1x / 2x / 3x)
        Row(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(6.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            listOf(1f, 2f, 3f).forEach { targetZoom ->
                AssistChip(
                    onClick = {
                        val maxZoom = boundCamera?.cameraInfo?.zoomState?.value?.maxZoomRatio ?: 3f
                        val clamped = targetZoom.coerceAtMost(maxZoom)
                        zoomRatio = clamped
                        boundCamera?.cameraControl?.setZoomRatio(clamped)
                    },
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
