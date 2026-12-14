package ru.tgwave.stats.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import ru.tgwave.stats.domain.CalendarDayStats
import ru.tgwave.stats.domain.DayActivityCell
import ru.tgwave.stats.domain.DayPartsBreakdown
import ru.tgwave.stats.domain.DecadeStat
import ru.tgwave.stats.domain.ReleaseYearStat
import ru.tgwave.stats.domain.StatsCalculator
import ru.tgwave.stats.domain.TrackStat
import ru.tgwave.stats.domain.WeekDayHeatmapCell
import ru.tgwave.stats.ui.theme.YandexColors
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.temporal.TemporalAdjusters
import kotlin.math.roundToInt

private enum class HeatmapScope(val label: String) {
    WEEK("Неделя"),
    MONTH("Месяц"),
    YEAR("Год")
}

private val russianMonthsShortLower = listOf(
    "янв", "фев", "мар", "апр", "мая", "июн",
    "июл", "авг", "сен", "окт", "ноя", "дек"
)

private val russianMonthsShortCap = listOf(
    "Янв", "Фев", "Мар", "Апр", "Май", "Июн",
    "Июл", "Авг", "Сен", "Окт", "Ноя", "Дек"
)

private val russianWeekdaysShort = listOf("Пн", "Вт", "Ср", "Чт", "Пт", "Сб", "Вс")

private fun formatDateRuShort(d: LocalDate): String {
    return "${d.dayOfMonth} ${russianMonthsShortLower.getOrElse(d.monthValue - 1) { "" }}"
}

private fun formatIsoRuShort(dateIso: String): String {
    return try {
        formatDateRuShort(LocalDate.parse(dateIso))
    } catch (_: Throwable) {
        dateIso
    }
}

private fun heatTileColor(minutes: Int, maxMinutes: Int): Color {
    if (minutes <= 0) return Color(0xFF1F1F23)
    val ratio = minutes.toFloat() / maxMinutes.coerceAtLeast(1).toFloat()
    return when {
        ratio < 0.25f -> Color(0xFF5A490D)
        ratio < 0.50f -> Color(0xFF9C7E12)
        ratio < 0.78f -> Color(0xFFD9AE17)
        else -> YandexColors.Yellow
    }
}

@Composable
fun SmoothWaveAreaChart(
    points: List<Pair<String, Int>>,
    title: String = "Динамика прослушиваний",
    accentColor: Color = YandexColors.Yellow,
    modifier: Modifier = Modifier
) {
    val maxVal = (points.maxOfOrNull { it.second } ?: 0).coerceAtLeast(1)
    val defaultPeakIdx = remember(points) {
        points.indices.maxByOrNull { points[it].second } ?: 0
    }
    var selectedIdx by remember(points) { mutableIntStateOf(defaultPeakIdx) }
    val activeIdx = selectedIdx.coerceIn(0, (points.size - 1).coerceAtLeast(0))
    val activePair = points.getOrNull(activeIdx)

    Column(
        modifier = modifier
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
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleLarge,
                    color = YandexColors.TextPrimary
                )
                if (points.isNotEmpty()) {
                    Text(
                        text = "Нажми на точку графика",
                        color = YandexColors.TextMuted,
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            if (activePair != null) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(accentColor.copy(alpha = 0.16f))
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    val prefix = if (activeIdx == defaultPeakIdx && activePair.second > 0) "Пик · " else ""
                    Text(
                        text = "$prefix${activePair.first}: ${activePair.second} мин",
                        color = accentColor,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        if (points.isEmpty()) {
            Text(
                text = "Недостаточно точек для построения кривой",
                color = YandexColors.TextSecondary,
                fontSize = 13.sp
            )
            return@Column
        }

        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(140.dp)
                .pointerInput(points) {
                    detectTapGestures { offset ->
                        if (points.size <= 1) {
                            selectedIdx = 0
                            return@detectTapGestures
                        }
                        val leftPadPx = 12.dp.toPx()
                        val usableW = (size.width - 2f * leftPadPx).coerceAtLeast(10f)
                        val t = ((offset.x - leftPadPx) / usableW).coerceIn(0f, 1f)
                        selectedIdx = (t * (points.size - 1)).roundToInt().coerceIn(0, points.lastIndex)
                    }
                }
        ) {
            val w = size.width
            val h = size.height
            val leftPad = 12.dp.toPx()
            val usableW = (w - 2f * leftPad).coerceAtLeast(10f)
            val topPad = 14.dp.toPx()
            val bottomPad = 10.dp.toPx()
            val usableH = (h - topPad - bottomPad).coerceAtLeast(10f)

            for (step in 0..2) {
                val y = topPad + (usableH / 2f) * step
                drawLine(
                    color = Color.White.copy(alpha = 0.06f),
                    start = Offset(0f, y),
                    end = Offset(w, y),
                    strokeWidth = 0.8.dp.toPx()
                )
            }

            val coords = points.mapIndexed { idx, (_, value) ->
                val x = if (points.size == 1) w / 2f else leftPad + (idx.toFloat() / (points.size - 1)) * usableW
                val ratio = value.toFloat() / maxVal.toFloat()
                val y = topPad + usableH * (1f - ratio)
                Offset(x, y)
            }

            val strokePath = Path().apply {
                moveTo(coords.first().x, coords.first().y)
                for (i in 0 until coords.size - 1) {
                    val p0 = coords[i]
                    val p1 = coords[i + 1]
                    val cx = (p0.x + p1.x) / 2f
                    cubicTo(cx, p0.y, cx, p1.y, p1.x, p1.y)
                }
            }

            val fillPath = Path().apply {
                addPath(strokePath)
                lineTo(coords.last().x, h)
                lineTo(coords.first().x, h)
                close()
            }

            drawPath(
                path = fillPath,
                brush = Brush.verticalGradient(
                    colors = listOf(accentColor.copy(alpha = 0.34f), Color.Transparent),
                    startY = topPad,
                    endY = h
                )
            )

            drawPath(
                path = strokePath,
                color = accentColor,
                style = Stroke(width = 2.8.dp.toPx(), cap = StrokeCap.Round)
            )

            val focusOffset = coords[activeIdx]
            drawLine(
                color = accentColor.copy(alpha = 0.30f),
                start = Offset(focusOffset.x, topPad),
                end = Offset(focusOffset.x, h - bottomPad),
                strokeWidth = 1.dp.toPx()
            )
            drawCircle(
                color = accentColor.copy(alpha = 0.28f),
                radius = 11.dp.toPx(),
                center = focusOffset
            )
            drawCircle(
                color = accentColor,
                radius = 4.5.dp.toPx(),
                center = focusOffset
            )
            drawCircle(
                color = YandexColors.Surface,
                radius = 2.dp.toPx(),
                center = focusOffset
            )
        }

        val labelIndices = listOf(
            0,
            points.size / 3,
            (points.size * 2) / 3,
            points.lastIndex
        ).distinct()
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            labelIndices.forEach { idx ->
                Text(
                    text = points[idx].first,
                    color = YandexColors.TextMuted,
                    fontSize = 11.sp
                )
            }
        }
    }
}

