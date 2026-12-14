package ru.tgwave.stats.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import ru.tgwave.stats.domain.GenreMapper
import ru.tgwave.stats.domain.ListeningEvent
import ru.tgwave.stats.domain.TelegramMetadataCleaner
import ru.tgwave.stats.domain.YearMonthKey
import java.time.Instant
import java.time.ZoneId

data class EnrichmentRecord(
    val lookupKey: String,
    val canonicalArtist: String?,
    val canonicalTitle: String?,
    val genre: String,
    val coverUrl: String?,
    val artistImageUrl: String?,
    val releaseYear: Int? = null,
    val bpm: Int? = null,
    val updatedAt: Long
)

class StatsDatabaseHelper(context: Context) : SQLiteOpenHelper(
    context.applicationContext,
    DB_NAME,
    null,
    DB_VERSION
) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE $TABLE_EVENTS (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                title TEXT NOT NULL,
                primary_artist TEXT NOT NULL,
                artists_display TEXT NOT NULL,
                genre TEXT NOT NULL,
                duration_ms INTEGER NOT NULL,
                listened_ms INTEGER NOT NULL,
                played_at INTEGER NOT NULL,
                source_package TEXT NOT NULL,
                cover_url TEXT,
                artist_image_url TEXT,
                release_year INTEGER,
                bpm INTEGER,
                is_demo INTEGER NOT NULL DEFAULT 0
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX idx_events_played_at ON $TABLE_EVENTS(played_at DESC)")
        db.execSQL("CREATE INDEX idx_events_artist ON $TABLE_EVENTS(primary_artist)")
        db.execSQL("CREATE INDEX idx_events_demo ON $TABLE_EVENTS(is_demo)")

        db.execSQL(
            """
            CREATE TABLE $TABLE_CACHE (
                lookup_key TEXT PRIMARY KEY,
                canonical_artist TEXT,
                canonical_title TEXT,
                genre TEXT NOT NULL,
                cover_url TEXT,
                artist_image_url TEXT,
                release_year INTEGER,
                bpm INTEGER,
                updated_at INTEGER NOT NULL
            )
            """.trimIndent()
        )
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) {
            runCatching { db.execSQL("ALTER TABLE $TABLE_EVENTS ADD COLUMN release_year INTEGER") }
            runCatching { db.execSQL("ALTER TABLE $TABLE_CACHE ADD COLUMN release_year INTEGER") }
        }
        if (oldVersion < 3) {
            runCatching { db.execSQL("ALTER TABLE $TABLE_EVENTS ADD COLUMN bpm INTEGER") }
            runCatching { db.execSQL("ALTER TABLE $TABLE_CACHE ADD COLUMN bpm INTEGER") }
        }
    }

    fun insertEvent(event: ListeningEvent): Long {
        val values = ContentValues().apply {
            put("title", event.title)
            put("primary_artist", event.primaryArtist)
            put("artists_display", event.artistsDisplay)
            put("genre", event.genre)
            put("duration_ms", event.durationMs)
            put("listened_ms", event.listenedMs)
            put("played_at", event.playedAtEpochMs)
            put("source_package", event.sourcePackage)
            put("cover_url", event.coverUrl)
            put("artist_image_url", event.artistImageUrl)
            if (event.releaseYear != null) put("release_year", event.releaseYear) else putNull("release_year")
            if (event.bpm != null) put("bpm", event.bpm) else putNull("bpm")
            put("is_demo", if (event.isDemo) 1 else 0)
        }
        return writableDatabase.insert(TABLE_EVENTS, null, values)
    }

    fun insertEventsBatch(events: List<ListeningEvent>) {
        if (events.isEmpty()) return
        val db = writableDatabase
        db.beginTransaction()
        try {
            for (event in events) {
                val values = ContentValues().apply {
                    put("title", event.title)
                    put("primary_artist", event.primaryArtist)
                    put("artists_display", event.artistsDisplay)
                    put("genre", event.genre)
                    put("duration_ms", event.durationMs)
                    put("listened_ms", event.listenedMs)
                    put("played_at", event.playedAtEpochMs)
                    put("source_package", event.sourcePackage)
                    put("cover_url", event.coverUrl)
                    put("artist_image_url", event.artistImageUrl)
                    if (event.releaseYear != null) put("release_year", event.releaseYear) else putNull("release_year")
                    if (event.bpm != null) put("bpm", event.bpm) else putNull("bpm")
                    put("is_demo", if (event.isDemo) 1 else 0)
                }
                db.insert(TABLE_EVENTS, null, values)
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun updateEventListenedMs(eventId: Long, listenedMs: Long) {
        writableDatabase.execSQL(
            "UPDATE $TABLE_EVENTS SET listened_ms = MAX(listened_ms, ?), duration_ms = CASE WHEN duration_ms < ? THEN ? ELSE duration_ms END WHERE id = ?",
            arrayOf(listenedMs, listenedMs, listenedMs, eventId)
        )
    }

    fun findContinuableEvent(
        primaryArtist: String,
        title: String,
        playedAtEpochMs: Long,
        durationMs: Long,
        startPositionMs: Long
    ): Pair<Long, Long>? {
        val sql = """
            SELECT id, played_at, listened_ms, duration_ms
            FROM $TABLE_EVENTS
            WHERE is_demo = 0
              AND LOWER(primary_artist) = LOWER(?)
              AND LOWER(title) = LOWER(?)
            ORDER BY played_at DESC
            LIMIT 1
        """.trimIndent()
        readableDatabase.rawQuery(sql, arrayOf(primaryArtist, title)).use { cursor ->
            if (!cursor.moveToFirst()) return null
            val id = cursor.getLong(0)
            val prevPlayedAt = cursor.getLong(1)
            val prevListenedMs = cursor.getLong(2)
            val prevDurationMs = cursor.getLong(3)

            val prevEndMs = prevPlayedAt + prevListenedMs
            val gapMs = playedAtEpochMs - prevEndMs
            val effectiveDur = maxOf(durationMs, prevDurationMs, 30_000L)

            val isMidTrackResume = startPositionMs > 4_000L &&
                gapMs in -30_000L..120_000L &&
                prevListenedMs < (effectiveDur * 0.92).toLong()
            val isIncompleteFragmentResume = gapMs in -30_000L..60_000L &&
                prevListenedMs < (effectiveDur * 0.70).toLong()

            return if (isMidTrackResume || isIncompleteFragmentResume) {
                id to prevListenedMs
            } else {
                null
            }
        }
    }

    fun deduplicateAdjacentFragmentedPlays(): Int {
        val db = writableDatabase
        val chronological = db.query(
            TABLE_EVENTS,
            null,
            "is_demo = 0",
            null,
            null,
            null,
            "played_at ASC",
            null
        ).use { readEventsCursor(it) }

        if (chronological.size < 2) return 0

        var removedCount = 0
        val lastByTrack = mutableMapOf<String, ListeningEvent>()

        db.beginTransaction()
        try {
            for (next in chronological) {
                val trackKey = "${next.primaryArtist.lowercase()}::${next.title.lowercase()}"
                val prev = lastByTrack[trackKey]
                if (prev != null) {
                    val gapMs = next.playedAtEpochMs - (prev.playedAtEpochMs + prev.listenedMs)
                    val effectiveDur = maxOf(prev.durationMs, next.durationMs, 30_000L)
                    if (gapMs in -30_000L..60_000L && prev.listenedMs < (effectiveDur * 0.70).toLong()) {
                        val maxDur = maxOf(prev.durationMs, next.durationMs)
                        val mergedListened = (prev.listenedMs + next.listenedMs).let { total ->
                            if (maxDur > 0L) total.coerceAtMost(maxDur + 10_000L) else total
                        }
                        val mergedDur = maxOf(maxDur, mergedListened)
                        val bestCover = pickBetterArtworkUrl(prev.coverUrl, next.coverUrl)
                        val bestArtistImg = pickBetterArtworkUrl(prev.artistImageUrl, next.artistImageUrl)
                        val bestYear = prev.releaseYear ?: next.releaseYear
                        val bestBpm = prev.bpm ?: next.bpm

                        val values = ContentValues().apply {
                            put("listened_ms", mergedListened)
                            put("duration_ms", mergedDur)
                            if (bestCover != null) put("cover_url", bestCover)
                            if (bestArtistImg != null) put("artist_image_url", bestArtistImg)
                            if (bestYear != null) put("release_year", bestYear)
                            if (bestBpm != null) put("bpm", bestBpm)
                        }
                        db.update(TABLE_EVENTS, values, "id = ?", arrayOf(prev.id.toString()))
                        db.delete(TABLE_EVENTS, "id = ?", arrayOf(next.id.toString()))
                        lastByTrack[trackKey] = prev.copy(
                            listenedMs = mergedListened,
                            durationMs = mergedDur,
                            coverUrl = bestCover,
                            artistImageUrl = bestArtistImg,
                            releaseYear = bestYear,
                            bpm = bestBpm
                        )
                        removedCount++
                        continue
                    }
                }
                lastByTrack[trackKey] = next
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        return removedCount
    }

    private fun pickBetterArtworkUrl(first: String?, second: String?): String? {
        val candidates = listOfNotNull(
            first?.takeIf { it.isNotBlank() },
            second?.takeIf { it.isNotBlank() }
        )
        return candidates.firstOrNull { it.startsWith("http", ignoreCase = true) }
            ?: candidates.firstOrNull()
    }

    fun updateEventsEnrichment(
        primaryArtist: String,
        title: String,
        genre: String,
        coverUrl: String?,
        artistImageUrl: String?,
        canonicalArtist: String? = null,
        canonicalTitle: String? = null,
        releaseYear: Int? = null,
        bpm: Int? = null
    ) {
        val db = writableDatabase
        val shouldResolveUnknown = primaryArtist == "Неизвестный артист" && !canonicalArtist.isNullOrBlank()
        val resolvedPrimary = if (shouldResolveUnknown) {
            TelegramMetadataCleaner.extractPrimaryArtist(canonicalArtist!!)
        } else {
            null
        }

        val values = ContentValues().apply {
            put("genre", genre)
            if (!coverUrl.isNullOrBlank()) {
                // Replace low-res local file:// thumbnails with crisp remote HD artwork
                put("cover_url", coverUrl)
            }
            if (!artistImageUrl.isNullOrBlank()) {
                put("artist_image_url", artistImageUrl)
            }
            if (releaseYear != null) {
                put("release_year", releaseYear)
            }
            if (bpm != null) {
                put("bpm", bpm)
            }
            if (shouldResolveUnknown && resolvedPrimary != null) {
                put("primary_artist", resolvedPrimary)
                put("artists_display", canonicalArtist)
                if (!canonicalTitle.isNullOrBlank()) {
                    put("title", canonicalTitle)
                }
            }
        }
        db.update(
            TABLE_EVENTS,
            values,
            "LOWER(primary_artist) = LOWER(?) AND LOWER(title) = LOWER(?)",
            arrayOf(primaryArtist, title)
        )

        val fallbackImg = artistImageUrl?.takeIf { it.startsWith("http", ignoreCase = true) }
        if (coverUrl.isNullOrBlank() && fallbackImg != null) {
            db.execSQL(
                "UPDATE $TABLE_EVENTS SET cover_url = ? WHERE (cover_url IS NULL OR cover_url LIKE 'file:%') AND LOWER(primary_artist) = LOWER(?) AND LOWER(title) = LOWER(?)",
                arrayOf(fallbackImg, resolvedPrimary ?: primaryArtist, canonicalTitle ?: title)
            )
        }
    }

    fun getAllEvents(limit: Int? = null): List<ListeningEvent> {
        val limitClause = limit?.toString()
        return readableDatabase.query(
            TABLE_EVENTS,
            null,
            null,
            null,
            null,
            null,
            "played_at DESC",
            limitClause
        ).use { readEventsCursor(it) }
    }

    private fun readEventsCursor(cursor: android.database.Cursor): List<ListeningEvent> {
        val list = mutableListOf<ListeningEvent>()
        val idIdx = cursor.getColumnIndexOrThrow("id")
        val titleIdx = cursor.getColumnIndexOrThrow("title")
        val primaryIdx = cursor.getColumnIndexOrThrow("primary_artist")
        val displayIdx = cursor.getColumnIndexOrThrow("artists_display")
        val genreIdx = cursor.getColumnIndexOrThrow("genre")
        val durIdx = cursor.getColumnIndexOrThrow("duration_ms")
        val listenedIdx = cursor.getColumnIndexOrThrow("listened_ms")
        val playedIdx = cursor.getColumnIndexOrThrow("played_at")
        val pkgIdx = cursor.getColumnIndexOrThrow("source_package")
        val coverIdx = cursor.getColumnIndexOrThrow("cover_url")
        val artistImgIdx = cursor.getColumnIndexOrThrow("artist_image_url")
        val releaseYearIdx = cursor.getColumnIndexOrThrow("release_year")
        val bpmIdx = cursor.getColumnIndexOrThrow("bpm")
        val demoIdx = cursor.getColumnIndexOrThrow("is_demo")

        while (cursor.moveToNext()) {
            list.add(
                ListeningEvent(
                    id = cursor.getLong(idIdx),
                    title = cursor.getString(titleIdx),
                    primaryArtist = cursor.getString(primaryIdx),
                    artistsDisplay = cursor.getString(displayIdx),
                    genre = cursor.getString(genreIdx),
                    durationMs = cursor.getLong(durIdx),
                    listenedMs = cursor.getLong(listenedIdx),
                    playedAtEpochMs = cursor.getLong(playedIdx),
                    sourcePackage = cursor.getString(pkgIdx),
                    coverUrl = cursor.getString(coverIdx),
                    artistImageUrl = cursor.getString(artistImgIdx),
                    releaseYear = if (!cursor.isNull(releaseYearIdx)) cursor.getInt(releaseYearIdx) else null,
                    bpm = if (!cursor.isNull(bpmIdx)) cursor.getInt(bpmIdx) else null,
                    isDemo = cursor.getInt(demoIdx) == 1
                )
            )
        }
        return list
    }

    fun getDistinctTracksNeedingEnrichment(maxItems: Int = 60): List<Pair<String, String>> {
        val result = mutableListOf<Pair<String, String>>()
        val sql = """
            SELECT DISTINCT primary_artist, title
            FROM $TABLE_EVENTS
            WHERE primary_artist = 'Неизвестный артист'
               OR cover_url IS NULL
               OR cover_url LIKE 'file:%'
               OR artist_image_url IS NULL
               OR release_year IS NULL
               OR genre = ?
            ORDER BY played_at DESC
            LIMIT ?
        """.trimIndent()
        readableDatabase.rawQuery(sql, arrayOf(GenreMapper.DEFAULT_TG_GENRE, maxItems.toString())).use { c ->
            while (c.moveToNext()) {
                result.add(c.getString(0) to c.getString(1))
            }
        }
        return result
    }

    fun getAllDistinctTracks(maxItems: Int = 120): List<Pair<String, String>> {
        val result = mutableListOf<Pair<String, String>>()
        val sql = """
            SELECT DISTINCT primary_artist, title
            FROM $TABLE_EVENTS
            ORDER BY played_at DESC
            LIMIT ?
        """.trimIndent()
        readableDatabase.rawQuery(sql, arrayOf(maxItems.toString())).use { c ->
            while (c.moveToNext()) {
                result.add(c.getString(0) to c.getString(1))
            }
        }
        return result
    }

    fun getAvailableYearMonths(zoneId: ZoneId = ZoneId.systemDefault()): List<YearMonthKey> {
        val keys = linkedSetOf<YearMonthKey>()
        readableDatabase.query(
            TABLE_EVENTS,
            arrayOf("played_at"),
            null,
            null,
            null,
            null,
            "played_at DESC"
        ).use { cursor ->
            while (cursor.moveToNext()) {
                val zdt = Instant.ofEpochMilli(cursor.getLong(0)).atZone(zoneId)
                keys.add(YearMonthKey(zdt.year, zdt.monthValue))
            }
        }
        return keys.toList()
    }

    fun getCachedEnrichment(lookupKey: String): EnrichmentRecord? {
        readableDatabase.query(
            TABLE_CACHE,
            null,
            "lookup_key = ?",
            arrayOf(lookupKey),
            null,
            null,
            null
        ).use { cursor ->
            if (!cursor.moveToFirst()) return null
            val ryIdx = cursor.getColumnIndexOrThrow("release_year")
            val bpmIdx = cursor.getColumnIndexOrThrow("bpm")
            return EnrichmentRecord(
                lookupKey = cursor.getString(cursor.getColumnIndexOrThrow("lookup_key")),
                canonicalArtist = cursor.getString(cursor.getColumnIndexOrThrow("canonical_artist")),
                canonicalTitle = cursor.getString(cursor.getColumnIndexOrThrow("canonical_title")),
                genre = cursor.getString(cursor.getColumnIndexOrThrow("genre")),
                coverUrl = cursor.getString(cursor.getColumnIndexOrThrow("cover_url")),
                artistImageUrl = cursor.getString(cursor.getColumnIndexOrThrow("artist_image_url")),
                releaseYear = if (!cursor.isNull(ryIdx)) cursor.getInt(ryIdx) else null,
                bpm = if (!cursor.isNull(bpmIdx)) cursor.getInt(bpmIdx) else null,
                updatedAt = cursor.getLong(cursor.getColumnIndexOrThrow("updated_at"))
            )
        }
    }

    fun putCachedEnrichment(record: EnrichmentRecord) {
        val values = ContentValues().apply {
            put("lookup_key", record.lookupKey)
            put("canonical_artist", record.canonicalArtist)
            put("canonical_title", record.canonicalTitle)
            put("genre", record.genre)
            put("cover_url", record.coverUrl)
            put("artist_image_url", record.artistImageUrl)
            if (record.releaseYear != null) put("release_year", record.releaseYear) else putNull("release_year")
            if (record.bpm != null) put("bpm", record.bpm) else putNull("bpm")
            put("updated_at", record.updatedAt)
        }
        writableDatabase.insertWithOnConflict(TABLE_CACHE, null, values, SQLiteDatabase.CONFLICT_REPLACE)
    }

    fun deleteDemoEvents(): Int {
        return writableDatabase.delete(TABLE_EVENTS, "is_demo = 1", null)
    }

    fun deleteAllEvents() {
        writableDatabase.delete(TABLE_EVENTS, null, null)
        writableDatabase.delete(TABLE_CACHE, null, null)
    }

    companion object {
        private const val DB_NAME = "tg_wave_stats.db"
        private const val DB_VERSION = 3
        private const val TABLE_EVENTS = "listening_events"
        private const val TABLE_CACHE = "enrichment_cache"
    }
}
