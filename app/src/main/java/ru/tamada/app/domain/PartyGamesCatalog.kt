package ru.tamada.app.domain

import ru.tamada.ipc.IpcConstants

/** @param madeByTamada endless rounds made up and judged on the phone: there is nothing to ask an AI for */
enum class GameCategory(
    val titleRu: String,
    val emoji: String,
    val aboutRu: String,
    val soloFriendly: Boolean = true,
    val madeByTamada: Boolean = false
) {
    TRUTH_OR_FAKE("Верю — не верю", "🤔", "Правда это или выдумка", true),
    WOULD_YOU_RATHER("Что бы ты выбрал?", "⚖️", "Два варианта, выбрать один", true),
    SOLO_TRIVIA("Блиц-викторина", "🧠", "Вопрос и короткий ответ", true),
    THREE_CLUES("3 подсказки", "🔍", "Отгадать по трём подсказкам", true),
    NAME_MANY("Назови побольше", "🧺", "Слова на тему на время", madeByTamada = true),
    MEMORY("Запомни и повтори", "🐘", "Повторить слова по порядку", madeByTamada = true),
    ODD_ONE("Что лишнее?", "🧩", "Найти слово не из той компании", madeByTamada = true),
    QUICK_MATH("Быстрый счёт", "➗", "Посчитать в уме", madeByTamada = true),
    TRANSLATOR("Переводчик", "🌍", "Сказать слово на другом языке", madeByTamada = true),
    PROVERBS("Закончи пословицу", "📜", "Начало есть, нужен конец"),
    TONGUE_TWISTERS("Скороговорки", "👅", "Проговорить и не сбиться", madeByTamada = true),
    TABLE_CONTESTS("Конкурсы за столом", "🏅", "Соревнуются гости, судит стол", soloFriendly = false),
    TWENTY_QUESTIONS("20 вопросов", "❓", "Отгадать, спрашивая «да или нет»", true),
    DANETKI("Данетки", "🕵️", "Разгадать странную историю", true),
    GUESS_MOVIE("Угадай фильм", "🎬", "Фильм по описанию", true),
    FIVE_SECONDS("3 вещи за 5 сек", "⏱", "Три ответа, пока не вышло время", true),
    TEAM_VS_TEAM("Команда на команду", "⚔️", "Стол делится на две команды", false),
    WHO_AMONG_US("Кто из нас?", "👉", "Все показывают на одного", false),
    TRUTH_OR_DARE("Правда или действие", "🎯", "Честный ответ или задание", true),
    DRINKING_GAMES("Алко-игры 18+", "🍻", "Кто проиграл, делает глоток", false),
    SEATED_CHARADES("Тихий Крокодил", "🎭", "Изобразить сидя, без слов", false),
    KIDS_RIDDLES("Детские загадки", "🎅", "Загадки и задания малышам", false),
    DANCE_PAUSE("Танцевальная пауза", "💃", "Размяться под музыку", false)
}

/** How the games stand on the screen: by what the company is in the mood for. */
enum class GameShelf(val titleRu: String, vararg val games: GameCategory) {
    QUIZ(
        "🧠 Вопросы и загадки", GameCategory.SOLO_TRIVIA, GameCategory.TRUTH_OR_FAKE, GameCategory.THREE_CLUES,
        GameCategory.GUESS_MOVIE, GameCategory.PROVERBS, GameCategory.DANETKI, GameCategory.TWENTY_QUESTIONS,
        GameCategory.KIDS_RIDDLES
    ),
    WORDS(
        "🔤 Слова, память и счёт", GameCategory.NAME_MANY, GameCategory.MEMORY, GameCategory.ODD_ONE,
        GameCategory.QUICK_MATH, GameCategory.TRANSLATOR, GameCategory.TONGUE_TWISTERS
    ),
    COMPANY(
        "🎉 Всей компанией", GameCategory.TABLE_CONTESTS, GameCategory.TEAM_VS_TEAM, GameCategory.SEATED_CHARADES,
        GameCategory.WHO_AMONG_US, GameCategory.DANCE_PAUSE, GameCategory.DRINKING_GAMES
    ),
    TALK(
        "💬 Поговорить и посмеяться", GameCategory.WOULD_YOU_RATHER, GameCategory.TRUTH_OR_DARE, GameCategory.FIVE_SECONDS
    );

    companion object {
        /** The shelves with what this company can play; alone, a shelf may have nothing on it and is left out. */
        fun stocked(isSolo: Boolean, allow18Plus: Boolean): Map<GameShelf, List<GameCategory>> = entries
            .associateWith { shelf ->
                shelf.games.filter { (!isSolo || it.soloFriendly) && (allow18Plus || it != GameCategory.DRINKING_GAMES) }
            }
            .filterValues { it.isNotEmpty() }
    }
}

