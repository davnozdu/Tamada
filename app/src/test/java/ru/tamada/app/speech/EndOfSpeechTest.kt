package ru.tamada.app.speech

import org.junit.Assert.assertEquals
import org.junit.Test
import ru.tamada.app.speech.EndOfSpeech.Verdict

class EndOfSpeechTest {
    /** Plays (from this millisecond, text, settled) and returns the verdict with its time. */
    private fun run(end: EndOfSpeech, vararg script: Triple<Int, String, Boolean>): Pair<Verdict, Int> {
        for (now in 0..120_000 step 100) {
            val (_, text, settled) = script.lastOrNull { it.first <= now } ?: Triple(0, "", true)
            val verdict = end.onHeard(now, text, settled)
            if (verdict != Verdict.LISTENING) return verdict to now
        }
        error("listens forever")
    }

    @Test
    fun aFinishedSentenceEndsTheAnswerSoon() {
        val result = run(EndOfSpeech.ofAnswer(), Triple(1_500, "Praha", false), Triple(2_300, "Praha.", true))
        assertEquals(Verdict.FINISHED to 2_800, result)
    }

    @Test
    fun hesitationIsNotTheAnswer() {
        val result = run(
            EndOfSpeech.ofAnswer(),
            Triple(1_000, "Э-э.", true), Triple(1_400, "Э-э. Сат", false), Triple(1_900, "Э-э. Сатурн.", true)
        )
        assertEquals(Verdict.FINISHED to 2_400, result)
    }

    @Test
    fun aSentenceLeftOpenEndsAfterALongerPause() {
        assertEquals(Verdict.FINISHED to 3_000, run(EndOfSpeech.ofAnswer(), Triple(1_000, "Это", false)))
    }

    @Test
    fun aGameAgainstTheClockLastsExactlyAsLongAsPromised() {
        assertEquals(
            Verdict.FINISHED to 20_000,
            run(EndOfSpeech.ofCountdown(20), Triple(1_000, "Яблоко.", true), Triple(12_000, "Яблоко. Груша.", true))
        )
        assertEquals(Verdict.NOBODY_SPOKE to 20_000, run(EndOfSpeech.ofCountdown(20)))
    }

    @Test
    fun silenceIsGivenUpOn() {
        assertEquals(Verdict.NOBODY_SPOKE to 8_000, run(EndOfSpeech.ofAnswer()))
    }

    @Test
    fun voicesInTheRoomCannotKeepItListeningForever() {
        val chatter = (10..1_000).map { Triple(it * 100, "слово $it", false) }.toTypedArray()
        assertEquals(Verdict.FINISHED to 11_000, run(EndOfSpeech.ofAnswer(), *chatter))
    }

    @Test
    fun aStoryMayPauseForThought() {
        val result = run(
            EndOfSpeech.ofStory(),
            Triple(1_000, "Люблю рыбалку.", true), Triple(3_500, "Люблю рыбалку. И джаз.", true)
        )
        assertEquals(Verdict.FINISHED to 6_500, result)
    }
}
