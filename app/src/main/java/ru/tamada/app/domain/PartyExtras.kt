package ru.tamada.app.domain

import ru.tamada.ipc.IpcConstants
import java.util.Calendar
import java.util.UUID

enum class ReminderTarget(val labelRu: String) {
    PUBLIC_SPEAK("🔊 Объявить за столом"),
    PRIVATE_MODERATOR("🔒 Тихо в Telegram модератору"),
    NEW_YEAR_CHIMES("🥂 Куранты + объявление")
}

data class PartyReminder(
    val id: String = UUID.randomUUID().toString(),
    val hour: Int,
    val minute: Int,
    val title: String,
    val target: ReminderTarget = ReminderTarget.PRIVATE_MODERATOR,
    val dueAtMs: Long,
    val fired: Boolean = false
) {
    fun formattedTime(): String = "%02d:%02d".format(hour.coerceIn(0, 23), minute.coerceIn(0, 59))

    /**
     * Due from its moment on, not only during that exact minute: a busy host would otherwise miss it.
     * While a guest holds the floor only silent alerts and the chimes go through; the rest wait.
     */
    fun isDue(nowMs: Long, guestHasFloor: Boolean): Boolean =
        !fired && nowMs >= dueAtMs && (!guestHasFloor || target != ReminderTarget.PUBLIC_SPEAK)

    companion object {
        fun inMinutes(minutes: Int, title: String, target: ReminderTarget, nowMs: Long = System.currentTimeMillis()): PartyReminder =
            at(Calendar.getInstance().apply {
                timeInMillis = nowMs
                add(Calendar.MINUTE, minutes.coerceAtLeast(1))
            }, title, target)

        /** The nearest future [hour]:[minute]: today, or tomorrow when it has already passed. */
        fun atClock(hour: Int, minute: Int, title: String, target: ReminderTarget, nowMs: Long = System.currentTimeMillis()): PartyReminder =
            at(Calendar.getInstance().apply {
                timeInMillis = nowMs
                set(Calendar.HOUR_OF_DAY, hour)
                set(Calendar.MINUTE, minute)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
                if (timeInMillis <= nowMs) add(Calendar.DAY_OF_MONTH, 1)
            }, title, target)

        private fun at(cal: Calendar, title: String, target: ReminderTarget) = PartyReminder(
            hour = cal.get(Calendar.HOUR_OF_DAY),
            minute = cal.get(Calendar.MINUTE),
            title = title,
            target = target,
            dueAtMs = cal.timeInMillis
        )
    }
}

enum class MusicRequestStyle(
    val buttonLabel: String,
    val titleRu: String,
    val skazMood: String,
    val defaultVolume: Float
) {
    PARTY_HITS("🔥 Хиты / Повеселее", "весёлые хиты", IpcConstants.MusicMoods.JOYFUL_PARTY, 0.7f),
    DANCE_90S("💃 Потанцевать", "танцевальный ритм", IpcConstants.MusicMoods.DANCE_ENERGY, 0.75f),
    COZY_JAZZ("🎷 Уютный джаз / фон", "уютный джаз", IpcConstants.MusicMoods.COZY_FESTIVE, 0.4f),
    QUIET_LOUNGE("🌙 Сделать потише", "спокойный тихий фон", IpcConstants.MusicMoods.COZY_FESTIVE, 0.22f)
}

enum class MusicApprovalTimeoutPolicy(val labelRu: String) {
    WAIT_MODERATOR("⏳ Ждать ответа"),
    AI_CENSOR_APPROVE_60S("🤖 Через минуту решает ИИ"),
    AUTO_REJECT_60S("❌ Через минуту отказать")
}

data class PendingMusicRequest(
    val id: Int,
    val guestName: String,
    val guestChatId: String,
    val requestLabel: String,
    val skazMood: String,
    val volume: Float,
    val resolvedTrackTitle: String? = null,
    val resolvedGenre: String? = null,
    val appleUrl: String? = null,
    val createdAtMs: Long = System.currentTimeMillis()
)

