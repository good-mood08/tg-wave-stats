package ru.tgwave.stats.domain

import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.TemporalAdjusters
import java.util.Locale
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

object StatsCalculator {

    private val russianMonthsNominative = listOf(
        "Январь", "Февраль", "Март", "Апрель", "Май", "Июнь",
        "Июль", "Август", "Сентябрь", "Октябрь", "Ноябрь", "Декабрь"
    )

    private val russianMonthsShort = listOf(
        "Янв", "Фев", "Мар", "Апр", "Май", "Июн",
        "Июл", "Авг", "Сен", "Окт", "Ноя", "Дек"
    )

    private val russianMonthsGenitiveShort = listOf(
        "янв", "фев", "мар", "апр", "мая", "июн",
        "июл", "авг", "сен", "окт", "ноя", "дек"
    )

    private val russianWeekdaysShort = listOf("Пн", "Вт", "Ср", "Чт", "Пт", "Сб", "Вс")

    private val russianWeekdaysFull = listOf(
        "Понедельник", "Вторник", "Среда", "Четверг", "Пятница", "Суббота", "Воскресенье"
    )

    private val multiSpaceRegex = Regex("\\s+")

    private val unknownArtistKeys = setOf(
        "",
        "неизвестный артист",
        "неизвестный исполнитель",
        "unknown",
        "unknown artist",
        "<unknown>"
    )

    private fun isUnknownArtist(name: String): Boolean {
        val rawLower = name.trim().lowercase(Locale.ROOT)
        if (rawLower in unknownArtistKeys) return true
        return canonicalArtistKey(name) in unknownArtistKeys
    }

    private fun canonicalArtistKey(rawName: String): String {
        val primary = TelegramMetadataCleaner.extractPrimaryArtist(rawName)
        return primary
            .lowercase(Locale.ROOT)
            .replace('ё', 'е')
            .trim('.', ',', '!', '?', ';', ':', '\'', '"', '«', '»', '-', '–', '—', '_', '(', ')', ' ')
            .replace(multiSpaceRegex, " ")
            .trim()
    }

    private fun canonicalTitleKey(rawTitle: String): String {
        return rawTitle
            .lowercase(Locale.ROOT)
            .replace('ё', 'е')
            .replace(multiSpaceRegex, " ")
            .trim()
    }

    private fun hasProperCase(name: String): Int {
        val hasUpper = name.any { it.isUpperCase() }
        val isAllLower = name == name.lowercase(Locale.ROOT)
        return if (hasUpper && !isAllLower) 1 else 0
    }

    private fun pickBestDisplayName(names: List<String>, fallback: String): String {
        val cleaned = names.map { it.trim() }.filter { it.isNotEmpty() }
        if (cleaned.isEmpty()) return fallback.trim().ifEmpty { fallback }
        val counts = cleaned.groupingBy { it }.eachCount()
        return counts.entries.maxWithOrNull(
            compareBy<Map.Entry<String, Int>>(
                { it.value },
                { hasProperCase(it.key) },
                { if (it.key.contains('ё', ignoreCase = true)) 1 else 0 },
                { it.key.length }
            )
        )?.key ?: fallback
    }

    private fun pickTopTrackTitle(group: List<ListeningEvent>): String {
        val bestTrackGroup = group
            .groupBy { canonicalTitleKey(it.title) }
            .values
            .maxWithOrNull(trackGroupComparator)
            ?: return group.first().title
        return pickBestDisplayName(bestTrackGroup.map { it.title }, bestTrackGroup.first().title)
    }

    private val artistGroupComparator = compareByDescending<List<ListeningEvent>> { g ->
        g.sumOf { max(it.listenedMs, 0L) }
    }.thenByDescending { it.size }
        .thenByDescending { g -> g.map { canonicalTitleKey(it.title) }.toSet().size }
        .thenByDescending { computeAvgCompletionPercent(it) }

    private val trackGroupComparator = compareByDescending<List<ListeningEvent>> { g ->
        g.sumOf { max(it.listenedMs, 0L) }
    }.thenByDescending { it.size }
        .thenByDescending { computeAvgCompletionPercent(it) }

    fun monthName(month1To12: Int): String {
        return russianMonthsNominative.getOrElse(month1To12 - 1) { "Месяц" }
    }

    fun filterLabel(filter: PeriodFilter): String = when (filter) {
        is PeriodFilter.Month -> "${monthName(filter.month)} ${filter.year}"
        is PeriodFilter.Year -> "Весь ${filter.year} год"
        PeriodFilter.AllTime -> "За всё время"
    }

    private fun filterByPeriod(
        allEvents: List<ListeningEvent>,
        filter: PeriodFilter,
        zoneId: ZoneId
    ): List<ListeningEvent> {
        return allEvents.filter { event ->
            val zdt = Instant.ofEpochMilli(event.playedAtEpochMs).atZone(zoneId)
            when (filter) {
                is PeriodFilter.Month -> zdt.year == filter.year && zdt.monthValue == filter.month
                is PeriodFilter.Year -> zdt.year == filter.year
                PeriodFilter.AllTime -> true
            }
        }
    }

