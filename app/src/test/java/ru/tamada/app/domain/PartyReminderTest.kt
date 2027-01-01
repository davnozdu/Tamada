package ru.tamada.app.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

class PartyReminderTest {
    private fun time(day: Int, h: Int, m: Int) = Calendar.getInstance().apply {
        clear(); set(2026, Calendar.DECEMBER, day, h, m)
    }.timeInMillis

    private fun chimes(now: Long) = PartyReminder.atClock(23, 55, "Куранты", ReminderTarget.NEW_YEAR_CHIMES, now)

    @Test
    fun chimesAreNotLostWhenTheirMinuteWasMissed() {
        val r = chimes(time(31, 20, 0))
        assertFalse(r.isDue(time(31, 23, 54), guestHasFloor = false))
        assertTrue(r.isDue(time(31, 23, 57), guestHasFloor = false))
        assertTrue("chimes beat any toast", r.isDue(time(31, 23, 55), guestHasFloor = true))
        assertFalse(r.copy(fired = true).isDue(time(31, 23, 57), guestHasFloor = false))
    }

    @Test
    fun passedClockTimeMeansTomorrow() {
        assertEquals(time(31, 23, 55), chimes(time(30, 23, 56)).dueAtMs)
    }

    @Test
    fun publicReminderWaitsForTheGuest() {
        val now = time(31, 20, 0)
        val r = PartyReminder.inMinutes(10, "Горячее", ReminderTarget.PUBLIC_SPEAK, now)
        assertEquals("20:10", r.formattedTime())
        assertFalse(r.isDue(time(31, 20, 11), guestHasFloor = true))
        assertTrue(r.isDue(time(31, 20, 14), guestHasFloor = false))
    }
}
