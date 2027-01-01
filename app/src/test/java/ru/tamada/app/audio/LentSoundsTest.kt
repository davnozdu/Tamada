package ru.tamada.app.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException

class LentSoundsTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val dir by lazy { File(folder.root, "sounds") }
    private val sounds by lazy { LentSounds(dir) }

    private fun recording(size: Int) = ByteArray(size) { 7 }.inputStream()

    @Test
    fun `a lent sound is kept with the pause it needs`() {
        assertNull(sounds.find("applause"))
        sounds.keep("applause", 500, recording(5_000))
        assertEquals(500L, sounds.find("applause")?.leadMs)
        assertEquals(5_000L, sounds.find("applause")?.file?.length())
        assertFalse(sounds.has("laughter"))
    }

    @Test
    fun `a newer recording replaces the old one`() {
        sounds.keep("dice", 500, recording(5_000))
        sounds.keep("dice", 900, recording(6_000))
        assertEquals(listOf("dice@900.wav"), dir.list()?.toList())
    }

    @Test
    fun `an empty recording is not kept and leaves nothing behind`() {
        assertThrows(IOException::class.java) { sounds.keep("coin", 500, recording(10)) }
        assertFalse(sounds.has("coin"))
        assertEquals(0, dir.list()?.size)
    }
}
