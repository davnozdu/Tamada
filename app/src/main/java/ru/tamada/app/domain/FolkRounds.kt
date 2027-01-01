package ru.tamada.app.domain

/** Proverbs, tongue twisters and contests: everybody plays with what is said in their own language. */
object FolkRounds {

    fun cards(languages: List<PartyLanguage>): List<GameCard> = rounds.map { it.inLanguages(languages) }

    /** «Beginning … ending» per language; the other accepted endings follow after «|». */
    private fun proverb(id: String, vararg texts: String): GameCard {
        val parts = byLanguage(texts.toList()).mapValues { (_, text) -> text.split(" … ") }
        return card(
            "proverb_$id", GameCategory.PROVERBS,
            PolyglotText(
                prompts = parts.mapValues { (lang, p) -> PolyglotPhrases.finishProverb(lang, p[0]) },
                answers = parts.mapValues { (_, p) -> p[1].split("|") },
                rule = AnswerRule.Named(isAlikeEverywhere = false)
            )
        )
    }

    private fun twister(id: String, vararg texts: String): GameCard {
        val phrases = byLanguage(texts.toList())
        return card(
            "twister_$id", GameCategory.TONGUE_TWISTERS,
            PolyglotText(
                prompts = phrases.mapValues { (lang, text) -> PolyglotPhrases.sayTwister(lang, text) },
                answers = phrases.mapValues { listOf(it.value) },
                rule = AnswerRule.Repeat(phrases)
            )
        )
    }

    private fun contest(id: String, vararg texts: String) =
        card("contest_$id", GameCategory.TABLE_CONTESTS, PolyglotText(byLanguage(texts.toList()), emptyMap(), AnswerRule.ByTable))

    private fun card(id: String, category: GameCategory, text: PolyglotText) =
        GameCard(id = id, category = category, prompt = "", polyglot = text)

    private fun byLanguage(texts: List<String>): Map<PartyLanguage, String> {
        require(texts.size == PartyLanguage.entries.size)
        return PartyLanguage.entries.zip(texts).toMap()
    }

