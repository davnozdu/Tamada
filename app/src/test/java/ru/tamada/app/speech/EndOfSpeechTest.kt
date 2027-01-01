package ru.tamada.app.speech

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.tamada.app.speech.EndOfSpeech.Verdict

class EndOfSpeechTest {
    private val windowsPerSecond = EndOfSpeech.RATE / EndOfSpeech.WINDOW.toFloat()

    /** Feeds (probability, seconds) pieces; returns the verdict and the second it came at. */
    private fun run(end: EndOfSpeech, vararg pieces: Pair<Float, Float>): Pair<Verdict, Float> {
        var n = 0
        pieces.forEach { (probability, seconds) ->
            repeat((seconds * windowsPerSecond).toInt()) {
                n++
                val verdict = end.onWindow(probability)
                if (verdict != Verdict.LISTENING) return verdict to n / windowsPerSecond
            }
        }
        return Verdict.LISTENING to n / windowsPerSecond
    }

    @Test
    fun finishesAfterThePauseAndKeepsTheBeginningOfTheWord() {
        val end = EndOfSpeech(pauseMs = 900, longestMs = 8_000)
        val (verdict, at) = run(end, 0.05f to 2f, 0.9f to 0.6f, 0.1f to 3f)
        assertEquals(Verdict.FINISHED, verdict)
        assertEquals(3.5f, at, 0.15f)
        assertEquals(1.7f, end.speechStart!! / 16_000f, 0.1f)
    }

    @Test
    fun aBreathBetweenWordsIsNotTheEnd() {
        val (_, at) = run(EndOfSpeech(900, 8_000), 0.9f to 0.5f, 0.1f to 0.6f, 0.9f to 0.5f, 0.1f to 3f)
        assertEquals(2.5f, at, 0.15f)
    }

    @Test
    fun aClinkIsNotSpeechAndSilenceIsGivenUpOn() {
        val end = EndOfSpeech(900, 8_000)
        val (verdict, at) = run(end, 0.1f to 1f, 0.9f to 0.065f, 0.1f to 20f)
        assertEquals(Verdict.NOBODY_SPOKE, verdict)
        assertEquals(8f, at, 0.1f)
        assertNull(end.speechStart)
    }

    @Test
    fun voicesInTheRoomCannotKeepItListeningForever() {
        val (verdict, at) = run(EndOfSpeech(900, 8_000), 0.9f to 60f)
        assertEquals(Verdict.FINISHED, verdict)
        assertTrue(at in 7.5f..8.5f)
    }
}
