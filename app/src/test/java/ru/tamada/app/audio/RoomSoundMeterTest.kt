package ru.tamada.app.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RoomSoundMeterTest {
    private val meter = RoomSoundMeter()
    private fun feed(seconds: Int, level: (Int) -> Float): List<LocalAudioMetrics> =
        (0 until seconds * 10).mapNotNull { meter.onChunk(level(it)) }

    /** Words with short gaps: [voice] most of the time, [noise] every sixth and seventh chunk. */
    private fun talk(voice: Float, noise: Float) = { i: Int -> if (i % 7 >= 5) noise else voice + (i % 3) }

    @Test
    fun ordinaryTalkIsNotSilence() {
        // ~60 dB of sound at the microphone, a quiet flat.
        feed(5) { -66f }
        val report = feed(30, talk(voice = -52f, noise = -66f))
        assertEquals(0, report.maxOf { it.silenceSeconds })
        assertEquals("Живой разговор", report.last().atmosphereLabel)
    }

    @Test
    fun steadyNoiseWithoutTalkIsSilence() {
        // A fridge or an extractor fan: louder than talk in a quiet room, but nobody speaks.
        val report = feed(40) { -54f + (it % 2) }
        assertTrue("silence ${report.last().silenceSeconds}", report.last().silenceSeconds >= 30)
    }

    @Test
    fun loudCompanyWithoutGapsIsNotSilence() {
        val report = feed(60) { -36f + (it % 4) }
        assertEquals(0, report.maxOf { it.silenceSeconds })
    }

    @Test
    fun singleClinkDoesNotBreakThePause() {
        feed(5, talk(-52f, -66f))
        val report = feed(20) { if (it % 50 == 0) -30f else -66f }
        assertTrue("silence ${report.last().silenceSeconds}", report.last().silenceSeconds >= 15)
    }

    @Test
    fun hostLineRestartsTheSilence() {
        feed(20) { -66f }
        meter.restartSilence()
        assertEquals(1, feed(1) { -66f }.last().silenceSeconds)
    }
}
