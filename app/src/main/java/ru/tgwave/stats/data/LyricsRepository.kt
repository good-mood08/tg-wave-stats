package ru.tgwave.stats.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale
import kotlin.math.abs

data class LyricLine(
    val timeMs: Long,
    val text: String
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
    val durationSec: Int?
)

class LyricsRepository(private val db: StatsDatabaseHelper) {

    private val lrcTimestampRegex = Regex("\\[(\\d{1,3}):(\\d{2})(?:[.:](\\d{1,3}))?]")

    suspend fun getLyrics(
        artist: String,
        title: String,
        durationMs: Long = 0L,
        forceRefresh: Boolean = false
    ): TrackLyrics? = withContext(Dispatchers.IO) {
        val cleanArtist = artist.trim()
        val cleanTitle = title.trim()
        if (cleanTitle.isBlank()) return@withContext null

        val lookupKey = "${cleanArtist.lowercase(Locale.ROOT)}::${cleanTitle.lowercase(Locale.ROOT)}"
        if (!forceRefresh) {
            val cached = db.getCachedLyrics(lookupKey)
            if (cached != null) {
                val artistValid = cleanArtist.isBlank() || cleanArtist == "Неизвестный артист" ||
                    cached.artistName.isNullOrBlank() || lyricsArtistMatches(cached.artistName, cleanArtist)
                if (artistValid) {
                    return@withContext recordToTrackLyrics(cached, cleanArtist, cleanTitle)
                }
            }
        }

        val durationSec = if (durationMs > 10_000L) (durationMs / 1000L).toInt() else null

        // 1. Exact /api/get lookup
        val exactObj = fetchExact(cleanArtist, cleanTitle, durationSec)
        if (exactObj != null && (!exactObj.optString("syncedLyrics").isNullOrBlank() ||
                !exactObj.optString("plainLyrics").isNullOrBlank() ||
                exactObj.optBoolean("instrumental", false))
        ) {
            val exactArtist = exactObj.optString("artistName", "")
            if (cleanArtist.isBlank() || cleanArtist == "Неизвестный артист" ||
                exactArtist.isBlank() || lyricsArtistMatches(exactArtist, cleanArtist)
            ) {
                val saved = saveRecord(lookupKey, exactObj, cleanArtist, cleanTitle)
                return@withContext recordToTrackLyrics(saved, cleanArtist, cleanTitle)
            }
        }

        // 2. Fallback /api/search lookup (STRICT artist match + Latin translit query)
        val latTitle = if (hasCyrillic(cleanTitle)) transliterateCyrillicToLatin(cleanTitle) else null
        val queries = linkedSetOf(
            "$cleanArtist $cleanTitle".trim(),
            "${stripBrackets(cleanArtist)} ${stripBrackets(cleanTitle)}".trim(),
            latTitle?.let { "$cleanArtist $it".trim() }.orEmpty(),
            stripBrackets(cleanTitle).trim()
        ).filter { it.isNotBlank() }

        for (q in queries) {
            val arr = fetchSearchArray(q) ?: continue
            val best = pickBestSearchItem(arr, cleanArtist, cleanTitle, durationSec)
            if (best != null) {
                val saved = saveRecord(lookupKey, best, cleanArtist, cleanTitle)
                return@withContext recordToTrackLyrics(saved, cleanArtist, cleanTitle)
            }
        }

        null
    }

