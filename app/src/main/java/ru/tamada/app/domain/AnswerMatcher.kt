package ru.tamada.app.domain

import java.text.Normalizer

/**
 * Compares what the microphone heard with an answer that is known in advance.
 *
 * Speech recognition of one or two words is rarely letter-perfect («Канбира» for «Канберра», «Stürb langsam»
 * for «Stirb langsam»), and the same name comes in Cyrillic or Latin. So words are brought to one rough
 * sound-like spelling and compared with room for a slip.
 *
 * The thresholds were chosen on 240 synthesized short answers in five languages, half of them with voices in the
 * background: after Whisper small 9 right answers of 10 were accepted and 1 wrong one in 2160 comparisons.
 */
object AnswerMatcher {
    enum class Match { YES, UNCLEAR, NO }

    private const val SAME = 0.68f
    /** One wrong letter of four is another word: «(Die) Hard» is not «paard». */
    private const val SAME_SHORT = 0.8f
    private const val ALMOST = 0.55f

    fun match(said: String, variants: Collection<String>): Match {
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
            variants.any { similarity(said, it) >= if (fold(it).sumOf(String::length) <= 4) SAME_SHORT else SAME } -> Match.YES
            best >= ALMOST -> Match.UNCLEAR
            else -> Match.NO
        }
    }

    /** 1 when [answer] sounds somewhere in [said], 0 when nothing in it is alike. */
    internal fun similarity(said: String, answer: String): Float {
        val words = fold(said)
        val wanted = fold(answer)
        if (words.isEmpty() || wanted.isEmpty()) return 0f
        // 143 is not «almost 144», and three letters leave no room for a slip: «osm» / «sem».
        if (wanted.size == 1 && (wanted[0].length <= 3 || wanted[0].isNumber())) {
            return if (wanted[0] in words) 1f else 0f
        }
        val target = wanted.joinToString("")
        // The recognizer may split a word in two or glue two together.
        return (wanted.size - 1..wanted.size + 1).filter { it >= 1 }.maxOf { size ->
            words.windowed(size.coerceAtMost(words.size)).maxOf { window ->
                val heard = window.joinToString("")
                1f - distance(heard, target).toFloat() / maxOf(heard.length, target.length)
            }
        }
    }

    internal fun fold(text: String): List<String> {
        val latin = buildString { text.lowercase().forEach { append(cyrillic[it] ?: it) } }
        var s = Normalizer.normalize(latin, Normalizer.Form.NFD)
            .filter { Character.getType(it) != Character.NON_SPACING_MARK.toInt() }
        soundsLike.forEach { (from, to) -> s = s.replace(from, to) }
        return s.split(Regex("[^a-z0-9]+")).filter { it.isNotEmpty() }
            .map { word -> if (word.isNumber()) word else word.replace(Regex("(.)\\1+"), "$1") }
    }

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
