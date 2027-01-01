package ru.tamada.app.domain

/** Scores a spoken answer without the LLM: exact for «Верю — не верю», cautious for everything else. */
object OfflineAnswerJudge {

    private val trueWords = setOf(
        "да", "правда", "верю", "верно", "факт", "yes", "true", "ja", "waar", "klopt", "ano", "pravda", "stimmt", "richtig", "wahr"
    )
    private val falseWords = setOf(
        "нет", "неправда", "ложь", "фейк", "фэйк", "миф", "выдумка", "no", "false", "fake", "nee", "onwaar",
        "nein", "falsch", "ne", "lez", "nepravda"
    )
    private val negations = setOf("не", "not", "niet", "nicht", "geen", "kein", "neni", "ne")

    /** true = "I believe it", false = "I don't", null = not a true/false phrase. «Не верю» is one unit, not «верю». */
    internal fun belief(raw: String): Boolean? {
        val w = spokenWords(raw)
        for (i in w.indices) {
            val next = w.getOrNull(i + 1)
            if (w[i] in negations && next != null) {
                if (next in trueWords) return false
                if (next in falseWords) return true
            }
            if (w[i] in trueWords) return true
            if (w[i] in falseWords) return false
        }
        return null
    }

    fun judge(spokenText: String, card: GameCard): Pair<AnswerVerdict, String> {
        val answer = card.answerOrHint.orEmpty()
        if (answer.isBlank()) {
            return AnswerVerdict.CORRECT to "Принято! «$spokenText» — отличный ответ!"
        }
        // «ПРАВДА! …», «[RU] ЛОЖЬ / [EN] FALSE …»: the verdict is always among the first words.
        val truth = belief(spokenWords(answer.substringBefore("!").substringBefore(".")).take(4).joinToString(" "))
        if (truth != null) {
            val guess = belief(spokenText)
                ?: return AnswerVerdict.NEUTRAL to "Принято («$spokenText»)! $answer"
            return if (guess == truth) {
                AnswerVerdict.CORRECT to "В точку! «$spokenText» — $answer"
            } else {
                AnswerVerdict.WRONG to "Почти! «$spokenText» — $answer"
            }
        }
        return if (namesExpectedAnswer(spokenText, answer)) {
            AnswerVerdict.CORRECT to "В точку! $answer"
        } else {
            // Offline we can't tell a wrong guess from a synonym, so nobody loses a point.
            AnswerVerdict.NEUTRAL to "Принято («$spokenText»)! $answer"
        }
    }

    private fun namesExpectedAnswer(spoken: String, answer: String): Boolean {
        val said = spokenWords(spoken)
        return expectedVariants(answer).any { variant ->
            variant.isNotEmpty() && variant.all { word -> said.any { sameWord(it, word) } }
        }
    }

    /** «Крепкий орешек / Die Hard», «Кинотеатр (или киноэкран)!», «Загаданное слово: ЧЕМОДАН» -> word lists. */
    private fun expectedVariants(answer: String): List<List<String>> {
        val quoted = Regex("«([^»]+)»").findAll(answer).map { it.groupValues[1] }.toList()
        val head = answer.substringBefore("!").substringBefore(". ").substringBefore(" — ").substringAfter(": ")
        return (quoted + head)
            .flatMap { it.split("/", "(", ")", ",", " или ") }
            .map { part -> spokenWords(part).filter { it.length >= 3 && it !in fillers } }
            .filter { it.size in 1..5 }
    }

    private val fillers = setOf("конечно", "или", "это", "the", "можешь", "засчитать")

    /** Same word up to a Russian case ending: «чемодан» / «чемодана». */
    private fun sameWord(a: String, b: String): Boolean {
        if (a == b) return true
        val stem = minOf(a.length, b.length)
        return stem >= 4 && kotlin.math.abs(a.length - b.length) <= 2 && a.commonPrefixWith(b).length >= stem - 1
    }
}
