package ru.tgwave.stats.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ru.tgwave.stats.domain.ArtistStat
import ru.tgwave.stats.domain.GenreStat
import ru.tgwave.stats.domain.MediaSourceGroup
import ru.tgwave.stats.domain.PeriodFilter
import ru.tgwave.stats.domain.TrackStat
import ru.tgwave.stats.ui.ChartSection
import ru.tgwave.stats.ui.MainUiState
import ru.tgwave.stats.ui.components.ArtistLeaderHeroCard
import ru.tgwave.stats.ui.components.ArtworkImage
import ru.tgwave.stats.ui.components.ReleaseErasCard
import ru.tgwave.stats.ui.components.TrackLeaderHeroCard
import ru.tgwave.stats.ui.components.eraColorForYear
import ru.tgwave.stats.ui.theme.YandexColors
import java.time.LocalDate

private enum class ChartMode(val label: String) {
    TRACKS("Треки"),
    ARTISTS("Артисты"),
    GENRES("Жанры"),
    YEARS("Годы")
}

private enum class ArtistListScope {
    TOP,
    ALL
}

private enum class ArtistSortMode(val label: String) {
    TIME("По времени"),
    PLAYS("По включениям"),
    ALPHA("А–Я")
}

@Composable
fun ChartsScreen(
    state: MainUiState,
    onSelectFilter: (PeriodFilter) -> Unit,
    onSelectSourceFilter: (MediaSourceGroup?) -> Unit = {},
    onLaunchTrack: (artist: String, title: String, sourcePackage: String?) -> Unit = { _, _, _ -> },
    onOpenArtist: (String) -> Unit,
    onOpenGenre: (String) -> Unit,
    onOpenTrack: (String, String) -> Unit
) {
    var mode by remember {
        mutableStateOf(
            when (state.requestedChartSection) {
                ChartSection.TRACKS -> ChartMode.TRACKS
                ChartSection.ARTISTS -> ChartMode.ARTISTS
                ChartSection.GENRES -> ChartMode.GENRES
                ChartSection.YEARS -> ChartMode.YEARS
            }
        )
    }
    LaunchedEffect(state.requestedChartSection) {
        mode = when (state.requestedChartSection) {
            ChartSection.TRACKS -> ChartMode.TRACKS
            ChartSection.ARTISTS -> ChartMode.ARTISTS
            ChartSection.GENRES -> ChartMode.GENRES
            ChartSection.YEARS -> ChartMode.YEARS
        }
    }
    var showMonthPicker by remember { mutableStateOf(false) }
    var artistScope by remember { mutableStateOf(ArtistListScope.TOP) }
    var artistSort by remember { mutableStateOf(ArtistSortMode.TIME) }
    var artistQuery by remember { mutableStateOf("") }
    var yearsAscending by remember { mutableStateOf(false) }
    val today = remember { LocalDate.now() }
    val report = state.report

    val maxTrackMinutes = remember(report.topTracks) {
        (report.topTracks.maxOfOrNull { it.listenedMinutes } ?: 1).coerceAtLeast(1)
    }
    val maxArtistMinutes = remember(report.topArtists) {
        (report.topArtists.maxOfOrNull { it.listenedMinutes } ?: 1).coerceAtLeast(1)
    }
    val allFilteredArtists = remember(report.topArtists, artistQuery, artistSort) {
        val normQuery = artistQuery.trim().lowercase().replace('ё', 'е')
        val filtered = if (normQuery.isEmpty()) {
            report.topArtists
        } else {
            report.topArtists.filter {
                it.artistName.lowercase().replace('ё', 'е').contains(normQuery)
            }
        }
        when (artistSort) {
            ArtistSortMode.TIME -> filtered
            ArtistSortMode.PLAYS -> filtered.sortedWith(
                compareByDescending<ArtistStat> { it.playCount }
                    .thenByDescending { it.listenedMinutes }
            )
            ArtistSortMode.ALPHA -> filtered.sortedBy { it.artistName.lowercase() }
        }
    }
    val datedGroups = remember(report.topTracks, yearsAscending) {
        val grouped = report.topTracks
            .filter { it.releaseYear != null }
            .groupBy { it.releaseYear!! }
            .entries
        val ordered = if (yearsAscending) {
            grouped.sortedBy { it.key }
        } else {
            grouped.sortedByDescending { it.key }
        }
        ordered.map { it.key to it.value.sortedByDescending { t -> t.listenedMinutes } }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(YandexColors.Background)
            .statusBarsPadding(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Column {
                Text(
                    text = "Топы",
                    style = MaterialTheme.typography.displaySmall,
                    color = YandexColors.TextPrimary
                )
                Text(
                    text = report.periodLabel,
                    style = MaterialTheme.typography.bodyMedium,
                    color = YandexColors.TextSecondary
                )
            }
        }

        item {
            PeriodFilterBar(
                selectedFilter = state.selectedFilter,
                currentYear = today.year,
                currentMonth = today.monthValue,
                onSelectFilter = onSelectFilter,
                onOpenMonthPicker = { showMonthPicker = true }
            )
        }

        if (state.availableSources.size > 1) {
            item {
                SourceFilterStrip(
                    availableSources = state.availableSources,
                    selectedSource = state.selectedSourceFilter,
                    onSelectSource = onSelectSourceFilter
                )
            }
        }

        // 4-segment control: Треки / Артисты / Жанры / Годы
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(50))
                    .background(YandexColors.SurfaceElevated)
                    .padding(4.dp)
            ) {
                ChartMode.entries.forEach { tab ->
                    ChartTabChip(
                        text = tab.label,
                        selected = mode == tab,
                        onClick = { mode = tab },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        when (mode) {
            ChartMode.TRACKS -> {
                val tracks = report.topTracks.take(30)
                if (tracks.isEmpty()) {
                    item { EmptyChartPlaceholder() }
                } else {
                    item {
                        TrackLeaderHeroCard(
                            tracks = tracks.take(3),
                            onOpenTrack = { track -> onOpenTrack(track.artistName, track.title) }
                        )
                    }
                    val rest = tracks.drop(3)
                    if (rest.isNotEmpty()) {
                        item {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(22.dp))
                                    .background(YandexColors.Surface)
                                    .border(0.9.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(22.dp))
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(Color.White.copy(alpha = 0.03f))
                                        .padding(horizontal = 14.dp, vertical = 9.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = "ЧАРТ ТРЕКОВ",
                                        color = YandexColors.TextMuted,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        letterSpacing = 0.6.sp
                                    )
                                    Text(
                                        text = "ВКЛ. · ВРЕМЯ",
                                        color = YandexColors.TextMuted,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        letterSpacing = 0.6.sp
                                    )
                                }
                                HorizontalDivider(thickness = 0.5.dp, color = YandexColors.Divider)
                                rest.forEachIndexed { index, track ->
                                    TrackChartRow(
                                        rank = index + 4,
                                        track = track,
                                        relativeRatio = track.listenedMinutes.toFloat() / maxTrackMinutes.toFloat(),
                                        onClick = { onOpenTrack(track.artistName, track.title) },
                                        onLaunch = { onLaunchTrack(track.artistName, track.title, track.primarySourcePackage) }
                                    )
                                    if (index < rest.lastIndex) {
                                        HorizontalDivider(
                                            modifier = Modifier.padding(start = 104.dp, end = 14.dp),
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

            ChartMode.ARTISTS -> {
                if (report.topArtists.isEmpty()) {
                    item { EmptyChartPlaceholder() }
                } else {
                    // Scope toggle: Топ / Все (N)
                    item {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(50))
                                .background(YandexColors.Surface)
                                .padding(4.dp),
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            ChartTabChip(
                                text = "Топ",
                                selected = artistScope == ArtistListScope.TOP,
                                onClick = { artistScope = ArtistListScope.TOP },
                                modifier = Modifier.weight(1f)
                            )
                            ChartTabChip(
                                text = "Все (${report.topArtists.size})",
                                selected = artistScope == ArtistListScope.ALL,
                                onClick = { artistScope = ArtistListScope.ALL },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }

                    if (artistScope == ArtistListScope.TOP) {
                        val artists = report.topArtists.take(30)
                        item {
                            ArtistLeaderHeroCard(
                                artists = artists.take(3),
                                onOpenArtist = onOpenArtist
                            )
                        }
                        val rest = artists.drop(3)
                        if (rest.isNotEmpty()) {
                            item {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(22.dp))
                                        .background(YandexColors.Surface)
                                        .border(0.9.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(22.dp))
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .background(Color.White.copy(alpha = 0.03f))
                                            .padding(horizontal = 14.dp, vertical = 9.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            text = "ЧАРТ АРТИСТОВ",
                                            color = YandexColors.TextMuted,
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Bold,
                                            letterSpacing = 0.6.sp
                                        )
                                        Text(
                                            text = "ВРЕМЯ · ВКЛ.",
                                            color = YandexColors.TextMuted,
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Bold,
                                            letterSpacing = 0.6.sp
                                        )
                                    }
                                    HorizontalDivider(thickness = 0.5.dp, color = YandexColors.Divider)
                                    rest.forEachIndexed { index, artist ->
                                        ArtistChartRow(
                                            rank = index + 4,
                                            artist = artist,
                                            relativeRatio = artist.listenedMinutes.toFloat() / maxArtistMinutes.toFloat(),
                                            onClick = { onOpenArtist(artist.artistName) }
                                        )
                                        if (index < rest.lastIndex) {
                                            HorizontalDivider(
                                                modifier = Modifier.padding(start = 104.dp, end = 14.dp),
                                                thickness = 0.5.dp,
                                                color = YandexColors.Divider
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    } else {
                        // Search + sort chips for ALL artists (no .take(30) cap!)
                        item {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                OutlinedTextField(
                                    value = artistQuery,
                                    onValueChange = { artistQuery = it },
                                    placeholder = { Text("Поиск исполнителя…", color = YandexColors.TextMuted) },
                                    singleLine = true,
                                    shape = RoundedCornerShape(50),
                                    colors = OutlinedTextFieldDefaults.colors(
                                        focusedTextColor = YandexColors.TextPrimary,
                                        unfocusedTextColor = YandexColors.TextPrimary,
                                        focusedContainerColor = YandexColors.Surface,
                                        unfocusedContainerColor = YandexColors.Surface,
                                        focusedBorderColor = YandexColors.Yellow,
                                        unfocusedBorderColor = Color.Transparent,
                                        cursorColor = YandexColors.Yellow
                                    ),
                                    modifier = Modifier.fillMaxWidth()
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    ArtistSortMode.entries.forEach { sortMode ->
                                        val selected = artistSort == sortMode
                                        Box(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(50))
                                                .background(if (selected) YandexColors.Yellow else YandexColors.Surface)
                                                .clickable { artistSort = sortMode }
                                                .padding(horizontal = 12.dp, vertical = 7.dp)
                                        ) {
                                            Text(
                                                text = sortMode.label,
                                                color = if (selected) YandexColors.OnYellow else YandexColors.TextSecondary,
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.Bold
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        if (allFilteredArtists.isEmpty()) {
                            item {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(20.dp))
                                        .background(YandexColors.Surface)
                                        .padding(24.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = "Никого не найдено по запросу",
                                        color = YandexColors.TextSecondary,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Medium
                                    )
                                }
                            }
                        } else {
                            itemsIndexed(
                                items = allFilteredArtists,
                                key = { idx, a -> "all_${a.artistName}_$idx" }
                            ) { idx, artist ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(16.dp))
                                        .background(YandexColors.Surface)
                                        .clickable { onOpenArtist(artist.artistName) }
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    ArtworkImage(
                                        imageUrl = artist.imageUrl,
                                        fallbackTitle = artist.artistName,
                                        isCircle = true,
                                        expandable = true,
                                        expandTitle = artist.artistName,
                                        expandSubtitle = "Исполнитель",
                                        modifier = Modifier.size(46.dp)
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = artist.artistName,
                                            color = YandexColors.TextPrimary,
                                            fontSize = 15.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = "${artist.listenedMinutes} мин • ${artist.playCount}× • ${artist.sharePercent}%",
                                            color = YandexColors.TextSecondary,
                                            fontSize = 12.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Text(
                                        text = "›",
                                        color = YandexColors.TextMuted,
                                        fontSize = 18.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }
                    }
                }
            }

            ChartMode.GENRES -> {
                if (report.genreStats.isEmpty()) {
                    item { EmptyChartPlaceholder() }
                } else {
                    item {
                        GenreDonutCard(
                            genres = report.genreStats,
                            onOpenGenre = onOpenGenre
                        )
                    }
                }
            }

            ChartMode.YEARS -> {
                item {
                    ReleaseErasCard(
                        decadeStats = report.decadeStats,
                        releaseYearStats = report.releaseYearStats,
                        averageYear = report.averageReleaseYear,
                        oldestTrackLabel = report.oldestTrackLabel,
                        newestTrackLabel = report.newestTrackLabel,
                        oldestTrack = report.oldestTrack,
                        newestTrack = report.newestTrack,
                        onOpenTrack = onOpenTrack
                    )
                }
                if (datedGroups.isNotEmpty()) {
                    item {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 4.dp, vertical = 2.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Хроника треков",
                                style = MaterialTheme.typography.titleLarge,
                                color = YandexColors.TextPrimary
                            )
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .background(YandexColors.Surface)
                                    .clickable { yearsAscending = !yearsAscending }
                                    .padding(horizontal = 12.dp, vertical = 6.dp)
                            ) {
                                Text(
                                    text = if (yearsAscending) "От ранних ↑" else "От новых ↓",
                                    color = YandexColors.Yellow,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }

                    itemsIndexed(
                        items = datedGroups,
                        key = { _, (year, _) -> "chronicle_$year" }
                    ) { index, (year, tracksInYear) ->
                        val eraCol = eraColorForYear(year)
                        val isFirst = index == 0
                        val isLast = index == datedGroups.lastIndex
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.Top
                        ) {
                            // Vertical chronological spine
                            Column(
                                modifier = Modifier.width(56.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text(
                                    text = year.toString(),
                                    color = eraCol,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Black,
                                    modifier = Modifier.padding(top = 8.dp)
                                )
                                Box(
                                    modifier = Modifier
                                        .size(10.dp)
                                        .clip(CircleShape)
                                        .background(eraCol)
                                )
                                if (!isLast) {
                                    Box(
                                        modifier = Modifier
                                            .width(2.dp)
                                            .height((tracksInYear.size * 58).coerceAtLeast(40).dp)
                                            .background(
                                                Brush.verticalGradient(
                                                    listOf(eraCol.copy(alpha = 0.7f), Color.White.copy(alpha = 0.14f))
                                                )
                                            )
                                    )
                                } else if (!isFirst) {
                                    Spacer(modifier = Modifier.height(12.dp))
                                }
                            }

                            // Year exhibit card with tracks & album covers
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(bottom = 10.dp)
                                    .clip(RoundedCornerShape(18.dp))
                                    .background(YandexColors.Surface)
                                    .border(1.dp, eraCol.copy(alpha = 0.22f), RoundedCornerShape(18.dp))
                                    .padding(vertical = 4.dp)
                            ) {
                                tracksInYear.forEachIndexed { tIdx, track ->
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable { onOpenTrack(track.artistName, track.title) }
                                            .padding(horizontal = 12.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        ArtworkImage(
                                            imageUrl = track.coverUrl ?: track.artistImageUrl,
                                            fallbackTitle = track.artistName,
                                            cornerRadius = 9.dp,
                                            expandable = true,
                                            expandTitle = track.title,
                                            expandSubtitle = track.artistName,
                                            modifier = Modifier.size(44.dp)
                                        )
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = track.title,
                                                color = YandexColors.TextPrimary,
                                                fontSize = 14.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = "${track.artistName} • ${track.listenedMinutes} мин",
                                                color = YandexColors.TextSecondary,
                                                fontSize = 11.sp,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        Box(
                                            modifier = Modifier
                                                .size(28.dp)
                                                .clip(CircleShape)
                                                .background(YandexColors.Yellow.copy(alpha = 0.14f))
                                                .clickable {
                                                    onLaunchTrack(track.artistName, track.title, track.primarySourcePackage)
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
                                        Text(
                                            text = "›",
                                            color = YandexColors.TextMuted,
                                            fontSize = 17.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                    if (tIdx < tracksInYear.lastIndex) {
                                        HorizontalDivider(
                                            modifier = Modifier.padding(start = 66.dp, end = 12.dp),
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
        }

        item { Spacer(modifier = Modifier.height(16.dp)) }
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
private fun ChartTabChip(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val bgColor by animateColorAsState(
        targetValue = if (selected) Color.White else Color.Transparent,
        animationSpec = tween(220),
        label = "tabBg"
    )
    val textColor by animateColorAsState(
        targetValue = if (selected) Color.Black else YandexColors.TextSecondary,
        animationSpec = tween(220),
        label = "tabText"
    )
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(bgColor)
            .clickable(onClick = onClick)
            .padding(vertical = 9.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            color = textColor,
            fontWeight = FontWeight.Bold,
            fontSize = 12.sp,
            maxLines = 1
        )
    }
}

@Composable
private fun TrackPodiumCard(
    tracks: List<TrackStat>,
    onOpenTrack: (TrackStat) -> Unit
) {
    val orderedSlots = remember(tracks) {
        when (tracks.size) {
            1 -> listOf(1 to tracks[0])
            2 -> listOf(2 to tracks[1], 1 to tracks[0])
            else -> listOf(2 to tracks[1], 1 to tracks[0], 3 to tracks[2])
        }
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(YandexColors.Surface)
            .padding(horizontal = 12.dp, vertical = 18.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.Bottom
    ) {
        orderedSlots.forEach { (rank, track) ->
            val isFirst = rank == 1
            Column(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(14.dp))
                    .clickable { onOpenTrack(track) }
                    .padding(vertical = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                ArtworkImage(
                    imageUrl = track.coverUrl,
                    fallbackTitle = track.artistName,
                    cornerRadius = 14.dp,
                    expandable = true,
                    expandTitle = track.title,
                    expandSubtitle = track.artistName,
                    modifier = Modifier.size(if (isFirst) 110.dp else 84.dp)
                )
                Spacer(modifier = Modifier.height(8.dp))
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(if (isFirst) YandexColors.Yellow else YandexColors.SurfaceElevated)
                        .padding(horizontal = 9.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = "#$rank",
                        color = if (isFirst) YandexColors.OnYellow else YandexColors.TextPrimary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                }
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = track.title,
                    color = YandexColors.TextPrimary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center
                )
                Text(
                    text = track.artistName,
                    color = YandexColors.TextSecondary,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center
                )
                val sub = if (track.releaseYear != null) {
                    "${track.playCount}× · ${track.releaseYear}"
                } else {
                    "${track.playCount}× · ${track.listenedMinutes} мин"
                }
                Text(
                    text = sub,
                    color = if (isFirst) YandexColors.Yellow else YandexColors.TextMuted,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
private fun ArtistPodiumCard(
    artists: List<ArtistStat>,
    onOpenArtist: (String) -> Unit
) {
    val orderedSlots = remember(artists) {
        when (artists.size) {
            1 -> listOf(1 to artists[0])
            2 -> listOf(2 to artists[1], 1 to artists[0])
            else -> listOf(2 to artists[1], 1 to artists[0], 3 to artists[2])
        }
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(YandexColors.Surface)
            .padding(horizontal = 12.dp, vertical = 18.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.Bottom
    ) {
        orderedSlots.forEach { (rank, artist) ->
            val isFirst = rank == 1
            Column(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(14.dp))
                    .clickable { onOpenArtist(artist.artistName) }
                    .padding(vertical = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                ArtworkImage(
                    imageUrl = artist.imageUrl,
                    fallbackTitle = artist.artistName,
                    isCircle = true,
                    expandable = true,
                    expandTitle = artist.artistName,
                    expandSubtitle = "Исполнитель",
                    modifier = Modifier.size(if (isFirst) 110.dp else 84.dp)
                )
                Spacer(modifier = Modifier.height(8.dp))
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(if (isFirst) YandexColors.Yellow else YandexColors.SurfaceElevated)
                        .padding(horizontal = 9.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = "#$rank",
                        color = if (isFirst) YandexColors.OnYellow else YandexColors.TextPrimary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                }
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = artist.artistName,
                    color = YandexColors.TextPrimary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center
                )
                Text(
                    text = "${artist.listenedMinutes} мин · ${artist.sharePercent}%",
                    color = if (isFirst) YandexColors.Yellow else YandexColors.TextSecondary,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
private fun TrackChartRow(
    rank: Int,
    track: TrackStat,
    relativeRatio: Float,
    rankWidthDp: Int = 30,
    onClick: () -> Unit,
    onLaunch: (() -> Unit)? = null
) {
    val barFraction = relativeRatio.coerceIn(0.06f, 1f)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = "%02d".format(rank),
            color = YandexColors.TextMuted,
            fontWeight = FontWeight.ExtraBold,
            fontSize = 12.sp,
            style = LocalTextStyle.current.copy(fontFeatureSettings = "tnum"),
            modifier = Modifier.width(rankWidthDp.dp)
        )
        ArtworkImage(
            imageUrl = track.coverUrl,
            fallbackTitle = track.artistName,
            modifier = Modifier
                .size(50.dp)
                .border(0.8.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(9.dp)),
            cornerRadius = 9.dp,
            expandable = true,
            expandTitle = track.title,
            expandSubtitle = track.artistName
        )
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = track.title,
                color = YandexColors.TextPrimary,
                fontWeight = FontWeight.SemiBold,
                fontSize = 14.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Text(
                    text = track.artistName,
                    color = YandexColors.TextSecondary,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (track.releaseYear != null && rankWidthDp >= 28) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(4.dp))
                            .background(Color.White.copy(alpha = 0.08f))
                            .padding(horizontal = 5.dp, vertical = 1.dp)
                    ) {
                        Text(
                            text = "${track.releaseYear}",
                            color = YandexColors.TextMuted,
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Bold,
                            style = LocalTextStyle.current.copy(fontFeatureSettings = "tnum")
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(6.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(3.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(Color.White.copy(alpha = 0.08f))
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(barFraction)
                        .height(3.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(
                            Brush.horizontalGradient(
                                listOf(YandexColors.Yellow, YandexColors.WavePink)
                            )
                        )
                )
            }
        }
        Spacer(modifier = Modifier.width(10.dp))
        Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(YandexColors.Yellow.copy(alpha = 0.14f))
                    .padding(horizontal = 7.dp, vertical = 2.dp)
            ) {
                Text(
                    text = "${track.playCount}×",
                    color = YandexColors.Yellow,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 11.sp,
                    style = LocalTextStyle.current.copy(fontFeatureSettings = "tnum")
                )
            }
            Text(
                text = "${track.listenedMinutes} мин",
                color = YandexColors.TextMuted,
                fontSize = 10.sp,
                style = LocalTextStyle.current.copy(fontFeatureSettings = "tnum")
            )
        }
        if (onLaunch != null) {
            Spacer(modifier = Modifier.width(6.dp))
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
        }
    }
}

@Composable
private fun ArtistChartRow(
    rank: Int,
    artist: ArtistStat,
    relativeRatio: Float,
    onClick: () -> Unit
) {
    val barFraction = relativeRatio.coerceIn(0.06f, 1f)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = "%02d".format(rank),
            color = YandexColors.TextMuted,
            fontWeight = FontWeight.ExtraBold,
            fontSize = 12.sp,
            style = LocalTextStyle.current.copy(fontFeatureSettings = "tnum"),
            modifier = Modifier.width(30.dp)
        )
        ArtworkImage(
            imageUrl = artist.imageUrl,
            fallbackTitle = artist.artistName,
            isCircle = true,
            expandable = true,
            expandTitle = artist.artistName,
            expandSubtitle = "Исполнитель",
            modifier = Modifier
                .size(50.dp)
                .border(0.8.dp, Color.White.copy(alpha = 0.14f), CircleShape)
        )
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = artist.artistName,
                color = YandexColors.TextPrimary,
                fontWeight = FontWeight.SemiBold,
                fontSize = 14.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "${artist.sharePercent}% · хит: ${artist.topTrackTitle}",
                color = YandexColors.TextSecondary,
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(6.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(3.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(Color.White.copy(alpha = 0.08f))
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(barFraction)
                        .height(3.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(
                            Brush.horizontalGradient(
                                listOf(YandexColors.Yellow, YandexColors.WavePink)
                            )
                        )
                )
            }
        }
        Spacer(modifier = Modifier.width(10.dp))
        Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(YandexColors.WavePink.copy(alpha = 0.16f))
                    .padding(horizontal = 7.dp, vertical = 2.dp)
            ) {
                Text(
                    text = "${artist.listenedMinutes} м",
                    color = YandexColors.WavePink,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 11.sp,
                    style = LocalTextStyle.current.copy(fontFeatureSettings = "tnum")
                )
            }
            Text(
                text = "${artist.playCount}×",
                color = YandexColors.TextMuted,
                fontSize = 10.sp,
                style = LocalTextStyle.current.copy(fontFeatureSettings = "tnum")
            )
        }
        Spacer(modifier = Modifier.width(4.dp))
        Text(
            text = "›",
            color = YandexColors.TextMuted,
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold
        )
    }
}

@Composable
private fun GenreDonutCard(
    genres: List<GenreStat>,
    onOpenGenre: (String) -> Unit
) {
    val shownGenres = remember(genres) { genres.take(10) }
    val topGenre = shownGenres.first()
    val sweepAnim = remember { Animatable(0f) }
    LaunchedEffect(shownGenres) {
        sweepAnim.snapTo(0f)
        sweepAnim.animateTo(1f, animationSpec = tween(durationMillis = 900))
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(YandexColors.Surface)
            .padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 4.dp),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier.size(220.dp),
                contentAlignment = Alignment.Center
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val strokePx = 28.dp.toPx()
                    val diameter = size.minDimension - strokePx
                    val topLeft = Offset((size.width - diameter) / 2f, (size.height - diameter) / 2f)
                    val total = shownGenres.sumOf { it.listenedMinutes.coerceAtLeast(1) }.toFloat()
                    var startAngle = -90f
                    shownGenres.forEach { genre ->
                        val fullSweep = (genre.listenedMinutes.coerceAtLeast(1) / total) * 360f
                        val sweep = (fullSweep - 2f).coerceAtLeast(1.5f) * sweepAnim.value
                        drawArc(
                            color = Color(genre.colorHex),
                            startAngle = startAngle,
                            sweepAngle = sweep,
                            useCenter = false,
                            topLeft = topLeft,
                            size = Size(diameter, diameter),
                            style = Stroke(width = strokePx, cap = StrokeCap.Butt)
                        )
                        startAngle += fullSweep
                    }
                }
                Column(
                    modifier = Modifier.padding(horizontal = 36.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = "${topGenre.sharePercent}%",
                        color = YandexColors.TextPrimary,
                        fontSize = 32.sp,
                        fontWeight = FontWeight.Black,
                        letterSpacing = (-1).sp
                    )
                    Text(
                        text = topGenre.genre,
                        color = YandexColors.TextSecondary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center
                    )
                }
            }
        }

        Text(
            text = "Нажми на жанр, чтобы увидеть группы и артистов",
            color = YandexColors.TextMuted,
            fontSize = 11.sp
        )

        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            shownGenres.forEach { genre ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { onOpenGenre(genre.genre) }
                        .padding(horizontal = 8.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(10.dp)
                            .clip(CircleShape)
                            .background(Color(genre.colorHex))
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = genre.genre,
                        color = YandexColors.TextPrimary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    if (genre.topArtistAvatars.isNotEmpty()) {
                        Spacer(modifier = Modifier.width(6.dp))
                        Box(
                            modifier = Modifier
                                .width((22 + (genre.topArtistAvatars.size - 1) * 12).dp)
                                .height(22.dp)
                        ) {
                            genre.topArtistAvatars.forEachIndexed { aIdx, avatarUrl ->
                                ArtworkImage(
                                    imageUrl = avatarUrl,
                                    fallbackTitle = genre.genre,
                                    isCircle = true,
                                    modifier = Modifier
                                        .offset(x = (aIdx * 12).dp)
                                        .size(22.dp)
                                        .border(1.dp, YandexColors.Surface, CircleShape)
                                )
                            }
                        }
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = "${genre.listenedMinutes} мин",
                        color = YandexColors.TextSecondary,
                        fontSize = 12.sp
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = "${genre.sharePercent}%",
                        color = YandexColors.TextPrimary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "›",
                        color = YandexColors.TextMuted,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}

@Composable
private fun EmptyChartPlaceholder() {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(YandexColors.Surface)
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = "За этот период ещё нет прослушанных треков",
            color = YandexColors.TextSecondary
        )
    }
}