    fun buildReport(
        allEvents: List<ListeningEvent>,
        filter: PeriodFilter,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): PeriodReport {
        val hasDemo = allEvents.any { it.isDemo }
        val hasReal = allEvents.any { !it.isDemo }

        val filtered = filterByPeriod(allEvents, filter, zoneId)

        val totalMs = filtered.sumOf { max(it.listenedMs, 0L) }
        val totalMinutes = (totalMs / 60_000.0).roundToInt()
        val totalPlays = filtered.size
        val uniqueTrackKeys = filtered.map { trackKey(it) }.toSet()
        val knownArtistEvents = filtered.filterNot { isUnknownArtist(it.primaryArtist) }
        val uniqueArtistKeys = knownArtistEvents
            .map { canonicalArtistKey(it.primaryArtist) }
            .filter { it.isNotBlank() }
            .toSet()

        // Top Artists (ranked by real listening time, excluding unknown placeholder)
        val artistGroups = knownArtistEvents
            .groupBy { canonicalArtistKey(it.primaryArtist) }
            .filterKeys { it.isNotBlank() }
        val totalArtistMs = max(1L, totalMs)
        val topArtists = artistGroups.values
            .sortedWith(artistGroupComparator)
            .map { group ->
                val displayName = pickBestDisplayName(
                    group.map { TelegramMetadataCleaner.extractPrimaryArtist(it.primaryArtist) },
                    group.first().primaryArtist
                )
                val artistMs = group.sumOf { max(it.listenedMs, 0L) }
                val topTrack = pickTopTrackTitle(group)
                val imageUrl = bestImageUrl(group.map { it.artistImageUrl } + group.map { it.coverUrl })
                ArtistStat(
                    artistName = displayName,
                    playCount = group.size,
                    listenedMinutes = (artistMs / 60_000.0).roundToInt(),
                    sharePercent = ((artistMs * 100.0) / totalArtistMs).roundToInt().coerceIn(0, 100),
                    topTrackTitle = topTrack,
                    imageUrl = imageUrl
                )
            }

        // Top Tracks (ranked by real listening time)
        val trackGroups = filtered.groupBy { trackKey(it) }
        val topTracks = trackGroups.values
            .sortedWith(trackGroupComparator)
            .map { group -> buildTrackStat(group, zoneId) }

        // Genre DNA
        val genreGroups = filtered.groupBy { it.genre.ifBlank { GenreMapper.DEFAULT_TG_GENRE } }
        val genreStats = genreGroups.entries
            .sortedWith(
                compareByDescending<Map.Entry<String, List<ListeningEvent>>> { entry ->
                    entry.value.sumOf { max(it.listenedMs, 0L) }
                }.thenByDescending { it.value.size }
            )
            .map { (genreName, group) ->
                val genreMs = group.sumOf { max(it.listenedMs, 0L) }
                val topAvatars = group
                    .filterNot { isUnknownArtist(it.primaryArtist) }
                    .groupBy { canonicalArtistKey(it.primaryArtist) }
                    .filterKeys { it.isNotBlank() }
                    .values
                    .sortedWith(artistGroupComparator)
                    .mapNotNull { g -> bestImageUrl(g.map { it.artistImageUrl } + g.map { it.coverUrl }) }
                    .filter { it.startsWith("http", ignoreCase = true) }
                    .distinct()
                    .take(3)
                GenreStat(
                    genre = genreName,
                    playCount = group.size,
                    listenedMinutes = (genreMs / 60_000.0).roundToInt(),
                    sharePercent = ((genreMs * 100.0) / totalArtistMs).roundToInt().coerceIn(0, 100),
                    colorHex = GenreMapper.colorForGenre(genreName),
                    topArtistAvatars = topAvatars
                )
            }

        // Hourly, Weekday, Monthly, and Daily distributions
        val hourlyMs = LongArray(24)
        val weekdayMs = LongArray(7) // Mon=0..Sun=6
        val monthlyMs = LongArray(12) // Jan=0..Dec=11
        val dailyMs = mutableMapOf<LocalDate, Long>()
        val dailyPlays = mutableMapOf<LocalDate, Int>()
        val activeDates = mutableSetOf<LocalDate>()

        val monthlySource = when (filter) {
            is PeriodFilter.Month -> allEvents.filter {
                Instant.ofEpochMilli(it.playedAtEpochMs).atZone(zoneId).year == filter.year
            }
            else -> filtered
        }

        for (event in filtered) {
            val zdt = Instant.ofEpochMilli(event.playedAtEpochMs).atZone(zoneId)
            val date = zdt.toLocalDate()
            val ms = max(event.listenedMs, 0L)
            hourlyMs[zdt.hour] += ms
            weekdayMs[zdt.dayOfWeek.value - 1] += ms
            dailyMs[date] = (dailyMs[date] ?: 0L) + ms
            dailyPlays[date] = (dailyPlays[date] ?: 0) + 1
            activeDates.add(date)
        }
        for (event in monthlySource) {
            val zdt = Instant.ofEpochMilli(event.playedAtEpochMs).atZone(zoneId)
            monthlyMs[zdt.monthValue - 1] += max(event.listenedMs, 0L)
        }

        // Global daily & day-part maps across allEvents so Неделя / Месяц / Год heatmap toggle always has complete data
        val globalDailyMs = mutableMapOf<LocalDate, Long>()
        val globalDailyPlays = mutableMapOf<LocalDate, Int>()
        val globalMorningMs = mutableMapOf<LocalDate, Long>()
        val globalDayMs = mutableMapOf<LocalDate, Long>()
        val globalEveningMs = mutableMapOf<LocalDate, Long>()
        val globalNightMs = mutableMapOf<LocalDate, Long>()
        val globalActiveDates = mutableSetOf<LocalDate>()

        for (event in allEvents) {
            val zdt = Instant.ofEpochMilli(event.playedAtEpochMs).atZone(zoneId)
            val date = zdt.toLocalDate()
            val ms = max(event.listenedMs, 0L)
            globalDailyMs[date] = (globalDailyMs[date] ?: 0L) + ms
            globalDailyPlays[date] = (globalDailyPlays[date] ?: 0) + 1
            globalActiveDates.add(date)
            when (zdt.hour) {
                in 6..11 -> globalMorningMs[date] = (globalMorningMs[date] ?: 0L) + ms
                in 12..17 -> globalDayMs[date] = (globalDayMs[date] ?: 0L) + ms
                in 18..22 -> globalEveningMs[date] = (globalEveningMs[date] ?: 0L) + ms
                else -> globalNightMs[date] = (globalNightMs[date] ?: 0L) + ms
            }
        }

        val hourlyMinutes = hourlyMs.map { (it / 60_000.0).roundToInt() }
        val weekdayMinutes = weekdayMs.map { (it / 60_000.0).roundToInt() }
        val monthlyMinutes = monthlyMs.map { (it / 60_000.0).roundToInt() }

        val dayParts = DayPartsBreakdown(
            morningMinutes = ((6..11).sumOf { hourlyMs[it] } / 60_000.0).roundToInt(),
            dayMinutes = ((12..17).sumOf { hourlyMs[it] } / 60_000.0).roundToInt(),
            eveningMinutes = ((18..22).sumOf { hourlyMs[it] } / 60_000.0).roundToInt(),
            nightMinutes = ((hourlyMs[23] + (0..5).sumOf { hourlyMs[it] }) / 60_000.0).roundToInt()
        )

        val streakDays = computeLongestStreak(activeDates)
        val peakPeriod = computePeakDayPeriodLabel(hourlyMs)
        val funComparison = computeFunComparison(totalMinutes)
        val persona = determinePersona(
            totalPlays = totalPlays,
            uniqueArtists = uniqueArtistKeys.size,
            hourlyMs = hourlyMs,
            topArtistShare = topArtists.firstOrNull()?.sharePercent ?: 0,
            maxTrackRepeatsInDay = topTracks.maxOfOrNull { it.maxPlaysInSingleDay } ?: 0,
            topGenre = genreStats.firstOrNull()?.genre ?: GenreMapper.DEFAULT_TG_GENRE
        )

        val previousDelta = computePreviousPeriodDeltaPercent(allEvents, filter, totalMinutes, zoneId)
        val (sessionsCount, avgSessionMinutes) = computeSessions(filtered)
        val avgCompletion = computeAvgCompletionPercent(filtered)
        val top3Share = topArtists.take(3).sumOf { it.sharePercent }.coerceIn(0, 100)
        val newArtistsCount = computeNewArtistsCount(allEvents, filtered, filter, uniqueArtistKeys, zoneId)

        val peakEntry = dailyMs.maxByOrNull { it.value }
        val peakDateLabel = peakEntry?.key?.let { d ->
            "${d.dayOfMonth} ${russianMonthsGenitiveShort.getOrElse(d.monthValue - 1) { "" }}"
        } ?: "—"
        val peakDateMinutes = ((peakEntry?.value ?: 0L) / 60_000.0).roundToInt()

        val heatmapCells = buildHeatmapCells(filter, dailyMs, dailyPlays, activeDates, zoneId)
        val dailyTrendPoints = buildTrendPoints(filter, dailyMs, monthlyMinutes, activeDates, zoneId)

        val today = LocalDate.now(zoneId)
        val heatmapYear = when (filter) {
            is PeriodFilter.Month -> filter.year
            is PeriodFilter.Year -> filter.year
            PeriodFilter.AllTime -> globalActiveDates.maxOrNull()?.year ?: today.year
        }
        val targetMonth = when (filter) {
            is PeriodFilter.Month -> YearMonth.of(filter.year, filter.month)
            is PeriodFilter.Year -> {
                val latestInYear = globalActiveDates.filter { it.year == filter.year }.maxOrNull()
                if (latestInYear != null) YearMonth.of(filter.year, latestInYear.monthValue)
                else if (filter.year == today.year) YearMonth.of(filter.year, today.monthValue)
                else YearMonth.of(filter.year, 12)
            }
            PeriodFilter.AllTime -> {
                val latest = globalActiveDates.maxOrNull() ?: today
                YearMonth.of(latest.year, latest.monthValue)
            }
        }
        val anchorWeekDate = when (filter) {
            is PeriodFilter.Month -> {
                val latestInMonth = globalActiveDates.filter {
                    it.year == filter.year && it.monthValue == filter.month
                }.maxOrNull()
                latestInMonth ?: if (filter.year == today.year && filter.month == today.monthValue) today
                else targetMonth.atEndOfMonth()
            }
            is PeriodFilter.Year -> {
                globalActiveDates.filter { it.year == filter.year }.maxOrNull()
                    ?: if (filter.year == today.year) today else LocalDate.of(filter.year, 12, 31)
            }
            PeriodFilter.AllTime -> globalActiveDates.maxOrNull() ?: today
        }

        val weekHeatmap = buildWeekHeatmap(
            anchorDate = anchorWeekDate,
            dailyMs = globalDailyMs,
            dailyPlays = globalDailyPlays,
            morningMs = globalMorningMs,
            dayMs = globalDayMs,
            eveningMs = globalEveningMs,
            nightMs = globalNightMs
        )
        val monthHeatmap = buildMonthHeatmap(targetMonth, globalDailyMs, globalDailyPlays)
        val yearHeatmap = buildYearHeatmap(heatmapYear, globalDailyMs, globalDailyPlays)
        val activeDaysInYear = yearHeatmap.count { it.minutes > 0 }
        val heatmapMonthLabel = "${monthName(targetMonth.monthValue)} ${targetMonth.year}"

        val allDaysMap = globalActiveDates.associateWith { d ->
            CalendarDayStats(
                minutes = ((globalDailyMs[d] ?: 0L) / 60_000.0).roundToInt(),
                plays = globalDailyPlays[d] ?: 0,
                morningMinutes = ((globalMorningMs[d] ?: 0L) / 60_000.0).roundToInt(),
                dayMinutes = ((globalDayMs[d] ?: 0L) / 60_000.0).roundToInt(),
                eveningMinutes = ((globalEveningMs[d] ?: 0L) / 60_000.0).roundToInt(),
                nightMinutes = ((globalNightMs[d] ?: 0L) / 60_000.0).roundToInt()
            )
        }

        // Release Years & Decades statistics
        val datedEvents = filtered.filter { it.releaseYear != null && it.releaseYear in 1900..2035 }
        val datedTotalMs = max(1L, datedEvents.sumOf { max(it.listenedMs, 0L) })
        val releaseYearStats = datedEvents
            .groupBy { it.releaseYear!! }
            .entries
            .map { (year, group) ->
                val yMs = group.sumOf { max(it.listenedMs, 0L) }
                val topGroup = group.groupBy { trackKey(it) }.values.maxWithOrNull(trackGroupComparator).orEmpty()
                val rep = topGroup.firstOrNull() ?: group.first()
                ReleaseYearStat(
                    year = year,
                    playCount = group.size,
                    listenedMinutes = (yMs / 60_000.0).roundToInt(),
                    uniqueTracks = group.map { trackKey(it) }.toSet().size,
                    topTrackTitle = rep.title,
                    topArtistName = rep.artistsDisplay,
                    topTrackCoverUrl = bestImageUrl(topGroup.map { it.coverUrl } + topGroup.map { it.artistImageUrl })
                )
            }
            .sortedBy { it.year }

        val decadeStats = datedEvents
            .groupBy { event ->
                val y = event.releaseYear!!
                if (y < 1990) 1980 else (y / 10) * 10
            }
            .entries
            .map { (decadeStart, group) ->
                val dMs = group.sumOf { max(it.listenedMs, 0L) }
                val label = if (decadeStart < 1990) "1980-е и старше" else "${decadeStart}-е"
                DecadeStat(
                    label = label,
                    decadeStart = decadeStart,
                    listenedMinutes = (dMs / 60_000.0).roundToInt(),
                    uniqueTracks = group.map { trackKey(it) }.toSet().size,
                    sharePercent = ((dMs * 100.0) / datedTotalMs).roundToInt().coerceIn(0, 100)
                )
            }
            .sortedByDescending { it.listenedMinutes }

        val averageReleaseYear = if (datedEvents.isNotEmpty()) {
            datedEvents.map { it.releaseYear!! }.average().roundToInt()
        } else {
            null
        }
        val datedTracks = topTracks.filter { it.releaseYear != null }
        val oldestTrack = datedTracks.minByOrNull { it.releaseYear!! }
        val newestTrack = datedTracks.maxByOrNull { it.releaseYear!! }
        val oldestTrackLabel = oldestTrack?.let {
            "${it.releaseYear} · ${it.artistName} — ${it.title}"
        }
        val newestTrackLabel = newestTrack?.let {
            "${it.releaseYear} · ${it.artistName} — ${it.title}"
        }

        val totalMsSafe = max(1L, totalMs)
        val sourceStats = filtered
            .groupBy { MediaSources.humanAppName(it.sourcePackage) }
            .entries
            .map { (appName, group) ->
                val sMs = group.sumOf { max(it.listenedMs, 0L) }
                val primaryPkg = group
                    .groupingBy { it.sourcePackage }
                    .eachCount()
                    .maxByOrNull { it.value }
                    ?.key
                    .orEmpty()
                Triple(
                    sMs,
                    appName,
                    SourceStat(
                        packageName = primaryPkg,
                        appName = appName,
                        group = MediaSources.classifyPackage(primaryPkg),
                        playCount = group.size,
                        listenedMinutes = (sMs / 60_000.0).roundToInt(),
                        sharePercent = ((sMs * 100.0) / totalMsSafe).roundToInt().coerceIn(0, 100)
                    )
                )
            }
            .sortedByDescending { it.first }
            .map { it.third }

        return PeriodReport(
            periodLabel = filterLabel(filter),
            totalMinutes = totalMinutes,
            funComparison = funComparison,
            totalPlays = totalPlays,
            uniqueTracks = uniqueTrackKeys.size,
            uniqueArtists = uniqueArtistKeys.size,
            streakDays = streakDays,
            topArtists = topArtists,
            topTracks = topTracks,
            genreStats = genreStats,
            hourlyMinutes = hourlyMinutes,
            weekdayMinutes = weekdayMinutes,
            monthlyMinutes = monthlyMinutes,
            peakDayPeriodLabel = peakPeriod,
            persona = persona,
            hasDemoData = hasDemo,
            hasRealData = hasReal,
            previousPeriodDeltaPercent = previousDelta,
            listeningSessionsCount = sessionsCount,
            avgSessionMinutes = avgSessionMinutes,
            avgCompletionPercent = avgCompletion,
            top3ArtistsSharePercent = top3Share,
            newArtistsCount = newArtistsCount,
            peakDateLabel = peakDateLabel,
            peakDateMinutes = peakDateMinutes,
            dayParts = dayParts,
            dailyTrendPoints = dailyTrendPoints,
            heatmapCells = heatmapCells,
            weekHeatmap = weekHeatmap,
            monthHeatmap = monthHeatmap,
            yearHeatmap = yearHeatmap,
            activeDaysInYear = activeDaysInYear,
            heatmapYear = heatmapYear,
            heatmapMonthLabel = heatmapMonthLabel,
            allDaysMap = allDaysMap,
            releaseYearStats = releaseYearStats,
            decadeStats = decadeStats,
            averageReleaseYear = averageReleaseYear,
            oldestTrackLabel = oldestTrackLabel,
            newestTrackLabel = newestTrackLabel,
            oldestTrack = oldestTrack,
            newestTrack = newestTrack,
            sourceStats = sourceStats
        )
    }

