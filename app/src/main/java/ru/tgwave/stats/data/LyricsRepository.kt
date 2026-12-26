package ru.tgwave.stats.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import ru.tgwave.stats.domain.TelegramMetadataCleaner
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToLong

data class LyricLine(
    val timeMs: Long,
    val text: String,
    val wordTimestampsMs: List<Long>? = null
)

data class TrackLyrics(
    val trackName: String,
    val artistName: String,
    val syncedLines: List<LyricLine>,
    val plainLines: List<String>,
    val isInstrumental: Boolean
)

data class LyricsSearchHit(
    val artistName: String,
    val trackName: String,
    val albumName: String?,
    val durationSec: Int?,
    val coverUrl: String? = null,
    val lyricPreview: String? = null
)

class LyricsRepository(private val db: StatsDatabaseHelper) {

    private val lrcTimestampRegex = Regex("\\[(\\d{1,3}):(\\d{2})(?:[.:](\\d{1,3}))?]")
    private val wordTimestampRegex = Regex("<(\\d{1,3}):(\\d{2})(?:[.:](\\d{1,3}))?>")
    private val tempoModRegex = Regex("(?i)\\b(slowed|reverb|sped\\s*up|speed\\s*up|nightcore|daycore)\\b")
    private val attemptedSyncUpgradeKeys = java.util.Collections.synchronizedSet(mutableSetOf<String>())

