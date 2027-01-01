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

    /** @param detail what the host adds to «верно» or «мимо» */
    private class Heard(val verdict: AnswerVerdict?, val detail: (PartyLanguage) -> String)

    /**
     * A round whose answers are all known: nothing is left to an AI.
     * @param mayAskAgain whether an indistinct answer may be asked for again (a null verdict) or counts as wrong
     */
    fun judge(spokenText: String, card: GameCard, languages: List<PartyLanguage>, mayAskAgain: Boolean): JudgedAnswer {
        val heard = hear(spokenText, requireNotNull(card.polyglot), card.answerIn, languages)
        val verdict = heard.verdict ?: if (mayAskAgain) null else AnswerVerdict.WRONG
        return JudgedAnswer(
            verdict,
            PolyglotPhrases.inEach(languages) { lang ->
                when (verdict) {
                    null -> PolyglotPhrases.sayAgain(lang)
                    AnswerVerdict.CORRECT -> PolyglotPhrases.right(lang) + " " + heard.detail(lang)
                    else -> PolyglotPhrases.wrong(lang) + " " + heard.detail(lang)
                }
            }
        )
    }

    private fun hear(said: String, text: PolyglotText, answerIn: PartyLanguage?, languages: List<PartyLanguage>): Heard {
        val answer = { lang: PartyLanguage -> PolyglotPhrases.answer(lang, text, answerIn) }
        return when (val rule = text.rule) {
            is AnswerRule.Belief -> Heard(belief(said)?.let { verdict(it == rule.isTrue) }, answer)
            is AnswerRule.Named -> {
                val own = languages.flatMap { text.answers.getValue(it) }
                Heard(named(said, own, if (rule.isAlikeEverywhere) text.allAnswers else emptyList(), rule), answer)
            }
            is AnswerRule.Number ->
                // «Семнадцать плюс двадцать пять… сорок два»: the last number is the answer.
                Heard(NumberWords.saidIn(said, languages).lastOrNull()?.let { verdict(it == rule.value) }, answer)
            is AnswerRule.InOrder -> {
                val missed = languages.minOf { lang ->
                    val words = rule.words.getValue(lang)
                    words.size - wordsInOrder(said, words)
                }
                // One word may be lost on the way from the mouth to the text.
                Heard(if (missed == 1) null else verdict(missed == 0), answer)
            }
            is AnswerRule.Repeat -> {
                val accuracy = languages.maxOf { AnswerMatcher.soundAlike(said, rule.phrases.getValue(it)) }
                val percent = (accuracy * 100).toInt()
                Heard(
                    if (accuracy >= CLEAR_TWISTER) AnswerVerdict.CORRECT else if (accuracy >= HALF_TWISTER) null else AnswerVerdict.WRONG
                ) { PolyglotPhrases.accuracy(it, percent) }
            }
            is AnswerRule.ManyOf -> {
                val things = WordCounter.namedIn(said, rule.theme, languages)
                Heard(verdict(things.size >= rule.goal)) { lang ->
                    PolyglotPhrases.counted(lang, things.size, things.map { it.inLanguage(lang) })
                }
            }
            AnswerRule.ByTable -> Heard(AnswerVerdict.NEUTRAL, answer)
        }
    }

    private fun verdict(isRight: Boolean) = if (isRight) AnswerVerdict.CORRECT else AnswerVerdict.WRONG

    private fun named(said: String, own: List<String>, foreign: List<String>, rule: AnswerRule.Named): AnswerVerdict? =
        when (minOf(AnswerMatcher.match(said, own), AnswerMatcher.match(said, foreign, isForeign = true))) {
            AnswerMatcher.Match.UNCLEAR -> null
            AnswerMatcher.Match.NO -> AnswerVerdict.WRONG
            AnswerMatcher.Match.YES -> {
                // Whoever reads out the whole list has not chosen anything.
                val others = rule.decoys.values.flatten().distinct()
                    .count { AnswerMatcher.match(said, listOf(it)) == AnswerMatcher.Match.YES }
                if (others >= 2) null else AnswerVerdict.CORRECT
            }
        }

    /** How many of [words] sound in [said] one after another. */
    private fun wordsInOrder(said: String, words: List<String>): Int {
        val heard = AnswerMatcher.fold(said)
        val wanted = words.map { AnswerMatcher.fold(it).joinToString("") }
        // best[i] is the longest chain that ends before the i-th heard word.
        var best = IntArray(heard.size + 1)
        for (word in wanted) {
            val next = best.copyOf()
            for (from in heard.indices) for (size in 1..minOf(2, heard.size - from)) {
                if (AnswerMatcher.isSameWord(heard.subList(from, from + size).joinToString(""), word)) {
                    next[from + size] = maxOf(next[from + size], best[from] + 1)
                }
            }
            for (i in 1..heard.size) next[i] = maxOf(next[i], next[i - 1])
            best = next
        }
        return best[heard.size]
    }

    private const val CLEAR_TWISTER = 0.75f
    private const val HALF_TWISTER = 0.5f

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
