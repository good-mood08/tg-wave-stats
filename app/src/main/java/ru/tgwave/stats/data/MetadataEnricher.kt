package ru.tgwave.stats.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import ru.tgwave.stats.domain.GenreMapper
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale

data class EnrichedTrackInfo(
    val genre: String,
    val coverUrl: String?,
    val artistImageUrl: String?,
    val canonicalArtist: String? = null,
    val canonicalTitle: String? = null,
    val releaseYear: Int? = null,
    val bpm: Int? = null
)

class MetadataEnricher(private val db: StatsDatabaseHelper) {

    private data class YandexArtistMatch(
        val catalogName: String?,
        val photoUrl: String?,
        val genre: String?
    )

    private data class YandexTrackMatch(
        val coverUrl: String?,
        val artistPhotoUrl: String?,
        val artistName: String?,
        val trackTitle: String?,
        val releaseYear: Int?,
        val genre: String?
    )

    suspend fun enrich(artist: String, title: String, forceRefresh: Boolean = false): EnrichedTrackInfo =
        withContext(Dispatchers.IO) {
            val cleanArtist = artist.trim()
            val cleanTitle = title.trim()
            val isUnknownArtist = cleanArtist.isBlank() || cleanArtist == "Неизвестный артист"
            val lookupKey = "${cleanArtist.lowercase(Locale.ROOT)}::${cleanTitle.lowercase(Locale.ROOT)}"

            if (!forceRefresh) {
                val cached = db.getCachedEnrichment(lookupKey)
                val isFresh = cached != null && (
                    (cached.releaseYear != null && !cached.coverUrl.isNullOrBlank() && cached.bpm != null) ||
                        (System.currentTimeMillis() - cached.updatedAt < 1_800_000L && cached.releaseYear != null)
                )
                if (isFresh) {
                    return@withContext EnrichedTrackInfo(
                        genre = cached.genre,
                        coverUrl = cached.coverUrl,
                        artistImageUrl = cached.artistImageUrl,
                        canonicalArtist = cached.canonicalArtist,
                        canonicalTitle = cached.canonicalTitle,
                        releaseYear = cached.releaseYear,
                        bpm = cached.bpm
                    )
                }
            }

            if (cleanTitle.isBlank()) {
                return@withContext EnrichedTrackInfo(
                    genre = GenreMapper.DEFAULT_TG_GENRE,
                    coverUrl = null,
                    artistImageUrl = null
                )
            }

            val strippedArtist = stripFeatAndBrackets(cleanArtist)
            val strippedTitle = stripFeatAndBrackets(cleanTitle)

            // Stage 1: Resolve artist alias & official portrait via Yandex Music (e.g. полматери -> плм)
            val yandexArtist = if (!isUnknownArtist) {
                resolveYandexArtist(cleanArtist)
                    ?: if (strippedArtist.isNotBlank() && !strippedArtist.equals(cleanArtist, ignoreCase = true)) {
                        resolveYandexArtist(strippedArtist)
                    } else null
            } else {
                null
            }
            val catalogArtistName = yandexArtist?.catalogName

            // Stage 2: Exact track lookup via Yandex Music
            val yandexTrack = searchYandexTrack(
                cleanArtist = cleanArtist,
                strippedArtist = strippedArtist,
                catalogArtistName = catalogArtistName,
                cleanTitle = cleanTitle,
                strippedTitle = strippedTitle,
                isUnknownArtist = isUnknownArtist
            )

            val needFallbackCoverOrYear = yandexTrack?.coverUrl.isNullOrBlank() || yandexTrack?.releaseYear == null
            val needFallbackArtistImg = (yandexArtist?.photoUrl ?: yandexTrack?.artistPhotoUrl).isNullOrBlank()

            val rawQuery = if (isUnknownArtist) cleanTitle else "${catalogArtistName ?: cleanArtist} $cleanTitle"
            val fallbackRawQuery = if (isUnknownArtist) strippedTitle else "$strippedArtist $strippedTitle".trim()

            // Stage 3a: iTunes RU fallback with strict title + artist verification
            var itunesGenre: String? = null
            var itunesCover: String? = null
            var itunesArtistName: String? = null
            var itunesTrackName: String? = null
            var itunesReleaseYear: Int? = null
            if (needFallbackCoverOrYear) {
                try {
                    var results = queryItunes(rawQuery)
                    if ((results == null || results.length() == 0) &&
                        fallbackRawQuery.isNotBlank() &&
                        !fallbackRawQuery.equals(rawQuery, ignoreCase = true)
                    ) {
                        results = queryItunes(fallbackRawQuery)
                    }
                    if (results != null && results.length() > 0) {
                        var bestObj: JSONObject? = null
                        for (i in 0 until results.length()) {
                            val candidate = results.optJSONObject(i) ?: continue
                            val candArtist = candidate.optString("artistName", "")
                            val candTrack = candidate.optString("trackName", "")
                            val matched = if (isUnknownArtist) {
                                matchesUnknownTitle(cleanTitle, candArtist, candTrack)
                            } else {
                                titlesMatch(cleanTitle, candTrack) &&
                                    artistsMatch(candArtist, cleanArtist, strippedArtist, catalogArtistName)
                            }
                            if (matched) {
                                bestObj = candidate
                                break
                            }
                        }
                        if (bestObj != null) {
                            itunesGenre = GenreMapper.normalizeApiGenre(bestObj.optString("primaryGenreName", ""))
                            val art100 = bestObj.optString("artworkUrl100", "")
                            if (art100.isNotBlank()) {
                                itunesCover = art100.replace("100x100bb", "600x600bb")
                            }
                            itunesArtistName = bestObj.optString("artistName", "").takeIf { it.isNotBlank() }
                            itunesTrackName = bestObj.optString("trackName", "").takeIf { it.isNotBlank() }
                            itunesReleaseYear = bestObj.optString("releaseDate", "")
                                .take(4)
                                .toIntOrNull()
                                ?.takeIf { it in 1900..2035 }
                        }
                    }
                } catch (_: Throwable) {
                    // Offline or timeout
                }
            }

            // Stage 3b: Deezer lookup for BPM, missing artwork, or release year
            var deezerArtistImg: String? = null
            var deezerCover: String? = null
            var deezerArtistName: String? = null
            var deezerTrackName: String? = null
            var deezerReleaseYear: Int? = null
            var deezerBpm: Int? = null
            run {
                try {
                    var data = queryDeezer(rawQuery)
                    if ((data == null || data.length() == 0) &&
                        fallbackRawQuery.isNotBlank() &&
                        !fallbackRawQuery.equals(rawQuery, ignoreCase = true)
                    ) {
                        data = queryDeezer(fallbackRawQuery)
                    }
                    if (data != null && data.length() > 0) {
                        var item: JSONObject? = null
                        for (i in 0 until data.length()) {
                            val candidate = data.optJSONObject(i) ?: continue
                            val candArtist = candidate.optJSONObject("artist")?.optString("name", "").orEmpty()
                            val candTrack = candidate.optString("title", "")
                            val matched = if (isUnknownArtist) {
                                matchesUnknownTitle(cleanTitle, candArtist, candTrack)
                            } else {
                                titlesMatch(cleanTitle, candTrack) &&
                                    artistsMatch(candArtist, cleanArtist, strippedArtist, catalogArtistName)
                            }
                            if (matched) {
                                item = candidate
                                break
                            }
                        }
                        if (item != null) {
                            val artistObj = item.optJSONObject("artist")
                            val albumObj = item.optJSONObject("album")
                            deezerArtistImg = artistObj?.optString("picture_xl")?.takeIf { it.isNotBlank() }
                                ?: artistObj?.optString("picture_big")?.takeIf { it.isNotBlank() }
                                ?: artistObj?.optString("picture_medium")?.takeIf { it.isNotBlank() }
                            deezerCover = albumObj?.optString("cover_xl")?.takeIf { it.isNotBlank() }
                                ?: albumObj?.optString("cover_big")?.takeIf { it.isNotBlank() }
                                ?: albumObj?.optString("cover_medium")?.takeIf { it.isNotBlank() }
                            deezerArtistName = artistObj?.optString("name")?.takeIf { it.isNotBlank() }
                            deezerTrackName = item.optString("title")?.takeIf { it.isNotBlank() }

                            val trackId = item.optLong("id", 0L)
                            if (trackId > 0L) {
                                val trackJson = runCatching {
                                    fetchJson("https://api.deezer.com/track/$trackId", timeoutMs = 4000)
                                }.getOrNull()
                                if (yandexTrack?.releaseYear == null && itunesReleaseYear == null) {
                                    deezerReleaseYear = trackJson?.optString("release_date", "")
                                        ?.take(4)
                                        ?.toIntOrNull()
                                        ?.takeIf { it in 1900..2035 }
                                }
                                val rawBpm = trackJson?.optDouble("bpm", 0.0) ?: 0.0
                                if (rawBpm in 50.0..220.0) {
                                    deezerBpm = kotlin.math.round(rawBpm).toInt()
                                }
                            }
                        }
                    }

                    // Last-resort direct Deezer artist portrait lookup
                    if (needFallbackArtistImg && deezerArtistImg == null && !isUnknownArtist) {
                        val artQuery = URLEncoder.encode(catalogArtistName ?: cleanArtist, "UTF-8")
                        val artJson = fetchJson("https://api.deezer.com/search/artist?q=$artQuery&limit=3", timeoutMs = 4000)
                        val artistsData = artJson?.optJSONArray("data")
                        if (artistsData != null) {
                            for (i in 0 until artistsData.length()) {
                                val aObj = artistsData.optJSONObject(i) ?: continue
                                val aName = aObj.optString("name", "")
                                if (artistsMatch(aName, cleanArtist, strippedArtist, catalogArtistName)) {
                                    deezerArtistImg = aObj.optString("picture_xl").takeIf { it.isNotBlank() }
                                        ?: aObj.optString("picture_big").takeIf { it.isNotBlank() }
                                    break
                                }
                            }
                        }
                    }
                } catch (_: Throwable) {
                    // Offline or timeout
                }
            }

            val candidateArtist = yandexTrack?.artistName ?: itunesArtistName ?: deezerArtistName
            val candidateTitle = yandexTrack?.trackTitle ?: itunesTrackName ?: deezerTrackName

            val resolvedArtist: String?
            val resolvedTitle: String?
            if (isUnknownArtist && candidateArtist != null &&
                matchesUnknownTitle(cleanTitle, candidateArtist, candidateTitle.orEmpty())
            ) {
                resolvedArtist = candidateArtist
                resolvedTitle = candidateTitle
            } else {
                resolvedArtist = if (isUnknownArtist) null else cleanArtist
                resolvedTitle = cleanTitle
            }

            val finalGenre = yandexTrack?.genre
                ?: itunesGenre
                ?: yandexArtist?.genre
                ?: GenreMapper.inferGenreFromText(
                    resolvedArtist ?: cleanArtist,
                    resolvedTitle ?: cleanTitle
                )
            val resolvedTrackCover = yandexTrack?.coverUrl ?: deezerCover ?: itunesCover
            val finalArtistImg = yandexArtist?.photoUrl
                ?: yandexTrack?.artistPhotoUrl
                ?: deezerArtistImg
                ?: resolvedTrackCover
            val finalCover = resolvedTrackCover ?: finalArtistImg
            val finalReleaseYear = yandexTrack?.releaseYear ?: itunesReleaseYear ?: deezerReleaseYear

            db.putCachedEnrichment(
                EnrichmentRecord(
                    lookupKey = lookupKey,
                    canonicalArtist = resolvedArtist,
                    canonicalTitle = resolvedTitle,
                    genre = finalGenre,
                    coverUrl = finalCover,
                    artistImageUrl = finalArtistImg,
                    releaseYear = finalReleaseYear,
                    bpm = deezerBpm,
                    updatedAt = System.currentTimeMillis()
                )
            )

            EnrichedTrackInfo(
                genre = finalGenre,
                coverUrl = finalCover,
                artistImageUrl = finalArtistImg,
                canonicalArtist = resolvedArtist,
                canonicalTitle = resolvedTitle,
                releaseYear = finalReleaseYear,
                bpm = deezerBpm
            )
        }