@Composable
fun ActivityHeatmapCard(
    allDaysMap: Map<LocalDate, CalendarDayStats>,
    onOpenDate: (String) -> Unit = {},
    modifier: Modifier = Modifier
) {
    var scope by remember { mutableStateOf(HeatmapScope.MONTH) }
    val today = remember { LocalDate.now() }
    val currentMonday = remember(today) {
        today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
    }
    val currentYm = remember(today) { YearMonth.from(today) }

    val weekPageCount = 104
    val weekPagerState = rememberPagerState(initialPage = weekPageCount - 1, pageCount = { weekPageCount })

    val monthPageCount = 36
    val monthPagerState = rememberPagerState(initialPage = monthPageCount - 1, pageCount = { monthPageCount })

    var selectedYear by remember(today) { mutableIntStateOf(today.year) }
    val minYear = today.year - 4
    val maxYear = today.year

    val coroutineScope = rememberCoroutineScope()

    val isAtPresent = when (scope) {
        HeatmapScope.WEEK -> weekPagerState.currentPage == weekPageCount - 1
        HeatmapScope.MONTH -> monthPagerState.currentPage == monthPageCount - 1
        HeatmapScope.YEAR -> selectedYear == today.year
    }

    val navLabel = when (scope) {
        HeatmapScope.WEEK -> {
            val weeksAgo = (weekPageCount - 1 - weekPagerState.currentPage).toLong()
            val mon = currentMonday.minusWeeks(weeksAgo)
            val sun = mon.plusDays(6)
            "${formatDateRuShort(mon)} — ${formatDateRuShort(sun)}"
        }
        HeatmapScope.MONTH -> {
            val monthsAgo = (monthPageCount - 1 - monthPagerState.currentPage).toLong()
            val ym = currentYm.minusMonths(monthsAgo)
            "${StatsCalculator.monthName(ym.monthValue)} ${ym.year}"
        }
        HeatmapScope.YEAR -> {
            val activeDays = (0 until LocalDate.of(selectedYear, 1, 1).lengthOfYear()).count { offset ->
                val d = LocalDate.of(selectedYear, 1, 1).plusDays(offset.toLong())
                (allDaysMap[d]?.minutes ?: 0) > 0
            }
            "$selectedYear год • активных дней: $activeDays"
        }
    }

    val canGoPrev = when (scope) {
        HeatmapScope.WEEK -> weekPagerState.currentPage > 0
        HeatmapScope.MONTH -> monthPagerState.currentPage > 0
        HeatmapScope.YEAR -> selectedYear > minYear
    }
    val canGoNext = !isAtPresent

    Column(
        modifier = modifier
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
                text = "Тепловая карта дней",
                style = MaterialTheme.typography.titleLarge,
                color = YandexColors.TextPrimary
            )
            if (!isAtPresent) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(YandexColors.YellowSoft)
                        .clickable {
                            when (scope) {
                                HeatmapScope.WEEK -> coroutineScope.launch {
                                    weekPagerState.animateScrollToPage(weekPageCount - 1)
                                }
                                HeatmapScope.MONTH -> coroutineScope.launch {
                                    monthPagerState.animateScrollToPage(monthPageCount - 1)
                                }
                                HeatmapScope.YEAR -> selectedYear = today.year
                            }
                        }
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = "Сегодня",
                        color = YandexColors.Yellow,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        // 3-mode switch: Неделя | Месяц | Год
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(50))
                .background(YandexColors.SurfaceElevated)
                .padding(3.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            HeatmapScope.entries.forEach { item ->
                val selected = scope == item
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(50))
                        .background(if (selected) Color.White else Color.Transparent)
                        .clickable { scope = item }
                        .padding(vertical = 7.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = item.label,
                        color = if (selected) Color.Black else YandexColors.TextSecondary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        // Calendar Pager Header: ‹  Декабрь 2026  ›
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            CalendarNavArrow(
                symbol = "‹",
                enabled = canGoPrev,
                onClick = {
                    when (scope) {
                        HeatmapScope.WEEK -> coroutineScope.launch {
                            weekPagerState.animateScrollToPage((weekPagerState.currentPage - 1).coerceAtLeast(0))
                        }
                        HeatmapScope.MONTH -> coroutineScope.launch {
                            monthPagerState.animateScrollToPage((monthPagerState.currentPage - 1).coerceAtLeast(0))
                        }
                        HeatmapScope.YEAR -> if (selectedYear > minYear) selectedYear--
                    }
                }
            )
            Text(
                text = navLabel,
                color = Color.White,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold
            )
            CalendarNavArrow(
                symbol = "›",
                enabled = canGoNext,
                onClick = {
                    when (scope) {
                        HeatmapScope.WEEK -> coroutineScope.launch {
                            weekPagerState.animateScrollToPage((weekPagerState.currentPage + 1).coerceAtMost(weekPageCount - 1))
                        }
                        HeatmapScope.MONTH -> coroutineScope.launch {
                            monthPagerState.animateScrollToPage((monthPagerState.currentPage + 1).coerceAtMost(monthPageCount - 1))
                        }
                        HeatmapScope.YEAR -> if (selectedYear < maxYear) selectedYear++
                    }
                }
            )
        }

        when (scope) {
            HeatmapScope.WEEK -> {
                HorizontalPager(
                    state = weekPagerState,
                    modifier = Modifier.fillMaxWidth()
                ) { page ->
                    val weeksAgo = (weekPageCount - 1 - page).toLong()
                    val monday = currentMonday.minusWeeks(weeksAgo)
                    val isoFmt = DateTimeFormatter.ISO_LOCAL_DATE
                    val weekCells = remember(monday, allDaysMap) {
                        (0L..6L).map { offset ->
                            val d = monday.plusDays(offset)
                            val stats = allDaysMap[d]
                            WeekDayHeatmapCell(
                                dateIso = d.format(isoFmt),
                                dayOfMonth = d.dayOfMonth,
                                weekdayShort = russianWeekdaysShort[offset.toInt()],
                                totalMinutes = stats?.minutes ?: 0,
                                plays = stats?.plays ?: 0,
                                morningMinutes = stats?.morningMinutes ?: 0,
                                dayMinutes = stats?.dayMinutes ?: 0,
                                eveningMinutes = stats?.eveningMinutes ?: 0,
                                nightMinutes = stats?.nightMinutes ?: 0
                            )
                        }
                    }
                    WeekHeatmapMatrix(weekCells = weekCells, onOpenDate = onOpenDate)
                }
            }
            HeatmapScope.MONTH -> {
                HorizontalPager(
                    state = monthPagerState,
                    modifier = Modifier.fillMaxWidth()
                ) { page ->
                    val monthsAgo = (monthPageCount - 1 - page).toLong()
                    val ym = currentYm.minusMonths(monthsAgo)
                    val isoFmt = DateTimeFormatter.ISO_LOCAL_DATE
                    val monthCells = remember(ym, allDaysMap) {
                        (1..ym.lengthOfMonth()).map { day ->
                            val d = ym.atDay(day)
                            val stats = allDaysMap[d]
                            DayActivityCell(
                                dateIso = d.format(isoFmt),
                                dayOfMonth = d.dayOfMonth,
                                weekdayMon1To7 = d.dayOfWeek.value,
                                minutes = stats?.minutes ?: 0,
                                plays = stats?.plays ?: 0
                            )
                        }
                    }
                    MonthHeatmapCalendar(monthCells = monthCells, onOpenDate = onOpenDate)
                }
            }
            HeatmapScope.YEAR -> {
                val isoFmt = DateTimeFormatter.ISO_LOCAL_DATE
                val (yearCells, monthlyMins) = remember(selectedYear, allDaysMap) {
                    val start = LocalDate.of(selectedYear, 1, 1)
                    val len = start.lengthOfYear()
                    val cells = (0 until len).map { offset ->
                        val d = start.plusDays(offset.toLong())
                        val stats = allDaysMap[d]
                        DayActivityCell(
                            dateIso = d.format(isoFmt),
                            dayOfMonth = d.dayOfMonth,
                            weekdayMon1To7 = d.dayOfWeek.value,
                            minutes = stats?.minutes ?: 0,
                            plays = stats?.plays ?: 0
                        )
                    }
                    val mSums = IntArray(12)
                    cells.forEach { cell ->
                        val m = LocalDate.parse(cell.dateIso).monthValue - 1
                        mSums[m] += cell.minutes
                    }
                    cells to mSums.toList()
                }
                YearHeatmapMatrix(
                    yearCells = yearCells,
                    monthlyMinutes = monthlyMins,
                    onOpenDate = onOpenDate
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = if (scope == HeatmapScope.YEAR) "Листай сетку или ‹ год ›" else "Свайпай календарь ‹ ›",
                color = YandexColors.TextMuted,
                fontSize = 10.sp
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Меньше ", color = YandexColors.TextMuted, fontSize = 10.sp)
                listOf(
                    Color(0xFF1F1F23),
                    Color(0xFF5A490D),
                    Color(0xFF9C7E12),
                    Color(0xFFD9AE17),
                    YandexColors.Yellow
                ).forEach { c ->
                    Box(
                        modifier = Modifier
                            .padding(horizontal = 2.dp)
                            .size(10.dp)
                            .clip(RoundedCornerShape(3.dp))
                            .background(c)
                    )
                }
                Text(" Больше", color = YandexColors.TextMuted, fontSize = 10.sp)
            }
        }
    }
}

