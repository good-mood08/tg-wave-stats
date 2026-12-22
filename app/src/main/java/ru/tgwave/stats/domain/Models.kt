package ru.tgwave.stats.domain

import android.graphics.Bitmap
import java.time.LocalDate

data class ListeningEvent(
    val id: Long = 0L,
    val title: String,
    val primaryArtist: String,
    val artistsDisplay: String,
    val genre: String,
    val durationMs: Long,
    val listenedMs: Long,
    val playedAtEpochMs: Long,
    val sourcePackage: String,
    val coverUrl: String? = null,
    val artistImageUrl: String? = null,
    val releaseYear: Int? = null,
    val bpm: Int? = null,
    val isDemo: Boolean = false
)

data class LiveNowPlaying(
    val title: String,
    val artist: String,
    val packageName: String,
    val durationMs: Long,
    val accumulatedMs: Long,
    val positionMs: Long = 0L,
    val positionTimestampElapsedMs: Long = 0L,
    val playbackSpeed: Float = 1f,
    val isPlaying: Boolean,
    val coverBitmap: Bitmap? = null,
    val coverUrl: String? = null,
    val artistImageUrl: String? = null,
    val genre: String? = null,
    val releaseYear: Int? = null,
    val bpm: Int? = null
)

sealed interface PeriodFilter {
    data class Month(val year: Int, val month: Int) : PeriodFilter
    data class Year(val year: Int) : PeriodFilter
    data object AllTime : PeriodFilter
}

data class ArtistStat(
    val artistName: String,
    val playCount: Int,
    val listenedMinutes: Int,
    val sharePercent: Int,
    val topTrackTitle: String,
    val imageUrl: String? = null
)

data class TrackStat(
    val title: String,
    val artistName: String,
    val genre: String,
    val playCount: Int,
    val listenedMinutes: Int,
    val maxPlaysInSingleDay: Int,
    val coverUrl: String? = null,
    val artistImageUrl: String? = null,
    val releaseYear: Int? = null,
    val bpm: Int? = null,
    val avgCompletionPercent: Int = 0,
    val primarySourcePackage: String? = null
)

data class ReleaseYearStat(
    val year: Int,
    val playCount: Int,
    val listenedMinutes: Int,
    val uniqueTracks: Int,
    val topTrackTitle: String,
    val topArtistName: String,
    val topTrackCoverUrl: String? = null
)

data class DecadeStat(
    val label: String,
    val decadeStart: Int,
    val listenedMinutes: Int,
    val uniqueTracks: Int,
    val sharePercent: Int
)

data class ArtistDetailReport(
    val artistName: String,
    val imageUrl: String?,
    val rankInPeriod: Int?,
    val genres: List<String>,
    val playCount: Int,
    val listenedMinutes: Int,
    val sharePercent: Int,
    val uniqueTracks: Int,
    val activeDays: Int,
    val peakDayPeriodLabel: String,
    val favoriteWeekdayLabel: String,
    val dayParts: DayPartsBreakdown,
    val hourlyMinutes: List<Int>,
    val weekdayMinutes: List<Int>,
    val tracks: List<TrackStat>
)

data class GenreDetailReport(
    val genre: String,
    val colorHex: Long,
    val playCount: Int,
    val listenedMinutes: Int,
    val sharePercent: Int,
    val artists: List<ArtistStat>,
    val tracks: List<TrackStat>
)

data class GenreStat(
    val genre: String,
    val playCount: Int,
    val listenedMinutes: Int,
    val sharePercent: Int,
    val colorHex: Long,
    val topArtistAvatars: List<String> = emptyList()
)

data class TrackPlayEntry(
    val playedAtEpochMs: Long,
    val listenedMs: Long,
    val durationMs: Long,
    val completionPercent: Int
)