    private fun resolveYandexArtist(artistQuery: String): YandexArtistMatch? {
        return try {
            val encoded = URLEncoder.encode(artistQuery, "UTF-8")
            val suggestJson = fetchJson("https://api.music.yandex.net/search/suggest?part=$encoded")
            val best = suggestJson?.optJSONObject("result")?.optJSONObject("best")
            if (best != null && best.optString("type") == "artist") {
                val res = best.optJSONObject("result")
                if (res != null) {
                    return parseYandexArtistObject(res)
                }
            }

            val searchJson = fetchJson("https://api.music.yandex.net/search?text=$encoded&type=artist&page=0")
            val artistsObj = searchJson?.optJSONObject("result")?.optJSONObject("artists")
            val results = artistsObj?.optJSONArray("results") ?: return null
            if (results.length() == 0) return null
            val first = results.optJSONObject(0) ?: return null
            val firstName = first.optString("name", "")
            val total = artistsObj.optInt("total", results.length())
            if (total <= 5 || artistsMatch(firstName, artistQuery, stripFeatAndBrackets(artistQuery), null)) {
                parseYandexArtistObject(first)
            } else {
                null
            }
        } catch (_: Throwable) {
            null
        }
    }

    private fun parseYandexArtistObject(obj: JSONObject): YandexArtistMatch {
        val name = obj.optString("name", "").takeIf { it.isNotBlank() }
        val coverUri = obj.optJSONObject("cover")?.optString("uri")?.takeIf { it.isNotBlank() }
            ?: obj.optString("ogImage", "").takeIf { it.isNotBlank() }
        val photoUrl = coverUri?.let(::formatYandexUri)
        val genresArr = obj.optJSONArray("genres")
        var genre: String? = null
        if (genresArr != null) {
            for (i in 0 until genresArr.length()) {
                val g = GenreMapper.normalizeApiGenre(genresArr.optString(i, ""))
                if (g != null) {
                    genre = g
                    break
                }
            }
        }
        return YandexArtistMatch(catalogName = name, photoUrl = photoUrl, genre = genre)
    }