@Composable
private fun CalendarNavArrow(
    symbol: String,
    enabled: Boolean,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .size(32.dp)
            .clip(CircleShape)
            .background(if (enabled) YandexColors.SurfaceElevated else Color.Transparent)
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = symbol,
            color = if (enabled) Color.White else YandexColors.TextMuted.copy(alpha = 0.35f),
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold
        )
    }
}

@Composable
private fun WeekHeatmapMatrix(
    weekCells: List<WeekDayHeatmapCell>,
    onOpenDate: (String) -> Unit
) {
    if (weekCells.isEmpty()) return
    var selectedIdx by remember(weekCells) {
        val best = weekCells.indices.maxByOrNull { weekCells[it].totalMinutes } ?: 0
        mutableIntStateOf(best)
    }

    val maxBucket = weekCells.maxOf {
        maxOf(it.morningMinutes, it.dayMinutes, it.eveningMinutes, it.nightMinutes)
    }.coerceAtLeast(1)

    val rowLabels = listOf("Утро", "День", "Вечер", "Ночь")

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Spacer(modifier = Modifier.width(44.dp))
            weekCells.forEachIndexed { idx, cell ->
                val isSelected = selectedIdx == idx
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { selectedIdx = idx }
                        .padding(vertical = 2.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = cell.weekdayShort,
                        color = if (isSelected) YandexColors.Yellow else YandexColors.TextSecondary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = cell.dayOfMonth.toString(),
                        color = if (isSelected) Color.White else YandexColors.TextMuted,
                        fontSize = 10.sp
                    )
                }
            }
        }

        rowLabels.forEachIndexed { rowIdx, label ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = label,
                    color = YandexColors.TextMuted,
                    fontSize = 10.sp,
                    modifier = Modifier.width(44.dp)
                )
                weekCells.forEachIndexed { colIdx, cell ->
                    val mins = when (rowIdx) {
                        0 -> cell.morningMinutes
                        1 -> cell.dayMinutes
                        2 -> cell.eveningMinutes
                        else -> cell.nightMinutes
                    }
                    val isSelectedCol = selectedIdx == colIdx
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(26.dp)
                            .clip(RoundedCornerShape(7.dp))
                            .background(heatTileColor(mins, maxBucket))
                            .then(
                                if (isSelectedCol) Modifier.border(1.dp, Color.White.copy(alpha = 0.5f), RoundedCornerShape(7.dp))
                                else Modifier
                            )
                            .clickable { selectedIdx = colIdx },
                        contentAlignment = Alignment.Center
                    ) {
                        if (mins > 0) {
                            val ratio = mins.toFloat() / maxBucket.toFloat()
                            Text(
                                text = "$mins",
                                color = if (ratio >= 0.5f) Color.Black else Color.White,
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }

        val picked = weekCells.getOrNull(selectedIdx)
        if (picked != null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(YandexColors.SurfaceElevated)
                    .then(
                        if (picked.plays > 0) Modifier.clickable { onOpenDate(picked.dateIso) }
                        else Modifier
                    )
                    .padding(horizontal = 12.dp, vertical = 9.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "${picked.weekdayShort}, ${formatIsoRuShort(picked.dateIso)}",
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.sp
                )
                Text(
                    text = if (picked.plays > 0) {
                        "${picked.totalMinutes} мин · ${picked.plays} треков ›"
                    } else {
                        "Нет прослушиваний"
                    },
                    color = if (picked.plays > 0) YandexColors.Yellow else YandexColors.TextMuted,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 12.sp
                )
            }
        }
    }
}

