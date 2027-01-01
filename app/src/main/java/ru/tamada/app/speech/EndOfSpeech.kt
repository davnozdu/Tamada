package ru.tamada.app.speech

/**
 * Decides when a person has finished, from the words heard so far.
 * @param sentenceMs the pause after a sentence the recognizer itself took for finished
 * @param stillMs the pause when it expects the speaker to go on
 * @param longestMs the limit from the first word: in a noisy room words may never stop coming
 */
internal class EndOfSpeech(private val sentenceMs: Int, private val stillMs: Int, private val longestMs: Int) {
    enum class Verdict { LISTENING, FINISHED, NOBODY_SPOKE }

    private var heard = ""
    private var changedAtMs = 0
    private var firstWordAtMs: Int? = null

    fun onHeard(nowMs: Int, text: String, isSettled: Boolean): Verdict {
        if (text != heard) {
            heard = text
            changedAtMs = nowMs
        }
        if (text.isEmpty()) return if (nowMs >= NOBODY_MS) Verdict.NOBODY_SPOKE else Verdict.LISTENING
        val first = firstWordAtMs ?: nowMs.also { firstWordAtMs = it }
        val pause = nowMs - changedAtMs
        val isOver = pause >= (if (isSettled) sentenceMs else stillMs) || nowMs - first >= longestMs
        return if (isOver) Verdict.FINISHED else Verdict.LISTENING
    }

    companion object {
        const val NOBODY_MS = 8_000

        fun ofAnswer() = EndOfSpeech(sentenceMs = 500, stillMs = 2_000, longestMs = 10_000)

        /** A story: people stop to think in the middle of it. */
        fun ofStory() = EndOfSpeech(sentenceMs = 3_000, stillMs = 4_000, longestMs = 90_000)
    }
}
