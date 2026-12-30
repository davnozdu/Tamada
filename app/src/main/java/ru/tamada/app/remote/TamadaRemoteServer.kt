package ru.tamada.app.remote

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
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

    fun start(
        scope: CoroutineScope,
        statusJsonProvider: () -> String,
        onCommand: (JSONObject) -> String
    ): String {
        stop()
        val ip = getLocalIpv4Address() ?: "127.0.0.1"
        serverJob = scope.launch(Dispatchers.IO) {
            try {
                val ss = ServerSocket(port)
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
                        handleClient(client, statusJsonProvider, onCommand)
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG, "Server error: ${e.message}")
            }
        }
        return "$ip:$port"
    }

    private fun handleClient(
        socket: java.net.Socket,
        statusJsonProvider: () -> String,
        onCommand: (JSONObject) -> String
    ) {
        socket.use { s ->
            s.soTimeout = 5000
            val reader = BufferedReader(InputStreamReader(s.getInputStream(), Charsets.UTF_8))
            val requestLine = reader.readLine() ?: return
            val parts = requestLine.split(" ")
            val method = parts.getOrElse(0) { "GET" }
            val path = parts.getOrElse(1) { "/" }.substringBefore("?")

            var contentLength = 0
            while (true) {
                val header = reader.readLine() ?: break
                if (header.isEmpty()) break
                if (header.startsWith("Content-Length:", ignoreCase = true)) {
                    contentLength = header.substringAfter(":").trim().toIntOrNull() ?: 0
                }
            }

            val bodyStr = if (contentLength > 0) {
                val buf = CharArray(contentLength.coerceAtMost(32_768))
                var totalRead = 0
                while (totalRead < buf.size) {
                    val r = reader.read(buf, totalRead, buf.size - totalRead)
                    if (r <= 0) break
                    totalRead += r
                }
                String(buf, 0, totalRead)
            } else ""

            val responseJson = when {
                method == "GET" && path == "/status" -> statusJsonProvider()
                method == "POST" && path == "/command" -> {
                    val cmd = runCatching { JSONObject(bodyStr) }.getOrDefault(JSONObject())
                    onCommand(cmd)
                }
                else -> """{"ok":true,"service":"TamadaHost"}"""
            }

            val bytes = responseJson.toByteArray(Charsets.UTF_8)
            val http = "HTTP/1.1 200 OK\r\n" +
                "Content-Type: application/json; charset=utf-8\r\n" +
                "Access-Control-Allow-Origin: *\r\n" +
                "Content-Length: ${bytes.size}\r\n" +
                "Connection: close\r\n\r\n"
            s.getOutputStream().write(http.toByteArray(Charsets.UTF_8))
            s.getOutputStream().write(bytes)
            s.getOutputStream().flush()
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
        const val DEFAULT_PORT = 8765
        const val SERVICE_TYPE = "_tamada._tcp."

        fun getLocalIpv4Address(): String? {
            return runCatching {
                val interfaces = NetworkInterface.getNetworkInterfaces()
                var fallback: String? = null
                while (interfaces.hasMoreElements()) {
                    val nif = interfaces.nextElement()
                    if (!nif.isUp || nif.isLoopback) continue
                    val addrs = nif.inetAddresses
                    while (addrs.hasMoreElements()) {
                        val addr = addrs.nextElement()
                        if (addr is Inet4Address && !addr.isLoopbackAddress) {
                            val ip = addr.hostAddress ?: continue
                            // Prefer Wi-Fi / Hotspot LAN ranges
                            if (ip.startsWith("192.168.") || ip.startsWith("10.")) return ip
                            if (fallback == null) fallback = ip
                        }
                    }
                }
                fallback
            }.getOrNull()
        }
    }
}
