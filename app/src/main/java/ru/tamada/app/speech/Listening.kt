package ru.tamada.app.speech

/**
 * What kind of speech is expected.
 * @param isStory with pauses for thought, instead of a short answer
 * @param seconds listen exactly so long: a game against the clock
 * @param words that are likely to be said, so that the recognizer prefers them to anything that sounds alike
 * @param progress what the screen says about the words heard so far
 */
data class Listening(
    val isStory: Boolean = false,
    val seconds: Int? = null,
    val words: List<String> = emptyList(),
    val progress: ((heard: String) -> String)? = null
) {
    internal fun end() = when {
        seconds != null -> EndOfSpeech.ofCountdown(seconds)
        isStory -> EndOfSpeech.ofStory()
        else -> EndOfSpeech.ofAnswer()
    }
}
