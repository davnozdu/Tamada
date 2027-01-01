package ru.tamada.app.domain

/** Scores a spoken answer without the LLM: exact for «Верю — не верю», cautious for everything else. */
object OfflineAnswerJudge {

    private val trueWords = setOf(
        "да", "правда", "верю", "верится", "верно", "правильно", "факт", "yes", "true", "believe", "right", "correct",
        "ja", "waar", "klopt", "geloof", "juist", "ano", "pravda", "verim", "spravne", "stimmt", "richtig", "wahr", "glaube"
    )
    private val falseWords = setOf(
        "нет", "неправда", "неверно", "неверю", "неправильно", "ложь", "вранье", "врешь", "фейк", "фэйк", "миф", "выдумка",
        "no", "false", "fake", "wrong", "untrue", "lie", "nonsense", "nee", "onwaar", "leugen", "onzin",
        "nein", "falsch", "gelogen", "luge", "unsinn", "quatsch", "ne", "lez", "nepravda", "neverim", "nespravne", "nesmysl", "blbost"
    )
    private val negations = setOf("не", "not", "niet", "nicht", "geen", "kein", "neni", "nemyslim")
    private val closingNegations = setOf("nicht", "niet")

    /** «Не знаю, наверное, правда»: this negation says nothing about the statement. */
    private val knowing = setOf("знаю", "know", "weet", "weiß")

    /** true = "I believe it", false = "I don't", null = not a true/false phrase. «Не верю» is one unit, not «верю». */
    internal fun belief(raw: String): Boolean? {
        val w = spokenWords(raw.replace(Regex("n['’]t\\b", RegexOption.IGNORE_CASE), " not"))
        val at = w.indices.firstOrNull { w[it] in trueWords || w[it] in falseWords } ?: return null
        // «Не думаю, что это правда» denies from afar, «das glaube ich nicht» afterwards.
        val denied = (maxOf(0, at - NEGATION_REACH) until at).any { i ->
            w[i] in negations && w.getOrNull(i - 1) !in knowing && w[i + 1] !in knowing
        }
        return if (w[at] in trueWords) !denied && w.drop(at + 1).take(3).none { it in closingNegations } else denied
    }

    private const val NEGATION_REACH = 5

    /**
     * A round whose answers are all known: nothing is left to an AI.
     * @param mayAskAgain whether an indistinct answer may be asked for again (a null verdict) or counts as wrong
     */
    fun judge(spokenText: String, text: PolyglotText, languages: List<PartyLanguage>, mayAskAgain: Boolean): JudgedAnswer {
        val heard = if (text.isTrue != null) {
            belief(spokenText)?.let { if (it == text.isTrue) AnswerVerdict.CORRECT else AnswerVerdict.WRONG }
        } else {
            when (AnswerMatcher.match(spokenText, text.allAnswers)) {
                AnswerMatcher.Match.YES -> AnswerVerdict.CORRECT
                AnswerMatcher.Match.UNCLEAR -> null
                AnswerMatcher.Match.NO -> AnswerVerdict.WRONG
            }
        }
        val verdict = heard ?: if (mayAskAgain) null else AnswerVerdict.WRONG
        return JudgedAnswer(
            verdict,
            PolyglotPhrases.inEach(languages) { lang ->
                when (verdict) {
                    null -> PolyglotPhrases.sayAgain(lang)
                    AnswerVerdict.CORRECT -> PolyglotPhrases.right(lang) + " " + PolyglotPhrases.answer(lang, text)
                    else -> PolyglotPhrases.wrong(lang) + " " + PolyglotPhrases.answer(lang, text)
                }
            }
        )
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
