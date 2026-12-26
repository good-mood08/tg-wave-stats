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
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LocalTextStyle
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
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ru.tgwave.stats.data.AppUpdateState
import ru.tgwave.stats.domain.ListeningEvent
import ru.tgwave.stats.service.OemBackgroundHelper
import ru.tgwave.stats.share.LyricQuoteExporter
import ru.tgwave.stats.share.ReportImageExporter
import ru.tgwave.stats.ui.AppTab
import ru.tgwave.stats.ui.ChartSection
import ru.tgwave.stats.ui.DayExplorerMode
import ru.tgwave.stats.ui.DayExplorerState
import ru.tgwave.stats.ui.DetailScreenState
import ru.tgwave.stats.ui.MainViewModel
import ru.tgwave.stats.ui.audio.rememberAudioSyncPermissionState
import ru.tgwave.stats.ui.audio.rememberLiveBeatFrame
import ru.tgwave.stats.ui.components.AppIcons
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
                val isDetailOnLiveTrack = activeTrackDetail != null &&
                    isMatchingLiveTrack(liveNowPlaying, activeTrackDetail.report.artistName, activeTrackDetail.report.title, activeTrackDetail.report.primaryArtist)
                val isLyricsOnLiveTrack = state.lyricsUi.visible && liveNowPlaying != null &&
                    (state.lyricsUi.followLive || isMatchingLiveTrack(liveNowPlaying, state.lyricsUi.artist, state.lyricsUi.title))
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
                BackHandler(enabled = !state.lyricsUi.visible && state.dayExplorer != null) {
                    viewModel.closeDateEvents()
                }
                BackHandler(enabled = !state.lyricsUi.visible && state.dayExplorer == null && state.activeDetail != null) {
                    viewModel.popDetail()
                }
                BackHandler(enabled = !state.lyricsUi.visible && state.dayExplorer == null && state.activeDetail == null && state.selectedTab == AppTab.SETTINGS) {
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
                                    onSelectSourceFilter = viewModel::selectSourceFilter,
                                    onLaunchTrack = { artist, title, pkg ->
                                        viewModel.launchTrack(this@MainActivity, artist, title, pkg, null)
                                    },
                                    onHeroVisibilityChanged = { isHomeHeroVisible = it }
                                )
                                AppTab.CHARTS -> ChartsScreen(
                                    state = state,
                                    onSelectFilter = viewModel::selectFilter,
                                    onSelectSourceFilter = viewModel::selectSourceFilter,
                                    onLaunchTrack = { artist, title, pkg ->
                                        viewModel.launchTrack(this@MainActivity, artist, title, pkg, null)
                                    },
                                    onOpenArtist = viewModel::openArtist,
                                    onOpenGenre = viewModel::openGenre,
                                    onOpenTrack = viewModel::openTrack
                                )
                                AppTab.TASTES -> TastesScreen(
                                    state = state,
                                    onSelectFilter = viewModel::selectFilter,
                                    onSelectSourceFilter = viewModel::selectSourceFilter,
                                    onOpenArtist = viewModel::openArtist,
                                    onOpenGenre = viewModel::openGenre,
                                    onOpenTrack = viewModel::openTrack,
                                    onOpenArtistsChart = { viewModel.openCharts(ChartSection.ARTISTS) },
                                    onOpenYearsChart = { viewModel.openCharts(ChartSection.YEARS) },
                                    onOpenWrapped = viewModel::openWrappedStories,
                                    onOpenWeekday = viewModel::openWeekdayEvents
                                )
                                AppTab.SETTINGS -> SettingsScreen(
                                    state = state,
                                    onBack = { viewModel.selectTab(AppTab.WAVE) },
                                    onOpenNotificationSettings = ::openNotificationAccessSettings,
                                    onRequestIgnoreBattery = ::requestIgnoreBatteryOptimizations,
                                    onOpenMiuiAutostart = ::openMiuiAutostartSettings,
                                    onOpenMiuiBattery = ::openMiuiBatterySettings,
                                    onRequestAudioPermission = requestAudioPermission,
                                    onToggleMediaSource = viewModel::toggleMediaSource,
                                    onSetTelegramMusicBot = viewModel::setTelegramMusicBot,
                                    onSetExperimentalSyllableKaraoke = viewModel::setExperimentalSyllableKaraoke,
                                    onCheckForUpdates = { viewModel.checkForUpdates(manual = true) },
                                    onOpenUpdateDialog = viewModel::openUpdateDialog,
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
                            telegramMusicBot = state.telegramMusicBot,
                            onLaunchTrack = { artist, title, pkg, override ->
                                viewModel.launchTrack(this@MainActivity, artist, title, pkg, override)
                            },
                            onCopyTrackQuery = { artist, title ->
                                viewModel.copyTrackQuery(this@MainActivity, artist, title)
                            },
                            onBack = viewModel::popDetail,
                            onOpenArtist = viewModel::openArtist,
                            onOpenGenre = viewModel::openGenre
                        )
                        null -> Unit
                    }

                    state.dayExplorer?.let { explorer ->
                        DayHistoryExplorerOverlay(
                            explorer = explorer,
                            onSelectMode = viewModel::setDayExplorerMode,
                            onSelectDate = viewModel::selectExplorerDate,
                            onSelectWeekday = viewModel::openWeekdayEvents,
                            onOpenToday = viewModel::openTodayEvents,
                            onOpenTrack = { artist, title ->
                                viewModel.closeDateEvents()
                                viewModel.openTrack(artist, title)
                            },
                            onLaunchTrack = { artist, title, pkg ->
                                viewModel.launchTrack(this@MainActivity, artist, title, pkg, null)
                            },
                            onDeleteEvent = viewModel::deleteEvent,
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
                            lyr.followLive || isMatchingLiveTrack(it, lyr.artist, lyr.title)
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
                            syllableHighlightEnabled = state.experimentalSyllableKaraoke,
                            translatedLines = lyr.translatedLines,
                            showTranslation = lyr.showTranslation,
                            isTranslating = lyr.isTranslating,
                            onToggleTranslation = viewModel::toggleLyricsTranslation,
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

                    val updState = state.updateState
                    val dialogInfo = when (updState) {
                        is AppUpdateState.Available -> if (updState.showDialog) updState.info else null
                        is AppUpdateState.Downloading -> updState.info
                        is AppUpdateState.ReadyToInstall -> updState.info
                        else -> null
                    }
                    if (dialogInfo != null) {
                        AlertDialog(
                            onDismissRequest = { viewModel.dismissUpdateDialog(rememberForVersion = false) },
                            containerColor = YandexColors.SurfaceElevated,
                            title = {
                                Text(
                                    text = "Доступна Волна ${dialogInfo.versionName}",
                                    color = YandexColors.TextPrimary,
                                    fontWeight = FontWeight.Bold
                                )
                            },
                            text = {
                                Column(
                                    verticalArrangement = Arrangement.spacedBy(12.dp),
                                    modifier = Modifier
                                        .heightIn(max = 280.dp)
                                        .verticalScroll(rememberScrollState())
                                ) {
                                    ReleaseNotesMarkdown(
                                        markdown = dialogInfo.releaseNotes.ifBlank { "Новые улучшения и исправления." }
                                    )
                                    if (updState is AppUpdateState.Downloading) {
                                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                            LinearProgressIndicator(
                                                progress = { (updState.progressPercent / 100f).coerceIn(0f, 1f) },
                                                color = YandexColors.Yellow,
                                                trackColor = Color.White.copy(alpha = 0.14f),
                                                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(50))
                                            )
                                            Text(
                                                text = "Загрузка: ${updState.progressPercent}%",
                                                color = YandexColors.Yellow,
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.Bold
                                            )
                                        }
                                    }
                                }
                            },
                            confirmButton = {
                                when (updState) {
                                    is AppUpdateState.Downloading -> {
                                        Button(
                                            onClick = {},
                                            enabled = false,
                                            colors = ButtonDefaults.buttonColors(
                                                containerColor = YandexColors.Yellow.copy(alpha = 0.5f),
                                                contentColor = YandexColors.OnYellow
                                            ),
                                            shape = RoundedCornerShape(50)
                                        ) {
                                            Text("Загрузка…", fontWeight = FontWeight.Bold)
                                        }
                                    }
                                    is AppUpdateState.ReadyToInstall -> {
                                        Button(
                                            onClick = {
                                                viewModel.installDownloadedUpdate(
                                                    this@MainActivity,
                                                    updState.info,
                                                    updState.apkPath
                                                )
                                            },
                                            colors = ButtonDefaults.buttonColors(
                                                containerColor = YandexColors.Yellow,
                                                contentColor = YandexColors.OnYellow
                                            ),
                                            shape = RoundedCornerShape(50)
                                        ) {
                                            Text("Установить", fontWeight = FontWeight.ExtraBold)
                                        }
                                    }
                                    else -> {
                                        Button(
                                            onClick = {
                                                if (!dialogInfo.apkDownloadUrl.isNullOrBlank()) {
                                                    viewModel.startUpdateDownload(this@MainActivity, dialogInfo)
                                                } else {
                                                    runCatching {
                                                        startActivity(
                                                            Intent(Intent.ACTION_VIEW, Uri.parse(dialogInfo.htmlUrl))
                                                        )
                                                    }
                                                }
                                            },
                                            colors = ButtonDefaults.buttonColors(
                                                containerColor = YandexColors.Yellow,
                                                contentColor = YandexColors.OnYellow
                                            ),
                                            shape = RoundedCornerShape(50)
                                        ) {
                                            Text(
                                                text = if (!dialogInfo.apkDownloadUrl.isNullOrBlank()) "Обновить" else "Скачать на GitHub",
                                                fontWeight = FontWeight.ExtraBold
                                            )
                                        }
                                    }
                                }
                            },
                            dismissButton = {
                                TextButton(
                                    onClick = {
                                        viewModel.dismissUpdateDialog(
                                            rememberForVersion = updState is AppUpdateState.Available
                                        )
                                    }
                                ) {
                                    Text("Позже", color = YandexColors.TextPrimary)
                                }
                            }
                        )
                    }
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