@Composable
private fun MonthHeatmapCalendar(
    monthCells: List<DayActivityCell>,
    onOpenDate: (String) -> Unit
) {
    if (monthCells.isEmpty()) return
    val maxMins = (monthCells.maxOfOrNull { it.minutes } ?: 0).coerceAtLeast(1)
    val weekdayHeaders = listOf("Пн", "Вт", "Ср", "Чт", "Пт", "Сб", "Вс")

    var selectedCell by remember(monthCells) {
        mutableStateOf(monthCells.maxByOrNull { it.minutes })
    }

    val firstWeekday = monthCells.firstOrNull()?.weekdayMon1To7 ?: 1
    val paddedCells: List<DayActivityCell?> = List(firstWeekday - 1) { null } + monthCells
    val rows = paddedCells.chunked(7)

    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            weekdayHeaders.forEach { label ->
                Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.Center) {
                    Text(label, color = YandexColors.TextMuted, fontSize = 10.sp)
                }
            }
        }

        rows.forEach { week ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                for (col in 0 until 7) {
                    val cell = week.getOrNull(col)
                    if (cell == null) {
                        Spacer(modifier = Modifier.weight(1f).aspectRatio(1.15f))
                    } else {
                        val ratio = cell.minutes.toFloat() / maxMins.toFloat()
                        val isSelected = selectedCell?.dateIso == cell.dateIso
                        val textColor = if (ratio >= 0.50f && cell.minutes > 0) {
                            YandexColors.OnYellow
                        } else {
                            YandexColors.TextSecondary
                        }
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .aspectRatio(1.15f)
                                .clip(RoundedCornerShape(7.dp))
                                .background(heatTileColor(cell.minutes, maxMins))
                                .then(
                                    if (isSelected) Modifier.border(1.3.dp, Color.White, RoundedCornerShape(7.dp))
                                    else Modifier
                                )
                                .clickable { selectedCell = cell },
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = cell.dayOfMonth.toString(),
                                color = textColor,
                                fontSize = 10.sp,
                                fontWeight = if (cell.minutes > 0) FontWeight.Bold else FontWeight.Normal
                            )
                        }
                    }
                }
            }
        }

        selectedCell?.let { picked ->
            Spacer(modifier = Modifier.height(4.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(YandexColors.SurfaceElevated)
                    .then(
                        if (picked.plays > 0) Modifier.clickable { onOpenDate(picked.dateIso) }
                        else Modifier
                    )
                    .padding(horizontal = 12.dp, vertical = 9.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = formatIsoRuShort(picked.dateIso),
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.sp
                )
                Text(
                    text = if (picked.plays > 0) {
                        "${picked.minutes} мин · ${picked.plays} треков ›"
                    } else {
                        "Нет прослушиваний"
                    },
                    color = if (picked.plays > 0) YandexColors.Yellow else YandexColors.TextMuted,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 12.sp
                )
            }
        }
    }
}

