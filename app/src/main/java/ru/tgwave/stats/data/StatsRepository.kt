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
import ru.tgwave.stats.service.BackgroundJobs
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

class StatsRepository private constructor(context: Context) {

    private val appContext = context.applicationContext
    private val db = StatsDatabaseHelper(appContext)
    val aiResolver = AiTrackResolver(appContext)
    private val lyricsRepo = LyricsRepository(db)
    private val enricher = MetadataEnricher(appContext, db, aiResolver, lyricsRepo)
    private val prefs: SharedPreferences =
        appContext.getSharedPreferences("tg_wave_prefs", Context.MODE_PRIVATE)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _liveNowPlaying = MutableStateFlow<LiveNowPlaying?>(null)
    val liveNowPlaying: StateFlow<LiveNowPlaying?> = _liveNowPlaying.asStateFlow()

    private val _eventsVersion = MutableStateFlow(0L)
    val eventsVersion: StateFlow<Long> = _eventsVersion.asStateFlow()

    private val _fuzzyMatchingEnabled = MutableStateFlow(prefs.getBoolean(KEY_FUZZY_MATCHING, true))
    val fuzzyMatchingEnabled: StateFlow<Boolean> = _fuzzyMatchingEnabled.asStateFlow()

    val aiSettings: StateFlow<AiSettings> = aiResolver.settings

    private val _diagnosticLogs = MutableStateFlow<List<String>>(emptyList())
    val diagnosticLogs: StateFlow<List<String>> = _diagnosticLogs.asStateFlow()

    init {
        BackgroundJobs.scheduleWatchdog(appContext)
        scope.launch {
            runCatching {
                if (!prefs.getBoolean(KEY_DEDUP_FRAGMENTED_V1, false)) {
                    val merged = db.deduplicateAdjacentFragmentedPlays()
                    prefs.edit().putBoolean(KEY_DEDUP_FRAGMENTED_V1, true).apply()
                    if (merged > 0) notifyChanged()
                }
                if (!isCatalogV5Migrated()) {
                    val completed = runCatalogV5MigrationIfNeeded()
                    if (!completed) {
                        BackgroundJobs.scheduleOfflineSync(appContext)
                    }
                } else {
                    refreshMissingEnrichments()
                }
            }
        }
    }

    private val logTimeFormatter = DateTimeFormatter.ofPattern("HH:mm:ss")

    fun isCatalogV5Migrated(): Boolean = prefs.getBoolean(KEY_CATALOG_V5_MIGRATED, false)

    suspend fun runCatalogV5MigrationIfNeeded(): Boolean {
        if (isCatalogV5Migrated()) return true
        val all = db.getAllDistinctTracks(maxItems = 250)
        if (all.isEmpty()) {
            prefs.edit().putBoolean(KEY_CATALOG_V5_MIGRATED, true).apply()
            return true
        }
        var hitOffline = false
        var updated = 0
        for ((artist, title) in all) {
            val enriched = enricher.enrich(artist, title, forceRefresh = true, allowAiFallback = false)
            if (enriched.wasOffline) {
                hitOffline = true
                break
            }
            db.updateEventsEnrichment(
                primaryArtist = artist,
                title = title,
                genre = enriched.genre,
                coverUrl = enriched.coverUrl,
                artistImageUrl = enriched.artistImageUrl,
                canonicalArtist = enriched.canonicalArtist,
                canonicalTitle = enriched.canonicalTitle,
                releaseYear = enriched.releaseYear,
                bpm = enriched.bpm,
                forceCanonicalUpdate = enriched.isVerified
            )
            updated++
            if (updated % 4 == 0) notifyChanged()
        }
        if (hitOffline) {
            BackgroundJobs.scheduleOfflineSync(appContext)
            return false
        }
        db.deduplicateAdjacentFragmentedPlays()
        prefs.edit().putBoolean(KEY_CATALOG_V5_MIGRATED, true).apply()
        notifyChanged()
        return true
    }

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

    fun updateAiSettings(settings: AiSettings) {
        aiResolver.updateSettings(settings)
    }

    fun updateLiveNowPlaying(nowPlaying: LiveNowPlaying?) {
        _liveNowPlaying.value = nowPlaying
    }

