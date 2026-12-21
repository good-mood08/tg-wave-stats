package ru.tgwave.stats

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ru.tgwave.stats.domain.ListeningEvent
import ru.tgwave.stats.service.OemBackgroundHelper
import ru.tgwave.stats.share.LyricQuoteExporter
import ru.tgwave.stats.share.ReportImageExporter
import ru.tgwave.stats.ui.AppTab
import ru.tgwave.stats.ui.ChartSection
import ru.tgwave.stats.ui.DetailScreenState
import ru.tgwave.stats.ui.MainViewModel
import ru.tgwave.stats.ui.audio.rememberAudioSyncPermissionState
import ru.tgwave.stats.ui.audio.rememberLiveBeatFrame
import ru.tgwave.stats.ui.components.ArtworkFullscreenOverlay
import ru.tgwave.stats.ui.components.ArtworkImage
import ru.tgwave.stats.ui.components.FullscreenArtworkRequest
import ru.tgwave.stats.ui.components.KaraokeLyricsOverlay
import ru.tgwave.stats.ui.components.RecognitionAssistantOverlay
import ru.tgwave.stats.ui.components.RecognitionTarget
import ru.tgwave.stats.ui.components.LocalArtworkViewer
import ru.tgwave.stats.ui.components.YandexBottomBar
import ru.tgwave.stats.ui.components.YandexMiniPlayerBar
import ru.tgwave.stats.ui.components.formatTrackTime
import ru.tgwave.stats.ui.screens.ArtistDetailScreen
import ru.tgwave.stats.ui.screens.ChartsScreen
import ru.tgwave.stats.ui.screens.GenreDetailScreen
import ru.tgwave.stats.ui.screens.SettingsScreen
import ru.tgwave.stats.ui.screens.TastesScreen
import ru.tgwave.stats.ui.screens.TrackDetailScreen
import ru.tgwave.stats.ui.screens.WaveHomeScreen
import ru.tgwave.stats.ui.theme.TGWaveTheme
import ru.tgwave.stats.ui.theme.YandexColors
import ru.tgwave.stats.ui.wrapped.WrappedStoriesOverlay
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

class MainActivity : ComponentActivity() {

    private val viewModel: MainViewModel by viewModels()

    override fun onStart() {
        super.onStart()
        viewModel.onAppForegroundChanged(true)
    }

    override fun onStop() {
        viewModel.onAppForegroundChanged(false)
        super.onStop()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleShareIntent(intent)
    }

    private fun handleShareIntent(intent: Intent?) {
        if (intent?.action != Intent.ACTION_SEND) return
        val type = intent.type ?: return
        if (!type.startsWith("text/")) return
        val sharedText = intent.getStringExtra(Intent.EXTRA_TEXT)?.trim().orEmpty()
        if (sharedText.isBlank()) return
        val parsed = parseShazamShareText(sharedText) ?: return
        viewModel.handleExternalSharedTrack(parsed.first, parsed.second)
        intent.action = null
    }

    private fun parseShazamShareText(raw: String): Pair<String, String>? {
        val text = raw
            .replace(Regex("https?://\\S+"), "")
            .replace('\n', ' ')
            .replace(Regex("\\s{2,}"), " ")
            .trim()
        if (text.isBlank()) return null

        val patterns = listOf(
            // RU: "Я использую Shazam, чтобы найти <Title> исполнителя <Artist>."
            Regex("(?i)(?:использую\\s+shazam[^\\p{L}]*?(?:найти|узнать)|мое\\s+открытие\\s+на\\s+shazam:?|открыл[а]?\\s+в\\s+shazam:?)\\s+(.+?)\\s+(?:исполнителя|от|—|–|-)\\s+(.+?)\\.?$"),
            // RU: "Послушай <Title> от <Artist>"
            Regex("(?i)послушай\\s+(.+?)\\s+от\\s+(.+?)\\.?$"),
            // EN: "I used Shazam to discover <Title> by <Artist>."
            Regex("(?i)(?:used\\s+shazam\\s+to\\s+discover|listen\\s+to|check\\s+out)\\s+(.+?)\\s+by\\s+(.+?)\\.?$")
        )
        for (p in patterns) {
            val m = p.find(text)
            if (m != null) {
                val title = m.groupValues[1].trim().trim('"', '«', '»', '.', ' ')
                val artist = m.groupValues[2].trim().trim('"', '«', '»', '.', ' ')
                if (title.isNotBlank() && artist.isNotBlank()) return artist to title
            }
        }
        // Fallback: "Artist — Title" or "Artist - Title"
        val sep = Regex("\\s+[—–\\-]\\s+").find(text)
        if (sep != null) {
            val left = text.substring(0, sep.range.first).trim()
            val right = text.substring(sep.range.last + 1).trim().trimEnd('.')
            if (left.length in 2..80 && right.length in 2..100) {
                return left to right
            }
        }
        return null
    }

