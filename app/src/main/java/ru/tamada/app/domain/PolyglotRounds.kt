package ru.tamada.app.domain

import ru.tamada.app.domain.PartyLanguage.CS
import ru.tamada.app.domain.PartyLanguage.DE
import ru.tamada.app.domain.PartyLanguage.EN
import ru.tamada.app.domain.PartyLanguage.NL
import ru.tamada.app.domain.PartyLanguage.RU

/** The same round in every language of the app. Accepted answers are listed, so it is judged without any AI. */
data class PolyglotText(
    val prompts: Map<PartyLanguage, String>,
    /** The first variant of each language is the one that is read aloud. */
    val answers: Map<PartyLanguage, List<String>>,
    /** For «Верю — не верю»: whether the statement is true. */
    val isTrue: Boolean? = null
) {
    val allAnswers: List<String> by lazy { answers.values.flatten().distinct() }
}

/** Rounds for one to three players who may all speak different languages; they need neither internet nor AI. */
object PolyglotRounds {

    fun cards(languages: List<PartyLanguage>): List<GameCard> = rounds.map { it.inLanguages(languages) }

    private fun quiz(id: String, category: GameCategory, prompts: List<String>, answers: List<String>) = GameCard(
        id = "poly_$id",
        category = category,
        prompt = "",
        polyglot = PolyglotText(byLanguage(prompts), byLanguage(answers).mapValues { (_, v) -> v.split("|") })
    )

    private fun belief(id: String, isTrue: Boolean, statements: List<String>, facts: List<String>) = GameCard(
        id = "poly_$id",
        category = GameCategory.TRUTH_OR_FAKE,
        prompt = "",
        polyglot = PolyglotText(
            prompts = byLanguage(statements).mapValues { (lang, text) -> PolyglotPhrases.believeOrNot(lang, text) },
            answers = byLanguage(facts).mapValues { (_, v) -> listOf(v) },
            isTrue = isTrue
        )
    )

    /** Texts go in the order RU, EN, CS, DE, NL. */
    private fun byLanguage(texts: List<String>): Map<PartyLanguage, String> {
        require(texts.size == order.size)
        return order.zip(texts).toMap()
    }

    private val order = listOf(RU, EN, CS, DE, NL)

    private val trivia = GameCategory.SOLO_TRIVIA
    private val movie = GameCategory.GUESS_MOVIE
    private val clues = GameCategory.THREE_CLUES

