package ru.tamada.app.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import ru.tamada.app.ipc.SkazBridge
import ru.tamada.ipc.IpcConstants

class BuiltInSfxTest {
    @Test
    fun everyEffectHasItsOwnSoundOrIsAskedOfSkaz() {
        val ids = IpcConstants.Sfx::class.java.fields.filter { it.type == String::class.java }.map { it.get(null) as String }
        val own = BuiltInSfx.Sound.entries
        assertEquals(setOf(IpcConstants.Sfx.DICE, IpcConstants.Sfx.COIN), ids.toSet() - own.map { it.id }.toSet())
        assertEquals(emptySet<String>(), ids.toSet() - own.map { it.id }.toSet() - SkazBridge.SOUNDS.keys)
        assertEquals(own.size, own.map { it.resId }.toSet().size)
        assertNull(BuiltInSfx.find(null))
    }
}
