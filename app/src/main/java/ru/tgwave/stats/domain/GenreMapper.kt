package ru.tgwave.stats.domain

import java.util.Locale

object GenreMapper {

    const val DEFAULT_TG_GENRE = "Андеграунд / ТГ-эксклюзив"

    val allBaseGenres: List<String> = listOf(
        "Хип-хоп и рэп",
        "Электроника",
        "Поп",
        "Рок",
        "Инди и альтернатива",
        "Фонк и дрифт",
        "R&B и соул",
        "Метал",
        "Лоу-фай и чилл",
        "Джаз и блюз",
        "Классика и саундтреки",
        "Танцевальная",
        "Авторская и барды",
        DEFAULT_TG_GENRE
    )

    private val paletteByGenre: Map<String, Long> = mapOf(
        "Хип-хоп и рэп" to 0xFFFED42BL,
        "Электроника" to 0xFF00D2FFL,
        "Поп" to 0xFFFF4D6DL,
        "Рок" to 0xFFFF6B35L,
        "Инди и альтернатива" to 0xFF7B61FFL,
        "Фонк и дрифт" to 0xFFC77DFFL,
        "R&B и соул" to 0xFF00E5A3L,
        "Метал" to 0xFFE63946L,
        "Лоу-фай и чилл" to 0xFF4CC9F0L,
        "Джаз и блюз" to 0xFFFFB703L,
        "Классика и саундтреки" to 0xFFA8DADCL,
        "Танцевальная" to 0xFFFF2E93L,
        "Авторская и барды" to 0xFFFF9F1CL,
        DEFAULT_TG_GENRE to 0xFF9D4EDDL
    )

    private val fallbackPalette = listOf(
        0xFFFED42BL,
        0xFFFF4D6DL,
        0xFF7B61FFL,
        0xFF00D2FFL,
        0xFF00E5A3L,
        0xFFFF6B35L,
        0xFFC77DFFL
    )

    private val specificPriority = listOf(
        "Фонк и дрифт",
        "Лоу-фай и чилл",
        "Метал",
        "Джаз и блюз",
        "Классика и саундтреки",
        "Авторская и барды",
        "R&B и соул",
        "Танцевальная",
        "Инди и альтернатива",
        "Хип-хоп и рэп",
        "Электроника",
        "Рок",
        "Поп"
    )

    fun colorForGenre(genre: String): Long {
        paletteByGenre[genre]?.let { return it }
        val idx = (genre.hashCode() and 0x7FFFFFFF) % fallbackPalette.size
        return fallbackPalette[idx]
    }

    fun normalizeApiGenre(rawGenre: String?): String? {
        if (rawGenre.isNullOrBlank()) return null
        val g = rawGenre.trim().lowercase(Locale.ROOT)
        return when {
            "phonk" in g || "фонк" in g || "drift" in g || "memphis" in g ->
                "Фонк и дрифт"

            "lo-fi" in g || "lofi" in g || "chillhop" in g || "chillwave" in g ||
                "chill" in g || "ambient" in g || "downtempo" in g || "relax" in g ||
                "meditation" in g || "newage" in g || "new age" in g || "trip-hop" in g || "trip hop" in g ->
                "Лоу-фай и чилл"

            "metal" in g || "hardcore" in g || "deathcore" in g || "metalcore" in g ||
                "grindcore" in g || "thrash" in g || "doom" in g || "black" == g ||
                "метал" in g || "djent" in g || "sludge" in g || "nu-metal" in g || "numetal" in g ->
                "Метал"

            "hip-hop" in g || "hip hop" in g || "hiphop" in g || "rap" in g || "рэп" in g ||
                "trap" in g || "трэп" in g || "drill" in g || "grime" in g || "boom bap" in g ||
                "cloud rap" in g || "emo rap" in g || "rusrap" in g || "foreignrap" in g ||
                "plugg" in g || "rage" in g || "g-funk" in g ->
                "Хип-хоп и рэп"

            "house" in g || "disco" in g || "nu-disco" in g || "dance" in g ||
                "club" in g || "eurodance" in g || "edm" in g || "deep house" in g ||
                "tech house" in g || "progressive house" in g || "tropical" in g ||
                "dancehall" in g || "uk garage" in g || "garage" in g || "танцевальн" in g ->
                "Танцевальная"

            "electronic" in g || "электрон" in g || "techno" in g || "trance" in g ||
                "dnb" in g || "drum & bass" in g || "drum and bass" in g || "neurofunk" in g ||
                "dubstep" in g || "synthwave" in g || "retrowave" in g || "witch house" in g ||
                "hardstyle" in g || "rave" in g || "breakbeat" in g || "idm" in g ||
                "electro" in g || "synth" in g || "jungle" in g || "dub" == g || "hardbass" in g ->
                "Электроника"

            "indie" in g || "alternative" in g || "альтернатив" in g || "post-punk" in g ||
                "postpunk" in g || "пост-панк" in g || "постпанк" in g || "shoegaze" in g ||
                "dream pop" in g || "dreampop" in g || "bedroom pop" in g || "emo" in g ||
                "britpop" in g || "grunge" in g || "local-indie" in g || "инди" in g ||
                "new wave" in g || "post-rock" in g || "math rock" in g || "midwest" in g ||
                "art rock" in g || "darkwave" in g || "coldwave" in g ->
                "Инди и альтернатива"

            "rock" in g || "punk" in g || "панк" in g || "рок" in g ||
                "rusrock" in g || "allrock" in g || "hardrock" in g || "ukrrock" in g ||
                "foreignrock" in g || "prog" in g || "psych" in g || "garage rock" in g ||
                "pop-punk" in g || "pop punk" in g || "ska" in g || "classic rock" in g ->
                "Рок"

            "r&b" in g || "rnb" in g || "soul" in g || "funk" in g || "neo-soul" in g ||
                "соул" in g || "фанк" in g || "gospel" in g || "motown" in g ->
                "R&B и соул"

            "jazz" in g || "blues" in g || "джаз" in g || "блюз" in g ||
                "swing" in g || "bossa" in g || "bebop" in g ->
                "Джаз и блюз"

            "classical" in g || "soundtrack" in g || "score" in g || "opera" in g ||
                "классик" in g || "саундтрек" in g || "films" in g || "videogame" in g ||
                "animated" in g || "orchestral" in g || "symphon" in g || "piano" == g ||
                "neoclassical" in g || "cinematic" in g ->
                "Классика и саундтреки"

            "авторы-исполнители" in g || "авторская" in g || "singer/songwriter" in g ||
                "singer-songwriter" in g || "folk" in g || "фолк" in g || "bard" in g ||
                "бард" in g || "shanson" in g || "шансон" in g || "chanson" in g ||
                "country" in g || "кантри" in g || "acoustic" in g || "акустик" in g ->
                "Авторская и барды"

            "hyperpop" in g || "synthpop" in g || "electropop" in g || "europop" in g ||
                "k-pop" in g || "kpop" in g || "j-pop" in g || "jpop" in g ||
                "rus-pop" in g || "ruspop" in g || "rusestrada" in g || "estrada" in g ||
                "pop" in g || "поп" in g || "reggaeton" in g || "latin" in g || "afrobeat" in g ||
                "reggae" in g ->
                "Поп"

            g in setOf("music", "музыка", "other", "misc", "russian", "russia", "seen live", "favorites", "favourite") ->
                null

            else -> null
        }
    }

