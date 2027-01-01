package ru.tamada.app.speech

import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.net.ServerSocket
import java.security.MessageDigest
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.concurrent.thread

class SpeechModelTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private val content = ByteArray(300_000) { (it * 31 % 251).toByte() }
    private val ranges = CopyOnWriteArrayList<String>()
    private val socket = ServerSocket(0)

    /** Bytes after which the server hangs up; null serves everything. */
    @Volatile
    private var breakAfter: Int? = null

    @Before
    fun serve() {
        thread(isDaemon = true) {
            while (true) {
                val client = runCatching { socket.accept() }.getOrNull() ?: break
                client.use {
                    val headers = generateSequence { it.getInputStream().bufferedReaderLine() }.takeWhile { l -> l.isNotEmpty() }.toList()
                    val range = headers.firstOrNull { l -> l.startsWith("Range:", true) }?.substringAfter("bytes=")?.trim()
                    ranges += range ?: "all"
                    val from = range?.removeSuffix("-")?.toInt() ?: 0
                    val body = content.copyOfRange(from, content.size)
                    val status = if (range == null) "200 OK" else "206 Partial Content"
                    val out = it.getOutputStream()
                    runCatching {
                        out.write("HTTP/1.1 $status\r\nContent-Length: ${body.size}\r\nConnection: close\r\n\r\n".toByteArray())
                        out.write(body, 0, minOf(body.size, breakAfter ?: body.size))
                        out.flush()
                    }
                }
            }
        }
    }

    private fun java.io.InputStream.bufferedReaderLine(): String? {
        val line = StringBuilder()
        while (true) {
            val b = read()
            if (b < 0) return null
            if (b == '\n'.code) return line.toString().trimEnd('\r')
            line.append(b.toChar())
        }
    }

    @After
    fun tearDown() = socket.close()

    private fun sha(bytes: ByteArray) =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    private fun model(sha256: String = sha(content)) = SpeechModel(
        File(tmp.root, "model"),
        listOf(SpeechModel.Part("a.onnx", "http://127.0.0.1:${socket.localPort}/a", content.size.toLong(), sha256))
    )

    @Test
    fun downloadsChecksAndReportsProgress() = runBlocking {
        val model = model()
        var last = 0L
        model.download { last = it }
        assertTrue(model.isReady())
        assertEquals(model.totalBytes, last)
        assertTrue(model.encoder.readBytes().contentEquals(content))
        model.download { error("nothing is left to download") }
    }

    @Test
    fun brokenConnectionIsContinuedNotRestarted() = runBlocking {
        val model = model()
        breakAfter = 120_000
        assertTrue(runCatching { model.download {} }.isFailure)
        assertFalse(model.isReady())
        breakAfter = null
        model.download {}
        assertTrue(model.isReady())
        assertEquals(listOf("all", "120000-"), ranges.toList())
        assertTrue(model.encoder.readBytes().contentEquals(content))
    }

    @Test
    fun aFileWithAnotherContentIsNotAccepted() = runBlocking {
        val model = model(sha256 = "0".repeat(64))
        assertTrue(runCatching { model.download {} }.isFailure)
        assertFalse(model.isReady())
        assertEquals(emptyList<String>(), File(tmp.root, "model").list()!!.toList())
    }
}
