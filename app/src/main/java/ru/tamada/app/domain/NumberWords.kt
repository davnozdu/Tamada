package ru.tamada.app.domain

/** Numbers up to 199 as they are said in the languages of the app. */
object NumberWords {
    private const val MAX = 199

    /** All the ways to say [n]; the first one is for the host. */
    fun of(n: Int, lang: PartyLanguage): List<String> {
        require(n in 0..MAX)
        if (n < 100) return below100(n, lang)
        val (names, and) = hundred.getValue(lang)
        if (n == 100) return names.map(String::trim)
        return listOf("", and).distinct().flatMap { link -> names.flatMap { h -> below100(n - 100, lang).map { h + link + it } } }
    }

    /** Every number named in [text], in digits or in words: «17 плюс двадцать пять — сорок два» gives 17, 25, 42. */
    fun saidIn(text: String, languages: Collection<PartyLanguage>): List<Int> {
        val tokens = AnswerMatcher.fold(text)
        // A number or, as null, the word between numbers.
        val found = mutableListOf<Pair<Int?, String>>()
        var i = 0
        while (i < tokens.size) {
            // The longest match wins: «двадцать пять» is not 20. The recognizer may also cut one word into several.
            val size = (minOf(LONGEST, tokens.size - i) downTo 1).firstOrNull { valueOf(tokens.subList(i, i + it), languages) != null }
            found += (size?.let { valueOf(tokens.subList(i, i + it), languages) }) to tokens[i]
            i += size ?: 1
        }
        return joined(found, languages.mapNotNull { unitsFirst[it] }.flatten().toSet())
    }

    /** Recognizers write one number half in digits: «Девяносто 4», «42 en veertig», «7 en vijftig». */
    private fun joined(parts: List<Pair<Int?, String>>, links: Set<String>): List<Int> {
        val numbers = mutableListOf<Int>()
        var i = 0
        while (i < parts.size) {
            val n = parts[i].first
            val next = parts.getOrNull(i + 1)
            val afterNext = parts.getOrNull(i + 2)?.first
            when {
                n == null -> i++
                n % 100 == 0 && n > 0 && next?.first in 1..99 || n in 20..90 && n % 10 == 0 && next?.first in 1..9 -> {
                    numbers += n + next!!.first!!
                    i += 2
                }
                next != null && next.first == null && next.second in links && afterNext in tens &&
                    n % 10 != 0 && (n < 10 || n - n % 10 == afterNext) -> {
                    numbers += afterNext!! + n % 10
                    i += 3
                }
                else -> {
                    numbers += n
                    i++
                }
            }
        }
        return numbers
    }

    private val tens = (20..90 step 10).toSet()

    /** «Two and forty»: what stands between the units and the tens, folded, with the slips of the recognizer. */
    private val unitsFirst = mapOf(
        PartyLanguage.NL to listOf("en", "of"), PartyLanguage.DE to listOf("und", "unt"), PartyLanguage.CS to listOf("a")
    )

    private fun valueOf(tokens: List<String>, languages: Collection<PartyLanguage>): Int? {
        if (tokens.size == 1 && tokens[0].all(Char::isDigit)) return tokens[0].toIntOrNull()
        val said = glue(tokens)
        return languages.firstNotNullOfOrNull { values.getValue(it)[said] }
    }

    private fun below100(n: Int, lang: PartyLanguage): List<String> {
        val (small, tens) = names.getValue(lang)
        if (n < 20) return small[n].split("|")
        val ten = tens[n / 10 - 2]
        if (n % 10 == 0) return listOf(ten)
        val units = small[n % 10].split("|")
        return when (lang) {
            PartyLanguage.RU, PartyLanguage.EN -> units.map { "$ten $it" }
            PartyLanguage.CS -> units.map { "$ten $it" } + units.map { "${it}a$ten" }
            PartyLanguage.DE -> listOf((if (n % 10 == 1) "ein" else units[0]) + "und" + ten)
            PartyLanguage.NL -> listOf((if (n % 10 == 1) "een" else units[0]) + (if (units[0].endsWith("e")) "ën" else "en") + ten)
        }
    }

    /** The names of a hundred and the «and» that may follow. */
    private val hundred = mapOf(
        PartyLanguage.RU to (listOf("сто ") to ""),
        PartyLanguage.EN to (listOf("one hundred ", "a hundred ", "hundred ") to "and "),
        PartyLanguage.CS to (listOf("sto ") to ""),
        PartyLanguage.DE to (listOf("hundert", "einhundert") to "und"),
        PartyLanguage.NL to (listOf("honderd", "eenhonderd") to "en")
    )

    private val names: Map<PartyLanguage, Pair<List<String>, List<String>>> = mapOf(
        PartyLanguage.RU to names(
            "ноль,один|одна|одно,два|две,три,четыре,пять,шесть,семь,восемь,девять,десять,одиннадцать,двенадцать,тринадцать,четырнадцать,пятнадцать,шестнадцать,семнадцать,восемнадцать,девятнадцать",
            "двадцать,тридцать,сорок,пятьдесят,шестьдесят,семьдесят,восемьдесят,девяносто"
        ),
        PartyLanguage.EN to names(
            "zero,one,two,three,four,five,six,seven,eight,nine,ten,eleven,twelve,thirteen,fourteen,fifteen,sixteen,seventeen,eighteen,nineteen",
            "twenty,thirty,forty,fifty,sixty,seventy,eighty,ninety"
        ),
        PartyLanguage.CS to names(
            "nula,jedna|jeden|jedno,dva|dvě,tři,čtyři,pět,šest,sedm,osm,devět,deset,jedenáct,dvanáct,třináct,čtrnáct,patnáct,šestnáct,sedmnáct,osmnáct,devatenáct",
            "dvacet,třicet,čtyřicet,padesát,šedesát,sedmdesát,osmdesát,devadesát"
        ),
        PartyLanguage.DE to names(
            "null,eins,zwei,drei,vier,fünf,sechs,sieben,acht,neun,zehn,elf,zwölf,dreizehn,vierzehn,fünfzehn,sechzehn,siebzehn,achtzehn,neunzehn",
            "zwanzig,dreißig,vierzig,fünfzig,sechzig,siebzig,achtzig,neunzig"
        ),
        PartyLanguage.NL to names(
            "nul,een,twee,drie,vier,vijf,zes,zeven,acht,negen,tien,elf,twaalf,dertien,veertien,vijftien,zestien,zeventien,achttien,negentien",
            "twintig,dertig,veertig,vijftig,zestig,zeventig,tachtig,negentig"
        )
    )

    /** «acht tien» and «achttien» are one and the same. */
    private fun glue(words: List<String>) = words.joinToString("").replace(Regex("(.)\\1+"), "$1")

    private fun names(small: String, tens: String) = small.split(",") to tens.split(",")

    private val values: Map<PartyLanguage, Map<String, Int>> by lazy {
        PartyLanguage.entries.associateWith { lang ->
            buildMap {
                for (n in 0..MAX) {
                    // «Een» is also the Dutch article.
                    if (n == 1 && lang == PartyLanguage.NL) continue
                    of(n, lang).forEach { putIfAbsent(glue(AnswerMatcher.fold(it)), n) }
                }
            }
        }
    }

    /** «one hundred and forty two», or a compound the recognizer has cut up. */
    private const val LONGEST = 5
}
