package ru.tamada.app.domain

/** One thing in every language of the app; the first variant is the one the host says. */
data class Word(val theme: WordTheme, val variants: Map<PartyLanguage, List<String>>) {
    fun inLanguage(lang: PartyLanguage): String = variants.getValue(lang).first()
}

/**
 * Words for the games that Tamada makes up and judges by itself.
 * @param manyOf «как можно больше …» in the order of [PartyLanguage]
 * @param table a thing per line, languages separated by «;» and accepted variants by «|»
 */
enum class WordTheme(private val manyOf: List<String>, table: String) {
    FRUITS(
        listOf("фруктов и ягод", "fruits and berries", "druhů ovoce", "Obstsorten und Beeren", "soorten fruit"),
        """
        яблоко;apple;jablko;Apfel;appel
        груша;pear;hruška;Birne;peer
        банан;banana;banán;Banane;banaan
        апельсин;orange;pomeranč;Orange|Apfelsine;sinaasappel
        мандарин;tangerine|mandarin;mandarinka;Mandarine;mandarijn
        лимон;lemon;citron;Zitrone;citroen
        лайм;lime;limetka;Limette;limoen
        виноград;grapes|grape;hrozny|hrozno|víno;Trauben|Traube|Weintraube;druiven|druif
        слива;plum;švestka|slíva;Pflaume|Zwetschge;pruim
        вишня|черешня;cherry|cherries;třešeň|višeň|třešně|višně;Kirsche;kers
        персик;peach;broskev;Pfirsich;perzik
        абрикос;apricot;meruňka;Aprikose|Marille;abrikoos
        клубника;strawberry;jahoda;Erdbeere;aardbei
        малина;raspberry;malina;Himbeere;framboos
        черника|голубика;blueberry;borůvka;Heidelbeere|Blaubeere;bosbes|blauwe bes
        смородина;currant;rybíz;Johannisbeere;aalbes|rode bes|zwarte bes
        ежевика;blackberry;ostružina;Brombeere;braam|bramen
        крыжовник;gooseberry;angrešt;Stachelbeere;kruisbes
        клюква;cranberry;klikva|brusinka;Cranberry|Moosbeere|Preiselbeere;cranberry|veenbes
        арбуз;watermelon;meloun|vodní meloun;Wassermelone;watermeloen
        дыня;melon;cukrový meloun|žlutý meloun;Melone|Honigmelone;meloen|honingmeloen
        ананас;pineapple;ananas;Ananas;ananas
        киви;kiwi;kiwi;Kiwi;kiwi
        манго;mango;mango;Mango;mango
        папайя;papaya;papája;Papaya;papaja
        гранат;pomegranate;granátové jablko|granát;Granatapfel;granaatappel
        инжир;fig;fík|fíky;Feige;vijg|vijgen
        финик;date|dates;datle;Dattel;dadel
        хурма;persimmon;kaki|tomel;Kaki|Persimone;kaki|persimoen
        кокос;coconut;kokos|kokosový ořech;Kokosnuss|Kokos;kokosnoot|kokos
        грейпфрут;grapefruit;grapefruit|grep;Grapefruit|Pampelmuse;grapefruit|pompelmoes
        авокадо;avocado;avokádo;Avocado;avocado
        """
    ),
    VEGETABLES(
        listOf("овощей", "vegetables", "druhů zeleniny", "Gemüsesorten", "soorten groente"),
        """
        картофель|картошка;potato;brambora|brambory;Kartoffel;aardappel
        морковь|морковка;carrot;mrkev;Karotte|Möhre;wortel
        капуста;cabbage;zelí;Kohl|Weißkohl|Rotkohl;kool
        огурец|огурцы;cucumber;okurka;Gurke;komkommer
        помидор|томат;tomato;rajče|rajčata;Tomate;tomaat|tomaten
        лук;onion;cibule;Zwiebel;ui|uien
        чеснок;garlic;česnek;Knoblauch;knoflook
        свёкла;beetroot|beet;červená řepa|řepa;Rote Bete|Rübe;rode biet|biet|bieten
        перец;pepper;paprika;Paprika;paprika
        баклажан;eggplant|aubergine;lilek|baklažán;Aubergine;aubergine
        кабачок|цукини;zucchini|courgette;cuketa;Zucchini;courgette
        тыква;pumpkin;dýně;Kürbis;pompoen
        редис|редиска|редька;radish;ředkvička|ředkev;Radieschen|Rettich;radijs
        салат;lettuce|salad;salát;Salat;sla|salade
        шпинат;spinach;špenát;Spinat;spinazie
        горох|горошек;peas|pea;hrášek|hrách;Erbsen|Erbse;erwten|erwt
        фасоль;beans|bean;fazole;Bohnen|Bohne;bonen|boon
        кукуруза;corn|maize;kukuřice;Mais;maïs
        брокколи;broccoli;brokolice;Brokkoli;broccoli
        цветная капуста;cauliflower;květák;Blumenkohl;bloemkool
        сельдерей;celery;celer;Sellerie;selderij
        спаржа;asparagus;chřest;Spargel;asperge
        петрушка;parsley;petržel;Petersilie;peterselie
        укроп;dill;kopr;Dill;dille
        """
    ),
    ANIMALS(
        listOf("животных, птиц и рыб", "animals", "zvířat", "Tiere", "dieren"),
        """
        собака|пёс;dog;pes;Hund;hond
        кошка|кот;cat;kočka|kocour;Katze|Kater;kat|poes
        корова|бык;cow|bull;kráva|býk;Kuh|Stier;koe|stier
        лошадь|конь;horse;kůň;Pferd;paard
        свинья|кабан;pig|boar;prase;Schwein;varken
        овца|баран;sheep|ram;ovce|beran;Schaf;schaap
        коза|козёл;goat;koza|kozel;Ziege;geit
        курица|петух;chicken|hen|rooster;slepice|kuře|kohout;Huhn|Hahn;kip|haan
        утка;duck;kachna;Ente;eend
        гусь;goose;husa;Gans;gans
        кролик|заяц;rabbit|hare;králík|zajíc;Kaninchen|Hase;konijn|haas
        мышь|мышка;mouse;myš;Maus;muis
        крыса;rat;krysa|potkan;Ratte;rat
        хомяк;hamster;křeček;Hamster;hamster
        волк;wolf;vlk;Wolf;wolf
        лиса|лисица;fox;liška;Fuchs;vos
        медведь;bear;medvěd;Bär;beer
        лев;lion;lev;Löwe;leeuw
        тигр;tiger;tygr;Tiger;tijger
        слон;elephant;slon;Elefant;olifant
        жираф;giraffe;žirafa;Giraffe;giraffe|giraf
        зебра;zebra;zebra;Zebra;zebra
        обезьяна;monkey|ape|gorilla;opice|gorila;Affe|Gorilla;aap|gorilla
        кенгуру;kangaroo;klokan;Känguru;kangoeroe
        верблюд;camel;velbloud;Kamel;kameel
        олень|лось;deer|elk|moose;jelen|los|srna;Hirsch|Elch|Reh;hert|eland|ree
        ёж|ёжик;hedgehog;ježek;Igel;egel
        белка;squirrel;veverka;Eichhörnchen;eekhoorn
        крокодил;crocodile|alligator;krokodýl;Krokodil;krokodil
        змея;snake;had;Schlange;slang
        черепаха;turtle|tortoise;želva;Schildkröte;schildpad
        лягушка|жаба;frog|toad;žába;Frosch|Kröte;kikker|pad
        рыба;fish;ryba;Fisch;vis
        акула;shark;žralok;Hai;haai
        кит;whale;velryba;Wal;walvis
        дельфин;dolphin;delfín;Delfin;dolfijn
        осьминог;octopus;chobotnice;Oktopus|Krake;octopus|inktvis
        орёл;eagle;orel;Adler;adelaar|arend
        сова;owl;sova;Eule;uil
        попугай;parrot;papoušek;Papagei;papegaai
        пингвин;penguin;tučňák;Pinguin;pinguïn
        воробей;sparrow;vrabec;Spatz|Sperling;mus
        голубь;pigeon|dove;holub;Taube;duif
        бегемот|гиппопотам;hippo|hippopotamus;hroch;Nilpferd|Flusspferd;nijlpaard
        носорог;rhino|rhinoceros;nosorožec;Nashorn;neushoorn
        осёл|ослик;donkey;osel;Esel;ezel
        панда;panda;panda;Panda;panda
        пчела|оса;bee|wasp;včela|vosa;Biene|Wespe;bij|wesp
        муравей;ant;mravenec;Ameise;mier
        бабочка;butterfly;motýl;Schmetterling;vlinder
        паук;spider;pavouk;Spinne;spin
        муха|комар;fly|mosquito;moucha|komár;Fliege|Mücke;vlieg|mug
        """
    ),
    CLOTHES(
        listOf("предметов одежды и обуви", "clothes", "kusů oblečení", "Kleidungsstücke", "kledingstukken"),
        """
        рубашка;shirt;košile;Hemd;overhemd
        футболка|майка;T-shirt;tričko;T-Shirt;T-shirt
        брюки|штаны;trousers|pants;kalhoty;Hose;broek
        джинсы;jeans;džíny|rifle;Jeans;spijkerbroek|jeans
        юбка;skirt;sukně;Rock;rok
        платье;dress;šaty;Kleid;jurk
        куртка;jacket;bunda;Jacke;jas|jack
        пальто|плащ;coat|raincoat;kabát|plášť;Mantel;mantel|regenjas
        свитер|кофта|джемпер;sweater|jumper|pullover|hoodie;svetr|mikina;Pullover|Pulli;trui|sweater
        носки|носок;socks|sock;ponožky|ponožka;Socken|Socke;sokken|sok
        ботинки|туфли|кроссовки|ботинок;shoes|sneakers|shoe;boty|bota|tenisky;Schuhe|Schuh|Turnschuhe;schoenen|schoen
        сапоги|сапог;boots|boot;holínky|kozačky;Stiefel;laarzen|laars
        тапочки|тапки;slippers;pantofle|bačkory;Hausschuhe|Pantoffeln;pantoffels|sloffen
        шапка|шляпа|кепка;hat|cap|beanie;čepice|klobouk|kšiltovka;Mütze|Hut|Kappe;muts|hoed|pet
        шарф;scarf;šála;Schal;sjaal
        перчатки|варежки;gloves|glove|mittens;rukavice;Handschuhe|Handschuh;handschoenen|handschoen
        пиджак|костюм;suit|blazer;oblek|sako;Anzug|Sakko;pak|colbert
        галстук|бабочка;tie|bow tie;kravata|motýlek;Krawatte|Fliege;stropdas|strik
        ремень|пояс;belt;pásek|opasek;Gürtel;riem
        шорты;shorts;šortky|kraťasy;Shorts|kurze Hose;korte broek|shorts
        пижама;pyjamas;pyžamo;Schlafanzug|Pyjama;pyjama
        халат;bathrobe|robe;župan;Bademantel;badjas
        купальник|плавки;swimsuit;plavky;Badeanzug|Badehose;badpak|zwembroek
        блузка;blouse;halenka;Bluse;blouse
        колготки;tights;punčocháče;Strumpfhose;panty|maillot
        """
    ),
    HOME(
        listOf("предметов в доме", "things in a house", "věcí v domě", "Dinge im Haus", "dingen in huis"),
        """
        стол;table|desk;stůl;Tisch;tafel
        стул;chair;židle;Stuhl;stoel
        кровать;bed;postel;Bett;bed
        диван;sofa|couch;pohovka|gauč;Sofa|Couch;bank|sofa
        кресло;armchair;křeslo;Sessel;fauteuil
        шкаф;wardrobe|closet|cupboard;skříň;Schrank;kast
        лампа|люстра;lamp;lampa|lustr;Lampe;lamp
        зеркало;mirror;zrcadlo;Spiegel;spiegel
        ковёр;carpet|rug;koberec;Teppich;tapijt|vloerkleed
        окно;window;okno;Fenster;raam
        дверь;door;dveře;Tür;deur
        холодильник;fridge|refrigerator;lednice|lednička;Kühlschrank;koelkast
        чайник;kettle;konvice;Wasserkocher|Teekanne;waterkoker|theepot
        телевизор;television|TV;televize|televizor;Fernseher;televisie
        компьютер|ноутбук;computer|laptop;počítač|notebook;Computer|Laptop;computer|laptop
        подушка;pillow|cushion;polštář;Kissen;kussen
        одеяло|плед;blanket;deka|peřina;Decke;deken
        часы;clock;hodiny;Uhr;klok
        ложка;spoon;lžíce|lžička;Löffel;lepel
        вилка;fork;vidlička;Gabel;vork
        нож;knife;nůž;Messer;mes
        тарелка;plate;talíř;Teller;bord
        чашка|кружка;cup|mug;hrnek|šálek;Tasse;kopje|mok|beker
        стакан|бокал;glass;sklenice|sklenička;Glas;glas
        кастрюля;pot|saucepan;kastrol|rendlík;Topf;pan
        сковорода|сковородка;frying pan;pánev;Pfanne;koekenpan
        ключ;key;klíč;Schlüssel;sleutel
        телефон;phone|telephone;telefon|mobil;Telefon|Handy;telefoon
        книга;book;kniha;Buch;boek
        молоток;hammer;kladivo;Hammer;hamer
        утюг;iron;žehlička;Bügeleisen;strijkijzer
        полотенце;towel;ručník;Handtuch;handdoek
        """
    ),
    TRANSPORT(
        listOf("видов транспорта", "means of transport", "dopravních prostředků", "Verkehrsmittel", "vervoermiddelen"),
        """
        машина|автомобиль;car;auto;Auto;auto
        автобус;bus|coach;autobus;Bus;bus
        трамвай;tram|streetcar;tramvaj|šalina;Straßenbahn|Tram;tram
        троллейбус;trolleybus;trolejbus;Trolleybus|Oberleitungsbus;trolleybus
        поезд|электричка;train;vlak;Zug;trein
        метро;subway|metro|underground;metro;U-Bahn;metro
        самолёт;plane|airplane|aeroplane;letadlo;Flugzeug;vliegtuig
        вертолёт;helicopter;vrtulník|helikoptéra;Hubschrauber|Helikopter;helikopter
        корабль|теплоход;ship;loď;Schiff;schip
        лодка;boat;člun|loďka;Boot;boot
        яхта;yacht;jachta;Jacht;jacht
        паром;ferry;trajekt;Fähre;veerboot|pont
        велосипед;bicycle|bike;kolo;Fahrrad|Rad;fiets
        мотоцикл;motorcycle|motorbike;motorka|motocykl;Motorrad;motorfiets|motor
        самокат|скутер;scooter;koloběžka|skútr;Roller;step|scooter
        такси;taxi|cab;taxi|taxík;Taxi;taxi
        грузовик;truck|lorry;nákladní auto|náklaďák;Lastwagen|LKW;vrachtwagen
        трактор;tractor;traktor;Traktor;tractor|trekker
        ракета;rocket;raketa;Rakete;raket
        воздушный шар;hot air balloon|balloon;balón;Heißluftballon|Ballon;luchtballon
        подводная лодка;submarine;ponorka;U-Boot;duikboot|onderzeeër
        скорая помощь|скорая;ambulance;sanitka;Krankenwagen;ambulance|ziekenwagen
        """
    ),
    COUNTRIES(
        listOf("стран", "countries", "zemí", "Länder", "landen"),
        """
        Россия;Russia;Rusko;Russland;Rusland
        Чехия;Czechia|Czech Republic;Česko|Česká republika;Tschechien;Tsjechië
        Германия;Germany;Německo;Deutschland;Duitsland
        Нидерланды|Голландия;the Netherlands|Netherlands|Holland;Nizozemsko|Holandsko;Niederlande|Holland;Nederland|Holland
        Франция;France;Francie;Frankreich;Frankrijk
        Италия;Italy;Itálie;Italien;Italië
        Испания;Spain;Španělsko;Spanien;Spanje
        Португалия;Portugal;Portugalsko;Portugal;Portugal
        Великобритания|Англия|Британия;England|United Kingdom|Great Britain|Britain;Velká Británie|Anglie|Británie;England|Großbritannien;Engeland|Groot-Brittannië
        Америка|США|Соединённые Штаты;America|USA|United States;Amerika|Spojené státy|USA;Amerika|USA|Vereinigte Staaten;Amerika|Verenigde Staten|USA
        Канада;Canada;Kanada;Kanada;Canada
        Мексика;Mexico;Mexiko;Mexiko;Mexico
        Бразилия;Brazil;Brazílie;Brasilien;Brazilië
        Аргентина;Argentina;Argentina;Argentinien;Argentinië
        Чили;Chile;Chile;Chile;Chili
        Перу;Peru;Peru;Peru;Peru
        Куба;Cuba;Kuba;Kuba;Cuba
        Китай;China;Čína;China;China
        Япония;Japan;Japonsko;Japan;Japan
        Корея|Южная Корея;Korea|South Korea;Korea|Jižní Korea;Korea|Südkorea;Korea|Zuid-Korea
        Индия;India;Indie;Indien;India
        Таиланд;Thailand;Thajsko;Thailand;Thailand
        Вьетнам;Vietnam;Vietnam;Vietnam;Vietnam
        Австралия;Australia;Austrálie;Australien;Australië
        Египет;Egypt;Egypt;Ägypten;Egypte
        Марокко;Morocco;Maroko;Marokko;Marokko
        Кения;Kenya;Keňa;Kenia;Kenia
        Израиль;Israel;Izrael;Israel;Israël
        Турция;Turkey;Turecko;Türkei;Turkije
        Греция;Greece;Řecko;Griechenland;Griekenland
        Польша;Poland;Polsko;Polen;Polen
        Украина;Ukraine;Ukrajina;Ukraine;Oekraïne
        Беларусь|Белоруссия;Belarus;Bělorusko;Belarus|Weißrussland;Belarus|Wit-Rusland
        Словакия;Slovakia;Slovensko;Slowakei;Slowakije
        Австрия;Austria;Rakousko;Österreich;Oostenrijk
        Швейцария;Switzerland;Švýcarsko;Schweiz;Zwitserland
        Бельгия;Belgium;Belgie;Belgien;België
        Дания;Denmark;Dánsko;Dänemark;Denemarken
        Швеция;Sweden;Švédsko;Schweden;Zweden
        Норвегия;Norway;Norsko;Norwegen;Noorwegen
        Финляндия;Finland;Finsko;Finnland;Finland
        Исландия;Iceland;Island;Island;IJsland
        Ирландия;Ireland;Irsko;Irland;Ierland
        Венгрия;Hungary;Maďarsko;Ungarn;Hongarije
        Румыния;Romania;Rumunsko;Rumänien;Roemenië
        Болгария;Bulgaria;Bulharsko;Bulgarien;Bulgarije
        Сербия;Serbia;Srbsko;Serbien;Servië
        Хорватия;Croatia;Chorvatsko;Kroatien;Kroatië
        Казахстан;Kazakhstan;Kazachstán;Kasachstan;Kazachstan
        Грузия;Georgia;Gruzie;Georgien;Georgië
        Армения;Armenia;Arménie;Armenien;Armenië
        Литва;Lithuania;Litva;Litauen;Litouwen
        Латвия;Latvia;Lotyšsko;Lettland;Letland
        Эстония;Estonia;Estonsko;Estland;Estland
        """
    ),
    COLOURS(
        listOf("цветов и оттенков", "colours", "barev", "Farben", "kleuren"),
        """
        красный;red;červená;Rot;rood
        синий|голубой;blue;modrá;Blau;blauw
        зелёный;green;zelená;Grün;groen
        жёлтый;yellow;žlutá;Gelb;geel
        оранжевый;orange;oranžová;Orange;oranje
        фиолетовый|сиреневый;purple|violet;fialová;Lila|Violett;paars
        розовый;pink;růžová;Rosa|Pink;roze
        чёрный;black;černá;Schwarz;zwart
        белый;white;bílá;Weiß;wit
        серый;grey|gray;šedá;Grau;grijs
        коричневый;brown;hnědá;Braun;bruin
        золотой;gold|golden;zlatá;Gold;goud
        серебряный|серебристый;silver;stříbrná;Silber;zilver
        бежевый;beige;béžová;Beige;beige
        бирюзовый;turquoise;tyrkysová;Türkis;turkoois|turquoise
        """
    ),
    BODY(
        listOf("частей тела", "parts of the body", "částí těla", "Körperteile", "lichaamsdelen"),
        """
        голова;head;hlava;Kopf;hoofd
        рука;hand|arm;ruka|paže;Hand|Arm;hand|arm
        нога;leg|foot;noha;Bein|Fuß;been|voet
        глаз|глаза;eye;oko|oči;Auge;oog|ogen
        ухо|уши;ear;ucho|uši;Ohr;oor|oren
        нос;nose;nos;Nase;neus
        рот;mouth;ústa|pusa;Mund;mond
        зуб|зубы;tooth|teeth;zub|zuby;Zahn|Zähne;tand
        язык;tongue;jazyk;Zunge;tong
        шея;neck;krk;Hals|Nacken;nek|hals
        плечо|плечи;shoulder;rameno;Schulter;schouder
        локоть;elbow;loket;Ellbogen;elleboog
        палец|пальцы;finger|thumb|toe;prst|palec;Finger|Daumen|Zeh;vinger|duim|teen
        колено;knee;koleno;Knie;knie
        спина;back;záda;Rücken;rug
        живот;belly|stomach;břicho;Bauch;buik
        грудь;chest|breast;hruď|prsa;Brust;borst
        сердце;heart;srdce;Herz;hart
        волосы;hair;vlasy;Haare|Haar;haar
        лоб;forehead;čelo;Stirn;voorhoofd
        щека|щёки;cheek;tvář;Wange|Backe;wang
        подбородок;chin;brada;Kinn;kin
        губы|губа;lips|lip;rty|ret;Lippen|Lippe;lippen|lip
        пятка;heel;pata;Ferse;hiel
        ноготь|ногти;nail;nehet|nehty;Nagel|Fingernagel;nagel
        """
    );

    val words: List<Word> = table.trim().lines().map { line ->
        val columns = line.trim().split(";")
        require(columns.size == PartyLanguage.entries.size) { line }
        Word(this, PartyLanguage.entries.zip(columns.map { it.split("|") }).toMap())
    }

    fun manyOf(lang: PartyLanguage): String = manyOf[lang.ordinal]
}
