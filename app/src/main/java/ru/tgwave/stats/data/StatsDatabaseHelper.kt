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
import java.util.Locale

data class EnrichmentRecord(
    val lookupKey: String,
    val canonicalArtist: String?,
    val canonicalTitle: String?,
    val genre: String,
    val coverUrl: String?,
    val artistImageUrl: String?,
    val releaseYear: Int? = null,
    val bpm: Int? = null,
    val isVerified: Boolean = false,
    val updatedAt: Long
)

data class LyricsRecord(
    val lookupKey: String,
    val trackName: String?,
    val artistName: String?,
    val syncedLrc: String?,
    val plainLyrics: String?,
    val isInstrumental: Boolean,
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
                is_demo INTEGER NOT NULL DEFAULT 0,
                manual_override INTEGER NOT NULL DEFAULT 0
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
                is_verified INTEGER NOT NULL DEFAULT 0,
                updated_at INTEGER NOT NULL
            )
            """.trimIndent()
        )

        createLyricsTable(db)
    }

    private fun createLyricsTable(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS $TABLE_LYRICS (
                lookup_key TEXT PRIMARY KEY,
                track_name TEXT,
                artist_name TEXT,
                synced_lrc TEXT,
                plain_lyrics TEXT,
                is_instrumental INTEGER NOT NULL DEFAULT 0,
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
        if (oldVersion < 4) {
            runCatching { db.execSQL("ALTER TABLE $TABLE_EVENTS ADD COLUMN manual_override INTEGER NOT NULL DEFAULT 0") }
            runCatching { db.execSQL("ALTER TABLE $TABLE_CACHE ADD COLUMN is_verified INTEGER NOT NULL DEFAULT 0") }
            runCatching { createLyricsTable(db) }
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

    private fun normForMatch(s: String): String =
        s.trim().lowercase(Locale.ROOT).replace('ё', 'е')

    private fun findMatchingEventIds(
        db: SQLiteDatabase,
        artist: String,
        title: String,
        onlyNonManual: Boolean
    ): List<Long> {
        val targetArtist = normForMatch(artist)
        val targetTitle = normForMatch(title)
        val sql = if (onlyNonManual) {
            "SELECT id, primary_artist, artists_display, title FROM $TABLE_EVENTS WHERE manual_override = 0"
        } else {
            "SELECT id, primary_artist, artists_display, title FROM $TABLE_EVENTS"
        }
        val ids = mutableListOf<Long>()
        db.rawQuery(sql, null).use { c ->
            while (c.moveToNext()) {
                val id = c.getLong(0)
                val rowPrimary = normForMatch(c.getString(1).orEmpty())
                val rowDisplay = normForMatch(c.getString(2).orEmpty())
                val rowTitle = normForMatch(c.getString(3).orEmpty())
                if (rowTitle == targetTitle && (rowPrimary == targetArtist || rowDisplay == targetArtist)) {
                    ids.add(id)
                }
            }
        }
        return ids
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
        bpm: Int? = null,
        forceCanonicalUpdate: Boolean = false,
        allowManualOverrideRefresh: Boolean = false
    ) {
        val db = writableDatabase
        val matchedIds = findMatchingEventIds(
            db = db,
            artist = primaryArtist,
            title = title,
            onlyNonManual = !allowManualOverrideRefresh
        )
        if (matchedIds.isEmpty()) return

        val shouldApplyCanonical = (primaryArtist == "Неизвестный артист" || forceCanonicalUpdate) &&
            !canonicalArtist.isNullOrBlank() &&
            (!canonicalTitle.isNullOrBlank() || primaryArtist == "Неизвестный артист")
        val resolvedPrimary = if (shouldApplyCanonical) {
            TelegramMetadataCleaner.extractPrimaryArtist(canonicalArtist!!)
        } else {
            null
        }

        val values = ContentValues().apply {
            put("genre", genre)
            if (!coverUrl.isNullOrBlank()) {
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
            if (shouldApplyCanonical && resolvedPrimary != null) {
                put("primary_artist", resolvedPrimary)
                put("artists_display", canonicalArtist)
                if (!canonicalTitle.isNullOrBlank()) {
                    put("title", canonicalTitle)
                }
            } else if (!canonicalTitle.isNullOrBlank() &&
                !canonicalTitle.equals(title, ignoreCase = true) &&
                TelegramMetadataCleaner.stripLeadingArtistFromTitle(title, primaryArtist)
                    .equals(canonicalTitle, ignoreCase = true)
            ) {
                put("title", canonicalTitle)
            }
        }
        val idList = matchedIds.joinToString(",")
        db.update(TABLE_EVENTS, values, "id IN ($idList)", null)

        val fallbackImg = artistImageUrl?.takeIf { it.startsWith("http", ignoreCase = true) }
        if (coverUrl.isNullOrBlank() && fallbackImg != null) {
            db.execSQL(
                "UPDATE $TABLE_EVENTS SET cover_url = ? WHERE id IN ($idList) AND (cover_url IS NULL OR cover_url LIKE 'file:%')",
                arrayOf(fallbackImg)
            )
        }
    }

    fun applyManualTrackOverride(
        oldPrimaryArtist: String,
        oldTitle: String,
        newArtist: String,
        newTitle: String,
        newGenre: String,
        newReleaseYear: Int?,
        coverUrl: String? = null,
        artistImageUrl: String? = null,
        bpm: Int? = null
    ) {
        val db = writableDatabase
        val cleanArtist = newArtist.trim()
        val cleanTitle = newTitle.trim()
        val newPrimary = TelegramMetadataCleaner.extractPrimaryArtist(cleanArtist)
        val matchedIds = findMatchingEventIds(
            db = db,
            artist = oldPrimaryArtist,
            title = oldTitle,
            onlyNonManual = false
        )
        val values = ContentValues().apply {
            put("primary_artist", newPrimary)
            put("artists_display", cleanArtist)
            put("title", cleanTitle)
            put("genre", newGenre.trim().ifBlank { GenreMapper.DEFAULT_TG_GENRE })
            if (newReleaseYear != null && newReleaseYear in 1900..2035) {
                put("release_year", newReleaseYear)
            } else {
                putNull("release_year")
            }
            if (!coverUrl.isNullOrBlank()) put("cover_url", coverUrl)
            if (!artistImageUrl.isNullOrBlank()) put("artist_image_url", artistImageUrl)
            if (bpm != null) put("bpm", bpm)
            put("manual_override", 1)
        }
        if (matchedIds.isNotEmpty()) {
            val idList = matchedIds.joinToString(",")
            db.update(TABLE_EVENTS, values, "id IN ($idList)", null)
        }
        val newLookupKey = "${newPrimary.lowercase(Locale.ROOT)}::${cleanTitle.lowercase(Locale.ROOT)}"
        val oldLookupKey = "${oldPrimaryArtist.trim().lowercase(Locale.ROOT)}::${oldTitle.trim().lowercase(Locale.ROOT)}"
        val record = EnrichmentRecord(
            lookupKey = newLookupKey,
            canonicalArtist = cleanArtist,
            canonicalTitle = cleanTitle,
            genre = newGenre.trim().ifBlank { GenreMapper.DEFAULT_TG_GENRE },
            coverUrl = coverUrl,
            artistImageUrl = artistImageUrl,
            releaseYear = newReleaseYear?.takeIf { it in 1900..2035 },
            bpm = bpm,
            isVerified = true,
            updatedAt = System.currentTimeMillis()
        )
        putCachedEnrichment(record)
        if (oldLookupKey != newLookupKey) {
            putCachedEnrichment(record.copy(lookupKey = oldLookupKey))
        }
    }

    fun markTrackAsVerified(primaryArtist: String, title: String) {
        val db = writableDatabase
        val matchedIds = findMatchingEventIds(
            db = db,
            artist = primaryArtist,
            title = title,
            onlyNonManual = false
        )
        if (matchedIds.isEmpty()) return
        val values = ContentValues().apply { put("manual_override", 1) }
        db.update(TABLE_EVENTS, values, "id IN (${matchedIds.joinToString(",")})", null)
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
            WHERE manual_override = 0
              AND (primary_artist = 'Неизвестный артист'
                OR cover_url IS NULL
                OR cover_url LIKE 'file:%'
                OR artist_image_url IS NULL
                OR release_year IS NULL
                OR genre = ?)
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

    fun getAllDistinctTracks(maxItems: Int = 250): List<Pair<String, String>> {
        val result = mutableListOf<Pair<String, String>>()
        val sql = """
            SELECT DISTINCT primary_artist, title
            FROM $TABLE_EVENTS
            WHERE manual_override = 0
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

    fun getUnresolvedTracksForManualReview(maxItems: Int = 40): List<UnresolvedTrackItem> {
        val result = mutableListOf<UnresolvedTrackItem>()
        val sql = """
            SELECT primary_artist, title, MAX(genre), MAX(release_year),
                   MAX(CASE WHEN cover_url LIKE 'http%' THEN 1 ELSE 0 END)
            FROM $TABLE_EVENTS
            WHERE manual_override = 0
              AND (primary_artist = 'Неизвестный артист'
                OR release_year IS NULL
                OR genre = ?)
            GROUP BY LOWER(primary_artist), LOWER(title)
            ORDER BY MAX(played_at) DESC
            LIMIT ?
        """.trimIndent()
        readableDatabase.rawQuery(sql, arrayOf(GenreMapper.DEFAULT_TG_GENRE, maxItems.toString())).use { c ->
            while (c.moveToNext()) {
                result.add(
                    UnresolvedTrackItem(
                        primaryArtist = c.getString(0),
                        title = c.getString(1),
                        genre = c.getString(2).orEmpty(),
                        releaseYear = if (!c.isNull(3)) c.getInt(3) else null,
                        hasCover = c.getInt(4) == 1
                    )
                )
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
            val verIdx = cursor.getColumnIndex("is_verified")
            return EnrichmentRecord(
                lookupKey = cursor.getString(cursor.getColumnIndexOrThrow("lookup_key")),
                canonicalArtist = cursor.getString(cursor.getColumnIndexOrThrow("canonical_artist")),
                canonicalTitle = cursor.getString(cursor.getColumnIndexOrThrow("canonical_title")),
                genre = cursor.getString(cursor.getColumnIndexOrThrow("genre")),
                coverUrl = cursor.getString(cursor.getColumnIndexOrThrow("cover_url")),
                artistImageUrl = cursor.getString(cursor.getColumnIndexOrThrow("artist_image_url")),
                releaseYear = if (!cursor.isNull(ryIdx)) cursor.getInt(ryIdx) else null,
                bpm = if (!cursor.isNull(bpmIdx)) cursor.getInt(bpmIdx) else null,
                isVerified = verIdx >= 0 && cursor.getInt(verIdx) == 1,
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
            put("is_verified", if (record.isVerified) 1 else 0)
            put("updated_at", record.updatedAt)
        }
        writableDatabase.insertWithOnConflict(TABLE_CACHE, null, values, SQLiteDatabase.CONFLICT_REPLACE)
    }

    fun getCachedLyrics(lookupKey: String): LyricsRecord? {
        readableDatabase.query(
            TABLE_LYRICS,
            null,
            "lookup_key = ?",
            arrayOf(lookupKey),
            null,
            null,
            null
        ).use { cursor ->
            if (!cursor.moveToFirst()) return null
            return LyricsRecord(
                lookupKey = cursor.getString(cursor.getColumnIndexOrThrow("lookup_key")),
                trackName = cursor.getString(cursor.getColumnIndexOrThrow("track_name")),
                artistName = cursor.getString(cursor.getColumnIndexOrThrow("artist_name")),
                syncedLrc = cursor.getString(cursor.getColumnIndexOrThrow("synced_lrc")),
                plainLyrics = cursor.getString(cursor.getColumnIndexOrThrow("plain_lyrics")),
                isInstrumental = cursor.getInt(cursor.getColumnIndexOrThrow("is_instrumental")) == 1,
                updatedAt = cursor.getLong(cursor.getColumnIndexOrThrow("updated_at"))
            )
        }
    }

    fun putCachedLyrics(record: LyricsRecord) {
        val values = ContentValues().apply {
            put("lookup_key", record.lookupKey)
            put("track_name", record.trackName)
            put("artist_name", record.artistName)
            put("synced_lrc", record.syncedLrc)
            put("plain_lyrics", record.plainLyrics)
            put("is_instrumental", if (record.isInstrumental) 1 else 0)
            put("updated_at", record.updatedAt)
        }
        writableDatabase.insertWithOnConflict(TABLE_LYRICS, null, values, SQLiteDatabase.CONFLICT_REPLACE)
    }

    fun deleteDemoEvents(): Int {
        return writableDatabase.delete(TABLE_EVENTS, "is_demo = 1", null)
    }

    fun deleteAllEvents() {
        writableDatabase.delete(TABLE_EVENTS, null, null)
        writableDatabase.delete(TABLE_CACHE, null, null)
        runCatching { writableDatabase.delete(TABLE_LYRICS, null, null) }
    }

    companion object {
        private const val DB_NAME = "tg_wave_stats.db"
        private const val DB_VERSION = 4
        private const val TABLE_EVENTS = "listening_events"
        private const val TABLE_CACHE = "enrichment_cache"
        private const val TABLE_LYRICS = "lyrics_cache"
    }
}
