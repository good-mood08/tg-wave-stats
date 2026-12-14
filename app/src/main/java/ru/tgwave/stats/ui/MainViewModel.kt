package ru.tgwave.stats.ui

import android.app.Application
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ru.tgwave.stats.data.StatsRepository
import ru.tgwave.stats.domain.ArtistDetailReport
import ru.tgwave.stats.domain.GenreDetailReport
import ru.tgwave.stats.domain.ListeningEvent
import ru.tgwave.stats.domain.LiveNowPlaying
import ru.tgwave.stats.domain.PeriodFilter
import ru.tgwave.stats.domain.PeriodReport
import ru.tgwave.stats.domain.StatsCalculator
import ru.tgwave.stats.domain.TrackDetailReport
import ru.tgwave.stats.domain.YearMonthKey
import ru.tgwave.stats.service.TelegramMediaListenerService
import ru.tgwave.stats.share.StatsDataExporter
import ru.tgwave.stats.ui.audio.hasRecordAudioPermission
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
    data class Track(val report: TrackDetailReport, val periodLabel: String) : DetailScreenState
}

private sealed interface DetailRoute {
    data class Artist(val name: String) : DetailRoute
    data class Genre(val name: String) : DetailRoute
    data class Track(val artist: String, val title: String) : DetailRoute
}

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
    val hasNotificationAccess: Boolean = false,
    val isIgnoringBatteryOpt: Boolean = false,
    val isListenerBound: Boolean = false,
    val hasAudioPermission: Boolean = false,
    val installedTelegramClients: List<Pair<String, String>> = emptyList(),
    val fuzzyMatchingEnabled: Boolean = true,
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
    private val _showWrapped = MutableStateFlow(false)
    private val _isBusy = MutableStateFlow(false)
    private val _statusMsg = MutableStateFlow<String?>(null)

    private val _uiState = MutableStateFlow(MainUiState())
    val uiState: StateFlow<MainUiState> = _uiState.asStateFlow()

    val liveNowPlaying: StateFlow<LiveNowPlaying?> = repository.liveNowPlaying

    init {
        refreshPermissions()
        viewModelScope.launch {
            combine(
                _selectedTab,
                _selectedFilter,
                repository.eventsVersion,
                _detailRoutes,
                _showWrapped
            ) { tab, filter, _, routes, showWrapped ->
                Tuple5(tab, filter, routes, showWrapped, Unit)
            }.collect { (tab, filter, routes, showWrapped, _) ->
                val (report, recent, months, detailState) = withContext(Dispatchers.IO) {
                    val rep = repository.loadReport(filter)
                    val rec = repository.loadRecentEvents(15)
                    val m = repository.loadAvailableYearMonths()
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
                            periodLabel = rep.periodLabel
                        )
                        null -> null
                    }
                    Quad(rep, rec, m, det)
                }
                _uiState.value = _uiState.value.copy(
                    selectedTab = tab,
                    requestedChartSection = _requestedChartSection.value,
                    selectedFilter = filter,
                    report = report,
                    recentEvents = recent,
                    availableYearMonths = months,
                    activeDetail = detailState,
                    fuzzyMatchingEnabled = repository.fuzzyMatchingEnabled.value,
                    showWrappedStories = showWrapped
                )
            }
        }
        viewModelScope.launch {
            _selectedCalendarDate.collect { date ->
                val events = if (date != null) {
                    withContext(Dispatchers.IO) { repository.loadEventsForDate(date) }
                } else {
                    emptyList()
                }
                _uiState.value = _uiState.value.copy(
                    selectedCalendarDate = date,
                    selectedDateEvents = events
                )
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

    fun openArtist(artistName: String) {
        if (artistName.isBlank()) return
        _detailRoutes.value = _detailRoutes.value + DetailRoute.Artist(artistName.trim())
    }

    fun openGenre(genreName: String) {
        if (genreName.isBlank()) return
        _detailRoutes.value = _detailRoutes.value + DetailRoute.Genre(genreName.trim())
    }

    fun openTrack(artistName: String, title: String) {
        if (title.isBlank()) return
        _detailRoutes.value = _detailRoutes.value + DetailRoute.Track(
            artist = artistName.trim(),
            title = title.trim()
        )
    }

    fun openDateEvents(dateIso: String) {
        val parsed = runCatching { LocalDate.parse(dateIso) }.getOrNull() ?: return
        _selectedCalendarDate.value = parsed
    }

    fun closeDateEvents() {
        _selectedCalendarDate.value = null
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
            installedTelegramClients = TelegramMediaListenerService.detectInstalledTelegramClients(ctx)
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
            _statusMsg.value = "Подтягиваем HD-обложки, жанры и годы выпуска..."
            val updated = withContext(Dispatchers.IO) { repository.refreshAllEnrichments(force = true) }
            _isBusy.value = false
            _statusMsg.value = "Обновлено треков: $updated"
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
