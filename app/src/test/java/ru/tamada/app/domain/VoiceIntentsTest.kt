package ru.tamada.app.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceIntentsTest {
    @Test
    fun explicitGameCommands() {
        assertEquals(VoiceGameCommand.ROLL_TWO, VoiceIntents.gameCommand("Кинь кубики!"))
        assertEquals(VoiceGameCommand.ROLL_ONE, VoiceIntents.gameCommand("брось кубик"))
        assertEquals(VoiceGameCommand.ROLL_TWO, VoiceIntents.gameCommand("два кубика"))
        assertEquals(VoiceGameCommand.FLIP_COIN, VoiceIntents.gameCommand("подбрось монетку"))
        assertEquals(VoiceGameCommand.FLIP_COIN, VoiceIntents.gameCommand("орёл или решка?"))
        assertEquals(VoiceGameCommand.NEXT_CARD, VoiceIntents.gameCommand("давай дальше"))
        assertEquals(VoiceGameCommand.NEXT_CARD, VoiceIntents.gameCommand("Следующий вопрос, пожалуйста"))
        assertEquals(VoiceGameCommand.REVEAL_ANSWER, VoiceIntents.gameCommand("сдаюсь"))
        assertEquals(VoiceGameCommand.REVEAL_ANSWER, VoiceIntents.gameCommand("какой правильный ответ"))
    }

    @Test
    fun tableTalkIsNotACommand() {
        listOf(
            "в следующем году поедем на море",
            "а дальше мы пошли домой",
            "какая мягкость у этого торта",
            "у нас в доме новая кость для собаки лежит",
            "хочу подарок"
        ).forEach { assertNull(it, VoiceIntents.gameCommand(it)) }
    }

    @Test
    fun bareWordsAreAnswersWhenAnsweringACard() {
        assertNull(VoiceIntents.gameCommand("монета", asAnswer = true))
        assertNull(VoiceIntents.gameCommand("орёл", asAnswer = true))
        assertEquals(VoiceGameCommand.ROLL_TWO, VoiceIntents.gameCommand("кинь кубики", asAnswer = true))
    }

    @Test
    fun confirmationUnderstandsNegation() {
        assertEquals(true, VoiceIntents.confirmation("Да, это я"))
        assertEquals(true, VoiceIntents.confirmation("я"))
        assertEquals(false, VoiceIntents.confirmation("нет, это не я"))
        assertEquals(false, VoiceIntents.confirmation("я не хочу"))
        assertNull(VoiceIntents.confirmation("передай салат"))
        assertNull(VoiceIntents.confirmation("когда подадут горячее"))
    }

    @Test
    fun onlyAClosingPhraseEndsTheToast() {
        assertTrue(VoiceIntents.endsToast("Так выпьем же за нас!"))
        assertTrue(VoiceIntents.endsToast("с Новым годом, ура!"))
        assertTrue(VoiceIntents.endsToast("ну, будем"))
        assertFalse(VoiceIntents.endsToast("люблю нашу культуру"))
        assertFalse(VoiceIntents.endsToast("я хочу выпить за вас потому что вы лучшие"))
        assertFalse(VoiceIntents.endsToast("в этом году мы будем чаще встречаться"))
    }

    @Test
    fun volunteersForTheFloor() {
        assertTrue(VoiceIntents.volunteersToSpeak("я хочу сказать тост"))
        assertFalse(VoiceIntents.volunteersToSpeak("я пока не хочу"))
        assertFalse(VoiceIntents.volunteersToSpeak("салат удался"))
    }

    @Test
    fun wakeWordIsCutOff() {
        assertEquals("кинь кубики", VoiceIntents.withoutWakeWord("Тамада, кинь кубики"))
        assertEquals("как дела?", VoiceIntents.withoutWakeWord("Эй, тамада! как дела?"))
        assertEquals("", VoiceIntents.withoutWakeWord("Тамада!"))
        assertEquals("включи музыку", VoiceIntents.withoutWakeWord("включи музыку"))
    }

    @Test
    fun playersGoOnAndGiveUpInTheirOwnLanguage() {
        listOf("Next!", "další", "Weiter.", "volgende").forEach {
            assertEquals(it, VoiceGameCommand.NEXT_CARD, VoiceIntents.gameCommand(it, asAnswer = true))
        }
        listOf("I give up.", "Vzdávám se!", "Ich gebe auf", "Ik geef het op").forEach {
            assertEquals(it, VoiceGameCommand.REVEAL_ANSWER, VoiceIntents.gameCommand(it, asAnswer = true))
        }
        assertEquals(null, VoiceIntents.gameCommand("The next one is a horse", asAnswer = true))
    }

    @Test
    fun `orders given through Raya are understood`() {
        val orders = mapOf(
            "Начинай вечер" to HostCommand.START, "запусти эфир" to HostCommand.START, "Открывай праздник!" to HostCommand.START,
            "заканчивай вечер" to HostCommand.STOP, "останови эфир" to HostCommand.STOP,
            "объяви тост" to HostCommand.TOAST, "Тост!" to HostCommand.TOAST, "скажи, пожалуйста, тост" to HostCommand.TOAST,
            "включи музыку" to HostCommand.MUSIC_ON, "выключи музыку" to HostCommand.MUSIC_OFF, "останови музыку" to HostCommand.MUSIC_OFF,
            "объяви танцы" to HostCommand.DANCE, "давай танцы" to HostCommand.DANCE,
            "проведи игру" to HostCommand.ADULT_GAME, "устрой детскую игру" to HostCommand.KIDS_GAME, "проведи игру для детей" to HostCommand.KIDS_GAME,
            "объявит тост" to HostCommand.TOAST, "включить музыку" to HostCommand.MUSIC_ON, "выключит музыку" to HostCommand.MUSIC_OFF,
            "начнёт вечер" to HostCommand.START, "закончить вечер" to HostCommand.STOP, "провести детскую игру" to HostCommand.KIDS_GAME,
            "объяви подарки" to HostCommand.GIFTS, "помолчи" to HostCommand.SILENCE, "спроси кто хочет слово" to HostCommand.OPEN_FLOOR
        )
        orders.forEach { (said, command) -> assertEquals(said, command, VoiceIntents.hostCommand(said)) }
    }

    @Test
    fun `talk about the evening is not an order`() {
        listOf(
            "не включай музыку", "какой сегодня хороший вечер", "вчера я сказал тост", "расскажи анекдот", "мне нравится эта музыка",
            "следующая игра", "брось кубик", "музыка", "открой окно", "вечер", ""
        ).forEach { assertNull(it, VoiceIntents.hostCommand(it)) }
    }
}
