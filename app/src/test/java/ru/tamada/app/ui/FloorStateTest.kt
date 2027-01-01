package ru.tamada.app.ui

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FloorStateTest {
    private val t0 = 1_000_000L

    @Test
    fun guestWhoHasNotStartedYetIsNotThanked() {
        val floor = FloorState.GuestSpeaking("Ольга", startedAtMs = t0)
        // Silent since the floor was given: still getting up with a glass.
        assertFalse(floor.soundsFinished(t0 + 12_000, silenceSeconds = 11))
        // Spoke until the 20th second, then 6 seconds of silence.
        assertTrue(floor.soundsFinished(t0 + 26_000, silenceSeconds = 6))
        assertFalse(floor.soundsFinished(t0 + 24_000, silenceSeconds = 4))
    }

    @Test
    fun unansweredQuestionsExpire() {
        assertFalse(FloorState.ConfirmingGuest("Иван", askedAtMs = t0).hasExpired(t0 + 30_000))
        assertTrue(FloorState.ConfirmingGuest("Иван", askedAtMs = t0).hasExpired(t0 + 46_000))
        assertTrue(FloorState.AskingOpenFloor(askedAtMs = t0).hasExpired(t0 + 91_000))
        assertFalse(FloorState.GuestSpeaking("Иван", startedAtMs = t0).hasExpired(t0 + 5 * 60_000))
        assertTrue(FloorState.GuestSpeaking("Иван", startedAtMs = t0).hasExpired(t0 + 11 * 60_000))
        assertFalse(FloorState.Idle.hasExpired(Long.MAX_VALUE))
    }
}
