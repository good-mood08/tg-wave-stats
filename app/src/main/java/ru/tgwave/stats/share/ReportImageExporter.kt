package ru.tgwave.stats.share

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.text.TextPaint
import android.text.TextUtils
import androidx.core.content.FileProvider
import ru.tgwave.stats.domain.PeriodReport
import ru.tgwave.stats.ui.components.loadCachedBitmapSync
import java.io.File
import java.io.FileOutputStream

object ReportImageExporter {

    fun shareReportAsPng(context: Context, report: PeriodReport) {
        val bitmap = renderStoryPoster(report, context.cacheDir)
        val dir = File(context.cacheDir, "shared_reports")
        if (!dir.exists()) dir.mkdirs()
        val outFile = File(dir, "tg_wave_wrapped.png")
        FileOutputStream(outFile).use { stream ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream)
        }
        bitmap.recycle()

        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            outFile
        )

        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = "image/png"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(
                Intent.EXTRA_TEXT,
                "Мои музыкальные итоги в Telegram (${report.periodLabel}) — ${report.totalMinutes} мин. на волне!"
            )
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(shareIntent, "Поделиться итогами в Telegram")
        chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(chooser)
    }

    private fun renderStoryPoster(report: PeriodReport, cacheDir: File): Bitmap {
        val width = 1080
        val height = 1920
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)

        // Base dark background
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        bgPaint.shader = LinearGradient(
            0f, 0f, width.toFloat(), height.toFloat(),
            intArrayOf(
                Color.parseColor("#0A0A0C"),
                Color.parseColor("#13111E"),
                Color.parseColor("#0A0A0C")
            ),
            null,
            Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), bgPaint)

        // Yandex Music signature wave radial glows
        val yellowGlow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                width * 0.22f, height * 0.16f, 520f,
                intArrayOf(Color.argb(95, 254, 212, 43), Color.TRANSPARENT),
                null,
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawCircle(width * 0.22f, height * 0.16f, 520f, yellowGlow)

        val pinkGlow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                width * 0.85f, height * 0.48f, 540f,
                intArrayOf(Color.argb(80, 255, 77, 109), Color.TRANSPARENT),
                null,
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawCircle(width * 0.85f, height * 0.48f, 540f, pinkGlow)

        val violetGlow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                width * 0.25f, height * 0.84f, 480f,
                intArrayOf(Color.argb(85, 123, 97, 255), Color.TRANSPARENT),
                null,
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawCircle(width * 0.25f, height * 0.84f, 480f, violetGlow)

        val pad = 72f
        val contentWidth = width - pad * 2

        // Header pill
        val pillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#FED42B")
        }
        canvas.drawRoundRect(RectF(pad, 88f, pad + 330f, 146f), 29f, 29f, pillPaint)

        val pillText = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#0A0A0C")
            textSize = 28f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        canvas.drawText("ТГ ВОЛНА • ИТОГИ", pad + 32f, 127f, pillText)

        // Period title
        val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 68f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        canvas.drawText(
            TextUtils.ellipsize(report.periodLabel, titlePaint, contentWidth, TextUtils.TruncateAt.END).toString(),
            pad,
            244f,
            titlePaint
        )

        // Big minutes readout
        val bigNumberPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#FED42B")
            textSize = 112f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        canvas.drawText("${report.totalMinutes} мин", pad, 372f, bigNumberPaint)

        val subPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#B6B6C6")
            textSize = 32f
        }
        canvas.drawText(
            "${report.totalPlays} прослушиваний • ${report.uniqueArtists} артистов • серия ${report.streakDays} дн.",
            pad,
            432f,
            subPaint
        )

        // Persona card
        val cardPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(210, 22, 22, 30)
        }
        val cardStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(45, 255, 255, 255)
            style = Paint.Style.STROKE
            strokeWidth = 2f
        }
        val personaRect = RectF(pad, 480f, width - pad, 650f)
        canvas.drawRoundRect(personaRect, 36f, 36f, cardPaint)
        canvas.drawRoundRect(personaRect, 36f, 36f, cardStroke)

        val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#FED42B")
            textSize = 26f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        canvas.drawText("ТВОЙ МУЗЫКАЛЬНЫЙ ХАРАКТЕР", pad + 36f, 536f, labelPaint)

        val personaTitle = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 46f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        canvas.drawText(
            TextUtils.ellipsize(report.persona.title, personaTitle, contentWidth - 72f, TextUtils.TruncateAt.END).toString(),
            pad + 36f,
            598f,
            personaTitle
        )

        // Top 5 Artists Card
        val artistsRect = RectF(pad, 690f, width - pad, 1185f)
        canvas.drawRoundRect(artistsRect, 36f, 36f, cardPaint)
        canvas.drawRoundRect(artistsRect, 36f, 36f, cardStroke)
        canvas.drawText("ТОП ИСПОЛНИТЕЛЕЙ", pad + 36f, 750f, labelPaint)

        val rowTitlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 36f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val rowSubPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#9C9CAE")
            textSize = 28f
        }
        val rankPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#FED42B")
            textSize = 36f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }

        val topArtists = report.topArtists.take(5)
        for ((index, artist) in topArtists.withIndex()) {
            val cy = 808f + index * 78f
            val y = cy + 12f
            canvas.drawText("${index + 1}", pad + 38f, y, rankPaint)
            val avatarBmp = loadCachedBitmapSync(cacheDir, artist.imageUrl)
            val textX = if (avatarBmp != null) {
                drawClippedBitmap(canvas, avatarBmp, RectF(pad + 84f, cy - 26f, pad + 136f, cy + 26f), isCircle = true)
                pad + 154f
            } else {
                pad + 96f
            }
            val name = TextUtils.ellipsize(
                artist.artistName,
                rowTitlePaint,
                width - pad - textX - 180f,
                TextUtils.TruncateAt.END
            ).toString()
            canvas.drawText(name, textX, y, rowTitlePaint)
            val rightText = "${artist.playCount}× • ${artist.listenedMinutes} м"
            val w = rowSubPaint.measureText(rightText)
            canvas.drawText(rightText, width - pad - 36f - w, y, rowSubPaint)
        }

        // Top 5 Tracks Card
        val tracksRect = RectF(pad, 1225f, width - pad, 1720f)
        canvas.drawRoundRect(tracksRect, 36f, 36f, cardPaint)
        canvas.drawRoundRect(tracksRect, 36f, 36f, cardStroke)
        canvas.drawText("ТОП ТРЕКОВ", pad + 36f, 1285f, labelPaint)

        val topTracks = report.topTracks.take(5)
        for ((index, track) in topTracks.withIndex()) {
            val cy = 1343f + index * 78f
            val y = cy + 12f
            canvas.drawText("${index + 1}", pad + 38f, y, rankPaint)
            val coverBmp = loadCachedBitmapSync(cacheDir, track.coverUrl ?: track.artistImageUrl)
            val textX = if (coverBmp != null) {
                drawClippedBitmap(canvas, coverBmp, RectF(pad + 84f, cy - 26f, pad + 136f, cy + 26f), isCircle = false)
                pad + 154f
            } else {
                pad + 96f
            }
            val label = "${track.title} — ${track.artistName}"
            val ellipsized = TextUtils.ellipsize(
                label,
                rowTitlePaint,
                width - pad - textX - 120f,
                TextUtils.TruncateAt.END
            ).toString()
            canvas.drawText(ellipsized, textX, y, rowTitlePaint)
            val rightText = "${track.playCount}×"
            val w = rowSubPaint.measureText(rightText)
            canvas.drawText(rightText, width - pad - 36f - w, y, rowSubPaint)
        }

        // Footer
        val topGenre = report.genreStats.firstOrNull()?.genre ?: "Моя волна"
        val footerPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#8A8A9D")
            textSize = 28f
        }
        canvas.drawText("Главный жанр: $topGenre", pad, 1808f, footerPaint)
        val brand = "ТГ Волна • Статистика Telegram"
        val bw = footerPaint.measureText(brand)
        canvas.drawText(brand, width - pad - bw, 1808f, footerPaint)

        return bitmap
    }

    private fun drawClippedBitmap(
        canvas: Canvas,
        bmp: Bitmap,
        dest: RectF,
        isCircle: Boolean
    ) {
        val side = minOf(bmp.width, bmp.height)
        val sx = (bmp.width - side) / 2
        val sy = (bmp.height - side) / 2
        val src = Rect(sx, sy, sx + side, sy + side)

        canvas.save()
        val path = Path()
        if (isCircle) {
            path.addOval(dest, Path.Direction.CW)
        } else {
            path.addRoundRect(dest, 10f, 10f, Path.Direction.CW)
        }
        canvas.clipPath(path)
        canvas.drawBitmap(bmp, src, dest, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
        canvas.restore()
    }
}