    suspend fun getLyrics(
        artist: String,
        title: String,
        durationMs: Long = 0L,
        forceRefresh: Boolean = false
    ): TrackLyrics? = withContext(Dispatchers.IO) {
        val rawNormArtist = TelegramMetadataCleaner.normalizeHomoglyphs(artist.trim())
        val cleanArtist = TelegramMetadataCleaner.stripBandPrefix(rawNormArtist)
        val cleanTitle = TelegramMetadataCleaner.normalizeHomoglyphs(title.trim())
        if (cleanTitle.isBlank()) return@withContext null

        val lookupKey = "${cleanArtist.lowercase(Locale.ROOT)}::${cleanTitle.lowercase(Locale.ROOT)}"
        val rawLookupKey = "${rawNormArtist.lowercase(Locale.ROOT)}::${cleanTitle.lowercase(Locale.ROOT)}"
        val hasKnownArtist = cleanArtist.isNotBlank() && cleanArtist != "Неизвестный артист"
        var cachedFallback: LyricsRecord? = null
        if (!forceRefresh) {
            val cached = db.getCachedLyrics(lookupKey)
                ?: if (rawLookupKey != lookupKey) db.getCachedLyrics(rawLookupKey) else null
            if (cached != null) {
                val artistValid = !hasKnownArtist ||
                    cached.artistName.isNullOrBlank() ||
                    lyricsArtistMatches(cached.artistName, cleanArtist) ||
                    lyricsArtistMatches(cached.artistName, rawNormArtist)
                if (artistValid) {
                    val hasSynced = !cached.syncedLrc.isNullOrBlank()
                    if (hasSynced || cached.isInstrumental || !attemptedSyncUpgradeKeys.add(lookupKey)) {
                        return@withContext recordToTrackLyrics(cached, cleanArtist, cleanTitle)
                    }
                    // Plain-only cache entry: try once this session to upgrade it to synced .lrc
                    cachedFallback = cached
                }
            }
        }

        val durationSec = if (durationMs > 10_000L) (durationMs / 1000L).toInt() else null
        val isTempoModified = tempoModRegex.containsMatchIn(cleanTitle)
        val coreTitle = TelegramMetadataCleaner.stripBareModifiers(stripBrackets(cleanTitle)).ifBlank { stripBrackets(cleanTitle) }

        val artistVariants = linkedSetOf(cleanArtist, foldYo(cleanArtist)).filter { it.isNotBlank() }
        val titleVariants = linkedSetOf(cleanTitle, coreTitle, foldYo(cleanTitle), foldYo(coreTitle)).filter { it.isNotBlank() }

        var bestPlainObj: JSONObject? = null
        var bestPlainArtist = cleanArtist
        var bestPlainTitle = cleanTitle
        var fallbackSyncedObj: JSONObject? = null
        var fallbackSyncedArtist = cleanArtist
        var fallbackSyncedTitle = cleanTitle
        var referencePlainLyrics: String? = cachedFallback?.plainLyrics?.takeIf { it.isNotBlank() }

        fun rememberPlainCandidate(obj: JSONObject, artistLbl: String, titleLbl: String) {
            val plain = obj.optString("plainLyrics", "").takeIf { it.isNotBlank() && it != "null" } ?: return
            if (bestPlainObj == null) {
                bestPlainObj = obj
                bestPlainArtist = artistLbl
                bestPlainTitle = titleLbl
            }
            if (referencePlainLyrics.isNullOrBlank()) {
                referencePlainLyrics = plain
            }
        }

        fun hasSynced(obj: JSONObject): Boolean =
            obj.optString("syncedLyrics", "").let { it.isNotBlank() && it != "null" }

        // 1. Exact /api/get lookup (includes ё->е folded variants; check duration tightly before early return)
        if (!isTempoModified && hasKnownArtist) {
            for (aCandidate in artistVariants) {
                for (tCandidate in titleVariants) {
                    val exactObj = fetchExact(aCandidate, tCandidate, durationSec) ?: continue
                    val exactSynced = hasSynced(exactObj)
                    val exactPlain = exactObj.optString("plainLyrics", "").let { it.isNotBlank() && it != "null" }
                    val exactInstr = exactObj.optBoolean("instrumental", false)
                    if (!exactSynced && !exactPlain && !exactInstr) continue
                    val exactArtist = exactObj.optString("artistName", "")
                    if (exactArtist.isBlank() || lyricsArtistMatches(exactArtist, cleanArtist)) {
                        if (exactInstr) {
                            val saved = saveRecord(lookupKey, exactObj, cleanArtist, cleanTitle, durationMs, isTempoModified)
                            return@withContext recordToTrackLyrics(saved, cleanArtist, cleanTitle)
                        }
                        if (exactSynced) {
                            val exactDur = exactObj.optDouble("duration", 0.0).toInt()
                            val durMismatch = durationSec != null && durationSec > 0 && exactDur > 0 && abs(exactDur - durationSec) > 6
                            if (!durMismatch) {
                                val saved = saveRecord(lookupKey, exactObj, cleanArtist, cleanTitle, durationMs, isTempoModified)
                                return@withContext recordToTrackLyrics(saved, cleanArtist, cleanTitle)
                            }
                            if (fallbackSyncedObj == null) {
                                fallbackSyncedObj = exactObj
                                fallbackSyncedArtist = cleanArtist
                                fallbackSyncedTitle = cleanTitle
                            }
                            rememberPlainCandidate(exactObj, cleanArtist, cleanTitle)
                        } else {
                            rememberPlainCandidate(exactObj, cleanArtist, cleanTitle)
                        }
                    }
                }
            }
        }

        // 2. Structured LRCLIB search (artist_name + track_name) with ё->е folding
        if (hasKnownArtist) {
            val structuredPairs = linkedSetOf<Pair<String, String>>()
            structuredPairs.add(cleanArtist to coreTitle)
            structuredPairs.add(foldYo(cleanArtist) to foldYo(coreTitle))
            if (cleanTitle != coreTitle) {
                structuredPairs.add(foldYo(cleanArtist) to foldYo(cleanTitle))
            }
            for ((aCand, tCand) in structuredPairs) {
                fetchStructuredSearchArray(aCand, tCand)?.let { arr ->
                    val best = pickBestSearchItem(arr, aCand, tCand, durationSec, isTempoModified, referencePlainLyrics)
                    if (best != null) {
                        if (hasSynced(best) || best.optBoolean("instrumental", false)) {
                            val saved = saveRecord(lookupKey, best, cleanArtist, cleanTitle, durationMs, isTempoModified)
                            return@withContext recordToTrackLyrics(saved, cleanArtist, cleanTitle)
                        }
                        rememberPlainCandidate(best, cleanArtist, cleanTitle)
                    }
                }
            }
        }

        val latTitle = if (hasCyrillic(coreTitle)) transliterateCyrillicToLatin(coreTitle) else null
        val foldedArtist = foldYo(cleanArtist)
        val foldedCoreTitle = foldYo(coreTitle)
        val queries = linkedSetOf(
            "$foldedArtist $foldedCoreTitle".trim(),
            "$cleanArtist $coreTitle".trim(),
            "$foldedArtist ${foldYo(cleanTitle)}".trim(),
            latTitle?.let { "$foldedArtist $it".trim() }.orEmpty(),
            foldedCoreTitle.trim()
        ).filter { it.isNotBlank() }

        var titleSearchCache: JSONArray? = null
        for (q in queries) {
            val arr = fetchSearchArray(q) ?: continue
            if (q == foldedCoreTitle.trim()) titleSearchCache = arr
            val best = pickBestSearchItem(arr, cleanArtist, coreTitle, durationSec, isTempoModified, referencePlainLyrics)
            if (best != null) {
                if (hasSynced(best) || best.optBoolean("instrumental", false)) {
                    val saved = saveRecord(lookupKey, best, cleanArtist, cleanTitle, durationMs, isTempoModified)
                    return@withContext recordToTrackLyrics(saved, cleanArtist, cleanTitle)
                }
                rememberPlainCandidate(best, cleanArtist, cleanTitle)
            }
        }

        // 2.2. Same-plain-lyrics fingerprint rescue: match synced .lrc uploaded under an alias/label (e.g. плм -> ПОЛМАТЕРИ)
        if (!referencePlainLyrics.isNullOrBlank()) {
            val arrForRescue = titleSearchCache ?: fetchSearchArray(foldedCoreTitle.trim())
            if (arrForRescue != null) {
                val rescued = findSyncedByPlainFingerprint(
                    arr = arrForRescue,
                    targetTitle = coreTitle,
                    referencePlainLyrics = referencePlainLyrics!!,
                    durationSec = durationSec,
                    isTempoModified = isTempoModified
                )
                if (rescued != null) {
                    val saved = saveRecord(lookupKey, rescued, cleanArtist, cleanTitle, durationMs, isTempoModified)
                    return@withContext recordToTrackLyrics(saved, cleanArtist, cleanTitle)
                }
            }
        }

        // 2.5. Yandex Music morphology/alias bridge (resolves e.g. "вишнёвого заката" -> "Вишневый Закат")
        val yandexCanonical = if (hasKnownArtist) resolveCanonicalViaYandex(cleanArtist, coreTitle) else null
        if (yandexCanonical != null) {
            val (yaArtist, yaTitle) = yandexCanonical
            val retryPairs = linkedSetOf(
                yaArtist to yaTitle,
                foldYo(yaArtist) to foldYo(yaTitle),
                foldYo(yaArtist) to foldedCoreTitle
            )
            for ((aCand, tCand) in retryPairs) {
                fetchStructuredSearchArray(aCand, tCand)?.let { arr ->
                    val best = pickBestSearchItem(arr, yaArtist, yaTitle, durationSec, isTempoModified, referencePlainLyrics)
                    if (best != null) {
                        if (hasSynced(best) || best.optBoolean("instrumental", false)) {
                            val saved = saveRecord(lookupKey, best, yaArtist, yaTitle, durationMs, isTempoModified)
                            return@withContext recordToTrackLyrics(saved, yaArtist, yaTitle)
                        }
                        rememberPlainCandidate(best, yaArtist, yaTitle)
                    }
                }
            }
            val yaBroad = fetchSearchArray("${foldYo(yaArtist)} ${foldYo(yaTitle)}".trim())
            if (yaBroad != null) {
                val best = pickBestSearchItem(yaBroad, yaArtist, yaTitle, durationSec, isTempoModified, referencePlainLyrics)
                if (best != null) {
                    if (hasSynced(best) || best.optBoolean("instrumental", false)) {
                        val saved = saveRecord(lookupKey, best, yaArtist, yaTitle, durationMs, isTempoModified)
                        return@withContext recordToTrackLyrics(saved, yaArtist, yaTitle)
                    }
                    rememberPlainCandidate(best, yaArtist, yaTitle)
                }
            }
        }

        // 3. Genius fallback: find canonical bilingual name -> retry LRCLIB synced, else scrape plain Genius lyrics
        val geniusTargets = linkedSetOf<Pair<String, String>>()
        geniusTargets.add(cleanArtist to coreTitle)
        if (yandexCanonical != null) {
            geniusTargets.add(yandexCanonical.first to yandexCanonical.second)
            geniusTargets.add(foldYo(yandexCanonical.first) to foldYo(yandexCanonical.second))
        }
        val geniusHit = geniusTargets.firstNotNullOfOrNull { (gA, gT) -> fetchGeniusSongMatch(gA, gT) }
        if (geniusHit != null) {
            val (gArtist, gTitle, gUrl) = geniusHit
            if (gArtist.isNotBlank() && gTitle.isNotBlank()) {
                for ((aCand, tCand) in linkedSetOf(gArtist to gTitle, foldYo(gArtist) to foldYo(gTitle))) {
                    fetchStructuredSearchArray(aCand, tCand)?.let { arr ->
                        val best = pickBestSearchItem(arr, gArtist, gTitle, durationSec, isTempoModified, referencePlainLyrics)
                        if (best != null && (hasSynced(best) || best.optBoolean("instrumental", false))) {
                            val saved = saveRecord(lookupKey, best, cleanArtist, cleanTitle, durationMs, isTempoModified)
                            return@withContext recordToTrackLyrics(saved, cleanArtist, cleanTitle)
                        }
                    }
                }
            }
            if (bestPlainObj == null && cachedFallback == null) {
                val plainFromGenius = fetchGeniusLyricsText(gUrl)
                if (!plainFromGenius.isNullOrBlank()) {
                    val record = LyricsRecord(
                        lookupKey = lookupKey,
                        trackName = gTitle.ifBlank { cleanTitle },
                        artistName = gArtist.ifBlank { cleanArtist },
                        syncedLrc = null,
                        plainLyrics = plainFromGenius,
                        isInstrumental = false,
                        updatedAt = System.currentTimeMillis()
                    )
                    db.putCachedLyrics(record)
                    return@withContext recordToTrackLyrics(record, cleanArtist, cleanTitle)
                }
            }
        }

        // 4. Final fallback: return duration-mismatched synced match if found, else best plain-only lyrics
        if (fallbackSyncedObj != null) {
            val saved = saveRecord(lookupKey, fallbackSyncedObj!!, fallbackSyncedArtist, fallbackSyncedTitle, durationMs, isTempoModified)
            return@withContext recordToTrackLyrics(saved, fallbackSyncedArtist, fallbackSyncedTitle)
        }
        if (bestPlainObj != null) {
            val saved = saveRecord(lookupKey, bestPlainObj!!, bestPlainArtist, bestPlainTitle, durationMs, isTempoModified)
            return@withContext recordToTrackLyrics(saved, bestPlainArtist, bestPlainTitle)
        }
        if (cachedFallback != null) {
            return@withContext recordToTrackLyrics(cachedFallback, cleanArtist, cleanTitle)
        }

        null
    }

