package ru.tamada.app.ui.screens

import android.content.Intent
import android.provider.Settings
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import ru.tamada.app.remote.PairedBtDevice
import ru.tamada.app.remote.PinRefusedException
import ru.tamada.app.remote.RemoteHostStatus
import ru.tamada.app.remote.TamadaBluetoothClient
import ru.tamada.app.remote.TamadaRemoteClient

private enum class RemoteTransport(val titleRu: String) {
    BLUETOOTH("🔵 Bluetooth (рядом)"),
    WIFI_IP("📶 Wi-Fi / Hotspot / IP")
}

/**
 * Second-phone Remote Control ("Пульт ведущего"):
 * Supports BOTH direct Bluetooth RFCOMM (zero Wi-Fi needed in the same room!)
 * and Wi-Fi / Hotspot / LAN IP with automatic mDNS discovery.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RemoteControlScreen() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val wifiClient = remember { TamadaRemoteClient(context) }
    val btClient = remember { TamadaBluetoothClient(context) }

    var transport by remember { mutableStateOf(RemoteTransport.BLUETOOTH) }
    var addressDraft by rememberSaveable { mutableStateOf("") }
    // The address in use; what is still being typed must not be polled letter by letter.
    var hostAddress by rememberSaveable { mutableStateOf("") }
    var pin by rememberSaveable { mutableStateOf("") }
    var connects by remember { mutableStateOf(0) }
    var pairedDevices by remember { mutableStateOf<List<PairedBtDevice>>(emptyList()) }
    var btConnectedName by remember { mutableStateOf<String?>(null) }
    var connectedStatus by remember { mutableStateOf<RemoteHostStatus?>(null) }
    var feedback by remember { mutableStateOf("Нажмите «Автопоиск Хоста по Bluetooth» или выберите Wi-Fi/IP.") }
    var customGuestName by remember { mutableStateOf("") }

    DisposableEffect(Unit) {
        pairedDevices = btClient.listPairedDevices()
        onDispose {
            wifiClient.stopDiscovery()
            btClient.disconnect()
        }
    }

    LaunchedEffect(transport) {
        if (transport == RemoteTransport.WIFI_IP) {
            wifiClient.startDiscovery { foundAddr ->
                if (hostAddress.isBlank() && addressDraft.isBlank()) {
                    addressDraft = foundAddr
                    hostAddress = foundAddr
                    feedback = "🟢 Найден Хост в Wi-Fi: $foundAddr. Введите PIN с его экрана."
                }
            }
        } else {
            wifiClient.stopDiscovery()
            pairedDevices = btClient.listPairedDevices()
        }
    }

    // Periodic status refresh while connected
    LaunchedEffect(transport, hostAddress, pin, btConnectedName, connects) {
        connectedStatus = null
        var failures = 0
        while (true) {
            val reply = when {
                transport == RemoteTransport.BLUETOOTH && btConnectedName != null -> btClient.fetchStatus()
                transport == RemoteTransport.WIFI_IP && hostAddress.isNotBlank() && pin.length == 4 -> wifiClient.fetchStatus(hostAddress, pin)
                else -> null
            }
            reply?.onSuccess {
                failures = 0
                connectedStatus = it
            }?.onFailure {
                if (it is PinRefusedException) {
                    connectedStatus = null
                    feedback = "🔒 ${it.message}"
                    // Asking again with the same PIN would only lock this phone out.
                    return@LaunchedEffect
                }
                failures++
                val isBluetooth = transport == RemoteTransport.BLUETOOTH
                // A dropped Bluetooth socket is gone for good; over Wi-Fi one lost request means nothing.
                if (isBluetooth || failures >= 2) {
                    connectedStatus = null
                    feedback = "🔴 Связь с Хостом потеряна: ${it.message}"
                }
                if (isBluetooth) btConnectedName = null
            }
            delay(4000L)
        }
    }

    fun send(action: String, guestName: String? = null, value: String? = null) {
        scope.launch {
            val res = if (transport == RemoteTransport.BLUETOOTH) {
                if (btConnectedName == null) {
                    Result.failure(IllegalStateException("Сначала подключитесь к Хосту по Bluetooth"))
                } else {
                    btClient.sendCommand(action, guestName, value)
                }
            } else {
                if (hostAddress.isBlank() && addressDraft.isNotBlank()) hostAddress = addressDraft.trim()
                if (hostAddress.isBlank()) {
                    Result.failure(IllegalStateException("Укажите IP Хоста"))
                } else if (pin.length != 4) {
                    Result.failure(IllegalStateException("Введите PIN с экрана Хоста"))
                } else {
                    wifiClient.sendCommand(hostAddress, pin, action, guestName, value)
                }
            }
            feedback = res.fold(
                onSuccess = { "✅ $it" },
                onFailure = { "❌ ${it.message}" }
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

        // Transport switcher: Bluetooth (default for same room!) vs Wi-Fi/Hotspot/IP
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            RemoteTransport.entries.forEach { mode ->
                FilterChip(
                    selected = transport == mode,
                    onClick = { transport = mode },
                    label = { Text(mode.titleRu) }
                )
            }
        }

        // Connection card
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (transport == RemoteTransport.BLUETOOTH) {
                    Text(
                        if (btConnectedName != null) {
                            "🟢 Подключено по Bluetooth: $btConnectedName"
                        } else {
                            "Работает без Wi-Fi в одной комнате. Сопрягите 2 телефона 1 раз, запустите «Эфир» на Хосте и нажмите Автопоиск."
                        },
                        style = MaterialTheme.typography.bodySmall
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = {
                                scope.launch {
                                    feedback = "🔵 Ищем Хост Тамады по Bluetooth..."
                                    val res = btClient.autoFindAndConnect()
                                    res.onSuccess { name ->
                                        btConnectedName = name
                                        feedback = "🟢 Подключено к Хосту: $name"
                                        btClient.fetchStatus().onSuccess { connectedStatus = it }
                                    }.onFailure { err ->
                                        btConnectedName = null
                                        feedback = "❌ ${err.message}"
                                    }
                                }
                            }
                        ) {
                            Text("🔍 Автопоиск Хоста")
                        }
                        OutlinedButton(
                            onClick = {
                                context.startActivity(
                                    Intent(Settings.ACTION_BLUETOOTH_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                )
                            }
                        ) {
                            Text("⚙️ Bluetooth")
                        }
                    }

                    if (pairedDevices.isNotEmpty()) {
                        Text("Сопряжённые устройства:", style = MaterialTheme.typography.labelMedium)
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            pairedDevices.forEach { dev ->
                                AssistChip(
                                    onClick = {
                                        scope.launch {
                                            feedback = "Подключаемся к ${dev.name}..."
                                            val res = btClient.connectByAddress(dev.address)
                                            res.onSuccess { name ->
                                                btConnectedName = name
                                                feedback = "🟢 Подключено к $name"
                                                btClient.fetchStatus().onSuccess { connectedStatus = it }
                                            }.onFailure { err ->
                                                btConnectedName = null
                                                feedback = "❌ ${dev.name}: ${err.message}"
                                            }
                                        }
                                    },
                                    label = { Text("📱 ${dev.name}") }
                                )
                            }
                        }
                    }
                } else {
                    OutlinedTextField(
                        value = addressDraft,
                        onValueChange = { addressDraft = it },
                        label = { Text("IP:порт Хоста (напр. 192.168.1.42:8765)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = pin,
                        onValueChange = { typed -> pin = typed.filter { it in '0'..'9' }.take(4) },
                        label = { Text("PIN с экрана Хоста (вкладка «Эфир»)") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            enabled = pin.length == 4,
                            onClick = {
                                scope.launch {
                                    val address = addressDraft.trim()
                                    feedback = "Подключаемся к $address..."
                                    val res = wifiClient.fetchStatus(address, pin)
                                    res.onSuccess {
                                        hostAddress = address
                                        connects++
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
                                wifiClient.startDiscovery { addr ->
                                    addressDraft = addr
                                    hostAddress = addr
                                    feedback = "🟢 Найден Хост: $addr. Введите PIN с его экрана."
                                }
                            }
                        ) {
                            Text("🔍 Автопоиск")
                        }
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