    val rounds: List<GameCard> = listOf(
        proverb("gold", "не всё то золото, … что блестит|блестит", "all that glitters … is not gold|gold", "není všechno zlato, … co se třpytí|třpytí|blyští", "Es ist nicht alles Gold, … was glänzt|glänzt", "het is niet alles goud … wat er blinkt|blinkt"),
        proverb("apple", "яблоко от яблони … недалеко падает|далеко не падает", "the apple does not fall … far from the tree|tree", "jablko nepadá … daleko od stromu|stromu", "Der Apfel fällt nicht weit … vom Stamm|Stamm", "de appel valt niet ver … van de boom|boom"),
        proverb("morning", "кто рано встаёт, … тому Бог подаёт|тому Бог даёт|Бог подаёт", "the early bird … catches the worm|worm", "ranní ptáče … dál doskáče|doskáče", "Morgenstund hat … Gold im Mund", "de morgenstond heeft … goud in de mond"),
        proverb("laugh", "хорошо смеётся тот, … кто смеётся последним|последним", "actions speak … louder than words", "kdo se směje naposled, … ten se směje nejlépe|nejlépe|nejlíp", "Wer zuletzt lacht, … lacht am besten|am besten", "wie het laatst lacht, … lacht het best"),
        proverb("silence", "слово — серебро, … а молчание — золото|золото", "speech is silver, … silence is golden|golden|gold", "mluviti stříbro, … mlčeti zlato|zlato", "Reden ist Silber, … Schweigen ist Gold|Gold", "spreken is zilver, … zwijgen is goud|goud"),
        proverb("friend", "друг познаётся … в беде", "birds of a feather … flock together|together", "v nouzi … poznáš přítele|přítele", "Freunde erkennt man … in der Not", "in nood leert men … zijn vrienden kennen|kennen"),
        proverb("iron", "куй железо, … пока горячо|горячо", "strike while … the iron is hot|hot", "kuj železo, … dokud je žhavé|žhavé", "Man muss das Eisen schmieden, … solange es heiß ist|heiß", "hoge bomen vangen … veel wind"),
        proverb("twobirds", "одним выстрелом убить … двух зайцев|зайцев", "kill two birds … with one stone|stone", "zabít dvě mouchy … jednou ranou|ranou", "Zwei Fliegen … mit einer Klappe schlagen|mit einer Klappe", "twee vliegen … in één klap|klap"),
        proverb("gifthorse", "дарёному коню … в зубы не смотрят", "do not look a gift horse … in the mouth|mouth", "darovanému koni … na zuby nehleď|na zuby nekoukej", "Einem geschenkten Gaul … schaut man nicht ins Maul", "een gegeven paard … moet je niet in de bek kijken"),
        proverb("cat", "кот из дома, … мыши в пляс", "when the cat is away, … the mice will play", "když kocour není doma, … myši mají pré", "Ist die Katze aus dem Haus, … tanzen die Mäuse auf dem Tisch|tanzen die Mäuse", "als de kat van huis is, … dansen de muizen op tafel|dansen de muizen"),
        proverb("rome", "все дороги … ведут в Рим", "all roads … lead to Rome|Rome", "všechny cesty … vedou do Říma|do Říma", "Alle Wege … führen nach Rom|nach Rom", "alle wegen … leiden naar Rome|Rome"),
        proverb("late", "лучше поздно, … чем никогда|никогда", "better late … than never|never", "lepší pozdě … než nikdy|nikdy", "Besser spät … als nie", "beter laat … dan nooit|nooit"),
        proverb("practice", "повторение — … мать учения", "practice … makes perfect|perfect", "opakování je … matka moudrosti|moudrosti", "Übung … macht den Meister|Meister", "oefening … baart kunst"),
        proverb("smoke", "нет дыма … без огня", "there is no smoke … without fire|fire", "na každém šprochu … pravdy trochu|trochu", "Wo Rauch ist, … ist auch Feuer|Feuer", "waar rook is, … is vuur"),
        proverb("walls", "и у стен … есть уши", "walls … have ears", "i stěny … mají uši", "Auch die Wände … haben Ohren", "de muren … hebben oren"),
        proverb("moscow", "Москва не сразу … строилась", "Rome was not built … in a day", "Řím nebyl postaven … za den|za jeden den", "Rom wurde nicht … an einem Tag erbaut|an einem Tag gebaut", "Rome is niet … op één dag gebouwd|gebouwd"),

        twister(
            "one", "Карл у Клары украл кораллы, а Клара у Карла украла кларнет.", "She sells seashells by the seashore.",
            "Kmotře Petře, nepřepepřete toho vepře.",
            "Fischers Fritz fischt frische Fische, frische Fische fischt Fischers Fritz.", "De kat krabt de krullen van de trap."
        ),
        twister(
            "two", "Шла Саша по шоссе и сосала сушку.", "Peter Piper picked a peck of pickled peppers.",
            "Strč prst skrz krk.", "Blaukraut bleibt Blaukraut und Brautkleid bleibt Brautkleid.",
            "De koetsier poetst de postkoets met postkoetspoets."
        ),
        twister(
            "three", "От топота копыт пыль по полю летит.", "Fuzzy Wuzzy was a bear, Fuzzy Wuzzy had no hair.",
            "Pan kaplan v kapli plakal.", "Zehn zahme Ziegen ziehen zehn Zentner Zucker zum Zoo.",
            "Lientje leerde Lotje lopen langs de lange Lindelaan."
        ),
        twister(
            "four", "На дворе трава, на траве дрова, не руби дрова на траве двора.",
            "How much wood would a woodchuck chuck if a woodchuck could chuck wood?",
            "Od poklopu ke poklopu Kyklop kouli koulí.", "Der Potsdamer Postkutscher putzt den Potsdamer Postkutschkasten.",
            "Als vliegen achter vliegen vliegen, vliegen vliegen vliegen achterna."
        ),
        twister(
            "five", "Ехал Грека через реку, видит Грека — в реке рак.", "I scream, you scream, we all scream for ice cream.",
            "Nenaolejuje-li Julie koleje, naolejuji je já.",
            "Wenn Fliegen hinter Fliegen fliegen, fliegen Fliegen Fliegen nach.",
            "De knappe kapper kapt knap, maar de knecht van de knappe kapper kapt knapper."
        ),

        contest(
            "stare", "Гляделки! Смотрите друг другу в глаза. Кто первым моргнёт или засмеётся, тот проиграл.",
            "A staring contest! Look each other in the eye. Whoever blinks or laughs first loses.",
            "Souboj pohledů! Dívejte se navzájem do očí. Kdo první mrkne nebo se zasměje, prohrál.",
            "Wer blinzelt zuerst? Schaut euch in die Augen. Wer zuerst blinzelt oder lacht, hat verloren.",
            "Staarwedstrijd! Kijk elkaar in de ogen. Wie het eerst knippert of lacht, verliest."
        ),
        contest(
            "rps", "Камень, ножницы, бумага! Играйте до трёх побед.", "Rock, paper, scissors! Play until somebody has three wins.",
            "Kámen, nůžky, papír! Hrajte na tři vítězství.", "Schere, Stein, Papier! Spielt, bis jemand dreimal gewonnen hat.",
            "Steen, papier, schaar! Speel tot iemand drie keer heeft gewonnen."
        ),
        contest(
            "yesno", "Игра без «да» и «нет»! Задавайте друг другу вопросы. Кто первым скажет «да» или «нет», тот проиграл.",
            "No yes and no! Ask each other questions. Whoever says yes or no first loses.",
            "Hra bez ano a ne! Ptejte se navzájem. Kdo první řekne ano nebo ne, prohrál.",
            "Ja und Nein sind verboten! Stellt euch gegenseitig Fragen. Wer zuerst Ja oder Nein sagt, hat verloren.",
            "Ja en nee zijn verboden! Stel elkaar vragen. Wie het eerst ja of nee zegt, verliest."
        ),
        contest(
            "praise", "Комплименты по кругу! Говорите их друг другу по очереди. Кто задумался дольше пяти секунд или повторился, выбывает.",
            "Compliments in turn! Pay each other compliments. Whoever repeats one or thinks longer than five seconds is out.",
            "Komplimenty dokola! Střídejte se a chvalte jeden druhého. Kdo se zopakuje nebo přemýšlí déle než pět sekund, vypadává.",
            "Komplimente reihum! Macht euch abwechselnd Komplimente. Wer eins wiederholt oder länger als fünf Sekunden überlegt, ist raus.",
            "Complimenten om de beurt! Geef elkaar complimenten. Wie er een herhaalt of langer dan vijf seconden nadenkt, is af."
        ),
        contest(
            "drawcat", "Рисунок вслепую! Закройте глаза и за двадцать секунд нарисуйте кота на бумаге или в телефоне. Побеждает самый похожий.",
            "Blind drawing! Close your eyes and draw a cat in twenty seconds, on paper or on a phone. The best cat wins.",
            "Kreslení poslepu! Zavřete oči a za dvacet sekund nakreslete kočku, na papír nebo v telefonu. Vyhrává ta nejpodobnější.",
            "Blind zeichnen! Schließt die Augen und zeichnet in zwanzig Sekunden eine Katze, auf Papier oder auf dem Handy. Die beste Katze gewinnt.",
            "Blind tekenen! Doe je ogen dicht en teken in twintig seconden een kat, op papier of op je telefoon. De beste kat wint."
        ),
        contest(
            "animal", "Пантомима! По очереди показывайте животное без единого звука. Очко получает тот, чьё животное угадают быстрее.",
            "Charades! Take turns acting out an animal without a sound. The animal guessed fastest wins the point.",
            "Pantomima! Střídavě předvádějte zvíře bez jediného zvuku. Bod získá ten, jehož zvíře ostatní uhodnou nejrychleji.",
            "Pantomime! Spielt abwechselnd ein Tier vor, ohne einen Laut. Der Punkt geht an das Tier, das am schnellsten erraten wird.",
            "Pantomime! Beeld om de beurt een dier uit zonder geluid te maken. Het punt gaat naar het dier dat het snelst wordt geraden."
        ),
        contest(
            "melody", "Угадай мелодию! По очереди напевайте песню без слов. Очко получает тот, чью песню угадают быстрее.",
            "Name that tune! Take turns humming a song without words. The song guessed fastest wins the point.",
            "Hádej melodii! Střídavě broukejte písničku beze slov. Bod získá ten, jehož písničku ostatní uhodnou nejrychleji.",
            "Errate die Melodie! Summt abwechselnd ein Lied ohne Worte. Der Punkt geht an das Lied, das am schnellsten erraten wird.",
            "Raad het liedje! Neurie om de beurt een lied zonder woorden. Het punt gaat naar het lied dat het snelst wordt geraden."
        ),
        contest(
            "twotruths", "Две правды и одна выдумка! Расскажите о себе три факта, один из них придумайте. Побеждает тот, чью выдумку не разгадали.",
            "Two truths and a lie! Tell three facts about yourself, one of them made up. Whoever fools the others wins.",
            "Dvě pravdy a jedna lež! Řekněte o sobě tři věci, jednu si vymyslete. Vyhrává ten, komu na lež nepřijdou.",
            "Zwei Wahrheiten und eine Lüge! Erzählt drei Dinge über euch, eins davon ist erfunden. Wer die anderen täuscht, gewinnt.",
            "Twee waarheden en een leugen! Vertel drie dingen over jezelf, waarvan één verzonnen. Wie de anderen voor de gek houdt, wint."
        ),
        contest(
            "thirty", "Внутренние часы! Закройте глаза и поднимите руку, когда пройдёт тридцать секунд. Один человек следит по часам, побеждает самый точный.",
            "The inner clock! Close your eyes and raise a hand when thirty seconds have passed. One person watches the clock, the closest guess wins.",
            "Vnitřní hodiny! Zavřete oči a zvedněte ruku, až uplyne třicet sekund. Jeden hlídá čas, vyhrává ten nejpřesnější.",
            "Die innere Uhr! Schließt die Augen und hebt die Hand, wenn dreißig Sekunden vorbei sind. Einer schaut auf die Uhr, wer am nächsten dran ist, gewinnt.",
            "De innerlijke klok! Doe je ogen dicht en steek je hand op als er dertig seconden voorbij zijn. Eén persoon kijkt op de klok, wie er het dichtst bij zit, wint."
        ),
        contest(
            "silence", "Молчанка! Корчите рожи, но ни звука. Кто первым заговорит или засмеётся, тот проиграл.",
            "The quiet game! Pull faces, but do not make a sound. Whoever talks or laughs first loses.",
            "Mlčení je zlato! Dělejte obličeje, ale ani hlásku. Kdo první promluví nebo se zasměje, prohrál.",
            "Das Schweigespiel! Schneidet Grimassen, aber gebt keinen Laut von euch. Wer zuerst spricht oder lacht, hat verloren.",
            "Stiltespel! Trek gekke bekken, maar maak geen geluid. Wie het eerst praat of lacht, verliest."
        ),
        contest(
            "story", "История по слову! Сочиняйте её вместе, каждый добавляет одно слово. Кто сбился или засмеялся, тот проиграл.",
            "One-word story! Make up a story together, one word each. Whoever stumbles or laughs loses.",
            "Příběh po slovech! Vymýšlejte ho společně, každý přidá jedno slovo. Kdo se splete nebo zasměje, prohrál.",
            "Die Wort-für-Wort-Geschichte! Erfindet sie zusammen, jeder sagt ein Wort. Wer stockt oder lacht, hat verloren.",
            "Verhaal per woord! Verzin het samen, ieder zegt één woord. Wie hapert of lacht, verliest."
        ),
        contest(
            "arm", "Вытяните руку вперёд и держите. Кто дольше не опустит её, тот победил.",
            "Hold one arm straight out in front of you. Whoever keeps it up longest wins.",
            "Natáhněte ruku před sebe a držte. Kdo ji udrží nejdéle, vyhrává.",
            "Streckt einen Arm nach vorn und haltet ihn oben. Wer am längsten durchhält, gewinnt.",
            "Strek één arm voor je uit en houd hem omhoog. Wie het langst volhoudt, wint."
        )
    )
}