    fun buildArtistDetail(
        allEvents: List<ListeningEvent>,
        filter: PeriodFilter,
        artistName: String,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): ArtistDetailReport {
        val periodEvents = filterByPeriod(allEvents, filter, zoneId)
        val periodTotalMs = max(1L, periodEvents.sumOf { max(it.listenedMs, 0L) })

        val targetKey = canonicalArtistKey(artistName)

        fun matchesArtist(e: ListeningEvent): Boolean {
            return (targetKey.isNotBlank() &&
                (canonicalArtistKey(e.primaryArtist) == targetKey ||
                    canonicalArtistKey(e.artistsDisplay) == targetKey)) ||
                e.primaryArtist.equals(artistName, ignoreCase = true) ||
                e.artistsDisplay.equals(artistName, ignoreCase = true)
        }

        val inPeriod = periodEvents.filter(::matchesArtist)
        val source = if (inPeriod.isNotEmpty()) inPeriod else allEvents.filter(::matchesArtist)

        val periodRank = periodEvents
            .filterNot { isUnknownArtist(it.primaryArtist) }
            .groupBy { canonicalArtistKey(it.primaryArtist) }
            .filterKeys { it.isNotBlank() }
            .values
            .sortedWith(artistGroupComparator)
            .indexOfFirst { group -> group.any(::matchesArtist) }
            .takeIf { it >= 0 }
            ?.plus(1)

        val hourlyMs = LongArray(24)
        val weekdayMs = LongArray(7)
        val activeDates = mutableSetOf<LocalDate>()

        for (event in source) {
            val zdt = Instant.ofEpochMilli(event.playedAtEpochMs).atZone(zoneId)
            val ms = max(event.listenedMs, 0L)
            hourlyMs[zdt.hour] += ms
            weekdayMs[zdt.dayOfWeek.value - 1] += ms
            activeDates.add(zdt.toLocalDate())
        }

        val totalMs = source.sumOf { max(it.listenedMs, 0L) }
        val tracks = source.groupBy { trackKey(it) }.values
            .sortedWith(trackGroupComparator)
            .map { group -> buildTrackStat(group, zoneId) }

        val displayArtist = pickBestDisplayName(
            source.map { TelegramMetadataCleaner.extractPrimaryArtist(it.primaryArtist) },
            artistName
        )
        val imageUrl = bestImageUrl(source.map { it.artistImageUrl } + source.map { it.coverUrl })
        val genres = source.map { it.genre }
            .filter { it.isNotBlank() && it != GenreMapper.DEFAULT_TG_GENRE }
            .distinct()
            .ifEmpty { listOf(GenreMapper.DEFAULT_TG_GENRE) }

        val favWeekdayIdx = weekdayMs.indices.maxByOrNull { weekdayMs[it] } ?: -1
        val favWeekday = if (favWeekdayIdx >= 0 && weekdayMs[favWeekdayIdx] > 0L) {
            russianWeekdaysFull[favWeekdayIdx]
        } else {
            "—"
        }

        return ArtistDetailReport(
            artistName = displayArtist,
            imageUrl = imageUrl,
            rankInPeriod = periodRank,
            genres = genres,
            playCount = source.size,
            listenedMinutes = (totalMs / 60_000.0).roundToInt(),
            sharePercent = if (inPeriod.isNotEmpty()) {
                ((totalMs * 100.0) / periodTotalMs).roundToInt().coerceIn(0, 100)
            } else {
                0
            },
            uniqueTracks = tracks.size,
            activeDays = activeDates.size,
            peakDayPeriodLabel = computePeakDayPeriodLabel(hourlyMs),
            favoriteWeekdayLabel = favWeekday,
            dayParts = DayPartsBreakdown(
                morningMinutes = ((6..11).sumOf { hourlyMs[it] } / 60_000.0).roundToInt(),
                dayMinutes = ((12..17).sumOf { hourlyMs[it] } / 60_000.0).roundToInt(),
                eveningMinutes = ((18..22).sumOf { hourlyMs[it] } / 60_000.0).roundToInt(),
                nightMinutes = ((hourlyMs[23] + (0..5).sumOf { hourlyMs[it] }) / 60_000.0).roundToInt()
            ),
            hourlyMinutes = hourlyMs.map { (it / 60_000.0).roundToInt() },
            weekdayMinutes = weekdayMs.map { (it / 60_000.0).roundToInt() },
            tracks = tracks
        )
    }

