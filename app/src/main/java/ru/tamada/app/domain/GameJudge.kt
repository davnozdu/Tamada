package ru.tamada.app.domain

/** What happened to a round after a spoken phrase; a null [verdict] means the same card is still being played. */
data class JudgedAnswer(val verdict: AnswerVerdict?, val reply: String)

/** Talks to the LLM about a spoken answer: builds the request and reads the verdict back. */
object GameJudge {

    /** Here players ask yes/no questions first: each one is a move, not an answer to the riddle. */
    private val questionGames = setOf(GameCategory.TWENTY_QUESTIONS, GameCategory.DANETKI)

    fun isQuestionGame(card: GameCard): Boolean = card.category in questionGames

    fun systemPrompt(card: GameCard, languages: List<PartyLanguage>): String {
        val languageRule = if (languages.size > 1) {
            "Компания мультиязычная (${languages.joinToString(" + ") { it.promptName }}), отвечать можно на любом из этих языков. " +
                "Ответь коротко (1 предложение на язык) на всех языках: ${languages.joinToString(" / ") { "[${it.code.uppercase()}] ..." }}."
        } else {
            "Ответь за 1–2 живых предложения на языке ${languages.first().promptName}."
        }
        val rules = if (isQuestionGame(card)) {
            "Игроки задают вопросы на «да/нет» или называют разгадку. Начни ответ строго с одного тега: " +
                "[CORRECT], если игрок назвал разгадку верно по смыслу, — тогда поздравь и раскрой её; " +
                "[QUESTION] во всех остальных случаях — ответь «Да», «Нет» или «Не имеет значения» и предложи спрашивать дальше. " +
                "С тегом [QUESTION] НИКОГДА не раскрывай и не намекай на разгадку."
        } else {
            "Начни ответ строго с одного тега: [CORRECT], если игрок ответил верно, [WRONG], если ошибся, " +
                "или [NEUTRAL], если в игре нет правильного ответа. После тега похвали или мягко, с юмором подскажи правильный ответ. " +
                "Названия фильмов, книг и понятий на разных языках звучат по-разному («Крепкий орешек» = «Die Hard») — засчитывай любой вариант."
        }
        return "Ты доброжелательный и весёлый голосовой ведущий игры «${card.category.titleRu}». $rules $languageRule"
    }

    fun userPrompt(card: GameCard, spoken: String, spokenLanguage: PartyLanguage?): String =
        "Задание: ${card.prompt}\n" +
            "Эталонный ответ: ${card.answerOrHint ?: "творческий ответ без эталона"}\n" +
            "Игрок сказал (${spokenLanguage?.code?.uppercase() ?: "AUTO"}): «$spoken»."

    private val tag = Regex("\\[(CORRECT|WRONG|NEUTRAL|QUESTION)]", RegexOption.IGNORE_CASE)

    fun parse(reply: String, card: GameCard): JudgedAnswer {
        val verdict = when (tag.find(reply)?.groupValues?.get(1)?.uppercase()) {
            "CORRECT" -> AnswerVerdict.CORRECT
            "WRONG" -> if (isQuestionGame(card)) null else AnswerVerdict.WRONG
            "QUESTION" -> null
            else -> if (isQuestionGame(card)) null else AnswerVerdict.NEUTRAL
        }
        return JudgedAnswer(verdict, reply.replace(tag, "").trim())
    }

    fun offline(card: GameCard, spoken: String): JudgedAnswer {
        val (verdict, reply) = OfflineAnswerJudge.judge(spoken, card)
        if (isQuestionGame(card) && verdict != AnswerVerdict.CORRECT) {
            return JudgedAnswer(
                null,
                "Без связи с ИИ я засчитаю только готовую разгадку. Спросите того, кто видит ответ на экране, или скажите «сдаёмся»."
            )
        }
        return JudgedAnswer(verdict, reply)
    }
}