    fun saveCustomLyrics(artist: String, title: String, rawText: String): TrackLyrics? {
        val cleanedText = rawText.trim()
        if (cleanedText.length < 12) return null
        val rawNormArtist = TelegramMetadataCleaner.normalizeHomoglyphs(artist.trim())
        val cleanArtist = TelegramMetadataCleaner.stripBandPrefix(rawNormArtist)
        val cleanTitle = TelegramMetadataCleaner.normalizeHomoglyphs(title.trim())
        if (cleanTitle.isBlank()) return null

        val hasLrc = lrcTimestampRegex.containsMatchIn(cleanedText)
        val synced = if (hasLrc) cleanedText else null
        val plain = if (hasLrc) {
            cleanedText.lines()
                .map { lrcTimestampRegex.replace(it, "").replace(wordTimestampRegex, "").trim() }
                .filter { it.isNotBlank() }
                .joinToString("\n")
        } else {
            cleanedText
        }

        val now = System.currentTimeMillis()
        val primaryKey = "${cleanArtist.lowercase(Locale.ROOT)}::${cleanTitle.lowercase(Locale.ROOT)}"
        val rawKey = "${rawNormArtist.lowercase(Locale.ROOT)}::${cleanTitle.lowercase(Locale.ROOT)}"
        val record = LyricsRecord(
            lookupKey = primaryKey,
            trackName = cleanTitle,
            artistName = cleanArtist,
            syncedLrc = synced,
            plainLyrics = plain,
            isInstrumental = false,
            updatedAt = now
        )
        db.putCachedLyrics(record)
        if (rawKey != primaryKey) {
            db.putCachedLyrics(record.copy(lookupKey = rawKey))
        }
        return recordToTrackLyrics(record, cleanArtist, cleanTitle)
    }

    suspend fun findLyricsSnippet(rawArtist: String, rawTitle: String): String? = withContext(Dispatchers.IO) {
        val cleanArtist = TelegramMetadataCleaner.stripBandPrefix(
            rawArtist.trim().takeUnless { it == "Неизвестный артист" }.orEmpty()
        )
        val cleanTitle = rawTitle.trim()
        if (cleanTitle.isBlank() && cleanArtist.isBlank()) return@withContext null

        val lookupKey = "${cleanArtist.lowercase(Locale.ROOT)}::${cleanTitle.lowercase(Locale.ROOT)}"
        val rawLookupKey = "${rawArtist.trim().lowercase(Locale.ROOT)}::${cleanTitle.lowercase(Locale.ROOT)}"
        (db.getCachedLyrics(lookupKey) ?: db.getCachedLyrics(rawLookupKey))?.let { cached ->
            val ok = cleanArtist.isBlank() || cached.artistName.isNullOrBlank() ||
                lyricsArtistMatches(cached.artistName, cleanArtist)
            if (ok) extractCleanSnippet(cached.plainLyrics, cached.syncedLrc)?.let { return@withContext it }
        }

        val queries = linkedSetOf(
            "${foldYo(cleanArtist)} ${foldYo(cleanTitle)}".trim(),
            "$cleanArtist $cleanTitle".trim(),
            foldYo(stripBrackets(cleanTitle)).trim()
        ).filter { it.length >= 3 }

        for (q in queries) {
            val arr = fetchSearchArray(q) ?: continue
            val best = pickBestSearchItem(arr, cleanArtist, cleanTitle, null) ?: continue
            val plain = best.optString("plainLyrics", "").takeIf { it.isNotBlank() && it != "null" }
            val synced = best.optString("syncedLyrics", "").takeIf { it.isNotBlank() && it != "null" }
            extractCleanSnippet(plain, synced)?.let { return@withContext it }
        }
        null
    }

    private fun extractCleanSnippet(plainLyrics: String?, syncedLrc: String?): String? {
        val rawText = when {
            !plainLyrics.isNullOrBlank() -> plainLyrics
            !syncedLrc.isNullOrBlank() -> lrcTimestampRegex.replace(syncedLrc, "")
            else -> return null
        }
        val lines = rawText.lines().map { it.trim() }.filter { it.length >= 3 }.take(6)
        if (lines.isEmpty()) return null
        return lines.joinToString("\n").take(280)
    }

