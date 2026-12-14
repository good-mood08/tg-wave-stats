package ru.tgwave.stats.share

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import org.json.JSONArray
import org.json.JSONObject
import ru.tgwave.stats.domain.ListeningEvent
import ru.tgwave.stats.domain.PeriodReport
import ru.tgwave.stats.domain.TelegramPackages
import java.io.File
import java.io.FileOutputStream
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

object StatsDataExporter {

    private val isoFmt: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")

    fun buildCsvFile(context: Context, events: List<ListeningEvent>): File {
        val dir = File(context.cacheDir, "shared_reports")
        if (!dir.exists()) dir.mkdirs()
        val outFile = File(dir, "tg_wave_history.csv")

        val zone = ZoneId.systemDefault()
        val sb = StringBuilder()
        sb.append("Дата и время;Исполнитель;Название;Жанр;Год выпуска;Прослушано (сек);Длительность (сек);Источник\n")
        events.forEach { e ->
            val dt = Instant.ofEpochMilli(e.playedAtEpochMs).atZone(zone).format(isoFmt)
            val yearStr = e.releaseYear?.toString().orEmpty()
            val listenedSec = (e.listenedMs / 1000L).coerceAtLeast(0L)
            val durSec = (e.durationMs / 1000L).coerceAtLeast(0L)
            val src = TelegramPackages.humanName(e.sourcePackage)
            sb.append(csvCell(dt)).append(';')
                .append(csvCell(e.artistsDisplay)).append(';')
                .append(csvCell(e.title)).append(';')
                .append(csvCell(e.genre)).append(';')
                .append(yearStr).append(';')
                .append(listenedSec).append(';')
                .append(durSec).append(';')
                .append(csvCell(src)).append('\n')
        }

        FileOutputStream(outFile).use { fos ->
            // UTF-8 BOM so Microsoft Excel / Google Sheets auto-detect Cyrillic cleanly
            fos.write(byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()))
            fos.write(sb.toString().toByteArray(Charsets.UTF_8))
        }
        return outFile
    }

    fun buildJsonFile(context: Context, report: PeriodReport, events: List<ListeningEvent>): File {
        val dir = File(context.cacheDir, "shared_reports")
        if (!dir.exists()) dir.mkdirs()
        val outFile = File(dir, "tg_wave_stats.json")

        val zone = ZoneId.systemDefault()
        val root = JSONObject().apply {
            put("app", "ТГ Волна")
            put("exportedAt", Instant.now().atZone(zone).format(isoFmt))
            put("periodLabel", report.periodLabel)
            put("totalMinutes", report.totalMinutes)
            put("totalPlays", report.totalPlays)
            put("uniqueTracks", report.uniqueTracks)
            put("uniqueArtists", report.uniqueArtists)
            put("averageReleaseYear", report.averageReleaseYear ?: JSONObject.NULL)

            put("topArtists", JSONArray().apply {
                report.topArtists.forEach { a ->
                    put(JSONObject().apply {
                        put("artist", a.artistName)
                        put("plays", a.playCount)
                        put("minutes", a.listenedMinutes)
                        put("sharePercent", a.sharePercent)
                        put("topTrack", a.topTrackTitle)
                    })
                }
            })

            put("topTracks", JSONArray().apply {
                report.topTracks.forEach { t ->
                    put(JSONObject().apply {
                        put("title", t.title)
                        put("artist", t.artistName)
                        put("genre", t.genre)
                        put("releaseYear", t.releaseYear ?: JSONObject.NULL)
                        put("plays", t.playCount)
                        put("minutes", t.listenedMinutes)
                    })
                }
            })

            put("genres", JSONArray().apply {
                report.genreStats.forEach { g ->
                    put(JSONObject().apply {
                        put("genre", g.genre)
                        put("plays", g.playCount)
                        put("minutes", g.listenedMinutes)
                        put("sharePercent", g.sharePercent)
                    })
                }
            })

            put("releaseYears", JSONArray().apply {
                report.releaseYearStats.forEach { r ->
                    put(JSONObject().apply {
                        put("year", r.year)
                        put("plays", r.playCount)
                        put("minutes", r.listenedMinutes)
                        put("uniqueTracks", r.uniqueTracks)
                    })
                }
            })

            put("events", JSONArray().apply {
                events.forEach { e ->
                    put(JSONObject().apply {
                        put("playedAt", Instant.ofEpochMilli(e.playedAtEpochMs).atZone(zone).format(isoFmt))
                        put("artist", e.artistsDisplay)
                        put("title", e.title)
                        put("genre", e.genre)
                        put("releaseYear", e.releaseYear ?: JSONObject.NULL)
                        put("listenedSec", (e.listenedMs / 1000L).coerceAtLeast(0L))
                        put("durationSec", (e.durationMs / 1000L).coerceAtLeast(0L))
                        put("source", TelegramPackages.humanName(e.sourcePackage))
                    })
                }
            })
        }

        outFile.writeText(root.toString(2), Charsets.UTF_8)
        return outFile
    }

    fun launchShareIntent(context: Context, file: File, mimeType: String, chooserTitle: String) {
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file
        )
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(shareIntent, chooserTitle).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(chooser)
    }

    private fun csvCell(raw: String): String {
        val clean = raw.replace("\r", " ").replace("\n", " ")
        return if (clean.contains(';') || clean.contains('"') || clean.contains(',')) {
            "\"" + clean.replace("\"", "\"\"") + "\""
        } else {
            clean
        }
    }
}
