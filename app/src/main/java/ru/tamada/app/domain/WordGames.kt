package ru.tamada.app.domain

import ru.tamada.app.domain.PartyLanguage.CS
import ru.tamada.app.domain.PartyLanguage.DE
import ru.tamada.app.domain.PartyLanguage.EN
import ru.tamada.app.domain.PartyLanguage.NL
import ru.tamada.app.domain.PartyLanguage.RU
import kotlin.random.Random

/** Rounds that Tamada makes up anew every time, in all the languages at once, and judges without AI or internet. */
class WordGames(private val random: Random = Random.Default) {

    /**
     * @param inPlay languages of whoever answers now
     * @param atTable all languages of the company: «Переводчик» asks for a word of a neighbour
     * @param level grows with the match, from 0
     */
    fun cards(inPlay: List<PartyLanguage>, atTable: List<PartyLanguage>, level: Int): List<GameCard> =
        List(ROUNDS_EACH) { listOf(nameMany(level), memory(level), oddOne(), math(level), translator(inPlay, atTable)) }.flatten()

    internal fun nameMany(level: Int): GameCard {
        val theme = WordTheme.entries.random(random)
        val rule = AnswerRule.ManyOf(theme, goal = (5 + level).coerceAtMost(9), seconds = 20)
        return card(
            GameCategory.NAME_MANY,
            PolyglotText(
                prompts = each { PolyglotPhrases.nameMany(it, theme.manyOf(it), rule.goal, rule.seconds) },
                answers = each { lang -> listOf(theme.words.shuffled(random).take(rule.goal).joinToString(", ") { it.inLanguage(lang) }) },
                rule = rule
            )
        )
    }

    internal fun memory(level: Int): GameCard {
        val count = (3 + level).coerceAtMost(7)
        val words = mutableListOf<Word>()
        // «Ponorka» for «motorka» must not pass, so the words of a chain are never alike.
        wordsToRemember.shuffled(random).forEach { word -> if (words.size < count && words.none { soundsLike(it, word) }) words += word }
        val lists = each { lang -> words.map { it.inLanguage(lang) } }
        return card(
            GameCategory.MEMORY,
            PolyglotText(
                prompts = each { PolyglotPhrases.remember(it, count) + " " + lists.getValue(it).joinToString(", ") + "." },
                answers = each { listOf(lists.getValue(it).joinToString(", ")) },
                rule = AnswerRule.InOrder(lists),
                shown = each { "👂 " + PolyglotPhrases.remember(it, count) }
            )
        )
    }

    internal fun oddOne(): GameCard {
        val (common, other) = oddPairs.random(random).let { if (random.nextBoolean()) it else it.second to it.first }
        val odd = other.words.filter { isEasyToHear(it) && it.inLanguage(RU) !in twoFaced }.random(random)
        val same = common.words.filter { isEasyToHear(it) && it.inLanguage(RU) !in twoFaced && !soundsLike(it, odd) }.shuffled(random).take(3)
        val order = (same + odd).shuffled(random)
        return card(
            GameCategory.ODD_ONE,
            PolyglotText(
                prompts = each { lang -> PolyglotPhrases.oddOne(lang, order.map { it.inLanguage(lang) }) },
                answers = odd.variants,
                rule = AnswerRule.Named(decoys = each { lang -> same.flatMap { it.variants.getValue(lang) } })
            )
        )
    }

    internal fun math(level: Int): GameCard {
        val top = (30 + level * 15).coerceAtMost(99)
        // «Сорок» and «zehn» alone are often lost by the recognizer, «сорок два» hardly ever.
        val (a, sign, b, result) = generateSequence { sum(top) }.first { it.result > 20 && it.result % 10 != 0 }
        return card(
            GameCategory.QUICK_MATH,
            PolyglotText(
                prompts = each { PolyglotPhrases.howMuch(it, a, sign, b) },
                answers = each { NumberWords.of(result, it) },
                rule = AnswerRule.Number(result)
            )
        )
    }

    private data class Sum(val a: Int, val sign: MathSign, val b: Int, val result: Int)

    private fun sum(top: Int): Sum {
        val sign = MathSign.entries.random(random)
        val (a, b) = when (sign) {
            MathSign.PLUS -> random.nextInt(5, top) to random.nextInt(3, top)
            MathSign.MINUS -> random.nextInt(25, top + 5) to random.nextInt(3, top)
            MathSign.TIMES -> random.nextInt(3, 10) to random.nextInt(3, 10)
        }
        val result = when (sign) {
            MathSign.PLUS -> a + b
            MathSign.MINUS -> a - b
            MathSign.TIMES -> a * b
        }
        return Sum(a, sign, b, result)
    }