@Composable
private fun YearHeatmapMatrix(
    yearCells: List<DayActivityCell>,
    monthlyMinutes: List<Int>,
    onOpenDate: (String) -> Unit
) {
    if (yearCells.isEmpty()) return
    val maxMins = (yearCells.maxOfOrNull { it.minutes } ?: 0).coerceAtLeast(1)
    var selectedCell by remember(yearCells) {
        mutableStateOf(yearCells.maxByOrNull { it.minutes })
    }

    val firstWeekday = yearCells.firstOrNull()?.weekdayMon1To7 ?: 1
    val padded: List<DayActivityCell?> = List(firstWeekday - 1) { null } + yearCells
    val weeks = padded.chunked(7)

    val scrollState = rememberScrollState()
    LaunchedEffect(yearCells) {
        scrollState.scrollTo(scrollState.maxValue)
    }

    val cellSize = 11.dp
    val cellGap = 3.dp
    val weekdayLabels = listOf("Пн", "", "Ср", "", "Пт", "", "Вс")

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Bottom
        ) {
            Column(
                modifier = Modifier
                    .padding(end = 6.dp, top = 16.dp),
                verticalArrangement = Arrangement.spacedBy(cellGap)
            ) {
                weekdayLabels.forEach { wLabel ->
                    Box(
                        modifier = Modifier.height(cellSize),
                        contentAlignment = Alignment.CenterStart
                    ) {
                        Text(
                            text = wLabel,
                            color = YandexColors.TextMuted,
                            fontSize = 9.sp,
                            lineHeight = 10.sp
                        )
                    }
                }
            }

            Row(
                modifier = Modifier
                    .weight(1f)
                    .horizontalScroll(scrollState),
                horizontalArrangement = Arrangement.spacedBy(cellGap)
            ) {
                var lastShownMonth = -1
                weeks.forEach { week ->
                    val firstReal = week.firstOrNull { it != null }
                    val monthTag = if (firstReal != null) {
                        val m = try {
                            LocalDate.parse(firstReal.dateIso).monthValue
                        } catch (_: Throwable) {
                            -1
                        }
                        if (m in 1..12 && m != lastShownMonth) {
                            lastShownMonth = m
                            russianMonthsShortCap[m - 1]
                        } else {
                            ""
                        }
                    } else {
                        ""
                    }

                    Column(
                        verticalArrangement = Arrangement.spacedBy(cellGap),
                        horizontalAlignment = Alignment.Start
                    ) {
                        Box(
                            modifier = Modifier.height(14.dp),
                            contentAlignment = Alignment.CenterStart
                        ) {
                            if (monthTag.isNotEmpty()) {
                                Text(
                                    text = monthTag,
                                    color = YandexColors.TextSecondary,
                                    fontSize = 9.sp,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }

                        for (row in 0 until 7) {
                            val cell = week.getOrNull(row)
                            if (cell == null) {
                                Spacer(modifier = Modifier.size(cellSize))
                            } else {
                                val isSelected = selectedCell?.dateIso == cell.dateIso
                                Box(
                                    modifier = Modifier
                                        .size(cellSize)
                                        .clip(RoundedCornerShape(3.dp))
                                        .background(heatTileColor(cell.minutes, maxMins))
                                        .then(
                                            if (isSelected) Modifier.border(1.dp, Color.White, RoundedCornerShape(3.dp))
                                            else Modifier
                                        )
                                        .clickable { selectedCell = cell }
                                )
                            }
                        }
                    }
                }
            }
        }

        if (monthlyMinutes.size == 12) {
            val maxM = (monthlyMinutes.maxOrNull() ?: 1).coerceAtLeast(1)
            val mLabels = listOf("Я", "Ф", "М", "А", "М", "И", "И", "А", "С", "О", "Н", "Д")
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(42.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.Bottom
            ) {
                monthlyMinutes.forEachIndexed { idx, mins ->
                    val ratio = (mins.toFloat() / maxM.toFloat()).coerceIn(0.10f, 1f)
                    Column(
                        modifier = Modifier.weight(1f),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Bottom
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height((24f * ratio).dp)
                                .clip(RoundedCornerShape(3.dp))
                                .background(
                                    if (mins == maxM && mins > 0) YandexColors.Yellow
                                    else if (mins > 0) YandexColors.Yellow.copy(alpha = 0.55f)
                                    else Color(0xFF1F1F23)
                                )
                        )
                        Spacer(modifier = Modifier.height(3.dp))
                        Text(
                            text = mLabels[idx],
                            color = YandexColors.TextMuted,
                            fontSize = 9.sp,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }
        }

        selectedCell?.let { picked ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(YandexColors.SurfaceElevated)
                    .then(
                        if (picked.plays > 0) Modifier.clickable { onOpenDate(picked.dateIso) }
                        else Modifier
                    )
                    .padding(horizontal = 12.dp, vertical = 9.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = formatIsoRuShort(picked.dateIso),
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.sp
                )
                Text(
                    text = if (picked.plays > 0) {
                        "${picked.minutes} мин · ${picked.plays} треков ›"
                    } else {
                        "Нет прослушиваний"
                    },
                    color = if (picked.plays > 0) YandexColors.Yellow else YandexColors.TextMuted,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 12.sp
                )
            }
        }
    }
}

@Composable
fun DayPartsStackedInfographic(
    dayParts: DayPartsBreakdown,
    modifier: Modifier = Modifier
) {
    val total = (dayParts.morningMinutes + dayParts.dayMinutes + dayParts.eveningMinutes + dayParts.nightMinutes)
        .coerceAtLeast(1)

    val segments = listOf(
        Triple("Утро", dayParts.morningMinutes, YandexColors.WaveEmerald),
        Triple("День", dayParts.dayMinutes, YandexColors.WaveCyan),
        Triple("Вечер", dayParts.eveningMinutes, YandexColors.Yellow),
        Triple("Ночь", dayParts.nightMinutes, YandexColors.WaveViolet)
    )

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(YandexColors.Surface)
            .padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = "Когда звучит музыка",
            style = MaterialTheme.typography.titleLarge,
            color = YandexColors.TextPrimary
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(12.dp)
                .clip(RoundedCornerShape(50))
                .background(Color(0xFF1F1F23)),
            horizontalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            segments.forEach { (_, mins, color) ->
                if (mins > 0) {
                    Box(
                        modifier = Modifier
                            .weight(mins.toFloat())
                            .fillMaxHeight()
                            .background(color)
                    )
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            segments.forEach { (label, mins, color) ->
                val pct = ((mins * 100.0) / total).roundToInt()
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(14.dp))
                        .background(YandexColors.SurfaceElevated)
                        .padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(color)
                        )
                        Spacer(modifier = Modifier.width(5.dp))
                        Text(label, color = YandexColors.TextSecondary, fontSize = 11.sp)
                    }
                    Text(
                        text = "$pct%",
                        color = YandexColors.TextPrimary,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 16.sp
                    )
                    Text(
                        text = "$mins мин",
                        color = YandexColors.TextMuted,
                        fontSize = 10.sp
                    )
                }
            }
        }
    }
}

