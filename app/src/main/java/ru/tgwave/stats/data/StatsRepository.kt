package ru.tgwave.stats.data

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import ru.tgwave.stats.domain.ArtistDetailReport
import ru.tgwave.stats.domain.GenreDetailReport
import ru.tgwave.stats.domain.GenreMapper
import ru.tgwave.stats.domain.ListeningEvent
import ru.tgwave.stats.domain.LiveNowPlaying
import ru.tgwave.stats.domain.PeriodFilter
import ru.tgwave.stats.domain.PeriodReport
import ru.tgwave.stats.domain.StatsCalculator
import ru.tgwave.stats.domain.TrackDetailReport
import ru.tgwave.stats.domain.YearMonthKey
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

class StatsRepository private constructor(context: Context) {

    private val appContext = context.applicationContext
    private val db = StatsDatabaseHelper(appContext)
    private val enricher = MetadataEnricher(db)
    private val prefs: SharedPreferences =
        appContext.getSharedPreferences("tg_wave_prefs", Context.MODE_PRIVATE)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _liveNowPlaying = MutableStateFlow<LiveNowPlaying?>(null)
    val liveNowPlaying: StateFlow<LiveNowPlaying?> = _liveNowPlaying.asStateFlow()

    private val _eventsVersion = MutableStateFlow(0L)
    val eventsVersion: StateFlow<Long> = _eventsVersion.asStateFlow()

    private val _fuzzyMatchingEnabled = MutableStateFlow(prefs.getBoolean(KEY_FUZZY_MATCHING, true))
    val fuzzyMatchingEnabled: StateFlow<Boolean> = _fuzzyMatchingEnabled.asStateFlow()

    private val _diagnosticLogs = MutableStateFlow<List<String>>(emptyList())
    val diagnosticLogs: StateFlow<List<String>> = _diagnosticLogs.asStateFlow()

    init {
        scope.launch {
            runCatching {
                if (!prefs.getBoolean(KEY_DEDUP_FRAGMENTED_V1, false)) {
                    val merged = db.deduplicateAdjacentFragmentedPlays()
                    prefs.edit().putBoolean(KEY_DEDUP_FRAGMENTED_V1, true).apply()
                    if (merged > 0) notifyChanged()
                }
                if (!prefs.getBoolean(KEY_YANDEX_MIGRATED, false)) {
                    refreshAllEnrichments(force = true)
                    prefs.edit().putBoolean(KEY_YANDEX_MIGRATED, true).apply()
                } else {
                    refreshMissingEnrichments()
                }
            }
        }
    }

    private val logTimeFormatter = DateTimeFormatter.ofPattern("HH:mm:ss")

    fun appendDiagnosticLog(entry: String) {
        val stamp = LocalTime.now().format(logTimeFormatter)
        val line = "[$stamp] $entry"
        synchronized(_diagnosticLogs) {
            val updated = listOf(line) + _diagnosticLogs.value
            _diagnosticLogs.value = updated.take(25)
        }
    }

    fun clearDiagnosticLogs() {
        synchronized(_diagnosticLogs) {
            _diagnosticLogs.value = emptyList()
        }
    }

