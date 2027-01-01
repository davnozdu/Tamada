package ru.tamada.app.domain

import java.text.Normalizer

/**
 * Compares what the microphone heard with an answer that is known in advance.
 *
 * Speech recognition of one or two words is rarely letter-perfect («Канбира» for «Канберра», «Stürb langsam»
 * for «Stirb langsam»), and the same name comes in Cyrillic or Latin. So words are brought to one rough
 * sound-like spelling and compared with room for a slip.
 *
 * The thresholds were chosen on synthesized short answers in five languages, heard by TinyASR: see
 * docs/PROJECT_MEMORY.md for the numbers.
 */
object AnswerMatcher {
    enum class Match { YES, UNCLEAR, NO }

    private const val SAME = 0.68f
    /** One wrong letter of four is another word: «(Die) Hard» is not «paard». */
    private const val SAME_SHORT = 0.8f
    private const val ALMOST = 0.55f

    /** @param isForeign the variants are in languages nobody is playing in, so a likeness is more often a chance */
    fun match(said: String, variants: Collection<String>, isForeign: Boolean = false): Match {
        val best = variants.maxOfOrNull { similarity(said, it) } ?: 0f
        // «1988» and «девяносто восьмой» are close to the right year in letters only, so numbers get no allowance.
        if (variants.any { it.isNumber() }) {
            val words = fold(said)
            return when {
                variants.any { wanted -> fold(wanted).let { it.isNotEmpty() && words.containsAll(it) } } -> Match.YES
                words.none { it.isNumber() } && best >= ALMOST -> Match.UNCLEAR
                else -> Match.NO
            }
        }
        return when {
            variants.any { similarity(said, it) >= if (withoutArticles(fold(it)).sumOf(String::length) <= 4 || isForeign) SAME_SHORT else SAME } -> Match.YES
            best >= ALMOST -> Match.UNCLEAR
            else -> Match.NO
        }
    }

    /** 1 when [answer] sounds somewhere in [said], 0 when nothing in it is alike. */
    internal fun similarity(said: String, answer: String): Float {
        // «Het paard» is more like «гепард» than «paard» is.
        val words = withoutArticles(fold(said))
        val wanted = withoutArticles(fold(answer))
        if (words.isEmpty() || wanted.isEmpty()) return 0f
        // 143 is not «almost 144», and three letters leave no room for a slip: «osm» / «sem».
        if (wanted.size == 1 && (wanted[0].length <= 3 || wanted[0].isNumber())) {
            return if (wanted[0] in words) 1f else 0f
        }
        val target = wanted.joinToString("")
        // The recognizer may split a word in two or glue two together.
        return (wanted.size - 1..wanted.size + 1).filter { it >= 1 }.maxOf { size ->
            words.windowed(size.coerceAtMost(words.size)).maxOf { window ->
                likeness(window.joinToString(""), target)
            }
        }
    }

    /** Whether two folded words are the same one, give or take a slip of the recognizer. */
    internal fun isSameWord(a: String, b: String): Boolean = likeness(a, b) >= if (minOf(a.length, b.length) <= 4) SAME_SHORT else SAME

    /** How much of a whole phrase has been said, letter by letter: 0 to 1. */
    internal fun soundAlike(said: String, phrase: String): Float = likeness(fold(said).joinToString(""), fold(phrase).joinToString(""))

    /** Of two folded words. */
    internal fun likeness(a: String, b: String): Float = 1f - distance(a, b).toFloat() / maxOf(a.length, b.length, 1)

    internal fun fold(text: String): List<String> {
        val latin = buildString { text.lowercase().forEach { append(cyrillic[it] ?: it) } }
        var s = Normalizer.normalize(latin, Normalizer.Form.NFD)
            .filter { Character.getType(it) != Character.NON_SPACING_MARK.toInt() }
        soundsLike.forEach { (from, to) -> s = s.replace(from, to) }
        return s.split(Regex("[^a-z0-9]+")).filter { it.isNotEmpty() }
            .map { word -> if (word.isNumber()) word else word.replace(Regex("(.)\\1+"), "$1") }
    }

    private fun withoutArticles(words: List<String>) = words.filter { it !in articles }.ifEmpty { words }

    /** Folded; without «die», because of «Die Hard». */
    private val articles by lazy { listOf("the", "a", "an", "der", "das", "ein", "eine", "de", "het", "een").flatMap(::fold).toSet() }

    private fun String.isNumber() = isNotEmpty() && all(Char::isDigit)

    private val cyrillic: Map<Char, String> =
        "абвгдеёжзийклмнопрстуфхцчшщъыьэюя".toList().zip(
            listOf(
                "a", "b", "v", "g", "d", "e", "e", "z", "z", "i", "i", "k", "l", "m", "n", "o", "p", "r", "s", "t", "u",
                "f", "h", "c", "c", "s", "s", "", "i", "", "e", "u", "a"
            )
        ).toMap()

    private val soundsLike = listOf(
        "ß" to "ss", "sch" to "s", "sh" to "s", "ch" to "h", "ck" to "k", "ph" to "f", "th" to "t", "oe" to "o",
        "q" to "k", "c" to "k", "w" to "v", "y" to "i", "x" to "ks"
    )

    private fun distance(a: String, b: String): Int {
        var previous = IntArray(b.length + 1) { it }
        a.forEachIndexed { i, x ->
            val row = IntArray(b.length + 1)
            row[0] = i + 1
            b.forEachIndexed { j, y ->
                row[j + 1] = minOf(previous[j + 1] + 1, row[j] + 1, previous[j] + if (x == y) 0 else 1)
            }
            previous = row
        }
        return previous[b.length]
    }
}
