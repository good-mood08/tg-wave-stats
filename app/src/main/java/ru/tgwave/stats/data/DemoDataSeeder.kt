package ru.tgwave.stats.data

import ru.tgwave.stats.domain.ListeningEvent
import java.time.LocalDateTime
import java.time.ZoneId
import kotlin.random.Random

object DemoDataSeeder {

    private data class SeedTrack(
        val title: String,
        val primaryArtist: String,
        val artistsDisplay: String,
        val genre: String,
        val durationMs: Long,
        val weight: Int,
        val releaseYear: Int
    )

    private val catalog = listOf(
        SeedTrack("Captain", "Miyagi & Andy Panda", "Miyagi & Andy Panda", "Хип-хоп и рэп", 218_000L, 12, 2018),
        SeedTrack("Minor", "Miyagi & Andy Panda", "Miyagi & Andy Panda", "Хип-хоп и рэп", 195_000L, 9, 2020),
        SeedTrack("Yamakasi", "Miyagi & Andy Panda", "Miyagi & Andy Panda", "Хип-хоп и рэп", 232_000L, 7, 2020),
        SeedTrack("Космос", "Скриптонит", "Скриптонит", "Хип-хоп и рэп", 225_000L, 8, 2015),
        SeedTrack("Москва любит...", "Скриптонит", "Скриптонит", "Хип-хоп и рэп", 241_000L, 6, 2019),
        SeedTrack("Судно (Борис Рыжий)", "Молчат Дома", "Молчат Дома", "Инди и альтернатива", 141_000L, 10, 2018),
        SeedTrack("Танцевать", "Молчат Дома", "Молчат Дома", "Инди и альтернатива", 202_000L, 6, 2018),
        SeedTrack("Выше домов", "Сироткин", "Сироткин", "Инди и альтернатива", 211_000L, 7, 2018),
        SeedTrack("Blinding Lights", "The Weeknd", "The Weeknd", "R&B и соул", 200_000L, 8, 2019),
        SeedTrack("Starboy", "The Weeknd", "The Weeknd feat. Daft Punk", "R&B и соул", 230_000L, 5, 2016),
        SeedTrack("Delilah (pull me out of this)", "Fred again..", "Fred again..", "Электроника", 250_000L, 9, 2022),
        SeedTrack("Turn On The Lights again..", "Fred again..", "Fred again.. & Swedish House Mafia", "Электроника", 268_000L, 6, 2022),
        SeedTrack("Nightcall", "Kavinsky", "Kavinsky", "Электроника", 258_000L, 7, 2010),
        SeedTrack("METAMORPHOSIS", "INTERWORLD", "INTERWORLD", "Фонк и дрифт", 143_000L, 8, 2021),
        SeedTrack("Sahara", "Hensonn", "Hensonn", "Фонк и дрифт", 171_000L, 6, 2021),
        SeedTrack("Группа крови", "Кино", "Кино", "Рок", 285_000L, 5, 1988),
        SeedTrack("Отпускай", "Три дня дождя", "Три дня дождя", "Рок", 198_000L, 6, 2021),
        SeedTrack("Ярче звёзд", "полматери", "полматери", "Инди и альтернатива", 156_000L, 8, 2021),
        SeedTrack("Царица", "ANNA ASTI", "ANNA ASTI", "Поп", 215_000L, 4, 2023)
    )

    fun generateEvents(zoneId: ZoneId = ZoneId.systemDefault()): List<ListeningEvent> {
        val now = LocalDateTime.now(zoneId)
        val rng = Random(42026)
        val weightedPool = buildList {
            for (item in catalog) {
                repeat(item.weight) { add(item) }
            }
        }
        val events = mutableListOf<ListeningEvent>()

        // Generate 9 months of realistic activity inside the current year up to today
        val currentMonth = now.monthValue
        val startMonth = maxOf(1, currentMonth - 8)
        for (month in startMonth..currentMonth) {
            val maxDay = if (month == currentMonth) now.dayOfMonth else 27
            val playsInMonth = if (month == currentMonth) 48 else rng.nextInt(26, 46)

            for (i in 0 until playsInMonth) {
                val track = weightedPool[rng.nextInt(weightedPool.size)]
                val day = rng.nextInt(1, maxDay + 1)
                // Bias towards evening & late night + morning commute
                val hour = when (rng.nextInt(100)) {
                    in 0..24 -> rng.nextInt(8, 11)
                    in 25..45 -> rng.nextInt(13, 18)
                    in 46..78 -> rng.nextInt(19, 23)
                    else -> listOf(23, 0, 1, 2).random(rng)
                }
                val minute = rng.nextInt(0, 60)
                val dt = LocalDateTime.of(now.year, month, day, hour, minute)
                val finalDt = if (dt.isAfter(now)) now.minusHours(rng.nextLong(1, 12)) else dt
                val epoch = finalDt.atZone(zoneId).toInstant().toEpochMilli()

                val listened = (track.durationMs * rng.nextDouble(0.75, 1.0)).toLong()
                events.add(
                    ListeningEvent(
                        title = track.title,
                        primaryArtist = track.primaryArtist,
                        artistsDisplay = track.artistsDisplay,
                        genre = track.genre,
                        durationMs = track.durationMs,
                        listenedMs = listened,
                        playedAtEpochMs = epoch,
                        sourcePackage = "org.telegram.messenger",
                        coverUrl = null,
                        artistImageUrl = null,
                        releaseYear = track.releaseYear,
                        isDemo = true
                    )
                )
            }
        }

        // Add an intentional 7-day streak & a repeat burst in the current month for vivid story slides
        val repeatTrack = catalog.first()
        for (daysAgo in 0..6) {
            val dt = now.minusDays(daysAgo.toLong()).withHour(22).withMinute(10 + daysAgo)
            val finalDt = if (dt.isAfter(now)) now.minusMinutes(20) else dt
            events.add(
                ListeningEvent(
                    title = repeatTrack.title,
                    primaryArtist = repeatTrack.primaryArtist,
                    artistsDisplay = repeatTrack.artistsDisplay,
                    genre = repeatTrack.genre,
                    durationMs = repeatTrack.durationMs,
                    listenedMs = repeatTrack.durationMs - 4000L,
                    playedAtEpochMs = finalDt.atZone(zoneId).toInstant().toEpochMilli(),
                    sourcePackage = "org.telegram.messenger",
                    releaseYear = repeatTrack.releaseYear,
                    isDemo = true
                )
            )
        }
        // Repeat burst on one day so "Мастер репита" / maxPlaysInSingleDay shines
        val burstDay = now.minusDays(2).withHour(23)
        repeat(4) { idx ->
            val dt = burstDay.withMinute(idx * 6 + 3)
            if (!dt.isAfter(now)) {
                events.add(
                    ListeningEvent(
                        title = repeatTrack.title,
                        primaryArtist = repeatTrack.primaryArtist,
                        artistsDisplay = repeatTrack.artistsDisplay,
                        genre = repeatTrack.genre,
                        durationMs = repeatTrack.durationMs,
                        listenedMs = repeatTrack.durationMs,
                        playedAtEpochMs = dt.atZone(zoneId).toInstant().toEpochMilli(),
                        sourcePackage = "org.telegram.messenger",
                        releaseYear = repeatTrack.releaseYear,
                        isDemo = true
                    )
                )
            }
        }

        return events.sortedByDescending { it.playedAtEpochMs }
    }
}
