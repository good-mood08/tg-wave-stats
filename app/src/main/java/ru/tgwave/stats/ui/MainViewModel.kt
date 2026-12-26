package ru.tgwave.stats.ui

import android.app.Application
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ru.tgwave.stats.data.AiResolvedTrack
import ru.tgwave.stats.data.AiSettings
import ru.tgwave.stats.data.AppUpdateChecker
import ru.tgwave.stats.data.AppUpdateInfo
import ru.tgwave.stats.data.AppUpdateState
import ru.tgwave.stats.data.InstallLaunchResult
import ru.tgwave.stats.data.LyricsSearchHit
import ru.tgwave.stats.data.StatsRepository
import ru.tgwave.stats.data.TrackLyrics
import ru.tgwave.stats.data.UnresolvedTrackItem
import ru.tgwave.stats.domain.ArtistDetailReport
import ru.tgwave.stats.domain.GenreDetailReport
import ru.tgwave.stats.domain.ListeningEvent
import ru.tgwave.stats.domain.LiveNowPlaying
import ru.tgwave.stats.domain.MediaSourceGroup
import ru.tgwave.stats.domain.MediaSources
import ru.tgwave.stats.domain.PeriodFilter
import ru.tgwave.stats.domain.PeriodReport
import ru.tgwave.stats.domain.StatsCalculator
import ru.tgwave.stats.domain.TrackDetailReport
import ru.tgwave.stats.domain.YearMonthKey
import ru.tgwave.stats.service.ShazamCatchResult
import ru.tgwave.stats.service.TelegramMediaListenerService
import ru.tgwave.stats.service.TrackLaunchHelper
import ru.tgwave.stats.share.StatsDataExporter
import ru.tgwave.stats.ui.audio.hasRecordAudioPermission
import ru.tgwave.stats.ui.components.RecognitionTarget
import java.time.LocalDate

enum class AppTab(val label: String) {
    WAVE("Главная"),
    CHARTS("Топы"),
    TASTES("Вкусы"),
    SETTINGS("Настройки")
}

enum class ChartSection {
    TRACKS,
    ARTISTS,
    GENRES,
    YEARS
}

sealed interface DetailScreenState {
    data class Artist(val report: ArtistDetailReport, val periodLabel: String) : DetailScreenState
    data class Genre(val report: GenreDetailReport, val periodLabel: String) : DetailScreenState
    data class Track(val report: TrackDetailReport, val periodLabel: String, val followLive: Boolean = false) : DetailScreenState
}

private sealed interface DetailRoute {
    data class Artist(val name: String) : DetailRoute
    data class Genre(val name: String) : DetailRoute
    data class Track(val artist: String, val title: String, val followLive: Boolean = false) : DetailRoute
}

enum class DayExplorerMode {
    BY_DATE,
    BY_WEEKDAY
}

data class DayExplorerState(
    val mode: DayExplorerMode = DayExplorerMode.BY_DATE,
    val selectedDate: LocalDate = LocalDate.now(),
    val selectedWeekdayMon0To6: Int = LocalDate.now().dayOfWeek.value - 1,
    val dateEvents: List<ListeningEvent> = emptyList(),
    val weekdayEvents: List<ListeningEvent> = emptyList(),
    val weekDayMinutes: List<Pair<LocalDate, Int>> = emptyList(),
    val matchingWeekdayDates: List<Pair<LocalDate, Int>> = emptyList(),
    val weekdayShowsAllTimeFallback: Boolean = false
)

private sealed interface DayExplorerRequest {
    data class ByDate(val date: LocalDate) : DayExplorerRequest
    data class ByWeekday(val weekdayMon0To6: Int, val anchorDate: LocalDate = LocalDate.now()) : DayExplorerRequest
}

data class LyricsUiState(
    val visible: Boolean = false,
    val followLive: Boolean = false,
    val artist: String = "",
    val title: String = "",
    val coverUrl: String? = null,
    val durationMs: Long = 0L,
    val lyrics: TrackLyrics? = null,
    val translatedLines: List<String>? = null,
    val showTranslation: Boolean = false,
    val isTranslating: Boolean = false,
    val isLoading: Boolean = false,
    val errorMessage: String? = null
)

