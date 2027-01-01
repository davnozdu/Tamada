package ru.tamada.app.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import ru.tamada.ipc.IpcConstants

class BuiltInSfxTest {
    @Test
    fun everyEffectOfTheContractHasItsOwnSound() {
        val ids = IpcConstants.Sfx::class.java.fields.filter { it.type == String::class.java }.map { it.get(null) as String }
        assertEquals(ids.toSet(), BuiltInSfx.Sound.entries.map { it.id }.toSet())
        assertEquals(ids.size, BuiltInSfx.Sound.entries.map { it.resId }.toSet().size)
        assertNull(BuiltInSfx.find(null))
    }
}