    suspend fun searchBySnippet(snippet: String): List<LyricsSearchHit> = withContext(Dispatchers.IO) {
        val q = snippet.trim()
        if (q.length < 3) return@withContext emptyList()
        val seen = mutableSetOf<String>()
        val hits = mutableListOf<LyricsSearchHit>()

        // 1. Real full-text lyric search via Genius
        try {
            val encoded = URLEncoder.encode(q, "UTF-8")
            val text = httpGet(
                "https://genius.com/api/search/multi?q=$encoded",
                userAgent = "Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 Chrome/120.0 Mobile Safari/537.36"
            )
            if (!text.isNullOrBlank()) {
                val sections = JSONObject(text).optJSONObject("response")?.optJSONArray("sections")
                if (sections != null) {
                    val orderedTypes = listOf("lyric", "top_hit", "song")
                    for (wantedType in orderedTypes) {
                        for (sIdx in 0 until sections.length()) {
                            val sec = sections.optJSONObject(sIdx) ?: continue
                            if (sec.optString("type", "") != wantedType) continue
                            val arr = sec.optJSONArray("hits") ?: continue
                            for (i in 0 until arr.length()) {
                                val hObj = arr.optJSONObject(i) ?: continue
                                val res = hObj.optJSONObject("result") ?: continue
                                val rawArtist = res.optJSONObject("primary_artist")?.optString("name", "").orEmpty().trim()
                                val rawTrack = res.optString("title", "").trim()
                                if (rawArtist.isBlank() || rawTrack.isBlank()) continue
                                val artist = cleanGeniusDisplay(rawArtist)
                                val track = cleanGeniusDisplay(rawTrack)
                                val dedupKey = "${normalize(artist)}::${normalize(track)}"
                                if (!seen.add(dedupKey)) continue
                                val preview = hObj.optJSONArray("highlights")
                                    ?.optJSONObject(0)
                                    ?.optString("value", "")
                                    ?.replace("\n", " / ")
                                    ?.trim()
                                    ?.takeIf { it.isNotBlank() }
                                val cover = res.optString("song_art_image_thumbnail_url", "")
                                    .takeIf { it.isNotBlank() && "default_cover" !in it }
                                hits.add(
                                    LyricsSearchHit(
                                        artistName = artist,
                                        trackName = track,
                                        albumName = null,
                                        durationSec = null,
                                        coverUrl = cover,
                                        lyricPreview = preview
                                    )
                                )
                                if (hits.size >= 6) break
                            }
                            if (hits.size >= 6) break
                        }
                        if (hits.size >= 6) break
                    }
                }
            }
        } catch (_: Throwable) {
        }

        // 2. Yandex Music lyric-indexed track search (supplement up to 8 hits)
        if (hits.size < 8) {
            try {
                val encoded = URLEncoder.encode(q, "UTF-8")
                val text = httpGet("https://api.music.yandex.net/search?text=$encoded&type=track&page=0")
                val tracks = if (!text.isNullOrBlank()) {
                    JSONObject(text).optJSONObject("result")?.optJSONObject("tracks")?.optJSONArray("results")
                } else null
                if (tracks != null) {
                    for (i in 0 until minOf(tracks.length(), 4)) {
                        val item = tracks.optJSONObject(i) ?: continue
                        val track = item.optString("title", "").trim()
                        val artist = item.optJSONArray("artists")?.optJSONObject(0)?.optString("name", "").orEmpty().trim()
                        if (artist.isBlank() || track.isBlank()) continue
                        val dedupKey = "${normalize(artist)}::${normalize(track)}"
                        if (!seen.add(dedupKey)) continue
                        val firstAlbum = item.optJSONArray("albums")?.optJSONObject(0)
                        val coverUri = item.optString("coverUri", "").takeIf { it.isNotBlank() }
                            ?: firstAlbum?.optString("coverUri", "")?.takeIf { it.isNotBlank() }
                        val coverUrl = coverUri?.let {
                            val h = if (it.startsWith("http", true)) it else "https://$it"
                            h.replace("%%", "200x200")
                        }
                        hits.add(
                            LyricsSearchHit(
                                artistName = artist,
                                trackName = track,
                                albumName = firstAlbum?.optString("title", "")?.takeIf { it.isNotBlank() },
                                durationSec = item.optLong("durationMs", 0L).takeIf { it > 0L }?.let { (it / 1000L).toInt() },
                                coverUrl = coverUrl,
                                lyricPreview = null
                            )
                        )
                        if (hits.size >= 8) break
                    }
                }
            } catch (_: Throwable) {
            }
        }

        hits
    }

    private fun foldYo(input: String): String =
        input.replace('ё', 'е').replace('Ё', 'Е')

    private fun resolveCanonicalViaYandex(artist: String, title: String): Pair<String, String>? {
        val cleanArtist = TelegramMetadataCleaner.stripBandPrefix(artist).trim()
        val cleanTitle = title.trim()
        if (cleanArtist.isBlank() || cleanArtist == "Неизвестный артист") return null
        return try {
            val encoded = URLEncoder.encode("$cleanArtist $cleanTitle".trim(), "UTF-8")
            val text = httpGet("https://api.music.yandex.net/search?text=$encoded&type=all&page=0", timeoutMs = 4500)
                ?: return null
            val result = JSONObject(text).optJSONObject("result") ?: return null
            val normTargetTitle = normalize(cleanTitle)
            val normTargetArtist = normalize(cleanArtist)

            // 1. Prefer exact/strong track hit where Yandex matched morphology (e.g. "вишнёвого заката" -> "Вишневый Закат")
            val tracks = result.optJSONObject("tracks")?.optJSONArray("results")
            if (tracks != null && normTargetTitle.length >= 2) {
                for (i in 0 until minOf(tracks.length(), 6)) {
                    val tr = tracks.optJSONObject(i) ?: continue
                    val candTitle = tr.optString("title", "").trim()
                    val candArtist = tr.optJSONArray("artists")?.optJSONObject(0)?.optString("name", "").orEmpty().trim()
                    if (candTitle.isBlank() || candArtist.isBlank()) continue
                    val normCandTitle = normalize(candTitle)
                    val titleOk = normCandTitle == normTargetTitle ||
                        (normTargetTitle.length >= 3 && (normCandTitle.contains(normTargetTitle) || normTargetTitle.contains(normCandTitle)))
                    val artistOk = lyricsArtistMatches(candArtist, cleanArtist) ||
                        stemOverlapScore(candArtist, cleanArtist) >= 0.65f
                    if (titleOk && artistOk) {
                        return candArtist to candTitle
                    }
                }
            }

            // 2. Fallback to Yandex artist results (handles Russian genitive/declined band names even when track title is messy)
            val artistsObj = result.optJSONObject("artists")
            val artists = artistsObj?.optJSONArray("results")
            if (artists != null && artists.length() > 0) {
                val total = artistsObj.optInt("total", artists.length())
                var bestName: String? = null
                var bestScore = -1f
                for (i in 0 until minOf(artists.length(), 6)) {
                    val aObj = artists.optJSONObject(i) ?: continue
                    val aName = aObj.optString("name", "").trim()
                    if (aName.isBlank()) continue
                    val s = when {
                        normalize(aName) == normTargetArtist -> 1.0f
                        lyricsArtistMatches(aName, cleanArtist) -> 0.85f
                        else -> stemOverlapScore(aName, cleanArtist)
                    }
                    if (s > bestScore) {
                        bestScore = s
                        bestName = aName
                    }
                }
                if (bestName != null && (bestScore >= 0.65f || (total == 1 && bestScore >= 0.45f))) {
                    return bestName to cleanTitle
                }
            }
            null
        } catch (_: Throwable) {
            null
        }
    }

    private fun stemOverlapScore(cand: String, target: String): Float {
        val ca = normalize(cand).split(' ').filter { it.length >= 3 }
        val tb = normalize(target).split(' ').filter { it.length >= 3 }
        if (ca.isEmpty() || tb.isEmpty()) return 0f
        var matched = 0
        for (tw in tb) {
            val found = ca.any { cw ->
                val prefixLen = minOf(cw.length, tw.length, 5)
                val shared = cw.commonPrefixWith(tw).length
                shared >= prefixLen && (shared >= 4 || (shared >= 3 && minOf(cw.length, tw.length) <= 4))
            }
            if (found) matched++
        }
        return matched.toFloat() / maxOf(ca.size, tb.size).toFloat()
    }

    private fun fetchStructuredSearchArray(artist: String, title: String): JSONArray? {
        return try {
            val a = URLEncoder.encode(artist.trim(), "UTF-8")
            val t = URLEncoder.encode(title.trim(), "UTF-8")
            val text = httpGet("https://lrclib.net/api/search?artist_name=$a&track_name=$t") ?: return null
            JSONArray(text)
        } catch (_: Throwable) {
            null
        }
    }