    fun buildGenreDetail(
        allEvents: List<ListeningEvent>,
        filter: PeriodFilter,
        genreName: String,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): GenreDetailReport {
        val periodEvents = filterByPeriod(allEvents, filter, zoneId)
        val periodTotalMs = max(1L, periodEvents.sumOf { max(it.listenedMs, 0L) })

        fun matchesGenre(e: ListeningEvent): Boolean {
            val g = e.genre.ifBlank { GenreMapper.DEFAULT_TG_GENRE }
            return g.equals(genreName, ignoreCase = true)
        }

        val inPeriod = periodEvents.filter(::matchesGenre)
        val source = if (inPeriod.isNotEmpty()) inPeriod else allEvents.filter(::matchesGenre)
        val genreTotalMs = source.sumOf { max(it.listenedMs, 0L) }
        val denom = max(1L, genreTotalMs)

        val artists = source
            .filterNot { isUnknownArtist(it.primaryArtist) }
            .groupBy { canonicalArtistKey(it.primaryArtist) }
            .filterKeys { it.isNotBlank() }
            .values
            .sortedWith(artistGroupComparator)
            .map { group ->
                val displayName = pickBestDisplayName(
                    group.map { TelegramMetadataCleaner.extractPrimaryArtist(it.primaryArtist) },
                    group.first().primaryArtist
                )
                val aMs = group.sumOf { max(it.listenedMs, 0L) }
                val topTrack = pickTopTrackTitle(group)
                ArtistStat(
                    artistName = displayName,
                    playCount = group.size,
                    listenedMinutes = (aMs / 60_000.0).roundToInt(),
                    sharePercent = ((aMs * 100.0) / denom).roundToInt().coerceIn(0, 100),
                    topTrackTitle = topTrack,
                    imageUrl = bestImageUrl(group.map { it.artistImageUrl } + group.map { it.coverUrl })
                )
            }

        val tracks = source.groupBy { trackKey(it) }.values
            .sortedWith(trackGroupComparator)
            .map { group -> buildTrackStat(group, zoneId).copy(genre = genreName) }

        return GenreDetailReport(
            genre = genreName,
            colorHex = GenreMapper.colorForGenre(genreName),
            playCount = source.size,
            listenedMinutes = (genreTotalMs / 60_000.0).roundToInt(),
            sharePercent = if (inPeriod.isNotEmpty()) {
                ((genreTotalMs * 100.0) / periodTotalMs).roundToInt().coerceIn(0, 100)
            } else {
                0
            },
            artists = artists,
            tracks = tracks
        )
    }

