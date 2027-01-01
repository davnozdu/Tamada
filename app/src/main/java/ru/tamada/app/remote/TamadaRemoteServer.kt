package ru.tamada.app.remote

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.SocketTimeoutException

/**
 * Lightweight zero-dependency HTTP JSON server running on the Host phone (port 8765).
 * Works over home Wi-Fi, mobile Hotspot, or WireGuard/LAN IP, and advertises itself via
 * Android NsdManager (mDNS "_tamada._tcp.") so a second phone in Remote mode finds it automatically.
 */
class TamadaRemoteServer(
    private val context: Context,
    private val port: Int = DEFAULT_PORT
) {
    private var serverJob: Job? = null
    private var serverSocket: ServerSocket? = null
    private var nsdManager: NsdManager? = null
    private var registrationListener: NsdManager.RegistrationListener? = null

    /** @param pin what a remote has to send along: anyone on the same Wi-Fi can reach this port. */
    fun start(
        scope: CoroutineScope,
        pin: String,
        statusJsonProvider: () -> String,
        onCommand: suspend (JSONObject) -> String
    ): String {
        stop()
        val gate = PinGate(pin)
        val ip = getLocalIpv4Address() ?: "127.0.0.1"
        serverJob = scope.launch(Dispatchers.IO) {
            var listening: ServerSocket? = null
            try {
                val ss = ServerSocket(port)
                listening = ss
                ss.soTimeout = 1000
                serverSocket = ss
                registerNsd(port)
                Log.i(TAG, "TamadaRemoteServer listening on $ip:$port")

                while (isActive && !ss.isClosed) {
                    val client = try {
                        ss.accept()
                    } catch (_: SocketTimeoutException) {
                        continue
                    } catch (_: Exception) {
                        break
                    }
                    launch(Dispatchers.IO) {
                        // One broken or silent client must never take the Host app down.
                        try {
                            handleClient(client, gate, statusJsonProvider, onCommand)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            Log.w(TAG, "Client dropped: ${e.message}")
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Server error: ${e.message}")
            } finally {
                runCatching { listening?.close() }
            }
        }
        return "$ip:$port"
    }

    private suspend fun handleClient(
        socket: java.net.Socket,
        gate: PinGate,
        statusJsonProvider: () -> String,
        onCommand: suspend (JSONObject) -> String
    ) {
        socket.use { s ->
            s.soTimeout = 5000
            val input = BufferedInputStream(s.getInputStream())
            val requestLine = readHeaderLine(input) ?: return
            val parts = requestLine.split(" ")
            val method = parts.getOrElse(0) { "GET" }
            val path = parts.getOrElse(1) { "/" }.substringBefore("?")

            var contentLength = 0
            var sentPin: String? = null
            while (true) {
                val header = readHeaderLine(input) ?: break
                if (header.isEmpty()) break
                if (header.startsWith("Content-Length:", ignoreCase = true)) {
                    contentLength = header.substringAfter(":").trim().toIntOrNull() ?: 0
                }
                if (header.startsWith("$PIN_HEADER:", ignoreCase = true)) sentPin = header.substringAfter(":").trim()
            }

            // Content-Length counts BYTES: Cyrillic letters take two each, so the body is read as bytes.
            val body = ByteArray(contentLength.coerceIn(0, MAX_BODY_BYTES))
            var totalRead = 0
            while (totalRead < body.size) {
                val r = input.read(body, totalRead, body.size - totalRead)
                if (r < 0) break
                totalRead += r
            }
            val bodyStr = String(body, 0, totalRead, Charsets.UTF_8)

            val entry = gate.check(s.inetAddress?.hostAddress.orEmpty(), sentPin, System.currentTimeMillis())
            val responseJson = when {
                entry != PinGate.Entry.ALLOWED -> """{"ok":false}"""
                method == "GET" && path == "/status" -> statusJsonProvider()
                method == "POST" && path == "/command" -> {
                    val cmd = runCatching { JSONObject(bodyStr) }.getOrDefault(JSONObject())
                    onCommand(cmd)
                }
                else -> """{"ok":true,"service":"TamadaHost"}"""
            }

            val bytes = responseJson.toByteArray(Charsets.UTF_8)
            val http = "HTTP/1.1 ${entry.httpStatus}\r\n" +
                "Content-Type: application/json; charset=utf-8\r\n" +
                "Content-Length: ${bytes.size}\r\n" +
                "Connection: close\r\n\r\n"
            s.getOutputStream().write(http.toByteArray(Charsets.UTF_8))
            s.getOutputStream().write(bytes)
            s.getOutputStream().flush()
        }
    }

    /** Reads one CRLF-terminated header line; null at end of stream. */
    private fun readHeaderLine(input: InputStream): String? {
        val line = ByteArrayOutputStream()
        while (true) {
            val b = input.read()
            if (b < 0) return if (line.size() == 0) null else line.toString("UTF-8")
            if (b == '\n'.code) return line.toString("UTF-8").trimEnd('\r')
            if (line.size() >= MAX_HEADER_BYTES) throw java.io.IOException("Header line too long")
            line.write(b)
        }
    }

    private fun registerNsd(port: Int) {
        runCatching {
            val mgr = context.getSystemService(Context.NSD_SERVICE) as? NsdManager ?: return
            nsdManager = mgr
            val info = NsdServiceInfo().apply {
                serviceName = "TamadaHost"
                serviceType = SERVICE_TYPE
                setPort(port)
            }
            val listener = object : NsdManager.RegistrationListener {
                override fun onServiceRegistered(serviceInfo: NsdServiceInfo) {
                    Log.i(TAG, "mDNS registered: ${serviceInfo.serviceName}")
                }
                override fun onRegistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) = Unit
                override fun onServiceUnregistered(serviceInfo: NsdServiceInfo) = Unit
                override fun onUnregistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) = Unit
            }
            registrationListener = listener
            mgr.registerService(info, NsdManager.PROTOCOL_DNS_SD, listener)
        }
    }

    fun stop() {
        runCatching {
            registrationListener?.let { nsdManager?.unregisterService(it) }
        }
        registrationListener = null
        runCatching { serverSocket?.close() }
        serverSocket = null
        serverJob?.cancel()
        serverJob = null
    }

    companion object {
        private const val TAG = "TamadaRemoteServer"
        private const val MAX_BODY_BYTES = 32_768
        private const val MAX_HEADER_BYTES = 8_192
        const val DEFAULT_PORT = 8765
        const val PIN_HEADER = "X-Tamada-Pin"
        const val SERVICE_TYPE = "_tamada._tcp."

        /** Interfaces another phone in the room can reach: Wi-Fi, hotspot, Ethernet. Mobile data is not one. */
        private val LAN_INTERFACE_PREFIXES = listOf("wlan", "swlan", "ap", "softap", "eth")

        fun getLocalIpv4Address(): String? {
            return runCatching {
                val candidates = mutableListOf<Pair<String, String>>()
                for (nif in NetworkInterface.getNetworkInterfaces()) {
                    if (!nif.isUp || nif.isLoopback) continue
                    for (addr in nif.inetAddresses) {
                        if (addr is Inet4Address && !addr.isLoopbackAddress) {
                            addr.hostAddress?.let { candidates.add(nif.name to it) }
                        }
                    }
                }
                pickLanAddress(candidates)
            }.getOrNull()
        }

        /** [candidates] are (interface name, IPv4) pairs. Carriers also hand out 10.x, so the name decides first. */
        internal fun pickLanAddress(candidates: List<Pair<String, String>>): String? {
            val lan = candidates.firstOrNull { (name, _) ->
                LAN_INTERFACE_PREFIXES.any { name.startsWith(it, ignoreCase = true) }
            }
            return (lan ?: candidates.firstOrNull { it.second.startsWith("192.168.") } ?: candidates.firstOrNull())?.second
        }
    }
}
