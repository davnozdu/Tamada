package ru.tamada.app.domain

import ru.tamada.app.domain.PartyLanguage.CS
import ru.tamada.app.domain.PartyLanguage.DE
import ru.tamada.app.domain.PartyLanguage.EN
import ru.tamada.app.domain.PartyLanguage.NL
import ru.tamada.app.domain.PartyLanguage.RU

/** What the host says around a multilingual round, in the language of whoever is playing. */
object PolyglotPhrases {
    fun believeOrNot(lang: PartyLanguage, statement: String) = when (lang) {
        RU -> "Верю или не верю: $statement"
        EN -> "True or false: $statement"
        CS -> "Pravda, nebo lež: $statement"
        DE -> "Wahr oder falsch? $statement"
        NL -> "Waar of niet waar: $statement"
    }

    fun yourTurn(lang: PartyLanguage, name: String) = when (lang) {
        RU -> "Отвечает $name!"
        EN -> "$name, your turn!"
        CS -> "Na řadě je $name!"
        DE -> "$name ist dran!"
        NL -> "$name is aan de beurt!"
    }

    fun right(lang: PartyLanguage) = when (lang) {
        RU -> "Верно!"
        EN -> "Correct!"
        CS -> "Správně!"
        DE -> "Richtig!"
        NL -> "Goed!"
    }

    fun wrong(lang: PartyLanguage) = when (lang) {
        RU -> "Мимо!"
        EN -> "Not quite!"
        CS -> "Vedle!"
        DE -> "Leider nicht!"
        NL -> "Helaas niet!"
    }

    fun sayAgain(lang: PartyLanguage) = when (lang) {
        RU -> "Не расслышал. Повтори, пожалуйста!"
        EN -> "I didn't catch that. Please say it again!"
        CS -> "Neslyšel jsem dobře. Zopakuj to, prosím!"
        DE -> "Das habe ich nicht verstanden. Bitte noch einmal!"
        NL -> "Dat heb ik niet verstaan. Zeg het nog eens!"
    }

    fun alreadyAnswered(lang: PartyLanguage) = when (lang) {
        RU -> "Ответ на эту карточку уже прозвучал. Скажи «дальше» — и поехали!"
        EN -> "This one has already been answered. Say “next” and off we go!"
        CS -> "Odpověď už zazněla. Řekni „další“ a jedeme!"
        DE -> "Die Antwort ist schon gefallen. Sag „weiter“, und los geht's!"
        NL -> "Het antwoord is al gegeven. Zeg ‘volgende’ en we gaan door!"
    }

    fun rolled(lang: PartyLanguage, dice: List<Int>): String {
        val (a, b) = dice.first() to dice.last()
        if (dice.size == 1) return when (lang) {
            RU -> "Бросаю кубик… Выпало: $a!"
            EN -> "Rolling the die… It is $a!"
            CS -> "Házím kostkou… Padlo: $a!"
            DE -> "Ich würfle… Es ist eine $a!"
            NL -> "Ik gooi de dobbelsteen… Het is $a!"
        }
        val double = if (a != b) "" else when (lang) {
            RU -> " Дубль!"
            EN -> " A double!"
            CS -> " Dvojice!"
            DE -> " Ein Pasch!"
            NL -> " Dubbel!"
        }
        return when (lang) {
            RU -> "Бросаю два кубика… Выпало: $a и $b, в сумме ${a + b}!"
            EN -> "Rolling two dice… $a and $b, ${a + b} in total!"
            CS -> "Házím dvěma kostkami… Padlo: $a a $b, dohromady ${a + b}!"
            DE -> "Ich werfe zwei Würfel… $a und $b, zusammen ${a + b}!"
            NL -> "Ik gooi twee dobbelstenen… $a en $b, samen ${a + b}!"
        } + double
    }

