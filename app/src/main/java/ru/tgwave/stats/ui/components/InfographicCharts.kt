package ru.tgwave.stats.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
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
import androidx.compose.material3.LocalTextStyle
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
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
            .clip(RoundedCornerShape(24.dp))
            .background(Color(0xFF13131A))
            .border(
                width = 0.9.dp,
                brush = Brush.horizontalGradient(
                    listOf(YandexColors.Yellow.copy(alpha = 0.34f), YandexColors.WaveEmerald.copy(alpha = 0.34f))
                ),
                shape = RoundedCornerShape(24.dp)
            )
            .padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text(
            text = "Глубина и профиль вкуса",
            style = MaterialTheme.typography.titleLarge,
            color = YandexColors.TextPrimary
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            AnalogVuDialCard(
                title = "Фокус Топ-3",
                percent = top3SharePercent,
                accentColor = YandexColors.Yellow,
                leftLabel = "Широкий",
                rightLabel = "Фокус",
                modifier = Modifier.weight(1f)
            )
            AnalogVuDialCard(
                title = "Дослушивание",
                percent = avgCompletionPercent,
                accentColor = YandexColors.WaveEmerald,
                leftLabel = "Скипы",
                rightLabel = "Целиком",
                modifier = Modifier.weight(1f)
            )
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(Color(0xFF1A1A23))
                .border(0.7.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(14.dp))
                .clickable(onClick = onOpenArtistsChart)
                .padding(horizontal = 13.dp, vertical = 12.dp),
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
                fontSize = 13.sp,
                style = LocalTextStyle.current.copy(fontFeatureSettings = "tnum")
            )
        }
    }
}