/** Requests no evening needs, recognisable without the LLM. Whole words only: «Математика» is not «мат». */
fun isUnsuitableMusicRequest(label: String): Boolean {
    val words = spokenWords(label)
    return words.any { w ->
        w in setOf("мат", "матом", "матерная", "матерные", "funeral") || w.startsWith("похорон") || w.startsWith("траур")
    } || "18+" in label
}

object SecretMissionsCatalog {
    val allMissions: List<String> = listOf(
        "Незаметно вставь в тост или разговор слово «пингвин», чтобы никто не заподозрил задание.",
        "Сделай искренний комплимент человеку, который сидит напротив тебя.",
        "Расскажи короткую смешную историю из путешествия (или детства), чтобы за столом засмеялись.",
        "Незаметно упомяни в разговоре космос или Луну.",
        "Подними бокал и предложи необычный повод для тоста (например, за хорошую погоду в круизе!).",
        "Узнай у соседа по столу, какой фильм он пересматривал больше всего раз.",
        "Спроси за столом: «Кто бы выжил на необитаемом острове дольше всех?»",
        "Похвали одно из блюд на столе так, как будто ты ресторанный критик.",
        "Придумай доброе прозвище для сегодняшнего вечера и произнеси его вслух.",
        "Попробуй за вечер чокнуться с каждым гостем хотя бы по разу.",
        "Расскажи 1 необычный факт, который ты реально знаешь, и проверь, поверят ли гости.",
        "Незаметно произнеси фразу «как говорил один мудрец» и продолжи любой шуткой.",
        "Предложи за столом маленький раунд комплиментов по кругу.",
        "Вспомни песню из 90-х или 2000-х и проверь, помнят ли гости припев.",
        "Скажи тост не длиннее 5 слов, но от всей души!",
        "Найди повод искренне поблагодарить хозяев вечера."
    )

    fun assignToGuests(guestNames: List<String>): Map<String, String> {
        val shuffled = allMissions.shuffled()
        return guestNames.mapIndexed { idx, name ->
            name to shuffled[idx % shuffled.size]
        }.toMap()
    }
}

object PartyOscarsGenerator {
    fun buildOfflineAwards(
        guests: List<Guest>,
        scoreboard: GameScoreboardState,
        missions: Map<String, String>
    ): String {
        val present = guests.filter { it.isPresent }.ifEmpty { guests }
        if (present.isEmpty()) {
            return "Премия «Оскар вечера» уходит лучшей компании на планете — спасибо за этот тёплый вечер!"
        }
        val lines = mutableListOf("🏆 Внимание! Объявляю персональные «Оскары вечера»:")
        val topToaster = present.maxByOrNull { it.toastsCount }
        val topGamer = scoreboard.playerScores.maxByOrNull { it.value }?.key
        val fallbackTitles = listOf(
            "«Душа компании» — за самую тёплую улыбку и настроение!",
            "«Мастер юмора и прибауток» — за лучшие шутки за столом!",
            "«Секретный агент вечера» — за загадочность и харизму!",
            "«Золотой собеседник» — за самые интересные истории!",
            "«Король/Королева танцпола» — за энергию и драйв!"
        )
        present.forEachIndexed { idx, g ->
            val award = when {
                g.name == topGamer -> "«Главный эрудит вечера» (лидер в играх!)"
                g == topToaster && g.toastsCount > 0 -> "«Мастер золотых тостов» (${g.toastsCount} тостов!)"
                g.likesDancing -> "«Зажигалка вечера» — за любовь к танцам и движению!"
                missions.containsKey(g.name) -> "«Тайный агент года» — за секретную миссию!"
                else -> fallbackTitles[idx % fallbackTitles.size]
            }
            lines.add("• ${g.name} — $award")
        }
        lines.add("Аплодисменты каждому гостю! Вы сделали этот праздник незабываемым!")
        return lines.joinToString("\n")
    }
}