data class TrackDetailReport(
    val title: String,
    val artistName: String,
    val primaryArtist: String,
    val genre: String,
    val coverUrl: String?,
    val artistImageUrl: String?,
    val releaseYear: Int?,
    val bpm: Int?,
    val rankInPeriod: Int?,
    val playCount: Int,
    val listenedMinutes: Int,
    val totalListenedSeconds: Int,
    val maxPlaysInSingleDay: Int,
    val avgCompletionPercent: Int,
    val peakDayPeriodLabel: String,
    val dayParts: DayPartsBreakdown,
    val hourlyMinutes: List<Int>,
    val recentPlays: List<TrackPlayEntry>,
    val primarySourcePackage: String? = null
)

data class MusicPersona(
    val title: String,
    val subtitle: String,
    val description: String,
    val badgeTag: String,
    val accentHex: Long
)

data class DayActivityCell(
    val dateIso: String,
    val dayOfMonth: Int,
    val weekdayMon1To7: Int,
    val minutes: Int,
    val plays: Int
)

data class WeekDayHeatmapCell(
    val dateIso: String,
    val dayOfMonth: Int,
    val weekdayShort: String,
    val totalMinutes: Int,
    val plays: Int,
    val morningMinutes: Int,
    val dayMinutes: Int,
    val eveningMinutes: Int,
    val nightMinutes: Int
)

data class DayPartsBreakdown(
    val morningMinutes: Int,
    val dayMinutes: Int,
    val eveningMinutes: Int,
    val nightMinutes: Int
)

data class CalendarDayStats(
    val minutes: Int,
    val plays: Int,
    val morningMinutes: Int,
    val dayMinutes: Int,
    val eveningMinutes: Int,
    val nightMinutes: Int
)

data class SourceStat(
    val packageName: String,
    val appName: String,
    val group: MediaSourceGroup?,
    val playCount: Int,
    val listenedMinutes: Int,
    val sharePercent: Int
)

data class PeriodReport(
    val periodLabel: String,
    val totalMinutes: Int,
    val funComparison: String,
    val totalPlays: Int,
    val uniqueTracks: Int,
    val uniqueArtists: Int,
    val streakDays: Int,
    val topArtists: List<ArtistStat>,
    val topTracks: List<TrackStat>,
    val genreStats: List<GenreStat>,
    val hourlyMinutes: List<Int>,
    val weekdayMinutes: List<Int>,
    val monthlyMinutes: List<Int>,
    val peakDayPeriodLabel: String,
    val persona: MusicPersona,
    val hasDemoData: Boolean,
    val hasRealData: Boolean,
    val previousPeriodDeltaPercent: Int? = null,
    val listeningSessionsCount: Int = 0,
    val avgSessionMinutes: Int = 0,
    val avgCompletionPercent: Int = 0,
    val top3ArtistsSharePercent: Int = 0,
    val newArtistsCount: Int = 0,
    val peakDateLabel: String = "—",
    val peakDateMinutes: Int = 0,
    val dayParts: DayPartsBreakdown = DayPartsBreakdown(0, 0, 0, 0),
    val dailyTrendPoints: List<Pair<String, Int>> = emptyList(),
    val heatmapCells: List<DayActivityCell> = emptyList(),
    val weekHeatmap: List<WeekDayHeatmapCell> = emptyList(),
    val monthHeatmap: List<DayActivityCell> = emptyList(),
    val yearHeatmap: List<DayActivityCell> = emptyList(),
    val activeDaysInYear: Int = 0,
    val heatmapYear: Int = LocalDate.now().year,
    val heatmapMonthLabel: String = "",
    val allDaysMap: Map<LocalDate, CalendarDayStats> = emptyMap(),
    val releaseYearStats: List<ReleaseYearStat> = emptyList(),
    val decadeStats: List<DecadeStat> = emptyList(),
    val averageReleaseYear: Int? = null,
    val oldestTrackLabel: String? = null,
    val newestTrackLabel: String? = null,
    val oldestTrack: TrackStat? = null,
    val newestTrack: TrackStat? = null,
    val sourceStats: List<SourceStat> = emptyList()
)

data class YearMonthKey(
    val year: Int,
    val month: Int
) : Comparable<YearMonthKey> {
    override fun compareTo(other: YearMonthKey): Int {
        val y = year.compareTo(other.year)
        return if (y != 0) y else month.compareTo(other.month)
    }
}
