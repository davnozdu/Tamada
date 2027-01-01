package ru.tamada.app.remote

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothServerSocket
import android.bluetooth.BluetoothSocket
import android.content.Context
import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

object TamadaBluetoothProtocol {
    const val SERVICE_NAME = "TamadaHostBT"
    val SERVICE_UUID: UUID = UUID.fromString("a7c4f210-8e3b-4d6f-9b2a-1c3e5f7a9d01")
}

data class PairedBtDevice(
    val name: String,
    val address: String
)

/**
 * Bluetooth Classic RFCOMM (SPP) server running on the Host phone.
 * Accepts encrypted paired connections from a second phone in Remote mode — works with zero Wi-Fi!
 */
class TamadaBluetoothServer(private val context: Context) {

    private var serverJob: Job? = null
    private var serverSocket: BluetoothServerSocket? = null
    private val clientSockets = ConcurrentHashMap.newKeySet<BluetoothSocket>()

    @SuppressLint("MissingPermission")
    fun start(
        scope: CoroutineScope,
        statusJsonProvider: () -> String,
        onCommand: suspend (JSONObject) -> String
    ): Boolean {
        stop()
        val adapter = getBluetoothAdapter(context) ?: return false
        // Opened here, not in the coroutine, so a denied BLUETOOTH_CONNECT is reported as "not running".
        val ss = try {
            if (!adapter.isEnabled) return false
            adapter.listenUsingRfcommWithServiceRecord(
                TamadaBluetoothProtocol.SERVICE_NAME,
                TamadaBluetoothProtocol.SERVICE_UUID
            )
        } catch (e: Exception) {
            Log.w(TAG, "Bluetooth server not started: ${e.message}")
            return false
        }
        serverSocket = ss
        Log.i(TAG, "Bluetooth RFCOMM server listening (${TamadaBluetoothProtocol.SERVICE_NAME})")

        serverJob = scope.launch(Dispatchers.IO) {
            try {
                while (isActive) {
                    val socket = try {
                        ss.accept()
                    } catch (_: Exception) {
                        break
                    }
                    clientSockets.add(socket)
                    launch(Dispatchers.IO) {
                        // The remote walking out of range must not take the Host app down.
                        try {
                            handleClient(socket, statusJsonProvider, onCommand)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            Log.w(TAG, "Bluetooth client dropped: ${e.message}")
                        } finally {
                            clientSockets.remove(socket)
                            runCatching { socket.close() }
                        }
                    }
                }
            } finally {
                runCatching { ss.close() }
            }
        }
        return true
    }

    private suspend fun handleClient(
        socket: BluetoothSocket,
        statusJsonProvider: () -> String,
        onCommand: suspend (JSONObject) -> String
    ) {
        socket.use { s ->
            val reader = BufferedReader(InputStreamReader(s.inputStream, Charsets.UTF_8))
            val writer = OutputStreamWriter(s.outputStream, Charsets.UTF_8)
            while (true) {
                val line = try {
                    reader.readLine()
                } catch (_: Exception) {
                    null
                } ?: break

                val req = runCatching { JSONObject(line) }.getOrDefault(JSONObject())
                val reply = if (req.optString("type") == "status") {
                    statusJsonProvider()
                } else {
                    onCommand(req)
                }
                val singleLine = reply.replace("\n", " ") + "\n"
                writer.write(singleLine)
                writer.flush()
            }
        }
    }

    fun stop() {
        runCatching { serverSocket?.close() }
        serverSocket = null
        serverJob?.cancel()
        serverJob = null
        // readLine() ignores coroutine cancellation: closing the socket is what ends the session.
        clientSockets.forEach { runCatching { it.close() } }
        clientSockets.clear()
    }

    companion object {
        private const val TAG = "TamadaBtServer"

        fun getBluetoothAdapter(context: Context): BluetoothAdapter? {
            val mgr = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
            return mgr?.adapter
        }
    }
}

/**
 * Bluetooth Classic RFCOMM client running on the Remote Control phone.
 * Auto-discovers paired devices running TamadaHostBT or connects to a chosen paired phone.
 */
class TamadaBluetoothClient(private val context: Context) {

    private var socket: BluetoothSocket? = null
    private var reader: BufferedReader? = null
    private var writer: OutputStreamWriter? = null
    var connectedDeviceName: String? = null
        private set

    fun isConnected(): Boolean = socket?.isConnected == true

