package ru.tgwave.stats.data

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import ru.tgwave.stats.domain.GenreMapper
import ru.tgwave.stats.domain.TelegramMetadataCleaner
import ru.tgwave.stats.service.BackgroundJobs
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Calendar
import java.util.Locale
import kotlin.math.max
import kotlin.math.min
import kotlin.math.round

data class EnrichedTrackInfo(
    val genre: String,
    val coverUrl: String?,
    val artistImageUrl: String?,
    val canonicalArtist: String? = null,
    val canonicalTitle: String? = null,
    val releaseYear: Int? = null,
    val bpm: Int? = null,
    val isVerified: Boolean = false,
    val wasOffline: Boolean = false
)

class MetadataEnricher(
    private val context: Context,
    private val db: StatsDatabaseHelper,
    private val aiResolver: AiTrackResolver,
    private val lyricsRepo: LyricsRepository
) {

    private val currentYear: Int = Calendar.getInstance().get(Calendar.YEAR)

    private data class YandexArtistMatch(
        val catalogName: String?,
        val photoUrl: String?,
        val genres: List<String>
    )

    private data class PrefixArtistSplit(
        val catalogArtist: String,
        val remainingTitle: String,
        val photoUrl: String?,
        val genres: List<String>,
        val isHighConfidence: Boolean
    )

    private data class CandidateMatch(
        val source: String,
        val artist: String,
        val title: String,
        val albumTitle: String?,
        val coverUrl: String?,
        val artistImageUrl: String?,
        val releaseYear: Int?,
        val genres: List<String>,
        val deezerTrackId: Long? = null,
        val score: Float,
        val isCompilation: Boolean,
        val isOriginalMbDate: Boolean = false
    )

    private data class ModifierFlags(
        val remix: Boolean,
        val slowed: Boolean,
        val spedUp: Boolean,
        val live: Boolean,
        val acoustic: Boolean,
        val cover: Boolean,
        val instrumental: Boolean
    )

    suspend fun enrich(
        artist: String,
        title: String,
        forceRefresh: Boolean = false,
        allowAiFallback: Boolean = true
    ): EnrichedTrackInfo = withContext(Dispatchers.IO) {
        val cleanArtist = artist.trim()
        val cleanTitle = title.trim()
        val isUnknownArtist = cleanArtist.isBlank() || cleanArtist == "Неизвестный артист"
        val lookupKey = "${cleanArtist.lowercase(Locale.ROOT)}::${cleanTitle.lowercase(Locale.ROOT)}"

        if (!forceRefresh) {
            val cached = db.getCachedEnrichment(lookupKey)
            val isFresh = cached != null && (
                (cached.isVerified && !cached.coverUrl.isNullOrBlank()) ||
                    (cached.releaseYear != null && !cached.coverUrl.isNullOrBlank() && cached.bpm != null) ||
                    (System.currentTimeMillis() - cached.updatedAt < 6L * 3_600_000L && cached.releaseYear != null) ||
                    (isUnknownArtist && !cached.canonicalArtist.isNullOrBlank() && System.currentTimeMillis() - cached.updatedAt < 3_600_000L)
                )
            if (isFresh && cached != null) {
                return@withContext EnrichedTrackInfo(
                    genre = cached.genre,
                    coverUrl = cached.coverUrl,
                    artistImageUrl = cached.artistImageUrl,
                    canonicalArtist = cached.canonicalArtist,
                    canonicalTitle = cached.canonicalTitle,
                    releaseYear = cached.releaseYear,
                    bpm = cached.bpm,
                    isVerified = cached.isVerified,
                    wasOffline = false
                )
            }
        }

        if (cleanTitle.isBlank()) {
            return@withContext EnrichedTrackInfo(
                genre = GenreMapper.DEFAULT_TG_GENRE,
                coverUrl = null,
                artistImageUrl = null,
                isVerified = false,
                wasOffline = false
            )
        }

        if (!isNetworkAvailable(context)) {
            BackgroundJobs.scheduleOfflineSync(context)
            return@withContext EnrichedTrackInfo(
                genre = GenreMapper.inferGenreFromText(cleanArtist, cleanTitle),
                coverUrl = null,
                artistImageUrl = null,
                canonicalArtist = null,
                canonicalTitle = null,
                releaseYear = null,
                bpm = null,
                isVerified = false,
                wasOffline = true
            )
        }

        val result = runCatalogPipeline(
            rawArtist = cleanArtist,
            rawTitle = cleanTitle,
            isUnknownArtist = isUnknownArtist,
            allowAiFallback = allowAiFallback
        )

        db.putCachedEnrichment(
            EnrichmentRecord(
                lookupKey = lookupKey,
                canonicalArtist = result.canonicalArtist,
                canonicalTitle = result.canonicalTitle,
                genre = result.genre,
                coverUrl = result.coverUrl,
                artistImageUrl = result.artistImageUrl,
                releaseYear = result.releaseYear,
                bpm = result.bpm,
                isVerified = result.isVerified,
                updatedAt = System.currentTimeMillis()
            )
        )
        result
    }

    suspend fun lookupByExactArtistAndTitle(
        officialArtist: String,
        officialTitle: String
    ): EnrichedTrackInfo = withContext(Dispatchers.IO) {
        if (!isNetworkAvailable(context)) {
            return@withContext EnrichedTrackInfo(
                genre = GenreMapper.inferGenreFromText(officialArtist, officialTitle),
                coverUrl = null,
                artistImageUrl = null,
                canonicalArtist = officialArtist,
                canonicalTitle = officialTitle,
                isVerified = false,
                wasOffline = true
            )
        }
        runCatalogPipeline(
            rawArtist = officialArtist.trim(),
            rawTitle = officialTitle.trim(),
            isUnknownArtist = false,
            allowAiFallback = false
        )
    }

    private suspend fun runCatalogPipeline(
        rawArtist: String,
        rawTitle: String,
        isUnknownArtist: Boolean,
        allowAiFallback: Boolean
    ): EnrichedTrackInfo {
        val effectiveTitle = if (!isUnknownArtist) {
            TelegramMetadataCleaner.stripLeadingArtistFromTitle(rawTitle, rawArtist)
        } else {
            rawTitle
        }
        var pass = executeCatalogSearch(rawArtist, effectiveTitle, isUnknownArtist)

        // Swapped (title, artist) fallback for Telegram files formatted as "Title - Artist"
        val bestInitialScore = pass.candidates.maxOfOrNull { it.score } ?: 0f
        if (!isUnknownArtist && bestInitialScore < 0.72f && effectiveTitle.isNotBlank()) {
            val swapped = executeCatalogSearch(effectiveTitle, rawArtist, isUnknownArtist = false)
            val bestSwappedScore = swapped.candidates.maxOfOrNull { it.score } ?: 0f
            if (bestSwappedScore >= 0.74f && bestSwappedScore > bestInitialScore + 0.08f) {
                pass = swapped
            }
        }

        // Prefix artist split when artist is unknown and rawTitle contains "Artist Title" without a dash
        var prefixSplitArtist: String? = null
        var prefixSplitTitle: String? = null
        var prefixExtraPhoto: String? = null
        var prefixExtraGenres: List<String> = emptyList()
        if (isUnknownArtist && bestInitialScore < 0.75f) {
            val split = detectArtistPrefixSplit(effectiveTitle)
            if (split != null) {
                val splitPass = executeCatalogSearch(split.catalogArtist, split.remainingTitle, isUnknownArtist = false)
                val bestSplitScore = splitPass.candidates.maxOfOrNull { it.score } ?: 0f
                if (bestSplitScore >= 0.72f) {
                    pass = splitPass
                    prefixSplitArtist = split.catalogArtist
                    prefixSplitTitle = split.remainingTitle
                    prefixExtraPhoto = split.photoUrl
                    prefixExtraGenres = split.genres
                } else if (split.isHighConfidence) {
                    prefixSplitArtist = split.catalogArtist
                    prefixSplitTitle = split.remainingTitle
                    prefixExtraPhoto = split.photoUrl
                    prefixExtraGenres = split.genres
                }
            }
        }

        val strongCandidates = pass.candidates.filter { it.score >= 0.70f }.sortedByDescending { it.score }
        var isVerified = strongCandidates.any { it.score >= 0.75f }
        var finalCandidates = strongCandidates
        var extraGenres = pass.artistGenres + prefixExtraGenres
        var extraArtistImg = pass.artistPhoto ?: prefixExtraPhoto

        // Extreme fallback: optional open-source LLM (disabled by default in Settings)
        // Automatically pulls a lyrics snippet from LRCLIB to help identify messy/banned tracks
        var aiHint: AiResolvedTrack? = null
        if (!isVerified && allowAiFallback && aiResolver.isEnabled()) {
            val aiArtist = prefixSplitArtist ?: rawArtist
            val aiTitle = prefixSplitTitle ?: effectiveTitle
            val autoSnippet = runCatching { lyricsRepo.findLyricsSnippet(aiArtist, aiTitle) }.getOrNull()
            val partialHints = pass.candidates
                .sortedByDescending { it.score }
                .take(5)
                .map { "${it.source}: ${it.artist} — ${it.title} (${it.releaseYear ?: "?"})" }
            aiHint = aiResolver.resolveTrack(
                rawArtist = aiArtist,
                rawTitle = aiTitle,
                lyricsSnippet = autoSnippet,
                catalogHints = partialHints
            )
            if (aiHint != null) {
                val followUp = executeCatalogSearch(aiHint.artist, aiHint.title, isUnknownArtist = false)
                val followStrong = followUp.candidates.filter { it.score >= 0.68f }.sortedByDescending { it.score }
                if (followStrong.isNotEmpty()) {
                    finalCandidates = followStrong
                    extraGenres = extraGenres + followUp.artistGenres
                    extraArtistImg = extraArtistImg ?: followUp.artistPhoto
                }
                isVerified = true
            }
        }

        // Canonical artist & title (official catalog names when confident)
        val officialPick = pickOfficialMetadata(finalCandidates)
        val canonicalArtist = when {
            officialPick != null && officialPick.score >= 0.75f -> officialPick.artist
            aiHint != null -> aiHint.artist
            prefixSplitArtist != null -> prefixSplitArtist
            isUnknownArtist -> null
            else -> rawArtist
        }
        val canonicalTitle = when {
            officialPick != null && officialPick.score >= 0.75f -> officialPick.title
            aiHint != null -> aiHint.title
            prefixSplitTitle != null -> prefixSplitTitle
            else -> effectiveTitle
        }

        // Fetch Deezer BPM & exact release date for the best Deezer match
        val bestDeezer = finalCandidates.firstOrNull { it.deezerTrackId != null }
        var deezerBpm: Int? = null
        var deezerDetailYear: Int? = null
        var deezerDetailAlbumIsComp = bestDeezer?.isCompilation ?: false
        if (bestDeezer?.deezerTrackId != null) {
            val trackJson = runCatching {
                fetchJson("https://api.deezer.com/track/${bestDeezer.deezerTrackId}", timeoutMs = 4500)
            }.getOrNull()
            if (trackJson != null) {
                val rawBpm = trackJson.optDouble("bpm", 0.0)
                if (rawBpm in 50.0..220.0) {
                    deezerBpm = round(rawBpm).toInt()
                }
                deezerDetailYear = trackJson.optString("release_date", "")
                    .take(4).toIntOrNull()?.takeIf { it in 1950..currentYear }
                val albTitle = trackJson.optJSONObject("album")?.optString("title", "")
                if (!albTitle.isNullOrBlank()) {
                    deezerDetailAlbumIsComp = deezerDetailAlbumIsComp || isCompilationOrReissue(albTitle)
                }
            }
        }

        // Earliest verified ORIGINAL release year (never compilation/reissue/cover)
        val releaseYear = pickEarliestOriginalYear(
            candidates = finalCandidates,
            deezerDetailYear = deezerDetailYear,
            deezerIsCompilation = deezerDetailAlbumIsComp,
            aiYear = aiHint?.releaseYear
        )

        // Best HD cover & artist portrait
        val bestCover = finalCandidates
            .sortedWith(
                compareByDescending<CandidateMatch> {
                    when (it.source) {
                        "yandex" -> 3
                        "deezer" -> 2
                        else -> 1
                    }
                }.thenByDescending { it.score }
            )
            .firstNotNullOfOrNull { it.coverUrl?.takeIf { u -> u.isNotBlank() } }

        val bestArtistImg = extraArtistImg
            ?: finalCandidates.firstNotNullOfOrNull { it.artistImageUrl?.takeIf { u -> u.isNotBlank() } }
            ?: bestCover

        // Genre voting across track/album/artist tags -> 14 compact base genres
        val genreCandidates = mutableListOf<String?>()
        finalCandidates.forEach { genreCandidates.addAll(it.genres) }
        genreCandidates.addAll(extraGenres)
        aiHint?.genre?.let { genreCandidates.add(it) }

        val finalGenre = GenreMapper.pickBestGenre(
            candidates = genreCandidates,
            artist = canonicalArtist ?: rawArtist,
            title = canonicalTitle
        )

        return EnrichedTrackInfo(
            genre = finalGenre,
            coverUrl = bestCover ?: bestArtistImg,
            artistImageUrl = bestArtistImg,
            canonicalArtist = canonicalArtist,
            canonicalTitle = canonicalTitle,
            releaseYear = releaseYear,
            bpm = deezerBpm,
            isVerified = isVerified,
            wasOffline = false
        )
    }

    private data class SearchPassResult(
        val candidates: List<CandidateMatch>,
        val artistPhoto: String?,
        val artistGenres: List<String>
    )

    private fun executeCatalogSearch(
        cleanArtist: String,
        cleanTitle: String,
        isUnknownArtist: Boolean
    ): SearchPassResult {
        val strippedArtist = TelegramMetadataCleaner.stripBandPrefix(stripNoise(cleanArtist))
        val strippedTitle = stripNoise(cleanTitle)
        val coreTitle = TelegramMetadataCleaner.stripBareModifiers(strippedTitle).ifBlank { strippedTitle }
        val wantMods = detectModifiers("$cleanArtist $cleanTitle")
        val candidates = mutableListOf<CandidateMatch>()
        var artistPhoto: String? = null
        val artistGenres = mutableListOf<String>()

        // Prepare transliteration variant if artist/title looks Latin (helps Russian songs typed in translit)
        val cyrArtist = if (!isUnknownArtist && isMostlyLatin(strippedArtist)) {
            transliterateLatinToCyrillic(strippedArtist)
        } else null
        val cyrTitle = if (isMostlyLatin(coreTitle)) {
            transliterateLatinToCyrillic(coreTitle)
        } else null

        // 1. Yandex Music artist resolution + tracks
        var catalogArtistName: String? = null
        if (!isUnknownArtist) {
            val yaArtist = resolveYandexArtist(strippedArtist)
                ?: if (cleanArtist.isNotBlank() && !cleanArtist.equals(strippedArtist, true)) {
                    resolveYandexArtist(cleanArtist)
                } else null
                ?: cyrArtist?.let { resolveYandexArtist(it) }
            if (yaArtist != null) {
                catalogArtistName = yaArtist.catalogName
                artistPhoto = yaArtist.photoUrl
                artistGenres.addAll(yaArtist.genres)
            }
        }

        val yandexQueries = linkedSetOf<String>()
        if (isUnknownArtist) {
            yandexQueries.add(cleanTitle)
            if (coreTitle.isNotBlank()) yandexQueries.add(coreTitle)
            if (strippedTitle.isNotBlank() && strippedTitle != coreTitle) yandexQueries.add(strippedTitle)
        } else {
            if (!catalogArtistName.isNullOrBlank()) yandexQueries.add("$catalogArtistName $coreTitle")
            yandexQueries.add("$strippedArtist $coreTitle")
            if (strippedTitle != coreTitle) yandexQueries.add("${catalogArtistName ?: strippedArtist} $strippedTitle")
            if (cyrArtist != null && cyrTitle != null) yandexQueries.add("$cyrArtist $cyrTitle")
            if (cyrArtist != null) yandexQueries.add("$cyrArtist $coreTitle")
        }
        candidates.addAll(
            searchYandexTracks(
                queries = yandexQueries.take(3),
                cleanArtist = cleanArtist,
                strippedArtist = strippedArtist,
                catalogArtistName = catalogArtistName,
                cleanTitle = cleanTitle,
                strippedTitle = strippedTitle,
                wantMods = wantMods,
                isUnknownArtist = isUnknownArtist
            )
        )

        val mainQuery = if (isUnknownArtist) coreTitle else "${catalogArtistName ?: strippedArtist} $coreTitle"
        val fallbackQuery = if (isUnknownArtist) cleanTitle else "$strippedArtist $strippedTitle"

        // Early-exit cascade: if Yandex Music already returned a high-confidence non-compilation match
        // with cover & release year, grab at most 1 Deezer query (for BPM/portrait) and skip heavy catalogs!
        val strongYandex = candidates.any {
            it.source == "yandex" && it.score >= 0.88f && !it.isCompilation &&
                !it.coverUrl.isNullOrBlank() && it.releaseYear != null
        }
        if (strongYandex) {
            candidates.addAll(
                searchDeezerTracks(
                    queries = listOf(mainQuery).filter { it.isNotBlank() },
                    cleanArtist = cleanArtist,
                    strippedArtist = strippedArtist,
                    catalogArtistName = catalogArtistName,
                    cleanTitle = cleanTitle,
                    strippedTitle = strippedTitle,
                    wantMods = wantMods,
                    isUnknownArtist = isUnknownArtist
                )
            )
            if (artistPhoto.isNullOrBlank() && !isUnknownArtist && candidates.none { !it.artistImageUrl.isNullOrBlank() }) {
                artistPhoto = fetchDeezerArtistPhoto(catalogArtistName ?: strippedArtist, cleanArtist, strippedArtist, catalogArtistName)
            }
            return SearchPassResult(
                candidates = candidates,
                artistPhoto = artistPhoto,
                artistGenres = artistGenres
            )
        }

        // 2. Deezer (BPM, HD covers, portraits, uncensored catalog)
        candidates.addAll(
            searchDeezerTracks(
                queries = linkedSetOf(mainQuery, fallbackQuery).filter { it.isNotBlank() }.take(2),
                cleanArtist = cleanArtist,
                strippedArtist = strippedArtist,
                catalogArtistName = catalogArtistName,
                cleanTitle = cleanTitle,
                strippedTitle = strippedTitle,
                wantMods = wantMods,
                isUnknownArtist = isUnknownArtist
            )
        )

        // 3. iTunes RU + iTunes US (catches RU-delisted/banned tracks!)
        val needItunes = candidates.none { it.score >= 0.80f && it.coverUrl != null && it.releaseYear != null }
        if (needItunes) {
            val itunesQueries = linkedSetOf(mainQuery, fallbackQuery).filter { it.isNotBlank() }.take(2)
            for (country in listOf("RU", "US")) {
                candidates.addAll(
                    searchItunesTracks(
                        queries = itunesQueries,
                        country = country,
                        cleanArtist = cleanArtist,
                        strippedArtist = strippedArtist,
                        catalogArtistName = catalogArtistName,
                        cleanTitle = cleanTitle,
                        strippedTitle = strippedTitle,
                        wantMods = wantMods,
                        isUnknownArtist = isUnknownArtist
                    )
                )
                if (country == "RU" && candidates.any { it.source == "itunes_RU" && it.score >= 0.82f }) {
                    break
                }
            }
        }

        // 4. Heavy artillery only if streaming catalogs didn't produce a strong studio match:
        //    MusicBrainz (original earliest release date) + Genius (indie/RU aliases like плм <-> Полматери)
        val strongStreaming = candidates.any {
            it.score >= 0.85f && !it.isCompilation && !it.coverUrl.isNullOrBlank() && it.releaseYear != null
        }
        if (!strongStreaming) {
            candidates.addAll(
                searchMusicBrainz(
                    cleanArtist = cleanArtist,
                    strippedArtist = strippedArtist,
                    catalogArtistName = catalogArtistName,
                    cleanTitle = cleanTitle,
                    strippedTitle = coreTitle,
                    wantMods = wantMods,
                    isUnknownArtist = isUnknownArtist
                )
            )
            candidates.addAll(
                searchGeniusTracks(
                    queries = linkedSetOf(mainQuery, fallbackQuery).filter { it.isNotBlank() }.take(2),
                    cleanArtist = cleanArtist,
                    strippedArtist = strippedArtist,
                    catalogArtistName = catalogArtistName,
                    cleanTitle = cleanTitle,
                    strippedTitle = coreTitle,
                    wantMods = wantMods,
                    isUnknownArtist = isUnknownArtist
                )
            )
        }

        // Last-resort Deezer artist portrait lookup
        if (artistPhoto.isNullOrBlank() && !isUnknownArtist && candidates.none { !it.artistImageUrl.isNullOrBlank() }) {
            artistPhoto = fetchDeezerArtistPhoto(catalogArtistName ?: strippedArtist, cleanArtist, strippedArtist, catalogArtistName)
        }

        return SearchPassResult(
            candidates = candidates,
            artistPhoto = artistPhoto,
            artistGenres = artistGenres
        )
    }

    private fun cleanGeniusName(raw: String): Pair<String, String?> {
        val t = raw.trim()
        val m = Regex("^(.+?)\\s*\\(([^)]+)\\)\\s*$").find(t) ?: return t to null
        val main = m.groupValues[1].trim()
        val alt = m.groupValues[2].trim()
        val diffScripts = (hasCyrillic(main) && !hasCyrillic(alt)) || (!hasCyrillic(main) && hasCyrillic(alt))
        return if (diffScripts && main.isNotBlank() && alt.isNotBlank()) main to alt else t to null
    }

    private fun searchGeniusTracks(
        queries: List<String>,
        cleanArtist: String,
        strippedArtist: String,
        catalogArtistName: String?,
        cleanTitle: String,
        strippedTitle: String,
        wantMods: ModifierFlags,
        isUnknownArtist: Boolean
    ): List<CandidateMatch> {
        val matches = mutableListOf<CandidateMatch>()
        val targets = artistTargets(cleanArtist, strippedArtist, catalogArtistName)
        for (q in queries) {
            try {
                val encoded = URLEncoder.encode(q.trim(), "UTF-8")
                val json = fetchJson(
                    urlString = "https://genius.com/api/search/multi?q=$encoded",
                    timeoutMs = 4500,
                    userAgent = "Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 Chrome/120.0 Mobile Safari/537.36"
                ) ?: continue
                val sections = json.optJSONObject("response")?.optJSONArray("sections") ?: continue
                for (sIdx in 0 until sections.length()) {
                    val sec = sections.optJSONObject(sIdx) ?: continue
                    val type = sec.optString("type", "")
                    if (type != "song" && type != "top_hit") continue
                    val hits = sec.optJSONArray("hits") ?: continue
                    for (hIdx in 0 until min(hits.length(), 6)) {
                        val hit = hits.optJSONObject(hIdx) ?: continue
                        if (hit.optString("type", "song") != "song") continue
                        val res = hit.optJSONObject("result") ?: continue
                        val rawTitle = res.optString("title", "").trim()
                        val rawArtist = res.optJSONObject("primary_artist")?.optString("name", "").orEmpty().trim()
                        if (rawTitle.isBlank() || rawArtist.isBlank()) continue

                        val (candTitle, altTitle) = cleanGeniusName(rawTitle)
                        val (candArtist, altArtist) = cleanGeniusName(rawArtist)
                        val artistList = listOfNotNull(candArtist, altArtist)
                        val scoreMain = scoreCandidate(
                            rawTitle = cleanTitle,
                            strippedTitle = strippedTitle,
                            artistTargets = targets,
                            candTitle = candTitle,
                            candArtists = artistList,
                            candAlbum = null,
                            wantMods = wantMods,
                            isUnknownArtist = isUnknownArtist
                        )
                        val scoreAlt = altTitle?.let {
                            scoreCandidate(
                                rawTitle = cleanTitle,
                                strippedTitle = strippedTitle,
                                artistTargets = targets,
                                candTitle = it,
                                candArtists = artistList,
                                candAlbum = null,
                                wantMods = wantMods,
                                isUnknownArtist = isUnknownArtist
                            )
                        }
                        val bestScore = listOfNotNull(scoreMain, scoreAlt).maxOrNull() ?: continue
                        val cover = res.optString("song_art_image_thumbnail_url", "").takeIf { it.isNotBlank() && "default_cover" !in it }
                            ?: res.optString("header_image_url", "").takeIf { it.isNotBlank() && "default_cover" !in it }
                        val year = res.optJSONObject("release_date_components")
                            ?.optInt("year", 0)
                            ?.takeIf { it in 1950..currentYear }

                        matches.add(
                            CandidateMatch(
                                source = "genius",
                                artist = candArtist,
                                title = candTitle,
                                albumTitle = null,
                                coverUrl = cover,
                                artistImageUrl = null,
                                releaseYear = year,
                                genres = emptyList(),
                                score = bestScore,
                                isCompilation = false
                            )
                        )
                    }
                }
            } catch (_: Throwable) {
            }
        }
        return matches
    }

    private fun pickOfficialMetadata(candidates: List<CandidateMatch>): CandidateMatch? {
        if (candidates.isEmpty()) return null
        val topScore = candidates.maxOf { it.score }
        val nearTop = candidates.filter { it.score >= max(0.75f, topScore - 0.08f) }
        if (nearTop.isEmpty()) return null
        return nearTop.maxWithOrNull(
            compareBy<CandidateMatch>(
                { if (it.source == "yandex" && hasCyrillic(it.artist)) 3 else if (it.source == "musicbrainz") 2 else 1 },
                { if (!it.isCompilation) 1 else 0 },
                { it.score }
            )
        )
    }

    private fun pickEarliestOriginalYear(
        candidates: List<CandidateMatch>,
        deezerDetailYear: Int?,
        deezerIsCompilation: Boolean,
        aiYear: Int?
    ): Int? {
        val originalYears = mutableListOf<Int>()
        val fallbackYears = mutableListOf<Int>()

        for (c in candidates) {
            val y = c.releaseYear ?: continue
            if (y !in 1950..currentYear) continue
            if (!c.isCompilation && c.score >= 0.72f) {
                originalYears.add(y)
                if (c.isOriginalMbDate) originalYears.add(y)
            } else if (c.score >= 0.78f) {
                fallbackYears.add(y)
            }
        }
        if (deezerDetailYear != null && deezerDetailYear in 1950..currentYear) {
            if (!deezerIsCompilation) originalYears.add(deezerDetailYear) else fallbackYears.add(deezerDetailYear)
        }

        return when {
            originalYears.isNotEmpty() -> originalYears.min()
            fallbackYears.isNotEmpty() -> fallbackYears.min()
            aiYear != null && aiYear in 1950..currentYear -> aiYear
            else -> null
        }
    }

    private fun resolveYandexArtist(artistQuery: String): YandexArtistMatch? {
        val cleanQuery = TelegramMetadataCleaner.stripBandPrefix(artistQuery)
        if (cleanQuery.isBlank()) return null
        return try {
            val encoded = URLEncoder.encode(cleanQuery, "UTF-8")
            val suggestJson = fetchJson("https://api.music.yandex.net/search/suggest?part=$encoded")
            val best = suggestJson?.optJSONObject("result")?.optJSONObject("best")
            if (best != null && best.optString("type") == "artist") {
                best.optJSONObject("result")?.let { obj ->
                    val parsed = parseYandexArtistObject(obj)
                    if (!parsed.catalogName.isNullOrBlank() &&
                        artistSimilarity(parsed.catalogName, listOf(cleanQuery)) >= 0.72f
                    ) {
                        return parsed
                    }
                }
            }

            val searchJson = fetchJson("https://api.music.yandex.net/search?text=$encoded&type=artist&page=0")
            val artistsObj = searchJson?.optJSONObject("result")?.optJSONObject("artists")
            val results = artistsObj?.optJSONArray("results") ?: return null
            if (results.length() == 0) return null
            val total = artistsObj.optInt("total", results.length())
            val limit = min(results.length(), 6)
            var bestObj: JSONObject? = null
            var bestSim = -1f
            for (i in 0 until limit) {
                val cand = results.optJSONObject(i) ?: continue
                val candName = cand.optString("name", "")
                if (candName.isBlank()) continue
                val sim = artistSimilarity(candName, listOf(cleanQuery))
                if (sim > bestSim) {
                    bestSim = sim
                    bestObj = cand
                }
            }
            if (bestObj != null && (bestSim >= 0.72f || (total <= 2 && bestSim >= 0.45f))) {
                parseYandexArtistObject(bestObj)
            } else null
        } catch (_: Throwable) {
            null
        }
    }

    private fun parseYandexArtistObject(obj: JSONObject): YandexArtistMatch {
        val name = obj.optString("name", "").takeIf { it.isNotBlank() }
        val coverUri = obj.optJSONObject("cover")?.optString("uri")?.takeIf { it.isNotBlank() }
            ?: obj.optString("ogImage", "").takeIf { it.isNotBlank() }
        val photoUrl = coverUri?.let(::formatYandexUri)
        val genres = mutableListOf<String>()
        val genresArr = obj.optJSONArray("genres")
        if (genresArr != null) {
            for (i in 0 until genresArr.length()) {
                val g = genresArr.optString(i, "").trim()
                if (g.isNotBlank()) genres.add(g)
            }
        }
        return YandexArtistMatch(catalogName = name, photoUrl = photoUrl, genres = genres)
    }

    private fun searchYandexTracks(
        queries: List<String>,
        cleanArtist: String,
        strippedArtist: String,
        catalogArtistName: String?,
        cleanTitle: String,
        strippedTitle: String,
        wantMods: ModifierFlags,
        isUnknownArtist: Boolean
    ): List<CandidateMatch> {
        val matches = mutableListOf<CandidateMatch>()
        val targets = artistTargets(cleanArtist, strippedArtist, catalogArtistName)
        for (q in queries) {
            try {
                val encoded = URLEncoder.encode(q.trim(), "UTF-8")
                val json = fetchJson("https://api.music.yandex.net/search?text=$encoded&type=track&page=0")
                val tracks = json?.optJSONObject("result")
                    ?.optJSONObject("tracks")
                    ?.optJSONArray("results") ?: continue
                val limit = min(tracks.length(), 8)
                for (i in 0 until limit) {
                    val item = tracks.optJSONObject(i) ?: continue
                    val candTitle = item.optString("title", "").trim()
                    val candVersion = item.optString("version", "").trim()
                    val fullCandTitle = if (candVersion.isNotBlank() && !candTitle.contains(candVersion, true)) {
                        "$candTitle ($candVersion)"
                    } else candTitle
                    val artistsArr = item.optJSONArray("artists")
                    val allArtistNames = mutableListOf<String>()
                    if (artistsArr != null) {
                        for (a in 0 until artistsArr.length()) {
                            artistsArr.optJSONObject(a)?.optString("name", "")?.takeIf { it.isNotBlank() }?.let {
                                allArtistNames.add(it)
                            }
                        }
                    }
                    val firstArtistObj = artistsArr?.optJSONObject(0)
                    val firstArtistName = allArtistNames.firstOrNull().orEmpty()
                    val albums = item.optJSONArray("albums")
                    val firstAlbum = albums?.optJSONObject(0)
                    val albumTitle = firstAlbum?.optString("title", "")?.takeIf { it.isNotBlank() }

                    val score = scoreCandidate(
                        rawTitle = cleanTitle,
                        strippedTitle = strippedTitle,
                        artistTargets = targets,
                        candTitle = fullCandTitle,
                        candArtists = allArtistNames,
                        candAlbum = albumTitle,
                        wantMods = wantMods,
                        isUnknownArtist = isUnknownArtist
                    ) ?: continue

                    val rawCoverUri = item.optString("coverUri", "").takeIf { it.isNotBlank() }
                        ?: firstAlbum?.optString("coverUri", "")?.takeIf { it.isNotBlank() }
                    val artistCoverObj = firstArtistObj?.optJSONObject("cover")
                    val rawArtistUri = if (artistCoverObj?.optString("type") == "from-artist-photos") {
                        artistCoverObj.optString("uri", "").takeIf { it.isNotBlank() }
                    } else null
                    val year = firstAlbum?.optInt("year", 0)?.takeIf { it in 1950..currentYear }
                        ?: firstAlbum?.optString("releaseDate", "")?.take(4)?.toIntOrNull()?.takeIf { it in 1950..currentYear }
                    val genres = listOfNotNull(firstAlbum?.optString("genre", "")?.takeIf { it.isNotBlank() })

                    matches.add(
                        CandidateMatch(
                            source = "yandex",
                            artist = firstArtistName,
                            title = candTitle.ifBlank { fullCandTitle },
                            albumTitle = albumTitle,
                            coverUrl = rawCoverUri?.let(::formatYandexUri),
                            artistImageUrl = rawArtistUri?.let(::formatYandexUri),
                            releaseYear = year,
                            genres = genres,
                            score = score,
                            isCompilation = isCompilationOrReissue(albumTitle)
                        )
                    )
                }
            } catch (_: Throwable) {
            }
        }
        return matches
    }

    private fun searchMusicBrainz(
        cleanArtist: String,
        strippedArtist: String,
        catalogArtistName: String?,
        cleanTitle: String,
        strippedTitle: String,
        wantMods: ModifierFlags,
        isUnknownArtist: Boolean
    ): List<CandidateMatch> {
        val matches = mutableListOf<CandidateMatch>()
        val targets = artistTargets(cleanArtist, strippedArtist, catalogArtistName)
        val qTitle = escapeMbQuery(strippedTitle.ifBlank { cleanTitle })
        val qArtist = escapeMbQuery((catalogArtistName ?: strippedArtist).ifBlank { cleanArtist })
        val query = if (isUnknownArtist || qArtist.isBlank()) {
            "recording:\"$qTitle\""
        } else {
            "recording:\"$qTitle\" AND artist:\"$qArtist\""
        }
        try {
            val encoded = URLEncoder.encode(query, "UTF-8")
            val json = fetchJson(
                "https://musicbrainz.org/ws/2/recording?query=$encoded&fmt=json&limit=8",
                timeoutMs = 5500,
                userAgent = "TGWaveStats/1.1 (https://github.com/good-mood08/tg-wave-stats)"
            ) ?: return emptyList()
            val recordings = json.optJSONArray("recordings") ?: return emptyList()
            val limit = min(recordings.length(), 8)
            for (i in 0 until limit) {
                val rec = recordings.optJSONObject(i) ?: continue
                val candTitle = rec.optString("title", "").trim()
                val creditArr = rec.optJSONArray("artist-credit")
                val candArtists = mutableListOf<String>()
                if (creditArr != null) {
                    for (a in 0 until creditArr.length()) {
                        creditArr.optJSONObject(a)?.optString("name", "")?.takeIf { it.isNotBlank() }?.let {
                            candArtists.add(it)
                        }
                    }
                }
                val firstArtist = candArtists.firstOrNull().orEmpty()

                val releases = rec.optJSONArray("releases")
                var bestAlbumTitle: String? = null
                var earliestReleaseYear: Int? = null
                var anyNonComp = false
                if (releases != null) {
                    for (r in 0 until releases.length()) {
                        val rel = releases.optJSONObject(r) ?: continue
                        val relTitle = rel.optString("title", "").takeIf { it.isNotBlank() }
                        val relYear = rel.optString("date", "").take(4).toIntOrNull()?.takeIf { it in 1950..currentYear }
                        val rg = rel.optJSONObject("release-group")
                        val primaryType = rg?.optString("primary-type", "")?.lowercase(Locale.ROOT).orEmpty()
                        val secTypes = rg?.optJSONArray("secondary-types")
                        val hasCompSecondary = secTypes != null && (0 until secTypes.length()).any { idx ->
                            val t = secTypes.optString(idx, "").lowercase(Locale.ROOT)
                            t == "compilation" || t == "live" || t == "remix" || t == "dj-mix"
                        }
                        val isComp = hasCompSecondary || isCompilationOrReissue(relTitle)
                        if (!isComp) anyNonComp = true
                        if (relTitle != null && bestAlbumTitle == null && !isComp) {
                            bestAlbumTitle = relTitle
                        }
                        if (relYear != null && !isComp) {
                            if (earliestReleaseYear == null || relYear < earliestReleaseYear) {
                                earliestReleaseYear = relYear
                            }
                        } else if (primaryType == "album" || primaryType == "single" || primaryType == "ep") {
                            if (!isComp && relYear != null && (earliestReleaseYear == null || relYear < earliestReleaseYear)) {
                                earliestReleaseYear = relYear
                            }
                        }
                    }
                }

                val firstReleaseYear = rec.optString("first-release-date", "")
                    .take(4).toIntOrNull()?.takeIf { it in 1950..currentYear }
                val finalYear = when {
                    firstReleaseYear != null && earliestReleaseYear != null -> min(firstReleaseYear, earliestReleaseYear)
                    firstReleaseYear != null -> firstReleaseYear
                    else -> earliestReleaseYear
                }

                val score = scoreCandidate(
                    rawTitle = cleanTitle,
                    strippedTitle = strippedTitle,
                    artistTargets = targets,
                    candTitle = candTitle,
                    candArtists = candArtists,
                    candAlbum = bestAlbumTitle,
                    wantMods = wantMods,
                    isUnknownArtist = isUnknownArtist
                ) ?: continue

                val tags = rec.optJSONArray("tags")
                val genres = mutableListOf<String>()
                if (tags != null) {
                    for (t in 0 until min(tags.length(), 6)) {
                        tags.optJSONObject(t)?.optString("name", "")?.takeIf { it.isNotBlank() }?.let {
                            genres.add(it)
                        }
                    }
                }

                matches.add(
                    CandidateMatch(
                        source = "musicbrainz",
                        artist = firstArtist,
                        title = candTitle,
                        albumTitle = bestAlbumTitle,
                        coverUrl = null,
                        artistImageUrl = null,
                        releaseYear = finalYear,
                        genres = genres,
                        score = score,
                        isCompilation = !anyNonComp && isCompilationOrReissue(bestAlbumTitle),
                        isOriginalMbDate = firstReleaseYear != null
                    )
                )
            }
        } catch (_: Throwable) {
        }
        return matches
    }

    private fun searchDeezerTracks(
        queries: List<String>,
        cleanArtist: String,
        strippedArtist: String,
        catalogArtistName: String?,
        cleanTitle: String,
        strippedTitle: String,
        wantMods: ModifierFlags,
        isUnknownArtist: Boolean
    ): List<CandidateMatch> {
        val matches = mutableListOf<CandidateMatch>()
        val targets = artistTargets(cleanArtist, strippedArtist, catalogArtistName)
        for (q in queries) {
            try {
                val encoded = URLEncoder.encode(q.trim(), "UTF-8")
                val json = fetchJson("https://api.deezer.com/search?q=$encoded&limit=8")
                val data = json?.optJSONArray("data") ?: continue
                val limit = min(data.length(), 8)
                for (i in 0 until limit) {
                    val item = data.optJSONObject(i) ?: continue
                    val artistObj = item.optJSONObject("artist")
                    val albumObj = item.optJSONObject("album")
                    val candArtist = artistObj?.optString("name", "").orEmpty()
                    val candTitle = item.optString("title", "").trim()
                    val albumTitle = albumObj?.optString("title", "")?.takeIf { it.isNotBlank() }

                    val score = scoreCandidate(
                        rawTitle = cleanTitle,
                        strippedTitle = strippedTitle,
                        artistTargets = targets,
                        candTitle = candTitle,
                        candArtists = listOf(candArtist),
                        candAlbum = albumTitle,
                        wantMods = wantMods,
                        isUnknownArtist = isUnknownArtist
                    ) ?: continue

                    val artistImg = artistObj?.optString("picture_xl")?.takeIf { it.isNotBlank() }
                        ?: artistObj?.optString("picture_big")?.takeIf { it.isNotBlank() }
                        ?: artistObj?.optString("picture_medium")?.takeIf { it.isNotBlank() }
                    val cover = albumObj?.optString("cover_xl")?.takeIf { it.isNotBlank() }
                        ?: albumObj?.optString("cover_big")?.takeIf { it.isNotBlank() }
                        ?: albumObj?.optString("cover_medium")?.takeIf { it.isNotBlank() }

                    matches.add(
                        CandidateMatch(
                            source = "deezer",
                            artist = candArtist,
                            title = candTitle,
                            albumTitle = albumTitle,
                            coverUrl = cover,
                            artistImageUrl = artistImg,
                            releaseYear = null,
                            genres = emptyList(),
                            deezerTrackId = item.optLong("id", 0L).takeIf { it > 0L },
                            score = score,
                            isCompilation = isCompilationOrReissue(albumTitle)
                        )
                    )
                }
            } catch (_: Throwable) {
            }
        }
        return matches
    }

    private fun searchItunesTracks(
        queries: List<String>,
        country: String,
        cleanArtist: String,
        strippedArtist: String,
        catalogArtistName: String?,
        cleanTitle: String,
        strippedTitle: String,
        wantMods: ModifierFlags,
        isUnknownArtist: Boolean
    ): List<CandidateMatch> {
        val matches = mutableListOf<CandidateMatch>()
        val targets = artistTargets(cleanArtist, strippedArtist, catalogArtistName)
        for (q in queries) {
            try {
                val encoded = URLEncoder.encode(q.trim(), "UTF-8")
                val json = fetchJson("https://itunes.apple.com/search?term=$encoded&entity=song&country=$country&limit=8")
                val results = json?.optJSONArray("results") ?: continue
                val limit = min(results.length(), 8)
                for (i in 0 until limit) {
                    val obj = results.optJSONObject(i) ?: continue
                    val candArtist = obj.optString("artistName", "").trim()
                    val candTitle = obj.optString("trackName", "").trim()
                    val albumTitle = obj.optString("collectionName", "").takeIf { it.isNotBlank() }

                    val score = scoreCandidate(
                        rawTitle = cleanTitle,
                        strippedTitle = strippedTitle,
                        artistTargets = targets,
                        candTitle = candTitle,
                        candArtists = listOf(candArtist),
                        candAlbum = albumTitle,
                        wantMods = wantMods,
                        isUnknownArtist = isUnknownArtist
                    ) ?: continue

                    val art100 = obj.optString("artworkUrl100", "")
                    val cover = if (art100.isNotBlank()) art100.replace("100x100bb", "600x600bb") else null
                    val year = obj.optString("releaseDate", "").take(4).toIntOrNull()?.takeIf { it in 1950..currentYear }
                    val genre = obj.optString("primaryGenreName", "").takeIf { it.isNotBlank() }

                    matches.add(
                        CandidateMatch(
                            source = "itunes_$country",
                            artist = candArtist,
                            title = candTitle,
                            albumTitle = albumTitle,
                            coverUrl = cover,
                            artistImageUrl = null,
                            releaseYear = year,
                            genres = listOfNotNull(genre),
                            score = score,
                            isCompilation = isCompilationOrReissue(albumTitle)
                        )
                    )
                }
            } catch (_: Throwable) {
            }
        }
        return matches
    }

    private fun fetchDeezerArtistPhoto(
        queryName: String,
        cleanArtist: String,
        strippedArtist: String,
        catalogArtistName: String?
    ): String? {
        return try {
            val targets = artistTargets(cleanArtist, strippedArtist, catalogArtistName)
            val artQuery = URLEncoder.encode(queryName, "UTF-8")
            val artJson = fetchJson("https://api.deezer.com/search/artist?q=$artQuery&limit=5", timeoutMs = 4000)
            val data = artJson?.optJSONArray("data") ?: return null
            for (i in 0 until data.length()) {
                val obj = data.optJSONObject(i) ?: continue
                if (artistSimilarity(obj.optString("name", ""), targets) >= 0.72f) {
                    return obj.optString("picture_xl").takeIf { it.isNotBlank() }
                        ?: obj.optString("picture_big").takeIf { it.isNotBlank() }
                }
            }
            null
        } catch (_: Throwable) {
            null
        }
    }

    private fun detectArtistPrefixSplit(rawTitle: String): PrefixArtistSplit? {
        val cleaned = stripNoise(rawTitle).ifBlank { rawTitle.trim() }
        val words = cleaned.split(Regex("\\s+")).filter { it.isNotBlank() }
        if (words.size < 2) return null

        val trailingConnectorWords = setOf(
            "и", "в", "во", "на", "с", "со", "к", "по", "из", "у", "о", "об", "от", "до",
            "за", "под", "над", "при", "без", "для", "the", "a", "an", "of", "and", "in",
            "on", "to", "for", "with", "by"
        )
        val genericSingleWords = setOf(
            "мой", "моя", "мое", "мои", "твой", "твоя", "я", "ты", "мы", "вы", "он", "она",
            "они", "не", "ни", "как", "что", "где", "про", "все", "это", "тут", "там", "без",
            "над", "под", "раз", "два", "три", "the", "you", "love", "my", "all", "new", "one", "two"
        )

        for (prefixLen in min(4, words.size - 1) downTo 1) {
            val prefixWords = words.subList(0, prefixLen)
            val lastWord = normalizeWords(prefixWords.last())
            if (lastWord in trailingConnectorWords) continue
            val prefix = prefixWords.joinToString(" ")
            val normPrefix = normalizeWords(prefix)
            if (normPrefix.isBlank()) continue
            if (prefixLen == 1 && (normPrefix.length < 3 || normPrefix in genericSingleWords)) continue
            val remainder = words.subList(prefixLen, words.size)
                .joinToString(" ")
                .trimStart(' ', '-', '–', '—', ':', '|', '/', '.', ',')
                .trim()
            if (remainder.length < 2 || remainder.none { it.isLetterOrDigit() }) continue

            val match = findExactCatalogArtist(prefix, normPrefix, prefixLen, remainder.length)
            if (match != null) {
                return PrefixArtistSplit(
                    catalogArtist = match.catalogName ?: prefix,
                    remainingTitle = remainder,
                    photoUrl = match.photoUrl,
                    genres = match.genres,
                    isHighConfidence = match.isHighConfidence && remainder.length >= 3
                )
            }
        }
        return null
    }

    private data class ExactArtistResult(
        val catalogName: String?,
        val photoUrl: String?,
        val genres: List<String>,
        val isHighConfidence: Boolean
    )

    private fun findExactCatalogArtist(
        prefix: String,
        normPrefix: String,
        prefixLen: Int,
        remainderLen: Int
    ): ExactArtistResult? {
        val encoded = try {
            URLEncoder.encode(prefix, "UTF-8")
        } catch (_: Throwable) {
            return null
        }

        // 1. Yandex suggest
        try {
            val suggestJson = fetchJson("https://api.music.yandex.net/search/suggest?part=$encoded", timeoutMs = 4000)
            val best = suggestJson?.optJSONObject("result")?.optJSONObject("best")
            if (best != null && best.optString("type") == "artist") {
                val obj = best.optJSONObject("result")
                if (obj != null) {
                    val parsed = parseYandexArtistObject(obj)
                    if (!parsed.catalogName.isNullOrBlank() && normalizeWords(parsed.catalogName) == normPrefix) {
                        return ExactArtistResult(
                            catalogName = parsed.catalogName,
                            photoUrl = parsed.photoUrl,
                            genres = parsed.genres,
                            isHighConfidence = (prefixLen >= 2 || remainderLen >= 4)
                        )
                    }
                }
            }
        } catch (_: Throwable) {
        }

        // 2. Yandex artist search
        try {
            val searchJson = fetchJson("https://api.music.yandex.net/search?text=$encoded&type=artist&page=0", timeoutMs = 4000)
            val artistsObj = searchJson?.optJSONObject("result")?.optJSONObject("artists")
            val results = artistsObj?.optJSONArray("results")
            val total = artistsObj?.optInt("total", results?.length() ?: 0) ?: 0
            if (results != null) {
                for (i in 0 until min(results.length(), 3)) {
                    val obj = results.optJSONObject(i) ?: continue
                    val parsed = parseYandexArtistObject(obj)
                    if (!parsed.catalogName.isNullOrBlank() && normalizeWords(parsed.catalogName) == normPrefix) {
                        return ExactArtistResult(
                            catalogName = parsed.catalogName,
                            photoUrl = parsed.photoUrl,
                            genres = parsed.genres,
                            isHighConfidence = (prefixLen >= 2 || (i == 0 && total <= 5))
                        )
                    }
                }
            }
        } catch (_: Throwable) {
        }

        // 3. Deezer artist search
        try {
            val dzJson = fetchJson("https://api.deezer.com/search/artist?q=$encoded&limit=5", timeoutMs = 4000)
            val data = dzJson?.optJSONArray("data")
            if (data != null) {
                val minFans = if (prefixLen >= 2) 5 else 500
                for (i in 0 until min(data.length(), 5)) {
                    val obj = data.optJSONObject(i) ?: continue
                    val name = obj.optString("name", "").trim()
                    val nbFan = obj.optInt("nb_fan", 0)
                    if (name.isNotBlank() && normalizeWords(name) == normPrefix && nbFan >= minFans) {
                        val photo = obj.optString("picture_xl").takeIf { it.isNotBlank() }
                            ?: obj.optString("picture_big").takeIf { it.isNotBlank() }
                        return ExactArtistResult(
                            catalogName = name,
                            photoUrl = photo,
                            genres = emptyList(),
                            isHighConfidence = (prefixLen >= 2 || nbFan >= 1000)
                        )
                    }
                }
            }
        } catch (_: Throwable) {
        }

        // 4. iTunes RU artist search (multi-word prefixes only)
        if (prefixLen >= 2) {
            try {
                val itJson = fetchJson(
                    "https://itunes.apple.com/search?entity=musicArtist&country=RU&limit=5&term=$encoded",
                    timeoutMs = 4000
                )
                val results = itJson?.optJSONArray("results")
                if (results != null) {
                    for (i in 0 until min(results.length(), 5)) {
                        val obj = results.optJSONObject(i) ?: continue
                        val name = obj.optString("artistName", "").trim()
                        if (name.isNotBlank() && normalizeWords(name) == normPrefix) {
                            val genre = obj.optString("primaryGenreName", "").takeIf { it.isNotBlank() }
                            return ExactArtistResult(
                                catalogName = name,
                                photoUrl = null,
                                genres = listOfNotNull(genre),
                                isHighConfidence = true
                            )
                        }
                    }
                }
            } catch (_: Throwable) {
            }
        }

        return null
    }

    private fun removeArtistFromTitle(rawTitle: String, candArtists: List<String>): String {
        val normRaw = normalizeWords(rawTitle)
        if (normRaw.isBlank()) return ""
        val rawLatin = isMostlyLatin(normRaw)
        val rawCyr = hasCyrillic(normRaw)
        for (cand in candArtists) {
            val variants = linkedSetOf(normalizeWords(cand))
            if (rawCyr && isMostlyLatin(cand)) variants.add(normalizeWords(transliterateLatinToCyrillic(cand)))
            if (rawLatin && hasCyrillic(cand)) variants.add(normalizeWords(transliterateCyrillicToLatin(cand)))
            for (normC in variants) {
                if (normC.length < 3) continue
                when {
                    normRaw.startsWith("$normC ") -> return normRaw.removePrefix("$normC ").trim()
                    normRaw.endsWith(" $normC") -> return normRaw.removeSuffix(" $normC").trim()
                    " $normC " in normRaw -> return normRaw.replace(" $normC ", " ").replace(Regex("\\s+"), " ").trim()
                }
            }
        }
        return ""
    }

    private fun scoreCandidate(
        rawTitle: String,
        strippedTitle: String,
        artistTargets: List<String>,
        candTitle: String,
        candArtists: List<String>,
        candAlbum: String?,
        wantMods: ModifierFlags,
        isUnknownArtist: Boolean
    ): Float? {
        if (candTitle.isBlank() || candArtists.isEmpty()) return null

        val candMeta = "$candTitle ${candArtists.joinToString(" ")} ${candAlbum.orEmpty()}".lowercase(Locale.ROOT)
        val candMods = detectModifiers(candTitle)

        // Hard reject covers, karaoke, tribute, lullaby, ringtone, 8-bit unless explicitly requested
        if (!wantMods.cover && isCoverOrJunk(candMeta)) return null
        if (!wantMods.instrumental && (candMods.instrumental || "instrumental" in candMeta || "инструментал" in candMeta || "minus" in candTitle.lowercase(Locale.ROOT))) {
            return null
        }

        val residualTitle = removeArtistFromTitle(strippedTitle, candArtists)
        val bareStrippedTitle = TelegramMetadataCleaner.stripBareModifiers(strippedTitle)
        val titleScore = maxOf(
            titleSimilarity(strippedTitle, candTitle),
            titleSimilarity(bareStrippedTitle, candTitle),
            titleSimilarity(rawTitle, candTitle),
            if (residualTitle.isNotBlank()) titleSimilarity(residualTitle, candTitle) else 0f,
            if (isUnknownArtist) titleSimilarity(strippedTitle, "${candArtists.first()} $candTitle") else 0f
        )

        val artistScore = if (isUnknownArtist) {
            val haystack = normalizeWords(rawTitle)
            val hayTokens = haystack.split(' ').filter { it.isNotBlank() }
            candArtists.maxOf { cand ->
                val normC = normalizeWords(cand)
                if (normC.length < 3) {
                    0f
                } else if (haystack == normC || haystack.startsWith("$normC ") || haystack.endsWith(" $normC") || " $normC " in haystack) {
                    0.95f
                } else if (normC in haystack) {
                    0.90f
                } else {
                    val candTokens = normC.split(' ').filter { it.length >= 2 }
                    if (candTokens.isNotEmpty() && candTokens.all { t1 ->
                            val f1 = phoneticFold(t1)
                            hayTokens.any { t2 -> levenshteinSimilarity(f1, phoneticFold(t2)) >= 0.80f }
                        }
                    ) {
                        0.86f
                    } else {
                        0f
                    }
                }
            }
        } else {
            candArtists.maxOf { cand -> artistSimilarity(cand, artistTargets) }
        }

        if (titleScore < 0.58f) return null
        if (!isUnknownArtist && artistScore < 0.55f) return null
        if (isUnknownArtist && artistScore < 0.85f) return null

        var total = if (isUnknownArtist) {
            titleScore * 0.55f + artistScore * 0.45f
        } else {
            titleScore * 0.58f + artistScore * 0.42f
        }

        // Modifier mismatch penalties (avoid remix/slowed/live when user listened to studio original)
        if (!wantMods.remix && candMods.remix) total -= 0.24f
        if (!wantMods.slowed && candMods.slowed) total -= 0.28f
        if (!wantMods.spedUp && candMods.spedUp) total -= 0.28f
        if (!wantMods.live && candMods.live) total -= 0.20f
        if (!wantMods.acoustic && candMods.acoustic) total -= 0.16f

        // Slight boost when requested modifier matches
        if (wantMods.remix && candMods.remix) total += 0.06f
        if (wantMods.slowed && candMods.slowed) total += 0.06f
        if (wantMods.spedUp && candMods.spedUp) total += 0.06f
        if (wantMods.live && candMods.live) total += 0.05f

        // Slight penalty for compilation albums so studio releases win ties
        if (isCompilationOrReissue(candAlbum)) total -= 0.07f

        return total.coerceIn(0f, 1.0f)
    }

    private fun artistTargets(
        cleanArtist: String,
        strippedArtist: String,
        catalogArtistName: String?
    ): List<String> {
        val raw = listOfNotNull(
            cleanArtist.takeIf { it.isNotBlank() },
            strippedArtist.takeIf { it.isNotBlank() },
            catalogArtistName?.takeIf { it.isNotBlank() }
        )
        val expanded = linkedSetOf<String>()
        raw.forEach { r ->
            expanded.add(r)
            if (isMostlyLatin(r)) expanded.add(transliterateLatinToCyrillic(r))
            if (hasCyrillic(r)) expanded.add(transliterateCyrillicToLatin(r))
        }
        return expanded.toList()
    }

    private fun artistSimilarity(candidate: String, targets: List<String>): Float {
        val normCand = normalizeWords(candidate)
        if (normCand.isBlank()) return 0f
        var best = 0f
        for (target in targets) {
            val normT = normalizeWords(target)
            if (normT.isBlank()) continue
            val s = when {
                normCand == normT -> 1.0f
                min(normCand.length, normT.length) >= 3 && (normCand.contains(normT) || normT.contains(normCand)) -> {
                    val ratio = min(normCand.length, normT.length).toFloat() / max(normCand.length, normT.length).toFloat()
                    (0.76f + 0.22f * ratio).coerceAtMost(0.96f)
                }
                else -> max(tokenDice(normCand, normT), fuzzyTokenSimilarity(normCand, normT))
            }
            if (s > best) best = s
        }
        return best
    }

    private fun titleSimilarity(rawTitle: String, candTitle: String): Float {
        val a = normalizeWords(rawTitle)
        val b = normalizeWords(candTitle)
        if (a.isBlank() || b.isBlank()) return 0f
        if (a == b) return 1.0f
        val dice = max(tokenDice(a, b), fuzzyTokenSimilarity(a, b))
        val contained = if (min(a.length, b.length) >= 4 && (a.contains(b) || b.contains(a))) {
            val ratio = min(a.length, b.length).toFloat() / max(a.length, b.length).toFloat()
            0.70f + 0.28f * ratio
        } else 0f
        val translitBonus = when {
            isMostlyLatin(a) && hasCyrillic(b) -> {
                val aCyr = transliterateLatinToCyrillic(a)
                max(tokenDice(aCyr, b), fuzzyTokenSimilarity(aCyr, b))
            }
            hasCyrillic(a) && isMostlyLatin(b) -> {
                val aLat = transliterateCyrillicToLatin(a)
                max(tokenDice(aLat, b), fuzzyTokenSimilarity(aLat, b))
            }
            else -> 0f
        }
        return maxOf(dice, contained, translitBonus)
    }

    private fun fuzzyTokenSimilarity(a: String, b: String): Float {
        val ta = a.split(' ').filter { it.length >= 2 }
        val tb = b.split(' ').filter { it.length >= 2 }
        if (ta.isEmpty() || tb.isEmpty()) return 0f
        fun matchAvg(src: List<String>, dst: List<String>): Float {
            var sum = 0f
            for (w1 in src) {
                val f1 = phoneticFold(w1)
                var bestW = 0f
                for (w2 in dst) {
                    val s = if (w1 == w2) 1f else levenshteinSimilarity(f1, phoneticFold(w2))
                    if (s > bestW) bestW = s
                }
                if (bestW >= 0.72f) sum += bestW
            }
            return sum / src.size.toFloat()
        }
        val forward = matchAvg(ta, tb)
        val backward = matchAvg(tb, ta)
        return (forward + backward) * 0.5f
    }

    private fun phoneticFold(word: String): String {
        var s = word.lowercase(Locale.ROOT)
            .replace('ё', 'е')
            .replace("ck", "k")
            .replace("ph", "f")
            .replace("qu", "k")
            .replace("x", "ks")
            .replace('c', 'k')
            .replace('w', 'v')
            .replace('y', 'i')
        if (s.length >= 5 && s.endsWith('s')) {
            s = s.dropLast(1)
        }
        return s
    }

    private fun levenshteinSimilarity(a: String, b: String): Float {
        if (a == b) return 1f
        val maxLen = max(a.length, b.length)
        if (maxLen == 0) return 1f
        val prev = IntArray(b.length + 1) { it }
        val curr = IntArray(b.length + 1)
        for (i in 1..a.length) {
            curr[0] = i
            for (j in 1..b.length) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                curr[j] = minOf(curr[j - 1] + 1, prev[j] + 1, prev[j - 1] + cost)
            }
            System.arraycopy(curr, 0, prev, 0, prev.size)
        }
        return (1f - prev[b.length].toFloat() / maxLen.toFloat()).coerceIn(0f, 1f)
    }

    private fun tokenDice(a: String, b: String): Float {
        val ta = a.split(' ').filter { it.isNotBlank() }.toSet()
        val tb = b.split(' ').filter { it.isNotBlank() }.toSet()
        if (ta.isEmpty() || tb.isEmpty()) return 0f
        val inter = ta.count { it in tb }
        if (inter == 0) return 0f
        return (2f * inter) / (ta.size + tb.size).toFloat()
    }

    private fun detectModifiers(text: String): ModifierFlags {
        val lower = text.lowercase(Locale.ROOT)
        return ModifierFlags(
            remix = Regex("\\b(remix|rework|flip|edit|vip|mashup|bootleg|ремикс)\\b").containsMatchIn(lower),
            slowed = Regex("\\b(slowed|slow|reverb|замедл)\\b").containsMatchIn(lower),
            spedUp = Regex("\\b(sped\\s*up|speed\\s*up|nightcore|ускорен)\\b").containsMatchIn(lower),
            live = Regex("\\b(live|concert|лайв|концерт|unplugged)\\b").containsMatchIn(lower),
            acoustic = Regex("\\b(acoustic|акустик|акустич)\\b").containsMatchIn(lower),
            cover = Regex("\\b(cover|кавер|tribute|трибьют)\\b").containsMatchIn(lower),
            instrumental = Regex("\\b(instrumental|karaoke|караоке|инструментал|минус|backing track)\\b").containsMatchIn(lower)
        )
    }

    private fun isCoverOrJunk(lowerText: String): Boolean {
        val markers = listOf(
            "tribute", "karaoke", "кавер", "cover version", "(cover", "[cover",
            "in the style of", "made famous by", "originally performed",
            "lullaby", "8-bit", "8 bit", "ringtone", "piano version", "music box",
            "трибьют", "караоке"
        )
        return markers.any { it in lowerText }
    }

    private fun isCompilationOrReissue(albumTitle: String?): Boolean {
        if (albumTitle.isNullOrBlank()) return false
        val l = albumTitle.lowercase(Locale.ROOT)
        val markers = listOf(
            "greatest hits", "the best", "best of", "лучшее", "лучшие", "хиты",
            "сборник", "коллекция", "anthology", "compilation", "essential",
            "top hits", "ballads", "remaster", "remastered", "deluxe",
            "anniversary", "expanded edition", "collector", "complete",
            "золотая коллекция", "легенды", "дискография", "gold collection"
        )
        return markers.any { it in l }
    }

    private fun normalizeWords(input: String): String {
        return input.lowercase(Locale.ROOT)
            .replace('ё', 'е')
            .replace(Regex("\\([^)]*\\)|\\[[^\\]]*\\]"), " ")
            .replace(Regex("[^\\p{L}\\p{Nd}]+"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    private fun stripNoise(text: String): String {
        return text
            .replace(Regex("\\([^)]*\\)|\\[[^\\]]*\\]"), " ")
            .replace(Regex("(?i)\\b(feat\\.?|ft\\.?|prod\\.?|official|audio|video|lyrics?|hd|hq).*"), "")
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    private fun formatYandexUri(uri: String): String {
        val withHttps = if (uri.startsWith("http", ignoreCase = true)) uri else "https://$uri"
        return withHttps.replace("%%", "600x600")
    }

    private fun escapeMbQuery(q: String): String {
        return q.replace("\"", "").replace("\\", "").trim()
    }

    private fun hasCyrillic(text: String): Boolean = text.any { it in 'А'..'я' || it == 'ё' || it == 'Ё' }

    private fun isMostlyLatin(text: String): Boolean {
        val letters = text.filter { it.isLetter() }
        if (letters.isEmpty()) return false
        return letters.count { it in 'a'..'z' || it in 'A'..'Z' } > letters.length * 0.7
    }

    private fun transliterateLatinToCyrillic(input: String): String {
        var s = input.lowercase(Locale.ROOT)
        val pairs = listOf(
            "shch" to "щ", "sch" to "щ", "yo" to "ё", "zh" to "ж", "kh" to "х",
            "ts" to "ц", "ch" to "ч", "sh" to "ш", "yu" to "ю", "ya" to "я",
            "ye" to "е", "iy" to "ий", "yi" to "ый"
        )
        for ((lat, cyr) in pairs) s = s.replace(lat, cyr)
        val map = mapOf(
            'a' to 'а', 'b' to 'б', 'v' to 'в', 'g' to 'г', 'd' to 'д', 'e' to 'е',
            'z' to 'з', 'i' to 'и', 'j' to 'й', 'k' to 'к', 'l' to 'л', 'm' to 'м',
            'n' to 'н', 'o' to 'о', 'p' to 'п', 'r' to 'р', 's' to 'с', 't' to 'т',
            'u' to 'у', 'f' to 'ф', 'h' to 'х', 'c' to 'ц', 'y' to 'ы', 'w' to 'в'
        )
        return buildString(s.length) {
            for (ch in s) append(map[ch] ?: ch)
        }
    }

    private fun transliterateCyrillicToLatin(input: String): String {
        val map = mapOf(
            'а' to "a", 'б' to "b", 'в' to "v", 'г' to "g", 'д' to "d", 'е' to "e", 'ё' to "yo",
            'ж' to "zh", 'з' to "z", 'и' to "i", 'й' to "y", 'к' to "k", 'л' to "l", 'м' to "m",
            'н' to "n", 'о' to "o", 'п' to "p", 'р' to "r", 'с' to "s", 'т' to "t", 'у' to "u",
            'ф' to "f", 'х' to "kh", 'ц' to "ts", 'ч' to "ch", 'ш' to "sh", 'щ' to "shch",
            'ъ' to "", 'ы' to "y", 'ь' to "", 'э' to "e", 'ю' to "yu", 'я' to "ya"
        )
        val lower = input.lowercase(Locale.ROOT)
        return buildString(lower.length * 2) {
            for (ch in lower) append(map[ch] ?: ch.toString())
        }
    }

    private fun isNetworkAvailable(ctx: Context): Boolean {
        val cm = ctx.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return true
        val net = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(net) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    private fun fetchJson(
        urlString: String,
        timeoutMs: Int = 5000,
        userAgent: String = "TGWaveStats/1.1"
    ): JSONObject? {
        val conn = (URL(urlString).openConnection() as? HttpURLConnection) ?: return null
        return try {
            conn.connectTimeout = timeoutMs
            conn.readTimeout = timeoutMs
            conn.requestMethod = "GET"
            conn.setRequestProperty("User-Agent", userAgent)
            if (conn.responseCode !in 200..299) return null
            val text = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            if (text.isBlank()) null else JSONObject(text)
        } finally {
            conn.disconnect()
        }
    }
}