data class GameCard(
    val id: String,
    val category: GameCategory,
    val prompt: String,
    val answerOrHint: String? = null,
    val isAdult18Plus: Boolean = false,
    val isKidsFriendly: Boolean = true,
    val preSfxId: String = IpcConstants.Sfx.DRUMROLL,
    /** Set for rounds written in every language; [prompt] and [answerOrHint] then show the languages in play. */
    val polyglot: PolyglotText? = null,
    /** The answer has to be given in this language, whatever the player speaks. */
    val answerIn: PartyLanguage? = null,
    /** Shown instead of [prompt] when the prompt is only for the ears. */
    val shownPrompt: String? = null,
    /** Made up on the spot, so it never runs out. */
    val isGenerated: Boolean = false
) {
    /** The table itself sees who has won. */
    val isContest: Boolean get() = category == GameCategory.TABLE_CONTESTS

    val screenPrompt: String get() = shownPrompt ?: prompt

    /**
     * Words to listen for. A hint must not give the answer away, or the recognizer would hear it in a wrong one,
     * so it has all the words of the theme, all the options or all the answers of the category. Only a chain to
     * repeat has its own words: they are unlike each other, and on recordings none was heard unless it was said.
     */
    fun wordsToExpect(lang: PartyLanguage): List<String> = when (val rule = polyglot?.rule) {
        is AnswerRule.ManyOf -> rule.theme.words.flatMap { it.variants.getValue(lang) }
        is AnswerRule.InOrder -> rule.words.getValue(lang)
        is AnswerRule.Named -> when {
            rule.theme != null -> rule.theme.words.flatMap { it.variants.getValue(lang) }
            rule.decoys.isNotEmpty() -> rule.decoys.getValue(lang) + polyglot.answers.getValue(lang)
            else -> (PolyglotRounds.rounds + FolkRounds.rounds).filter { it.category == category }
                .mapNotNull { it.polyglot }.filter { it.rule is AnswerRule.Named }.flatMap { it.answers.getValue(lang) }
        }
        else -> emptyList()
    }

    fun inLanguages(languages: List<PartyLanguage>): GameCard {
        val text = polyglot ?: return this
        // Whoever speaks the language of the answer is not told it by the question.
        val asked = languages.filter { it != answerIn }.ifEmpty { languages }
        return copy(
            prompt = PolyglotPhrases.inEach(asked) { text.prompts.getValue(it) },
            shownPrompt = text.shown?.let { shown -> PolyglotPhrases.inEach(asked) { shown.getValue(it) } },
            answerOrHint = when (text.rule) {
                is AnswerRule.Repeat, AnswerRule.ByTable -> null
                else -> PolyglotPhrases.inEach(asked) { PolyglotPhrases.answer(it, text, answerIn) }
            }
        )
    }
}

/**
 * Curated offline collection of low-effort, zero-prop table games for adults, families, and kids.
 * Respects 18+ boundaries and can be extended endlessly via the AI round generator.
 */
object PartyGamesCatalog {