    @SuppressLint("MissingPermission")
    fun listPairedDevices(): List<PairedBtDevice> {
        val adapter = TamadaBluetoothServer.getBluetoothAdapter(context) ?: return emptyList()
        if (!adapter.isEnabled) return emptyList()
        return runCatching {
            adapter.bondedDevices.orEmpty().map { dev ->
                PairedBtDevice(
                    name = dev.name ?: dev.address,
                    address = dev.address
                )
            }.sortedBy { it.name }
        }.getOrDefault(emptyList())
    }

    @SuppressLint("MissingPermission")
    suspend fun autoFindAndConnect(): Result<String> = withContext(Dispatchers.IO) {
        val adapter = TamadaBluetoothServer.getBluetoothAdapter(context)
            ?: return@withContext Result.failure(IllegalStateException("Bluetooth недоступен"))
        if (!adapter.isEnabled) {
            return@withContext Result.failure(IllegalStateException("Включите Bluetooth на телефоне"))
        }

        val bonded = runCatching { adapter.bondedDevices.orEmpty().toList() }.getOrDefault(emptyList())
        if (bonded.isEmpty()) {
            return@withContext Result.failure(IllegalStateException("Нет сопряжённых устройств — сопрягите два телефона в настройках Bluetooth"))
        }

        for (dev in bonded) {
            val res = connectToDeviceInternal(adapter, dev)
            if (res.isSuccess) return@withContext res
        }
        Result.failure(IllegalStateException("Хост Тамады не найден среди сопряжённых устройств (запустите «Эфир» на Хосте)"))
    }

    @SuppressLint("MissingPermission")
    suspend fun connectByAddress(address: String): Result<String> = withContext(Dispatchers.IO) {
        val adapter = TamadaBluetoothServer.getBluetoothAdapter(context)
            ?: return@withContext Result.failure(IllegalStateException("Bluetooth недоступен"))
        val device = runCatching { adapter.getRemoteDevice(address) }.getOrNull()
            ?: return@withContext Result.failure(IllegalArgumentException("Устройство не найдено"))
        connectToDeviceInternal(adapter, device)
    }

    @SuppressLint("MissingPermission")
    private fun connectToDeviceInternal(adapter: BluetoothAdapter, device: BluetoothDevice): Result<String> {
        disconnect()
        return runCatching {
            runCatching { adapter.cancelDiscovery() }
            val sock = device.createRfcommSocketToServiceRecord(TamadaBluetoothProtocol.SERVICE_UUID)
            sock.connect()
            socket = sock
            reader = BufferedReader(InputStreamReader(sock.inputStream, Charsets.UTF_8))
            writer = OutputStreamWriter(sock.outputStream, Charsets.UTF_8)
            val name = device.name ?: device.address
            connectedDeviceName = name
            name
        }.onFailure {
            disconnect()
        }
    }

    suspend fun fetchStatus(): Result<RemoteHostStatus> = withContext(Dispatchers.IO) {
        sendRawJson(JSONObject().put("type", "status")).mapCatching { raw ->
            val json = JSONObject(raw)
            val guestsArr = json.optJSONArray("guests")
            val guests = buildList {
                if (guestsArr != null) {
                    for (i in 0 until guestsArr.length()) add(guestsArr.getString(i))
                }
            }
            RemoteHostStatus(
                eventTitle = json.optString("eventTitle", "Тамада"),
                isLive = json.optBoolean("isLive", false),
                elapsedMinutes = json.optInt("elapsedMinutes", 0),
                phaseTitle = json.optString("phaseTitle", ""),
                cameraSummary = json.optString("cameraSummary", ""),
                isMusicPlaying = json.optBoolean("isMusicPlaying", false),
                guests = guests
            )
        }
    }

    suspend fun sendCommand(
        action: String,
        guestName: String? = null,
        value: String? = null
    ): Result<String> = withContext(Dispatchers.IO) {
        val payload = JSONObject().apply {
            put("action", action)
            if (guestName != null) put("guestName", guestName)
            if (value != null) put("value", value)
        }
        sendRawJson(payload).mapCatching { raw ->
            JSONObject(raw).optString("message", "OK")
        }
    }

    @Synchronized
    private fun sendRawJson(json: JSONObject): Result<String> {
        val w = writer ?: return Result.failure(IllegalStateException("Bluetooth не подключён"))
        val r = reader ?: return Result.failure(IllegalStateException("Bluetooth не подключён"))
        return runCatching {
            w.write(json.toString() + "\n")
            w.flush()
            r.readLine() ?: error("Хост закрыл Bluetooth-соединение")
        }.onFailure {
            disconnect()
        }
    }

    fun disconnect() {
        runCatching { socket?.close() }
        socket = null
        reader = null
        writer = null
        connectedDeviceName = null
    }
}