    fun coin(lang: PartyLanguage, isHeads: Boolean) = when (lang) {
        RU -> if (isHeads) "Подбрасываю монетку… Орёл!" else "Подбрасываю монетку… Решка!"
        EN -> if (isHeads) "Flipping a coin… Heads!" else "Flipping a coin… Tails!"
        CS -> if (isHeads) "Házím mincí… Panna!" else "Házím mincí… Orel!"
        DE -> if (isHeads) "Ich werfe eine Münze… Kopf!" else "Ich werfe eine Münze… Zahl!"
        NL -> if (isHeads) "Ik gooi een munt op… Kop!" else "Ik gooi een munt op… Munt!"
    }

    /** @param spokenIn the language of the answer itself when it is not [lang]; the voice changes for it */
    fun answer(lang: PartyLanguage, text: PolyglotText, spokenIn: PartyLanguage? = null): String {
        val answer = text.answers[lang]?.firstOrNull().orEmpty()
        val said = if (spokenIn == null || spokenIn == lang) answer else "[${spokenIn.code.uppercase()}] $answer"
        return when (text.rule) {
            is AnswerRule.Belief -> if (text.rule.isTrue) {
                when (lang) {
                    RU -> "Это правда! $said"
                    EN -> "It is true! $said"
                    CS -> "Je to pravda! $said"
                    DE -> "Das ist wahr! $said"
                    NL -> "Het is waar! $said"
                }
            } else {
                when (lang) {
                    RU -> "Это неправда! $said"
                    EN -> "It is false! $said"
                    CS -> "Je to lež! $said"
                    DE -> "Das ist falsch! $said"
                    NL -> "Het is niet waar! $said"
                }
            }
            is AnswerRule.ManyOf -> when (lang) {
                RU -> "Например: $said."
                EN -> "For example: $said."
                CS -> "Například: $said."
                DE -> "Zum Beispiel: $said."
                NL -> "Bijvoorbeeld: $said."
            }
            else -> when (lang) {
                RU -> "Ответ: $said."
                EN -> "The answer: $said."
                CS -> "Odpověď: $said."
                DE -> "Die Antwort: $said."
                NL -> "Het antwoord: $said."
            }
        }
    }

    fun nameMany(lang: PartyLanguage, things: String, goal: Int, seconds: Int) = when (lang) {
        RU -> "Назови как можно больше $things. Цель: $goal. На всё $seconds секунд, время пойдёт с нажатия на микрофон!"
        EN -> "Name as many $things as you can. The goal is $goal. You have $seconds seconds, starting when you tap the microphone!"
        CS -> "Vyjmenuj co nejvíc $things. Cíl: $goal. Máš $seconds sekund, čas běží od stisknutí mikrofonu!"
        DE -> "Nenne so viele $things wie möglich. Das Ziel: $goal. Du hast $seconds Sekunden, sobald du auf das Mikrofon tippst!"
        NL -> "Noem zoveel mogelijk $things. Het doel is $goal. Je hebt $seconds seconden vanaf het moment dat je op de microfoon tikt!"
    }

    fun counted(lang: PartyLanguage, count: Int, things: List<String>): String {
        val list = if (things.isEmpty()) "." else ": ${things.joinToString(", ")}."
        return when (lang) {
            RU -> "Засчитано: $count$list"
            EN -> "I counted $count$list"
            CS -> "Uznáno: $count$list"
            DE -> "Gezählt: $count$list"
            NL -> "Geteld: $count$list"
        }
    }

    fun remember(lang: PartyLanguage, count: Int) = when (lang) {
        RU -> "Запомни слова и повтори по порядку. Всего их $count."
        EN -> "Remember $count words and repeat them in order."
        CS -> "Zapamatuj si slova a zopakuj je ve stejném pořadí. Počet slov: $count."
        DE -> "Merke dir $count Wörter und wiederhole sie in derselben Reihenfolge."
        NL -> "Onthoud $count woorden en herhaal ze in dezelfde volgorde."
    }