@Composable
fun TasteBalanceGauge(
    top3SharePercent: Int,
    newArtistsCount: Int,
    uniqueArtists: Int,
    avgCompletionPercent: Int,
    onOpenArtistsChart: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(YandexColors.Surface)
            .padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text(
            text = "Глубина и профиль вкуса",
            style = MaterialTheme.typography.titleLarge,
            color = YandexColors.TextPrimary
        )

        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("Доля Топ-3 артистов", color = YandexColors.TextSecondary, fontSize = 12.sp)
                Text("$top3SharePercent%", color = YandexColors.Yellow, fontWeight = FontWeight.Bold, fontSize = 13.sp)
            }
            CrispProgressBar(
                progress = (top3SharePercent / 100f).coerceIn(0.03f, 1f),
                color = YandexColors.Yellow,
                trackColor = Color.White.copy(alpha = 0.08f),
                height = 7.dp
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("Широкий кругозор", color = YandexColors.TextMuted, fontSize = 10.sp)
                Text("Фокус на любимых", color = YandexColors.TextMuted, fontSize = 10.sp)
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("Дослушиваемость треков", color = YandexColors.TextSecondary, fontSize = 12.sp)
                Text("$avgCompletionPercent%", color = YandexColors.WaveEmerald, fontWeight = FontWeight.Bold, fontSize = 13.sp)
            }
            CrispProgressBar(
                progress = (avgCompletionPercent / 100f).coerceIn(0.03f, 1f),
                color = YandexColors.WaveEmerald,
                trackColor = Color.White.copy(alpha = 0.08f),
                height = 7.dp
            )
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(YandexColors.SurfaceElevated)
                .clickable(onClick = onOpenArtistsChart)
                .padding(12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Новых артистов за период",
                color = YandexColors.TextSecondary,
                fontSize = 13.sp
            )
            Text(
                text = "+$newArtistsCount из $uniqueArtists ›",
                color = YandexColors.WaveCyan,
                fontWeight = FontWeight.ExtraBold,
                fontSize = 14.sp
            )
        }
    }
}

