package ru.tgwave.stats.ui.screens

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsTopHeight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ru.tgwave.stats.R
import ru.tgwave.stats.domain.ArtistStat
import ru.tgwave.stats.domain.ListeningEvent
import ru.tgwave.stats.domain.LiveNowPlaying
import ru.tgwave.stats.domain.MediaSourceGroup
import ru.tgwave.stats.domain.MediaSources
import ru.tgwave.stats.domain.PeriodFilter
import ru.tgwave.stats.domain.PeriodReport
import ru.tgwave.stats.domain.StatsCalculator
import ru.tgwave.stats.domain.YearMonthKey
import ru.tgwave.stats.ui.ChartSection
import ru.tgwave.stats.ui.MainUiState
import ru.tgwave.stats.ui.audio.BeatFrame
import ru.tgwave.stats.ui.components.ActivityHeatmapCard
import ru.tgwave.stats.ui.components.AppIcons
import ru.tgwave.stats.ui.components.ArtworkImage
import ru.tgwave.stats.ui.components.PeriodLeadersDuoCard
import ru.tgwave.stats.ui.components.RepeatAndDiscoveryRow
import ru.tgwave.stats.ui.components.SmoothWaveAreaChart
import ru.tgwave.stats.ui.components.YandexWaveHero
import ru.tgwave.stats.ui.theme.YandexColors
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