data class MainUiState(
    val selectedTab: AppTab = AppTab.WAVE,
    val requestedChartSection: ChartSection = ChartSection.TRACKS,
    val selectedFilter: PeriodFilter = PeriodFilter.Month(
        year = LocalDate.now().year,
        month = LocalDate.now().monthValue
    ),
    val report: PeriodReport = StatsCalculator.buildReport(
        emptyList(),
        PeriodFilter.Month(LocalDate.now().year, LocalDate.now().monthValue)
    ),
    val recentEvents: List<ListeningEvent> = emptyList(),
    val availableYearMonths: List<YearMonthKey> = emptyList(),
    val activeDetail: DetailScreenState? = null,
    val selectedCalendarDate: LocalDate? = null,
    val selectedDateEvents: List<ListeningEvent> = emptyList(),
    val dayExplorer: DayExplorerState? = null,
    val hasNotificationAccess: Boolean = false,
    val isIgnoringBatteryOpt: Boolean = false,
    val isListenerBound: Boolean = false,
    val hasAudioPermission: Boolean = false,
    val installedTelegramClients: List<Pair<String, String>> = emptyList(),
    val enabledSources: Set<MediaSourceGroup> = emptySet(),
    val installedSources: Set<MediaSourceGroup> = emptySet(),
    val availableSources: List<MediaSourceGroup> = emptyList(),
    val selectedSourceFilter: MediaSourceGroup? = null,
    val telegramMusicBot: String = TrackLaunchHelper.DEFAULT_TG_BOT,
    val fuzzyMatchingEnabled: Boolean = true,
    val experimentalSyllableKaraoke: Boolean = false,
    val currentVersionName: String = "2.1.0",
    val updateState: AppUpdateState = AppUpdateState.Idle,
    val aiSettings: AiSettings = AiSettings(),
    val unresolvedTracks: List<UnresolvedTrackItem> = emptyList(),
    val lyricsUi: LyricsUiState = LyricsUiState(),
    val recognitionTarget: RecognitionTarget = RecognitionTarget.Hidden,
    val isBusy: Boolean = false,
    val statusBannerMessage: String? = null,
    val showWrappedStories: Boolean = false
)

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val repository = StatsRepository.getInstance(application)
    private val _selectedTab = MutableStateFlow(AppTab.WAVE)
    private val _requestedChartSection = MutableStateFlow(ChartSection.TRACKS)
    private val _selectedFilter = MutableStateFlow<PeriodFilter>(
        PeriodFilter.Month(LocalDate.now().year, LocalDate.now().monthValue)
    )
    private val _detailRoutes = MutableStateFlow<List<DetailRoute>>(emptyList())
    private val _selectedCalendarDate = MutableStateFlow<LocalDate?>(null)
    private val _selectedSourceFilter = MutableStateFlow<MediaSourceGroup?>(null)
    private val _dayExplorerRequest = MutableStateFlow<DayExplorerRequest?>(null)
    private val _showWrapped = MutableStateFlow(false)
    private val _lyricsUi = MutableStateFlow(LyricsUiState())
    private val _recognitionTarget = MutableStateFlow<RecognitionTarget>(RecognitionTarget.Hidden)
    private val _isBusy = MutableStateFlow(false)
    private val _statusMsg = MutableStateFlow<String?>(null)

    private var lyricsFetchJob: Job? = null
    private var lyricsTranslateJob: Job? = null
    private var updateCheckJob: Job? = null
    private var updateDownloadJob: Job? = null
    private var snapshottedUnresolvedPool: List<UnresolvedTrackItem> = emptyList()

    private val _uiState = MutableStateFlow(
        MainUiState(
            aiSettings = repository.aiSettings.value,
            enabledSources = repository.enabledSources.value,
            telegramMusicBot = repository.telegramMusicBot.value,
            experimentalSyllableKaraoke = repository.experimentalSyllableKaraoke.value,
            currentVersionName = AppUpdateChecker.getCurrentVersionName(application)
        )
    )
    val uiState: StateFlow<MainUiState> = _uiState.asStateFlow()

    val liveNowPlaying: StateFlow<LiveNowPlaying?> = repository.liveNowPlaying
    val shazamCatch: StateFlow<ShazamCatchResult?> = TelegramMediaListenerService.lastShazamCatch

    init {
        refreshPermissions()
        viewModelScope.launch {
            repository.experimentalSyllableKaraoke.collect { enabled ->
                _uiState.value = _uiState.value.copy(experimentalSyllableKaraoke = enabled)
            }
        }
        val nowMs = System.currentTimeMillis()
        if (nowMs - repository.getLastUpdateCheckMs() >= AppUpdateChecker.CHECK_INTERVAL_MS) {
            checkForUpdates(manual = false)
        }
        viewModelScope.launch {
            repository.enabledSources.collect { sources ->
                _uiState.value = _uiState.value.copy(enabledSources = sources)
            }
        }
        viewModelScope.launch {
            repository.telegramMusicBot.collect { bot ->
                _uiState.value = _uiState.value.copy(telegramMusicBot = bot)
            }
        }
        viewModelScope.launch {
            combine(
                _selectedTab,
                _selectedFilter,
                repository.eventsVersion,
                _detailRoutes,
                combine(_showWrapped, _selectedSourceFilter) { w, s -> w to s }
            ) { tab, filter, _, routes, (showWrapped, sourceFilter) ->
                Tuple5(tab, filter, routes, showWrapped, sourceFilter)
            }.collect { (tab, filter, routes, showWrapped, sourceFilter) ->
                val (report, recent, months, detailState, bundleExtras) = withContext(Dispatchers.IO) {
                    val bundle = repository.loadDashboardBundle(filter, sourceFilter)
                    val rep = bundle.report
                    val rec = bundle.recentEvents
                    val m = bundle.availableYearMonths
                    val det = when (val topRoute = routes.lastOrNull()) {
                        is DetailRoute.Artist -> DetailScreenState.Artist(
                            report = repository.loadArtistDetail(topRoute.name, filter),
                            periodLabel = rep.periodLabel
                        )
                        is DetailRoute.Genre -> DetailScreenState.Genre(
                            report = repository.loadGenreDetail(topRoute.name, filter),
                            periodLabel = rep.periodLabel
                        )
                        is DetailRoute.Track -> DetailScreenState.Track(
                            report = repository.loadTrackDetail(topRoute.artist, topRoute.title, filter),
                            periodLabel = rep.periodLabel,
                            followLive = topRoute.followLive
                        )
                        null -> null
                    }
                    Tuple5(rep, rec, m, det, bundle.unresolvedTracks to bundle.availableSources)
                }
                val (unresolved, availSources) = bundleExtras
                _uiState.value = _uiState.value.copy(
                    selectedTab = tab,
                    requestedChartSection = _requestedChartSection.value,
                    selectedFilter = filter,
                    selectedSourceFilter = sourceFilter,
                    availableSources = availSources,
                    report = report,
                    recentEvents = recent,
                    availableYearMonths = months,
                    activeDetail = detailState,
                    unresolvedTracks = unresolved,
                    fuzzyMatchingEnabled = repository.fuzzyMatchingEnabled.value,
                    showWrappedStories = showWrapped
                )
            }
        }
        viewModelScope.launch {
            repository.liveNowPlaying.collect { live ->
                if (live == null) return@collect
                // Auto-switch TrackDetailScreen when opened in followLive mode
                val routes = _detailRoutes.value
                val top = routes.lastOrNull()
                if (top is DetailRoute.Track && top.followLive) {
                    val changed = !top.title.equals(live.title, ignoreCase = true) ||
                        !top.artist.equals(live.artist, ignoreCase = true)
                    if (changed) {
                        _detailRoutes.value = routes.dropLast(1) + DetailRoute.Track(
                            artist = live.artist,
                            title = live.title,
                            followLive = true
                        )
                    }
                }
                // Auto-switch KaraokeLyricsOverlay when opened in followLive mode
                val curLyrics = _lyricsUi.value
                if (curLyrics.visible && curLyrics.followLive) {
                    val changed = !curLyrics.title.equals(live.title, ignoreCase = true) ||
                        !curLyrics.artist.equals(live.artist, ignoreCase = true)
                    if (changed) {
                        openLyrics(
                            artist = live.artist,
                            title = live.title,
                            coverUrl = live.coverUrl ?: live.artistImageUrl,
                            durationMs = live.durationMs,
                            followLive = true
                        )
                    } else if (curLyrics.coverUrl.isNullOrBlank() && !live.coverUrl.isNullOrBlank()) {
                        _lyricsUi.value = curLyrics.copy(coverUrl = live.coverUrl)
                    }
                }
            }
        }
        viewModelScope.launch {
            combine(
                _dayExplorerRequest,
                _selectedFilter,
                repository.eventsVersion
            ) { req, filter, _ -> req to filter }.collect { (req, filter) ->
                if (req == null) {
                    _uiState.value = _uiState.value.copy(
                        selectedCalendarDate = null,
                        selectedDateEvents = emptyList(),
                        dayExplorer = null
                    )
                    return@collect
                }
                val explorer = withContext(Dispatchers.IO) {
                    buildDayExplorerState(req, filter)
                }
                _uiState.value = _uiState.value.copy(
                    selectedCalendarDate = if (explorer.mode == DayExplorerMode.BY_DATE) explorer.selectedDate else null,
                    selectedDateEvents = explorer.dateEvents,
                    dayExplorer = explorer
                )
            }
        }
        viewModelScope.launch {
            _lyricsUi.collect { l ->
                _uiState.value = _uiState.value.copy(lyricsUi = l)
            }
        }
        viewModelScope.launch {
            _recognitionTarget.collect { target ->
                _uiState.value = _uiState.value.copy(recognitionTarget = target)
            }
        }
        viewModelScope.launch {
            repository.aiSettings.collect { ai ->
                _uiState.value = _uiState.value.copy(aiSettings = ai)
            }
        }
        viewModelScope.launch {
            combine(_isBusy, _statusMsg) { busy, msg -> busy to msg }
                .collect { (busy, msg) ->
                    _uiState.value = _uiState.value.copy(
                        isBusy = busy,
                        statusBannerMessage = msg
                    )
                }
        }
    }

    fun onAppForegroundChanged(inForeground: Boolean) {
        TelegramMediaListenerService.setUiObserving(inForeground)
        if (inForeground) {
            repository.notifyUiResumed()
            refreshPermissions()
        }
    }

    fun selectTab(tab: AppTab) {
        _detailRoutes.value = emptyList()
        _selectedTab.value = tab
    }

    fun openCharts(section: ChartSection = ChartSection.TRACKS) {
        _requestedChartSection.value = section
        _detailRoutes.value = emptyList()
        _selectedTab.value = AppTab.CHARTS
        _uiState.value = _uiState.value.copy(
            selectedTab = AppTab.CHARTS,
            requestedChartSection = section,
            activeDetail = null
        )
    }

    fun selectFilter(filter: PeriodFilter) {
        _selectedFilter.value = filter
    }

    fun selectSourceFilter(source: MediaSourceGroup?) {
        _selectedSourceFilter.value = source
    }

    fun toggleMediaSource(group: MediaSourceGroup) {
        repository.toggleMediaSource(group)
        TelegramMediaListenerService.notifySourcesChanged()
    }

    fun setTelegramMusicBot(rawBot: String) {
        repository.setTelegramMusicBot(rawBot)
        val cleaned = repository.telegramMusicBot.value
        _statusMsg.value = if (cleaned.isNotBlank()) {
            "Бот для поиска в Telegram: @$cleaned"
        } else {
            "Режим: копирование названия и открытие Telegram"
        }
    }

    fun launchTrack(
        context: Context,
        artist: String,
        title: String,
        sourcePackage: String?,
        targetOverride: MediaSourceGroup? = null
    ) {
        val feedback = TrackLaunchHelper.openTrack(
            context = context,
            artist = artist,
            title = title,
            preferredPackage = sourcePackage,
            telegramBotUsername = repository.telegramMusicBot.value,
            targetGroupOverride = targetOverride
        )
        if (!feedback.isNullOrBlank()) {
            _statusMsg.value = feedback
        }
    }

    fun copyTrackQuery(context: Context, artist: String, title: String) {
        val copied = TrackLaunchHelper.copyTrackQuery(context, artist, title)
        _statusMsg.value = "Скопировано: $copied"
    }

    fun openArtist(artistName: String) {
        if (artistName.isBlank()) return
        _detailRoutes.value = _detailRoutes.value + DetailRoute.Artist(artistName.trim())
    }

    fun openGenre(genreName: String) {
        if (genreName.isBlank()) return
        _detailRoutes.value = _detailRoutes.value + DetailRoute.Genre(genreName.trim())
    }

    fun openTrack(artistName: String, title: String, followLive: Boolean = false) {
        if (title.isBlank()) return
        _detailRoutes.value = _detailRoutes.value + DetailRoute.Track(
            artist = artistName.trim(),
            title = title.trim(),
            followLive = followLive
        )
    }

    fun openLiveTrack() {
        val live = repository.liveNowPlaying.value ?: return
        openTrack(live.artist, live.title, followLive = true)
    }

    fun openLiveLyrics() {
        val live = repository.liveNowPlaying.value ?: return
        openLyrics(
            artist = live.artist,
            title = live.title,
            coverUrl = live.coverUrl ?: live.artistImageUrl,
            durationMs = live.durationMs,
            followLive = true
        )
    }

    fun openLyrics(
        artist: String,
        title: String,
        coverUrl: String?,
        durationMs: Long = 0L,
        followLive: Boolean = false,
        forceRefresh: Boolean = false
    ) {
        if (title.isBlank()) return
        lyricsFetchJob?.cancel()
        lyricsTranslateJob?.cancel()
        _lyricsUi.value = LyricsUiState(
            visible = true,
            followLive = followLive,
            artist = artist.trim(),
            title = title.trim(),
            coverUrl = coverUrl,
            durationMs = durationMs,
            lyrics = null,
            translatedLines = null,
            showTranslation = false,
            isTranslating = false,
            isLoading = true,
            errorMessage = null
        )
        lyricsFetchJob = viewModelScope.launch {
            val loaded = runCatching {
                repository.getLyrics(
                    artist = artist.trim(),
                    title = title.trim(),
                    durationMs = durationMs,
                    forceRefresh = forceRefresh
                )
            }.getOrNull()
            val cur = _lyricsUi.value
            if (cur.visible && cur.artist.equals(artist.trim(), true) && cur.title.equals(title.trim(), true)) {
                _lyricsUi.value = cur.copy(
                    lyrics = loaded,
                    isLoading = false,
                    errorMessage = if (loaded == null) "Текст не найден" else null
                )
            }
        }
    }

    fun retryLyrics() {
        val cur = _lyricsUi.value
        if (!cur.visible) return
        openLyrics(
            artist = cur.artist,
            title = cur.title,
            coverUrl = cur.coverUrl,
            durationMs = cur.durationMs,
            followLive = cur.followLive,
            forceRefresh = true
        )
    }

    fun closeLyrics() {
        lyricsFetchJob?.cancel()
        lyricsTranslateJob?.cancel()
        _lyricsUi.value = LyricsUiState(visible = false)
    }

    fun setExperimentalSyllableKaraoke(enabled: Boolean) {
        repository.setExperimentalSyllableKaraoke(enabled)
    }

    fun toggleLyricsTranslation() {
        val cur = _lyricsUi.value
        val lyr = cur.lyrics ?: return
        if (!cur.visible || cur.isTranslating) return
        if (cur.showTranslation) {
            _lyricsUi.value = cur.copy(showTranslation = false)
            return
        }
        if (cur.translatedLines != null) {
            _lyricsUi.value = cur.copy(showTranslation = true)
            return
        }
        val lines = if (lyr.syncedLines.isNotEmpty()) lyr.syncedLines.map { it.text } else lyr.plainLines
        if (lines.isEmpty()) return
        val reqArtist = cur.artist
        val reqTitle = cur.title
        _lyricsUi.value = cur.copy(isTranslating = true)
        lyricsTranslateJob?.cancel()
        lyricsTranslateJob = viewModelScope.launch {
            val result = runCatching {
                repository.translateLyricsToRussian(reqArtist, reqTitle, lines)
            }.getOrNull()
            val latest = _lyricsUi.value
            if (!latest.visible || !latest.artist.equals(reqArtist, true) || !latest.title.equals(reqTitle, true)) {
                return@launch
            }
            if (result != null) {
                _lyricsUi.value = latest.copy(
                    translatedLines = result,
                    showTranslation = true,
                    isTranslating = false
                )
            } else {
                _lyricsUi.value = latest.copy(isTranslating = false)
                _statusMsg.value = "Не удалось перевести текст"
            }
        }
    }

    fun checkForUpdates(manual: Boolean) {
        val curVer = _uiState.value.currentVersionName
        updateCheckJob?.cancel()
        if (manual) {
            _uiState.value = _uiState.value.copy(updateState = AppUpdateState.Checking)
        }
        updateCheckJob = viewModelScope.launch {
            val res = AppUpdateChecker.checkLatestRelease(curVer)
            res.onSuccess { info ->
                repository.setLastUpdateCheckMs(System.currentTimeMillis())
                if (info != null) {
                    val dismissed = !manual && info.tagName == repository.getDismissedUpdateTag()
                    _uiState.value = _uiState.value.copy(
                        updateState = AppUpdateState.Available(info = info, showDialog = !dismissed)
                    )
                } else {
                    _uiState.value = _uiState.value.copy(updateState = AppUpdateState.UpToDate(curVer))
                    if (manual) {
                        _statusMsg.value = "У тебя последняя версия ($curVer)"
                    }
                }
            }.onFailure { err ->
                val msg = err.message ?: "Не удалось проверить обновления"
                if (manual) {
                    _uiState.value = _uiState.value.copy(updateState = AppUpdateState.Error(msg))
                    _statusMsg.value = msg
                }
            }
        }
    }

    fun openUpdateDialog() {
        val cur = _uiState.value.updateState
        if (cur is AppUpdateState.Available) {
            _uiState.value = _uiState.value.copy(updateState = cur.copy(showDialog = true))
        }
    }

    fun dismissUpdateDialog(rememberForVersion: Boolean) {
        val cur = _uiState.value.updateState
        when (cur) {
            is AppUpdateState.Available -> {
                if (rememberForVersion) {
                    repository.setDismissedUpdateTag(cur.info.tagName)
                }
                _uiState.value = _uiState.value.copy(updateState = cur.copy(showDialog = false))
            }
            is AppUpdateState.Downloading -> {
                updateDownloadJob?.cancel()
                _uiState.value = _uiState.value.copy(
                    updateState = AppUpdateState.Available(cur.info, showDialog = false)
                )
            }
            is AppUpdateState.ReadyToInstall -> {
                _uiState.value = _uiState.value.copy(
                    updateState = AppUpdateState.Available(cur.info, showDialog = false)
                )
            }
            else -> Unit
        }
    }

    fun startUpdateDownload(context: Context, info: AppUpdateInfo) {
        updateDownloadJob?.cancel()
        _uiState.value = _uiState.value.copy(updateState = AppUpdateState.Downloading(info, 0))
        updateDownloadJob = viewModelScope.launch {
            val res = AppUpdateChecker.downloadUpdateApk(context.applicationContext, info) { pct ->
                val current = _uiState.value.updateState
                if (current is AppUpdateState.Downloading) {
                    _uiState.value = _uiState.value.copy(
                        updateState = AppUpdateState.Downloading(info, pct)
                    )
                }
            }
            res.onSuccess { file ->
                val launch = AppUpdateChecker.installApk(context, file)
                _uiState.value = _uiState.value.copy(
                    updateState = AppUpdateState.ReadyToInstall(info, file.absolutePath)
                )
                if (launch == InstallLaunchResult.NEEDS_UNKNOWN_SOURCES_PERMISSION) {
                    _statusMsg.value = "Разреши установку для Волны и нажми «Установить»"
                } else if (launch == InstallLaunchResult.FAILED) {
                    _statusMsg.value = "Не удалось открыть установщик APK"
                }
            }.onFailure { err ->
                _uiState.value = _uiState.value.copy(
                    updateState = AppUpdateState.Available(info, showDialog = false)
                )
                _statusMsg.value = err.message ?: "Не удалось скачать обновление"
            }
        }
    }

    fun installDownloadedUpdate(context: Context, info: AppUpdateInfo, apkPath: String) {
        val launch = AppUpdateChecker.installApk(context, java.io.File(apkPath))
        when (launch) {
            InstallLaunchResult.LAUNCHED -> Unit
            InstallLaunchResult.NEEDS_UNKNOWN_SOURCES_PERMISSION -> {
                _statusMsg.value = "Разреши установку для Волны и нажми «Установить»"
            }
            InstallLaunchResult.FAILED -> {
                _statusMsg.value = "Не удалось открыть установщик APK"
            }
        }
    }

    fun pasteCustomLyrics(rawText: String) {
        val cur = _lyricsUi.value
        if (!cur.visible) return
        val trimmed = rawText.trim()
        if (trimmed.length < 12) {
            _statusMsg.value = "В буфере обмена нет текста песни"
            return
        }
        viewModelScope.launch {
            val saved = withContext(Dispatchers.IO) {
                repository.saveCustomLyrics(cur.artist, cur.title, trimmed)
            }
            if (saved != null) {
                _lyricsUi.value = _lyricsUi.value.copy(
                    lyrics = saved,
                    isLoading = false,
                    errorMessage = null
                )
                _statusMsg.value = if (saved.syncedLines.isNotEmpty()) {
                    "Сохранено LRC-караоке для этого трека"
                } else {
                    "Текст сохранён на устройстве"
                }
            } else {
                _statusMsg.value = "Не удалось сохранить текст"
            }
        }
    }

    fun seekPlayback(positionMs: Long) {
        TelegramMediaListenerService.seekCurrentPlayback(positionMs)
    }

    fun togglePlayPause() {
        TelegramMediaListenerService.togglePlayPause()
    }

    fun skipToNext() {
        TelegramMediaListenerService.skipToNext()
    }

    fun skipToPrevious() {
        TelegramMediaListenerService.skipToPrevious()
    }

    fun updateAiSettings(settings: AiSettings) {
        repository.updateAiSettings(settings)
    }

    suspend fun searchTrackByLyrics(snippet: String): List<LyricsSearchHit> {
        return repository.searchLyricsBySnippet(snippet)
    }

    suspend fun identifyTrackWithAi(
        rawArtist: String,
        rawTitle: String,
        lyricsSnippet: String? = null
    ): AiResolvedTrack? {
        return repository.identifyTrackWithAi(rawArtist, rawTitle, lyricsSnippet)
    }

    fun saveManualTrackEdit(
        oldPrimaryArtist: String,
        oldTitle: String,
        newArtist: String,
        newTitle: String,
        newGenre: String,
        newReleaseYear: Int?,
        fetchCatalogArtwork: Boolean = true,
        reopenLyricsAfter: Boolean = false
    ) {
        if (newArtist.isBlank() || newTitle.isBlank()) return
        viewModelScope.launch {
            _isBusy.value = true
            _statusMsg.value = "Проверяем по каталогу и сохраняем…"
            val (resolvedArtist, resolvedTitle) = withContext(Dispatchers.IO) {
                repository.applyManualTrackOverride(
                    oldPrimaryArtist = oldPrimaryArtist,
                    oldTitle = oldTitle,
                    newArtist = newArtist,
                    newTitle = newTitle,
                    newGenre = newGenre,
                    newReleaseYear = newReleaseYear,
                    fetchCatalogArtwork = fetchCatalogArtwork
                )
            }
            // Update top route so the open TrackDetailScreen immediately shows the canonical resolved track
            val routes = _detailRoutes.value
            val top = routes.lastOrNull()
            if (top is DetailRoute.Track) {
                _detailRoutes.value = routes.dropLast(1) + DetailRoute.Track(
                    artist = resolvedArtist,
                    title = resolvedTitle,
                    followLive = top.followLive
                )
            }
            _recognitionTarget.value = RecognitionTarget.Hidden
            _isBusy.value = false
            val autoFixed = !resolvedArtist.equals(newArtist.trim(), true) || !resolvedTitle.equals(newTitle.trim(), true)
            _statusMsg.value = if (autoFixed) {
                "Уточнено и запомнено: $resolvedArtist — $resolvedTitle"
            } else {
                "Запомнено: $resolvedArtist — $resolvedTitle"
            }
            if (reopenLyricsAfter) {
                openLyrics(
                    artist = resolvedArtist,
                    title = resolvedTitle,
                    coverUrl = null,
                    durationMs = _lyricsUi.value.durationMs,
                    followLive = _lyricsUi.value.followLive,
                    forceRefresh = true
                )
            }
        }
    }

    fun handleExternalSharedTrack(artist: String, title: String) {
        val cleanArtist = artist.trim()
        val cleanTitle = title.trim()
        if (cleanArtist.isBlank() || cleanTitle.isBlank()) return
        ru.tgwave.stats.service.TelegramMediaListenerService.reportExternalShazamShare(cleanArtist, cleanTitle)
        if (_recognitionTarget.value !is RecognitionTarget.SingleTrack) {
            val lyr = _lyricsUi.value
            val activeDetail = _uiState.value.activeDetail as? DetailScreenState.Track
            val live = liveNowPlaying.value
            val recent = _uiState.value.recentEvents.firstOrNull()
            when {
                lyr.visible -> openTrackRecognition(
                    primaryArtist = ru.tgwave.stats.domain.TelegramMetadataCleaner.extractPrimaryArtist(lyr.artist),
                    displayArtist = lyr.artist,
                    title = lyr.title,
                    genre = ru.tgwave.stats.domain.GenreMapper.DEFAULT_TG_GENRE,
                    releaseYear = null,
                    durationMs = lyr.durationMs,
                    reopenLyricsAfter = true
                )
                activeDetail != null -> openTrackRecognition(
                    primaryArtist = activeDetail.report.primaryArtist,
                    displayArtist = activeDetail.report.artistName,
                    title = activeDetail.report.title,
                    genre = activeDetail.report.genre,
                    releaseYear = activeDetail.report.releaseYear,
                    durationMs = activeDetail.report.recentPlays.firstOrNull { it.durationMs > 0L }?.durationMs ?: 0L,
                    reopenLyricsAfter = false
                )
                live != null -> openTrackRecognition(
                    primaryArtist = ru.tgwave.stats.domain.TelegramMetadataCleaner.extractPrimaryArtist(live.artist),
                    displayArtist = live.artist,
                    title = live.title,
                    genre = live.genre ?: ru.tgwave.stats.domain.GenreMapper.DEFAULT_TG_GENRE,
                    releaseYear = live.releaseYear,
                    durationMs = live.durationMs,
                    reopenLyricsAfter = false
                )
                recent != null -> openTrackRecognition(
                    primaryArtist = recent.primaryArtist,
                    displayArtist = recent.artistsDisplay,
                    title = recent.title,
                    genre = recent.genre,
                    releaseYear = recent.releaseYear,
                    durationMs = recent.durationMs,
                    reopenLyricsAfter = false
                )
                else -> _statusMsg.value = "Получено из Shazam: $cleanArtist — $cleanTitle"
            }
        }
    }

    fun openBatchRecognition() {
        _recognitionTarget.value = RecognitionTarget.UnresolvedPool
    }

    fun openTrackRecognition(
        primaryArtist: String,
        displayArtist: String,
        title: String,
        genre: String,
        releaseYear: Int?,
        durationMs: Long = 0L,
        reopenLyricsAfter: Boolean = false
    ) {
        _recognitionTarget.value = RecognitionTarget.SingleTrack(
            primaryArtist = primaryArtist,
            displayArtist = displayArtist,
            title = title,
            genre = genre,
            releaseYear = releaseYear,
            durationMs = durationMs,
            reopenLyricsAfter = reopenLyricsAfter
        )
    }

    fun closeRecognitionAssistant() {
        TelegramMediaListenerService.stopShazamWatch()
        _recognitionTarget.value = RecognitionTarget.Hidden
    }

    fun startShazamWatch() {
        TelegramMediaListenerService.startShazamWatch(180_000L)
    }

    fun stopShazamWatch() {
        TelegramMediaListenerService.stopShazamWatch()
    }

    fun openDateEvents(dateIso: String) {
        val today = LocalDate.now()
        val parsed = runCatching { LocalDate.parse(dateIso) }.getOrNull() ?: return
        val clamped = if (parsed.isAfter(today)) today else parsed
        _selectedCalendarDate.value = clamped
        _dayExplorerRequest.value = DayExplorerRequest.ByDate(clamped)
    }

    fun openTodayEvents() {
        val today = LocalDate.now()
        _selectedCalendarDate.value = today
        _dayExplorerRequest.value = DayExplorerRequest.ByDate(today)
    }

    fun selectExplorerDate(date: LocalDate) {
        val today = LocalDate.now()
        val clamped = if (date.isAfter(today)) today else date
        _selectedCalendarDate.value = clamped
        _dayExplorerRequest.value = DayExplorerRequest.ByDate(clamped)
    }

    fun openWeekdayEvents(weekdayMon0To6: Int) {
        val safeDay = weekdayMon0To6.coerceIn(0, 6)
        val anchor = when (val cur = _dayExplorerRequest.value) {
            is DayExplorerRequest.ByDate -> cur.date
            is DayExplorerRequest.ByWeekday -> cur.anchorDate
            null -> LocalDate.now()
        }
        _dayExplorerRequest.value = DayExplorerRequest.ByWeekday(safeDay, anchor)
    }

    fun setDayExplorerMode(mode: DayExplorerMode) {
        val cur = _dayExplorerRequest.value ?: return
        when (mode) {
            DayExplorerMode.BY_DATE -> {
                val target = when (cur) {
                    is DayExplorerRequest.ByDate -> cur.date
                    is DayExplorerRequest.ByWeekday -> {
                        _uiState.value.dayExplorer?.matchingWeekdayDates?.firstOrNull()?.first
                            ?: cur.anchorDate
                    }
                }
                selectExplorerDate(target)
            }
            DayExplorerMode.BY_WEEKDAY -> {
                val wd = when (cur) {
                    is DayExplorerRequest.ByDate -> cur.date.dayOfWeek.value - 1
                    is DayExplorerRequest.ByWeekday -> cur.weekdayMon0To6
                }
                openWeekdayEvents(wd)
            }
        }
    }

    fun closeDateEvents() {
        _selectedCalendarDate.value = null
        _dayExplorerRequest.value = null
    }

    private fun buildDayExplorerState(
        req: DayExplorerRequest,
        filter: PeriodFilter
    ): DayExplorerState {
        val zone = java.time.ZoneId.systemDefault()
        val allEvents = repository.loadAllEvents()
        val eventsByDate = allEvents.groupBy { ev ->
            java.time.Instant.ofEpochMilli(ev.playedAtEpochMs).atZone(zone).toLocalDate()
        }
        val filteredEvents = when (filter) {
            is PeriodFilter.Month -> allEvents.filter { ev ->
                val d = java.time.Instant.ofEpochMilli(ev.playedAtEpochMs).atZone(zone).toLocalDate()
                d.year == filter.year && d.monthValue == filter.month
            }
            is PeriodFilter.Year -> allEvents.filter { ev ->
                val d = java.time.Instant.ofEpochMilli(ev.playedAtEpochMs).atZone(zone).toLocalDate()
                d.year == filter.year
            }
            PeriodFilter.AllTime -> allEvents
        }

        val today = LocalDate.now()
        val selectedDate = when (req) {
            is DayExplorerRequest.ByDate -> req.date
            is DayExplorerRequest.ByWeekday -> req.anchorDate
        }
        val selectedWeekday = when (req) {
            is DayExplorerRequest.ByDate -> req.date.dayOfWeek.value - 1
            is DayExplorerRequest.ByWeekday -> req.weekdayMon0To6
        }
        val monday = selectedDate.with(java.time.temporal.TemporalAdjusters.previousOrSame(java.time.DayOfWeek.MONDAY))
        val weekDayMinutes = (0L..6L).map { offset ->
            val d = monday.plusDays(offset)
            val mins = ((eventsByDate[d]?.sumOf { it.listenedMs.coerceAtLeast(0L) } ?: 0L) / 60_000.0)
                .let { kotlin.math.round(it).toInt() }
            d to mins
        }
        val dateEvents = eventsByDate[selectedDate].orEmpty()

        val periodWdEvents = filteredEvents.filter { ev ->
            val d = java.time.Instant.ofEpochMilli(ev.playedAtEpochMs).atZone(zone).toLocalDate()
            (d.dayOfWeek.value - 1) == selectedWeekday
        }
        val useFallbackAllTime = periodWdEvents.isEmpty() && filter !is PeriodFilter.AllTime
        val effectiveWdEvents = if (useFallbackAllTime) {
            allEvents.filter { ev ->
                val d = java.time.Instant.ofEpochMilli(ev.playedAtEpochMs).atZone(zone).toLocalDate()
                (d.dayOfWeek.value - 1) == selectedWeekday
            }
        } else {
            periodWdEvents
        }
        val matchingDates = linkedMapOf<LocalDate, Long>()
        if ((today.dayOfWeek.value - 1) == selectedWeekday) {
            matchingDates[today] = eventsByDate[today]?.sumOf { it.listenedMs.coerceAtLeast(0L) } ?: 0L
        }
        for (ev in effectiveWdEvents) {
            val d = java.time.Instant.ofEpochMilli(ev.playedAtEpochMs).atZone(zone).toLocalDate()
            matchingDates[d] = (matchingDates[d] ?: 0L) + ev.listenedMs.coerceAtLeast(0L)
        }
        val sortedDates = matchingDates.entries
            .sortedByDescending { it.key }
            .map { (d, ms) -> d to kotlin.math.round(ms / 60_000.0).toInt() }

        return DayExplorerState(
            mode = if (req is DayExplorerRequest.ByDate) DayExplorerMode.BY_DATE else DayExplorerMode.BY_WEEKDAY,
            selectedDate = selectedDate,
            selectedWeekdayMon0To6 = selectedWeekday,
            dateEvents = dateEvents,
            weekdayEvents = effectiveWdEvents,
            weekDayMinutes = weekDayMinutes,
            matchingWeekdayDates = sortedDates,
            weekdayShowsAllTimeFallback = useFallbackAllTime && effectiveWdEvents.isNotEmpty()
        )
    }

    fun popDetail() {
        val current = _detailRoutes.value
        if (current.isNotEmpty()) {
            _detailRoutes.value = current.dropLast(1)
        }
    }

    fun openWrappedStories() {
        _showWrapped.value = true
    }

    fun closeWrappedStories() {
        _showWrapped.value = false
    }

    fun setFuzzyMatching(enabled: Boolean) {
        repository.setFuzzyMatchingEnabled(enabled)
    }

    fun refreshPermissions() {
        val ctx = getApplication<Application>()
        val hasAccess = TelegramMediaListenerService.isNotificationAccessGranted(ctx)
        if (hasAccess) {
            TelegramMediaListenerService.ensureServiceBound(ctx)
        }
        _uiState.value = _uiState.value.copy(
            hasNotificationAccess = hasAccess,
            isIgnoringBatteryOpt = TelegramMediaListenerService.isIgnoringBatteryOptimizations(ctx),
            isListenerBound = TelegramMediaListenerService.isServiceConnected,
            hasAudioPermission = hasRecordAudioPermission(ctx),
            installedTelegramClients = TelegramMediaListenerService.detectInstalledTelegramClients(ctx),
            installedSources = MediaSources.detectInstalledGroups(ctx),
            enabledSources = repository.enabledSources.value,
            telegramMusicBot = repository.telegramMusicBot.value
        )
    }

    fun rebindListenerService() {
        val ctx = getApplication<Application>()
        TelegramMediaListenerService.ensureServiceBound(ctx, forceToggle = true)
        _statusMsg.value = "Перезапускаем перехватчик музыки Telegram..."
        viewModelScope.launch {
            kotlinx.coroutines.delay(900L)
            refreshPermissions()
        }
    }

    fun loadDemoData() {
        if (_isBusy.value) return
        viewModelScope.launch {
            _isBusy.value = true
            _statusMsg.value = "Генерируем инфографику и подтягиваем обложки..."
            withContext(Dispatchers.IO) {
                repository.seedDemoData()
            }
            _isBusy.value = false
            _statusMsg.value = "Демо-данные загружены! Графики обновлены."
        }
    }

    fun removeDemoData() {
        if (_isBusy.value) return
        viewModelScope.launch {
            _isBusy.value = true
            val count = withContext(Dispatchers.IO) { repository.clearDemoData() }
            _isBusy.value = false
            _statusMsg.value = "Удалено $count демо-прослушиваний. Реальная статистика сохранена."
        }
    }

    fun refreshEnrichments() {
        if (_isBusy.value) return
        viewModelScope.launch {
            _isBusy.value = true
            _statusMsg.value = "Перепроверяем названия, годы, жанры и обложки..."
            val updated = withContext(Dispatchers.IO) { repository.refreshAllEnrichments(force = true) }
            _isBusy.value = false
            _statusMsg.value = "Обновлено треков: $updated"
        }
    }

    fun snapshotUnresolvedPool(items: List<UnresolvedTrackItem>) {
        snapshottedUnresolvedPool = items.toList()
    }

    fun applyBatchAiResponse(rawResponse: String) {
        if (_isBusy.value) return
        val pool = snapshottedUnresolvedPool.ifEmpty { _uiState.value.unresolvedTracks }
        if (pool.isEmpty()) {
            _statusMsg.value = "Список неопознанных треков уже пуст"
            return
        }
        viewModelScope.launch {
            _isBusy.value = true
            _statusMsg.value = "Применяем ответы ИИ…"
            val (applied, _, poolSize) = withContext(Dispatchers.IO) {
                repository.applyBatchAiResolution(pool, rawResponse)
            }
            if (applied > 0) {
                snapshottedUnresolvedPool = emptyList()
            }
            _isBusy.value = false
            _statusMsg.value = if (applied > 0) {
                "Обновлено $applied из $poolSize треков (обложки догружаются…)"
            } else {
                "Не удалось разобрать JSON-ответ ИИ — проверь формат"
            }
        }
    }

    fun dismissUnresolvedTrack(primaryArtist: String, title: String) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                repository.dismissUnresolvedTrack(primaryArtist, title)
            }
            _statusMsg.value = "Трек отмечен как проверенный"
        }
    }

    fun refreshSingleTrack(primaryArtist: String, title: String) {
        if (_isBusy.value) return
        viewModelScope.launch {
            _isBusy.value = true
            _statusMsg.value = "Обновляем инфу о треке из каталогов…"
            val enriched = withContext(Dispatchers.IO) {
                repository.refreshSingleTrack(primaryArtist, title)
            }
            if (enriched.wasOffline) {
                _statusMsg.value = "Нет интернета для обновления"
            } else {
                val updatedArtist = enriched.canonicalArtist
                    ?.takeIf { it.isNotBlank() && (enriched.isVerified || primaryArtist == "Неизвестный артист") }
                    ?: primaryArtist
                val updatedTitle = enriched.canonicalTitle
                    ?.takeIf { it.isNotBlank() && (enriched.isVerified || primaryArtist == "Неизвестный артист") }
                    ?: title
                val routes = _detailRoutes.value
                val top = routes.lastOrNull()
                if (top is DetailRoute.Track &&
                    (!updatedArtist.equals(top.artist, ignoreCase = true) ||
                        !updatedTitle.equals(top.title, ignoreCase = true))
                ) {
                    _detailRoutes.value = routes.dropLast(1) + DetailRoute.Track(
                        artist = updatedArtist,
                        title = updatedTitle,
                        followLive = top.followLive
                    )
                }
                val yearSuffix = enriched.releaseYear?.let { " ($it)" }.orEmpty()
                _statusMsg.value = "Инфа обновлена: $updatedArtist — $updatedTitle$yearSuffix"
            }
            _isBusy.value = false
        }
    }

    fun clearAllData() {
        if (_isBusy.value) return
        viewModelScope.launch {
            _isBusy.value = true
            withContext(Dispatchers.IO) { repository.clearAllData() }
            _isBusy.value = false
            _statusMsg.value = "Вся локальная история очищена."
        }
    }

    fun exportCsv(context: Context) {
        if (_isBusy.value) return
        viewModelScope.launch {
            _isBusy.value = true
            val file = withContext(Dispatchers.IO) {
                val events = repository.loadAllEvents()
                StatsDataExporter.buildCsvFile(context, events)
            }
            _isBusy.value = false
            StatsDataExporter.launchShareIntent(
                context = context,
                file = file,
                mimeType = "text/csv",
                chooserTitle = "Выгрузить историю в CSV"
            )
        }
    }

    fun exportJson(context: Context) {
        if (_isBusy.value) return
        viewModelScope.launch {
            _isBusy.value = true
            val file = withContext(Dispatchers.IO) {
                val events = repository.loadAllEvents()
                val report = _uiState.value.report
                StatsDataExporter.buildJsonFile(context, report, events)
            }
            _isBusy.value = false
            StatsDataExporter.launchShareIntent(
                context = context,
                file = file,
                mimeType = "application/json",
                chooserTitle = "Выгрузить отчёт в JSON"
            )
        }
    }

    fun dismissStatusMessage() {
        _statusMsg.value = null
    }

    fun deleteEvent(id: Long) {
        viewModelScope.launch {
            val removed = withContext(Dispatchers.IO) { repository.deleteEvent(id) }
            _statusMsg.value = if (removed > 0) "Удалено: $removed прослушиваний" else "Запись не найдена"
        }
    }

    fun deleteTrack(artist: String, title: String) {
        viewModelScope.launch {
            val removed = withContext(Dispatchers.IO) { repository.deleteTrack(artist, title) }
            if (_detailRoutes.value.lastOrNull() is DetailRoute.Track) {
                popDetail()
            }
            _statusMsg.value = if (removed > 0) "Удалено: $removed прослушиваний" else "Трек не найден"
        }
    }

    fun deleteArtist(artist: String) {
        viewModelScope.launch {
            val removed = withContext(Dispatchers.IO) { repository.deleteArtist(artist) }
            if (_detailRoutes.value.lastOrNull() is DetailRoute.Artist) {
                popDetail()
            }
            _statusMsg.value = if (removed > 0) "Удалено: $removed прослушиваний" else "Исполнитель не найден"
        }
    }

    private data class Tuple5<A, B, C, D, E>(
        val first: A,
        val second: B,
        val third: C,
        val fourth: D,
        val fifth: E
    )

    private data class Quad<A, B, C, D>(
        val first: A,
        val second: B,
        val third: C,
        val fourth: D
    )
}
