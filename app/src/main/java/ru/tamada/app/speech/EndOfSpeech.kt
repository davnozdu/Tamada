package ru.tamada.app.speech

/**
 * Decides when a person has finished, from the words heard so far.
 * @param sentenceMs the pause after a sentence the recognizer itself took for finished
 * @param stillMs the pause when it expects the speaker to go on
 * @param longestMs the limit from the first word: in a noisy room words may never stop coming
 * @param exactMs listen exactly so long, whatever the pauses
 */
internal class EndOfSpeech private constructor(
    private val sentenceMs: Int = 0,
    private val stillMs: Int = 0,
    private val longestMs: Int = 0,
    private val exactMs: Int? = null
) {
    enum class Verdict { LISTENING, FINISHED, NOBODY_SPOKE }

    private var heard = ""
    private var changedAtMs = 0
    private var firstWordAtMs: Int? = null

    fun onHeard(nowMs: Int, text: String, isSettled: Boolean): Verdict {
        if (exactMs != null) return when {
            nowMs < exactMs -> Verdict.LISTENING
            text.isEmpty() -> Verdict.NOBODY_SPOKE
            else -> Verdict.FINISHED
        }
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

        fun ofCountdown(seconds: Int) = EndOfSpeech(exactMs = seconds * 1_000)
    }
}