    private fun searchYandexTrack(
        cleanArtist: String,
        strippedArtist: String,
        catalogArtistName: String?,
        cleanTitle: String,
        strippedTitle: String,
        isUnknownArtist: Boolean
    ): YandexTrackMatch? {
        val queries = linkedSetOf<String>()
        if (isUnknownArtist) {
            queries.add(cleanTitle)
            if (strippedTitle.isNotBlank()) queries.add(strippedTitle)
        } else {
            if (!catalogArtistName.isNullOrBlank()) {
                queries.add("$catalogArtistName $cleanTitle")
            }
            queries.add("$cleanArtist $cleanTitle")
            if (strippedTitle.isNotBlank()) {
                queries.add("${catalogArtistName ?: strippedArtist} $strippedTitle")
            }
        }

        for (q in queries) {
            try {
                val encoded = URLEncoder.encode(q.trim(), "UTF-8")
                val json = fetchJson("https://api.music.yandex.net/search?text=$encoded&type=track&page=0")
                val tracks = json?.optJSONObject("result")
                    ?.optJSONObject("tracks")
                    ?.optJSONArray("results") ?: continue
                val limit = minOf(tracks.length(), 8)
                for (i in 0 until limit) {
                    val item = tracks.optJSONObject(i) ?: continue
                    val candTitle = item.optString("title", "")
                    val artistsArr = item.optJSONArray("artists")
                    val firstArtistObj = artistsArr?.optJSONObject(0)
                    val firstArtistName = firstArtistObj?.optString("name", "").orEmpty()

                    val isMatch = if (isUnknownArtist) {
                        matchesUnknownTitle(cleanTitle, firstArtistName, candTitle)
                    } else {
                        titlesMatch(cleanTitle, candTitle) &&
                            yandexArtistsMatch(artistsArr, cleanArtist, strippedArtist, catalogArtistName)
                    }
                    if (!isMatch) continue

                    val albums = item.optJSONArray("albums")
                    val firstAlbum = albums?.optJSONObject(0)
                    val rawCoverUri = item.optString("coverUri", "").takeIf { it.isNotBlank() }
                        ?: firstAlbum?.optString("coverUri", "")?.takeIf { it.isNotBlank() }
                    val coverUrl = rawCoverUri?.let(::formatYandexUri)

                    val artistCoverObj = firstArtistObj?.optJSONObject("cover")
                    val rawArtistUri = if (artistCoverObj?.optString("type") == "from-artist-photos") {
                        artistCoverObj.optString("uri", "").takeIf { it.isNotBlank() }
                    } else null
                    val artistPhotoUrl = rawArtistUri?.let(::formatYandexUri)

                    val year = firstAlbum?.optInt("year", 0)?.takeIf { it in 1900..2035 }
                        ?: firstAlbum?.optString("releaseDate", "")?.take(4)?.toIntOrNull()?.takeIf { it in 1900..2035 }
                    val genre = GenreMapper.normalizeApiGenre(firstAlbum?.optString("genre", ""))

                    return YandexTrackMatch(
                        coverUrl = coverUrl,
                        artistPhotoUrl = artistPhotoUrl,
                        artistName = firstArtistName.takeIf { it.isNotBlank() },
                        trackTitle = candTitle.takeIf { it.isNotBlank() },
                        releaseYear = year,
                        genre = genre
                    )
                }
            } catch (_: Throwable) {
                // Continue to fallback query or provider
            }
        }
        return null
    }