    private fun fetchGeniusSongMatch(artist: String, title: String): Triple<String, String, String>? {
        val isUnknown = artist.isBlank() || artist == "Неизвестный артист"
        val q = if (isUnknown) title else "$artist $title"
        return try {
            val encoded = URLEncoder.encode(q.trim(), "UTF-8")
            val text = httpGet(
                "https://genius.com/api/search/multi?q=$encoded",
                userAgent = "Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 Chrome/120.0 Mobile Safari/537.36"
            ) ?: return null
            val sections = JSONObject(text).optJSONObject("response")?.optJSONArray("sections") ?: return null
            val normTitle = normalize(title)
            for (sIdx in 0 until sections.length()) {
                val sec = sections.optJSONObject(sIdx) ?: continue
                val type = sec.optString("type", "")
                if (type != "top_hit" && type != "song") continue
                val hits = sec.optJSONArray("hits") ?: continue
                for (i in 0 until minOf(hits.length(), 4)) {
                    val h = hits.optJSONObject(i) ?: continue
                    if (h.optString("type", "song") != "song") continue
                    val res = h.optJSONObject("result") ?: continue
                    val url = res.optString("url", "").takeIf { it.startsWith("https://genius.com/") } ?: continue
                    val rawTrack = res.optString("title", "").trim()
                    val rawArtist = res.optJSONObject("primary_artist")?.optString("name", "").orEmpty().trim()
                    val cleanTrack = cleanGeniusDisplay(rawTrack)
                    val cleanArtist = cleanGeniusDisplay(rawArtist)
                    val titleOk = normalize(cleanTrack).let {
                        it == normTitle || (normTitle.length >= 3 && (it.contains(normTitle) || normTitle.contains(it)))
                    }
                    val artistOk = isUnknown || lyricsArtistMatches(cleanArtist, artist) || lyricsArtistMatches(rawArtist, artist)
                    if (titleOk && artistOk) {
                        return Triple(cleanArtist, cleanTrack, url)
                    }
                }
            }
            null
        } catch (_: Throwable) {
            null
        }
    }

    private fun fetchGeniusLyricsText(songUrl: String): String? {
        val html = httpGet(
            songUrl,
            timeoutMs = 6500,
            userAgent = "Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 Chrome/120.0 Mobile Safari/537.36"
        ) ?: return null
        val blocks = mutableListOf<String>()
        var searchFrom = 0
        val marker = "data-lyrics-container=\"true\""
        while (true) {
            val markerIdx = html.indexOf(marker, searchFrom)
            if (markerIdx < 0) break
            val openEnd = html.indexOf('>', markerIdx)
            if (openEnd < 0) break
            var depth = 1
            var cursor = openEnd + 1
            while (cursor < html.length && depth > 0) {
                val nextOpen = html.indexOf("<div", cursor, ignoreCase = true)
                val nextClose = html.indexOf("</div>", cursor, ignoreCase = true)
                if (nextClose < 0) break
                if (nextOpen in 0 until nextClose) {
                    depth++
                    cursor = nextOpen + 4
                } else {
                    depth--
                    if (depth == 0) {
                        blocks.add(html.substring(openEnd + 1, nextClose))
                    }
                    cursor = nextClose + 6
                }
            }
            searchFrom = cursor
            if (blocks.size >= 8) break
        }
        if (blocks.isEmpty()) return null
        val combined = blocks.joinToString("\n")
            .let(::stripExcludedGeniusDivs)
            .replace(Regex("<br\\s*/?>", RegexOption.IGNORE_CASE), "\n")
            .replace(Regex("<[^>]+>"), "")
            .replace("&amp;", "&")
            .replace("&quot;", "\"")
            .replace("&#x27;", "'")
            .replace("&#39;", "'")
            .replace("&apos;", "'")
            .replace("&#8217;", "’")
            .replace("&rsquo;", "’")
            .replace("&lsquo;", "‘")
            .replace("&mdash;", "—")
            .replace("&ndash;", "–")
            .replace("&#x2005;", " ")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&nbsp;", " ")
        val cleaned = sanitizePlainLyricsLines(combined).joinToString("\n").trim()
        return cleaned.takeIf { it.length >= 20 }
    }

    private fun stripExcludedGeniusDivs(rawHtml: String): String {
        val sb = StringBuilder(rawHtml)
        val marker = "data-exclude-from-selection=\"true\""
        while (true) {
            val idx = sb.indexOf(marker)
            if (idx < 0) break
            val divStart = sb.lastIndexOf("<div", idx)
            if (divStart < 0) {
                sb.delete(idx, idx + marker.length)
                continue
            }
            var depth = 0
            var cursor = divStart
            var divEnd = -1
            while (cursor < sb.length) {
                val nextOpen = sb.indexOf("<div", cursor)
                val nextClose = sb.indexOf("</div>", cursor)
                if (nextClose < 0) break
                if (nextOpen in 0 until nextClose) {
                    depth++
                    cursor = nextOpen + 4
                } else {
                    depth--
                    cursor = nextClose + 6
                    if (depth == 0) {
                        divEnd = cursor
                        break
                    }
                }
            }
            if (divEnd > divStart) {
                sb.delete(divStart, divEnd)
            } else {
                sb.delete(divStart, minOf(sb.length, idx + marker.length))
            }
        }
        return sb.toString()
    }

    private fun sanitizePlainLyricsLines(rawText: String): List<String> {
        val chromeStartRegex = Regex(
            "(?i)^(\\d+\\s*contributors?|contributors?\\b.*|translations|.*\\blyrics$|read\\s*more|смотреть\\s+перевод|перевод\\s+песни)$"
        )
        val junkLineRegex = Regex(
            "(?i)^(you might also like|embed|\\d+embed|see .+ live|get tickets as low as.*|translations|read\\s*more)$"
        )
        val trailingEmbedRegex = Regex("\\s*\\d*embed$", RegexOption.IGNORE_CASE)

        var lines = rawText.lines()
            .map { it.replace(trailingEmbedRegex, "").trim() }
            .dropWhile { it.isEmpty() }

        var droppedHeader = 0
        while (droppedHeader < 12 && lines.isNotEmpty() && (lines.first().isEmpty() || chromeStartRegex.matches(lines.first()))) {
            lines = lines.drop(1)
            droppedHeader++
        }

        val cleaned = mutableListOf<String>()
        var lastWasBlank = true
        for (line in lines) {
            if (line.isBlank()) {
                if (!lastWasBlank) {
                    cleaned.add("")
                    lastWasBlank = true
                }
                continue
            }
            if (junkLineRegex.matches(line)) continue
            cleaned.add(line)
            lastWasBlank = false
        }
        return cleaned.dropWhile { it.isEmpty() }.dropLastWhile { it.isEmpty() }
    }

    private fun cleanGeniusDisplay(raw: String): String {
        val t = raw.trim()
        val m = Regex("^(.+?)\\s*\\(([^)]+)\\)\\s*$").find(t) ?: return t
        val main = m.groupValues[1].trim()
        val alt = m.groupValues[2].trim()
        val diffScripts = (hasCyrillic(main) && !hasCyrillic(alt)) || (!hasCyrillic(main) && hasCyrillic(alt))
        return if (diffScripts && main.isNotBlank()) main else t
    }