    fun buildTrackDetail(
        allEvents: List<ListeningEvent>,
        filter: PeriodFilter,
        artistName: String,
        title: String,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): TrackDetailReport {
        val primaryTarget = TelegramMetadataCleaner.extractPrimaryArtist(artistName)
        val periodEvents = filterByPeriod(allEvents, filter, zoneId)
        val targetTitleKey = canonicalTitleKey(title)
        val targetPrimaryKey = canonicalArtistKey(primaryTarget)
        val targetFullArtistKey = canonicalArtistKey(artistName)

        fun matchesExact(e: ListeningEvent): Boolean {
            if (canonicalTitleKey(e.title) != targetTitleKey) return false
            val ePrimaryKey = canonicalArtistKey(e.primaryArtist)
            val eDisplayKey = canonicalArtistKey(e.artistsDisplay)
            return ePrimaryKey == targetPrimaryKey ||
                eDisplayKey == targetFullArtistKey ||
                ePrimaryKey == targetFullArtistKey ||
                e.primaryArtist.equals(primaryTarget, ignoreCase = true) ||
                e.artistsDisplay.equals(artistName.trim(), ignoreCase = true) ||
                e.primaryArtist.equals(artistName.trim(), ignoreCase = true)
        }

        val inPeriodExact = periodEvents.filter(::matchesExact)
        val allExact = allEvents.filter(::matchesExact)
        val source = when {
            inPeriodExact.isNotEmpty() -> inPeriodExact
            allExact.isNotEmpty() -> allExact
            else -> allEvents.filter { canonicalTitleKey(it.title) == targetTitleKey }
        }

        val periodRank = periodEvents
            .groupBy { trackKey(it) }
            .values
            .sortedWith(trackGroupComparator)
            .indexOfFirst { g -> g.any(::matchesExact) }
            .takeIf { it >= 0 }
            ?.plus(1)

        val hourlyMs = LongArray(24)
        var maxInDay = if (source.isEmpty()) 0 else 1
        if (source.isNotEmpty()) {
            maxInDay = source
                .groupingBy { Instant.ofEpochMilli(it.playedAtEpochMs).atZone(zoneId).toLocalDate() }
                .eachCount()
                .values
                .maxOrNull() ?: 1
        }
        for (ev in source) {
            val h = Instant.ofEpochMilli(ev.playedAtEpochMs).atZone(zoneId).hour
            hourlyMs[h] += max(ev.listenedMs, 0L)
        }

        val totalMs = source.sumOf { max(it.listenedMs, 0L) }
        val rep = source.firstOrNull()
        val bestGenre = source.map { it.genre }
            .firstOrNull { it.isNotBlank() && it != GenreMapper.DEFAULT_TG_GENRE }
            ?: rep?.genre?.ifBlank { GenreMapper.DEFAULT_TG_GENRE }
            ?: GenreMapper.inferGenreFromText(artistName, title)

        val recentPlays = source
            .sortedByDescending { it.playedAtEpochMs }
            .take(25)
            .map { ev ->
                val pct = if (ev.durationMs > 0L) {
                    ((min(max(ev.listenedMs, 0L), ev.durationMs) * 100.0) / ev.durationMs)
                        .roundToInt()
                        .coerceIn(0, 100)
                } else {
                    100
                }
                TrackPlayEntry(
                    playedAtEpochMs = ev.playedAtEpochMs,
                    listenedMs = max(ev.listenedMs, 0L),
                    durationMs = ev.durationMs,
                    completionPercent = pct
                )
            }

        return TrackDetailReport(
            title = rep?.title ?: title.trim(),
            artistName = rep?.artistsDisplay ?: artistName.trim(),
            primaryArtist = rep?.primaryArtist ?: primaryTarget,
            genre = bestGenre,
            coverUrl = bestImageUrl(source.map { it.coverUrl } + source.map { it.artistImageUrl }),
            artistImageUrl = bestImageUrl(source.map { it.artistImageUrl } + source.map { it.coverUrl }),
            releaseYear = source.firstNotNullOfOrNull { it.releaseYear },
            bpm = source.firstNotNullOfOrNull { it.bpm },
            rankInPeriod = periodRank,
            playCount = source.size,
            listenedMinutes = (totalMs / 60_000.0).roundToInt(),
            totalListenedSeconds = (totalMs / 1000.0).roundToInt(),
            maxPlaysInSingleDay = maxInDay,
            avgCompletionPercent = if (source.isEmpty()) 0 else computeAvgCompletionPercent(source),
            peakDayPeriodLabel = computePeakDayPeriodLabel(hourlyMs),
            dayParts = DayPartsBreakdown(
                morningMinutes = ((6..11).sumOf { hourlyMs[it] } / 60_000.0).roundToInt(),
                dayMinutes = ((12..17).sumOf { hourlyMs[it] } / 60_000.0).roundToInt(),
                eveningMinutes = ((18..22).sumOf { hourlyMs[it] } / 60_000.0).roundToInt(),
                nightMinutes = ((hourlyMs[23] + (0..5).sumOf { hourlyMs[it] }) / 60_000.0).roundToInt()
            ),
            hourlyMinutes = hourlyMs.map { (it / 60_000.0).roundToInt() },
            recentPlays = recentPlays,
            primarySourcePackage = source.maxByOrNull { it.playedAtEpochMs }?.sourcePackage?.takeIf { it.isNotBlank() }
        )
    }