    override fun onResume() {
        super.onResume()
        viewModel.refreshPermissions()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )
        handleShareIntent(intent)

        setContent {
            TGWaveTheme {
                val state by viewModel.uiState.collectAsState()
                val liveNowPlaying by viewModel.liveNowPlaying.collectAsState()
                val snackbarHostState = remember { SnackbarHostState() }
                var isHomeHeroVisible by remember { mutableStateOf(true) }
                var fullscreenArtwork by remember { mutableStateOf<FullscreenArtworkRequest?>(null) }
                var lastLiveSnapshot by remember { mutableStateOf(liveNowPlaying) }
                if (liveNowPlaying != null) {
                    lastLiveSnapshot = liveNowPlaying
                }
                val (hasAudioPermission, requestAudioPermission) = rememberAudioSyncPermissionState {
                    viewModel.refreshPermissions()
                }
                val activeTrackDetail = state.activeDetail as? DetailScreenState.Track
                val isDetailOnLiveTrack = activeTrackDetail != null && liveNowPlaying != null &&
                    liveNowPlaying!!.title.equals(activeTrackDetail.report.title, ignoreCase = true) &&
                    (liveNowPlaying!!.artist.equals(activeTrackDetail.report.artistName, ignoreCase = true) ||
                        liveNowPlaying!!.artist.contains(activeTrackDetail.report.primaryArtist, ignoreCase = true))
                val isLyricsOnLiveTrack = state.lyricsUi.visible && liveNowPlaying != null &&
                    liveNowPlaying!!.title.equals(state.lyricsUi.title, ignoreCase = true) &&
                    (liveNowPlaying!!.artist.equals(state.lyricsUi.artist, ignoreCase = true) ||
                        liveNowPlaying!!.artist.contains(state.lyricsUi.artist, ignoreCase = true))
                val isMiniBarVisible = state.selectedTab != AppTab.SETTINGS &&
                    state.activeDetail == null &&
                    liveNowPlaying != null &&
                    !(state.selectedTab == AppTab.WAVE && isHomeHeroVisible)
                val isBeatVisuallyNeeded = !state.showWrappedStories &&
                    state.recognitionTarget is RecognitionTarget.Hidden &&
                    !state.lyricsUi.visible && (
                        isDetailOnLiveTrack ||
                            (state.activeDetail == null && state.selectedTab == AppTab.WAVE && isHomeHeroVisible)
                        )
                val shazamCatch by viewModel.shazamCatch.collectAsState()
                val liveBeat = rememberLiveBeatFrame(
                    isPlaying = liveNowPlaying?.isPlaying == true,
                    positionMs = liveNowPlaying?.positionMs ?: 0L,
                    trackBpm = liveNowPlaying?.bpm ?: state.recentEvents.firstOrNull()?.bpm,
                    hasAudioPermission = hasAudioPermission,
                    trackKey = liveNowPlaying?.let { "${it.artist}::${it.title}" },
                    enabled = isBeatVisuallyNeeded
                )

                BackHandler(enabled = state.lyricsUi.visible) {
                    viewModel.closeLyrics()
                }
                BackHandler(enabled = !state.lyricsUi.visible && state.activeDetail != null) {
                    viewModel.popDetail()
                }
                BackHandler(enabled = !state.lyricsUi.visible && state.activeDetail == null && state.selectedTab == AppTab.SETTINGS) {
                    viewModel.selectTab(AppTab.WAVE)
                }

                LaunchedEffect(state.statusBannerMessage) {
                    val msg = state.statusBannerMessage
                    if (!msg.isNullOrBlank()) {
                        snackbarHostState.showSnackbar(msg)
                        viewModel.dismissStatusMessage()
                    }
                }

                val hdMiniCover = remember(liveNowPlaying?.title, liveNowPlaying?.coverUrl, state.recentEvents, state.report.topTracks) {
                    liveNowPlaying?.coverUrl?.takeIf { it.startsWith("http") } ?: run {
                        val title = liveNowPlaying?.title ?: return@run null
                        state.report.topTracks.firstOrNull {
                            it.title.equals(title, ignoreCase = true) && it.coverUrl?.startsWith("http") == true
                        }?.coverUrl ?: state.recentEvents.firstOrNull {
                            it.title.equals(title, ignoreCase = true) && it.coverUrl?.startsWith("http") == true
                        }?.coverUrl
                    }
                }

                CompositionLocalProvider(LocalArtworkViewer provides { fullscreenArtwork = it }) {
                    Box(modifier = Modifier.fillMaxSize()) {
                    Scaffold(
                        containerColor = YandexColors.Background,
                        contentWindowInsets = WindowInsets(0, 0, 0, 0),
                        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
                        bottomBar = {
                            if (state.selectedTab != AppTab.SETTINGS && state.activeDetail == null) {
                                val showMiniBar = liveNowPlaying != null &&
                                    !(state.selectedTab == AppTab.WAVE && isHomeHeroVisible)
                                Column {
                                    AnimatedVisibility(
                                        visible = showMiniBar,
                                        enter = expandVertically() + fadeIn(),
                                        exit = shrinkVertically() + fadeOut()
                                    ) {
                                        lastLiveSnapshot?.let { snap ->
                                            YandexMiniPlayerBar(
                                                liveNowPlaying = snap,
                                                coverUrl = snap.coverUrl ?: hdMiniCover,
                                                beat = liveBeat,
                                                onClick = { viewModel.openLiveTrack() },
                                                onOpenLyrics = { viewModel.openLiveLyrics() }
                                            )
                                        }
                                    }
                                    YandexBottomBar(
                                        selectedTab = state.selectedTab,
                                        onSelectTab = viewModel::selectTab
                                    )
                                }
                            }
                        }
                    ) { innerPadding ->
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(innerPadding)
                        ) {
                            when (state.selectedTab) {
                                AppTab.WAVE -> WaveHomeScreen(
                                    state = state,
                                    liveNowPlaying = liveNowPlaying,
                                    beat = liveBeat,
                                    hasAudioPermission = hasAudioPermission,
                                    onRequestAudioPermission = requestAudioPermission,
                                    onSelectFilter = viewModel::selectFilter,
                                    onOpenWrapped = viewModel::openWrappedStories,
                                    onSharePng = {
                                        ReportImageExporter.shareReportAsPng(this@MainActivity, state.report)
                                    },
                                    onOpenNotificationSettings = ::openNotificationAccessSettings,
                                    onOpenCharts = { section -> viewModel.openCharts(section) },
                                    onOpenSettings = { viewModel.selectTab(AppTab.SETTINGS) },
                                    onOpenArtist = viewModel::openArtist,
                                    onOpenGenre = viewModel::openGenre,
                                    onOpenTrack = viewModel::openTrack,
                                    onOpenLiveTrack = viewModel::openLiveTrack,
                                    onOpenLiveLyrics = viewModel::openLiveLyrics,
                                    onOpenDate = viewModel::openDateEvents,
                                    onDeleteEvent = viewModel::deleteEvent,
                                    onDeleteTrack = viewModel::deleteTrack,
                                    onDeleteArtist = viewModel::deleteArtist,
                                    onHeroVisibilityChanged = { isHomeHeroVisible = it }
                                )
                                AppTab.CHARTS -> ChartsScreen(
                                    state = state,
                                    onSelectFilter = viewModel::selectFilter,
                                    onOpenArtist = viewModel::openArtist,
                                    onOpenGenre = viewModel::openGenre,
                                    onOpenTrack = viewModel::openTrack
                                )
                                AppTab.TASTES -> TastesScreen(
                                    state = state,
                                    onSelectFilter = viewModel::selectFilter,
                                    onOpenArtist = viewModel::openArtist,
                                    onOpenGenre = viewModel::openGenre,
                                    onOpenTrack = viewModel::openTrack,
                                    onOpenArtistsChart = { viewModel.openCharts(ChartSection.ARTISTS) },
                                    onOpenYearsChart = { viewModel.openCharts(ChartSection.YEARS) },
                                    onOpenWrapped = viewModel::openWrappedStories
                                )
                                AppTab.SETTINGS -> SettingsScreen(
                                    state = state,
                                    onBack = { viewModel.selectTab(AppTab.WAVE) },
                                    onOpenNotificationSettings = ::openNotificationAccessSettings,
                                    onRequestIgnoreBattery = ::requestIgnoreBatteryOptimizations,
                                    onOpenMiuiAutostart = ::openMiuiAutostartSettings,
                                    onOpenMiuiBattery = ::openMiuiBatterySettings,
                                    onRequestAudioPermission = requestAudioPermission,
                                    onUpdateAiSettings = viewModel::updateAiSettings,
                                    onApplyBatchAiResponse = viewModel::applyBatchAiResponse,
                                    onSnapshotUnresolvedPool = viewModel::snapshotUnresolvedPool,
                                    onDismissUnresolvedTrack = viewModel::dismissUnresolvedTrack,
                                    onOpenBatchRecognition = viewModel::openBatchRecognition,
                                    onRebindService = viewModel::rebindListenerService,
                                    onRefreshEnrichments = viewModel::refreshEnrichments,
                                    onExportCsv = { viewModel.exportCsv(this@MainActivity) },
                                    onExportJson = { viewModel.exportJson(this@MainActivity) },
                                    onSharePng = {
                                        ReportImageExporter.shareReportAsPng(this@MainActivity, state.report)
                                    },
                                    onLoadDemoData = viewModel::loadDemoData,
                                    onRemoveDemoData = viewModel::removeDemoData,
                                    onClearAllData = viewModel::clearAllData
                                )
                            }
                        }
                    }

                    when (val detail = state.activeDetail) {
                        is DetailScreenState.Artist -> ArtistDetailScreen(
                            detail = detail.report,
                            periodLabel = detail.periodLabel,
                            onDeleteArtist = viewModel::deleteArtist,
                            onBack = viewModel::popDetail,
                            onOpenGenre = viewModel::openGenre,
                            onOpenTrack = viewModel::openTrack
                        )
                        is DetailScreenState.Genre -> GenreDetailScreen(
                            detail = detail.report,
                            periodLabel = detail.periodLabel,
                            onBack = viewModel::popDetail,
                            onOpenArtist = viewModel::openArtist,
                            onOpenTrack = viewModel::openTrack
                        )
                        is DetailScreenState.Track -> TrackDetailScreen(
                            detail = detail.report,
                            periodLabel = detail.periodLabel,
                            followLive = detail.followLive,
                            liveNowPlaying = liveNowPlaying,
                            liveBeat = liveBeat,
                            hasAudioPermission = hasAudioPermission,
                            aiEnabled = state.aiSettings.enabled && state.aiSettings.apiKey.isNotBlank(),
                            onRequestAudioPermission = requestAudioPermission,
                            onTogglePlayPause = viewModel::togglePlayPause,
                            onSkipPrevious = viewModel::skipToPrevious,
                            onSkipNext = viewModel::skipToNext,
                            onOpenLyrics = { artist, title, coverUrl, durMs, follow ->
                                viewModel.openLyrics(artist, title, coverUrl, durMs, follow)
                            },
                            onSearchByLyrics = { snippet -> viewModel.searchTrackByLyrics(snippet) },
                            onIdentifyWithAi = { artist, title, snippet ->
                                viewModel.identifyTrackWithAi(artist, title, snippet)
                            },
                            onSaveManualEdit = { oldPrimary, oldTitle, newArtist, newTitle, newGenre, newYear ->
                                viewModel.saveManualTrackEdit(oldPrimary, oldTitle, newArtist, newTitle, newGenre, newYear)
                            },
                            isBusy = state.isBusy,
                            onRefreshTrackInfo = viewModel::refreshSingleTrack,
                            onOpenTrackRecognition = { d ->
                                viewModel.openTrackRecognition(
                                    primaryArtist = d.primaryArtist,
                                    displayArtist = d.artistName,
                                    title = d.title,
                                    genre = d.genre,
                                    releaseYear = d.releaseYear,
                                    durationMs = d.recentPlays.firstOrNull { it.durationMs > 0L }?.durationMs ?: 0L,
                                    reopenLyricsAfter = false
                                )
                            },
                            onDeleteTrack = viewModel::deleteTrack,
                            onBack = viewModel::popDetail,
                            onOpenArtist = viewModel::openArtist,
                            onOpenGenre = viewModel::openGenre
                        )
                        null -> Unit
                    }

                    state.selectedCalendarDate?.let { pickedDate ->
                        DayEventsDialog(
                            date = pickedDate,
                            events = state.selectedDateEvents,
                            onOpenTrack = { artist, title ->
                                viewModel.closeDateEvents()
                                viewModel.openTrack(artist, title)
                            },
                            onDismiss = viewModel::closeDateEvents
                        )
                    }

                    if (state.showWrappedStories) {
                        WrappedStoriesOverlay(
                            report = state.report,
                            onClose = viewModel::closeWrappedStories,
                            externalPaused = fullscreenArtwork != null,
                            onShareReport = { posterStyle ->
                                ReportImageExporter.shareReportAsPng(
                                    context = this@MainActivity,
                                    report = state.report,
                                    style = posterStyle
                                )
                            }
                        )
                    }

                    if (state.lyricsUi.visible) {
                        val lyr = state.lyricsUi
                        val quoteScope = rememberCoroutineScope()
                        val liveForLyrics = liveNowPlaying?.takeIf {
                            it.title.equals(lyr.title, ignoreCase = true) &&
                                (it.artist.equals(lyr.artist, ignoreCase = true) ||
                                    it.artist.contains(lyr.artist, ignoreCase = true))
                        }
                        val lyrCover = liveForLyrics?.coverUrl ?: lyr.coverUrl ?: hdMiniCover
                        val lyrBmp = if ((liveForLyrics?.coverUrl ?: lyr.coverUrl).isNullOrBlank()) liveForLyrics?.coverBitmap else null
                        KaraokeLyricsOverlay(
                            title = lyr.title,
                            artist = lyr.artist,
                            coverUrl = lyrCover,
                            directBitmap = lyrBmp,
                            isLiveTrack = liveForLyrics != null,
                            liveNowPlaying = liveForLyrics,
                            beat = if (liveForLyrics?.isPlaying == true) liveBeat else ru.tgwave.stats.ui.audio.BeatFrame.IDLE,
                            lyrics = lyr.lyrics,
                            isLoading = lyr.isLoading,
                            errorMessage = lyr.errorMessage,
                            onSeekTo = viewModel::seekPlayback,
                            onTogglePlayPause = viewModel::togglePlayPause,
                            onSkipPrevious = viewModel::skipToPrevious,
                            onSkipNext = viewModel::skipToNext,
                            onShareQuote = { chosenLines ->
                                quoteScope.launch {
                                    LyricQuoteExporter.shareQuoteCard(
                                        context = this@MainActivity,
                                        title = lyr.title,
                                        artist = lyr.artist,
                                        coverUrl = lyrCover,
                                        directBitmap = lyrBmp,
                                        lines = chosenLines
                                    )
                                }
                            },
                            onOpenRecognitionAssistant = {
                                viewModel.openTrackRecognition(
                                    primaryArtist = ru.tgwave.stats.domain.TelegramMetadataCleaner.extractPrimaryArtist(lyr.artist),
                                    displayArtist = lyr.artist,
                                    title = lyr.title,
                                    genre = ru.tgwave.stats.domain.GenreMapper.DEFAULT_TG_GENRE,
                                    releaseYear = null,
                                    durationMs = lyr.durationMs,
                                    reopenLyricsAfter = true
                                )
                            },
                            onPasteCustomLyrics = viewModel::pasteCustomLyrics,
                            onRetry = viewModel::retryLyrics,
                            onClose = viewModel::closeLyrics
                        )
                    }

                    RecognitionAssistantOverlay(
                        target = state.recognitionTarget,
                        unresolvedItems = state.unresolvedTracks,
                        shazamCatch = shazamCatch,
                        isBusy = state.isBusy,
                        onStartShazamWatch = viewModel::startShazamWatch,
                        onStopShazamWatch = viewModel::stopShazamWatch,
                        onSearchByLyrics = { q -> viewModel.searchTrackByLyrics(q) },
                        onApplySingleEdit = { oldPrimary, oldTitle, newArtist, newTitle, newGenre, newYear, reopenLyrics ->
                            viewModel.saveManualTrackEdit(
                                oldPrimaryArtist = oldPrimary,
                                oldTitle = oldTitle,
                                newArtist = newArtist,
                                newTitle = newTitle,
                                newGenre = newGenre,
                                newReleaseYear = newYear,
                                reopenLyricsAfter = reopenLyrics
                            )
                        },
                        onSnapshotUnresolvedPool = viewModel::snapshotUnresolvedPool,
                        onApplyBatchResponse = viewModel::applyBatchAiResponse,
                        onDismissUnresolvedTrack = viewModel::dismissUnresolvedTrack,
                        onClose = viewModel::closeRecognitionAssistant
                    )

                    ArtworkFullscreenOverlay(
                        request = fullscreenArtwork,
                        onDismiss = { fullscreenArtwork = null }
                    )
                    }
                }
            }
        }
    }

    private fun openNotificationAccessSettings() {
        val intent = Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        startActivity(intent)
    }

    private fun requestIgnoreBatteryOptimizations() {
        try {
            val intent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
                data = Uri.parse("package:$packageName")
            }
            startActivity(intent)
        } catch (_: Throwable) {
            val fallback = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
            startActivity(fallback)
        }
    }

    private fun openMiuiAutostartSettings() {
        OemBackgroundHelper.openAutostartSettings(this)
    }

    private fun openMiuiBatterySettings() {
        OemBackgroundHelper.openBackgroundBatterySettings(this)
    }
}