    fun oddOne(lang: PartyLanguage, words: List<String>): String {
        val list = words.joinToString(", ")
        return when (lang) {
            RU -> "Что здесь лишнее: $list?"
            EN -> "Which one does not belong: $list?"
            CS -> "Co sem nepatří: $list?"
            DE -> "Was passt nicht dazu: $list?"
            NL -> "Wat hoort er niet bij: $list?"
        }
    }

    fun howMuch(lang: PartyLanguage, a: Int, sign: MathSign, b: Int): String {
        val (question, signs) = when (lang) {
            RU -> "Сколько будет" to listOf("плюс", "минус", "умножить на")
            EN -> "What is" to listOf("plus", "minus", "times")
            CS -> "Kolik je" to listOf("plus", "minus", "krát")
            DE -> "Wie viel ist" to listOf("plus", "minus", "mal")
            NL -> "Hoeveel is" to listOf("plus", "min", "keer")
        }
        return "$question $a ${signs[sign.ordinal]} $b?"
    }

    fun translate(lang: PartyLanguage, word: String, target: PartyLanguage): String {
        val name = languageNames.getValue(lang)[target.ordinal]
        return when (lang) {
            RU -> "Как сказать $name «$word»?"
            EN -> "How do you say “$word” in $name?"
            CS -> "Jak se řekne $name „$word“?"
            DE -> "Was heißt „$word“ auf $name?"
            NL -> "Hoe zeg je ‘$word’ in het $name?"
        }
    }

    /** In the order of [PartyLanguage]. */
    private val languageNames = mapOf(
        RU to listOf("по-русски", "по-английски", "по-чешски", "по-немецки", "по-нидерландски"),
        EN to listOf("Russian", "English", "Czech", "German", "Dutch"),
        CS to listOf("rusky", "anglicky", "česky", "německy", "nizozemsky"),
        DE to listOf("Russisch", "Englisch", "Tschechisch", "Deutsch", "Niederländisch"),
        NL to listOf("Russisch", "Engels", "Tsjechisch", "Duits", "Nederlands")
    )

    fun finishProverb(lang: PartyLanguage, beginning: String) = when (lang) {
        RU -> "Закончи пословицу: $beginning…"
        EN -> "Finish the proverb: $beginning…"
        CS -> "Dokonči přísloví: $beginning…"
        DE -> "Beende das Sprichwort: $beginning…"
        NL -> "Maak het spreekwoord af: $beginning…"
    }

    fun sayTwister(lang: PartyLanguage, twister: String) = when (lang) {
        RU -> "Повтори скороговорку быстро и чисто: $twister"
        EN -> "Say this tongue twister fast and clearly: $twister"
        CS -> "Řekni jazykolam rychle a zřetelně: $twister"
        DE -> "Sprich den Zungenbrecher schnell und deutlich: $twister"
        NL -> "Zeg deze tongbreker snel en duidelijk: $twister"
    }

    fun accuracy(lang: PartyLanguage, percent: Int) = when (lang) {
        RU -> "Точность: $percent процентов."
        EN -> "Accuracy: $percent percent."
        CS -> "Přesnost: $percent procent."
        DE -> "Genauigkeit: $percent Prozent."
        NL -> "Nauwkeurigheid: $percent procent."
    }

    fun contestWonBy(lang: PartyLanguage, winner: String) = when (lang) {
        RU -> "Очко получает $winner!"
        EN -> "The point goes to $winner!"
        CS -> "Bod získává $winner!"
        DE -> "Der Punkt geht an $winner!"
        NL -> "Het punt gaat naar $winner!"
    }

    fun draw(lang: PartyLanguage) = when (lang) {
        RU -> "Ничья! Никто не получает очка."
        EN -> "It is a draw! Nobody gets the point."
        CS -> "Remíza! Nikdo nezískává bod."
        DE -> "Unentschieden! Niemand bekommt den Punkt."
        NL -> "Gelijkspel! Niemand krijgt het punt."
    }