    private fun buildTrackStat(group: List<ListeningEvent>, zoneId: ZoneId): TrackStat {
        val rep = group.first()
        val trackMs = group.sumOf { max(it.listenedMs, 0L) }
        val maxInOneDay = group
            .groupingBy { Instant.ofEpochMilli(it.playedAtEpochMs).atZone(zoneId).toLocalDate() }
            .eachCount()
            .values
            .maxOrNull() ?: 1
        val coverUrl = bestImageUrl(group.map { it.coverUrl } + group.map { it.artistImageUrl })
        val artistImgUrl = bestImageUrl(group.map { it.artistImageUrl } + group.map { it.coverUrl })
        val releaseYear = group.firstNotNullOfOrNull { it.releaseYear }
        val bpm = group.firstNotNullOfOrNull { it.bpm }
        val bestGenre = group.map { it.genre }
            .firstOrNull { it.isNotBlank() && it != GenreMapper.DEFAULT_TG_GENRE }
            ?: rep.genre.ifBlank { GenreMapper.DEFAULT_TG_GENRE }
        val bestTitle = pickBestDisplayName(group.map { it.title }, rep.title)
        val bestArtistsDisplay = pickBestDisplayName(group.map { it.artistsDisplay }, rep.artistsDisplay)
        return TrackStat(
            title = bestTitle,
            artistName = bestArtistsDisplay,
            genre = bestGenre,
            playCount = group.size,
            listenedMinutes = (trackMs / 60_000.0).roundToInt(),
            maxPlaysInSingleDay = maxInOneDay,
            coverUrl = coverUrl,
            artistImageUrl = artistImgUrl,
            releaseYear = releaseYear,
            bpm = bpm,
            avgCompletionPercent = computeAvgCompletionPercent(group),
            primarySourcePackage = group.maxByOrNull { it.playedAtEpochMs }?.sourcePackage?.takeIf { it.isNotBlank() }
        )
    }

    private fun bestImageUrl(candidates: List<String?>): String? {
        val clean = candidates.mapNotNull { it?.trim()?.takeIf { s -> s.isNotEmpty() } }
        return clean.firstOrNull { it.startsWith("http", ignoreCase = true) } ?: clean.firstOrNull()
    }

    private fun buildWeekHeatmap(
        anchorDate: LocalDate,
        dailyMs: Map<LocalDate, Long>,
        dailyPlays: Map<LocalDate, Int>,
        morningMs: Map<LocalDate, Long>,
        dayMs: Map<LocalDate, Long>,
        eveningMs: Map<LocalDate, Long>,
        nightMs: Map<LocalDate, Long>
    ): List<WeekDayHeatmapCell> {
        val isoFmt = DateTimeFormatter.ISO_LOCAL_DATE
        val monday = anchorDate.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
        return (0L..6L).map { offset ->
            val d = monday.plusDays(offset)
            WeekDayHeatmapCell(
                dateIso = d.format(isoFmt),
                dayOfMonth = d.dayOfMonth,
                weekdayShort = russianWeekdaysShort[offset.toInt()],
                totalMinutes = ((dailyMs[d] ?: 0L) / 60_000.0).roundToInt(),
                plays = dailyPlays[d] ?: 0,
                morningMinutes = ((morningMs[d] ?: 0L) / 60_000.0).roundToInt(),
                dayMinutes = ((dayMs[d] ?: 0L) / 60_000.0).roundToInt(),
                eveningMinutes = ((eveningMs[d] ?: 0L) / 60_000.0).roundToInt(),
                nightMinutes = ((nightMs[d] ?: 0L) / 60_000.0).roundToInt()
            )
        }
    }

    private fun buildMonthHeatmap(
        ym: YearMonth,
        dailyMs: Map<LocalDate, Long>,
        dailyPlays: Map<LocalDate, Int>
    ): List<DayActivityCell> {
        val isoFmt = DateTimeFormatter.ISO_LOCAL_DATE
        return (1..ym.lengthOfMonth()).map { day ->
            val d = ym.atDay(day)
            DayActivityCell(
                dateIso = d.format(isoFmt),
                dayOfMonth = d.dayOfMonth,
                weekdayMon1To7 = d.dayOfWeek.value,
                minutes = ((dailyMs[d] ?: 0L) / 60_000.0).roundToInt(),
                plays = dailyPlays[d] ?: 0
            )
        }
    }

