package ru.tamada.app.domain

/** Turns LLM replies into game rounds, tolerating list markers, tables and "Ответ:" prefixes. */
object RoundParser {

    data class Round(val prompt: String, val answer: String?)

    // "1. ", "2) ", "- " — but not "1912 год…" or "1.5 литра", where the digits belong to the question.
    private val listMarker = Regex("^(?:[*•]+\\s*|[-–]+\\s+|\\d{1,3}[.)]\\s+)+")
    private val answerLabel = Regex("^(?:ответ|answer|odpověď|antwort|antwoord)\\s*[:：-]\\s*", RegexOption.IGNORE_CASE)
    private val questionLabel = Regex("^(?:вопрос|задание|question)\\s*[:：-]\\s*", RegexOption.IGNORE_CASE)

    private fun clean(line: String) = line.replace("**", "").trim().trim('|').trim().replace(listMarker, "").trim()

    /** One round per line: «ВОПРОС | ОТВЕТ». */
    fun parsePack(reply: String): List<Round> = reply.lines()
        .map(::clean)
        .filter { it.length > 10 && it.any(Char::isLetter) }
        .filterNot { it.endsWith(":") && '|' !in it } // "Вот 20 раундов:"
        .map { line ->
            val parts = line.split("|").map { it.trim() }
            Round(
                prompt = parts[0].replace(questionLabel, ""),
                answer = parts.getOrNull(1)?.replace(answerLabel, "")?.ifBlank { null }
            )
        }
        .filter { it.prompt.isNotBlank() && !it.prompt.equals("вопрос", ignoreCase = true) }

    /** A single round: the question (possibly on several lines, one per language), then «Ответ: …». */
    fun parseSingle(reply: String): Round {
        val lines = reply.lines().map(::clean).filter { it.isNotBlank() }
        if (lines.isEmpty()) return Round(reply.trim(), null)
        val answerAt = lines.indexOfFirst { answerLabel.containsMatchIn(it) }
        val promptEnd = if (answerAt > 0) answerAt else 1
        return Round(
            prompt = lines.take(promptEnd).joinToString(" ").replace(questionLabel, ""),
            answer = lines.drop(promptEnd).joinToString(" ").replace(answerLabel, "").trim().ifBlank { null }
        )
    }
}
