package ru.tamada.app.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PartyDirectorTest {
    private val director = PartyDirector()
    private fun toastPlan(pacing: PacingMode = PacingMode.NORMAL) = PartyPlan(
        mode = PartyMode.ADULT,
        pacingMode = pacing,
        scenario = ScenarioSettings(enableToasts = true, toastIntervalMinutes = 10, randomToastInterval = false)
    )

    private fun trigger(plan: PartyPlan, guests: List<Guest>, silence: Int = 0, toastAgo: Long = 0) =
        director.evaluateAutomaticTrigger(
            plan, guests, TableObservation(silenceSeconds = silence), 30, 60, toastAgo
        )

    @Test
    fun tiredGuestSlowsThePartyOnlyOnce() {
        val guests = listOf(Guest(name = "Анна", mood = GuestMood.TIRED))
        assertEquals(PartyDirector.ActionType.PACE_SLOWDOWN_WATER, trigger(toastPlan(), guests)?.actionType)
        assertNull("must not nag every 50 s", trigger(toastPlan(PacingMode.SLOWED), guests))
    }

    @Test
    fun pauseOnToastsStopsToastInvitations() {
        assertNull(trigger(toastPlan(PacingMode.PAUSED), listOf(Guest(name = "Анна")), toastAgo = 3600))
    }

    @Test
    fun toastsRotateBetweenGuests() {
        val guests = listOf("Анна", "Борис", "Вера").map { Guest(name = it) }
        val invited = (1..3).map { trigger(toastPlan(), guests, toastAgo = 3600)!!.targetGuest!!.name }
        assertEquals(setOf("Анна", "Борис", "Вера"), invited.toSet())
    }

    @Test
    fun childrenAtTheTableSwitchOffAdultContent() {
        val plan = PartyPlan(
            mode = PartyMode.FAMILY,
            scenario = ScenarioSettings(isAdult18Plus = true, allowSpicyJokes = true, allowProfanity = true)
        )
        val withChild = listOf(Guest(name = "Анна"), Guest(name = "Миша", isChild = true))
        val prompt = director.buildDecision(
            PartyDirector.ActionType.SILENCE_BREAKER, plan, withChild, PartyPhase.WARMUP
        ).llmSystemPrompt
        assertTrue(prompt.contains("без 18+"))
        assertTrue(prompt.contains("строго без мата"))
        assertFalse(prompt.contains("вечеринка 18+"))
    }

    @Test
    fun absentChildDoesNotTriggerKidsGame() {
        val guests = listOf(Guest(name = "Анна"), Guest(name = "Миша", isChild = true, isPresent = false))
        val d = director.evaluateAutomaticTrigger(
            PartyPlan(mode = PartyMode.FAMILY, durationMinutes = 100),
            guests, TableObservation(silenceSeconds = 30), 60, 60, 0
        )
        assertNotNull(d)
        assertEquals(PartyDirector.ActionType.SILENCE_BREAKER, d!!.actionType)
    }
}
