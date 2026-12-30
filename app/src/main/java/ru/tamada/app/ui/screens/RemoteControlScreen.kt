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
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import ru.tamada.app.remote.RemoteHostStatus
import ru.tamada.app.remote.TamadaRemoteClient

/**
 * Second-phone Remote Control ("Пульт управления"):
 * Connects to the Host phone over home Wi-Fi, mobile Hotspot, or any reachable IP:port.
 * Lets a co-host discreetly trigger guest toasts ("Виктор хочет сказать тост!"),
 * zoom/flip the Host camera, launch games/gifts/dance/SFX, or instantly silence Tamada.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RemoteControlScreen() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val client = remember { TamadaRemoteClient(context) }

    var hostAddress by remember { mutableStateOf("") }
    var connectedStatus by remember { mutableStateOf<RemoteHostStatus?>(null) }
    var feedback by remember { mutableStateOf("Ищем основной телефон (Хост) в Wi-Fi / Hotspot...") }
    var customGuestName by remember { mutableStateOf("") }

    DisposableEffect(Unit) {
        client.startDiscovery { foundAddr ->
            if (hostAddress.isBlank()) {
                hostAddress = foundAddr
                feedback = "🟢 Найден Хост: $foundAddr"
            }
        }
        onDispose { client.stopDiscovery() }
    }

    // Periodic status refresh while connected
    LaunchedEffect(hostAddress) {
        while (hostAddress.isNotBlank()) {
            val res = client.fetchStatus(hostAddress)
            res.onSuccess { st ->
                connectedStatus = st
            }
            delay(4000L)
        }
    }

    fun send(action: String, guestName: String? = null, value: String? = null) {
        if (hostAddress.isBlank()) {
            feedback = "⚠️ Сначала укажите IP Хоста (виден на экране «Эфир» основного телефона)"
            return
        }
        scope.launch {
            val res = client.sendCommand(hostAddress, action, guestName, value)
            feedback = res.fold(
                onSuccess = { "✅ $it" },
                onFailure = { "❌ Нет связи с Хостом: ${it.message}" }
            )
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("📱 Пульт ведущего", style = MaterialTheme.typography.headlineMedium)
        Text(
            "Управляйте основным телефоном (Хостом) незаметно из-за стола. Работает в общем Wi-Fi, через точку доступа (Hotspot) или по прямому IP.",
            style = MaterialTheme.typography.bodySmall
        )

        // Connection card
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = hostAddress,
                    onValueChange = { hostAddress = it },
                    label = { Text("IP:порт Хоста (напр. 192.168.1.42:8765)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = {
                            scope.launch {
                                feedback = "Подключаемся к $hostAddress..."
                                val res = client.fetchStatus(hostAddress)
                                res.onSuccess {
                                    connectedStatus = it
                                    feedback = "🟢 Подключено к «${it.eventTitle}»"
                                }.onFailure {
                                    feedback = "❌ Не удалось подключиться: ${it.message}"
                                }
                            }
                        }
                    ) {
                        Text("Подключиться")
                    }
                    OutlinedButton(
                        onClick = {
                            feedback = "Ищем Хост по mDNS..."
                            client.startDiscovery { addr ->
                                hostAddress = addr
                                feedback = "🟢 Найден Хост: $addr"
                            }
                        }
                    ) {
                        Text("🔍 Автопоиск")
                    }
                }
                Text(feedback, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
            }
        }

        // Live Host status
        connectedStatus?.let { st ->
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        "${if (st.isLive) "🔴 В эфире" else "⏸ На паузе"} • ${st.eventTitle} (${st.elapsedMinutes} мин)",
                        style = MaterialTheme.typography.titleSmall
                    )
                    if (st.phaseTitle.isNotBlank()) {
                        Text("Фаза: ${st.phaseTitle}", style = MaterialTheme.typography.bodySmall)
                    }
                    if (st.cameraSummary.isNotBlank()) {
                        Text("Камера Хоста: ${st.cameraSummary}", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }

        // Discreet Guest Toast Trigger ("Виктор хочет сказать тост!")
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("🥂 Незаметно передать слово гостю", style = MaterialTheme.typography.titleSmall)
                Text(
                    "Нажмите на гостя — Хост сразу объявит: «Друзья, Виктор хочет сказать тост! Передаю слово!» и замолчит.",
                    style = MaterialTheme.typography.bodySmall
                )
                val guests = connectedStatus?.guests.orEmpty()
                if (guests.isNotEmpty()) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        guests.forEach { name ->
                            AssistChip(
                                onClick = { send("guest_toast", guestName = name) },
                                label = { Text("🥂 $name — тост!") }
                            )
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedTextField(
                        value = customGuestName,
                        onValueChange = { customGuestName = it },
                        label = { Text("Имя гостя вручную") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    Button(
                        onClick = {
                            if (customGuestName.isNotBlank()) {
                                send("guest_toast", guestName = customGuestName.trim())
                                customGuestName = ""
                            }
                        }
                    ) {
                        Text("Слово!")
                    }
                }
            }
        }

        // Quick Director Commands
        Text("🎬 Команды ведущему на Хосте", style = MaterialTheme.typography.titleSmall)
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            AssistChip(onClick = { send("toast") }, label = { Text("🥂 Тост") })
            AssistChip(onClick = { send("open_floor") }, label = { Text("🎤 Кто хочет слово?") })
            AssistChip(onClick = { send("gifts") }, label = { Text("🎁 Подарки") })
            AssistChip(onClick = { send("game_adult") }, label = { Text("🎭 Шарада") })
            AssistChip(onClick = { send("game_kids") }, label = { Text("🎅 Детям") })
            AssistChip(onClick = { send("dance") }, label = { Text("💃 Танцы") })
            AssistChip(onClick = { send("music_toggle") }, label = { Text("🎵 Музыка") })
            AssistChip(onClick = { send("sfx", value = "glass_clink") }, label = { Text("🥂 Чокнуться") })
            AssistChip(onClick = { send("sfx", value = "applause") }, label = { Text("👏 Хлопки") })
            AssistChip(onClick = { send("sfx", value = "laughter") }, label = { Text("😂 Смех") })
        }

        // Remote Camera Zoom & Flip
        Text("📷 Камера и фокус на Хосте", style = MaterialTheme.typography.titleSmall)
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            AssistChip(onClick = { send("zoom", value = "1.0") }, label = { Text("🔍 1x (общий)") })
            AssistChip(onClick = { send("zoom", value = "2.0") }, label = { Text("🔍 2x (ближе)") })
            AssistChip(onClick = { send("zoom", value = "3.0") }, label = { Text("🔍 3x (крупно)") })
            AssistChip(onClick = { send("flip_camera") }, label = { Text("🔄 Фронт / Тыл") })
        }

        Button(
            onClick = { send("silence") },
            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.tertiary),
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("🤫 Тихо! (мгновенно остановить речь Тамады)")
        }

        Spacer(Modifier.height(16.dp))
    }
}
