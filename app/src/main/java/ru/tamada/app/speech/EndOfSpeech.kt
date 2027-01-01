package ru.tamada.app.speech

/** Decides from the "is this speech" probability of each [WINDOW] of sound when a person has finished. */
internal class EndOfSpeech(private val pauseMs: Int, private val longestMs: Int) {
    enum class Verdict { LISTENING, FINISHED, NOBODY_SPOKE }

    private var windows = 0
    private var voiced = 0
    private var silentInRow = 0

    /** Index of the first sample worth recognizing; null until somebody speaks. */
    var speechStart: Int? = null
        private set

    fun onWindow(speechProbability: Float): Verdict {
        windows++
        if (speechStart == null) {
            voiced = if (speechProbability >= SPEECH) voiced + 1 else 0
            // One loud clink of a glass is not an answer.
            if (voiced >= WINDOWS_TO_START) {
                speechStart = ((windows - voiced) * WINDOW - LEAD_IN).coerceAtLeast(0)
            } else if (ms(windows) >= NOBODY_MS) {
                return Verdict.NOBODY_SPOKE
            }
            return Verdict.LISTENING
        }
        silentInRow = if (speechProbability < SILENCE) silentInRow + 1 else 0
        val spokenMs = ms(windows) - speechStart!! * 1000 / RATE
        return if (ms(silentInRow) >= pauseMs || spokenMs >= longestMs) Verdict.FINISHED else Verdict.LISTENING
    }

    private fun ms(windows: Int) = windows * WINDOW * 1000 / RATE

    companion object {
        const val RATE = 16_000
        const val WINDOW = 512
        const val NOBODY_MS = 8_000
        private const val SPEECH = 0.5f
        private const val SILENCE = 0.35f
        private const val WINDOWS_TO_START = 3
        /** The quiet beginning of a word comes before the detector is sure. */
        private const val LEAD_IN = RATE * 3 / 10
    }
}