    fun notifyUiResumed() {
        notifyChanged()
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
        enrichedBpm: Int? = null,
        notifyUi: Boolean = true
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
            if (notifyUi) notifyChanged()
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
        if (notifyUi) notifyChanged()
        scope.launch {
            val enriched = enricher.enrich(primaryArtist, title)
            if (enriched.wasOffline) {
                BackgroundJobs.scheduleOfflineSync(appContext)
                return@launch
            }
            db.updateEventsEnrichment(
                primaryArtist = primaryArtist,
                title = title,
                genre = enriched.genre,
                coverUrl = enriched.coverUrl,
                artistImageUrl = enriched.artistImageUrl,
                canonicalArtist = enriched.canonicalArtist,
                canonicalTitle = enriched.canonicalTitle,
                releaseYear = enriched.releaseYear,
                bpm = enriched.bpm,
                forceCanonicalUpdate = enriched.isVerified
            )
            if (notifyUi) notifyChanged()
        }
        return id to 0L
    }

    suspend fun previewEnrich(artist: String, title: String): EnrichedTrackInfo {
        return enricher.enrich(artist, title)
    }

    suspend fun lookupByExactArtistAndTitle(artist: String, title: String): EnrichedTrackInfo {
        return enricher.lookupByExactArtistAndTitle(artist, title)
    }

    suspend fun getLyrics(
        artist: String,
        title: String,
        durationMs: Long = 0L,
        forceRefresh: Boolean = false
    ): TrackLyrics? = lyricsRepo.getLyrics(artist, title, durationMs, forceRefresh)

    suspend fun searchLyricsBySnippet(snippet: String): List<LyricsSearchHit> =
        lyricsRepo.searchBySnippet(snippet)

    suspend fun identifyTrackWithAi(
        rawArtist: String,
        rawTitle: String,
        lyricsSnippet: String? = null
    ): AiResolvedTrack? {
        val effectiveSnippet = lyricsSnippet?.trim()?.takeIf { it.length >= 4 }
            ?: runCatching { lyricsRepo.findLyricsSnippet(rawArtist, rawTitle) }.getOrNull()
        return aiResolver.resolveTrack(rawArtist, rawTitle, effectiveSnippet)
    }

    fun loadUnresolvedTracks(maxItems: Int = 40): List<UnresolvedTrackItem> =
        db.getUnresolvedTracksForManualReview(maxItems)

    suspend fun applyBatchAiResolution(
        pool: List<UnresolvedTrackItem>,
        rawResponse: String
    ): Triple<Int, Int, Int> {
        val parsed = BatchAiPromptHelper.parseResponse(rawResponse)
        if (parsed.isEmpty()) return Triple(0, 0, pool.size)
        val toEnrich = mutableListOf<Pair<String, String>>()
        var applied = 0
        for (item in parsed) {
            if (item.id !in 1..pool.size) continue
            val src = pool[item.id - 1]
            val bestGenre = GenreMapper.pickBestGenre(listOf(item.genre), item.artist, item.title)
            db.applyManualTrackOverride(
                oldPrimaryArtist = src.primaryArtist,
                oldTitle = src.title,
                newArtist = item.artist,
                newTitle = item.title,
                newGenre = bestGenre,
                newReleaseYear = item.releaseYear,
                coverUrl = null,
                artistImageUrl = null,
                bpm = null
            )
            toEnrich.add(item.artist to item.title)
            applied++
        }
        if (applied > 0) {
            notifyChanged()
            scope.launch {
                var enrichedAny = false
                for ((newArtist, newTitle) in toEnrich) {
                    val found = runCatching {
                        enricher.lookupByExactArtistAndTitle(newArtist, newTitle)
                    }.getOrNull() ?: continue
                    if (found.wasOffline) break
                    if (!found.coverUrl.isNullOrBlank() || !found.artistImageUrl.isNullOrBlank() || found.bpm != null || found.releaseYear != null) {
                        db.updateEventsEnrichment(
                            primaryArtist = ru.tgwave.stats.domain.TelegramMetadataCleaner.extractPrimaryArtist(newArtist),
                            title = newTitle,
                            genre = found.genre,
                            coverUrl = found.coverUrl,
                            artistImageUrl = found.artistImageUrl,
                            canonicalArtist = null,
                            canonicalTitle = null,
                            releaseYear = found.releaseYear,
                            bpm = found.bpm,
                            forceCanonicalUpdate = false,
                            allowManualOverrideRefresh = true
                        )
                        enrichedAny = true
                    }
                }
                if (enrichedAny) notifyChanged()
            }
        }
        return Triple(applied, parsed.size, pool.size)
    }

