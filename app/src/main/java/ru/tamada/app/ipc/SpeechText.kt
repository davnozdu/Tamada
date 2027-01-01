package ru.tamada.app.ipc

/** Prepares on-screen text for a speech engine: no emoji, markdown or language tags read aloud. */
object SpeechText {

    data class Segment(val text: String, val languageTag: String)

    private val knownTags = mapOf("RU" to "ru-RU", "EN" to "en-US", "CS" to "cs-CZ", "DE" to "de-DE", "NL" to "nl-NL")
    private val tagPattern = Regex("\\[(${knownTags.keys.joinToString("|")})]", RegexOption.IGNORE_CASE)

    /** Drops what an engine would spell out («звёздочка», «флаг России») and keeps the punctuation it breathes on. */
    fun clean(raw: String): String {
        val out = StringBuilder(raw.length)
        var i = 0
        while (i < raw.length) {
            val cp = raw.codePointAt(i)
            i += Character.charCount(cp)
            val isPictogram = when (Character.getType(cp).toByte()) {
                Character.OTHER_SYMBOL, Character.SURROGATE, Character.PRIVATE_USE, Character.FORMAT -> true
                else -> cp in 0xFE00..0xFE0F || cp in 0x1F3FB..0x1F3FF || cp == 0x20E3
            }
            when {
                isPictogram && cp != '№'.code && cp != '°'.code -> out.append(' ')
                cp == '*'.code || cp == '_'.code || cp == '`'.code || cp == '#'.code || cp == '•'.code -> out.append(' ')
                else -> out.appendCodePoint(cp)
            }
        }
        return out.toString()
            .replace(Regex("https?://\\S+"), " ")
            .replace(Regex("\\s*\\n+\\s*"), "\n")
            .replace(Regex("[ \\t]+"), " ")
            .replace(Regex(" +([,.!?;:])"), "$1")
            .trim()
    }

    /**
     * Splits «[RU] Привет / [EN] Hello» into segments with their own voice language.
     * Untagged text is matched by its script: Cyrillic is Russian, Latin is [latinLanguageTag].
     */
    fun segments(raw: String, latinLanguageTag: String = "en-US"): List<Segment> {
        val marks = tagPattern.findAll(raw).toList()
        if (marks.isEmpty()) return listOfNotNull(segment(raw, byScript(raw, latinLanguageTag)))
        val head = raw.substring(0, marks.first().range.first)
        val tagged = marks.mapIndexed { idx, mark ->
            val end = marks.getOrNull(idx + 1)?.range?.first ?: raw.length
            val body = raw.substring(mark.range.last + 1, end)
            segment(body, knownTags.getValue(mark.groupValues[1].uppercase()))
        }
        return (listOf(segment(head, byScript(head, latinLanguageTag))) + tagged).filterNotNull()
    }

    /** The marks are for the voice: one language is shown plainly, several go one under another. */
    fun forScreen(raw: String): String {
        val languages = tagPattern.findAll(raw).map { it.groupValues[1].uppercase() }.toSet()
        return if (languages.size <= 1) {
            raw.replace(Regex("${tagPattern.pattern}\\s*", RegexOption.IGNORE_CASE), "")
        } else {
            raw.replace(Regex("\\s+/\\s+(?=${tagPattern.pattern})", RegexOption.IGNORE_CASE), "\n")
        }
    }

    private fun segment(raw: String, tag: String): Segment? {
        val text = clean(raw).trim(' ', '/', '|', '\n')
        return if (text.any { it.isLetterOrDigit() }) Segment(text, tag) else null
    }

    private fun byScript(text: String, latinLanguageTag: String): String {
        val cyrillic = text.count { it in '\u0400'..'\u04FF' }
        val latin = text.count { it in 'a'..'z' || it in 'A'..'Z' || it in '\u00C0'..'\u024F' }
        return if (latin > cyrillic) latinLanguageTag else "ru-RU"
    }
}
