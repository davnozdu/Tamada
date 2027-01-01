package ru.tamada.app.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AudioRulesTest {
    private fun BargeInDetector.feed(db: Float, chunks: Int) = (1..chunks).any { onChunk(db) }

    @Test
    fun loudHostDoesNotInterruptItself() {
        assertFalse(BargeInDetector().feed(-12f, 200))
    }

    @Test
    fun guestTalkingOverTheHostIsHeard() {
        val d = BargeInDetector()
        assertFalse(d.feed(-25f, 20))
        assertFalse("a single clap is not speech", d.onChunk(-5f))
        assertFalse(d.feed(-25f, 5))
        assertTrue(d.feed(-10f, 3))
    }

    @Test
    fun everyLineIsCalibratedAnew() {
        val d = BargeInDetector()
        d.feed(-8f, 20)
        d.reset()
        assertFalse(d.feed(-30f, 20))
        assertTrue(d.feed(-12f, 3))
    }

    @Test
    fun musicReturnsToItsOwnVolume() {
        assertEquals(0.22f, MusicVolume.effective(0.22f, hostSpeaking = false, guestHasFloor = false), 0f)
        assertEquals(0.14f, MusicVolume.effective(0.7f, hostSpeaking = true, guestHasFloor = false), 0f)
        assertEquals(0.10f, MusicVolume.effective(0.7f, hostSpeaking = false, guestHasFloor = true), 0f)
        assertEquals(0.05f, MusicVolume.effective(0.05f, hostSpeaking = true, guestHasFloor = false), 0f)
    }

    @Test
    fun raisedVoiceOverAQuietHostIsHeard() {
        // The host plays through a far speaker: −45 dBFS at the phone. A guest at about 80 dB of sound is −32.
        val d = BargeInDetector()
        assertFalse(d.feed(-45f, 30))
        assertFalse("ordinary talk does not stop the host", d.feed(-48f, 30))
        assertTrue(d.feed(-32f, 3))
    }

    @Test
    fun hostGetsLouderWithTheRoom() {
        assertEquals(0.45f, MusicVolume.phoneShareFor(-70f), 0.001f)
        assertEquals(0.665f, MusicVolume.phoneShareFor(-45f), 0.001f)
        assertEquals(0.88f, MusicVolume.phoneShareFor(-20f), 0.001f)
    }
}
