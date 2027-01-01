package ru.tamada.app.ipc

/**
 * Decides which speech engine says what and when. Lines for one engine are handed over together, so it prepares the
 * next while the last one sounds; the other engine waits until it is silent. What Skaz cannot say goes to the phone's voice.
 *
 * @param send hands one utterance to its engine; false when the engine is not there
 * @param isCall somebody is on the phone: the host keeps silent and forgets what has become old meanwhile
 */
internal class SpeechQueue(
    private val send: (Utterance) -> Boolean,
    private val stopEngine: (Engine) -> Unit,
    private val isCall: () -> Boolean,
    private val onSpeaking: (Boolean) -> Unit,
    private val now: () -> Long
) {
    enum class Engine { SKAZ, PHONE }

    /** @param sfxId a sound instead of words: the engine only keeps the pause for it */
    data class Utterance(
        val id: String,
        val engine: Engine,
        val text: String,
        val languageTag: String,
        val personaId: String,
        val sfxId: String? = null,
        val pauseMs: Long = 0L
    )

    private class Waiting(val said: Utterance, val sinceMs: Long)

    private val waiting = ArrayDeque<Waiting>()
    private val sent = ArrayDeque<Waiting>()
    private val broken = mutableSetOf<String>()
    private var progressAtMs = 0L
    private var isSpeaking = false

    @Synchronized
    fun say(line: List<Utterance>) {
        val at = now()
        waiting += line.map { Waiting(it, at) }
        pump()
    }

    /** @return true while something waits for the end of a call, so the caller should ask again soon. */
    @Synchronized
    fun retry(): Boolean {
        if (isCall()) waiting.removeAll { now() - it.sinceMs > OLD_MS }
        pump()
        return waiting.isNotEmpty() && isCall()
    }

    @Synchronized
    fun started(engine: Engine, id: String) {
        val at = placeOf(engine, id) ?: return
        // Ends that were never reported.
        repeat(at) { sent.removeFirst() }
        progressAtMs = now()
        if (id in broken) passOn() else setSpeaking(true)
    }

    @Synchronized
    fun finished(engine: Engine, id: String) {
        val at = placeOf(engine, id) ?: return
        repeat(at + 1) { broken -= sent.removeFirst().said.id }
        progressAtMs = now()
        if (sent.firstOrNull()?.said?.id in broken) passOn() else pump()
    }

    @Synchronized
    fun failed(engine: Engine, id: String) {
        val at = placeOf(engine, id) ?: return
        broken += id
        // An engine prepares ahead: what is being heard now must be heard to its end.
        if (at == 0) passOn()
    }

    @Synchronized
    fun clear() {
        waiting.clear()
        sent.clear()
        broken.clear()
        setSpeaking(false)
    }

    private fun placeOf(engine: Engine, id: String): Int? =
        sent.indexOfFirst { it.said.id == id && it.said.engine == engine }.takeIf { it >= 0 }

    /** The first utterance has failed: the phone's voice says it and all that was to follow it. */
    private fun passOn() {
        val engine = sent.first().said.engine
        broken.clear()
        if (engine == Engine.PHONE) {
            // There is nobody else to say it.
            sent.removeFirst()
        } else {
            val rest = sent.toList()
            sent.clear()
            stopEngine(engine)
            waiting.addAll(0, if (isCall()) rest else rest.map { it.byPhone() })
        }
        progressAtMs = now()
        pump()
    }

    private fun Waiting.byPhone() = Waiting(said.copy(engine = Engine.PHONE), sinceMs)

    private fun pump() {
        while (!isCall()) {
            val next = waiting.firstOrNull() ?: break
            if (sent.isNotEmpty() && sent.last().said.engine != next.said.engine) {
                if (now() - progressAtMs < SILENT_ENGINE_MS) break
                sent.clear()
            }
            waiting.removeFirst()
            when {
                send(next.said) -> {
                    if (sent.isEmpty()) progressAtMs = now()
                    sent += next
                }
                next.said.engine == Engine.SKAZ -> {
                    waiting.addFirst(next)
                    for (i in waiting.indices) if (waiting[i].said.engine == Engine.SKAZ) waiting[i] = waiting[i].byPhone()
                }
            }
        }
        if (sent.isEmpty() && waiting.isEmpty()) setSpeaking(false)
    }

    private fun setSpeaking(speaking: Boolean) {
        if (isSpeaking == speaking) return
        isSpeaking = speaking
        onSpeaking(speaking)
    }

    private companion object {
        /** An engine that says nothing for so long has died without a word. */
        const val SILENT_ENGINE_MS = 120_000L
        const val OLD_MS = 10_000L
    }
}