    fun setFuzzyMatchingEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_FUZZY_MATCHING, enabled).apply()
        _fuzzyMatchingEnabled.value = enabled
    }

    fun updateLiveNowPlaying(nowPlaying: LiveNowPlaying?) {
        _liveNowPlaying.value = nowPlaying
    }

    fun recordOrContinuePlay(
        title: String,
        primaryArtist: String,
        artistsDisplay: String,
        durationMs: Long,
        listenedMs: Long,
        playedAtEpochMs: Long,
        sourcePackage: String,
        localCoverUri: String?,
        startPositionMs: Long = 0L,
        enrichedCoverUrl: String? = null,
        enrichedArtistImageUrl: String? = null,
        enrichedGenre: String? = null,
        enrichedReleaseYear: Int? = null,
        enrichedBpm: Int? = null
    ): Pair<Long, Long> {
        val continuable = db.findContinuableEvent(
            primaryArtist = primaryArtist,
            title = title,
            playedAtEpochMs = playedAtEpochMs,
            durationMs = durationMs,
            startPositionMs = startPositionMs
        )
        if (continuable != null) {
            val (existingId, prevListenedMs) = continuable
            val mergedListened = (prevListenedMs + listenedMs).let { total ->
                if (durationMs > 0L) total.coerceAtMost(durationMs + 10_000L) else total
            }
            db.updateEventListenedMs(existingId, mergedListened)
            notifyChanged()
            return existingId to prevListenedMs
        }

        val initialGenre = enrichedGenre?.takeIf { it.isNotBlank() }
            ?: GenreMapper.inferGenreFromText(primaryArtist, title)
        val initialCover = enrichedCoverUrl?.takeIf { it.isNotBlank() } ?: localCoverUri
        val id = db.insertEvent(
            ListeningEvent(
                title = title,
                primaryArtist = primaryArtist,
                artistsDisplay = artistsDisplay,
                genre = initialGenre,
                durationMs = durationMs,
                listenedMs = listenedMs,
                playedAtEpochMs = playedAtEpochMs,
                sourcePackage = sourcePackage,
                coverUrl = initialCover,
                artistImageUrl = enrichedArtistImageUrl,
                releaseYear = enrichedReleaseYear,
                bpm = enrichedBpm,
                isDemo = false
            )
        )
        notifyChanged()
        scope.launch {
            val enriched = enricher.enrich(primaryArtist, title)
            db.updateEventsEnrichment(
                primaryArtist = primaryArtist,
                title = title,
                genre = enriched.genre,
                coverUrl = enriched.coverUrl,
                artistImageUrl = enriched.artistImageUrl,
                canonicalArtist = enriched.canonicalArtist,
                canonicalTitle = enriched.canonicalTitle,
                releaseYear = enriched.releaseYear,
                bpm = enriched.bpm
            )
            notifyChanged()
        }
        return id to 0L
    }

    suspend fun previewEnrich(artist: String, title: String): EnrichedTrackInfo {
        return enricher.enrich(artist, title)
    }

    fun updatePlayDuration(eventId: Long, listenedMs: Long) {
        if (eventId <= 0L) return
        scope.launch {
            db.updateEventListenedMs(eventId, listenedMs)
            notifyChanged()
        }
    }

    suspend fun refreshMissingEnrichments(): Int {
        val missing = db.getDistinctTracksNeedingEnrichment(maxItems = 60)
        return enrichTrackPairs(missing, forceRefresh = false)
    }

    suspend fun refreshAllEnrichments(force: Boolean = true): Int {
        val all = db.getAllDistinctTracks(maxItems = 120)
        return enrichTrackPairs(all, forceRefresh = force)
    }

    private suspend fun enrichTrackPairs(
        pairs: List<Pair<String, String>>,
        forceRefresh: Boolean
    ): Int {
        var updated = 0
        for ((artist, title) in pairs) {
            val enriched = enricher.enrich(artist, title, forceRefresh = forceRefresh)
            db.updateEventsEnrichment(
                primaryArtist = artist,
                title = title,
                genre = enriched.genre,
                coverUrl = enriched.coverUrl,
                artistImageUrl = enriched.artistImageUrl,
                canonicalArtist = enriched.canonicalArtist,
                canonicalTitle = enriched.canonicalTitle,
                releaseYear = enriched.releaseYear,
                bpm = enriched.bpm
            )
            updated++
            if (updated % 4 == 0) notifyChanged()
        }
        notifyChanged()
        return updated
    }

    fun loadAllEvents(): List<ListeningEvent> {
        return db.getAllEvents()
    }

    fun loadReport(filter: PeriodFilter): PeriodReport {
        val events = db.getAllEvents()
        return StatsCalculator.buildReport(events, filter)
    }

    fun loadArtistDetail(artistName: String, filter: PeriodFilter): ArtistDetailReport {
        val events = db.getAllEvents()
        return StatsCalculator.buildArtistDetail(events, filter, artistName)
    }

    fun loadGenreDetail(genreName: String, filter: PeriodFilter): GenreDetailReport {
        val events = db.getAllEvents()
        return StatsCalculator.buildGenreDetail(events, filter, genreName)
    }

    fun loadTrackDetail(artistName: String, title: String, filter: PeriodFilter): TrackDetailReport {
        val events = db.getAllEvents()
        return StatsCalculator.buildTrackDetail(events, filter, artistName, title)
    }

    fun loadEventsForDate(date: LocalDate, zoneId: ZoneId = ZoneId.systemDefault()): List<ListeningEvent> {
        return db.getAllEvents().filter { event ->
            Instant.ofEpochMilli(event.playedAtEpochMs).atZone(zoneId).toLocalDate() == date
        }
    }

    fun loadRecentEvents(limit: Int = 12): List<ListeningEvent> {
        return db.getAllEvents(limit = limit)
    }

    fun loadAvailableYearMonths(): List<YearMonthKey> {
        return db.getAvailableYearMonths()
    }

    suspend fun seedDemoData() {
        db.deleteDemoEvents()
        val demoEvents = DemoDataSeeder.generateEvents()
        db.insertEventsBatch(demoEvents)
        notifyChanged()
        refreshMissingEnrichments()
    }

    fun clearDemoData(): Int {
        val removed = db.deleteDemoEvents()
        notifyChanged()
        return removed
    }

    fun clearAllData() {
        db.deleteAllEvents()
        notifyChanged()
    }

    private fun notifyChanged() {
        _eventsVersion.value = _eventsVersion.value + 1L
    }

    companion object {
        private const val KEY_FUZZY_MATCHING = "fuzzy_tg_packages"
        private const val KEY_YANDEX_MIGRATED = "yandex_catalog_v4_bpm_migrated"
        private const val KEY_DEDUP_FRAGMENTED_V1 = "dedup_fragmented_v1_done"

        @Volatile
        private var instance: StatsRepository? = null

        fun getInstance(context: Context): StatsRepository {
            return instance ?: synchronized(this) {
                instance ?: StatsRepository(context).also { instance = it }
            }
        }
    }
}