    private fun buildYearHeatmap(
        year: Int,
        dailyMs: Map<LocalDate, Long>,
        dailyPlays: Map<LocalDate, Int>
    ): List<DayActivityCell> {
        val isoFmt = DateTimeFormatter.ISO_LOCAL_DATE
        val start = LocalDate.of(year, 1, 1)
        val end = LocalDate.of(year, 12, 31)
        val totalDays = start.lengthOfYear()
        return (0 until totalDays).map { offset ->
            val d = start.plusDays(offset.toLong())
            DayActivityCell(
                dateIso = d.format(isoFmt),
                dayOfMonth = d.dayOfMonth,
                weekdayMon1To7 = d.dayOfWeek.value,
                minutes = ((dailyMs[d] ?: 0L) / 60_000.0).roundToInt(),
                plays = dailyPlays[d] ?: 0
            )
        }.takeWhile { !LocalDate.parse(it.dateIso).isAfter(end) }
    }

    private fun computePreviousPeriodDeltaPercent(
        allEvents: List<ListeningEvent>,
        filter: PeriodFilter,
        currentMinutes: Int,
        zoneId: ZoneId
    ): Int? {
        val prevFilter = when (filter) {
            is PeriodFilter.Month -> {
                if (filter.month == 1) PeriodFilter.Month(filter.year - 1, 12)
                else PeriodFilter.Month(filter.year, filter.month - 1)
            }
            is PeriodFilter.Year -> PeriodFilter.Year(filter.year - 1)
            PeriodFilter.AllTime -> return null
        }
        val prevMs = allEvents.filter { event ->
            val zdt = Instant.ofEpochMilli(event.playedAtEpochMs).atZone(zoneId)
            when (prevFilter) {
                is PeriodFilter.Month -> zdt.year == prevFilter.year && zdt.monthValue == prevFilter.month
                is PeriodFilter.Year -> zdt.year == prevFilter.year
                PeriodFilter.AllTime -> false
            }
        }.sumOf { max(it.listenedMs, 0L) }

        val prevMinutes = (prevMs / 60_000.0).roundToInt()
        if (prevMinutes <= 0) return null
        return (((currentMinutes - prevMinutes) * 100.0) / prevMinutes).roundToInt()
    }

    private fun computeSessions(filtered: List<ListeningEvent>): Pair<Int, Int> {
        if (filtered.isEmpty()) return 0 to 0
        val sorted = filtered.sortedBy { it.playedAtEpochMs }
        var sessions = 1
        var prevEnd = sorted.first().playedAtEpochMs + max(sorted.first().listenedMs, 0L)
        for (i in 1 until sorted.size) {
            val ev = sorted[i]
            if (ev.playedAtEpochMs - prevEnd > 30L * 60_000L) {
                sessions++
            }
            val end = ev.playedAtEpochMs + max(ev.listenedMs, 0L)
            if (end > prevEnd) prevEnd = end
        }
        val totalMinutes = (sorted.sumOf { max(it.listenedMs, 0L) } / 60_000.0)
        val avgMinutes = (totalMinutes / sessions).roundToInt().coerceAtLeast(1)
        return sessions to avgMinutes
    }

    private fun computeAvgCompletionPercent(filtered: List<ListeningEvent>): Int {
        val withDuration = filtered.filter { it.durationMs > 0L }
        if (withDuration.isEmpty()) return 0
        val avg = withDuration.map { event ->
            (min(max(event.listenedMs, 0L), event.durationMs) * 100.0 / event.durationMs).coerceIn(0.0, 100.0)
        }.average()
        return avg.roundToInt().coerceIn(0, 100)
    }

    private fun computeNewArtistsCount(
        allEvents: List<ListeningEvent>,
        filtered: List<ListeningEvent>,
        filter: PeriodFilter,
        uniqueArtistKeys: Set<String>,
        zoneId: ZoneId
    ): Int {
        if (uniqueArtistKeys.isEmpty()) return 0
        val periodStartEpoch = when (filter) {
            is PeriodFilter.Month -> LocalDate.of(filter.year, filter.month, 1)
                .atStartOfDay(zoneId).toInstant().toEpochMilli()
            is PeriodFilter.Year -> LocalDate.of(filter.year, 1, 1)
                .atStartOfDay(zoneId).toInstant().toEpochMilli()
            PeriodFilter.AllTime -> return uniqueArtistKeys.size
        }
        val priorArtists = allEvents
            .filter { it.playedAtEpochMs < periodStartEpoch && !isUnknownArtist(it.primaryArtist) }
            .map { canonicalArtistKey(it.primaryArtist) }
            .filter { it.isNotBlank() }
            .toSet()
        return uniqueArtistKeys.count { it !in priorArtists }
    }

    private fun buildHeatmapCells(
        filter: PeriodFilter,
        dailyMs: Map<LocalDate, Long>,
        dailyPlays: Map<LocalDate, Int>,
        activeDates: Set<LocalDate>,
        zoneId: ZoneId
    ): List<DayActivityCell> {
        val isoFmt = DateTimeFormatter.ISO_LOCAL_DATE
        val dates = when (filter) {
            is PeriodFilter.Month -> {
                val ym = YearMonth.of(filter.year, filter.month)
                (1..ym.lengthOfMonth()).map { day -> ym.atDay(day) }
            }
            else -> {
                val end = activeDates.maxOrNull() ?: LocalDate.now(zoneId)
                val start = end.minusDays(55)
                (0L..55L).map { offset -> start.plusDays(offset) }
            }
        }
        return dates.map { date ->
            val mins = ((dailyMs[date] ?: 0L) / 60_000.0).roundToInt()
            DayActivityCell(
                dateIso = date.format(isoFmt),
                dayOfMonth = date.dayOfMonth,
                weekdayMon1To7 = date.dayOfWeek.value,
                minutes = mins,
                plays = dailyPlays[date] ?: 0
            )
        }
    }

