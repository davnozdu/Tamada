package ru.tamada.app.telegram

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TelegramParsingTest {
    private val client = TelegramBotClient()

    private fun poll(vararg updates: String) = client.parseUpdates("""{"ok":true,"result":[${updates.joinToString(",")}]}""")

    @Test
    fun skippedUpdateKindsStillMoveTheOffset() {
        val res = poll("""{"update_id":41,"my_chat_member":{"chat":{"id":1}}}""")
        assertTrue(res.updates.isEmpty())
        assertEquals(41L, res.lastUpdateId)
    }

    @Test
    fun onlyAFreshCubeCountsAsADiceRoll() {
        fun dice(body: String) = poll("""{"update_id":1,"message":{"date":10,"chat":{"id":5},"from":{"id":5,"first_name":"Аня"},$body}}""")
            .updates.single().diceValue
        assertEquals(6, dice(""""dice":{"emoji":"🎲","value":6}"""))
        assertNull(dice(""""dice":{"emoji":"🎰","value":64}"""))
        assertNull(dice(""""dice":{"emoji":"🎲","value":6},"forward_date":5"""))
    }

    @Test
    fun groupMessageKeepsItsAuthor() {
        val upd = poll(
            """{"update_id":7,"message":{"date":100,"text":"/dice","chat":{"id":-55,"type":"supergroup"},"from":{"id":9,"first_name":"Пётр"}}}"""
        ).updates.single()
        assertEquals("-55", upd.chatId)
        assertEquals("9", upd.senderId)
        assertEquals("Пётр", upd.displayName)
        assertEquals(100_000L, upd.sentAtMs)
        assertTrue(upd.isGroup)
    }
}
