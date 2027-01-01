package ru.tamada.app.domain

import java.text.Normalizer

/** Lower-case words of a phrase without punctuation and diacritics, so «Ещё», "není" and "nie" compare safely. */
internal fun spokenWords(raw: String): List<String> {
    val folded = Normalizer.normalize(raw.lowercase().replace('й', '\u0001'), Normalizer.Form.NFD)
        .filter { Character.getType(it) != Character.NON_SPACING_MARK.toInt() }
        .replace('\u0001', 'й')
    return WORD.findAll(folded).map { it.value }.toList()
}

private val WORD = Regex("[\\p{L}\\p{N}]+")

enum class VoiceGameCommand { ROLL_ONE, ROLL_TWO, FLIP_COIN, NEXT_CARD, REVEAL_ANSWER }

/** What the owner orders through Raya: the same as the buttons of the live screen. */
enum class HostCommand { START, STOP, TOAST, OPEN_FLOOR, ADULT_GAME, KIDS_GAME, GIFTS, DANCE, MUSIC_ON, MUSIC_OFF, SILENCE }

/**
 * Recognises what a phrase heard at the table asks for.
 * Works on whole words: «культура» is not «ура», and «в следующем году» is not "next card".
 */
object VoiceIntents {

    private val throwVerbs = listOf("кин", "кид", "брос", "подбр", "подкин", "подкид", "метн", "кати", "roll", "flip", "toss")
    private val politeFillers = setOf(
        "давай", "давайте", "ну", "а", "и", "тогда", "тамада", "пожалуйста", "поехали", "пошли", "идем", "нам", "еще"
    )
    private val cardNouns = setOf(
        "вопрос", "карточка", "карточку", "карта", "карту", "раунд", "задание", "загадка", "загадку", "игра", "игру"
    )

    /**
     * @param asAnswer the phrase was spoken as an answer to a card: a bare «монета» is then an answer,
     *   and only an explicit «подбрось монету» is a command.
     */
    fun gameCommand(raw: String, asAnswer: Boolean = false): VoiceGameCommand? {
        val w = spokenWords(raw)
        if (w.isEmpty() || w.size > 6) return null
        val hasVerb = w.any { word -> throwVerbs.any { word.startsWith(it) } }
        val isOrder = hasVerb || (!asAnswer && w.size <= 2)

        val dice = w.firstOrNull { it.startsWith("кубик") || it == "кость" || it == "кости" }
        if (dice != null && isOrder) {
            val two = dice == "кубики" || dice == "кости" || w.any { it == "два" || it == "2" || it == "оба" }
            return if (two) VoiceGameCommand.ROLL_TWO else VoiceGameCommand.ROLL_ONE
        }
        val asksHeadsOrTails = "орел" in w && "решка" in w
        if (asksHeadsOrTails || (isOrder && w.any { it.startsWith("монет") })) return VoiceGameCommand.FLIP_COIN

        val core = w.filterNot { it in politeFillers }
        val next = core.firstOrNull()
        if (next != null && core.drop(1).all { it in cardNouns }) {
            if (next in goOn && core.size == 1) return VoiceGameCommand.NEXT_CARD
            if (next.startsWith("следующ")) return VoiceGameCommand.NEXT_CARD
            if (next in setOf("новый", "новая", "новую", "новое") && core.size > 1) return VoiceGameCommand.NEXT_CARD
        }

        if (w.any { it == "сдаюсь" || it == "сдаемся" } || w.joinToString(" ") in surrender) return VoiceGameCommand.REVEAL_ANSWER
        val asksAnswer = w.any { it in setOf("какой", "скажи", "покажи", "назови", "озвучь") }
        if (asksAnswer && "ответ" in w) return VoiceGameCommand.REVEAL_ANSWER
        return null
    }

    private val beginVerbs = setOf("начни", "начинай", "начинаем", "начнем", "запусти", "запускай", "открой", "открывай", "веди")
    private val endVerbs = setOf("закончи", "заканчивай", "заканчиваем", "заверши", "завершай", "завершаем", "останови", "закрой", "закрывай")
    private val onVerbs = setOf("включи", "включай", "поставь", "запусти", "заведи", "сыграй", "играй", "давай")
    private val offVerbs = setOf("выключи", "выключай", "останови", "убери", "заглуши", "отключи")
    private val announceVerbs = setOf("объяви", "объявляй", "скажи", "произнеси", "предложи", "устрой", "проведи", "давай", "сделай", "запусти", "начни")

    /** «Скажи Тамаде, пусть начнёт вечер», «попроси Тамаду включить музыку»: the verb of a retold order is not in its usual form. */
    private val retoldVerbs = mapOf(
        "начать" to "начни", "начнет" to "начни", "начинает" to "начинай", "открыть" to "открой", "откроет" to "открой",
        "закрыть" to "закрой", "закроет" to "закрой", "провести" to "проведи", "проведет" to "проведи", "поставить" to "поставь",
        "поставит" to "поставь", "сыграть" to "сыграй", "сыграет" to "сыграй", "сказать" to "скажи", "скажет" to "скажи",
        "сделать" to "сделай", "сделает" to "сделай", "убрать" to "убери", "уберет" to "убери", "помолчать" to "помолчи", "помолчит" to "помолчи"
    )

