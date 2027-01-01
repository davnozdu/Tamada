package ru.tamada.app.remote

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL

class PinRefusedException(message: String) : java.io.IOException(message)

data class RemoteHostStatus(
    val eventTitle: String = "",
    val isLive: Boolean = false,
    val elapsedMinutes: Int = 0,
    val phaseTitle: String = "",
    val cameraSummary: String = "",
    val isMusicPlaying: Boolean = false,
    val guests: List<String> = emptyList()
)

/**
 * Client running on the second phone ("Пульт управления").
 * Discovers Tamada Host automatically over Wi-Fi / Hotspot via mDNS (_tamada._tcp.)
 * or connects directly to any manually entered host IP:port (Wi-Fi, Hotspot, WireGuard, etc.).
 */
class TamadaRemoteClient(private val context: Context) {

    private var nsdManager: NsdManager? = null
    private var discoveryListener: NsdManager.DiscoveryListener? = null

    fun startDiscovery(onHostFound: (address: String) -> Unit) {
        stopDiscovery()
        runCatching {
            val mgr = context.getSystemService(Context.NSD_SERVICE) as? NsdManager ?: return
            nsdManager = mgr
            val listener = object : NsdManager.DiscoveryListener {
                override fun onDiscoveryStarted(regType: String) = Unit
                override fun onServiceFound(service: NsdServiceInfo) {
                    if (service.serviceType.contains("_tamada")) {
                        @Suppress("DEPRECATION")
                        mgr.resolveService(service, object : NsdManager.ResolveListener {
                            override fun onResolveFailed(serviceInfo: NsdServiceInfo, errorCode: Int) = Unit
                            override fun onServiceResolved(serviceInfo: NsdServiceInfo) {
                                @Suppress("DEPRECATION")
                                val host = serviceInfo.host?.hostAddress ?: return
                                onHostFound(formatHostPort(host, serviceInfo.port))
                            }
                        })
                    }
                }
                override fun onServiceLost(service: NsdServiceInfo) = Unit
                override fun onDiscoveryStopped(serviceType: String) = Unit
                override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) = Unit
                override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) = Unit
            }
            discoveryListener = listener
            mgr.discoverServices(TamadaRemoteServer.SERVICE_TYPE, NsdManager.PROTOCOL_DNS_SD, listener)
        }
    }

    fun stopDiscovery() {
        runCatching { discoveryListener?.let { nsdManager?.stopServiceDiscovery(it) } }
        discoveryListener = null
    }

    suspend fun fetchStatus(hostAddress: String, pin: String): Result<RemoteHostStatus> = withContext(Dispatchers.IO) {
        val base = normalizeBase(hostAddress)
        if (base.isEmpty()) return@withContext Result.failure(IllegalArgumentException("Укажите адрес главного телефона"))
        var conn: HttpURLConnection? = null
        try {
            conn = (URL("$base/status").openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 4_000
                readTimeout = 5_000
                setRequestProperty(TamadaRemoteServer.PIN_HEADER, pin)
            }
            conn.requireEntry()
            val raw = BufferedReader(InputStreamReader(conn.inputStream, Charsets.UTF_8)).use { it.readText() }
            val json = JSONObject(raw)
            val guestsArr = json.optJSONArray("guests")
            val guests = buildList {
                if (guestsArr != null) {
                    for (i in 0 until guestsArr.length()) add(guestsArr.getString(i))
                }
            }
            Result.success(
                RemoteHostStatus(
                    eventTitle = json.optString("eventTitle", "Тамада"),
                    isLive = json.optBoolean("isLive", false),
                    elapsedMinutes = json.optInt("elapsedMinutes", 0),
                    phaseTitle = json.optString("phaseTitle", ""),
                    cameraSummary = json.optString("cameraSummary", ""),
                    isMusicPlaying = json.optBoolean("isMusicPlaying", false),
                    guests = guests
                )
            )
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            conn?.disconnect()
        }
    }

    private fun HttpURLConnection.requireEntry() {
        when (responseCode) {
            401 -> throw PinRefusedException("введите PIN с главного телефона: вкладка «Эфир», раздел «Пульт»")
            429 -> throw PinRefusedException("слишком много неверных PIN, подождите минуту")
        }
    }

    suspend fun sendCommand(
        hostAddress: String,
        pin: String,
        action: String,
        guestName: String? = null,
        value: String? = null
    ): Result<String> = withContext(Dispatchers.IO) {
        val base = normalizeBase(hostAddress)
        if (base.isEmpty()) return@withContext Result.failure(IllegalArgumentException("Укажите адрес главного телефона"))
        var conn: HttpURLConnection? = null
        try {
            val payload = JSONObject().apply {
                put("action", action)
                if (guestName != null) put("guestName", guestName)
                if (value != null) put("value", value)
            }.toString()

            conn = (URL("$base/command").openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                doOutput = true
                connectTimeout = 4_000
                readTimeout = 5_000
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
                setRequestProperty(TamadaRemoteServer.PIN_HEADER, pin)
            }
            OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use {
                it.write(payload)
                it.flush()
            }
            conn.requireEntry()
            val raw = BufferedReader(InputStreamReader(conn.inputStream, Charsets.UTF_8)).use { it.readText() }
            val msg = runCatching { JSONObject(raw).optString("message", "OK") }.getOrDefault("OK")
            Result.success(msg)
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            conn?.disconnect()
        }
    }

    companion object {
        /** IPv6 literals need brackets in a URL; the scope id ("%wlan0") is not part of it. */
        internal fun formatHostPort(host: String, port: Int): String {
            val bare = host.substringBefore('%')
            return if (bare.contains(':')) "[$bare]:$port" else "$bare:$port"
        }

        internal fun normalizeBase(input: String): String {
            val trimmed = input.trim().trimEnd('/')
            if (trimmed.isEmpty()) return ""
            val withScheme = if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) {
                trimmed
            } else {
                "http://$trimmed"
            }
            // Look for the port after the closing bracket so "[fe80::1]" still gets the default one.
            val hasPort = withScheme.substringAfter("://").substringAfterLast(']').contains(":")
            return if (hasPort) withScheme else "$withScheme:${TamadaRemoteServer.DEFAULT_PORT}"
        }
    }
}