    val rounds: List<GameCard> = listOf(
        quiz(
            "saturn", trivia,
            listOf("Какая планета известна своими яркими кольцами?", "Which planet is famous for its bright rings?", "Která planeta je známá svými jasnými prstenci?", "Welcher Planet ist für seine hellen Ringe bekannt?", "Welke planeet staat bekend om zijn heldere ringen?"),
            listOf("Сатурн", "Saturn", "Saturn", "Saturn", "Saturnus")
        ),
        quiz(
            "canberra", trivia,
            listOf("Какой город — столица Австралии?", "What is the capital of Australia?", "Jaké je hlavní město Austrálie?", "Wie heißt die Hauptstadt von Australien?", "Wat is de hoofdstad van Australië?"),
            listOf("Канберра", "Canberra", "Canberra", "Canberra", "Canberra")
        ),
        quiz(
            "planets", trivia,
            listOf("Сколько планет в Солнечной системе?", "How many planets are there in the Solar System?", "Kolik planet má Sluneční soustava?", "Wie viele Planeten hat unser Sonnensystem?", "Hoeveel planeten heeft ons zonnestelsel?"),
            listOf("Восемь|8", "Eight|8", "Osm|8", "Acht|8", "Acht|8")
        ),
        quiz(
            "green", trivia,
            listOf("Какой цвет получится, если смешать синюю и жёлтую краску?", "What colour do you get when you mix blue and yellow paint?", "Jaká barva vznikne smícháním modré a žluté?", "Welche Farbe entsteht, wenn man Blau und Gelb mischt?", "Welke kleur krijg je als je blauwe en gele verf mengt?"),
            listOf("Зелёный", "Green", "Zelená", "Grün", "Groen")
        ),
        quiz(
            "wall", trivia,
            listOf("В каком году пала Берлинская стена?", "In which year did the Berlin Wall fall?", "Ve kterém roce padla Berlínská zeď?", "In welchem Jahr fiel die Berliner Mauer?", "In welk jaar viel de Berlijnse Muur?"),
            listOf(
                "В 1989 году|1989|тысяча девятьсот восемьдесят девятый|восемьдесят девятый", "1989|nineteen eighty nine|eighty nine",
                "V roce 1989|1989|devatenáct set osmdesát devět|tisíc devět set osmdesát devět|osmdesát devět",
                "1989|neunzehnhundertneunundachtzig|neunundachtzig", "1989|negentienhonderdnegenentachtig|negentien negenentachtig|negenentachtig"
            )
        ),
        quiz(
            "pacific", trivia,
            listOf("Какой океан самый большой?", "Which ocean is the largest?", "Který oceán je největší?", "Welcher Ozean ist der größte?", "Welke oceaan is de grootste?"),
            listOf("Тихий океан|Тихий", "The Pacific Ocean|Pacific", "Tichý oceán|Tichý|Pacifik", "Der Pazifische Ozean|Pazifik|Pazifischer|Stiller Ozean", "De Stille Oceaan|Stille|Grote Oceaan|Pacific")
        ),
        quiz(
            "dozen", trivia,
            listOf("Сколько будет двенадцать умножить на двенадцать?", "What is twelve times twelve?", "Kolik je dvanáct krát dvanáct?", "Wie viel ist zwölf mal zwölf?", "Hoeveel is twaalf keer twaalf?"),
            listOf("144|сто сорок четыре", "144|one hundred forty four|one hundred and forty four", "144|sto čtyřicet čtyři", "144|hundertvierundvierzig|einhundertvierundvierzig", "144|honderdvierenveertig")
        ),
        quiz(
            "juliet", trivia,
            listOf("Кто написал «Ромео и Джульетту»?", "Who wrote “Romeo and Juliet”?", "Kdo napsal hru Romeo a Julie?", "Wer schrieb „Romeo und Julia“?", "Wie schreef ‘Romeo en Julia’?"),
            listOf("Уильям Шекспир|Шекспир", "William Shakespeare|Shakespeare", "William Shakespeare|Shakespeare", "William Shakespeare|Shakespeare", "William Shakespeare|Shakespeare")
        ),
        quiz(
            "vltava", trivia,
            listOf("Какая река течёт через Прагу?", "Which river flows through Prague?", "Která řeka protéká Prahou?", "Welcher Fluss fließt durch Prag?", "Welke rivier stroomt door Praag?"),
            listOf("Влтава", "The Vltava|Vltava|Moldau", "Vltava", "Die Moldau|Moldau|Vltava", "De Moldau|Moldau|Vltava")
        ),
        quiz(
            "amsterdam", trivia,
            listOf("Какой город — столица Нидерландов?", "What is the capital of the Netherlands?", "Jaké je hlavní město Nizozemska?", "Wie heißt die Hauptstadt der Niederlande?", "Wat is de hoofdstad van Nederland?"),
            listOf("Амстердам", "Amsterdam", "Amsterdam", "Amsterdam", "Amsterdam")
        ),
        quiz(
            "diamond", trivia,
            listOf("Какой природный минерал самый твёрдый?", "What is the hardest natural mineral?", "Který přírodní minerál je nejtvrdší?", "Welches natürliche Mineral ist das härteste?", "Wat is het hardste natuurlijke mineraal?"),
            listOf("Алмаз|Бриллиант", "Diamond", "Diamant", "Der Diamant|Diamant", "Diamant")
        ),
        quiz(
            "spider", trivia,
            listOf("Сколько ног у паука?", "How many legs does a spider have?", "Kolik nohou má pavouk?", "Wie viele Beine hat eine Spinne?", "Hoeveel poten heeft een spin?"),
            listOf("Восемь|8", "Eight|8", "Osm|8", "Acht|8", "Acht|8")
        ),
        quiz(
            "nightwatch", trivia,
            listOf("Кто написал картину «Ночной дозор»?", "Who painted “The Night Watch”?", "Kdo namaloval obraz Noční hlídka?", "Wer malte „Die Nachtwache“?", "Wie schilderde ‘De Nachtwacht’?"),
            listOf("Рембрандт", "Rembrandt", "Rembrandt", "Rembrandt", "Rembrandt")
        ),
        quiz(
            "mercury", trivia,
            listOf("Какой металл жидкий при комнатной температуре?", "Which metal is liquid at room temperature?", "Který kov je při pokojové teplotě kapalný?", "Welches Metall ist bei Zimmertemperatur flüssig?", "Welk metaal is vloeibaar bij kamertemperatuur?"),
            listOf("Ртуть", "Mercury", "Rtuť", "Quecksilber", "Kwik|Kwikzilver")
        ),
        quiz(
            "minutes", trivia,
            listOf("Сколько минут в двух часах?", "How many minutes are there in two hours?", "Kolik minut mají dvě hodiny?", "Wie viele Minuten haben zwei Stunden?", "Hoeveel minuten zitten er in twee uur?"),
            listOf("120|сто двадцать", "120|one hundred twenty|one hundred and twenty", "120|sto dvacet", "120|hundertzwanzig|einhundertzwanzig", "120|honderdtwintig")
        ),
        quiz(
            "horse", clues,
            listOf(
                "Угадай животное. Оно может спать стоя. Оно носит подковы. Оно ржёт.",
                "Guess the animal. It can sleep standing up. It wears shoes made of iron. It neighs.",
                "Hádej zvíře. Umí spát vestoje. Nosí podkovy. Řehtá.",
                "Errate das Tier. Es kann im Stehen schlafen. Es trägt Hufeisen. Es wiehert.",
                "Raad het dier. Het kan staand slapen. Het draagt hoefijzers. Het hinnikt."
            ),
            listOf("Лошадь|Конь", "A horse|Horse", "Kůň", "Das Pferd|Pferd", "Het paard|Paard")
        ),
        quiz(
            "honey", clues,
            listOf(
                "Угадай продукт. Он сладкий и золотистый. Его хранят в сотах. Его делают пчёлы.",
                "Guess the food. It is sweet and golden. It is stored in combs. Bees make it.",
                "Hádej potravinu. Je sladká a zlatavá. Ukládá se do pláství. Vyrábějí ji včely.",
                "Errate das Lebensmittel. Es ist süß und goldgelb. Es wird in Waben gelagert. Bienen stellen es her.",
                "Raad het eten. Het is zoet en goudkleurig. Het wordt in raten bewaard. Bijen maken het."
            ),
            listOf("Мёд", "Honey", "Med", "Honig", "Honing")
        ),
        quiz(
            "towel", clues,
            listOf(
                "Угадай предмет. Он висит в ванной. Он вытирает других. И чем больше сушит, тем мокрее становится сам.",
                "Guess the thing. It hangs in the bathroom. It dries others. And the more it dries, the wetter it gets.",
                "Hádej věc. Visí v koupelně. Osušuje ostatní. A čím víc suší, tím je sama mokřejší.",
                "Errate den Gegenstand. Er hängt im Bad. Er trocknet andere ab. Und je mehr er trocknet, desto nasser wird er.",
                "Raad het ding. Het hangt in de badkamer. Het droogt anderen af. En hoe meer het droogt, hoe natter het wordt."
            ),
            listOf("Полотенце", "A towel|Towel", "Ručník|Osuška", "Das Handtuch|Handtuch|Badetuch", "De handdoek|Handdoek")
        ),
        quiz(
            "paris", clues,
            listOf(
                "Угадай город. Он стоит на Сене. Там висит «Мона Лиза». Там стоит Эйфелева башня.",
                "Guess the city. It stands on the Seine. The Mona Lisa hangs there. The Eiffel Tower is there.",
                "Hádej město. Leží na Seině. Visí tam Mona Lisa. Stojí tam Eiffelova věž.",
                "Errate die Stadt. Sie liegt an der Seine. Dort hängt die Mona Lisa. Dort steht der Eiffelturm.",
                "Raad de stad. Ze ligt aan de Seine. De Mona Lisa hangt er. De Eiffeltoren staat er."
            ),
            listOf("Париж", "Paris", "Paříž", "Paris", "Parijs")
        ),
        quiz(
            "diehard", movie,
            listOf(
                "Угадай фильм: полицейский босиком спасает заложников в небоскрёбе на Рождество.",
                "Guess the movie: at Christmas, a barefoot policeman saves hostages in a skyscraper.",
                "Hádej film: bosý policista zachraňuje o Vánocích rukojmí v mrakodrapu.",
                "Errate den Film: Zu Weihnachten rettet ein barfüßiger Polizist Geiseln in einem Hochhaus.",
                "Raad de film: met Kerstmis redt een politieman op blote voeten gijzelaars in een wolkenkrabber."
            ),
            listOf("«Крепкий орешек»", "Die Hard", "Smrtonosná past", "Stirb langsam", "Die Hard")
        ),
        quiz(
            "homealone", movie,
            listOf(
                "Угадай фильм: мальчика забыли дома на Рождество, и он защищает дом от грабителей.",
                "Guess the movie: a boy is left behind at Christmas and defends the house against burglars.",
                "Hádej film: chlapce zapomněli o Vánocích doma a on brání dům před zloději.",
                "Errate den Film: Ein Junge wird an Weihnachten zu Hause vergessen und verteidigt das Haus gegen Einbrecher.",
                "Raad de film: een jongen wordt met Kerstmis thuis vergeten en verdedigt het huis tegen inbrekers."
            ),
            listOf("«Один дома»", "Home Alone", "Sám doma", "Kevin – Allein zu Haus|Kevin allein zu Haus|Allein zu Haus|Kevin allein zuhause|Kevin", "Home Alone")
        ),
        quiz(
            "titanic", movie,
            listOf(
                "Угадай фильм: Джек и Роза влюбляются на корабле, который встретится с айсбергом.",
                "Guess the movie: Jack and Rose fall in love on a ship that is about to meet an iceberg.",
                "Hádej film: Jack a Rose se zamilují na lodi, která narazí do ledovce.",
                "Errate den Film: Jack und Rose verlieben sich auf einem Schiff, das einen Eisberg rammt.",
                "Raad de film: Jack en Rose worden verliefd op een schip dat een ijsberg raakt."
            ),
            listOf("«Титаник»", "Titanic", "Titanic", "Titanic", "Titanic")
        ),
        belief(
            "octopus", true,
            listOf("у осьминога три сердца.", "an octopus has three hearts.", "chobotnice má tři srdce.", "Ein Oktopus hat drei Herzen.", "een octopus heeft drie harten."),
            listOf("Два сердца качают кровь к жабрам, третье — ко всему телу.", "Two hearts pump blood to the gills and the third one to the body.", "Dvě srdce pumpují krev do žaber a třetí do celého těla.", "Zwei Herzen pumpen Blut zu den Kiemen, das dritte in den Körper.", "Twee harten pompen bloed naar de kieuwen en het derde naar het lichaam.")
        ),
        belief(
            "banana", true,
            listOf("для ботаника банан — это ягода, а клубника — нет.", "to a botanist, a banana is a berry and a strawberry is not.", "pro botanika je banán bobule, ale jahoda ne.", "Für Botaniker ist die Banane eine Beere, die Erdbeere aber nicht.", "voor een botanicus is een banaan een bes, maar een aardbei niet."),
            listOf("Ягода растёт из одной завязи, а клубника — это разросшееся цветоложе.", "A berry grows from a single ovary, while a strawberry is a swollen flower base.", "Bobule vzniká z jednoho semeníku, jahoda je zdužnatělé květní lůžko.", "Eine Beere wächst aus einem Fruchtknoten, die Erdbeere ist ein verdickter Blütenboden.", "Een bes groeit uit één vruchtbeginsel, een aardbei is een verdikte bloembodem.")
        ),
        belief(
            "venus", true,
            listOf("на Венере сутки длиннее года.", "on Venus, a day is longer than a year.", "na Venuši je den delší než rok.", "Auf der Venus ist ein Tag länger als ein Jahr.", "op Venus duurt een dag langer dan een jaar."),
            listOf("Оборот вокруг оси занимает 243 земных дня, а вокруг Солнца — 225.", "It turns around its axis in 243 Earth days and around the Sun in 225.", "Kolem osy se otočí za 243 pozemských dní a kolem Slunce za 225.", "Eine Drehung um die eigene Achse dauert 243 Erdentage, ein Umlauf um die Sonne 225.", "Een draai om de eigen as duurt 243 aardse dagen, een rondje om de zon 225.")
        ),
        belief(
            "eiffel", true,
            listOf("летом Эйфелева башня становится выше.", "the Eiffel Tower grows taller in summer.", "v létě je Eiffelova věž vyšší.", "Im Sommer wird der Eiffelturm höher.", "in de zomer wordt de Eiffeltoren hoger."),
            listOf("Металл расширяется от тепла, и башня подрастает на несколько сантиметров.", "Metal expands in the heat, so the tower grows by several centimetres.", "Kov se teplem roztahuje, takže věž o několik centimetrů povyroste.", "Metall dehnt sich bei Wärme aus, der Turm wächst um einige Zentimeter.", "Metaal zet uit door warmte, dus de toren wordt enkele centimeters hoger.")
        ),
        belief(
            "greatwall", false,
            listOf("Великую Китайскую стену видно с Луны невооружённым глазом.", "the Great Wall of China can be seen from the Moon with the naked eye.", "Velká čínská zeď je z Měsíce vidět pouhým okem.", "Die Chinesische Mauer ist vom Mond aus mit bloßem Auge zu sehen.", "de Chinese Muur is vanaf de maan met het blote oog te zien."),
            listOf("Стена длинная, но слишком узкая: с Луны её не разглядеть.", "The wall is long but far too narrow to be seen from the Moon.", "Zeď je dlouhá, ale příliš úzká, z Měsíce ji vidět nelze.", "Die Mauer ist lang, aber viel zu schmal, um sie vom Mond aus zu sehen.", "De muur is lang, maar veel te smal om vanaf de maan te zien.")
        ),
        belief(
            "brain", false,
            listOf("человек использует только десять процентов мозга.", "people use only ten percent of their brain.", "člověk využívá jen deset procent mozku.", "Der Mensch nutzt nur zehn Prozent seines Gehirns.", "mensen gebruiken maar tien procent van hun hersenen."),
            listOf("Мы используем весь мозг, просто разные части в разное время.", "We use the whole brain, only different parts at different times.", "Používáme celý mozek, jen různé části v různou dobu.", "Wir nutzen das ganze Gehirn, nur verschiedene Teile zu verschiedenen Zeiten.", "We gebruiken het hele brein, alleen verschillende delen op verschillende momenten.")
        ),
        belief(
            "lightning", false,
            listOf("молния никогда не бьёт дважды в одно место.", "lightning never strikes the same place twice.", "blesk nikdy neudeří dvakrát do stejného místa.", "Ein Blitz schlägt nie zweimal an derselben Stelle ein.", "de bliksem slaat nooit twee keer op dezelfde plek in."),
            listOf("В высокие башни и небоскрёбы молния попадает много раз в год.", "Tall towers and skyscrapers are struck many times a year.", "Do vysokých věží a mrakodrapů udeří blesk mnohokrát za rok.", "In hohe Türme und Wolkenkratzer schlägt der Blitz viele Male im Jahr ein.", "Hoge torens en wolkenkrabbers worden vele keren per jaar geraakt.")
        ),
        belief(
            "bull", false,
            listOf("быка злит красный цвет плаща.", "the red colour of the cape makes a bull angry.", "býka rozzuří červená barva pláště.", "Die rote Farbe des Tuchs macht den Stier wütend.", "de rode kleur van de doek maakt een stier boos."),
            listOf("Быки не различают красный цвет: их злит движение.", "Bulls cannot tell red apart: it is the movement that angers them.", "Býci červenou nerozeznají, dráždí je pohyb.", "Stiere können Rot nicht unterscheiden: Die Bewegung reizt sie.", "Stieren kunnen rood niet onderscheiden: de beweging maakt ze boos.")
        ),
        belief(
            "vikings", false,
            listOf("викинги ходили в бой в рогатых шлемах.", "Vikings wore horned helmets in battle.", "Vikingové nosili do boje přilby s rohy.", "Die Wikinger trugen im Kampf Helme mit Hörnern.", "Vikingen droegen in de strijd helmen met hoorns."),
            listOf("Таких боевых шлемов не нашли: рога придумали художники и театр.", "No such battle helmets were ever found: artists and theatre invented the horns.", "Žádné takové bojové přilby se nenašly, rohy si vymysleli umělci a divadlo.", "Solche Kampfhelme wurden nie gefunden: Die Hörner erfanden Künstler und Theater.", "Zulke gevechtshelmen zijn nooit gevonden: kunstenaars en het theater verzonnen de hoorns.")
        )
    )
}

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

    fun answer(lang: PartyLanguage, text: PolyglotText): String {
        val said = text.answers.getValue(lang).first()
        return when (text.isTrue) {
            null -> when (lang) {
                RU -> "Ответ: $said."
                EN -> "The answer: $said."
                CS -> "Odpověď: $said."
                DE -> "Die Antwort: $said."
                NL -> "Het antwoord: $said."
            }
            true -> when (lang) {
                RU -> "Это правда! $said"
                EN -> "It is true! $said"
                CS -> "Je to pravda! $said"
                DE -> "Das ist wahr! $said"
                NL -> "Het is waar! $said"
            }
            false -> when (lang) {
                RU -> "Это неправда! $said"
                EN -> "It is false! $said"
                CS -> "Je to lež! $said"
                DE -> "Das ist falsch! $said"
                NL -> "Het is niet waar! $said"
            }
        }
    }

    /** One line for the table: plain in one language, marked for the voice when there are several. */
    fun inEach(languages: List<PartyLanguage>, text: (PartyLanguage) -> String): String =
        if (languages.size == 1) "[${languages[0].code.uppercase()}] " + text(languages[0])
        else languages.joinToString(" / ") { "[${it.code.uppercase()}] " + text(it) }
}
