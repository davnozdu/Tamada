package ru.tamada.app.remote

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.tamada.app.remote.PinGate.Entry

class PinGateTest {
    private val gate = PinGate("4271")

    @Test
    fun guessingLocksOnlyTheGuesserAndOnlyForAMinute() {
        repeat(PinGate.MAX_MISSES) { assertEquals(Entry.WRONG, gate.check("a", "000$it", 1_000L)) }
        assertEquals(Entry.LOCKED, gate.check("a", "4271", 2_000L))
        assertEquals(Entry.ALLOWED, gate.check("b", "4271", 2_000L))
        assertEquals(Entry.ALLOWED, gate.check("a", "4271", 1_000L + PinGate.LOCK_MS))
    }

    @Test
    fun askingWithoutAPinIsNotGuessing() {
        repeat(20) { assertEquals(Entry.WRONG, gate.check("a", null, 1_000L)) }
        assertEquals(Entry.ALLOWED, gate.check("a", "4271", 1_000L))
    }

    @Test
    fun aRightPinForgivesEarlierMisses() {
        repeat(3) {
            repeat(PinGate.MAX_MISSES - 1) { assertEquals(Entry.WRONG, gate.check("a", "1111", 1_000L)) }
            assertEquals(Entry.ALLOWED, gate.check("a", "4271", 1_000L))
        }
    }

    @Test
    fun newPinsAreFourDigits() {
        repeat(200) { assertTrue(PinGate.newPin().matches(Regex("[0-9]{4}"))) }
    }
}
