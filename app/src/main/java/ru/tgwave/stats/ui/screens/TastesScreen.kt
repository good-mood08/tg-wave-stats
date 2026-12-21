package ru.tgwave.stats.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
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
import ru.tgwave.stats.domain.GenreStat
import ru.tgwave.stats.domain.PeriodFilter
import ru.tgwave.stats.domain.PeriodReport
import ru.tgwave.stats.ui.MainUiState
import ru.tgwave.stats.ui.components.ArtworkImage
import ru.tgwave.stats.ui.components.CrispProgressBar
import ru.tgwave.stats.ui.components.EraTimelineBridgeCard
import ru.tgwave.stats.ui.components.HourlyActivityCard
import ru.tgwave.stats.ui.components.PeriodLeadersDuoCard
import ru.tgwave.stats.ui.components.RepeatAndDiscoveryRow
import ru.tgwave.stats.ui.components.TasteAuraHeroCard
import ru.tgwave.stats.ui.components.TasteBalanceGauge
import ru.tgwave.stats.ui.theme.YandexColors
import java.time.LocalDate
import kotlin.math.roundToInt

@Composable
fun TastesScreen(
    state: MainUiState,
    onSelectFilter: (PeriodFilter) -> Unit,
    onOpenArtist: (String) -> Unit = {},
    onOpenGenre: (String) -> Unit,
    onOpenTrack: (String, String) -> Unit,
    onOpenArtistsChart: () -> Unit,
    onOpenYearsChart: () -> Unit = {},
    onOpenWrapped: () -> Unit
) {
    val report = state.report
    var showMonthPicker by remember { mutableStateOf(false) }
    val today = remember { LocalDate.now() }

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
                    text = "Мои вкусы",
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

        // Yandex Music-style multi-radial Genre Taste Aura hero card
        item {
            TasteAuraHeroCard(
                report = report,
                onOpenWrapped = onOpenWrapped
            )
        }

        if (report.topArtists.isNotEmpty() || report.topTracks.isNotEmpty()) {
            item {
                PeriodLeadersDuoCard(
                    topArtist = report.topArtists.firstOrNull(),
                    topTrack = report.topTracks.firstOrNull(),
                    onOpenArtist = onOpenArtist,
                    onOpenTrack = onOpenTrack
                )
            }
            item {
                RepeatAndDiscoveryRow(
                    topTracks = report.topTracks,
                    topArtists = report.topArtists,
                    newArtistsCount = report.newArtistsCount,
                    streakDays = report.streakDays,
                    onOpenTrack = onOpenTrack,
                    onOpenArtists = onOpenArtistsChart
                )
            }
        }

        item {
            GenreDnaCard(
                genres = report.genreStats,
                onOpenGenre = onOpenGenre
            )
        }

        item {
            EraTimelineBridgeCard(
                averageYear = report.averageReleaseYear,
                decadeStats = report.decadeStats,
                releaseYearStats = report.releaseYearStats,
                onOpenYearsChart = onOpenYearsChart
            )
        }

        // Single clear interactive 24h + 4 day-parts histogram (replaces old redundant cards)
        item {
            HourlyActivityCard(
                hourlyMinutes = report.hourlyMinutes,
                dayParts = report.dayParts,
                peakLabel = report.peakDayPeriodLabel,
                title = "Биоритм и часы активности"
            )
        }

        item {
            WeekdayDistributionCard(weekdayMinutes = report.weekdayMinutes)
        }

        item {
            val activeYear = when (val f = state.selectedFilter) {
                is PeriodFilter.Month -> f.year
                is PeriodFilter.Year -> f.year
                PeriodFilter.AllTime -> today.year
            }
            YearlyWaveCard(
                monthlyMinutes = report.monthlyMinutes,
                targetYear = activeYear,
                currentYear = today.year,
                currentMonth = today.monthValue
            )
        }

        item {
            TasteBalanceGauge(
                top3SharePercent = report.top3ArtistsSharePercent,
                newArtistsCount = report.newArtistsCount,
                uniqueArtists = report.uniqueArtists,
                avgCompletionPercent = report.avgCompletionPercent,
                onOpenArtistsChart = onOpenArtistsChart
            )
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
private fun PersonaShowcaseCard(
    report: PeriodReport,
    onOpenWrapped: () -> Unit
) {
    val persona = report.persona
    val accent = Color(persona.accentHex)
    val mosaicCovers = remember(report.topTracks, report.topArtists) {
        (report.topTracks.mapNotNull { it.coverUrl } + report.topArtists.mapNotNull { it.imageUrl })
            .filter { it.startsWith("http", ignoreCase = true) }
            .distinct()
            .take(6)
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(YandexColors.Surface)
            .clickable(enabled = report.totalPlays > 0, onClick = onOpenWrapped)
    ) {
        if (mosaicCovers.size >= 3) {
            val row1 = (0..2).map { mosaicCovers[it % mosaicCovers.size] }
            val row2 = (3..5).map { mosaicCovers[it % mosaicCovers.size] }
            Column(
                modifier = Modifier
                    .matchParentSize()
                    .blur(18.dp)
                    .alpha(0.55f)
            ) {
                Row(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    row1.forEach { url ->
                        ArtworkImage(
                            imageUrl = url,
                            fallbackTitle = persona.title,
                            cornerRadius = 0.dp,
                            modifier = Modifier.weight(1f).fillMaxHeight()
                        )
                    }
                }
                Row(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    row2.forEach { url ->
                        ArtworkImage(
                            imageUrl = url,
                            fallbackTitle = persona.title,
                            cornerRadius = 0.dp,
                            modifier = Modifier.weight(1f).fillMaxHeight()
                        )
                    }
                }
            }
        } else {
            Image(
                painter = painterResource(id = R.drawable.art_vibe_card),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .matchParentSize()
                    .alpha(0.38f)
            )
        }

        Box(
            modifier = Modifier
                .matchParentSize()
                .background(
                    Brush.verticalGradient(
                        listOf(Color(0x880A0A0C), Color(0xEB0A0A0C))
                    )
                )
        )

        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(accent)
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = persona.badgeTag,
                        color = YandexColors.OnYellow,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                }
                if (report.totalPlays > 0) {
                    Text(
                        text = "Сторис-итоги ›",
                        color = accent,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            Text(
                text = persona.title,
                style = MaterialTheme.typography.headlineMedium,
                color = YandexColors.TextPrimary
            )
            Text(
                text = persona.subtitle,
                color = accent,
                fontWeight = FontWeight.Bold,
                fontSize = 14.sp
            )
            Text(
                text = persona.description,
                style = MaterialTheme.typography.bodyMedium,
                color = YandexColors.TextSecondary
            )
        }
    }
}

@Composable
private fun GenreDnaCard(
    genres: List<GenreStat>,
    onOpenGenre: (String) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(YandexColors.Surface)
            .padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Жанровая ДНК",
                style = MaterialTheme.typography.titleLarge,
                color = YandexColors.TextPrimary
            )
            if (genres.isNotEmpty()) {
                Text(
                    text = "Нажми на жанр ›",
                    color = YandexColors.TextMuted,
                    fontSize = 11.sp
                )
            }
        }

        if (genres.isEmpty()) {
            Text(
                text = "Когда появятся треки, здесь соберётся карта твоих жанров.",
                color = YandexColors.TextSecondary,
                fontSize = 14.sp
            )
            return@Column
        }

        val topGenres = genres.take(6)

        // Clean full-width proportional spectrum bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(14.dp)
                .clip(RoundedCornerShape(50))
                .background(Color(0xFF1F1F25)),
            horizontalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            topGenres.forEach { g ->
                Box(
                    modifier = Modifier
                        .weight(g.listenedMinutes.coerceAtLeast(1).toFloat())
                        .fillMaxHeight()
                        .background(Color(g.colorHex))
                )
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            topGenres.forEach { genre ->
                val color = Color(genre.colorHex)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(YandexColors.SurfaceElevated)
                        .clickable { onOpenGenre(genre.genre) }
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(9.dp)
                                .clip(CircleShape)
                                .background(color)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = genre.genre,
                            color = YandexColors.TextPrimary,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(modifier = Modifier.width(8.dp))

                        if (genre.topArtistAvatars.isNotEmpty()) {
                            Box(
                                modifier = Modifier
                                    .width((20 + (genre.topArtistAvatars.size - 1) * 10).dp)
                                    .height(20.dp)
                            ) {
                                genre.topArtistAvatars.forEachIndexed { aIdx, url ->
                                    ArtworkImage(
                                        imageUrl = url,
                                        fallbackTitle = genre.genre,
                                        isCircle = true,
                                        modifier = Modifier
                                            .offset(x = (aIdx * 10).dp)
                                            .size(20.dp)
                                            .border(1.dp, YandexColors.SurfaceElevated, CircleShape)
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                        }

                        Text(
                            text = "${genre.listenedMinutes} мин · ${genre.sharePercent}% ›",
                            color = color,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }
                    CrispProgressBar(
                        progress = (genre.sharePercent / 100f).coerceIn(0.04f, 1f),
                        color = color,
                        trackColor = Color.White.copy(alpha = 0.08f),
                        height = 5.dp
                    )
                }
            }
        }
    }
}

@Composable
private fun WeekdayDistributionCard(weekdayMinutes: List<Int>) {
    val labels = listOf("Пн", "Вт", "Ср", "Чт", "Пт", "Сб", "Вс")
    val fullLabels = listOf(
        "Понедельник", "Вторник", "Среда", "Четверг", "Пятница", "Суббота", "Воскресенье"
    )
    val totalMins = weekdayMinutes.sum().coerceAtLeast(1)
    val maxVal = (weekdayMinutes.maxOrNull() ?: 1).coerceAtLeast(1)
    val peakIdx = remember(weekdayMinutes) {
        weekdayMinutes.indices.maxByOrNull { weekdayMinutes[it] } ?: 0
    }
    var selectedIdx by remember(weekdayMinutes) { mutableIntStateOf(peakIdx) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(YandexColors.Surface)
            .padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Дни недели",
                style = MaterialTheme.typography.titleLarge,
                color = YandexColors.TextPrimary
            )
            val selMins = weekdayMinutes.getOrElse(selectedIdx) { 0 }
            val selPct = ((selMins * 100.0) / totalMins).roundToInt()
            if (weekdayMinutes.sum() > 0) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(YandexColors.YellowSoft)
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = "${fullLabels.getOrElse(selectedIdx) { "" }} · $selMins мин ($selPct%)",
                        color = YandexColors.Yellow,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(98.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.Bottom
        ) {
            weekdayMinutes.forEachIndexed { idx, mins ->
                val isSelected = selectedIdx == idx
                val ratio = (mins.toFloat() / maxVal.toFloat()).coerceIn(0.08f, 1f)
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { selectedIdx = idx }
                        .padding(vertical = 2.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Bottom
                ) {
                    if (mins > 0) {
                        Text(
                            text = "$mins",
                            color = if (isSelected) YandexColors.Yellow else YandexColors.TextMuted,
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Bold
                        )
                    } else {
                        Spacer(modifier = Modifier.height(12.dp))
                    }
                    Spacer(modifier = Modifier.height(2.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height((58f * ratio).dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(
                                when {
                                    isSelected -> YandexColors.Yellow
                                    mins > 0 -> YandexColors.WavePink.copy(alpha = 0.78f)
                                    else -> Color.White.copy(alpha = 0.08f)
                                }
                            )
                    )
                    Spacer(modifier = Modifier.height(5.dp))
                    Text(
                        text = labels.getOrElse(idx) { "" },
                        color = if (isSelected) Color.White else YandexColors.TextSecondary,
                        fontSize = 11.sp,
                        fontWeight = if (isSelected) FontWeight.ExtraBold else FontWeight.SemiBold
                    )
                }
            }
        }
    }
}

@Composable
private fun YearlyWaveCard(
    monthlyMinutes: List<Int>,
    targetYear: Int,
    currentYear: Int,
    currentMonth: Int
) {
    val monthsShort = listOf("Янв", "Фев", "Мар", "Апр", "Май", "Июн", "Июл", "Авг", "Сен", "Окт", "Ноя", "Дек")
    val monthsFull = listOf(
        "Январь", "Февраль", "Март", "Апрель", "Май", "Июнь",
        "Июль", "Август", "Сентябрь", "Октябрь", "Ноябрь", "Декабрь"
    )
    val lastMonth = when {
        targetYear > currentYear -> 0
        targetYear == currentYear -> currentMonth.coerceIn(1, 12)
        else -> 12
    }
    val visible = monthlyMinutes.take(lastMonth)
    if (visible.isEmpty()) return

    val maxVal = (visible.maxOrNull() ?: 1).coerceAtLeast(1)
    val peakIdx = remember(visible) {
        visible.indices.maxByOrNull { visible[it] } ?: visible.lastIndex
    }
    var selectedIdx by remember(visible) { mutableIntStateOf(peakIdx) }
    val safeSel = selectedIdx.coerceIn(0, visible.lastIndex)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(YandexColors.Surface)
            .padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "По месяцам · $targetYear",
                style = MaterialTheme.typography.titleLarge,
                color = YandexColors.TextPrimary
            )
            if (visible.sum() > 0) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(YandexColors.WaveCyan.copy(alpha = 0.16f))
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = "${monthsFull.getOrElse(safeSel) { "" }} · ${visible[safeSel]} мин",
                        color = YandexColors.WaveCyan,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(98.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.Bottom
        ) {
            visible.forEachIndexed { idx, mins ->
                val isSelected = safeSel == idx
                val ratio = (mins.toFloat() / maxVal.toFloat()).coerceIn(0.08f, 1f)
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { selectedIdx = idx }
                        .padding(vertical = 2.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Bottom
                ) {
                    if (isSelected && mins > 0) {
                        Text(
                            text = "$mins",
                            color = YandexColors.Yellow,
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1
                        )
                    } else {
                        Spacer(modifier = Modifier.height(12.dp))
                    }
                    Spacer(modifier = Modifier.height(2.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height((58f * ratio).dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(
                                when {
                                    isSelected -> YandexColors.Yellow
                                    mins > 0 -> YandexColors.WaveCyan.copy(alpha = 0.78f)
                                    else -> Color.White.copy(alpha = 0.08f)
                                }
                            )
                    )
                    Spacer(modifier = Modifier.height(5.dp))
                    Text(
                        text = monthsShort.getOrElse(idx) { "" },
                        color = if (isSelected) Color.White else YandexColors.TextSecondary,
                        fontSize = if (visible.size > 9) 9.sp else 10.sp,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                        maxLines = 1,
                        textAlign = TextAlign.Center
                    )
                }
            }
        }
    }
}
