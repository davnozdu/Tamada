package ru.tamada.app.ipc

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.tamada.app.ipc.SpeechQueue.Engine.PHONE
import ru.tamada.app.ipc.SpeechQueue.Engine.SKAZ
import ru.tamada.app.ipc.SpeechQueue.Utterance

class SpeechQueueTest {
    private val sent = mutableListOf<String>()
    private val speaking = mutableListOf<Boolean>()
    private var isSkazThere = true
    private var isCall = false
    private var clock = 0L

    private val queue = SpeechQueue(
        send = {
            if (it.engine == SKAZ && !isSkazThere) return@SpeechQueue false
            sent += "${it.engine}:${it.id}"
            true
        },
        stopEngine = { sent += "stop $it" },
        isCall = { isCall },
        onSpeaking = { speaking += it },
        now = { clock }
    )

    private fun line(vararg parts: Pair<SpeechQueue.Engine, String>) =
        parts.map { (engine, id) -> Utterance(id, engine, "text $id", "ru-RU", "tamada") }

    private fun hear(engine: SpeechQueue.Engine, id: String) {
        queue.started(engine, id)
        queue.finished(engine, id)
    }

    @Test
    fun `parts for one engine are handed over at once and another engine waits for silence`() {
        queue.say(line(SKAZ to "a", SKAZ to "b", PHONE to "c", SKAZ to "d"))
        assertEquals(listOf("SKAZ:a", "SKAZ:b"), sent)
        hear(SKAZ, "a")
        assertEquals(2, sent.size)
        hear(SKAZ, "b")
        assertEquals("PHONE:c", sent.last())
        hear(PHONE, "c")
        assertEquals("SKAZ:d", sent.last())
        hear(SKAZ, "d")
        assertEquals(listOf(true, false), speaking)
    }

    @Test
    fun `a missing Skaz gives the line to the voice of the phone`() {
        isSkazThere = false
        queue.say(line(SKAZ to "a", SKAZ to "b"))
        assertEquals(listOf("PHONE:a", "PHONE:b"), sent)
    }

    @Test
    fun `when Skaz fails the phone says that part and the rest in their order`() {
        queue.say(line(SKAZ to "a", SKAZ to "b", SKAZ to "c"))
        hear(SKAZ, "a")
        queue.failed(SKAZ, "b")
        assertEquals(listOf("SKAZ:a", "SKAZ:b", "SKAZ:c", "stop SKAZ", "PHONE:b", "PHONE:c"), sent)
        // A late word of the stopped engine is not taken for the phone's.
        queue.finished(SKAZ, "b")
        queue.started(PHONE, "b")
        assertEquals(listOf(true), speaking)
    }

    @Test
    fun `a part that fails while it is prepared does not cut what is being heard`() {
        queue.say(line(SKAZ to "a", SKAZ to "b"))
        queue.started(SKAZ, "a")
        queue.failed(SKAZ, "b")
        assertFalse("stop SKAZ" in sent)
        queue.finished(SKAZ, "a")
        assertEquals(listOf("stop SKAZ", "PHONE:b"), sent.takeLast(2))
    }

    @Test
    fun `what the phone cannot say is skipped and the host is not stuck`() {
        queue.say(line(PHONE to "a", PHONE to "b"))
        queue.failed(PHONE, "a")
        hear(PHONE, "b")
        assertEquals(listOf(true, false), speaking)
    }

    @Test
    fun `during a call the host waits and forgets what has become old`() {
        isCall = true
        queue.say(line(SKAZ to "a"))
        assertEquals(emptyList<String>(), sent)
        clock = 5_000
        assertTrue(queue.retry())
        queue.say(line(SKAZ to "b"))
        clock = 12_000
        queue.retry()
        isCall = false
        assertFalse(queue.retry())
        assertEquals(listOf("SKAZ:b"), sent)
    }

    @Test
    fun `a line broken off by a call goes on in the same voice`() {
        queue.say(line(SKAZ to "a", SKAZ to "b"))
        queue.started(SKAZ, "a")
        isCall = true
        queue.failed(SKAZ, "a")
        isCall = false
        queue.retry()
        assertEquals(listOf("SKAZ:a", "SKAZ:b", "stop SKAZ", "SKAZ:a", "SKAZ:b"), sent)
    }

    @Test
    fun `an engine that died without a word does not hold the other one for good`() {
        queue.say(line(SKAZ to "a", PHONE to "b"))
        queue.started(SKAZ, "a")
        clock = 130_000
        queue.say(line(PHONE to "c"))
        assertEquals(listOf("SKAZ:a", "PHONE:b", "PHONE:c"), sent)
    }

    @Test
    fun `after a stop nothing of the old line comes back`() {
        queue.say(line(SKAZ to "a", PHONE to "b"))
        queue.started(SKAZ, "a")
        queue.clear()
        queue.finished(SKAZ, "a")
        assertEquals(listOf("SKAZ:a"), sent)
        assertEquals(listOf(true, false), speaking)
    }
}