    val allCards: List<GameCard> = listOf(
        // === ВЕРЮ — НЕ ВЕРЮ ===
        GameCard(
            id = "tf1",
            category = GameCategory.TRUTH_OR_FAKE,
            prompt = "Верю или не верю: в Японии есть традиция есть на Рождество курицу из KFC, и её заказывают за два месяца вперёд.",
            answerOrHint = "ПРАВДА! Эта традиция появилась в 1974 году после удачной рекламной кампании и держится до сих пор."
        ),
        GameCard(
            id = "tf5",
            category = GameCategory.TRUTH_OR_FAKE,
            prompt = "Верю или не верю: Наполеон был ростом ниже 155 сантиметров.",
            answerOrHint = "НЕПРАВДА! Его рост был около 168–169 см — вполне средний для своего времени. Путаница возникла из-за разных французских и английских дюймов."
        ),
        GameCard(
            id = "tf6",
            category = GameCategory.TRUTH_OR_FAKE,
            prompt = "Верю или не верю: в Испании под бой курантов принято успеть съесть 12 виноградин, по одной на каждый удар.",
            answerOrHint = "ПРАВДА! Считается, что каждая виноградина приносит удачу в одном из 12 месяцев нового года."
        ),
        GameCard(
            id = "tf7",
            category = GameCategory.TRUTH_OR_FAKE,
            prompt = "Верю или не верю: мёд — единственный продукт, который может храниться тысячелетиями и не портиться.",
            answerOrHint = "ПРАВДА! Археологи находили съедобный мёд в древнеегипетских гробницах."
        ),
        GameCard(
            id = "tf8",
            category = GameCategory.TRUTH_OR_FAKE,
            prompt = "Верю или не верю: в Швейцарии запрещено законом держать дома только одну морскую свинку.",
            answerOrHint = "ПРАВДА! Они социальные животные, и закон обязывает покупать минимум пару."
        ),

        // === НАЗОВИ 3 ВЕЩИ ЗА 5 СЕКУНД ===
        GameCard(
            id = "fs1",
            category = GameCategory.FIVE_SECONDS,
            prompt = "Время 5 секунд! Назови 3 вещи, которые почти всегда забывают купить перед Новым годом!",
            preSfxId = IpcConstants.Sfx.TIMER_TICK
        ),
        GameCard(
            id = "fs2",
            category = GameCategory.FIVE_SECONDS,
            prompt = "Время 5 секунд! Назови 3 оправдания, почему ты опоздал на работу 9 января!",
            preSfxId = IpcConstants.Sfx.TIMER_TICK
        ),
        GameCard(
            id = "fs3",
            category = GameCategory.FIVE_SECONDS,
            prompt = "Время 5 секунд! Назови 3 фильма, которые ты готов пересматривать бесконечно!",
            preSfxId = IpcConstants.Sfx.TIMER_TICK
        ),
        GameCard(
            id = "fs4",
            category = GameCategory.FIVE_SECONDS,
            prompt = "Время 5 секунд! Назови 3 вещи, которые нельзя говорить за праздничным столом!",
            preSfxId = IpcConstants.Sfx.TIMER_TICK
        ),
        GameCard(
            id = "fs5",
            category = GameCategory.FIVE_SECONDS,
            prompt = "Время 5 секунд! Назови 3 страны, куда ты мечтаешь слетать в новом году!",
            preSfxId = IpcConstants.Sfx.TIMER_TICK
        ),
        GameCard(
            id = "fs6",
            category = GameCategory.FIVE_SECONDS,
            prompt = "Время 5 секунд! Назови 3 блюда, без которых новогодний стол — не стол!",
            preSfxId = IpcConstants.Sfx.TIMER_TICK
        ),
        GameCard(
            id = "fs7",
            category = GameCategory.FIVE_SECONDS,
            prompt = "Время 5 секунд! Назови 3 странных подарка, которым сложно искренне обрадоваться!",
            preSfxId = IpcConstants.Sfx.TIMER_TICK
        ),
        GameCard(
            id = "fs8",
            category = GameCategory.FIVE_SECONDS,
            prompt = "18+! Время 5 секунд! Назови 3 места, куда точно не стоит звать бывших!",
            isAdult18Plus = true,
            isKidsFriendly = false,
            preSfxId = IpcConstants.Sfx.TIMER_TICK
        ),

        // === КТО ИЗ НАС? (указать пальцем на счёт три) ===
        GameCard(
            id = "wu1",
            category = GameCategory.WHO_AMONG_US,
            prompt = "На счёт три укажите на того за столом, кто скорее всего первым уснёт после боя курантов! Раз, два, три!"
        ),
        GameCard(
            id = "wu2",
            category = GameCategory.WHO_AMONG_US,
            prompt = "На счёт три укажите на того, кто в новом году первым сорвётся в спонтанное путешествие! Раз, два, три!"
        ),
        GameCard(
            id = "wu3",
            category = GameCategory.WHO_AMONG_US,
            prompt = "На счёт три укажите на того, кто лучше всех умеет хранить секреты! Раз, два, три!"
        ),
        GameCard(
            id = "wu4",
            category = GameCategory.WHO_AMONG_US,
            prompt = "На счёт три укажите на того, кто покупает подарки 31 декабря за два часа до закрытия магазинов! Раз, два, три!"
        ),
        GameCard(
            id = "wu5",
            category = GameCategory.WHO_AMONG_US,
            prompt = "На счёт три укажите на главного шеф-повара нашей компании! Раз, два, три!"
        ),
        GameCard(
            id = "wu6",
            category = GameCategory.WHO_AMONG_US,
            prompt = "18+! На счёт три укажите на того, у кого завтра утром будет самая загадочная история, о которой он ничего не помнит! Раз, два, три!",
            isAdult18Plus = true,
            isKidsFriendly = false
        ),
        GameCard(
            id = "wu7",
            category = GameCategory.WHO_AMONG_US,
            prompt = "18+! На счёт три укажите на самого дерзкого флиртуна за этим столом! Раз, два, три!",
            isAdult18Plus = true,
            isKidsFriendly = false
        ),

        // === ДАНЕТКИ (короткие загадки-ситуации) ===
        GameCard(
            id = "dn1",
            category = GameCategory.DANETKI,
            prompt = "Данетка: Человек заходит в бар и просит стакан воды. Бармен молча достаёт игрушечный пистолет и щёлкает им перед его лицом. Человек говорит «спасибо» и уходит. Почему?",
            answerOrHint = "У человека была икота! Бармен напугал его, икота прошла, и вода больше не понадобилась."
        ),
        GameCard(
            id = "dn2",
            category = GameCategory.DANETKI,
            prompt = "Данетка: Мужчина живёт на 20-м этаже. Утром он спускается на лифте до 1-го этажа. Вечером поднимается на лифте только до 10-го, а дальше идёт пешком — но в дождливую погоду едет сразу до 20-го. Почему?",
            answerOrHint = "Он очень невысокого роста и дотягивается только до кнопки 10-го этажа. В дождь у него есть зонтик, которым он нажимает кнопку 20-го!"
        ),
        GameCard(
            id = "dn3",
            category = GameCategory.DANETKI,
            prompt = "Данетка: Женщина купила новые туфли, пошла в них на работу и в тот же вечер чуть не лишилась карьеры из-за того, что они были на пару сантиметров выше старых. Кем она работает?",
            answerOrHint = "Ассистенткой метателя ножей в цирке (или гимнасткой) — метатель чуть не промахнулся из-за изменившегося роста!"
        ),
        GameCard(
            id = "dn4",
            category = GameCategory.DANETKI,
            prompt = "Данетка: На столе лежат две монеты общей суммой 15 рублей. Одна из них — не 10 рублей. Что это за монеты?",
            answerOrHint = "10 рублей и 5 рублей! «Одна из них» (пятёрка) — действительно не 10 рублей, а вторая — десятка."
        ),

        // === УГАДАЙ ФИЛЬМ ПО ШУТОЧНОМУ ОПИСАНИЮ ===
        GameCard(
            id = "gm1",
            category = GameCategory.GUESS_MOVIE,
            prompt = "Угадай фильм: Мужчина напился в бане с друзьями, случайно улетел в другой город, вломился в чужую квартиру и разрушил чужую свадьбу.",
            answerOrHint = "«Ирония судьбы, или С лёгким паром!»"
        ),
        GameCard(
            id = "gm3",
            category = GameCategory.GUESS_MOVIE,
            prompt = "Угадай фильм: Компания коротышек и один пожилой фокусник девять часов идут пешком, чтобы выкинуть старое украшение в вулкан.",
            answerOrHint = "«Властелин колец»!"
        ),
        GameCard(
            id = "gm4",
            category = GameCategory.GUESS_MOVIE,
            prompt = "Угадай фильм: Учёный случайно перемещает подростка в прошлое, и тот чуть не срывает знакомство собственных родителей.",
            answerOrHint = "«Назад в будущее»!"
        ),
        GameCard(
            id = "gm5",
            category = GameCategory.GUESS_MOVIE,
            prompt = "Угадай фильм: Парень с невероятным упорством бегает по всей стране, играет в пинг-понг, ловит креветок и случайно участвует во всех главных событиях истории.",
            answerOrHint = "«Форрест Гамп»!"
        ),

        // === ТИХИЙ КРОКОДИЛ (сидя за столом, только мимика и руки) ===
        GameCard(
            id = "sc1",
            category = GameCategory.SEATED_CHARADES,
            prompt = "Тихий Крокодил (сидя, только руки и мимика!): Покажи за 30 секунд — «Утро 1 января и поиск рассола»."
        ),
        GameCard(
            id = "sc2",
            category = GameCategory.SEATED_CHARADES,
            prompt = "Тихий Крокодил (сидя!): Покажи за 30 секунд — «Пытаешься открыть шампанское, но пробка не поддаётся»."
        ),
        GameCard(
            id = "sc3",
            category = GameCategory.SEATED_CHARADES,
            prompt = "Тихий Крокодил (сидя!): Покажи за 30 секунд — «Кот, который уронил новогоднюю ёлку и делает вид, что это не он»."
        ),
        GameCard(
            id = "sc4",
            category = GameCategory.SEATED_CHARADES,
            prompt = "Тихий Крокодил (сидя!): Покажи за 30 секунд — «Человек в метро, который пытается не уснуть на плече соседа»."
        ),

        // === ДЕТСКИЕ ЗАГАДКИ (голосом Деда Мороза) ===
        GameCard(
            id = "kr1",
            category = GameCategory.KIDS_RIDDLES,
            prompt = "Хо-хо-хо, ребята! Загадка от Деда Мороза: Зимой и летом одним цветом, в иголках, а на праздник вся в огоньках и игрушках. Что это?",
            answerOrHint = "Конечно, новогодняя ёлочка!",
            preSfxId = IpcConstants.Sfx.MAGIC_CHIME
        ),
        GameCard(
            id = "kr2",
            category = GameCategory.KIDS_RIDDLES,
            prompt = "Хо-хо-хо! Слушайте загадку: Без рук, без ног, а рисует на окнах красивые ледяные узоры. Кто это?",
            answerOrHint = "Мороз!",
            preSfxId = IpcConstants.Sfx.MAGIC_CHIME
        ),
        GameCard(
            id = "kr3",
            category = GameCategory.KIDS_RIDDLES,
            prompt = "Хо-хо-хо! Снежный ком, ещё один сверху, нос из морковки, ведро на голове — кто стоит во дворе?",
            answerOrHint = "Снеговик!",
            preSfxId = IpcConstants.Sfx.MAGIC_CHIME
        ),
        GameCard(
            id = "kr4",
            category = GameCategory.KIDS_RIDDLES,
            prompt = "Волшебная игра для детей! За 10 секунд найдите в комнате что-нибудь ЗЕЛЁНОЕ и покажите мне в камеру! Раз, два, три!",
            preSfxId = IpcConstants.Sfx.MAGIC_CHIME
        ),

        // === ТАНЦЕВАЛЬНАЯ ПАУЗА ===
        GameCard(
            id = "dp1",
            category = GameCategory.DANCE_PAUSE,
            prompt = "Друзья, пора размяться! Объявляю танцевальную паузу на 10 минут — кто любит танцевать, выходим в центр, а кто хочет отдохнуть — просто наслаждается музыкой!",
            preSfxId = IpcConstants.Sfx.FANFARE
        ),
        GameCard(
            id = "dp2",
            category = GameCategory.DANCE_PAUSE,
            prompt = "Объявляю игру «Стоп-танец»! Пока играет музыка — танцуем, как только музыка замрёт — все замирают в самой смешной позе!",
            preSfxId = IpcConstants.Sfx.FANFARE
        ),

        // === ЧТО БЫ ТЫ ВЫБРАЛ? (идеально 1-на-1 с телефоном!) ===
        GameCard(
            id = "wyr1",
            category = GameCategory.WOULD_YOU_RATHER,
            prompt = "Что бы ты выбрал: уметь говорить на всех языках мира или уметь разговаривать с животными?",
            answerOrHint = "Интересный выбор! Расскажи вслух, почему именно так — а я послушаю."
        ),
        GameCard(
            id = "wyr2",
            category = GameCategory.WOULD_YOU_RATHER,
            prompt = "Что бы ты выбрал: бесплатные билеты на любой самолёт до конца жизни или бесплатный ужин в любом ресторане мира?",
            answerOrHint = "Оба варианта шикарные! Куда бы отправился первым делом?"
        ),
        GameCard(
            id = "wyr3",
            category = GameCategory.WOULD_YOU_RATHER,
            prompt = "Что бы ты выбрал: заглянуть на 50 лет в будущее на один день или вернуться на 15 лет назад на один день?",
            answerOrHint = "Сложная дилемма! Иногда прошлое манит теплом, а будущее — любопытством."
        ),
        GameCard(
            id = "wyr4",
            category = GameCategory.WOULD_YOU_RATHER,
            prompt = "Что бы ты выбрал: жить в уютном домике в горах у камина или в доме прямо на берегу тёплого океана?",
            answerOrHint = "Зависит от настроения — но оба места звучат как мечта!"
        ),
        GameCard(
            id = "wyr5",
            category = GameCategory.WOULD_YOU_RATHER,
            prompt = "Что бы ты выбрал: никогда больше не стоять в пробках или всегда высыпаться за 4 часа сна?",
            answerOrHint = "4 часа сна дарят почти треть жизни в подарок — очень сильный аргумент!"
        ),
        GameCard(
            id = "wyr6",
            category = GameCategory.WOULD_YOU_RATHER,
            prompt = "Что бы ты выбрал: стереть память об одном любимом фильме, чтобы посмотреть его впервые, или узнать концовку всех сериалов заранее?",
            answerOrHint = "Посмотреть любимый фильм как в первый раз — бесценное ощущение!"
        ),

        // === БЛИЦ-ВИКТОРИНА 1-НА-1 ===
        GameCard(
            id = "st1",
            category = GameCategory.SOLO_TRIVIA,
            prompt = "Блиц-вопрос: Какая планета Солнечной системы вращается вокруг своей оси в обратную сторону по сравнению с большинством остальных?",
            answerOrHint = "Венера! На ней Солнце встаёт на западе, а садится на востоке."
        ),
        GameCard(
            id = "st2",
            category = GameCategory.SOLO_TRIVIA,
            prompt = "Блиц-вопрос: Какой город в мире расположен сразу на двух континентах — в Европе и в Азии?",
            answerOrHint = "Стамбул! Пролив Босфор делит его на европейскую и азиатскую части."
        ),
        GameCard(
            id = "st3",
            category = GameCategory.SOLO_TRIVIA,
            prompt = "Блиц-вопрос: Сколько сердец у обычного дождевого червя? Подсказка: больше одного.",
            answerOrHint = "Пять пар (десять пульсирующих дуг-сердец)!"
        ),
        GameCard(
            id = "st4",
            category = GameCategory.SOLO_TRIVIA,
            prompt = "Блиц-вопрос: Какую страну называют «Страной тысячи озёр», хотя на самом деле их там около 188 тысяч?",
            answerOrHint = "Финляндия!"
        ),
        GameCard(
            id = "st5",
            category = GameCategory.SOLO_TRIVIA,
            prompt = "Блиц-вопрос: Какой химический элемент обозначается символом Au?",
            answerOrHint = "Золото (от латинского Aurum)!"
        ),
        GameCard(
            id = "st6",
            category = GameCategory.SOLO_TRIVIA,
            prompt = "Блиц-вопрос: Какой самый маленький по площади независимый город-государство в мире?",
            answerOrHint = "Ватикан — всего около 0,44 квадратных километра."
        ),

        // === УГАДАЙ ПО 3 ПОДСКАЗКАМ ===
        GameCard(
            id = "tc1",
            category = GameCategory.THREE_CLUES,
            prompt = "Угадай по 3 подсказкам: 1) Его дарят зимой и на праздники. 2) Он пахнет детством и Новым годом. 3) У него яркая оранжевая кожура. Что это?",
            answerOrHint = "Мандарин!"
        ),
        GameCard(
            id = "tc2",
            category = GameCategory.THREE_CLUES,
            prompt = "Угадай по 3 подсказкам: 1) Его изобрёл человек, но он лучше всего работает в темноте. 2) В нём нет ни одной страницы, но он рассказывает тысячи историй. 3) Перед ним часто едят попкорн. Что это?",
            answerOrHint = "Кинотеатр (или киноэкран)!"
        ),
        GameCard(
            id = "tc3",
            category = GameCategory.THREE_CLUES,
            prompt = "Угадай по 3 подсказкам: 1) Без него трудно начать утро. 2) Он бывает чёрным, с молоком или со льдом. 3) Его родина — Эфиопия. Что это?",
            answerOrHint = "Кофе!"
        ),
        GameCard(
            id = "tc4",
            category = GameCategory.THREE_CLUES,
            prompt = "Угадай по 3 подсказкам: 1) Он есть почти в каждой квартире, но его редко замечают, пока не сломается. 2) Внутри него всегда зима. 3) Ночью к нему тайно подходят за кусочком сыра. Что это?",
            answerOrHint = "Холодильник!"
        ),

        // === АЛКО-ИГРЫ ДЛЯ КОМПАНИЙ (18+, кто без алко — глоток сока/воды!) ===
        GameCard(
            id = "dg1",
            category = GameCategory.DRINKING_GAMES,
            prompt = "Я никогда не... засыпал на вечеринке раньше всех! Кто хоть раз так делал — делает глоток (кто без алкоголя — глоток сока)!",
            isAdult18Plus = true,
            isKidsFriendly = false,
            preSfxId = IpcConstants.Sfx.GLASS_CLINK
        ),
        GameCard(
            id = "dg2",
            category = GameCategory.DRINKING_GAMES,
            prompt = "Я никогда не... писал сообщение бывшим после бокала-другого! Кто грешен — делаем глоток!",
            isAdult18Plus = true,
            isKidsFriendly = false,
            preSfxId = IpcConstants.Sfx.GLASS_CLINK
        ),
        GameCard(
            id = "dg3",
            category = GameCategory.DRINKING_GAMES,
            prompt = "Я никогда не... терял телефон или ключи на празднике! У кого бывало — глоток!",
            isAdult18Plus = true,
            isKidsFriendly = false,
            preSfxId = IpcConstants.Sfx.GLASS_CLINK
        ),
        GameCard(
            id = "dg4",
            category = GameCategory.DRINKING_GAMES,
            prompt = "Я никогда не... пел в караоке так громко, что на следующий день пропал голос! Кто пел — поднимаем бокал на глоток!",
            isAdult18Plus = true,
            isKidsFriendly = false,
            preSfxId = IpcConstants.Sfx.GLASS_CLINK
        ),
        GameCard(
            id = "dg5",
            category = GameCategory.DRINKING_GAMES,
            prompt = "Я никогда не... уезжал спонтанно в другой город или страну без плана! Смелые путешественники — глоток!",
            isAdult18Plus = true,
            isKidsFriendly = false,
            preSfxId = IpcConstants.Sfx.GLASS_CLINK
        ),
        GameCard(
            id = "dg6",
            category = GameCategory.DRINKING_GAMES,
            prompt = "Угадал или глоток! Правда или ложь: в Древнем Риме солдатам иногда выдавали зарплату солью. Выберите ответ — кто не угадает, делает глоток!",
            answerOrHint = "ПРАВДА! От латинского слова sal (соль) даже произошло английское salary. Кто сказал «ложь» — глоток!",
            isAdult18Plus = true,
            isKidsFriendly = false,
            preSfxId = IpcConstants.Sfx.DRUMROLL
        ),
        GameCard(
            id = "dg7",
            category = GameCategory.DRINKING_GAMES,
            prompt = "Угадал или глоток! Правда или ложь: шампанское под пробкой находится под давлением выше, чем в автомобильной шине. Кто не угадает — глоток!",
            answerOrHint = "ПРАВДА! В бутылке шампанского около 5–6 атмосфер, а в шине авто ~2–2,5. Кто ошибся — пьёт!",
            isAdult18Plus = true,
            isKidsFriendly = false,
            preSfxId = IpcConstants.Sfx.DRUMROLL
        ),
        GameCard(
            id = "dg8",
            category = GameCategory.DRINKING_GAMES,
            prompt = "Угадал или глоток! Правда или ложь: водка замерзает при температуре минус 5 градусов. Решайте — кто не угадает, делает глоток!",
            answerOrHint = "ЛОЖЬ! Обычная 40-градусная водка замерзает примерно при минус 24–27 градусах. Кто поверил — глоток!",
            isAdult18Plus = true,
            isKidsFriendly = false,
            preSfxId = IpcConstants.Sfx.DRUMROLL
        ),
        GameCard(
            id = "dg9",
            category = GameCategory.DRINKING_GAMES,
            prompt = "Чёт или Нечет! Каждый за столом загадывает — чётное или нечётное число выпадет на кубике. Скажите мне «кинь кубик»! Кто не угадал — делает глоток!",
            isAdult18Plus = true,
            isKidsFriendly = false,
            preSfxId = IpcConstants.Sfx.DRUMROLL
        ),
        GameCard(
            id = "dg10",
            category = GameCategory.DRINKING_GAMES,
            prompt = "Орёл или Решка на глоток! Выберите сторону монетки и скажите мне «подбрось монетку». Кто не угадал — глоток!",
            isAdult18Plus = true,
            isKidsFriendly = false,
            preSfxId = IpcConstants.Sfx.DRUMROLL
        ),
        GameCard(
            id = "dg11",
            category = GameCategory.DRINKING_GAMES,
            prompt = "Запретное слово на 10 минут! С этой секунды за столом нельзя произносить слово «ТЕЛЕФОН» и «РАБОТА». Кто проговорился — делает штрафной глоток!",
            isAdult18Plus = true,
            isKidsFriendly = false,
            preSfxId = IpcConstants.Sfx.BELL
        ),
        GameCard(
            id = "dg12",
            category = GameCategory.DRINKING_GAMES,
            prompt = "Запретное слово на 5 минут! Нельзя говорить слова «ДА» и «НЕТ» — отвечайте как угодно, но без них. Кто сорвался — делает глоток!",
            isAdult18Plus = true,
            isKidsFriendly = false,
            preSfxId = IpcConstants.Sfx.BELL
        ),
        GameCard(
            id = "dg13",
            category = GameCategory.DRINKING_GAMES,
            prompt = "Категория по кругу! Называйте по очереди коктейли или напитки без повторов. У каждого 5 секунд — кто запнулся, делает глоток!",
            isAdult18Plus = true,
            isKidsFriendly = false,
            preSfxId = IpcConstants.Sfx.TIMER_TICK
        ),
        GameCard(
            id = "dg14",
            category = GameCategory.DRINKING_GAMES,
            prompt = "Категория по кругу! Называйте по очереди европейские города без повторов. Кто замялся дольше 5 секунд — глоток!",
            isAdult18Plus = true,
            isKidsFriendly = false,
            preSfxId = IpcConstants.Sfx.TIMER_TICK
        ),
        GameCard(
            id = "dg15",
            category = GameCategory.DRINKING_GAMES,
            prompt = "Весёлое правило стола на 10 минут: бокал можно брать ТОЛЬКО левой рукой! Кто взял правой — штрафной глоток!",
            isAdult18Plus = true,
            isKidsFriendly = false,
            preSfxId = IpcConstants.Sfx.FANFARE
        ),
        GameCard(
            id = "dg16",
            category = GameCategory.DRINKING_GAMES,
            prompt = "Правило «Маленького человечка»: перед каждым глотком нужно снять воображаемого маленького человечка с края бокала, а после глотка — аккуратно посадить обратно. Кто забыл — ещё глоток!",
            isAdult18Plus = true,
            isKidsFriendly = false,
            preSfxId = IpcConstants.Sfx.FANFARE
        ),

        // === ПРАВДА ИЛИ ДЕЙСТВИЕ (простые и доброжелательные варианты) ===
        GameCard(
            id = "td1",
            category = GameCategory.TRUTH_OR_DARE,
            prompt = "Правда: Какой самый смешной или нелепый случай произошёл с тобой в поездке или отпуске?"
        ),
        GameCard(
            id = "td2",
            category = GameCategory.TRUTH_OR_DARE,
            prompt = "Действие: Скажи искренний комплимент человеку, который сидит справа от тебя (или в камеру, если мы вдвоём)!"
        ),
        GameCard(
            id = "td3",
            category = GameCategory.TRUTH_OR_DARE,
            prompt = "Правда: Какая песня тебе тайно нравится, хотя ты обычно никому в этом не признаёшься?"
        ),
        GameCard(
            id = "td4",
            category = GameCategory.TRUTH_OR_DARE,
            prompt = "Действие: Изобрази голосом и интонацией диктора новостей прогноз погоды на завтра!"
        ),
        GameCard(
            id = "td5",
            category = GameCategory.TRUTH_OR_DARE,
            prompt = "Правда: Если бы можно было прямо сейчас бросить все дела и сменить профессию на любую в мире — кем бы ты стал?"
        ),
        GameCard(
            id = "td6",
            category = GameCategory.TRUTH_OR_DARE,
            prompt = "Действие: Произнеси самый короткий и самый смешной тост в своей жизни — ровно из трёх слов!"
        ),
        GameCard(
            id = "td7",
            category = GameCategory.TRUTH_OR_DARE,
            prompt = "Правда: Какую самую импульсивную покупку ты совершил за последний год?"
        ),
        GameCard(
            id = "td8",
            category = GameCategory.TRUTH_OR_DARE,
            prompt = "Действие: До следующего своего хода говори чуть более торжественным голосом, как ведущий церемонии Оскар!"
        ),
        GameCard(
            id = "td9",
            category = GameCategory.TRUTH_OR_DARE,
            prompt = "Правда: Какой совет ты бы дал самому себе 10 лет назад?"
        ),
        GameCard(
            id = "td10",
            category = GameCategory.TRUTH_OR_DARE,
            prompt = "Действие: Напей 5 секунд мелодии любой известной песни без слов — пусть остальные угадают!"
        ),
        GameCard(
            id = "td11",
            category = GameCategory.TRUTH_OR_DARE,
            prompt = "Правда 18+: Какое самое смелое или авантюрное свидание было в твоей жизни?",
            isAdult18Plus = true,
            isKidsFriendly = false
        ),
        GameCard(
            id = "td12",
            category = GameCategory.TRUTH_OR_DARE,
            prompt = "Действие 18+: Подними бокал и скажи дерзкий, но доброжелательный тост за самое весёлое приключение этого года (или сделай глоток, если пасуешь)!",
            isAdult18Plus = true,
            isKidsFriendly = false,
            preSfxId = IpcConstants.Sfx.GLASS_CLINK
        ),

        // === КОМАНДА НА КОМАНДУ (голосом, без реквизита!) ===
        GameCard(
            id = "tvt1",
            category = GameCategory.TEAM_VS_TEAM,
            prompt = "Команда на команду — «К счастью / К сожалению»! Я начинаю историю: «Мы вышли на палубу круизного лайнера в открытом море». Команда А продолжает фразой «К сожалению...», Команда Б спасает фразой «К счастью...» — поехали по кругу!",
            preSfxId = IpcConstants.Sfx.FANFARE
        ),
        GameCard(
            id = "tvt2",
            category = GameCategory.TEAM_VS_TEAM,
            prompt = "Команда на команду — «Последнее слово»! Тема: вещи, которые можно найти в чемодане туриста. Команды называют слова по очереди, пауза больше 3 секунд — балл соперникам!",
            preSfxId = IpcConstants.Sfx.TIMER_TICK
        ),
        GameCard(
            id = "tvt3",
            category = GameCategory.TEAM_VS_TEAM,
            prompt = "Команда на команду — «Объясни за 30 секунд (Alias)»! Капитан Команды А объясняет своей команде слово «КОМПАС» без однокоренных слов — время пошло!",
            answerOrHint = "Слово было: КОМПАС. Следующий ход — Команда Б!",
            preSfxId = IpcConstants.Sfx.TIMER_TICK
        ),
        GameCard(
            id = "tvt4",
            category = GameCategory.TEAM_VS_TEAM,
            prompt = "Команда на команду — «Адвокат абсурда»! Команда А за 30 секунд серьёзно доказывает, почему пиццу нужно есть с ананасами, а Команда Б — почему это преступление. Кто смешнее — тому балл!",
            preSfxId = IpcConstants.Sfx.DRUMROLL
        ),

        // === 20 ВОПРОСОВ (1-на-1 или компанией) ===
        GameCard(
            id = "q20_1",
            category = GameCategory.TWENTY_QUESTIONS,
            prompt = "Игра «20 вопросов»! Я загадал предмет, который есть почти в каждом путешествии. Задавай вопросы, на которые можно ответить только «Да» или «Нет»!",
            answerOrHint = "Загаданное слово: ЧЕМОДАН (или загранпаспорт — можешь засчитать оба близких варианта!)."
        ),
        GameCard(
            id = "q20_2",
            category = GameCategory.TWENTY_QUESTIONS,
            prompt = "Игра «20 вопросов»! Я загадал известное животное, которое умеет плавать и живёт в холодном климате. У тебя 20 вопросов «Да/Нет» — поехали!",
            answerOrHint = "Загаданное животное: ПИНГВИН!"
        ),
        GameCard(
            id = "q20_3",
            category = GameCategory.TWENTY_QUESTIONS,
            prompt = "Игра «20 вопросов»! Я загадал популярный музыкальный инструмент. Спрашивай «Да/Нет» — угадаешь быстрее, чем за 10 вопросов?",
            answerOrHint = "Загаданный инструмент: ГИТАРА!"
        )
    )

    fun filtered(
        category: GameCategory?,
        allow18Plus: Boolean,
        soloOnly: Boolean = false,
        extraCards: List<GameCard> = emptyList()
    ): List<GameCard> {
        return (allCards + extraCards).filter { card ->
            (category == null || card.category == category) &&
                (allow18Plus || !card.isAdult18Plus) &&
                (!soloOnly || card.category.soloFriendly)
        }
    }
}