@Composable
fun WaveHomeScreen(
    state: MainUiState,
    liveNowPlaying: LiveNowPlaying?,
    beat: BeatFrame,
    hasAudioPermission: Boolean,
    onRequestAudioPermission: () -> Unit,
    onSelectFilter: (PeriodFilter) -> Unit,
    onOpenWrapped: () -> Unit,
    onSharePng: () -> Unit,
    onOpenNotificationSettings: () -> Unit,
    onOpenCharts: (ChartSection) -> Unit,
    onOpenSettings: () -> Unit,
    onOpenArtist: (String) -> Unit,
    onOpenGenre: (String) -> Unit,
    onOpenTrack: (String, String) -> Unit,
    onOpenLiveTrack: () -> Unit = {},
    onOpenLiveLyrics: () -> Unit = {},
    onOpenDate: (String) -> Unit,
    onDeleteEvent: (Long) -> Unit = {},
    onDeleteTrack: (String, String) -> Unit = { _, _ -> },
    onDeleteArtist: (String) -> Unit = {},
    onSelectSourceFilter: (MediaSourceGroup?) -> Unit = {},
    onLaunchTrack: (artist: String, title: String, sourcePackage: String?) -> Unit = { _, _, _ -> },
    onHeroVisibilityChanged: (Boolean) -> Unit = {}
) {
    var showMonthPicker by remember { mutableStateOf(false) }
    val today = remember { LocalDate.now() }
    val report = state.report
    val listState = rememberLazyListState()

    val heroVisible by remember {
        derivedStateOf {
            listState.firstVisibleItemIndex == 0 && listState.firstVisibleItemScrollOffset < 360
        }
    }
    LaunchedEffect(heroVisible) {
        onHeroVisibilityChanged(heroVisible)
    }

    val hdLiveCover = remember(liveNowPlaying?.title, liveNowPlaying?.coverUrl, state.recentEvents, report.topTracks) {
        liveNowPlaying?.coverUrl?.takeIf { it.startsWith("http", ignoreCase = true) }
            ?: run {
                val title = liveNowPlaying?.title ?: return@run null
                report.topTracks.firstOrNull {
                    it.title.equals(title, ignoreCase = true) && it.coverUrl?.startsWith("http") == true
                }?.coverUrl ?: state.recentEvents.firstOrNull {
                    it.title.equals(title, ignoreCase = true) && it.coverUrl?.startsWith("http") == true
                }?.coverUrl
            }
    }
    val otherArtists = remember(report.topArtists) { report.topArtists.drop(1).take(10) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(YandexColors.Background)
    ) {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Beat-bouncing Now Playing / Last Track Showcase Hero with dynamic cover aura
            item {
                YandexWaveHero(
                    liveNowPlaying = liveNowPlaying,
                    lastPlayedEvent = state.recentEvents.firstOrNull(),
                    fallbackCoverUrl = hdLiveCover,
                    hasNotificationAccess = state.hasNotificationAccess,
                    hasAudioPermission = hasAudioPermission,
                    beat = beat,
                    totalPlays = report.totalPlays,
                    onRequestAudioPermission = onRequestAudioPermission,
                    onOpenArtist = onOpenArtist,
                    onOpenGenre = onOpenGenre,
                    onOpenTrack = onOpenTrack,
                    onOpenLiveTrack = onOpenLiveTrack,
                    onOpenLiveLyrics = onOpenLiveLyrics,
                    onOpenWrapped = onOpenWrapped,
                    onOpenNotificationSettings = onOpenNotificationSettings,
                    onOpenSettings = onOpenSettings
                )
            }

        // Sleek Yandex-style period pills
        item {
            PeriodFilterBar(
                selectedFilter = state.selectedFilter,
                currentYear = today.year,
                currentMonth = today.monthValue,
                onSelectFilter = onSelectFilter,
                onOpenMonthPicker = { showMonthPicker = true },
                modifier = Modifier.padding(horizontal = 16.dp)
            )
        }

        if (state.availableSources.size > 1) {
            item {
                SourceFilterStrip(
                    availableSources = state.availableSources,
                    selectedSource = state.selectedSourceFilter,
                    onSelectSource = onSelectSourceFilter,
                    modifier = Modifier.padding(horizontal = 16.dp)
                )
            }
        }

        if (report.totalPlays == 0) {
            item {
                EmptyWaveCard(
                    hasNotificationAccess = state.hasNotificationAccess,
                    isTotallyEmpty = report.allDaysMap.isEmpty(),
                    hasEnabledSources = state.enabledSources.isNotEmpty(),
                    onOpenNotificationSettings = onOpenNotificationSettings,
                    onOpenSettings = onOpenSettings,
                    modifier = Modifier.padding(horizontal = 16.dp)
                )
            }
            if (report.allDaysMap.isNotEmpty()) {
                item {
                    ActivityHeatmapCard(
                        allDaysMap = report.allDaysMap,
                        onOpenDate = onOpenDate,
                        modifier = Modifier.padding(horizontal = 16.dp)
                    )
                }
            }
        } else {
            // Single compact clickable 3-column summary strip
            item {
                SummaryStripCard(
                    report = report,
                    onOpenTracks = { onOpenCharts(ChartSection.TRACKS) },
                    onOpenArtists = { onOpenCharts(ChartSection.ARTISTS) },
                    modifier = Modifier.padding(horizontal = 16.dp)
                )
            }

            // Twin editorial posters (#1 Artist + #1 Track) & Repeat / Discovery row
            item {
                PeriodLeadersDuoCard(
                    topArtist = report.topArtists.firstOrNull(),
                    topTrack = report.topTracks.firstOrNull(),
                    onOpenArtist = onOpenArtist,
                    onOpenTrack = onOpenTrack,
                    modifier = Modifier.padding(horizontal = 16.dp)
                )
            }
            item {
                RepeatAndDiscoveryRow(
                    topTracks = report.topTracks,
                    topArtists = report.topArtists,
                    newArtistsCount = report.newArtistsCount,
                    streakDays = report.streakDays,
                    onOpenTrack = onOpenTrack,
                    onOpenArtists = { onOpenCharts(ChartSection.ARTISTS) },
                    modifier = Modifier.padding(horizontal = 16.dp)
                )
            }

            // Horizontal Top Tracks cover shelf (each track opens TrackDetailScreen)
            if (report.topTracks.isNotEmpty()) {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        SectionHeaderRow(
                            title = "Твои треки",
                            actionText = "Все →",
                            onAction = { onOpenCharts(ChartSection.TRACKS) },
                            modifier = Modifier.padding(horizontal = 16.dp)
                        )
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            itemsIndexed(
                                items = report.topTracks.take(10),
                                key = { idx, t -> "${t.artistName}::${t.title}::$idx" }
                            ) { idx, track ->
                                Column(
                                    modifier = Modifier
                                        .width(136.dp)
                                        .clip(RoundedCornerShape(14.dp))
                                        .clickable { onOpenTrack(track.artistName, track.title) }
                                ) {
                                    Box(modifier = Modifier.size(136.dp)) {
                                        ArtworkImage(
                                            imageUrl = track.coverUrl,
                                            fallbackTitle = track.artistName,
                                            cornerRadius = 14.dp,
                                            modifier = Modifier.fillMaxSize()
                                        )
                                        Box(
                                            modifier = Modifier
                                                .padding(8.dp)
                                                .clip(RoundedCornerShape(50))
                                                .background(Color.Black.copy(alpha = 0.62f))
                                                .padding(horizontal = 8.dp, vertical = 3.dp)
                                        ) {
                                            Text(
                                                text = "#${idx + 1}",
                                                color = if (idx == 0) YandexColors.Yellow else Color.White,
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.ExtraBold
                                            )
                                        }
                                    }
                                    Spacer(modifier = Modifier.height(7.dp))
                                    Text(
                                        text = track.title,
                                        color = YandexColors.TextPrimary,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = track.artistName,
                                        color = YandexColors.TextSecondary,
                                        fontSize = 12.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    val subMeta = if (track.releaseYear != null) {
                                        "${track.playCount}× · ${track.releaseYear}"
                                    } else {
                                        "${track.playCount}× · ${track.listenedMinutes} мин"
                                    }
                                    Text(
                                        text = subMeta,
                                        color = YandexColors.TextMuted,
                                        fontSize = 11.sp,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Remaining artists circular carousel (#2+)
            if (otherArtists.isNotEmpty()) {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        SectionHeaderRow(
                            title = "Исполнители",
                            actionText = "Все →",
                            onAction = { onOpenCharts(ChartSection.ARTISTS) },
                            modifier = Modifier.padding(horizontal = 16.dp)
                        )
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            items(otherArtists, key = { it.artistName }) { artist ->
                                Column(
                                    modifier = Modifier
                                        .width(86.dp)
                                        .clickable { onOpenArtist(artist.artistName) },
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    ArtworkImage(
                                        imageUrl = artist.imageUrl,
                                        fallbackTitle = artist.artistName,
                                        isCircle = true,
                                        modifier = Modifier.size(78.dp)
                                    )
                                    Spacer(modifier = Modifier.height(7.dp))
                                    Text(
                                        text = artist.artistName,
                                        color = YandexColors.TextPrimary,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        textAlign = TextAlign.Center
                                    )
                                    Text(
                                        text = "${artist.listenedMinutes} мин",
                                        color = YandexColors.TextSecondary,
                                        fontSize = 11.sp
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Smooth Wave Area Chart
            item {
                SmoothWaveAreaChart(
                    points = report.dailyTrendPoints,
                    title = if (state.selectedFilter is PeriodFilter.Year) {
                        "Волна по месяцам"
                    } else {
                        "Динамика по дням"
                    },
                    modifier = Modifier.padding(horizontal = 16.dp)
                )
            }

            // Activity Heatmap Card (Неделя / Месяц / Год) with calendar paging
            item {
                ActivityHeatmapCard(
                    allDaysMap = report.allDaysMap,
                    onOpenDate = onOpenDate,
                    modifier = Modifier.padding(horizontal = 16.dp)
                )
            }
        }

        // Grouped borderless Recent Plays list (clickable -> TrackDetailScreen)
        if (state.recentEvents.isNotEmpty() || report.allDaysMap.isNotEmpty()) {
            item {
                val weekMonday = remember(today) {
                    today.with(java.time.temporal.TemporalAdjusters.previousOrSame(java.time.DayOfWeek.MONDAY))
                }
                val weekLabels = remember { listOf("Пн", "Вт", "Ср", "Чт", "Пт", "Сб", "Вс") }
                Column(
                    modifier = Modifier.padding(horizontal = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    SectionHeaderRow(
                        title = "Недавнее и по дням",
                        actionText = "Сегодня →",
                        onAction = { onOpenDate(today.toString()) }
                    )
                    // 7-day quick jump strip (Пн..Вс of current week)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(Color(0xFF13131A))
                            .border(0.8.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(16.dp))
                            .padding(horizontal = 6.dp, vertical = 7.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        for (i in 0..6) {
                            val d = weekMonday.plusDays(i.toLong())
                            val isFuture = d.isAfter(today)
                            val isToday = d == today
                            val mins = report.allDaysMap[d]?.minutes ?: 0
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(11.dp))
                                    .background(
                                        when {
                                            isToday -> YandexColors.Yellow
                                            mins > 0 -> Color.White.copy(alpha = 0.07f)
                                            else -> Color.Transparent
                                        }
                                    )
                                    .clickable(enabled = !isFuture) { onOpenDate(d.toString()) }
                                    .padding(vertical = 6.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Text(
                                    text = weekLabels[i],
                                    color = when {
                                        isToday -> YandexColors.OnYellow
                                        isFuture -> YandexColors.TextMuted.copy(alpha = 0.35f)
                                        else -> YandexColors.TextSecondary
                                    },
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = d.dayOfMonth.toString(),
                                    color = when {
                                        isToday -> YandexColors.OnYellow
                                        isFuture -> YandexColors.TextMuted.copy(alpha = 0.35f)
                                        else -> YandexColors.TextPrimary
                                    },
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.ExtraBold
                                )
                                Box(
                                    modifier = Modifier
                                        .size(4.dp)
                                        .clip(CircleShape)
                                        .background(
                                            when {
                                                isToday && mins > 0 -> YandexColors.OnYellow
                                                isToday -> YandexColors.OnYellow.copy(alpha = 0.35f)
                                                mins > 0 -> YandexColors.Yellow
                                                else -> Color.Transparent
                                            }
                                        )
                                )
                            }
                        }
                    }
                    if (state.recentEvents.isNotEmpty()) {
                        val recents = state.recentEvents.take(6)
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(20.dp))
                                .background(YandexColors.Surface)
                        ) {
                            recents.forEachIndexed { idx, event ->
                                RecentEventRow(
                                    event = event,
                                    onClick = { onOpenTrack(event.artistsDisplay, event.title) },
                                    onLaunch = { onLaunchTrack(event.primaryArtist, event.title, event.sourcePackage) },
                                    onOpenArtist = { onOpenArtist(event.primaryArtist) },
                                    onDeleteEvent = { onDeleteEvent(event.id) },
                                    onDeleteTrack = { onDeleteTrack(event.primaryArtist, event.title) },
                                    onDeleteArtist = { onDeleteArtist(event.primaryArtist) }
                                )
                                if (idx < recents.lastIndex) {
                                    HorizontalDivider(
                                        modifier = Modifier.padding(start = 74.dp, end = 14.dp),
                                        thickness = 0.5.dp,
                                        color = YandexColors.Divider
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        if (report.totalPlays > 0) {
            item {
                CompactWrappedCard(
                    periodLabel = report.periodLabel,
                    personaTitle = report.persona.title,
                    previewCovers = remember(report.topTracks) {
                        report.topTracks.mapNotNull { it.coverUrl }.distinct().take(3)
                    },
                    onOpenWrapped = onOpenWrapped,
                    onSharePng = onSharePng,
                    modifier = Modifier.padding(horizontal = 16.dp)
                )
            }
        }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.TopCenter)
                .windowInsetsTopHeight(WindowInsets.statusBars)
                .background(
                    Brush.verticalGradient(
                        listOf(Color(0xC808080B), Color(0x4008080B), Color.Transparent)
                    )
                )
        )
    }

    if (showMonthPicker) {
        MonthPickerDialog(
            selectedFilter = state.selectedFilter,
            availableYearMonths = state.availableYearMonths,
            onSelect = { filter ->
                onSelectFilter(filter)
                showMonthPicker = false
            },
            onDismiss = { showMonthPicker = false }
        )
    }
}

@Composable
fun MonthPickerDialog(
    selectedFilter: PeriodFilter,
    availableYearMonths: List<YearMonthKey>,
    onSelect: (PeriodFilter) -> Unit,
    onDismiss: () -> Unit
) {
    val today = remember { LocalDate.now() }
    val options = remember(availableYearMonths, today) {
        val set = linkedSetOf<YearMonthKey>()
        set.add(YearMonthKey(today.year, today.monthValue))
        set.addAll(availableYearMonths)
        for (m in today.monthValue downTo 1) {
            set.add(YearMonthKey(today.year, m))
        }
        set.sortedDescending()
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = YandexColors.SurfaceElevated,
        title = {
            Text("Выбери месяц", color = YandexColors.TextPrimary, fontWeight = FontWeight.Bold)
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                options.take(12).forEach { ym ->
                    val isSelected = selectedFilter is PeriodFilter.Month &&
                        selectedFilter.year == ym.year &&
                        selectedFilter.month == ym.month
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (isSelected) YandexColors.YellowSoft else YandexColors.Surface)
                            .clickable { onSelect(PeriodFilter.Month(ym.year, ym.month)) }
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "${StatsCalculator.monthName(ym.month)} ${ym.year}",
                            color = if (isSelected) YandexColors.Yellow else YandexColors.TextPrimary,
                            fontWeight = FontWeight.SemiBold
                        )
                        if (isSelected) {
                            Icon(
                                imageVector = AppIcons.Check,
                                contentDescription = null,
                                tint = YandexColors.Yellow,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Закрыть", color = YandexColors.Yellow)
            }
        }
    )
}

@Composable
fun SourceFilterStrip(
    availableSources: List<MediaSourceGroup>,
    selectedSource: MediaSourceGroup?,
    onSelectSource: (MediaSourceGroup?) -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        val allSelected = selectedSource == null
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(50))
                .background(if (allSelected) Color.White else YandexColors.Surface)
                .border(
                    width = 0.8.dp,
                    color = if (allSelected) Color.Transparent else Color.White.copy(alpha = 0.08f),
                    shape = RoundedCornerShape(50)
                )
                .clickable { onSelectSource(null) }
                .padding(horizontal = 12.dp, vertical = 6.dp)
        ) {
            Text(
                text = "Все источники",
                color = if (allSelected) Color.Black else YandexColors.TextSecondary,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1
            )
        }
        availableSources.forEach { group ->
            val isSel = selectedSource == group
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(if (isSel) YandexColors.Yellow else YandexColors.Surface)
                    .border(
                        width = 0.8.dp,
                        color = if (isSel) Color.Transparent else Color.White.copy(alpha = 0.08f),
                        shape = RoundedCornerShape(50)
                    )
                    .clickable { onSelectSource(if (isSel) null else group) }
                    .padding(horizontal = 12.dp, vertical = 6.dp)
            ) {
                Text(
                    text = group.shortLabel,
                    color = if (isSel) YandexColors.OnYellow else YandexColors.TextSecondary,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
fun PeriodFilterBar(
    selectedFilter: PeriodFilter,
    currentYear: Int,
    currentMonth: Int,
    onSelectFilter: (PeriodFilter) -> Unit,
    onOpenMonthPicker: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        val isCurrentMonth = selectedFilter is PeriodFilter.Month &&
            selectedFilter.year == currentYear &&
            selectedFilter.month == currentMonth
        FilterPill(
            label = StatsCalculator.monthName(currentMonth),
            selected = isCurrentMonth,
            onClick = { onSelectFilter(PeriodFilter.Month(currentYear, currentMonth)) }
        )

        val isCustomMonth = selectedFilter is PeriodFilter.Month && !isCurrentMonth
        FilterPill(
            label = if (isCustomMonth) {
                "${StatsCalculator.monthName((selectedFilter as PeriodFilter.Month).month)} ${selectedFilter.year}"
            } else {
                "Выбрать месяц ▾"
            },
            selected = isCustomMonth,
            onClick = onOpenMonthPicker
        )

        FilterPill(
            label = "Весь $currentYear",
            selected = selectedFilter is PeriodFilter.Year && selectedFilter.year == currentYear,
            onClick = { onSelectFilter(PeriodFilter.Year(currentYear)) }
        )

        FilterPill(
            label = "Всё время",
            selected = selectedFilter is PeriodFilter.AllTime,
            onClick = { onSelectFilter(PeriodFilter.AllTime) }
        )
    }
}

@Composable
private fun FilterPill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(if (selected) Color.White else YandexColors.SurfaceElevated)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 8.dp)
    ) {
        Text(
            text = label,
            color = if (selected) Color.Black else YandexColors.TextSecondary,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold
        )
    }
}

@Composable
private fun SectionHeaderRow(
    title: String,
    actionText: String,
    onAction: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            color = YandexColors.TextPrimary
        )
        Text(
            text = actionText,
            color = YandexColors.TextSecondary,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier
                .clip(RoundedCornerShape(8.dp))
                .clickable(onClick = onAction)
                .padding(horizontal = 6.dp, vertical = 4.dp)
        )
    }
}

@Composable
private fun SummaryStripCard(
    report: PeriodReport,
    onOpenTracks: () -> Unit,
    onOpenArtists: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(YandexColors.Surface)
            .padding(vertical = 14.dp, horizontal = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .clickable(onClick = onOpenTracks),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = "${report.totalMinutes} мин",
                    color = YandexColors.TextPrimary,
                    fontSize = 26.sp,
                    fontWeight = FontWeight.Black,
                    letterSpacing = (-0.6).sp
                )
                Text(
                    text = "· ${report.periodLabel.lowercase()}",
                    color = YandexColors.TextSecondary,
                    fontSize = 12.sp,
                    modifier = Modifier.padding(bottom = 3.dp)
                )
            }

            val delta = report.previousPeriodDeltaPercent
            if (delta != null) {
                val isPos = delta >= 0
                val tint = if (isPos) YandexColors.WaveEmerald else YandexColors.Danger
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(tint.copy(alpha = 0.16f))
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = if (isPos) "+$delta% к пред." else "$delta% к пред.",
                        color = tint,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            } else {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(YandexColors.SurfaceElevated)
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = "${report.listeningSessionsCount} сессий",
                        color = YandexColors.TextSecondary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }

        HorizontalDivider(thickness = 0.5.dp, color = YandexColors.Divider)

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            SummaryStripColumn(
                value = "${report.totalPlays}",
                label = "Прослушиваний",
                sub = "${report.avgCompletionPercent}% дослуш.",
                subColor = YandexColors.TextMuted,
                onClick = onOpenTracks,
                modifier = Modifier.weight(1f)
            )
            Box(
                modifier = Modifier
                    .width(0.5.dp)
                    .height(38.dp)
                    .background(YandexColors.Divider)
            )
            SummaryStripColumn(
                value = "${report.uniqueTracks}",
                label = "Треков ›",
                sub = "${report.streakDays} дн. серия",
                subColor = YandexColors.TextMuted,
                onClick = onOpenTracks,
                modifier = Modifier.weight(1f)
            )
            Box(
                modifier = Modifier
                    .width(0.5.dp)
                    .height(38.dp)
                    .background(YandexColors.Divider)
            )
            SummaryStripColumn(
                value = "${report.uniqueArtists}",
                label = "Артистов ›",
                sub = if (report.newArtistsCount > 0) "+${report.newArtistsCount} новых" else "в эфире",
                subColor = if (report.newArtistsCount > 0) YandexColors.WaveEmerald else YandexColors.TextMuted,
                onClick = onOpenArtists,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun SummaryStripColumn(
    value: String,
    label: String,
    sub: String,
    subColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Text(
            text = value,
            color = YandexColors.TextPrimary,
            fontSize = 22.sp,
            fontWeight = FontWeight.ExtraBold,
            letterSpacing = (-0.5).sp
        )
        Text(
            text = label,
            color = YandexColors.TextSecondary,
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = sub,
            color = subColor,
            fontSize = 10.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun TopArtistSpotlightCard(
    artist: ArtistStat,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(206.dp)
            .clip(RoundedCornerShape(24.dp))
            .background(YandexColors.Surface)
            .clickable(onClick = onClick)
    ) {
        ArtworkImage(
            imageUrl = artist.imageUrl,
            fallbackTitle = artist.artistName,
            cornerRadius = 0.dp,
            modifier = Modifier
                .fillMaxSize()
                .blur(28.dp)
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        listOf(
                            Color(0x70000000),
                            Color(0xEA0A0A0C)
                        )
                    )
                )
        )
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(18.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            ArtworkImage(
                imageUrl = artist.imageUrl,
                fallbackTitle = artist.artistName,
                isCircle = true,
                expandable = true,
                expandTitle = artist.artistName,
                expandSubtitle = "Исполнитель #1",
                modifier = Modifier.size(92.dp)
            )
            Spacer(modifier = Modifier.width(16.dp))
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = "ТВОЙ №1 ИСПОЛНИТЕЛЬ",
                    color = YandexColors.Yellow,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 1.2.sp
                )
                Text(
                    text = artist.artistName,
                    color = Color.White,
                    fontSize = 24.sp,
                    lineHeight = 27.sp,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${artist.listenedMinutes} мин · ${artist.playCount} прослушиваний",
                    color = Color.White.copy(alpha = 0.90f),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${artist.sharePercent}% всего времени · хит: ${artist.topTrackTitle}",
                    color = Color.White.copy(alpha = 0.70f),
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun EmptyWaveCard(
    hasNotificationAccess: Boolean,
    isTotallyEmpty: Boolean,
    hasEnabledSources: Boolean,
    onOpenNotificationSettings: () -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    val needsInitialSources = isTotallyEmpty && !hasEnabledSources
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(YandexColors.Surface)
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Image(
                painter = painterResource(id = R.drawable.art_vinyl_empty),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(72.dp)
                    .clip(RoundedCornerShape(16.dp))
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Пока здесь тихо",
                    style = MaterialTheme.typography.titleLarge,
                    color = YandexColors.TextPrimary
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = if (needsInitialSources) {
                        "Выбери в настройках плееры (Telegram, Яндекс Музыка, VK, YouTube и др.), откуда собирать статистику."
                    } else {
                        "Включи любой трек в выбранном плеере и послушай 20 секунд — статистика и графики появятся сами."
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = YandexColors.TextSecondary
                )
            }
        }
        if (needsInitialSources) {
            Button(
                onClick = onOpenSettings,
                colors = ButtonDefaults.buttonColors(
                    containerColor = YandexColors.Yellow,
                    contentColor = YandexColors.OnYellow
                ),
                shape = RoundedCornerShape(50),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Выбрать источники в настройках", fontWeight = FontWeight.Bold)
            }
        }
        if (!hasNotificationAccess) {
            Button(
                onClick = onOpenNotificationSettings,
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (needsInitialSources) YandexColors.SurfaceElevated else YandexColors.Yellow,
                    contentColor = if (needsInitialSources) YandexColors.TextPrimary else YandexColors.OnYellow
                ),
                shape = RoundedCornerShape(50),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Выдать доступ к уведомлениям", fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun CompactWrappedCard(
    periodLabel: String,
    personaTitle: String,
    previewCovers: List<String>,
    onOpenWrapped: () -> Unit,
    onSharePng: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(YandexColors.SurfaceElevated)
            .clickable(onClick = onOpenWrapped)
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        if (previewCovers.isNotEmpty()) {
            Box(modifier = Modifier.width((28 + (previewCovers.size - 1) * 14).dp).height(34.dp)) {
                previewCovers.forEachIndexed { idx, url ->
                    ArtworkImage(
                        imageUrl = url,
                        fallbackTitle = personaTitle,
                        isCircle = true,
                        modifier = Modifier
                            .offset(x = (idx * 14).dp)
                            .size(32.dp)
                            .border(1.5.dp, YandexColors.SurfaceElevated, CircleShape)
                    )
                }
            }
            Spacer(modifier = Modifier.width(10.dp))
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "Сторис-итоги и PNG",
                color = YandexColors.TextPrimary,
                fontWeight = FontWeight.Bold,
                fontSize = 15.sp
            )
            Text(
                text = "$periodLabel • $personaTitle",
                color = YandexColors.TextSecondary,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(modifier = Modifier.width(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(YandexColors.Surface)
                    .clickable(onClick = onSharePng),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = AppIcons.Share,
                    contentDescription = "Поделиться PNG",
                    tint = YandexColors.Yellow,
                    modifier = Modifier.size(17.dp)
                )
            }
            Button(
                onClick = onOpenWrapped,
                colors = ButtonDefaults.buttonColors(
                    containerColor = YandexColors.Yellow,
                    contentColor = YandexColors.OnYellow
                ),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                shape = RoundedCornerShape(50)
            ) {
                Icon(
                    imageVector = AppIcons.Play,
                    contentDescription = null,
                    tint = YandexColors.OnYellow,
                    modifier = Modifier.size(13.dp)
                )
                Spacer(modifier = Modifier.width(5.dp))
                Text("Сторис", fontWeight = FontWeight.Bold, fontSize = 12.sp)
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun RecentEventRow(
    event: ListeningEvent,
    onClick: () -> Unit,
    onLaunch: () -> Unit,
    onOpenArtist: () -> Unit,
    onDeleteEvent: () -> Unit,
    onDeleteTrack: () -> Unit,
    onDeleteArtist: () -> Unit
) {
    val timeText = remember(event.playedAtEpochMs) {
        val fmt = DateTimeFormatter.ofPattern("HH:mm")
        Instant.ofEpochMilli(event.playedAtEpochMs).atZone(ZoneId.systemDefault()).format(fmt)
    }
    val sourceName = remember(event.sourcePackage) { MediaSources.humanAppName(event.sourcePackage) }
    var showMenu by remember { mutableStateOf(false) }
    var confirmAction by remember { mutableStateOf<String?>(null) } // "track" or "artist"
    val dangerRed = Color(0xFFFF5A5F)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(
                onClick = onClick,
                onLongClick = { showMenu = true }
            )
            .padding(start = 14.dp, end = 6.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        ArtworkImage(
            imageUrl = event.coverUrl ?: event.artistImageUrl,
            fallbackTitle = event.primaryArtist,
            modifier = Modifier.size(48.dp),
            cornerRadius = 8.dp,
            expandable = true,
            expandTitle = event.title,
            expandSubtitle = event.artistsDisplay
        )
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = event.title,
                color = YandexColors.TextPrimary,
                fontWeight = FontWeight.SemiBold,
                fontSize = 15.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "${event.artistsDisplay} • $sourceName",
                color = YandexColors.TextSecondary,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = timeText,
            color = YandexColors.TextMuted,
            fontSize = 12.sp
        )
        Spacer(modifier = Modifier.width(4.dp))
        Box(
            modifier = Modifier
                .size(28.dp)
                .clip(CircleShape)
                .background(YandexColors.Yellow.copy(alpha = 0.14f))
                .clickable(onClick = onLaunch),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "▶",
                color = YandexColors.Yellow,
                fontSize = 10.sp,
                fontWeight = FontWeight.Black
            )
        }
        Box(
            modifier = Modifier
                .size(30.dp)
                .clip(CircleShape)
                .clickable { showMenu = true },
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "⋯",
                color = YandexColors.TextMuted,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold
            )
        }
    }

    if (showMenu) {
        AlertDialog(
            onDismissRequest = { showMenu = false },
            containerColor = YandexColors.SurfaceElevated,
            title = {
                Text(
                    text = "${event.title} — ${event.artistsDisplay} · $timeText",
                    color = YandexColors.TextPrimary,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    RecentActionItem("▶ Слушать", YandexColors.Yellow) {
                        showMenu = false
                        onLaunch()
                    }
                    RecentActionItem("Открыть трек", YandexColors.TextPrimary) {
                        showMenu = false
                        onClick()
                    }
                    RecentActionItem("Открыть исполнителя", YandexColors.TextPrimary) {
                        showMenu = false
                        onOpenArtist()
                    }
                    HorizontalDivider(thickness = 0.5.dp, color = YandexColors.Divider)
                    RecentActionItem("Удалить это прослушивание", dangerRed) {
                        showMenu = false
                        onDeleteEvent()
                    }
                    RecentActionItem("Удалить трек целиком", dangerRed) {
                        showMenu = false
                        confirmAction = "track"
                    }
                    RecentActionItem("Удалить исполнителя", dangerRed) {
                        showMenu = false
                        confirmAction = "artist"
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { showMenu = false }) {
                    Text("Отмена", color = YandexColors.TextSecondary)
                }
            }
        )
    }

    if (confirmAction != null) {
        val isTrack = confirmAction == "track"
        AlertDialog(
            onDismissRequest = { confirmAction = null },
            containerColor = YandexColors.SurfaceElevated,
            title = {
                Text(
                    text = if (isTrack) "Удалить трек целиком?" else "Удалить исполнителя?",
                    color = YandexColors.TextPrimary,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Text(
                    text = if (isTrack) {
                        "Все прослушивания «${event.title}» (${event.artistsDisplay}) будут удалены из статистики."
                    } else {
                        "Все треки и прослушивания «${event.primaryArtist}» будут удалены из статистики."
                    },
                    color = YandexColors.TextSecondary,
                    fontSize = 14.sp
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmAction = null
                        if (isTrack) onDeleteTrack() else onDeleteArtist()
                    }
                ) {
                    Text("Удалить", color = dangerRed, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmAction = null }) {
                    Text("Отмена", color = YandexColors.TextPrimary)
                }
            }
        )
    }
}

@Composable
private fun RecentActionItem(
    label: String,
    color: Color,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            color = color,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold
        )
    }
}