private fun isMatchingLiveTrack(
    live: ru.tgwave.stats.domain.LiveNowPlaying?,
    artist: String,
    title: String,
    primaryArtist: String = artist
): Boolean {
    if (live == null) return false
    fun norm(s: String) = s.trim().lowercase(Locale.ROOT).replace('ё', 'е')
    val lTitle = norm(live.title)
    val tTitle = norm(title)
    val titleOk = lTitle == tTitle ||
        (lTitle.substringBefore(" (").trim() == tTitle.substringBefore(" (").trim() && tTitle.length >= 2)
    if (!titleOk) return false
    val lArt = norm(live.artist)
    val tArt = norm(artist)
    val tPrim = norm(primaryArtist)
    return lArt == tArt || lArt == tPrim ||
        (tPrim.length >= 2 && lArt.contains(tPrim)) ||
        (tArt.length >= 2 && lArt.contains(tArt)) ||
        (lArt.length >= 2 && tArt.contains(lArt))
}

@androidx.compose.runtime.Composable
private fun DayHistoryExplorerOverlay(
    explorer: DayExplorerState,
    onSelectMode: (DayExplorerMode) -> Unit,
    onSelectDate: (LocalDate) -> Unit,
    onSelectWeekday: (Int) -> Unit,
    onOpenToday: () -> Unit,
    onOpenTrack: (String, String) -> Unit,
    onLaunchTrack: (artist: String, title: String, sourcePackage: String?) -> Unit,
    onDeleteEvent: (Long) -> Unit,
    onDismiss: () -> Unit
) {
    val today = remember { LocalDate.now() }
    val ruLocale = remember { Locale("ru") }
    val weekdayShort = remember { listOf("Пн", "Вт", "Ср", "Чт", "Пт", "Сб", "Вс") }
    val weekdayFull = remember { listOf("Понедельник", "Вторник", "Среда", "Четверг", "Пятница", "Суббота", "Воскресенье") }
    val weekdayPlural = remember { listOf("понедельники", "вторники", "среды", "четверги", "пятницы", "субботы", "воскресенья") }

    val activeEvents = if (explorer.mode == DayExplorerMode.BY_DATE) explorer.dateEvents else explorer.weekdayEvents
    val totalMins = remember(activeEvents) {
        (activeEvents.sumOf { it.listenedMs.coerceAtLeast(0L) } / 60_000.0).roundToInt()
    }
    val uniqueArtists = remember(activeEvents) {
        activeEvents.map { it.primaryArtist.lowercase(Locale.ROOT) }.distinct().size
    }
    val topTracksForWeekday = remember(explorer.weekdayEvents, explorer.mode) {
        if (explorer.mode != DayExplorerMode.BY_WEEKDAY) emptyList()
        else explorer.weekdayEvents
            .groupBy { "${it.primaryArtist.lowercase(Locale.ROOT)}::${it.title.lowercase(Locale.ROOT)}" }
            .values
            .sortedByDescending { list -> list.sumOf { it.listenedMs } }
            .take(5)
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xF50A0A0E))
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Top bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "История по дням",
                        color = Color.White,
                        fontSize = 21.sp,
                        fontWeight = FontWeight.Black
                    )
                    Text(
                        text = if (explorer.mode == DayExplorerMode.BY_DATE) {
                            when (explorer.selectedDate) {
                                today -> "Сегодня · ${today.format(DateTimeFormatter.ofPattern("d MMMM", ruLocale))}"
                                today.minusDays(1) -> "Вчера · ${explorer.selectedDate.format(DateTimeFormatter.ofPattern("d MMMM", ruLocale))}"
                                else -> explorer.selectedDate.format(DateTimeFormatter.ofPattern("d MMMM yyyy", ruLocale))
                            }
                        } else {
                            "Все ${weekdayPlural.getOrElse(explorer.selectedWeekdayMon0To6) { "" }}"
                        },
                        color = YandexColors.Yellow,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (explorer.mode != DayExplorerMode.BY_DATE || explorer.selectedDate != today) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(YandexColors.YellowSoft)
                                .clickable(onClick = onOpenToday)
                                .padding(horizontal = 11.dp, vertical = 6.dp)
                        ) {
                            Text(
                                text = "Сегодня",
                                color = YandexColors.Yellow,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.12f))
                            .clickable(onClick = onDismiss),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = AppIcons.Close,
                            contentDescription = "Закрыть",
                            tint = Color.White,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }

            // Mode toggle: По датам | Дни недели
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .clip(RoundedCornerShape(50))
                    .background(Color(0xFF171720))
                    .padding(3.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                listOf(DayExplorerMode.BY_DATE to "По датам", DayExplorerMode.BY_WEEKDAY to "Дни недели").forEach { (m, label) ->
                    val selected = explorer.mode == m
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(50))
                            .background(if (selected) Color.White else Color.Transparent)
                            .clickable { onSelectMode(m) }
                            .padding(vertical = 8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = label,
                            color = if (selected) Color.Black else YandexColors.TextSecondary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            if (explorer.mode == DayExplorerMode.BY_DATE) {
                // Week stepper + interactive 7-day strip (Пн..Вс)
                val weekMon = explorer.weekDayMinutes.firstOrNull()?.first ?: explorer.selectedDate
                val weekSun = weekMon.plusDays(6)
                val canGoNextWeek = weekMon.plusWeeks(1) <= today
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .clip(CircleShape)
                            .background(Color(0xFF1A1A24))
                            .clickable { onSelectDate(explorer.selectedDate.minusDays(7)) },
                        contentAlignment = Alignment.Center
                    ) {
                        Text("‹", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    }
                    Text(
                        text = "${weekMon.format(DateTimeFormatter.ofPattern("d MMM", ruLocale))} — ${weekSun.format(DateTimeFormatter.ofPattern("d MMM", ruLocale))}",
                        color = Color.White,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .clip(CircleShape)
                            .background(if (canGoNextWeek) Color(0xFF1A1A24) else Color.Transparent)
                            .clickable(enabled = canGoNextWeek) {
                                val next = explorer.selectedDate.plusDays(7)
                                onSelectDate(if (next.isAfter(today)) today else next)
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            "›",
                            color = if (canGoNextWeek) Color.White else YandexColors.TextMuted.copy(alpha = 0.3f),
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    explorer.weekDayMinutes.forEachIndexed { idx, (d, mins) ->
                        val isSel = d == explorer.selectedDate
                        val isFuture = d.isAfter(today)
                        val isToday = d == today
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(13.dp))
                                .background(
                                    when {
                                        isSel -> YandexColors.Yellow
                                        mins > 0 -> Color(0xFF1A1A24)
                                        else -> Color(0xFF121218)
                                    }
                                )
                                .border(
                                    width = if (isToday && !isSel) 1.dp else 0.dp,
                                    color = if (isToday && !isSel) YandexColors.Yellow.copy(alpha = 0.6f) else Color.Transparent,
                                    shape = RoundedCornerShape(13.dp)
                                )
                                .clickable(enabled = !isFuture) { onSelectDate(d) }
                                .padding(vertical = 8.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = weekdayShort[idx],
                                color = when {
                                    isSel -> YandexColors.OnYellow
                                    isFuture -> YandexColors.TextMuted.copy(alpha = 0.32f)
                                    else -> YandexColors.TextSecondary
                                },
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = d.dayOfMonth.toString(),
                                color = when {
                                    isSel -> YandexColors.OnYellow
                                    isFuture -> YandexColors.TextMuted.copy(alpha = 0.32f)
                                    else -> Color.White
                                },
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Black
                            )
                            Text(
                                text = if (mins > 0) "${mins}м" else "·",
                                color = when {
                                    isSel -> YandexColors.OnYellow.copy(alpha = 0.85f)
                                    mins > 0 -> YandexColors.Yellow
                                    else -> YandexColors.TextMuted.copy(alpha = 0.35f)
                                },
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            } else {
                // Weekday selector chips (Пн..Вс)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    weekdayShort.forEachIndexed { idx, lbl ->
                        val isSel = idx == explorer.selectedWeekdayMon0To6
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(11.dp))
                                .background(if (isSel) YandexColors.Yellow else Color(0xFF171720))
                                .clickable { onSelectWeekday(idx) }
                                .padding(vertical = 9.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = lbl,
                                color = if (isSel) YandexColors.OnYellow else YandexColors.TextSecondary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                        }
                    }
                }

                if (explorer.matchingWeekdayDates.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        explorer.matchingWeekdayDates.take(12).forEach { (d, mins) ->
                            val lbl = if (d == today) {
                                "Сегодня · ${mins}м"
                            } else {
                                "${d.format(DateTimeFormatter.ofPattern("d MMM", ruLocale))} · ${mins}м"
                            }
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .background(if (d == today) YandexColors.YellowSoft else Color(0xFF1A1A24))
                                    .border(0.7.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(50))
                                    .clickable { onSelectDate(d) }
                                    .padding(horizontal = 11.dp, vertical = 6.dp)
                            ) {
                                Text(
                                    text = lbl,
                                    color = if (d == today) YandexColors.Yellow else Color.White,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Summary strip
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color(0xFF16161F))
                    .border(0.8.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(14.dp))
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "$totalMins мин · ${activeEvents.size} включ. · $uniqueArtists арт.",
                    color = Color.White,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    style = LocalTextStyle.current.copy(fontFeatureSettings = "tnum")
                )
                if (explorer.mode == DayExplorerMode.BY_DATE) {
                    Text(
                        text = "Все ${weekdayPlural.getOrElse(explorer.selectedDate.dayOfWeek.value - 1) { "" }} ›",
                        color = YandexColors.Yellow,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.clickable {
                            onSelectWeekday(explorer.selectedDate.dayOfWeek.value - 1)
                        }
                    )
                } else if (explorer.weekdayShowsAllTimeFallback) {
                    Text(
                        text = "За всё время",
                        color = YandexColors.WaveCyan,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            LazyColumn(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                if (topTracksForWeekday.isNotEmpty()) {
                    item {
                        Text(
                            text = "ТОП ТРЕКОВ · ${weekdayFull.getOrElse(explorer.selectedWeekdayMon0To6) { "" }.uppercase()}",
                            color = YandexColors.Yellow,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.ExtraBold,
                            modifier = Modifier.padding(top = 4.dp, bottom = 6.dp)
                        )
                    }
                    itemsIndexed(topTracksForWeekday) { idx, group ->
                        val sample = group.first()
                        val mins = (group.sumOf { it.listenedMs } / 60_000.0).roundToInt()
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(Color(0xFF16161F))
                                .clickable { onOpenTrack(sample.artistsDisplay, sample.title) }
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = "#${idx + 1}",
                                color = if (idx == 0) YandexColors.Yellow else YandexColors.TextMuted,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Black,
                                modifier = Modifier.width(24.dp)
                            )
                            ArtworkImage(
                                imageUrl = sample.coverUrl ?: sample.artistImageUrl,
                                fallbackTitle = sample.primaryArtist,
                                cornerRadius = 7.dp,
                                modifier = Modifier.size(36.dp)
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(sample.title, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(sample.artistsDisplay, color = YandexColors.TextSecondary, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            Text(
                                text = "${group.size}× · ${mins}м",
                                color = YandexColors.Yellow,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Box(
                                modifier = Modifier
                                    .size(28.dp)
                                    .clip(CircleShape)
                                    .background(YandexColors.Yellow.copy(alpha = 0.14f))
                                    .clickable {
                                        onLaunchTrack(sample.primaryArtist, sample.title, sample.sourcePackage)
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "▶",
                                    color = YandexColors.Yellow,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Black
                                )
                            }
                        }
                    }
                    item {
                        Text(
                            text = "ВСЕ ПРОСЛУШИВАНИЯ",
                            color = YandexColors.TextMuted,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.ExtraBold,
                            modifier = Modifier.padding(top = 12.dp, bottom = 4.dp)
                        )
                    }
                }

                if (activeEvents.isEmpty()) {
                    item {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 48.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = if (explorer.mode == DayExplorerMode.BY_DATE && explorer.selectedDate == today) {
                                    "Сегодня пока нет прослушиваний — включи трек в выбранном плеере"
                                } else {
                                    "За этот день записей нет"
                                },
                                color = YandexColors.TextSecondary,
                                fontSize = 13.sp
                            )
                        }
                    }
                } else {
                    items(activeEvents, key = { "${it.id}_${it.playedAtEpochMs}" }) { event ->
                        val zdt = Instant.ofEpochMilli(event.playedAtEpochMs).atZone(ZoneId.systemDefault())
                        val timeLabel = if (explorer.mode == DayExplorerMode.BY_DATE) {
                            zdt.format(DateTimeFormatter.ofPattern("HH:mm"))
                        } else {
                            zdt.format(DateTimeFormatter.ofPattern("d MMM HH:mm", ruLocale))
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(13.dp))
                                .background(Color(0xFF13131A))
                                .clickable { onOpenTrack(event.artistsDisplay, event.title) }
                                .padding(horizontal = 10.dp, vertical = 9.dp),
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
                                text = timeLabel,
                                color = YandexColors.TextMuted,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Box(
                                modifier = Modifier
                                    .size(26.dp)
                                    .clip(CircleShape)
                                    .background(YandexColors.Yellow.copy(alpha = 0.14f))
                                    .clickable {
                                        onLaunchTrack(event.primaryArtist, event.title, event.sourcePackage)
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "▶",
                                    color = YandexColors.Yellow,
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.Black
                                )
                            }
                            Spacer(modifier = Modifier.width(6.dp))
                            Box(
                                modifier = Modifier
                                    .size(26.dp)
                                    .clip(CircleShape)
                                    .background(Color.White.copy(alpha = 0.06f))
                                    .clickable { onDeleteEvent(event.id) },
                                contentAlignment = Alignment.Center
                            ) {
                                Text("×", color = YandexColors.TextMuted, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
        }
    }
}

@androidx.compose.runtime.Composable
private fun ReleaseNotesMarkdown(markdown: String) {
    val headingRegex = Regex("^#{1,6}\\s+(.*)$")
    val bulletRegex = Regex("^[-*•]\\s+(.*)$")
    val quoteRegex = Regex("^>\\s?(.*)$")

    val lines = remember(markdown) {
        markdown.replace("\r\n", "\n").lines()
    }

    Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
        var prevBlank = true
        for (rawLine in lines) {
            val trimmed = rawLine.trim()
            if (trimmed.isEmpty()) {
                if (!prevBlank) {
                    Spacer(modifier = Modifier.height(2.dp))
                    prevBlank = true
                }
                continue
            }
            prevBlank = false

            val headingMatch = headingRegex.find(trimmed)
            val bulletMatch = bulletRegex.find(trimmed)
            val quoteMatch = quoteRegex.find(trimmed)

            when {
                headingMatch != null -> {
                    Text(
                        text = parseInlineMarkdown(headingMatch.groupValues[1].trim()),
                        color = YandexColors.TextPrimary,
                        fontSize = 14.sp,
                        lineHeight = 19.sp,
                        fontWeight = FontWeight.ExtraBold,
                        modifier = Modifier.padding(top = 4.dp)
                    )
                }
                bulletMatch != null -> {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.Top,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "•",
                            color = YandexColors.Yellow,
                            fontSize = 13.sp,
                            lineHeight = 19.sp,
                            fontWeight = FontWeight.Black
                        )
                        Text(
                            text = parseInlineMarkdown(bulletMatch.groupValues[1].trim()),
                            color = YandexColors.TextSecondary,
                            fontSize = 13.sp,
                            lineHeight = 19.sp,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
                quoteMatch != null -> {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color.White.copy(alpha = 0.06f))
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Box(
                            modifier = Modifier
                                .width(2.5.dp)
                                .height(16.dp)
                                .clip(RoundedCornerShape(50))
                                .background(YandexColors.Yellow)
                        )
                        Text(
                            text = parseInlineMarkdown(quoteMatch.groupValues[1].trim()),
                            color = YandexColors.TextPrimary.copy(alpha = 0.88f),
                            fontSize = 12.sp,
                            lineHeight = 17.sp,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
                else -> {
                    Text(
                        text = parseInlineMarkdown(trimmed),
                        color = YandexColors.TextSecondary,
                        fontSize = 13.sp,
                        lineHeight = 19.sp
                    )
                }
            }
        }
    }
}

private val inlineMarkdownTokenRegex = Regex(
    "\\[([^\\]]+)]\\(([^)]+)\\)|`([^`]+)`|\\*\\*([^*]+)\\*\\*|__([^_]+)__|\\*([^*]+)\\*"
)

private fun parseInlineMarkdown(raw: String): AnnotatedString = buildAnnotatedString {
    var cursor = 0
    for (match in inlineMarkdownTokenRegex.findAll(raw)) {
        if (match.range.first > cursor) {
            append(raw.substring(cursor, match.range.first))
        }
        val linkLabel = match.groupValues[1]
        val codeText = match.groupValues[3]
        val boldStar = match.groupValues[4]
        val boldUnder = match.groupValues[5]
        val italicText = match.groupValues[6]

        when {
            linkLabel.isNotEmpty() -> withStyle(SpanStyle(color = YandexColors.Yellow, fontWeight = FontWeight.Medium)) {
                append(linkLabel)
            }
            codeText.isNotEmpty() -> withStyle(
                SpanStyle(
                    fontFamily = FontFamily.Monospace,
                    fontSize = 12.sp,
                    color = YandexColors.Yellow,
                    background = Color.White.copy(alpha = 0.09f)
                )
            ) {
                append(codeText)
            }
            boldStar.isNotEmpty() -> withStyle(SpanStyle(fontWeight = FontWeight.Bold, color = YandexColors.TextPrimary)) {
                append(boldStar)
            }
            boldUnder.isNotEmpty() -> withStyle(SpanStyle(fontWeight = FontWeight.Bold, color = YandexColors.TextPrimary)) {
                append(boldUnder)
            }
            italicText.isNotEmpty() -> withStyle(SpanStyle(fontStyle = FontStyle.Italic)) {
                append(italicText)
            }
            else -> append(match.value)
        }
        cursor = match.range.last + 1
    }
    if (cursor < raw.length) {
        append(raw.substring(cursor))
    }
}
