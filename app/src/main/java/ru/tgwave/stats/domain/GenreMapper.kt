package ru.tgwave.stats.domain

import java.util.Locale

object GenreMapper {

    const val DEFAULT_TG_GENRE = "Андеграунд / ТГ-эксклюзив"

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

    fun colorForGenre(genre: String): Long {
        paletteByGenre[genre]?.let { return it }
        val idx = (genre.hashCode() and 0x7FFFFFFF) % fallbackPalette.size
        return fallbackPalette[idx]
    }

    fun normalizeApiGenre(rawGenre: String?): String? {
        if (rawGenre.isNullOrBlank()) return null
        val g = rawGenre.trim().lowercase(Locale.ROOT)
        return when {
            "phonk" in g || "фонк" in g -> "Фонк и дрифт"
            "авторы-исполнители" in g || "авторская" in g || "singer/songwriter" in g || "folk" in g || "фолк" in g ||
                "bard" in g || "shanson" in g || "шансон" in g ->
                "Авторская и барды"
            "hip-hop" in g || "hip hop" in g || "rap" in g || "рэп" in g || "trap" in g || "трэп" in g || "grime" in g ||
                "rusrap" in g || "foreignrap" in g ->
                "Хип-хоп и рэп"
            "lo-fi" in g || "lofi" in g || "chill" in g || "ambient" in g ||
                "relax" in g || "meditation" in g || "newage" in g ->
                "Лоу-фай и чилл"
            "dance" in g || "house" in g || "club" in g || "disco" in g ->
                "Танцевальная"
            "electronic" in g || "электронная" in g || "edm" in g || "techno" in g || "trance" in g || "drum" in g || "dnb" in g || "dubstep" in g || "synth" in g || "electro" in g ->
                "Электроника"
            "indie" in g || "alternative" in g || "альтернатива" in g || "post-punk" in g || "postpunk" in g ||
                "local-indie" in g || "grunge" in g || "инди" in g ->
                "Инди и альтернатива"
            "metal" in g || "hardcore" in g || "death" in g || "метал" in g ->
                "Метал"
            "rock" in g || "punk" in g || "рок" in g ||
                "rusrock" in g || "allrock" in g || "hardrock" in g || "ukrrock" in g || "foreignrock" in g || "prog" in g ->
                "Рок"
            "r&b" in g || "rnb" in g || "soul" in g || "funk" in g ->
                "R&B и соул"
            "jazz" in g || "blues" in g || "джаз" in g ->
                "Джаз и блюз"
            "classical" in g || "soundtrack" in g || "score" in g || "opera" in g || "классик" in g ||
                "films" in g || "videogame" in g || "animated" in g ->
                "Классика и саундтреки"
            "pop" in g || "поп" in g || "k-pop" in g || "rus-pop" in g ||
                "rusestrada" in g || "estrada" in g ->
                "Поп"
            g != "music" && g != "музыка" ->
                rawGenre.trim().replaceFirstChar { it.titlecase(Locale.ROOT) }
            else -> null
        }
    }

    fun inferGenreFromText(artist: String, title: String): String {
        val combined = "$artist $title".lowercase(Locale.ROOT)

        // Keyword cues common in Telegram MP3s and remixes
        when {
            "phonk" in combined || "drift" in combined || "фонк" in combined || "memphis" in combined ->
                return "Фонк и дрифт"
            "lo-fi" in combined || "lofi" in combined || "chillhop" in combined ->
                return "Лоу-фай и чилл"
            "dnb" in combined || "drum & bass" in combined || "drum and bass" in combined ||
                "techno" in combined || "hardstyle" in combined || "trance" in combined ||
                "house remix" in combined || "neurofunk" in combined ->
                return "Электроника"
            "slowed" in combined || "reverb" in combined || "speed up" in combined || "nightcore" in combined -> {
                // Check if artist matches hip-hop or pop/phonk first below; otherwise keep searching
            }
        }

        // Well-known artists heuristic (offline resilience)
        val hipHopArtists = listOf(
            "miyagi", "andy panda", "скриптонит", "scriptonite", "oxxxymiron", "оксимирон",
            "kizaru", "big baby tape", "friendly thug", "alblak", "basta", "баста",
            "macan", "saluki", "lizer", "pharaoh", "obladaet", "feduk", "markul",
            "kendrick", "drake", "travis scott", "kanye", "eminem", "playboi carti",
            "future", "metro boomin", "21 savage", "a\$ap", "asap rocky", "tyler, the creator",
            "morgenshtern", "моргенштерн", "og buda", "mayot", "soda luv", "toxis", "icegergert"
        )
        if (hipHopArtists.any { it in combined }) return "Хип-хоп и рэп"

        val rockIndieArtists = listOf(
            "кино", "цой", "король и шут", "земфира", "сплин", "би-2", "би2", "мумий тролль",
            "молчат дома", "molchat doma", "буерак", "перемотка", "дайте танк", "три дня дождя",
            "нервы", "пошлая молли", "порнофильмы", "lumen", "агата кристи", "наутилус",
            "radiohead", "arctic monkeys", "tame impala", "deftones", "linkin park",
            "nirvana", "queen", "muse", "the neighbourhood", "cigarettes after sex",
            "metallica", "rammstein", "system of a down", "bring me the horizon"
        )
        if (rockIndieArtists.any { it in combined }) {
            return if ("молчат дома" in combined || "molchat doma" in combined ||
                "буерак" in combined || "перемотка" in combined || "дайте танк" in combined ||
                "tame impala" in combined || "arctic monkeys" in combined || "radiohead" in combined ||
                "cigarettes after sex" in combined || "the neighbourhood" in combined
            ) {
                "Инди и альтернатива"
            } else if ("metallica" in combined || "rammstein" in combined || "system of a down" in combined) {
                "Метал"
            } else {
                "Рок"
            }
        }

        val electronicArtists = listOf(
            "daft punk", "fred again", "skrillex", "flume", "odesza", "disclosure",
            "calvin harris", "david guetta", "tiesto", "pegasus", "ic3peak", "cream soda",
            "deadmau5", "m83", "kavinsky", "gesaffelstein", "crystal castles", "bicep",
            "anyma", "charlotte de witte", "boris brejcha"
        )
        if (electronicArtists.any { it in combined }) return "Электроника"

        val popRnbArtists = listOf(
            "the weeknd", "weeknd", "billie eilish", "lana del rey", "dua lipa",
            "taylor swift", "ariana grande", "frank ocean", "sza", "bruno mars",
            "анна асти", "anna asti", "zivert", "егор крид", "джони", "jony",
            "моя мишель", "сироткин", "полина гагарина", "mot", "мот", "хаммали",
            "instasamka", "артист", "nyusha", "дима билан", "сергей лазарев"
        )
        if (popRnbArtists.any { it in combined }) {
            return if ("weeknd" in combined || "frank ocean" in combined || "sza" in combined) {
                "R&B и соул"
            } else {
                "Поп"
            }
        }

        if ("remix" in combined || "mix" in combined || "vip" in combined) return "Электроника"

        return DEFAULT_TG_GENRE
    }
}
