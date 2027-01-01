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
import ru.tamada.app.domain.PartyLanguage
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.net.ServerSocket
import java.security.MessageDigest
import java.util.Random
import java.util.concurrent.CopyOnWriteArrayList
import java.util.zip.GZIPOutputStream
import kotlin.concurrent.thread

class SpeechFilesTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private val content = ByteArray(300_000).also { Random(1).nextBytes(it) }
    private val packed = ByteArrayOutputStream().also { out -> GZIPOutputStream(out).use { it.write(content) } }.toByteArray()
    private val requests = CopyOnWriteArrayList<String>()
    private val socket = ServerSocket(0)

    /** Bytes after which the server hangs up; null serves everything. */
    @Volatile
    private var breakAfter: Int? = null

    private fun file(name: String = "a.tzf", sha256: String = sha(packed), bytes: Long = content.size.toLong()) =
        SpeechFile(name, packed.size.toLong(), sha256, bytes)

    private val dir get() = File(tmp.root, "speech")
    private val files by lazy { SpeechFiles(dir, "http://127.0.0.1:${socket.localPort}") }

    @Before
    fun serve() {
        thread(isDaemon = true) {
            while (true) {
                val client = runCatching { socket.accept() }.getOrNull() ?: break
                client.use {
                    val head = generateSequence { it.getInputStream().line() }.takeWhile { l -> l.isNotEmpty() }.toList()
                    val range = head.firstOrNull { l -> l.startsWith("Range:", true) }?.substringAfter("bytes=")?.trim()
                    requests += head.first().split(' ')[1] + " " + (range ?: "all")
                    val from = range?.removeSuffix("-")?.toInt() ?: 0
                    val body = packed.copyOfRange(from, packed.size)
                    val status = if (range == null) "200 OK" else "206 Partial Content"
                    runCatching {
                        val out = it.getOutputStream()
                        out.write("HTTP/1.1 $status\r\nContent-Length: ${body.size}\r\nConnection: close\r\n\r\n".toByteArray())
                        out.write(body, 0, minOf(body.size, breakAfter ?: body.size))
                        out.flush()
                    }
                }
            }
        }
    }

    private fun InputStream.line(): String? {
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

    @Test
    fun downloadsUnpacksAndSkipsWhatIsThere() = runBlocking {
        val common = file("vad.onnx")
        val first = file("a.tzf")
        var last = 0L
        files.download(listOf(common, first)) { last = it }
        assertTrue(files.isReady(listOf(common, first)))
        assertEquals(packed.size * 2L, last)
        assertTrue(files.path(first).readBytes().contentEquals(content))

        files.download(listOf(common, file("b.tzf"))) { last = it }
        assertEquals(listOf("/vad.onnx.gz all", "/a.tzf.gz all", "/b.tzf.gz all"), requests.toList())
        assertEquals(packed.size * 2L, last)
        assertEquals(setOf("vad.onnx", "a.tzf", "b.tzf"), dir.list()!!.toSet())

        files.delete(first)
        assertFalse(files.isReady(listOf(first)))
    }

    @Test
    fun brokenConnectionIsContinuedNotRestarted() = runBlocking {
        breakAfter = 120_000
        assertTrue(runCatching { files.download(listOf(file())) {} }.isFailure)
        assertFalse(files.isReady(listOf(file())))
        breakAfter = null
        files.download(listOf(file())) {}
        assertEquals(listOf("/a.tzf.gz all", "/a.tzf.gz 120000-"), requests.toList())
        assertTrue(files.path(file()).readBytes().contentEquals(content))
    }

    @Test
    fun aFileWithAnotherContentIsNotAccepted() = runBlocking {
        assertTrue(runCatching { files.download(listOf(file(sha256 = "0".repeat(64)))) {} }.isFailure)
        assertTrue(runCatching { files.download(listOf(file(bytes = 5))) {} }.isFailure)
        assertFalse(files.isReady(listOf(file())))
        assertFalse(File(dir, "a.tzf").exists() || File(dir, "a.tzf.tmp").exists())
    }

    @Test
    fun everyLanguageOfThePartyHasAModel() {
        PartyLanguage.entries.forEach { lang -> assertTrue(lang in SpeechPack.of(lang.bcp47)!!.languages) }
        assertEquals(null, SpeechPack.of("fr-FR"))
    }
}