@Composable
fun HourlyActivityCard(
    hourlyMinutes: List<Int>,
    dayParts: DayPartsBreakdown,
    peakLabel: String,
    modifier: Modifier = Modifier,
    title: String = "Часы активности"
) {
    val maxVal = (hourlyMinutes.maxOrNull() ?: 0)
    val safeMax = maxVal.coerceAtLeast(1)
    val defaultPeakHour = remember(hourlyMinutes) {
        if (maxVal > 0) hourlyMinutes.indices.maxByOrNull { hourlyMinutes[it] } ?: -1 else -1
    }
    var selectedHour by remember(hourlyMinutes) { mutableIntStateOf(defaultPeakHour) }

    val dayPartItems = listOf(
        Triple("Ночь", dayParts.nightMinutes, YandexColors.WaveViolet),
        Triple("Утро", dayParts.morningMinutes, YandexColors.WaveEmerald),
        Triple("День", dayParts.dayMinutes, YandexColors.WaveCyan),
        Triple("Вечер", dayParts.eveningMinutes, YandexColors.Yellow)
    )

    Column(
        modifier = modifier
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
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleLarge,
                    color = YandexColors.TextPrimary
                )
                Text(
                    text = "Нажми на столбец, чтобы увидеть точный час",
                    color = YandexColors.TextSecondary,
                    fontSize = 11.sp
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(YandexColors.YellowSoft)
                    .padding(horizontal = 10.dp, vertical = 4.dp)
            ) {
                Text(
                    text = peakLabel.substringBefore(" ("),
                    color = YandexColors.Yellow,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        // 4 crisp time-of-day tiles
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            dayPartItems.forEach { (label, mins, color) ->
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .background(YandexColors.SurfaceElevated)
                        .padding(horizontal = 8.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(color)
                        )
                        Text(
                            text = label,
                            color = YandexColors.TextSecondary,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1
                        )
                    }
                    Text(
                        text = "$mins мин",
                        color = YandexColors.TextPrimary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 1
                    )
                }
            }
        }

        if (selectedHour in 0..23 && maxVal > 0) {
            val mins = hourlyMinutes.getOrElse(selectedHour) { 0 }
            val nextH = (selectedHour + 1) % 24
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(YandexColors.SurfaceElevated)
                    .padding(horizontal = 12.dp, vertical = 7.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "%02d:00 – %02d:00".format(selectedHour, nextH),
                    color = YandexColors.TextPrimary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "$mins мин прослушивания",
                    color = YandexColors.Yellow,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        // Interactive 24-hour vertical histogram (00..23)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(94.dp),
            horizontalArrangement = Arrangement.spacedBy(3.dp),
            verticalAlignment = Alignment.Bottom
        ) {
            (0 until 24).forEach { hour ->
                val mins = hourlyMinutes.getOrElse(hour) { 0 }
                val ratio = if (maxVal > 0) (mins.toFloat() / safeMax.toFloat()).coerceIn(0.06f, 1f) else 0.06f
                val isSelected = selectedHour == hour
                val baseColor = when (hour) {
                    in 6..11 -> YandexColors.WaveEmerald
                    in 12..17 -> YandexColors.WaveCyan
                    in 18..22 -> YandexColors.Yellow
                    else -> YandexColors.WaveViolet
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clickable { selectedHour = hour },
                    contentAlignment = Alignment.BottomCenter
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height((84f * ratio).dp)
                            .clip(RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp))
                            .background(
                                when {
                                    mins == 0 -> Color.White.copy(alpha = if (isSelected) 0.22f else 0.07f)
                                    isSelected -> baseColor
                                    else -> baseColor.copy(alpha = 0.72f)
                                }
                            )
                            .then(
                                if (isSelected) Modifier.border(
                                    1.dp,
                                    Color.White.copy(alpha = 0.85f),
                                    RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp)
                                ) else Modifier
                            )
                    )
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            listOf("00:00", "06:00", "12:00", "18:00", "23:00").forEach { lbl ->
                Text(text = lbl, color = YandexColors.TextMuted, fontSize = 11.sp)
            }
        }
    }
}