    private fun asOrder(verb: String) = retoldVerbs[verb]
        ?: listOf(verb.removeSuffix("ть"), verb.removeSuffix("т")).firstOrNull { it in beginVerbs || it in endVerbs || it in onVerbs || it in offVerbs || it in announceVerbs }
        ?: verb

    /** An order is short and begins with its verb: «объяви тост», «включи музыку». A talk about a toast is not one. */
    fun hostCommand(raw: String): HostCommand? {
        val w = spokenWords(raw).dropWhile { it == "ну" || it == "а" || it == "и" || it == "давай" || it == "пожалуйста" }
            .filterNot { it == "пожалуйста" || it == "нам" || it == "нашу" || it == "наш" }
        if (w.isEmpty() || w.size > 4 || "не" in w) return null
        fun has(vararg stems: String) = w.any { word -> stems.any { word.startsWith(it) } }
        val verb = asOrder(w.first())
        val isBare = w.size == 1
        return when {
            (verb in setOf("помолчи", "замолчи", "тихо", "тише", "молчи", "хватит") && w.size <= 2) -> HostCommand.SILENCE
            verb in endVerbs && has("вечер", "эфир", "праздник") -> HostCommand.STOP
            verb in beginVerbs && has("вечер", "эфир", "праздник") -> HostCommand.START
            verb in offVerbs && has("музык", "песн") -> HostCommand.MUSIC_OFF
            verb in onVerbs && has("музык") -> HostCommand.MUSIC_ON
            (isBare || verb in announceVerbs || verb in onVerbs) && has("танц", "потанцуем") -> HostCommand.DANCE
            (isBare || verb in announceVerbs) && has("тост") -> HostCommand.TOAST
            (isBare || verb in announceVerbs) && has("подарк", "подарок") -> HostCommand.GIFTS
            verb in announceVerbs && has("игр", "шарад", "конкурс") ->
                if (has("детск", "детей", "ребят", "ребен")) HostCommand.KIDS_GAME else HostCommand.ADULT_GAME
            w.take(2) == listOf("кто", "хочет") && has("слово", "сказать") -> HostCommand.OPEN_FLOOR
            verb in setOf("спроси", "дай", "дайте", "передай") && has("слово", "слова") -> HostCommand.OPEN_FLOOR
            else -> null
        }
    }

    private val goOn = setOf("дальше", "next", "dalsi", "weiter", "volgende")
    private val surrender = setOf(
        "i give up", "we give up", "vzdavam se", "vzdavam to", "vzdavame se", "ich gebe auf", "wir geben auf",
        "ik geef op", "ik geef het op", "we geven op", "we geven het op"
    )

    /** «Кто хочет сказать слово?» -> someone volunteers. */
    fun volunteersToSpeak(raw: String): Boolean {
        val w = spokenWords(raw)
        if (w.any { it in setOf("не", "нет", "никто", "потом", "позже") }) return false
        return w.any { it == "я" || it == "хочу" || it == "скажу" || it.startsWith("тост") || it.startsWith("подар") }
    }

    private val yesWords = setOf(
        "да", "ага", "угу", "верно", "правильно", "конечно", "точно", "именно",
        "yes", "yeah", "ja", "ano", "jo"
    )
    private val noWords = setOf("нет", "не", "неа", "никто", "no", "not", "nein", "nee", "ne")

    /** «Это вы, Виктор?» -> true for yes, false for no, null when the phrase answers neither. */
    fun confirmation(raw: String): Boolean? {
        val w = spokenWords(raw).take(8)
        val decisive = w.firstOrNull { it in yesWords || it in noWords }
        return when {
            decisive != null -> decisive in yesWords
            w.any { it == "я" || it == "хочу" } -> true
            else -> null
        }
    }

    private val closingPhrases = listOf(
        "ура", "выпьем", "до дна", "за вас", "за нас", "за всех", "за тебя", "с новым годом",
        "поднимем бокалы", "ваше здоровье", "на здоровье", "горько", "cheers", "prost", "proost", "na zdravi"
    ).map { it.split(" ") }

    /** A toast ends ON a closing phrase; «выпьем за вас, потому что…» in the middle does not end it. */
    fun endsToast(raw: String): Boolean {
        val w = spokenWords(raw)
        if (w.size <= 3 && w.lastOrNull() == "будем") return true
        return closingPhrases.any { phrase -> w.takeLast(phrase.size) == phrase }
    }

    /** The phrase without the wake word; blank when the guest only called the host. */
    fun withoutWakeWord(raw: String, wakeWords: List<String> = listOf("тамада", "ведущий")): String {
        val pattern = wakeWords.joinToString("|") { Regex.escape(it) }
        return raw.trim()
            .replace(Regex("^(?:(?:эй|слушай|окей|ок|привет)[\\s,]+)?(?:$pattern)(?![\\p{L}])[\\s,.!?—-]*", RegexOption.IGNORE_CASE), "")
            .trim()
    }
}