    private fun yandexArtistsMatch(
        artistsArr: JSONArray?,
        cleanArtist: String,
        strippedArtist: String,
        catalogArtistName: String?
    ): Boolean {
        if (artistsArr == null || artistsArr.length() == 0) return false
        for (i in 0 until artistsArr.length()) {
            val name = artistsArr.optJSONObject(i)?.optString("name", "").orEmpty()
            if (artistsMatch(name, cleanArtist, strippedArtist, catalogArtistName)) return true
        }
        return false
    }

    private fun artistsMatch(
        candidate: String,
        cleanArtist: String,
        strippedArtist: String,
        catalogArtistName: String?
    ): Boolean {
        val normCand = normalizeWords(candidate)
        if (normCand.isBlank()) return false
        val targets = listOfNotNull(
            cleanArtist.takeIf { it.isNotBlank() },
            strippedArtist.takeIf { it.isNotBlank() },
            catalogArtistName?.takeIf { it.isNotBlank() }
        ).map { normalizeWords(it) }.filter { it.isNotBlank() }
        return targets.any { normT ->
            normCand == normT ||
                (minOf(normCand.length, normT.length) >= 3 && (normCand.contains(normT) || normT.contains(normCand)))
        }
    }

    private fun titlesMatch(cleanTitle: String, candidateTrack: String): Boolean {
        val normClean = normalizeWords(cleanTitle)
        val normCand = normalizeWords(candidateTrack)
        if (normClean.isBlank() || normCand.isBlank()) return false
        if (normClean in normCand || normCand in normClean) return true
        val cleanTokens = normClean.split(' ').filter { it.isNotBlank() }
        val candTokens = normCand.split(' ').filter { it.isNotBlank() }.toSet()
        val strongClean = cleanTokens.filter { it.length >= 3 }
        return if (strongClean.isNotEmpty()) {
            strongClean.any { it in candTokens }
        } else {
            cleanTokens.any { it in candTokens }
        }
    }

