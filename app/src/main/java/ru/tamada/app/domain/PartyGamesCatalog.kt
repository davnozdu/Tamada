package ru.tamada.app.domain

import ru.tamada.ipc.IpcConstants

enum class GameCategory(val titleRu: String, val emoji: String, val soloFriendly: Boolean = true) {
    TRUTH_OR_FAKE("Верю — не верю", "🤔", true),
    WOULD_YOU_RATHER("Что бы ты выбрал?", "⚖️", true),
    SOLO_TRIVIA("Блиц-викторина", "🧠", true),
    THREE_CLUES("3 подсказки", "🔍", true),
    DANETKI("Данетки", "🕵️", true),
    GUESS_MOVIE("Угадай фильм", "🎬", true),
    FIVE_SECONDS("3 вещи за 5 сек", "⏱", true),
    WHO_AMONG_US("Кто из нас?", "👉", false),
    SEATED_CHARADES("Тихий Крокодил", "🎭", false),
    KIDS_RIDDLES("Детские загадки", "🎅", false),
    DANCE_PAUSE("Танцевальная пауза", "💃", false)
}

data class GameCard(
    val id: String,
    val category: GameCategory,
    val prompt: String,
    val answerOrHint: String? = null,
    val isAdult18Plus: Boolean = false,
    val isKidsFriendly: Boolean = true,
    val preSfxId: String = IpcConstants.Sfx.DRUMROLL
)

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
            id = "tf2",
            category = GameCategory.TRUTH_OR_FAKE,
            prompt = "Верю или не верю: у осьминога три сердца и голубая кровь.",
            answerOrHint = "ПРАВДА! Два сердца качают кровь к жабрам, а третье — по всему телу."
        ),
        GameCard(
            id = "tf3",
            category = GameCategory.TRUTH_OR_FAKE,
            prompt = "Верю или не верю: Эйфелева башня летом становится примерно на 15 сантиметров выше, чем зимой.",
            answerOrHint = "ПРАВДА! Металл расширяется от летней жары."
        ),
        GameCard(
            id = "tf4",
            category = GameCategory.TRUTH_OR_FAKE,
            prompt = "Верю или не верю: бананы с точки зрения ботаники — это ягоды, а клубника — нет.",
            answerOrHint = "ПРАВДА! Банан и арбуз — ягоды, а клубника — ложная ягода (многоорешек)."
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
            id = "gm2",
            category = GameCategory.GUESS_MOVIE,
            prompt = "Угадай фильм: Маленький мальчик остался один дома на Рождество и устроил двум взрослым ворам полосу препятствий на грани выживания.",
            answerOrHint = "«Один дома»!"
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
        )
    )

    fun filtered(category: GameCategory?, allow18Plus: Boolean, soloOnly: Boolean = false): List<GameCard> {
        return allCards.filter { card ->
            (category == null || card.category == category) &&
                (allow18Plus || !card.isAdult18Plus) &&
                (!soloOnly || card.category.soloFriendly)
        }
    }
}
