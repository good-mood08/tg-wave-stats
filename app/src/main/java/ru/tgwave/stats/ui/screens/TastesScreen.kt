package ru.tgwave.stats.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.material3.LocalTextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ru.tgwave.stats.R
import ru.tgwave.stats.domain.GenreStat
import ru.tgwave.stats.domain.MediaSourceGroup
import ru.tgwave.stats.domain.PeriodFilter
import ru.tgwave.stats.domain.PeriodReport
import ru.tgwave.stats.ui.MainUiState
import ru.tgwave.stats.ui.components.ArtworkImage
import ru.tgwave.stats.ui.components.CrispProgressBar
import ru.tgwave.stats.ui.components.EraTimelineBridgeCard
import ru.tgwave.stats.ui.components.HourlyActivityCard
import ru.tgwave.stats.ui.components.PeriodLeadersDuoCard
import ru.tgwave.stats.ui.components.RepeatAndDiscoveryRow
import ru.tgwave.stats.ui.components.SegmentedWeekdayVuCard
import ru.tgwave.stats.ui.components.TasteAuraHeroCard
import ru.tgwave.stats.ui.components.TasteBalanceGauge
import ru.tgwave.stats.ui.theme.YandexColors
import java.time.LocalDate
import kotlin.math.roundToInt

@Composable
fun TastesScreen(
    state: MainUiState,
    onSelectFilter: (PeriodFilter) -> Unit,
    onSelectSourceFilter: (MediaSourceGroup?) -> Unit = {},
    onOpenArtist: (String) -> Unit = {},
    onOpenGenre: (String) -> Unit,
    onOpenTrack: (String, String) -> Unit,
    onOpenArtistsChart: () -> Unit,
    onOpenYearsChart: () -> Unit = {},
    onOpenWrapped: () -> Unit,
    onOpenWeekday: (Int) -> Unit = {}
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

        if (state.availableSources.size > 1) {
            item {
                SourceFilterStrip(
                    availableSources = state.availableSources,
                    selectedSource = state.selectedSourceFilter,
                    onSelectSource = onSelectSourceFilter
                )
            }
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
            SegmentedWeekdayVuCard(
                weekdayMinutes = report.weekdayMinutes,
                onOpenWeekday = onOpenWeekday
            )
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
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color(0xFF1A1A22))
                        .border(0.8.dp, color.copy(alpha = 0.24f), RoundedCornerShape(14.dp))
                        .clickable { onOpenGenre(genre.genre) },
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .width(4.dp)
                            .height(54.dp)
                            .background(color)
                    )
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(horizontal = 12.dp, vertical = 9.dp),
                        verticalArrangement = Arrangement.spacedBy(7.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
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
                                                .border(1.dp, Color(0xFF1A1A22), CircleShape)
                                        )
                                    }
                                }
                                Spacer(modifier = Modifier.width(8.dp))
                            }

                            Text(
                                text = "${genre.listenedMinutes} мин · ${genre.sharePercent}% ›",
                                color = color,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.ExtraBold,
                                style = LocalTextStyle.current.copy(fontFeatureSettings = "tnum")
                            )
                        }
                        // 14-segment micro-LED indicator bar
                        val ratio = (genre.sharePercent / 100f).coerceIn(0.05f, 1f)
                        Canvas(modifier = Modifier.fillMaxWidth().height(5.dp)) {
                            val segs = 14
                            val gap = 3.dp.toPx()
                            val sw = (size.width - gap * (segs - 1)) / segs
                            val lit = (ratio * segs).roundToInt().coerceIn(1, segs)
                            for (s in 0 until segs) {
                                drawRoundRect(
                                    color = if (s < lit) color else Color.White.copy(alpha = 0.08f),
                                    topLeft = Offset(s * (sw + gap), 0f),
                                    size = Size(sw, size.height),
                                    cornerRadius = CornerRadius(2.dp.toPx(), 2.dp.toPx())
                                )
                            }
                        }
                    }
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

        // Mirrored Studio Audio-Waveform & Smooth Bezier Sound Envelope
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(126.dp)
                .pointerInput(visible) {
                    detectTapGestures { offset ->
                        if (visible.size <= 1) {
                            selectedIdx = 0
                            return@detectTapGestures
                        }
                        val pad = 12.dp.toPx()
                        val usableW = (size.width - pad * 2f).coerceAtLeast(10f)
                        val t = ((offset.x - pad) / usableW).coerceIn(0f, 1f)
                        selectedIdx = (t * (visible.size - 1)).roundToInt().coerceIn(0, visible.lastIndex)
                    }
                }
        ) {
            val w = size.width
            val h = size.height
            val pad = 12.dp.toPx()
            val usableW = (w - pad * 2f).coerceAtLeast(10f)
            val baseY = h * 0.72f
            val upMaxH = baseY - 12.dp.toPx()
            val downMaxH = (h - baseY) - 6.dp.toPx()

            // Subtle baseline axis
            drawLine(
                color = Color.White.copy(alpha = 0.14f),
                start = Offset(0f, baseY),
                end = Offset(w, baseY),
                strokeWidth = 1.dp.toPx()
            )
            // Studio horizontal guide hairlines
            drawLine(
                color = Color.White.copy(alpha = 0.05f),
                start = Offset(0f, baseY - upMaxH * 0.5f),
                end = Offset(w, baseY - upMaxH * 0.5f),
                strokeWidth = 0.7.dp.toPx()
            )

            val upperPts = visible.mapIndexed { idx, mins ->
                val x = if (visible.size == 1) w / 2f else pad + (idx.toFloat() / (visible.size - 1)) * usableW
                val r = (mins.toFloat() / maxVal.toFloat()).coerceIn(0f, 1f)
                Offset(x, baseY - upMaxH * r)
            }
            val lowerPts = visible.mapIndexed { idx, mins ->
                val x = upperPts[idx].x
                val r = (mins.toFloat() / maxVal.toFloat()).coerceIn(0f, 1f)
                Offset(x, baseY + downMaxH * r * 0.85f)
            }

            if (upperPts.size >= 2) {
                val upPath = Path().apply {
                    moveTo(upperPts.first().x, upperPts.first().y)
                    for (i in 0 until upperPts.lastIndex) {
                        val p0 = upperPts[i]
                        val p1 = upperPts[i + 1]
                        val cx = (p0.x + p1.x) / 2f
                        cubicTo(cx, p0.y, cx, p1.y, p1.x, p1.y)
                    }
                }
                val upFill = Path().apply {
                    addPath(upPath)
                    lineTo(upperPts.last().x, baseY)
                    lineTo(upperPts.first().x, baseY)
                    close()
                }
                drawPath(
                    path = upFill,
                    brush = Brush.verticalGradient(
                        colors = listOf(YandexColors.WaveCyan.copy(alpha = 0.42f), YandexColors.WavePink.copy(alpha = 0.14f), Color.Transparent),
                        startY = 10.dp.toPx(),
                        endY = baseY
                    )
                )
                drawPath(
                    path = upPath,
                    brush = Brush.horizontalGradient(listOf(YandexColors.WaveCyan, YandexColors.Yellow)),
                    style = Stroke(width = 2.4.dp.toPx(), cap = StrokeCap.Round)
                )

                val downPath = Path().apply {
                    moveTo(lowerPts.first().x, lowerPts.first().y)
                    for (i in 0 until lowerPts.lastIndex) {
                        val p0 = lowerPts[i]
                        val p1 = lowerPts[i + 1]
                        val cx = (p0.x + p1.x) / 2f
                        cubicTo(cx, p0.y, cx, p1.y, p1.x, p1.y)
                    }
                }
                val downFill = Path().apply {
                    addPath(downPath)
                    lineTo(lowerPts.last().x, baseY)
                    lineTo(lowerPts.first().x, baseY)
                    close()
                }
                drawPath(
                    path = downFill,
                    brush = Brush.verticalGradient(
                        colors = listOf(YandexColors.WaveCyan.copy(alpha = 0.22f), Color.Transparent),
                        startY = baseY,
                        endY = h
                    )
                )
            }

            // Vertical mirrored waveform ticks for each month + selected cursor
            upperPts.forEachIndexed { idx, pt ->
                val isSel = idx == safeSel
                drawLine(
                    color = if (isSel) YandexColors.Yellow else Color.White.copy(alpha = 0.14f),
                    start = Offset(pt.x, pt.y),
                    end = Offset(pt.x, lowerPts[idx].y),
                    strokeWidth = if (isSel) 1.8.dp.toPx() else 1.dp.toPx(),
                    cap = StrokeCap.Round
                )
                drawCircle(
                    color = if (isSel) YandexColors.Yellow else YandexColors.WaveCyan.copy(alpha = 0.85f),
                    radius = if (isSel) 5.dp.toPx() else 2.5.dp.toPx(),
                    center = pt
                )
                if (isSel) {
                    drawCircle(
                        color = YandexColors.Yellow.copy(alpha = 0.28f),
                        radius = 10.dp.toPx(),
                        center = pt
                    )
                    drawCircle(
                        color = Color(0xFF0E0E14),
                        radius = 2.dp.toPx(),
                        center = pt
                    )
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            visible.forEachIndexed { idx, _ ->
                val isSel = idx == safeSel
                Text(
                    text = monthsShort.getOrElse(idx) { "" },
                    color = if (isSel) YandexColors.Yellow else YandexColors.TextMuted,
                    fontSize = if (visible.size > 9) 9.sp else 10.sp,
                    fontWeight = if (isSel) FontWeight.ExtraBold else FontWeight.Medium,
                    maxLines = 1,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .clickable { selectedIdx = idx }
                        .padding(horizontal = 2.dp, vertical = 2.dp)
                )
            }
        }
    }
}