    fun pickBestGenre(candidates: List<String?>, artist: String, title: String): String {
        val normalized = candidates.mapNotNull { normalizeApiGenre(it) }
        if (normalized.isNotEmpty()) {
            // Count votes per normalized base genre; break ties by specificity
            val counts = normalized.groupingBy { it }.eachCount()
            val winner = counts.entries.maxWithOrNull(
                compareBy<Map.Entry<String, Int>>(
                    { it.value },
                    { entry ->
                        val idx = specificPriority.indexOf(entry.key)
                        if (idx >= 0) specificPriority.size - idx else 0
                    }
                )
            )?.key
            if (winner != null) return winner
        }
        return inferGenreFromText(artist, title)
    }

    private fun matchesArtistKeyword(haystack: String, keyword: String): Boolean {
        return if (keyword.length <= 4) {
            Regex("(^|[^\\p{L}\\p{Nd}])${Regex.escape(keyword)}([^\\p{L}\\p{Nd}]|$)").containsMatchIn(haystack)
        } else {
            keyword in haystack
        }
    }

    fun inferGenreFromText(artist: String, title: String): String {
        val combined = "$artist $title".lowercase(Locale.ROOT).replace('ё', 'е')
        if (combined.contains("неизвестный артист")) {
            return DEFAULT_TG_GENRE
        }

        // Keyword cues common in Telegram MP3s and remixes
        when {
            "phonk" in combined || "drift" in combined || "фонк" in combined || "memphis" in combined ->
                return "Фонк и дрифт"
            "lo-fi" in combined || "lofi" in combined || "chillhop" in combined || "ambient" in combined ->
                return "Лоу-фай и чилл"
            "dnb" in combined || "drum & bass" in combined || "drum and bass" in combined ||
                "techno" in combined || "hardstyle" in combined || "trance" in combined ||
                "neurofunk" in combined || "dubstep" in combined || "synthwave" in combined ->
                return "Электроника"
            "house remix" in combined || "deep house" in combined || "club mix" in combined ->
                return "Танцевальная"
        }

        val hipHopArtists = listOf(
            "miyagi", "andy panda", "скриптонит", "scriptonite", "oxxxymiron", "оксимирон",
            "kizaru", "big baby tape", "friendly thug", "alblak", "basta", "баста",
            "macan", "saluki", "lizer", "pharaoh", "obladaet", "feduk", "markul",
            "kendrick", "drake", "travis scott", "kanye", "eminem", "playboi carti",
            "future", "metro boomin", "21 savage", "a\$ap", "asap rocky", "tyler, the creator",
            "morgenshtern", "моргенштерн", "og buda", "mayot", "soda luv", "toxis", "icegergert",
            "scally milano", "madk1d", "bushido zho", "heronwater", "aarne", "lovv66",
            "boulevard depo", "хаски", "husky", "atl", "face", "фейс", "lsp", "лсп",
            "noize mc", "макс корж", "max korzh", "каспийский груз", "10age", "sqwoz bab",
            "lil peep", "xxxtentacion", "juice wrld", "yeat", "ken carson", "destroy lonely",
            "don toliver", "offset", "lil uzi", "j. cole", "post malone", "2pac", "biggie"
        )
        if (hipHopArtists.any { matchesArtistKeyword(combined, it) }) return "Хип-хоп и рэп"

        val metalArtists = listOf(
            "metallica", "rammstein", "system of a down", "bring me the horizon", "slipknot",
            "iron maiden", "megadeth", "slayer", "pantera", "black sabbath", "disturbed",
            "avenged sevenfold", "architects", "bad omens", "spiritbox", "ария", "эпидемия",
            "stigmata", "origami", "korn", "deftones"
        )
        if (metalArtists.any { matchesArtistKeyword(combined, it) }) return "Метал"

        val indieArtists = listOf(
            "молчат дома", "molchat doma", "буерак", "перемотка", "дайте танк", "сироткин",
            "sirotkin", "сбпч", "кис-кис", "увула", "buerak", "chernikovskaya hata",
            "черниковская хата", "свидание", "полматери", "плм", "алена швец", "монеточка",
            "электрофорез", "shortparis", "tame impala", "arctic monkeys", "radiohead",
            "cigarettes after sex", "the neighbourhood", "mac demarco", "clairo", "mitski",
            "tv girl", "the smiths", "joy division", "the cure", "strok", "the strokes",
            "beach house", "current joys", "surf curse", "pastel ghost", "mareux"
        )
        if (indieArtists.any { matchesArtistKeyword(combined, it) }) return "Инди и альтернатива"

        val rockArtists = listOf(
            "кино", "цой", "король и шут", "киш", "земфира", "сплин", "би-2", "би2", "мумий тролль",
            "три дня дождя", "нервы", "пошлая молли", "порнофильмы", "lumen", "агата кристи",
            "наутилус", "ддт", "секция", "сектор газа", "гражданская оборона", "гроб", "пикник",
            "кукрыниксы", "аукцыон", "звери", "смысловые галлюцинации", "валентин стрыкало",
            "linkin park", "nirvana", "queen", "muse", "green day", "blink-182", "my chemical romance",
            "fall out boy", "red hot chili peppers", "foo fighters", "paramore", "twenty one pilots",
            "ac/dc", "led zeppelin", "pink floyd", "oasis", "gorillaz", "imagine dragons"
        )
        if (rockArtists.any { matchesArtistKeyword(combined, it) }) return "Рок"

        val electronicArtists = listOf(
            "daft punk", "fred again", "skrillex", "flume", "odesza", "disclosure",
            "ic3peak", "cream soda", "deadmau5", "m83", "kavinsky", "gesaffelstein",
            "crystal castles", "bicep", "anyma", "charlotte de witte", "boris brejcha",
            "aphex twin", "burial", "four tet", "justice", "salem", "sidewalks and skeletons",
            "lazerhawk", "carpenter brut", "perturbator", "kordhell", "dvrst", "playaphonk"
        )
        if (electronicArtists.any { matchesArtistKeyword(combined, it) }) {
            return if ("kordhell" in combined || "dvrst" in combined || "playaphonk" in combined) {
                "Фонк и дрифт"
            } else {
                "Электроника"
            }
        }

        val danceArtists = listOf(
            "calvin harris", "david guetta", "tiesto", "avicii", "martin garrix",
            "peggy gou", "fisher", "imany", "filatov & karas", "artik & asti", "lost frequencies"
        )
        if (danceArtists.any { matchesArtistKeyword(combined, it) }) return "Танцевальная"

        val rnbArtists = listOf(
            "the weeknd", "weeknd", "frank ocean", "sza", "daniel caesar", "steve lacy",
            "brent faiyaz", "khalid", "h.e.r.", "anderson .paak", "bruno mars", "иван дорн",
            "jony", "джони", "hammali", "navai", "jah khalib"
        )
        if (rnbArtists.any { matchesArtistKeyword(combined, it) }) return "R&B и соул"

        val popArtists = listOf(
            "billie eilish", "lana del rey", "dua lipa", "taylor swift", "ariana grande",
            "charli xcx", "sabrina carpenter", "olivia rodrigo", "lady gaga", "rihanna",
            "анна асти", "anna asti", "zivert", "егор крид", "моя мишель", "полина гагарина",
            "мот", "instasamka", "nyusha", "дима билан", "сергей лазарев", "дора", "мэйби бэйби",
            "мария чайковская", "триагрутрика", "ёлка", "елка", "винтаж", "руки вверх", "тату", "t.a.t.u"
        )
        if (popArtists.any { matchesArtistKeyword(combined, it) }) return "Поп"

        if ("remix" in combined || "mix" in combined || "vip" in combined) return "Электроника"

        return DEFAULT_TG_GENRE
    }
}