    suspend fun refreshSingleTrack(primaryArtist: String, title: String): EnrichedTrackInfo {
        val enriched = enricher.enrich(
            artist = primaryArtist,
            title = title,
            forceRefresh = true,
            allowAiFallback = false
        )
        if (!enriched.wasOffline) {
            db.updateEventsEnrichment(
                primaryArtist = primaryArtist,
                title = title,
                genre = enriched.genre,
                coverUrl = enriched.coverUrl,
                artistImageUrl = enriched.artistImageUrl,
                canonicalArtist = enriched.canonicalArtist,
                canonicalTitle = enriched.canonicalTitle,
                releaseYear = enriched.releaseYear,
                bpm = enriched.bpm,
                forceCanonicalUpdate = enriched.isVerified || primaryArtist == "Неизвестный артист",
                allowManualOverrideRefresh = true
            )
            notifyChanged()
        }
        return enriched
    }

    fun dismissUnresolvedTrack(primaryArtist: String, title: String) {
        db.markTrackAsVerified(primaryArtist, title)
        notifyChanged()
    }

    suspend fun applyManualTrackOverride(
        oldPrimaryArtist: String,
        oldTitle: String,
        newArtist: String,
        newTitle: String,
        newGenre: String,
        newReleaseYear: Int?,
        fetchCatalogArtwork: Boolean = true
    ) {
        var coverUrl: String? = null
        var artistImgUrl: String? = null
        var bpm: Int? = null
        var finalGenre = newGenre
        var finalYear = newReleaseYear
        if (fetchCatalogArtwork) {
            val found = runCatching {
                enricher.lookupByExactArtistAndTitle(newArtist, newTitle)
            }.getOrNull()
            if (found != null && !found.wasOffline) {
                coverUrl = found.coverUrl
                artistImgUrl = found.artistImageUrl
                bpm = found.bpm
                if (finalGenre.isBlank() || finalGenre == GenreMapper.DEFAULT_TG_GENRE) {
                    finalGenre = found.genre
                }
                if (finalYear == null) finalYear = found.releaseYear
            }
        }
        db.applyManualTrackOverride(
            oldPrimaryArtist = oldPrimaryArtist,
            oldTitle = oldTitle,
            newArtist = newArtist,
            newTitle = newTitle,
            newGenre = finalGenre,
            newReleaseYear = finalYear,
            coverUrl = coverUrl,
            artistImageUrl = artistImgUrl,
            bpm = bpm
        )
        notifyChanged()
    }

    fun updatePlayDuration(eventId: Long, listenedMs: Long, notifyUi: Boolean = true) {
        if (eventId <= 0L) return
        scope.launch {
            db.updateEventListenedMs(eventId, listenedMs)
            if (notifyUi) notifyChanged()
        }
    }

    suspend fun refreshMissingEnrichments(maxItems: Int = 60): Int {
        val missing = db.getDistinctTracksNeedingEnrichment(maxItems = maxItems)
        return enrichTrackPairs(missing, forceRefresh = false)
    }

    suspend fun refreshAllEnrichments(force: Boolean = true): Int {
        val all = db.getAllDistinctTracks(maxItems = 250)
        return enrichTrackPairs(all, forceRefresh = force)
    }

    private suspend fun enrichTrackPairs(
        pairs: List<Pair<String, String>>,
        forceRefresh: Boolean
    ): Int {
        var updated = 0
        var hitOffline = false
        for ((artist, title) in pairs) {
            val enriched = enricher.enrich(artist, title, forceRefresh = forceRefresh)
            if (enriched.wasOffline) {
                hitOffline = true
                break
            }
            db.updateEventsEnrichment(
                primaryArtist = artist,
                title = title,
                genre = enriched.genre,
                coverUrl = enriched.coverUrl,
                artistImageUrl = enriched.artistImageUrl,
                canonicalArtist = enriched.canonicalArtist,
                canonicalTitle = enriched.canonicalTitle,
                releaseYear = enriched.releaseYear,
                bpm = enriched.bpm,
                forceCanonicalUpdate = enriched.isVerified
            )
            updated++
            if (updated % 4 == 0) notifyChanged()
        }
        if (hitOffline) {
            BackgroundJobs.scheduleOfflineSync(appContext)
        }
        if (updated > 0) notifyChanged()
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
        private const val KEY_CATALOG_V5_MIGRATED = "catalog_v7_combined_title_migrated"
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