@Composable
private fun AnalogVuDialCard(
    title: String,
    percent: Int,
    accentColor: Color,
    leftLabel: String,
    rightLabel: String,
    modifier: Modifier = Modifier
) {
    val clamped = percent.coerceIn(0, 100)
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(18.dp))
            .background(Color(0xFF191922))
            .border(0.8.dp, accentColor.copy(alpha = 0.22f), RoundedCornerShape(18.dp))
            .padding(horizontal = 10.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text(
            text = title,
            color = YandexColors.TextSecondary,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(86.dp),
            contentAlignment = Alignment.BottomCenter
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val startDeg = 165f
                val totalSweep = 210f
                val diameter = minOf(size.width * 0.88f, size.height * 1.48f)
                val radius = diameter / 2f
                val cx = size.width / 2f
                val cy = size.height * 0.84f
                val topLeft = Offset(cx - radius, cy - radius)
                val arcSize = Size(diameter, diameter)

                // Subtle background dial track
                drawArc(
                    color = Color.White.copy(alpha = 0.08f),
                    startAngle = startDeg,
                    sweepAngle = totalSweep,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = 7.dp.toPx(), cap = StrokeCap.Round)
                )
                // Active glowing arc
                val activeSweep = totalSweep * (clamped / 100f)
                if (activeSweep > 1f) {
                    drawArc(
                        color = accentColor.copy(alpha = 0.24f),
                        startAngle = startDeg,
                        sweepAngle = activeSweep,
                        useCenter = false,
                        topLeft = topLeft,
                        size = arcSize,
                        style = Stroke(width = 12.dp.toPx(), cap = StrokeCap.Round)
                    )
                    drawArc(
                        color = accentColor,
                        startAngle = startDeg,
                        sweepAngle = activeSweep,
                        useCenter = false,
                        topLeft = topLeft,
                        size = arcSize,
                        style = Stroke(width = 7.dp.toPx(), cap = StrokeCap.Round)
                    )
                }

                // Scale tick marks around outer dial
                val tickCount = 10
                for (i in 0..tickCount) {
                    val deg = startDeg + (totalSweep * i / tickCount)
                    val rad = (deg * PI / 180.0).toFloat()
                    val major = i % 5 == 0
                    val innerR = radius - (if (major) 14.dp.toPx() else 11.dp.toPx())
                    val outerR = radius - 8.dp.toPx()
                    drawLine(
                        color = if (i * 10 <= clamped) accentColor.copy(alpha = 0.72f) else Color.White.copy(alpha = 0.16f),
                        start = Offset(cx + cos(rad) * innerR, cy + sin(rad) * innerR),
                        end = Offset(cx + cos(rad) * outerR, cy + sin(rad) * outerR),
                        strokeWidth = if (major) 1.6.dp.toPx() else 1.dp.toPx(),
                        cap = StrokeCap.Round
                    )
                }

                // Needle pointer
                val needleDeg = startDeg + activeSweep
                val needleRad = (needleDeg * PI / 180.0).toFloat()
                val needleLen = radius * 0.72f
                drawLine(
                    color = Color.White.copy(alpha = 0.90f),
                    start = Offset(cx, cy),
                    end = Offset(cx + cos(needleRad) * needleLen, cy + sin(needleRad) * needleLen),
                    strokeWidth = 2.dp.toPx(),
                    cap = StrokeCap.Round
                )
                drawCircle(color = accentColor, radius = 4.5.dp.toPx(), center = Offset(cx, cy))
                drawCircle(color = Color(0xFF191922), radius = 2.dp.toPx(), center = Offset(cx, cy))
            }
            Text(
                text = "$clamped%",
                color = Color.White,
                fontSize = 18.sp,
                fontWeight = FontWeight.Black,
                style = LocalTextStyle.current.copy(fontFeatureSettings = "tnum"),
                modifier = Modifier.padding(bottom = 26.dp)
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(leftLabel, color = YandexColors.TextMuted, fontSize = 9.sp)
            Text(rightLabel, color = accentColor.copy(alpha = 0.85f), fontSize = 9.sp, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
fun SegmentedWeekdayVuCard(
    weekdayMinutes: List<Int>,
    title: String = "Дни недели",
    onOpenWeekday: ((Int) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val labels = listOf("Пн", "Вт", "Ср", "Чт", "Пт", "Сб", "Вс")
    val totalMins = weekdayMinutes.sum().coerceAtLeast(1)
    val maxVal = (weekdayMinutes.maxOrNull() ?: 1).coerceAtLeast(1)
    val peakIdx = remember(weekdayMinutes) {
        weekdayMinutes.indices.maxByOrNull { weekdayMinutes[it] } ?: 0
    }
    var selectedIdx by remember(weekdayMinutes) { mutableIntStateOf(peakIdx) }
    val weekdaySum = weekdayMinutes.take(5).sum()
    val weekendSum = weekdayMinutes.drop(5).sum()
    val weekdayPct = if (weekdayMinutes.sum() > 0) ((weekdaySum * 100.0) / totalMins).roundToInt() else 0
    val weekendPct = if (weekdayMinutes.sum() > 0) (100 - weekdayPct) else 0

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(Color(0xFF13131A))
            .border(0.9.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(24.dp))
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
                if (onOpenWeekday != null) {
                    Text(
                        text = "Нажми на день недели, чтобы посмотреть треки",
                        color = YandexColors.TextMuted,
                        fontSize = 11.sp
                    )
                }
            }
            if (weekdayMinutes.sum() > 0) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(YandexColors.WavePink.copy(alpha = 0.14f))
                        .border(0.7.dp, YandexColors.WavePink.copy(alpha = 0.35f), RoundedCornerShape(50))
                        .padding(horizontal = 9.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = "Будни $weekdayPct% · Вых $weekendPct%",
                        color = YandexColors.WavePink,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        style = LocalTextStyle.current.copy(fontFeatureSettings = "tnum")
                    )
                }
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
            weekdayMinutes.forEachIndexed { idx, mins ->
                val isSelected = idx == selectedIdx
                val isWeekend = idx >= 5
                val ratio = if (weekdayMinutes.sum() > 0) (mins.toFloat() / maxVal.toFloat()).coerceIn(0f, 1f) else 0f
                val pct = if (weekdayMinutes.sum() > 0) ((mins * 100.0) / totalMins).roundToInt() else 0

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (isSelected) Color(0xFF1F1F2B) else Color(0xFF181820))
                        .border(
                            0.8.dp,
                            if (isSelected) YandexColors.Yellow.copy(alpha = 0.48f) else Color.Transparent,
                            RoundedCornerShape(12.dp)
                        )
                        .clickable {
                            selectedIdx = idx
                            onOpenWeekday?.invoke(idx)
                        }
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(9.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .width(28.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(
                                when {
                                    isSelected -> YandexColors.Yellow
                                    isWeekend -> YandexColors.WavePink.copy(alpha = 0.20f)
                                    else -> Color.White.copy(alpha = 0.07f)
                                }
                            )
                            .padding(vertical = 3.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = labels.getOrElse(idx) { "" },
                            color = when {
                                isSelected -> Color.Black
                                isWeekend -> YandexColors.WavePink
                                else -> YandexColors.TextPrimary
                            },
                            fontSize = 11.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }

                    // 18-segment studio LED VU meter bar
                    Canvas(modifier = Modifier.weight(1f).height(11.dp)) {
                        val segCount = 18
                        val gap = 2.6.dp.toPx()
                        val sw = ((size.width - gap * (segCount - 1)) / segCount).coerceAtLeast(2f)
                        val litCount = if (mins > 0) (ratio * segCount).roundToInt().coerceIn(1, segCount) else 0
                        val r = CornerRadius(2.dp.toPx(), 2.dp.toPx())
                        for (s in 0 until segCount) {
                            val ledColor = when {
                                s >= litCount -> Color.White.copy(alpha = 0.06f)
                                s >= 14 -> YandexColors.Yellow
                                s >= 8 -> YandexColors.WavePink
                                else -> YandexColors.WaveCyan
                            }
                            drawRoundRect(
                                color = ledColor,
                                topLeft = Offset(s * (sw + gap), 0f),
                                size = Size(sw, size.height),
                                cornerRadius = r
                            )
                        }
                    }

                    Text(
                        text = "$mins м",
                        color = if (isSelected) YandexColors.Yellow else YandexColors.TextPrimary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        style = LocalTextStyle.current.copy(fontFeatureSettings = "tnum"),
                        textAlign = TextAlign.End,
                        modifier = Modifier.width(38.dp)
                    )
                    Text(
                        text = "$pct%",
                        color = YandexColors.TextMuted,
                        fontSize = 10.sp,
                        style = LocalTextStyle.current.copy(fontFeatureSettings = "tnum"),
                        textAlign = TextAlign.End,
                        modifier = Modifier.width(28.dp)
                    )
                    if (onOpenWeekday != null) {
                        Text(
                            text = "›",
                            color = if (isSelected) YandexColors.Yellow else YandexColors.TextMuted,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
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
        if (maxVal > 0) hourlyMinutes.indices.maxByOrNull { hourlyMinutes[it] } ?: 0 else 0
    }
    var selectedHour by remember(hourlyMinutes) { mutableIntStateOf(defaultPeakHour) }

    val dayPartItems = listOf(
        Triple("Ночь", dayParts.nightMinutes, YandexColors.WaveViolet),
        Triple("Утро", dayParts.morningMinutes, YandexColors.WaveEmerald),
        Triple("День", dayParts.dayMinutes, YandexColors.WaveCyan),
        Triple("Вечер", dayParts.eveningMinutes, YandexColors.Yellow)
    )
    val hourRanges = listOf(0..5, 6..11, 12..17, 18..23)

    fun colorForHour(hour: Int): Color = when (hour) {
        in 6..11 -> YandexColors.WaveEmerald
        in 12..17 -> YandexColors.WaveCyan
        in 18..23 -> YandexColors.Yellow
        else -> YandexColors.WaveViolet
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(Color(0xFF13131A))
            .border(0.9.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(24.dp))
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
                    text = "Проведи по волне суток или выбери время дня",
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

        // Selected hour live readout strip
        val selMins = hourlyMinutes.getOrElse(selectedHour) { 0 }
        val selColor = colorForHour(selectedHour)
        val selZoneName = when (selectedHour) {
            in 0..5 -> "Ночь"
            in 6..11 -> "Утро"
            in 12..17 -> "День"
            else -> "Вечер"
        }
        val nextHour = (selectedHour + 1) % 24
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(selColor.copy(alpha = 0.12f))
                .border(0.8.dp, selColor.copy(alpha = 0.36f), RoundedCornerShape(12.dp))
                .padding(horizontal = 12.dp, vertical = 7.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(selColor)
                )
                Text(
                    text = "%02d:00–%02d:00".format(selectedHour, nextHour),
                    color = Color.White,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Black,
                    style = LocalTextStyle.current.copy(fontFeatureSettings = "tnum")
                )
                Text(
                    text = selZoneName,
                    color = selColor,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold
                )
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (selectedHour == defaultPeakHour && maxVal > 0) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(YandexColors.Yellow)
                            .padding(horizontal = 6.dp, vertical = 1.dp)
                    ) {
                        Text(
                            text = "ПИК",
                            color = YandexColors.OnYellow,
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Black
                        )
                    }
                }
                Text(
                    text = "$selMins мин",
                    color = selColor,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.ExtraBold,
                    style = LocalTextStyle.current.copy(fontFeatureSettings = "tnum")
                )
            }
        }

        // Interactive 24-Hour Day/Night Horizon Wave (00:00 -> 23:00)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(Color(0xFF0D0D13))
                .border(0.8.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(18.dp))
                .padding(horizontal = 10.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(164.dp)
                    .pointerInput(hourlyMinutes) {
                        fun pickHour(x: Float) {
                            val pad = 8.dp.toPx()
                            val usable = (size.width - pad * 2f).coerceAtLeast(1f)
                            val frac = ((x - pad) / usable).coerceIn(0f, 1f)
                            selectedHour = (frac * 23f).roundToInt().coerceIn(0, 23)
                        }
                        detectTapGestures { offset -> pickHour(offset.x) }
                    }
                    .pointerInput(hourlyMinutes) {
                        detectHorizontalDragGestures { change, _ ->
                            val pad = 8.dp.toPx()
                            val usable = (size.width - pad * 2f).coerceAtLeast(1f)
                            val frac = ((change.position.x - pad) / usable).coerceIn(0f, 1f)
                            selectedHour = (frac * 23f).roundToInt().coerceIn(0, 23)
                        }
                    }
            ) {
                val w = size.width
                val h = size.height
                val padX = 8.dp.toPx()
                val usableW = (w - padX * 2f).coerceAtLeast(1f)
                val topPad = 28.dp.toPx()
                val bottomPad = 10.dp.toPx()
                val usableH = (h - topPad - bottomPad).coerceAtLeast(1f)

                val zoneColors = listOf(
                    YandexColors.WaveViolet,
                    YandexColors.WaveEmerald,
                    YandexColors.WaveCyan,
                    YandexColors.Yellow
                )
                val activeBand = (selectedHour / 6).coerceIn(0, 3)

                // 4 softly tinted vertical sky zones (Ночь / Утро / День / Вечер)
                val bandW = w / 4f
                for (b in 0..3) {
                    val bCol = zoneColors[b]
                    val isBandActive = b == activeBand
                    drawRect(
                        brush = Brush.verticalGradient(
                            colors = listOf(
                                bCol.copy(alpha = if (isBandActive) 0.16f else 0.06f),
                                bCol.copy(alpha = if (isBandActive) 0.05f else 0.015f),
                                Color.Transparent
                            ),
                            startY = 0f,
                            endY = h
                        ),
                        topLeft = Offset(b * bandW, 0f),
                        size = Size(bandW, h)
                    )
                    // Vertical dashed boundary line between sky zones
                    if (b > 0) {
                        drawLine(
                            color = Color.White.copy(alpha = 0.12f),
                            start = Offset(b * bandW, 0f),
                            end = Offset(b * bandW, h - bottomPad),
                            strokeWidth = 0.9.dp.toPx(),
                            pathEffect = PathEffect.dashPathEffect(floatArrayOf(5f, 6f), 0f)
                        )
                    }
                    // Celestial zone micro-glyphs centered at top of each band
                    val gx = b * bandW + bandW / 2f
                    val gy = 13.dp.toPx()
                    val gAlpha = if (isBandActive) 0.95f else 0.45f
                    when (b) {
                        0 -> { // Crescent Moon (Ночь)
                            drawCircle(color = bCol.copy(alpha = gAlpha), radius = 5.5.dp.toPx(), center = Offset(gx, gy))
                            drawCircle(color = Color(0xFF0D0D13), radius = 4.6.dp.toPx(), center = Offset(gx + 2.4.dp.toPx(), gy - 1.5.dp.toPx()))
                        }
                        1 -> { // Sunrise (Утро)
                            drawLine(color = bCol.copy(alpha = gAlpha * 0.7f), start = Offset(gx - 7.dp.toPx(), gy + 3.dp.toPx()), end = Offset(gx + 7.dp.toPx(), gy + 3.dp.toPx()), strokeWidth = 1.2.dp.toPx(), cap = StrokeCap.Round)
                            drawArc(color = bCol.copy(alpha = gAlpha), startAngle = 180f, sweepAngle = 180f, useCenter = true, topLeft = Offset(gx - 4.5.dp.toPx(), gy - 1.5.dp.toPx()), size = Size(9.dp.toPx(), 9.dp.toPx()))
                        }
                        2 -> { // Sun with rays (День)
                            drawCircle(color = bCol.copy(alpha = gAlpha), radius = 3.8.dp.toPx(), center = Offset(gx, gy))
                            for (r in 0 until 8) {
                                val ang = (r * 45.0 * PI / 180.0).toFloat()
                                drawLine(
                                    color = bCol.copy(alpha = gAlpha * 0.8f),
                                    start = Offset(gx + cos(ang) * 5.2.dp.toPx(), gy + sin(ang) * 5.2.dp.toPx()),
                                    end = Offset(gx + cos(ang) * 7.2.dp.toPx(), gy + sin(ang) * 7.2.dp.toPx()),
                                    strokeWidth = 1.dp.toPx(),
                                    cap = StrokeCap.Round
                                )
                            }
                        }
                        else -> { // Warm Sunset (Вечер)
                            drawLine(color = bCol.copy(alpha = gAlpha * 0.7f), start = Offset(gx - 7.dp.toPx(), gy + 3.dp.toPx()), end = Offset(gx + 7.dp.toPx(), gy + 3.dp.toPx()), strokeWidth = 1.2.dp.toPx(), cap = StrokeCap.Round)
                            drawArc(color = bCol.copy(alpha = gAlpha), startAngle = 180f, sweepAngle = 180f, useCenter = false, topLeft = Offset(gx - 4.8.dp.toPx(), gy - 1.8.dp.toPx()), size = Size(9.6.dp.toPx(), 9.6.dp.toPx()), style = Stroke(width = 1.6.dp.toPx(), cap = StrokeCap.Round))
                        }
                    }
                }

                // Subtle horizontal reference lines
                for (step in 0..2) {
                    val ly = topPad + (usableH / 2f) * step
                    drawLine(
                        color = Color.White.copy(alpha = if (step == 2) 0.14f else 0.055f),
                        start = Offset(padX, ly),
                        end = Offset(w - padX, ly),
                        strokeWidth = 0.8.dp.toPx()
                    )
                }

                // 24-hour smooth horizon curve coordinates
                val coords = (0 until 24).map { hr ->
                    val mins = hourlyMinutes.getOrElse(hr) { 0 }
                    val ratio = if (maxVal > 0) (mins.toFloat() / safeMax.toFloat()).coerceIn(0f, 1f) else 0f
                    val x = padX + (hr / 23f) * usableW
                    val y = topPad + usableH * (1f - ratio)
                    Offset(x, y)
                }

                val strokePath = Path().apply {
                    moveTo(coords.first().x, coords.first().y)
                    for (i in 0 until 23) {
                        val p0 = coords[i]
                        val p1 = coords[i + 1]
                        val cx = (p0.x + p1.x) / 2f
                        cubicTo(cx, p0.y, cx, p1.y, p1.x, p1.y)
                    }
                }
                val fillPath = Path().apply {
                    addPath(strokePath)
                    lineTo(coords.last().x, h - bottomPad)
                    lineTo(coords.first().x, h - bottomPad)
                    close()
                }
                val horizonStops = listOf(
                    YandexColors.WaveViolet,
                    YandexColors.WaveEmerald,
                    YandexColors.WaveCyan,
                    YandexColors.Yellow
                )
                drawPath(
                    path = fillPath,
                    brush = Brush.horizontalGradient(
                        colors = horizonStops.map { it.copy(alpha = 0.28f) },
                        startX = padX,
                        endX = w - padX
                    )
                )
                drawPath(
                    path = fillPath,
                    brush = Brush.verticalGradient(
                        colors = listOf(Color.Transparent, Color(0xCC0D0D13)),
                        startY = topPad,
                        endY = h - bottomPad
                    )
                )
                drawPath(
                    path = strokePath,
                    brush = Brush.horizontalGradient(
                        colors = horizonStops,
                        startX = padX,
                        endX = w - padX
                    ),
                    style = Stroke(width = 2.8.dp.toPx(), cap = StrokeCap.Round)
                )

                // Subtle active hour dots
                for (hr in 0 until 24) {
                    val mins = hourlyMinutes.getOrElse(hr) { 0 }
                    if (mins > 0 && hr != selectedHour) {
                        drawCircle(
                            color = colorForHour(hr).copy(alpha = 0.65f),
                            radius = 2.dp.toPx(),
                            center = coords[hr]
                        )
                    }
                }

                // Vertical laser guide + 3-ring celestial orb cursor at selectedHour
                val selPt = coords[selectedHour.coerceIn(0, 23)]
                val selCol = colorForHour(selectedHour)
                drawLine(
                    color = selCol.copy(alpha = 0.45f),
                    start = Offset(selPt.x, topPad - 4.dp.toPx()),
                    end = Offset(selPt.x, h - bottomPad),
                    strokeWidth = 1.4.dp.toPx()
                )
                drawCircle(color = selCol.copy(alpha = 0.20f), radius = 13.dp.toPx(), center = selPt)
                drawCircle(color = selCol.copy(alpha = 0.48f), radius = 7.5.dp.toPx(), center = selPt)
                drawCircle(color = Color.White, radius = 4.dp.toPx(), center = selPt)
            }

            // Crisp 24h timeline labels
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                listOf("00:00", "06:00", "12:00", "18:00", "23:00").forEachIndexed { idx, lbl ->
                    val isZoneHot = idx == (selectedHour / 6).coerceIn(0, 3) || (idx == 4 && selectedHour >= 18)
                    Text(
                        text = lbl,
                        color = if (isZoneHot) Color.White.copy(alpha = 0.85f) else YandexColors.TextMuted,
                        fontSize = 10.sp,
                        fontWeight = if (isZoneHot) FontWeight.Bold else FontWeight.Medium,
                        style = LocalTextStyle.current.copy(fontFeatureSettings = "tnum")
                    )
                }
            }
        }

        // 4 clickable time-of-day quadrant tiles
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            dayPartItems.forEachIndexed { idx, (label, mins, color) ->
                val range = hourRanges[idx]
                val isActive = selectedHour in range
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (isActive) color.copy(alpha = 0.16f) else YandexColors.SurfaceElevated)
                        .border(
                            0.8.dp,
                            if (isActive) color.copy(alpha = 0.55f) else Color.Transparent,
                            RoundedCornerShape(12.dp)
                        )
                        .clickable {
                            val bestInRange = range.maxByOrNull { hourlyMinutes.getOrElse(it) { 0 } } ?: range.first
                            selectedHour = bestInRange
                        }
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
                            color = if (isActive) Color.White else YandexColors.TextSecondary,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1
                        )
                    }
                    Text(
                        text = "$mins мин",
                        color = if (isActive) color else YandexColors.TextPrimary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.ExtraBold,
                        style = LocalTextStyle.current.copy(fontFeatureSettings = "tnum"),
                        maxLines = 1
                    )
                }
            }
        }
    }
}