    internal fun translator(inPlay: List<PartyLanguage>, atTable: List<PartyLanguage>): GameCard {
        val asker = inPlay.singleOrNull()
        val target = (atTable + inPlay).distinct().filter { it != asker }.randomOrNull(random)
            ?: if (asker != EN) EN else (PartyLanguage.entries - EN).random(random)
        val askers = PartyLanguage.entries.filter { it in inPlay && it != target }
        val word = WordTheme.entries.filter { it != WordTheme.COUNTRIES }.flatMap { it.words }
            .filter { it.inLanguage(RU) !in ambiguous && isEasyToHear(it) }
            // «Банан» — «banana» is not a question.
            .filter { w -> askers.none { AnswerMatcher.similarity(w.inLanguage(it), w.inLanguage(target)) >= 0.6f } }
            .random(random)
        return card(
            GameCategory.TRANSLATOR,
            PolyglotText(
                // A speaker of the language itself gets the word of somebody else.
                prompts = each { PolyglotPhrases.translate(it, word.inLanguage(if (it == target) neighbourOf(it) else it), target) },
                answers = each { word.variants.getValue(target) },
                rule = AnswerRule.Named(theme = word.theme)
            )
        ).copy(answerIn = target)
    }

    private fun neighbourOf(lang: PartyLanguage) = if (lang == EN) DE else EN

    private fun card(category: GameCategory, text: PolyglotText) = GameCard(
        id = "gen_${category.name}_${random.nextInt(Int.MAX_VALUE)}",
        category = category,
        prompt = "",
        polyglot = text,
        isGenerated = true
    )

    private fun <T> each(text: (PartyLanguage) -> T): Map<PartyLanguage, T> = PartyLanguage.entries.associateWith(text)

    companion object {
        private const val ROUNDS_EACH = 3

        /** Pairs without doubtful cases: a tomato is a fruit to some, an orange is a colour too. */
        private val oddPairs = listOf(
            WordTheme.FRUITS to WordTheme.HOME, WordTheme.FRUITS to WordTheme.CLOTHES, WordTheme.FRUITS to WordTheme.TRANSPORT,
            WordTheme.VEGETABLES to WordTheme.TRANSPORT, WordTheme.VEGETABLES to WordTheme.CLOTHES, WordTheme.VEGETABLES to WordTheme.HOME,
            WordTheme.ANIMALS to WordTheme.HOME, WordTheme.ANIMALS to WordTheme.FRUITS, WordTheme.ANIMALS to WordTheme.TRANSPORT,
            WordTheme.CLOTHES to WordTheme.TRANSPORT, WordTheme.COUNTRIES to WordTheme.ANIMALS, WordTheme.COUNTRIES to WordTheme.FRUITS
        )

        /** Russian words with a second meaning that translates differently. */
        private val ambiguous = setOf("язык", "часы", "лук", "ключ", "перец", "нога", "рука", "палец", "метро", "мышь")

        /** A kiwi is a bird as well, and so is a turkey in English. */
        private val twoFaced = setOf("киви", "Турция")

        internal val wordsToRemember: List<Word> by lazy {
            listOf(WordTheme.ANIMALS, WordTheme.HOME, WordTheme.FRUITS, WordTheme.TRANSPORT).flatMap { it.words }.filter(::isEasyToHear)
        }

        private fun soundsLike(a: Word, b: Word) = PartyLanguage.entries.any { lang ->
            a.variants.getValue(lang).any { x -> b.variants.getValue(lang).any { AnswerMatcher.similarity(x, it) >= 0.5f } }
        }

        /** Words of two or three sounds are often lost by speech recognition, so no point depends on them. */
        internal fun isEasyToHear(word: Word) =
            word.variants.values.all { variants -> AnswerMatcher.fold(variants.first()).sumOf(String::length) >= 4 }
    }
}

enum class MathSign { PLUS, MINUS, TIMES }

/** Finds the things of a theme in free speech: «яблоки, э-э, груша и ещё лимоны». */
object WordCounter {
    private const val SAME = 0.75f
    private const val LONGEST_NAME = 3

    fun namedIn(said: String, theme: WordTheme, languages: Collection<PartyLanguage>): List<Word> {
        val tokens = AnswerMatcher.fold(said)
        val names = theme.words.flatMap { word ->
            languages.flatMap { word.variants.getValue(it) }.map { word to AnswerMatcher.fold(it).joinToString("") }
        }
        val found = linkedSetOf<Word>()
        var i = 0
        while (i < tokens.size) {
            var best: Triple<Word, Float, Int>? = null
            for (size in minOf(LONGEST_NAME, tokens.size - i) downTo 1) {
                val heard = tokens.subList(i, i + size).joinToString("")
                for ((word, name) in names) {
                    val likeness = likeness(heard, name)
                    if (likeness > (best?.second ?: 0f)) best = Triple(word, likeness, size)
                }
            }
            best?.let { found += it.first }
            i += best?.third ?: 1
        }
        return found.toList()
    }

    /** 0 unless it is the same word, perhaps in the plural or with a slip in a long one. */
    private fun likeness(heard: String, name: String): Float {
        if (heard == name) return 1f
        if (name.length <= 4) return if (name.length >= 3 && heard.startsWith(name) && heard.length - name.length <= 1) 0.9f else 0f
        return AnswerMatcher.likeness(heard, name).takeIf { it >= SAME } ?: 0f
    }
}
