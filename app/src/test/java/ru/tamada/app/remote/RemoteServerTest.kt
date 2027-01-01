package ru.tamada.app.remote

import android.content.ContextWrapper
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.URL
import java.util.concurrent.atomic.AtomicReference

/** An uncaught exception in a viewModelScope coroutine kills the whole Host app, so none may escape. */
class RemoteServerTest {
    private val uncaught = AtomicReference<Throwable?>(null)
    private val scope = CoroutineScope(
        SupervisorJob() + Dispatchers.IO + CoroutineExceptionHandler { _, e -> uncaught.set(e) }
    )
    // Picked on loopback: macOS lets a wildcard socket share a port with another program on 127.0.0.1, which then answers.
    private val port = ServerSocket(0, 1, InetAddress.getByName("127.0.0.1")).use { it.localPort }
    private val server = TamadaRemoteServer(object : ContextWrapper(null) {}, port)
    private val received = AtomicReference<JSONObject?>(null)

    @Before
    fun setUp() {
        server.start(scope, PIN, { """{"eventTitle":"Новый год"}""" }) { cmd ->
            received.set(cmd)
            if (cmd.optString("action") == "boom") error("handler failed")
            """{"ok":true,"message":"Объявили"}"""
        }
        waitUntilListening()
    }

    @After
    fun tearDown() {
        server.stop()
        scope.cancel()
    }

    private fun waitUntilListening() {
        repeat(50) {
            if (runCatching { Socket("127.0.0.1", port).close() }.isSuccess) return
            Thread.sleep(50)
        }
        error("server did not start")
    }

    private fun post(body: String, pin: String? = PIN): Pair<Int, String> {
        val c = (URL("http://127.0.0.1:$port/command").openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"; doOutput = true; connectTimeout = 2000; readTimeout = 3000
        }
        if (pin != null) c.setRequestProperty(TamadaRemoteServer.PIN_HEADER, pin)
        c.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
        val code = c.responseCode
        val text = (if (code < 400) c.inputStream else c.errorStream)?.bufferedReader()?.readText().orEmpty()
        return code to text
    }

    @Test
    fun strangersWithoutThePinAreNotObeyed() {
        assertEquals(401, post("""{"action":"toast"}""", pin = null).first)
        assertEquals(401, post("""{"action":"toast"}""", pin = "0000").first)
        assertNull(received.get())
        assertEquals(200, post("""{"action":"toast"}""").first)
        assertEquals("toast", received.get()?.optString("action"))
    }

    @Test
    fun cyrillicGuestNameIsAnsweredImmediately() {
        val started = System.currentTimeMillis()
        val (code, _) = post("""{"action":"guest_toast","guestName":"Виктор Александрович"}""")
        assertEquals(200, code)
        assertEquals("Виктор Александрович", received.get()?.getString("guestName"))
        assertTrue("answered too slowly", System.currentTimeMillis() - started < 2000)
        assertNull(uncaught.get())
    }

    @Test
    fun silentClientDoesNotCrashHost() {
        Socket("127.0.0.1", port).use { Thread.sleep(6000) }
        assertNull("uncaught: ${uncaught.get()}", uncaught.get())
        assertEquals(200, post("""{"action":"toast"}""").first)
    }

    @Test
    fun failingCommandDoesNotCrashHost() {
        runCatching { post("""{"action":"boom"}""") }
        Thread.sleep(300)
        assertNull("uncaught: ${uncaught.get()}", uncaught.get())
        assertEquals(200, post("""{"action":"toast"}""").first)
    }

    @Test
    fun webPagesAreNotGivenCrossOriginAccess() {
        val c = URL("http://127.0.0.1:$port/status").openConnection() as HttpURLConnection
        c.setRequestProperty(TamadaRemoteServer.PIN_HEADER, PIN)
        c.inputStream.close()
        assertFalse(c.headerFields.keys.any { it.equals("Access-Control-Allow-Origin", ignoreCase = true) })
    }

    private companion object {
        const val PIN = "4271"
    }
}