@androidx.compose.runtime.Composable
private fun DayEventsDialog(
    date: LocalDate,
    events: List<ListeningEvent>,
    onOpenTrack: (String, String) -> Unit,
    onDismiss: () -> Unit
) {
    val dateTitle = date.format(DateTimeFormatter.ofPattern("d MMMM yyyy", Locale("ru")))
    val totalMins = (events.sumOf { it.listenedMs.coerceAtLeast(0L) } / 60_000.0).roundToInt()

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = YandexColors.SurfaceElevated,
        title = {
            Column {
                Text(dateTitle, color = YandexColors.TextPrimary, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                Text(
                    "$totalMins мин · ${events.size} прослушиваний",
                    color = YandexColors.Yellow,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        },
        text = {
            if (events.isEmpty()) {
                Text("За этот день нет записей", color = YandexColors.TextSecondary)
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 360.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    items(events, key = { "${it.id}_${it.playedAtEpochMs}" }) { event ->
                        val timeText = Instant.ofEpochMilli(event.playedAtEpochMs)
                            .atZone(ZoneId.systemDefault())
                            .format(DateTimeFormatter.ofPattern("HH:mm"))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { onOpenTrack(event.artistsDisplay, event.title) }
                                .padding(horizontal = 6.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            ArtworkImage(
                                imageUrl = event.coverUrl ?: event.artistImageUrl,
                                fallbackTitle = event.primaryArtist,
                                cornerRadius = 8.dp,
                                expandable = true,
                                expandTitle = event.title,
                                expandSubtitle = event.artistsDisplay,
                                modifier = Modifier.size(40.dp)
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = event.title,
                                    color = YandexColors.TextPrimary,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${event.artistsDisplay} · ${formatTrackTime(event.listenedMs)}",
                                    color = YandexColors.TextSecondary,
                                    fontSize = 11.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Text(
                                text = "$timeText ›",
                                color = YandexColors.TextMuted,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        HorizontalDivider(thickness = 0.4.dp, color = Color.White.copy(alpha = 0.06f))
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Закрыть", color = YandexColors.Yellow, fontWeight = FontWeight.Bold)
            }
        }
    )
}