    private fun fetchExact(artist: String, title: String, durationSec: Int?): JSONObject? {
        if (artist.isBlank() || artist == "Неизвестный артист") return null
        return try {
            val params = buildString {
                append("artist_name=").append(URLEncoder.encode(artist, "UTF-8"))
                append("&track_name=").append(URLEncoder.encode(title, "UTF-8"))
                if (durationSec != null && durationSec > 0) {
                    append("&duration=").append(durationSec)
                }
            }
            val text = httpGet("https://lrclib.net/api/get?$params") ?: return null
            JSONObject(text)
        } catch (_: Throwable) {
            null
        }
    }

    private fun fetchSearchArray(query: String): JSONArray? {
        return try {
            val encoded = URLEncoder.encode(query, "UTF-8")
            val text = httpGet("https://lrclib.net/api/search?q=$encoded") ?: return null
            JSONArray(text)
        } catch (_: Throwable) {
            null
        }
    }

    private fun pickBestSearchItem(
        arr: JSONArray,
        targetArtist: String,
        targetTitle: String,
        durationSec: Int?,
        isTempoModified: Boolean = false,
        referencePlainLyrics: String? = null
    ): JSONObject? {
        val normArtist = normalize(targetArtist)
        val normTitle = normalize(targetTitle)
        var bestObj: JSONObject? = null
        var bestScore = -1f

        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val synced = obj.optString("syncedLyrics", "").takeIf { it.isNotBlank() && it != "null" }
            val plain = obj.optString("plainLyrics", "").takeIf { it.isNotBlank() && it != "null" }
            val instrumental = obj.optBoolean("instrumental", false)
            if (synced == null && plain == null && !instrumental) continue

            val candArtistRaw = obj.optString("artistName", "")
            val candArtist = normalize(candArtistRaw)
            val candTitle = normalize(obj.optString("trackName", ""))
            var score = 0f
            if (candTitle == normTitle) score += 3f
            else if (normTitle.length >= 3 && (candTitle.contains(normTitle) || normTitle.contains(candTitle))) score += 2f
            else if (hasCyrillic(normTitle) && !hasCyrillic(candTitle) && transliterateCyrillicToLatin(normTitle) == candTitle) score += 2.5f
            else continue

            val artistMatched = if (normArtist.isNotBlank() && normArtist != "неизвестный артист") {
                lyricsArtistMatches(candArtistRaw, targetArtist)
            } else {
                true
            }
            if (!artistMatched) {
                // Allow a synced alias/label upload ONLY if its lyrics text matches our reference plain lyrics
                val ref = referencePlainLyrics
                val candText = plain ?: synced
                if (synced != null && !ref.isNullOrBlank() && !candText.isNullOrBlank() &&
                    plainLyricsSimilarity(candText, ref) >= 0.58f
                ) {
                    val candDur = obj.optDouble("duration", 0.0).toInt()
                    val durOk = isTempoModified || durationSec == null || durationSec <= 0 || candDur <= 0 ||
                        abs(candDur - durationSec) <= 12
                    if (!durOk) continue
                    score += 3.5f
                } else {
                    continue
                }
            } else {
                score += when {
                    normArtist.isBlank() || normArtist == "неизвестный артист" -> 1f
                    candArtist == normArtist -> 3f
                    else -> 2.2f
                }
            }

            if (synced != null) score += 5.5f
            if (!isTempoModified && durationSec != null && durationSec > 0) {
                val candDur = obj.optDouble("duration", 0.0).toInt()
                if (candDur > 0) {
                    val diff = abs(candDur - durationSec)
                    score += when {
                        diff <= 1 -> 3.2f
                        diff <= 3 -> 2.3f
                        diff <= 5 -> 1.2f
                        diff <= 8 -> 0.3f
                        diff <= 16 -> -1.5f
                        else -> -4.5f
                    }
                }
                if (synced != null && durationSec > 30) {
                    val lastTs = lrcTimestampRegex.findAll(synced).lastOrNull()
                    if (lastTs != null) {
                        val mVal = lastTs.groupValues[1].toLongOrNull() ?: 0L
                        val sVal = lastTs.groupValues[2].toLongOrNull() ?: 0L
                        val lastMs = mVal * 60_000L + sVal * 1000L
                        if (lastMs > (durationSec + 20) * 1000L) {
                            score -= 3.5f
                        }
                    }
                }
            }

            if (score > bestScore) {
                bestScore = score
                bestObj = obj
            }
        }
        return bestObj
    }

    private fun findSyncedByPlainFingerprint(
        arr: JSONArray,
        targetTitle: String,
        referencePlainLyrics: String,
        durationSec: Int?,
        isTempoModified: Boolean
    ): JSONObject? {
        val normTitle = normalize(targetTitle)
        var bestObj: JSONObject? = null
        var bestSim = 0f

        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val synced = obj.optString("syncedLyrics", "").takeIf { it.isNotBlank() && it != "null" } ?: continue
            val candTitle = normalize(obj.optString("trackName", ""))
            val titleOk = candTitle == normTitle ||
                (normTitle.length >= 3 && (candTitle.contains(normTitle) || normTitle.contains(candTitle))) ||
                (hasCyrillic(normTitle) && !hasCyrillic(candTitle) && transliterateCyrillicToLatin(normTitle) == candTitle)
            if (!titleOk) continue

            if (!isTempoModified && durationSec != null && durationSec > 0) {
                val candDur = obj.optDouble("duration", 0.0).toInt()
                if (candDur > 0 && abs(candDur - durationSec) > 12) continue
            }

            val candPlain = obj.optString("plainLyrics", "").takeIf { it.isNotBlank() && it != "null" } ?: synced
            val sim = plainLyricsSimilarity(candPlain, referencePlainLyrics)
            if (sim >= 0.58f && sim > bestSim) {
                bestSim = sim
                bestObj = obj
            }
        }
        return bestObj
    }

    private fun plainLyricsSimilarity(textA: String, textB: String): Float {
        fun tokenize(raw: String): Set<String> {
            return wordTimestampRegex.replace(lrcTimestampRegex.replace(raw, " "), " ")
                .lowercase(Locale.ROOT)
                .replace('ё', 'е')
                .replace(Regex("[^\\p{L}\\p{Nd}]+"), " ")
                .split(' ')
                .filter { it.length >= 3 }
                .toSet()
        }
        val setA = tokenize(textA)
        val setB = tokenize(textB)
        val minSize = minOf(setA.size, setB.size)
        if (minSize < 8) return 0f
        val intersection = setA.count { it in setB }
        return intersection.toFloat() / minSize.toFloat()
    }

    private fun scaleLrcTimestamps(lrc: String, ratio: Double): String {
        return lrcTimestampRegex.replace(lrc) { m ->
            val mins = m.groupValues[1].toLongOrNull() ?: return@replace m.value
            val secs = m.groupValues[2].toLongOrNull() ?: return@replace m.value
            val fracRaw = m.groupValues.getOrNull(3).orEmpty()
            val millis = when (fracRaw.length) {
                0 -> 0L
                1 -> (fracRaw.toLongOrNull() ?: 0L) * 100L
                2 -> (fracRaw.toLongOrNull() ?: 0L) * 10L
                else -> fracRaw.take(3).toLongOrNull() ?: 0L
            }
            val origMs = mins * 60_000L + secs * 1000L + millis
            val scaledMs = (origMs * ratio).roundToLong().coerceAtLeast(0L)
            val newMin = scaledMs / 60_000L
            val newSec = (scaledMs % 60_000L) / 1000L
            val newCs = (scaledMs % 1000L) / 10L
            "[%02d:%02d.%02d]".format(newMin, newSec, newCs)
        }
    }

    private fun saveRecord(
        lookupKey: String,
        obj: JSONObject,
        fallbackArtist: String,
        fallbackTitle: String,
        targetDurationMs: Long = 0L,
        isTempoModified: Boolean = false
    ): LyricsRecord {
        var syncedRaw = obj.optString("syncedLyrics", "").takeIf { it.isNotBlank() && it != "null" }
        val plainRaw = obj.optString("plainLyrics", "").takeIf { it.isNotBlank() && it != "null" }
        val candDurSec = obj.optDouble("duration", 0.0).toInt()
        if (syncedRaw != null && isTempoModified && targetDurationMs > 20_000L && candDurSec > 20) {
            val ratio = targetDurationMs.toDouble() / (candDurSec * 1000.0)
            if (ratio in 0.68..1.45 && abs(ratio - 1.0) > 0.04) {
                syncedRaw = scaleLrcTimestamps(syncedRaw, ratio)
            }
        }
        val record = LyricsRecord(
            lookupKey = lookupKey,
            trackName = obj.optString("trackName", fallbackTitle).ifBlank { fallbackTitle },
            artistName = obj.optString("artistName", fallbackArtist).ifBlank { fallbackArtist },
            syncedLrc = syncedRaw,
            plainLyrics = plainRaw,
            isInstrumental = obj.optBoolean("instrumental", false),
            updatedAt = System.currentTimeMillis()
        )
        db.putCachedLyrics(record)
        return record
    }

    private fun recordToTrackLyrics(
        record: LyricsRecord,
        fallbackArtist: String,
        fallbackTitle: String
    ): TrackLyrics {
        val synced = record.syncedLrc?.let(::parseLrc).orEmpty()
        val plain = record.plainLyrics
            ?.let(::sanitizePlainLyricsLines)
            .orEmpty()
        return TrackLyrics(
            trackName = record.trackName ?: fallbackTitle,
            artistName = record.artistName ?: fallbackArtist,
            syncedLines = synced,
            plainLines = plain,
            isInstrumental = record.isInstrumental
        )
    }

    fun parseLrc(lrcText: String): List<LyricLine> {
        val result = mutableListOf<LyricLine>()
        val offsetRegex = Regex("(?i)^\\[offset:\\s*([+-]?\\d+)]")
        var offsetMs = 0L
        for (rawLine in lrcText.lineSequence()) {
            val trimmed = rawLine.trim()
            val om = offsetRegex.find(trimmed)
            if (om != null) {
                offsetMs = om.groupValues[1].toLongOrNull() ?: 0L
            }
        }
        for (rawLine in lrcText.lineSequence()) {
            val matches = lrcTimestampRegex.findAll(rawLine).toList()
            if (matches.isEmpty()) continue
            val rawContent = rawLine.substring(matches.last().range.last + 1).trim()
            if (rawContent.isEmpty()) continue

            // Support Enhanced LRC word timestamps <mm:ss.xx>word (including implicit first-word time)
            val wordMatches = wordTimestampRegex.findAll(rawContent).toList()
            val parsedWords = mutableListOf<Long>()
            val content: String
            val wordCount: Int
            val startsWithTag = rawContent.trimStart().startsWith("<")
            if (wordMatches.isNotEmpty()) {
                for (wm in wordMatches) {
                    val mVal = wm.groupValues[1].toLongOrNull() ?: continue
                    val sVal = wm.groupValues[2].toLongOrNull() ?: continue
                    val fRaw = wm.groupValues.getOrNull(3).orEmpty()
                    val msVal = when (fRaw.length) {
                        0 -> 0L
                        1 -> (fRaw.toLongOrNull() ?: 0L) * 100L
                        2 -> (fRaw.toLongOrNull() ?: 0L) * 10L
                        else -> fRaw.take(3).toLongOrNull() ?: 0L
                    }
                    parsedWords.add((mVal * 60_000L + sVal * 1000L + msVal - offsetMs).coerceAtLeast(0L))
                }
                content = wordTimestampRegex.replace(rawContent, "").replace(Regex("\\s{2,}"), " ").trim()
                wordCount = content.split(Regex("\\s+")).count { it.isNotBlank() }
            } else {
                content = rawContent
                wordCount = 0
            }
            if (content.isEmpty()) continue

            for (m in matches) {
                val mins = m.groupValues[1].toLongOrNull() ?: continue
                val secs = m.groupValues[2].toLongOrNull() ?: continue
                val fracRaw = m.groupValues.getOrNull(3).orEmpty()
                val millis = when (fracRaw.length) {
                    0 -> 0L
                    1 -> (fracRaw.toLongOrNull() ?: 0L) * 100L
                    2 -> (fracRaw.toLongOrNull() ?: 0L) * 10L
                    else -> fracRaw.take(3).toLongOrNull() ?: 0L
                }
                val lineTimeMs = (mins * 60_000L + secs * 1000L + millis - offsetMs).coerceAtLeast(0L)
                val wordTs: List<Long>? = when {
                    wordMatches.isEmpty() || wordCount <= 0 -> null
                    parsedWords.size == wordCount -> parsedWords.toList()
                    parsedWords.size == wordCount - 1 && !startsWithTag -> listOf(lineTimeMs) + parsedWords
                    else -> null
                }
                result.add(
                    LyricLine(
                        timeMs = lineTimeMs,
                        text = content,
                        wordTimestampsMs = wordTs
                    )
                )
            }
        }
        return result.sortedBy { it.timeMs }
    }

    suspend fun translateLyricsToRussian(
        context: Context,
        artist: String,
        title: String,
        lines: List<String>
    ): List<String>? = withContext(Dispatchers.IO) {
        if (lines.isEmpty()) return@withContext emptyList()
        val cacheKey = "${artist.trim().lowercase(Locale.ROOT)}::${title.trim().lowercase(Locale.ROOT)}"
        val prefs = context.getSharedPreferences(TRANSLATION_CACHE_PREFS, Context.MODE_PRIVATE)
        prefs.getString(cacheKey, null)?.let { cachedJson ->
            runCatching {
                val arr = JSONArray(cachedJson)
                if (arr.length() == lines.size) {
                    return@withContext List(arr.length()) { idx -> arr.optString(idx, "") }
                }
            }
        }

        val translated = MutableList(lines.size) { "" }
        val nonBlankIndices = lines.indices.filter { lines[it].isNotBlank() }
        if (nonBlankIndices.isEmpty()) return@withContext translated

        val batches = mutableListOf<List<Int>>()
        var currentBatch = mutableListOf<Int>()
        var currentChars = 0
        for (idx in nonBlankIndices) {
            val lineLen = lines[idx].trim().length + 1
            if (currentBatch.isNotEmpty() && (currentBatch.size >= 18 || currentChars + lineLen > 1100)) {
                batches.add(currentBatch)
                currentBatch = mutableListOf()
                currentChars = 0
            }
            currentBatch.add(idx)
            currentChars += lineLen
        }
        if (currentBatch.isNotEmpty()) batches.add(currentBatch)

        var anySuccess = false
        for (batch in batches) {
            val joined = batch.joinToString("\n") { lines[it].trim() }
            val batchResult = runCatching {
                val encoded = URLEncoder.encode(joined, "UTF-8")
                val body = httpGet(
                    urlString = "https://translate.googleapis.com/translate_a/single?client=gtx&sl=auto&tl=ru&dt=t&q=$encoded",
                    timeoutMs = 7000,
                    userAgent = "Mozilla/5.0"
                ) ?: return@runCatching null
                val outer = JSONArray(body)
                val segs = outer.optJSONArray(0) ?: return@runCatching null
                val combined = buildString {
                    for (i in 0 until segs.length()) {
                        val seg = segs.optJSONArray(i) ?: continue
                        append(seg.optString(0, ""))
                    }
                }
                combined.split('\n').map { it.trim() }
            }.getOrNull() ?: continue

            anySuccess = true
            batch.forEachIndexed { localIdx, origIdx ->
                translated[origIdx] = batchResult.getOrNull(localIdx).orEmpty()
            }
        }

        if (!anySuccess) return@withContext null

        runCatching {
            val editor = prefs.edit()
            if (prefs.all.size >= 80) {
                val toRemove = prefs.all.keys.take(40)
                toRemove.forEach { editor.remove(it) }
            }
            val arr = JSONArray()
            translated.forEach { arr.put(it) }
            editor.putString(cacheKey, arr.toString()).apply()
        }
        translated
    }

    companion object {
        private const val TRANSLATION_CACHE_PREFS = "tg_wave_lyrics_ru_cache"

        fun needsRussianTranslation(lyrics: TrackLyrics?): Boolean {
            if (lyrics == null || lyrics.isInstrumental) return false
            val texts = if (lyrics.syncedLines.isNotEmpty()) lyrics.syncedLines.map { it.text } else lyrics.plainLines
            if (texts.isEmpty()) return false
            var totalLetters = 0
            var cyrillicLetters = 0
            for (line in texts) {
                for (ch in line) {
                    if (ch.isLetter()) {
                        totalLetters++
                        if (ch in 'А'..'я' || ch == 'ё' || ch == 'Ё') {
                            cyrillicLetters++
                        }
                    }
                }
            }
            return totalLetters >= 20 && (cyrillicLetters.toFloat() / totalLetters.toFloat()) < 0.35f
        }
    }

    private fun lyricsArtistMatches(candArtist: String, targetArtist: String): Boolean {
        val a = normalize(candArtist)
        val b = normalize(targetArtist)
        if (a.isBlank() || b.isBlank()) return false
        if (a == b) return true
        if (minOf(a.length, b.length) >= 3 && (a.contains(b) || b.contains(a))) return true
        val ta = a.split(' ').filter { it.length >= 2 }.toSet()
        val tb = b.split(' ').filter { it.length >= 2 }.toSet()
        if (ta.isNotEmpty() && tb.isNotEmpty()) {
            val inter = ta.count { it in tb }
            if ((2f * inter) / (ta.size + tb.size) >= 0.62f) return true
        }
        val aLat = if (hasCyrillic(a)) transliterateCyrillicToLatin(a) else a
        val bLat = if (hasCyrillic(b)) transliterateCyrillicToLatin(b) else b
        if (aLat == bLat || (minOf(aLat.length, bLat.length) >= 3 && (aLat.contains(bLat) || bLat.contains(aLat)))) {
            return true
        }
        if (isConsonantAbbreviationMatch(a, b)) return true
        if (isConsonantAbbreviationMatch(aLat, bLat)) return true
        return false
    }

    private fun isConsonantAbbreviationMatch(a: String, b: String): Boolean {
        val vowels = setOf('а', 'е', 'ё', 'и', 'о', 'у', 'ы', 'э', 'ю', 'я', 'ь', 'ъ', 'й', 'a', 'e', 'i', 'o', 'u', 'y')
        val shorter = if (a.length <= b.length) a else b
        val longer = if (a.length <= b.length) b else a
        val shortLetters = shorter.filter { it.isLetter() }
        if (shortLetters.length !in 3..6) return false
        // Must be pure consonants (abbreviation like "плм" or "тдд")
        if (shortLetters.any { it in vowels }) return false
        val longWords = longer.split(' ').filter { it.isNotBlank() }
        // Exact word-initial acronym match (e.g. "тдд" <-> "три дня дождя")
        if (longWords.size >= 2) {
            val initials = longWords.mapNotNull { it.firstOrNull { ch -> ch.isLetter() } }.joinToString("")
            if (initials == shortLetters) return true
        }
        // Consonant skeleton prefix / subsequence match (e.g. "плм" <-> "полматери" -> "плмтр")
        val longSkeleton = longer.filter { it.isLetter() && it !in vowels }
        if (longSkeleton.startsWith(shortLetters)) return true
        var si = 0
        for (ch in longSkeleton) {
            if (ch == shortLetters[si]) si++
            if (si == shortLetters.length) return true
        }
        return false
    }

    private fun hasCyrillic(text: String): Boolean = text.any { it in 'А'..'я' || it == 'ё' || it == 'Ё' }

    private fun transliterateCyrillicToLatin(input: String): String {
        val map = mapOf(
            'а' to "a", 'б' to "b", 'в' to "v", 'г' to "g", 'д' to "d", 'е' to "e", 'ё' to "yo",
            'ж' to "zh", 'з' to "z", 'и' to "i", 'й' to "y", 'к' to "k", 'л' to "l", 'м' to "m",
            'н' to "n", 'о' to "o", 'п' to "p", 'р' to "r", 'с' to "s", 'т' to "t", 'у' to "u",
            'ф' to "f", 'х' to "kh", 'ц' to "ts", 'ч' to "ch", 'ш' to "sh", 'щ' to "shch",
            'ъ' to "", 'ы' to "y", 'ь' to "", 'э' to "e", 'ю' to "yu", 'я' to "ya"
        )
        return buildString(input.length * 2) {
            for (ch in input.lowercase(Locale.ROOT)) append(map[ch] ?: ch.toString())
        }
    }

    private fun normalize(input: String): String {
        return input.lowercase(Locale.ROOT)
            .replace('ё', 'е')
            .replace(Regex("\\([^)]*\\)|\\[[^\\]]*\\]"), " ")
            .replace(Regex("[^\\p{L}\\p{Nd}]+"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    private fun stripBrackets(text: String): String {
        return text.replace(Regex("\\([^)]*\\)|\\[[^\\]]*\\]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    private fun httpGet(
        urlString: String,
        timeoutMs: Int = 6000,
        userAgent: String = "VolnaStats/1.2 (https://github.com/good-mood08/volna-stats)"
    ): String? {
        val conn = (URL(urlString).openConnection() as? HttpURLConnection) ?: return null
        return try {
            conn.requestMethod = "GET"
            conn.connectTimeout = timeoutMs
            conn.readTimeout = timeoutMs + 1000
            conn.setRequestProperty("User-Agent", userAgent)
            if (conn.responseCode !in 200..299) return null
            conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }
}
