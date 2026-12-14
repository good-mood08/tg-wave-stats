package ru.tgwave.stats.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

class StatsCalculatorTest {

    private val zone = ZoneId.of("Europe/Moscow")

    private fun eventAt(
        year: Int,
        month: Int,
        day: Int,
        hour: Int,
        title: String,
        artist: String,
        genre: String,
        listenedMs: Long = 180_000L,
        durationMs: Long = 200_000L,
        isDemo: Boolean = false
    ): ListeningEvent {
        val epoch = LocalDateTime.of(year, month, day, hour, 15).atZone(zone).toInstant().toEpochMilli()
        return ListeningEvent(
            title = title,
            primaryArtist = artist,
            artistsDisplay = artist,
            genre = genre,
            durationMs = durationMs,
            listenedMs = listenedMs,
            playedAtEpochMs = epoch,
            sourcePackage = "org.telegram.messenger",
            isDemo = isDemo
        )
    }

    @Test
    fun `filters by month and computes deep infographic metrics`() {
        val events = listOf(
            // Nov previous month: 1 play = 3 min
            eventAt(2026, 11, 20, 14, "Old Track", "Other Artist", "Поп", listenedMs = 180_000L),
            // Dec session 1 (Dec 1, 23:15)
            eventAt(2026, 12, 1, 23, "Captain", "Miyagi", "Хип-хоп и рэп", listenedMs = 180_000L),
            // Dec session 2 (Dec 2, 23:15)
            eventAt(2026, 12, 2, 23, "Captain", "Miyagi", "Хип-хоп и рэп", listenedMs = 180_000L),
            // Dec session 3 (Dec 3, 23:15)
            eventAt(2026, 12, 3, 23, "Minor", "Miyagi", "Хип-хоп и рэп", listenedMs = 180_000L),
            // Dec session 4 (Dec 4, 01:15 — > 30 min gap after Dec 3 23:15)
            eventAt(2026, 12, 4, 1, "Судно", "Молчат Дома", "Инди и альтернатива", listenedMs = 180_000L)
        )

        val report = StatsCalculator.buildReport(events, PeriodFilter.Month(2026, 12), zone)

        assertEquals(4, report.totalPlays)
        assertEquals(12, report.totalMinutes)
        assertEquals(3, report.uniqueTracks)
        assertEquals(2, report.uniqueArtists)
        assertEquals(4, report.streakDays)
        assertEquals(4, report.listeningSessionsCount)
        assertEquals(3, report.avgSessionMinutes)
        assertEquals(90, report.avgCompletionPercent)
        assertEquals(100, report.top3ArtistsSharePercent)
        assertEquals(2, report.newArtistsCount)
        assertEquals(31, report.heatmapCells.size)
        assertEquals(31, report.dailyTrendPoints.size)
        assertEquals(12, report.dayParts.nightMinutes)
        assertNotNull(report.previousPeriodDeltaPercent)
        assertEquals(300, report.previousPeriodDeltaPercent)
        assertEquals("Miyagi", report.topArtists.first().artistName)
        assertEquals(3, report.topArtists.first().playCount)
        assertEquals("Captain", report.topTracks.first().title)
        assertEquals("Ночной странник", report.persona.title)
        assertTrue(report.hasRealData)
    }

    @Test
    fun `year filter aggregates across all months of that year`() {
        val events = listOf(
            eventAt(2026, 3, 10, 10, "Track A", "Artist A", "Рок"),
            eventAt(2026, 12, 5, 19, "Track B", "Artist B", "Электроника"),
            eventAt(2025, 12, 5, 19, "Track C", "Artist C", "Поп")
        )

        val yearReport = StatsCalculator.buildReport(events, PeriodFilter.Year(2026), zone)
        assertEquals(2, yearReport.totalPlays)
        assertEquals(3, yearReport.monthlyMinutes[2]) // March index = 2
        assertEquals(3, yearReport.monthlyMinutes[11]) // December index = 11
        assertEquals(12, yearReport.dailyTrendPoints.size)
    }
}