    private fun normalizeWords(input: String): String {
        return input.lowercase(Locale.ROOT)
            .replace('ё', 'е')
            .replace(Regex("\\([^)]*\\)|\\[[^\\]]*\\]"), " ")
            .replace(Regex("[^\\p{L}\\p{Nd}]+"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    private fun formatYandexUri(uri: String): String {
        val withHttps = if (uri.startsWith("http", ignoreCase = true)) uri else "https://$uri"
        return withHttps.replace("%%", "600x600")
    }

    private fun queryItunes(rawQuery: String): JSONArray? {
        val query = URLEncoder.encode(rawQuery, "UTF-8")
        val json = fetchJson("https://itunes.apple.com/search?term=$query&entity=song&country=RU&limit=5")
        return json?.optJSONArray("results")
    }

    private fun queryDeezer(rawQuery: String): JSONArray? {
        val query = URLEncoder.encode(rawQuery, "UTF-8")
        val json = fetchJson("https://api.deezer.com/search?q=$query&limit=5")
        return json?.optJSONArray("data")
    }

    private fun stripFeatAndBrackets(text: String): String {
        return text
            .replace(Regex("\\([^)]*\\)|\\[[^\\]]*\\]"), " ")
            .replace(Regex("(?i)\\b(feat\\.?|ft\\.?|prod\\.?).*"), "")
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    private fun matchesUnknownTitle(
        cleanTitle: String,
        candidateArtist: String,
        candidateTrack: String
    ): Boolean {
        val haystack = normalizeWords(cleanTitle)
        val artistTokens = normalizeWords(candidateArtist).split(' ').filter { it.length >= 3 }
        val trackTokens = normalizeWords(candidateTrack).split(' ').filter { it.length >= 3 }
        val artistHit = artistTokens.any { it in haystack }
        val trackHit = trackTokens.any { it in haystack }
        return artistHit && (trackHit || trackTokens.isEmpty())
    }

    private fun fetchJson(urlString: String, timeoutMs: Int = 5000): JSONObject? {
        val conn = (URL(urlString).openConnection() as? HttpURLConnection) ?: return null
        return try {
            conn.connectTimeout = timeoutMs
            conn.readTimeout = timeoutMs
            conn.requestMethod = "GET"
            conn.setRequestProperty("User-Agent", "TGWaveAndroid/1.0")
            if (conn.responseCode !in 200..299) return null
            val text = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            if (text.isBlank()) null else JSONObject(text)
        } finally {
            conn.disconnect()
        }
    }
}