    suspend fun findLyricsSnippet(rawArtist: String, rawTitle: String): String? = withContext(Dispatchers.IO) {
        val cleanArtist = rawArtist.trim().takeUnless { it == "Неизвестный артист" }.orEmpty()
        val cleanTitle = rawTitle.trim()
        if (cleanTitle.isBlank() && cleanArtist.isBlank()) return@withContext null

        val lookupKey = "${rawArtist.trim().lowercase(Locale.ROOT)}::${cleanTitle.lowercase(Locale.ROOT)}"
        db.getCachedLyrics(lookupKey)?.let { cached ->
            val ok = cleanArtist.isBlank() || cached.artistName.isNullOrBlank() ||
                lyricsArtistMatches(cached.artistName, cleanArtist)
            if (ok) extractCleanSnippet(cached.plainLyrics, cached.syncedLrc)?.let { return@withContext it }
        }

        val queries = linkedSetOf(
            "$cleanArtist $cleanTitle".trim(),
            stripBrackets(cleanTitle).trim()
        ).filter { it.length >= 3 }

        for (q in queries) {
            val arr = fetchSearchArray(q) ?: continue
            val best = pickBestSearchItem(arr, rawArtist, cleanTitle, null) ?: continue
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
        if (q.length < 4) return@withContext emptyList()
        val arr = fetchSearchArray(q) ?: return@withContext emptyList()
        val seen = mutableSetOf<String>()
        val hits = mutableListOf<LyricsSearchHit>()
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val artist = obj.optString("artistName", "").trim()
            val track = obj.optString("trackName", "").trim()
            if (artist.isBlank() || track.isBlank()) continue
            val dedupKey = "${artist.lowercase(Locale.ROOT)}::${track.lowercase(Locale.ROOT)}"
            if (!seen.add(dedupKey)) continue
            hits.add(
                LyricsSearchHit(
                    artistName = artist,
                    trackName = track,
                    albumName = obj.optString("albumName", "").takeIf { it.isNotBlank() },
                    durationSec = obj.optDouble("duration", 0.0).toInt().takeIf { it > 0 }
                )
            )
            if (hits.size >= 5) break
        }
        hits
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
        durationSec: Int?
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

            if (normArtist.isNotBlank() && normArtist != "неизвестный артист") {
                if (!lyricsArtistMatches(candArtistRaw, targetArtist)) continue
                score += if (candArtist == normArtist) 3f else 2f
            } else {
                score += 1f
            }

            if (synced != null) score += 1.5f
            if (durationSec != null && durationSec > 0) {
                val candDur = obj.optDouble("duration", 0.0).toInt()
                if (candDur > 0 && abs(candDur - durationSec) <= 8) score += 1f
            }

            if (score > bestScore) {
                bestScore = score
                bestObj = obj
            }
        }
        return bestObj
    }

    private fun saveRecord(
        lookupKey: String,
        obj: JSONObject,
        fallbackArtist: String,
        fallbackTitle: String
    ): LyricsRecord {
        val syncedRaw = obj.optString("syncedLyrics", "").takeIf { it.isNotBlank() && it != "null" }
        val plainRaw = obj.optString("plainLyrics", "").takeIf { it.isNotBlank() && it != "null" }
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
            ?.lines()
            ?.map { it.trim() }
            ?.dropWhile { it.isEmpty() }
            ?.dropLastWhile { it.isEmpty() }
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
        for (rawLine in lrcText.lineSequence()) {
            val matches = lrcTimestampRegex.findAll(rawLine).toList()
            if (matches.isEmpty()) continue
            val content = rawLine.substring(matches.last().range.last + 1).trim()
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
                result.add(LyricLine(timeMs = mins * 60_000L + secs * 1000L + millis, text = content))
            }
        }
        return result.sortedBy { it.timeMs }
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
        if (hasCyrillic(b) && !hasCyrillic(a)) {
            val bLat = transliterateCyrillicToLatin(b)
            if (bLat == a || (minOf(a.length, bLat.length) >= 3 && (a.contains(bLat) || bLat.contains(a)))) return true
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

    private fun httpGet(urlString: String): String? {
        val conn = (URL(urlString).openConnection() as? HttpURLConnection) ?: return null
        return try {
            conn.requestMethod = "GET"
            conn.connectTimeout = 6000
            conn.readTimeout = 7000
            conn.setRequestProperty(
                "User-Agent",
                "TGWaveStats/1.1 (https://github.com/good-mood08/tg-wave-stats)"
            )
            if (conn.responseCode !in 200..299) return null
            conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }
}