fun eraColorForYear(year: Int): Color = when {
    year < 1990 -> Color(0xFFFF9F1C)
    year < 2000 -> Color(0xFFFF4D6D)
    year < 2010 -> Color(0xFF00D2FF)
    year < 2020 -> Color(0xFF8B6BFF)
    else -> YandexColors.Yellow
}

private fun decadeKeyForYear(year: Int): Int = if (year < 1990) 1980 else (year / 10) * 10

@OptIn(ExperimentalLayoutApi::class)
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
    var selectedDecade by remember { mutableStateOf<Int?>(null) }
    val visibleYears = remember(releaseYearStats, selectedDecade) {
        val base = if (selectedDecade == null) {
            releaseYearStats
        } else {
            releaseYearStats.filter { decadeKeyForYear(it.year) == selectedDecade }
        }
        base.sortedBy { it.year }
    }
    var selectedYear by remember(visibleYears) {
        mutableIntStateOf(
            visibleYears.maxByOrNull { it.listenedMinutes }?.year
                ?: visibleYears.lastOrNull()?.year
                ?: -1
        )
    }
    val timelineScroll = rememberScrollState()
    LaunchedEffect(visibleYears) {
        if (timelineScroll.maxValue > 0) {
            timelineScroll.scrollTo(timelineScroll.maxValue)
        }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(YandexColors.Surface)
            .padding(vertical = 18.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Editorial Era Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = averageYear?.toString() ?: "Эпохи",
                    color = YandexColors.TextPrimary,
                    fontSize = if (averageYear != null) 38.sp else 26.sp,
                    lineHeight = if (averageYear != null) 40.sp else 30.sp,
                    fontWeight = FontWeight.Black
                )
                Text(
                    text = if (averageYear != null) "Средний год твоей музыки" else "Лента времени по годам релиза",
                    color = YandexColors.TextSecondary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium
                )
            }
            if (releaseYearStats.size >= 2) {
                val minY = releaseYearStats.minOf { it.year }
                val maxY = releaseYearStats.maxOf { it.year }
                Column(
                    horizontalAlignment = Alignment.End,
                    modifier = Modifier
                        .clip(RoundedCornerShape(14.dp))
                        .background(YandexColors.SurfaceElevated)
                        .padding(horizontal = 12.dp, vertical = 7.dp)
                ) {
                    Text(
                        text = "$minY — $maxY",
                        color = YandexColors.TextPrimary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                    Text(
                        text = "разброс ${maxY - minY} л.",
                        color = YandexColors.Yellow,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        if (releaseYearStats.isEmpty()) {
            Text(
                text = "Подтягиваем даты релиза треков из каталогов — лента времени появится автоматически.",
                color = YandexColors.TextSecondary,
                fontSize = 13.sp,
                modifier = Modifier.padding(horizontal = 18.dp)
            )
            return@Column
        }

        // Single Segmented Decade Ribbon + tappable filter chips
        if (decadeStats.isNotEmpty()) {
            val orderedDecades = remember(decadeStats) { decadeStats.sortedBy { it.decadeStart } }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(10.dp)
                        .clip(RoundedCornerShape(50))
                        .background(Color.White.copy(alpha = 0.06f)),
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    orderedDecades.forEach { dec ->
                        val active = selectedDecade == null || selectedDecade == dec.decadeStart
                        val segColor = eraColorForYear(dec.decadeStart)
                        Box(
                            modifier = Modifier
                                .weight(dec.sharePercent.coerceAtLeast(4).toFloat())
                                .fillMaxHeight()
                                .background(segColor.copy(alpha = if (active) 1f else 0.25f))
                                .clickable {
                                    selectedDecade = if (selectedDecade == dec.decadeStart) null else dec.decadeStart
                                }
                        )
                    }
                }
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    orderedDecades.forEach { dec ->
                        val isSel = selectedDecade == dec.decadeStart
                        val c = eraColorForYear(dec.decadeStart)
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(if (isSel) c.copy(alpha = 0.24f) else YandexColors.SurfaceElevated)
                                .border(
                                    width = if (isSel) 1.dp else 0.dp,
                                    color = if (isSel) c else Color.Transparent,
                                    shape = RoundedCornerShape(50)
                                )
                                .clickable {
                                    selectedDecade = if (selectedDecade == dec.decadeStart) null else dec.decadeStart
                                }
                                .padding(horizontal = 10.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(c)
                            )
                            Text(
                                text = "${if (dec.decadeStart < 1990) "<90-е" else "${dec.decadeStart}-е"} · ${dec.sharePercent}%",
                                color = if (isSel) Color.White else YandexColors.TextSecondary,
                                fontSize = 11.sp,
                                fontWeight = if (isSel) FontWeight.ExtraBold else FontWeight.SemiBold
                            )
                        }
                    }
                }
            }
        }

        // HERO: Horizontal Historical Album Timeline («Лента времени»)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(timelineScroll)
                .padding(horizontal = 14.dp),
            verticalAlignment = Alignment.Top
        ) {
            visibleYears.forEachIndexed { idx, stat ->
                val prevYear = visibleYears.getOrNull(idx - 1)?.year
                val curDecade = decadeKeyForYear(stat.year)
                val showDecadeMilestone = prevYear != null && decadeKeyForYear(prevYear) != curDecade

                if (showDecadeMilestone) {
                    val mColor = eraColorForYear(curDecade)
                    Column(
                        modifier = Modifier.width(56.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Spacer(modifier = Modifier.height(34.dp))
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(mColor.copy(alpha = 0.20f))
                                .border(1.dp, mColor.copy(alpha = 0.7f), RoundedCornerShape(50))
                                .padding(horizontal = 6.dp, vertical = 3.dp)
                        ) {
                            Text(
                                text = if (curDecade < 1990) "<90-е" else "${curDecade}-е",
                                color = mColor,
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Black,
                                maxLines = 1
                            )
                        }
                        Spacer(modifier = Modifier.height(48.dp))
                        // Continuous axis rail through milestone
                        Canvas(modifier = Modifier.fillMaxWidth().height(18.dp)) {
                            val cy = size.height / 2f
                            drawLine(
                                color = Color.White.copy(alpha = 0.22f),
                                start = Offset(0f, cy),
                                end = Offset(size.width, cy),
                                strokeWidth = 2.dp.toPx()
                            )
                            drawLine(
                                color = mColor,
                                start = Offset(size.width / 2f, -20.dp.toPx()),
                                end = Offset(size.width / 2f, cy + 4.dp.toPx()),
                                strokeWidth = 1.5.dp.toPx()
                            )
                        }
                    }
                }

                val isSelected = stat.year == selectedYear
                val eraCol = eraColorForYear(stat.year)
                val isFirst = idx == 0 && !showDecadeMilestone
                val isLast = idx == visibleYears.lastIndex

                Column(
                    modifier = Modifier
                        .width(114.dp)
                        .clickable {
                            if (isSelected) {
                                onOpenTrack(stat.topArtistName, stat.topTrackTitle)
                            } else {
                                selectedYear = stat.year
                            }
                        },
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    // Album cover exhibit frame
                    Box(
                        modifier = Modifier
                            .size(88.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .border(
                                width = if (isSelected) 2.2.dp else 1.dp,
                                color = if (isSelected) eraCol else eraCol.copy(alpha = 0.35f),
                                shape = RoundedCornerShape(14.dp)
                            )
                    ) {
                        ArtworkImage(
                            imageUrl = stat.topTrackCoverUrl,
                            fallbackTitle = stat.topArtistName,
                            cornerRadius = 14.dp,
                            modifier = Modifier.fillMaxSize()
                        )
                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .padding(5.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(Color.Black.copy(alpha = 0.72f))
                                .padding(horizontal = 5.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = if (stat.uniqueTracks > 1) "${stat.uniqueTracks} тр." else "${stat.listenedMinutes} м",
                                color = Color.White,
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1
                            )
                        }
                    }

                    // Stem connector dropping from cover to chronological rail
                    Box(
                        modifier = Modifier
                            .width(2.dp)
                            .height(16.dp)
                            .background(if (isSelected) eraCol else eraCol.copy(alpha = 0.45f))
                    )

                    // Horizontal timeline axis rail + node dot
                    Canvas(modifier = Modifier.fillMaxWidth().height(18.dp)) {
                        val cy = size.height / 2f
                        val cx = size.width / 2f
                        drawLine(
                            color = Color.White.copy(alpha = 0.22f),
                            start = Offset(if (isFirst) cx else 0f, cy),
                            end = Offset(if (isLast) cx else size.width, cy),
                            strokeWidth = 2.dp.toPx()
                        )
                        if (isSelected) {
                            drawCircle(
                                color = eraCol.copy(alpha = 0.30f),
                                radius = 9.dp.toPx(),
                                center = Offset(cx, cy)
                            )
                        }
                        drawCircle(
                            color = if (isSelected) eraCol else eraCol.copy(alpha = 0.85f),
                            radius = if (isSelected) 5.5.dp.toPx() else 4.dp.toPx(),
                            center = Offset(cx, cy)
                        )
                    }

                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = stat.year.toString(),
                        color = if (isSelected) eraCol else YandexColors.TextPrimary,
                        fontSize = 14.sp,
                        fontWeight = if (isSelected) FontWeight.Black else FontWeight.Bold
                    )
                    Text(
                        text = stat.topTrackTitle,
                        color = if (isSelected) YandexColors.TextPrimary else YandexColors.TextMuted,
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(horizontal = 6.dp)
                    )
                }
            }
        }

        // Selected Year Spotlight Card (opens TrackDetailScreen)
        val inspectedYearStat = visibleYears.firstOrNull { it.year == selectedYear }
        if (inspectedYearStat != null) {
            val spotColor = eraColorForYear(inspectedYearStat.year)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(YandexColors.SurfaceElevated)
                    .border(1.dp, spotColor.copy(alpha = 0.35f), RoundedCornerShape(16.dp))
                    .clickable {
                        onOpenTrack(inspectedYearStat.topArtistName, inspectedYearStat.topTrackTitle)
                    }
                    .padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                ArtworkImage(
                    imageUrl = inspectedYearStat.topTrackCoverUrl,
                    fallbackTitle = inspectedYearStat.topArtistName,
                    cornerRadius = 10.dp,
                    expandable = true,
                    expandTitle = inspectedYearStat.topTrackTitle,
                    expandSubtitle = inspectedYearStat.topArtistName,
                    modifier = Modifier.size(48.dp)
                )
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "${inspectedYearStat.year}",
                            color = spotColor,
                            fontWeight = FontWeight.Black,
                            fontSize = 13.sp
                        )
                        Text(
                            text = "${inspectedYearStat.uniqueTracks} тр. · ${inspectedYearStat.listenedMinutes} мин",
                            color = YandexColors.TextSecondary,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    Text(
                        text = inspectedYearStat.topTrackTitle,
                        color = YandexColors.TextPrimary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = inspectedYearStat.topArtistName,
                        color = YandexColors.TextSecondary,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Text("›", color = spotColor, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            }
        }

        // Side-by-side bookends: Самый ранний <-> Самый свежий
        if (oldestTrack != null && newestTrack != null &&
            !(oldestTrack.title == newestTrack.title && oldestTrack.artistName == newestTrack.artistName)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                EraBookendCard(
                    label = "Самый ранний",
                    track = oldestTrack,
                    onClick = { onOpenTrack(oldestTrack.artistName, oldestTrack.title) },
                    modifier = Modifier.weight(1f)
                )
                EraBookendCard(
                    label = "Самый свежий",
                    track = newestTrack,
                    onClick = { onOpenTrack(newestTrack.artistName, newestTrack.title) },
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun EraBookendCard(
    label: String,
    track: TrackStat,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val col = eraColorForYear(track.releaseYear ?: 2020)
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(YandexColors.SurfaceElevated)
            .clickable(onClick = onClick)
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(
            text = label,
            color = YandexColors.TextMuted,
            fontSize = 10.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            ArtworkImage(
                imageUrl = track.coverUrl ?: track.artistImageUrl,
                fallbackTitle = track.artistName,
                cornerRadius = 8.dp,
                expandable = true,
                expandTitle = track.title,
                expandSubtitle = track.artistName,
                modifier = Modifier.size(36.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = track.releaseYear?.toString() ?: "—",
                    color = col,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Black
                )
                Text(
                    text = track.title,
                    color = YandexColors.TextPrimary,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