@Composable
fun ReleaseErasCard(
    decadeStats: List<DecadeStat>,
    releaseYearStats: List<ReleaseYearStat>,
    averageYear: Int?,
    oldestTrackLabel: String?,
    newestTrackLabel: String?,
    oldestTrack: TrackStat? = null,
    newestTrack: TrackStat? = null,
    onOpenTrack: (String, String) -> Unit = { _, _ -> },
    modifier: Modifier = Modifier
) {
    val maxYearMinutes = remember(releaseYearStats) {
        (releaseYearStats.maxOfOrNull { it.listenedMinutes } ?: 1).coerceAtLeast(1)
    }
    var selectedYear by remember(releaseYearStats) {
        mutableIntStateOf(
            releaseYearStats.maxByOrNull { it.listenedMinutes }?.year
                ?: releaseYearStats.lastOrNull()?.year
                ?: -1
        )
    }
    val timelineScroll = rememberScrollState()
    LaunchedEffect(releaseYearStats) {
        if (timelineScroll.maxValue > 0) {
            timelineScroll.scrollTo(timelineScroll.maxValue)
        }
    }

    Column(
        modifier = modifier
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
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Годы выпуска песен",
                    style = MaterialTheme.typography.titleLarge,
                    color = YandexColors.TextPrimary
                )
                Text(
                    text = "Из каких эпох твоя музыка",
                    color = YandexColors.TextSecondary,
                    fontSize = 12.sp
                )
            }
            if (averageYear != null) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(YandexColors.YellowSoft)
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = "Ср. год: $averageYear",
                        color = YandexColors.Yellow,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        if (releaseYearStats.isEmpty()) {
            Text(
                text = "Подтягиваем даты релиза треков из музыкальных каталогов — данные появятся автоматически.",
                color = YandexColors.TextSecondary,
                fontSize = 13.sp
            )
            return@Column
        }

        // Decades breakdown bars
        if (decadeStats.isNotEmpty()) {
            val decadeColors = listOf(
                YandexColors.Yellow,
                YandexColors.WavePink,
                YandexColors.WaveCyan,
                YandexColors.WaveViolet,
                YandexColors.WaveEmerald
            )
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                decadeStats.forEachIndexed { idx, dec ->
                    val c = decadeColors[idx % decadeColors.size]
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "${dec.label} · ${dec.uniqueTracks} тр.",
                                color = YandexColors.TextPrimary,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = "${dec.listenedMinutes} мин · ${dec.sharePercent}%",
                                color = c,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        CrispProgressBar(
                            progress = (dec.sharePercent / 100f).coerceIn(0.05f, 1f),
                            color = c,
                            trackColor = Color.White.copy(alpha = 0.08f),
                            height = 6.dp
                        )
                    }
                }
            }
        }

        // Interactive release-year hit card (clickable -> TrackDetailScreen!)
        val inspectedYearStat = releaseYearStats.firstOrNull { it.year == selectedYear }
        if (inspectedYearStat != null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(YandexColors.SurfaceElevated)
                    .clickable {
                        onOpenTrack(inspectedYearStat.topArtistName, inspectedYearStat.topTrackTitle)
                    }
                    .padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                ArtworkImage(
                    imageUrl = inspectedYearStat.topTrackCoverUrl,
                    fallbackTitle = inspectedYearStat.topArtistName,
                    cornerRadius = 8.dp,
                    expandable = true,
                    expandTitle = inspectedYearStat.topTrackTitle,
                    expandSubtitle = inspectedYearStat.topArtistName,
                    modifier = Modifier.size(42.dp)
                )
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "${inspectedYearStat.year} год",
                            color = YandexColors.Yellow,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 13.sp
                        )
                        Text(
                            text = "${inspectedYearStat.uniqueTracks} тр. · ${inspectedYearStat.listenedMinutes} мин",
                            color = YandexColors.TextSecondary,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 11.sp
                        )
                    }
                    Text(
                        text = "${inspectedYearStat.topArtistName} — ${inspectedYearStat.topTrackTitle}",
                        color = YandexColors.TextPrimary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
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

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(timelineScroll),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.Bottom
        ) {
            releaseYearStats.forEach { stat ->
                val isSelected = stat.year == selectedYear
                val ratio = (stat.listenedMinutes.toFloat() / maxYearMinutes.toFloat()).coerceIn(0.12f, 1f)
                Column(
                    modifier = Modifier
                        .width(44.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { selectedYear = stat.year }
                        .padding(vertical = 2.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Bottom
                ) {
                    if (isSelected) {
                        Text(
                            text = "${stat.listenedMinutes}м",
                            color = YandexColors.Yellow,
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1
                        )
                    } else {
                        Spacer(modifier = Modifier.height(12.dp))
                    }
                    Box(
                        modifier = Modifier
                            .height(66.dp)
                            .fillMaxWidth(),
                        contentAlignment = Alignment.BottomCenter
                    ) {
                        Box(
                            modifier = Modifier
                                .width(22.dp)
                                .height((62f * ratio).dp)
                                .clip(RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp))
                                .background(
                                    if (isSelected) YandexColors.Yellow else YandexColors.WavePink.copy(alpha = 0.72f)
                                )
                        )
                    }
                    Spacer(modifier = Modifier.height(5.dp))
                    Text(
                        text = "'%02d".format(stat.year % 100),
                        color = if (isSelected) YandexColors.Yellow else YandexColors.TextSecondary,
                        fontSize = 11.sp,
                        fontWeight = if (isSelected) FontWeight.ExtraBold else FontWeight.Medium
                    )
                }
            }
        }

        if (oldestTrack != null || newestTrack != null || oldestTrackLabel != null || newestTrackLabel != null) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(YandexColors.SurfaceElevated)
                    .padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (oldestTrack != null) {
                    EraEndpointTrackRow(
                        badge = "Самый старый · ${oldestTrack.releaseYear}",
                        track = oldestTrack,
                        onClick = { onOpenTrack(oldestTrack.artistName, oldestTrack.title) }
                    )
                } else if (oldestTrackLabel != null) {
                    Text(
                        text = "Самый старый: $oldestTrackLabel",
                        color = YandexColors.TextSecondary,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (newestTrack != null) {
                    EraEndpointTrackRow(
                        badge = "Самый свежий · ${newestTrack.releaseYear}",
                        track = newestTrack,
                        onClick = { onOpenTrack(newestTrack.artistName, newestTrack.title) }
                    )
                } else if (newestTrackLabel != null) {
                    Text(
                        text = "Самый свежий: $newestTrackLabel",
                        color = YandexColors.TextPrimary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun EraEndpointTrackRow(
    badge: String,
    track: TrackStat,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        ArtworkImage(
            imageUrl = track.coverUrl ?: track.artistImageUrl,
            fallbackTitle = track.artistName,
            cornerRadius = 8.dp,
            expandable = true,
            expandTitle = track.title,
            expandSubtitle = track.artistName,
            modifier = Modifier.size(38.dp)
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = badge,
                color = YandexColors.Yellow,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = "${track.artistName} — ${track.title}",
                color = YandexColors.TextPrimary,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Text(
            text = "›",
            color = YandexColors.TextMuted,
            fontSize = 17.sp,
            fontWeight = FontWeight.Bold
        )
    }
}