    /** The score of a team against the phone after a point. */
    fun point(lang: PartyLanguage, toTeam: Boolean, team: Int, phone: Int) = when (lang) {
        RU -> if (toTeam) "Очко вашей команде! Счёт $team : $phone." else "Очко телефону! Счёт $team : $phone."
        EN -> if (toTeam) "A point for your team! The score is $team : $phone." else "A point for the phone! The score is $team : $phone."
        CS -> if (toTeam) "Bod pro váš tým! Skóre je $team : $phone." else "Bod pro telefon! Skóre je $team : $phone."
        DE -> if (toTeam) "Ein Punkt für euer Team! Es steht $team : $phone." else "Ein Punkt für das Handy! Es steht $team : $phone."
        NL -> if (toTeam) "Een punt voor jullie team! De stand is $team : $phone." else "Een punt voor de telefoon! De stand is $team : $phone."
    }

    fun teamResult(lang: PartyLanguage, team: Int, phone: Int) = when (lang) {
        RU -> "Финал игры! Счёт $team : $phone. " + when {
            team > phone -> "Поздравляю, вы обыграли телефон!"
            team < phone -> "Победил телефон, но в следующий раз вы точно возьмёте реванш!"
            else -> "Боевая ничья, отличная партия!"
        }
        EN -> "Game over! The score is $team : $phone. " + when {
            team > phone -> "Congratulations, you have beaten the phone!"
            team < phone -> "The phone wins, but you will get your revenge next time!"
            else -> "It is a draw. Well played!"
        }
        CS -> "Konec hry! Skóre je $team : $phone. " + when {
            team > phone -> "Gratuluji, porazili jste telefon!"
            team < phone -> "Vyhrál telefon, ale příště mu to určitě vrátíte!"
            else -> "Je to remíza, skvělá hra!"
        }
        DE -> "Das Spiel ist aus! Es steht $team : $phone. " + when {
            team > phone -> "Glückwunsch, ihr habt das Handy geschlagen!"
            team < phone -> "Das Handy gewinnt, aber beim nächsten Mal klappt die Revanche!"
            else -> "Unentschieden, tolles Spiel!"
        }
        NL -> "Het spel is afgelopen! De stand is $team : $phone. " + when {
            team > phone -> "Gefeliciteerd, jullie hebben de telefoon verslagen!"
            team < phone -> "De telefoon wint, maar de volgende keer nemen jullie revanche!"
            else -> "Gelijkspel, goed gespeeld!"
        }
    }

    /** @param table everybody with their points, the best first */
    fun playersResult(lang: PartyLanguage, table: List<Pair<String, Int>>): String {
        val best = table.maxOf { it.second }
        val winners = table.filter { it.second == best }.joinToString(", ") { it.first }
        val isOne = table.count { it.second == best } == 1
        val points = table.joinToString(", ") { "${it.first} — ${it.second}" }
        return when (lang) {
            RU -> if (isOne) "Игра окончена! Победитель: $winners. Итоги: $points." else "Игра окончена! Победила дружба, впереди: $winners. Итоги: $points."
            EN -> if (isOne) "Game over! The winner is $winners. The results: $points." else "Game over! It is a tie between $winners. The results: $points."
            CS -> if (isOne) "Konec hry! Vítězem je $winners. Výsledky: $points." else "Konec hry! Vedení si dělí $winners. Výsledky: $points."
            DE -> if (isOne) "Das Spiel ist aus! Gewonnen hat $winners. Die Ergebnisse: $points." else "Das Spiel ist aus! Gleichstand zwischen $winners. Die Ergebnisse: $points."
            NL -> if (isOne) "Het spel is afgelopen! De winnaar is $winners. De uitslag: $points." else "Het spel is afgelopen! Gelijke stand tussen $winners. De uitslag: $points."
        }
    }

    /** One line for the table: plain in one language, marked for the voice when there are several. */
    fun inEach(languages: List<PartyLanguage>, text: (PartyLanguage) -> String): String =
        if (languages.size == 1) "[${languages[0].code.uppercase()}] " + text(languages[0])
        else languages.joinToString(" / ") { "[${it.code.uppercase()}] " + text(it) }
}
