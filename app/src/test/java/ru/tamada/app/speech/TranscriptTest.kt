package ru.tamada.app.speech

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TranscriptTest {
    private val transcript = Transcript()

    @Test
    fun guessesAreReplacedAndFinalWordsStay() {
        transcript.apply("")
        transcript.apply("""[{"type":"partial","open":[],"tail":[]}]""")
        assertEquals("", transcript.text)
        assertTrue(transcript.isSettled)

        transcript.apply("""[{"type":"partial","open":[{"text":"Прага","start":1.5,"end":1.6}],"tail":[{"text":"это","start":1.7,"end":1.8}]}]""")
        assertEquals("Прага это", transcript.text)
        assertFalse(transcript.isSettled)

        transcript.apply("""[{"type":"commit","words":[{"text":"Praha.","start":1.6,"end":2.1}]},{"type":"eou","at":2.2,"p":0.9},{"type":"partial","open":[],"tail":[]}]""")
        transcript.apply("""[{"type":"partial","open":[{"text":"Ne","start":3,"end":3.1}],"tail":[]}]""")
        assertEquals("Praha. Ne", transcript.text)
    }

    @Test
    fun joinedWordsGetNoSpace() {
        transcript.apply("""[{"type":"commit","words":[{"text":"Ван"},{"text":"-"  ,"join":true},{"text":"Гог","join":true},{"text":"!","join":true}]}]""")
        assertEquals("Ван-Гог!", transcript.text)
    }
}