    private fun buildTrendPoints(
        filter: PeriodFilter,
        dailyMs: Map<LocalDate, Long>,
        monthlyMinutes: List<Int>,
        activeDates: Set<LocalDate>,
        zoneId: ZoneId
    ): List<Pair<String, Int>> {
        val today = LocalDate.now(zoneId)
        return when (filter) {
            is PeriodFilter.Month -> {
                val ym = YearMonth.of(filter.year, filter.month)
                val currentYm = YearMonth.from(today)
                when {
                    ym.isAfter(currentYm) -> emptyList()
                    ym == currentYm && today.dayOfMonth == 1 -> {
                        val start = today.minusDays(6)
                        (0L..6L).map { offset ->
                            val d = start.plusDays(offset)
                            val mShort = russianMonthsGenitiveShort.getOrElse(d.monthValue - 1) { "" }
                            "${d.dayOfMonth} $mShort" to ((dailyMs[d] ?: 0L) / 60_000.0).roundToInt()
                        }
                    }
                    else -> {
                        val lastDay = if (ym == currentYm) today.dayOfMonth else ym.lengthOfMonth()
                        val mShort = russianMonthsGenitiveShort.getOrElse(ym.monthValue - 1) { "" }
                        (1..lastDay).map { day ->
                            val d = ym.atDay(day)
                            "$day $mShort" to ((dailyMs[d] ?: 0L) / 60_000.0).roundToInt()
                        }
                    }
                }
            }
            is PeriodFilter.Year -> {
                val lastMonth = when {
                    filter.year > today.year -> 0
                    filter.year == today.year -> today.monthValue
                    else -> 12
                }
                monthlyMinutes.take(lastMonth).mapIndexed { idx, mins ->
                    russianMonthsShort.getOrElse(idx) { "${idx + 1}" } to mins
                }
            }
            PeriodFilter.AllTime -> {
                val latestActive = activeDates.maxOrNull()
                val end = if (latestActive != null && !latestActive.isAfter(today)) latestActive else today
                val start = end.minusDays(13)
                (0L..13L).map { offset ->
                    val d = start.plusDays(offset)
                    val mShort = russianMonthsGenitiveShort.getOrElse(d.monthValue - 1) { "" }
                    "${d.dayOfMonth} $mShort" to ((dailyMs[d] ?: 0L) / 60_000.0).roundToInt()
                }
            }
        }
    }

    private fun trackKey(event: ListeningEvent): String {
        return "${canonicalArtistKey(event.primaryArtist)}::${canonicalTitleKey(event.title)}"
    }

    internal fun computeLongestStreak(dates: Set<LocalDate>): Int {
        if (dates.isEmpty()) return 0
        val sorted = dates.sorted()
        var best = 1
        var current = 1
        for (i in 1 until sorted.size) {
            if (sorted[i] == sorted[i - 1].plusDays(1)) {
                current++
                if (current > best) best = current
            } else {
                current = 1
            }
        }
        return best
    }

    private fun computePeakDayPeriodLabel(hourlyMs: LongArray): String {
        val morning = (6..11).sumOf { hourlyMs[it] }
        val day = (12..17).sumOf { hourlyMs[it] }
        val evening = (18..22).sumOf { hourlyMs[it] }
        val night = hourlyMs[23] + (0..5).sumOf { hourlyMs[it] }
        return when (maxOf(morning, day, evening, night)) {
            0L -> "Пока мало данных"
            night -> "Ночь (23:00–05:59)"
            evening -> "Вечер (18:00–22:59)"
            morning -> "Утро (06:00–11:59)"
            else -> "День (12:00–17:59)"
        }
    }

    private fun computeFunComparison(totalMinutes: Int): String {
        return when {
            totalMinutes <= 0 -> "Включай первый трек в выбранном плеере — отсчёт пойдёт автоматически"
            totalMinutes < 90 -> "Как полноценный музыкальный альбом от начала до конца"
            totalMinutes < 240 -> "Как перелёт из Москвы в Санкт-Петербург и обратно в наушниках"
            totalMinutes < 600 -> "Как целый сезон любимого сериала, только из твоих треков"
            totalMinutes < 1500 -> "Как ночной поезд Москва — Казань под собственный саундтрек"
            else -> "Более ${totalMinutes / 60} часов чистого звука — настоящий меломанский марафон!"
        }
    }

    private fun determinePersona(
        totalPlays: Int,
        uniqueArtists: Int,
        hourlyMs: LongArray,
        topArtistShare: Int,
        maxTrackRepeatsInDay: Int,
        topGenre: String
    ): MusicPersona {
        if (totalPlays == 0) {
            return MusicPersona(
                title = "На старте волны",
                subtitle = "Ждём первые треки",
                description = "Включи пару песен в выбранном плеере — мы сразу соберём профиль твоих вкусов.",
                badgeTag = "LIVE",
                accentHex = 0xFFFFCC00L
            )
        }

        val totalMs = max(1L, hourlyMs.sum())
        val nightRatio = (hourlyMs[23] + (0..4).sumOf { hourlyMs[it] }) * 100.0 / totalMs
        val morningRatio = (6..11).sumOf { hourlyMs[it] } * 100.0 / totalMs

        return when {
            nightRatio >= 32.0 -> MusicPersona(
                title = "Ночной странник",
                subtitle = "Главный саундтрек — после заката",
                description = "Треть твоей музыки звучит глубокой ночью. Твой главный жанр сейчас — $topGenre.",
                badgeTag = "NIGHT WAVE",
                accentHex = 0xFF7B61FFL
            )
            maxTrackRepeatsInDay >= 5 -> MusicPersona(
                title = "Мастер репита",
                subtitle = "Если трек зацепил — до дыр",
                description = "Ты способен поставить одну песню на повтор $maxTrackRepeatsInDay раз за день и не устать.",
                badgeTag = "ON REPEAT",
                accentHex = 0xFFFF3355L
            )
            topArtistShare >= 28 && uniqueArtists >= 3 -> MusicPersona(
                title = "Преданный фанат",
                subtitle = "Есть явный фаворит в плейлисте",
                description = "Лидер твоего топа забирает $topArtistShare% времени звучания. Верность — твоё кредо.",
                badgeTag = "TOP FAN",
                accentHex = 0xFFFFCC00L
            )
            morningRatio >= 35.0 -> MusicPersona(
                title = "Утренний заряд",
                subtitle = "Задаёшь ритм с самого утра",
                description = "Утренние часы — пик твоей музыкальной волны. Кофе, дорога и $topGenre.",
                badgeTag = "MORNING VIBE",
                accentHex = 0xFF2ED573L
            )
            uniqueArtists >= (totalPlays * 0.65).roundToInt() && uniqueArtists >= 8 -> MusicPersona(
                title = "Музыкальный исследователь",
                subtitle = "Всегда в поиске нового звука",
                description = "Ты редко застреваешь на одном артисте и постоянно открываешь свежие каналы и треки.",
                badgeTag = "EXPLORER",
                accentHex = 0xFF00D2FFL
            )
            else -> MusicPersona(
                title = "На своей волне",
                subtitle = "Идеальный баланс жанров и настроения",
                description = "Твоя волна уверенно держит курс через $topGenre и любимые треки.",
                badgeTag = "MY WAVE",
                accentHex = 0xFFFFCC00L
            )
        }
    }
}
