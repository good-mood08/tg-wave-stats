package ru.tgwave.stats.share

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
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

enum class WrappedPosterStyle(val label: String) {
    DARK("Тёмная"),
    YELLOW("Жёлтая"),
    NEON("Неон")
}

object ReportImageExporter {

    fun shareReportAsPng(
        context: Context,
        report: PeriodReport,
        style: WrappedPosterStyle = WrappedPosterStyle.DARK
    ) {
        val bitmap = renderStoryPoster(report, context.cacheDir, style)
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
                "Моя музыкальная распаковка в Telegram (${report.periodLabel}) — ${report.totalMinutes} мин. на волне!"
            )
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(shareIntent, "Поделиться итогами в Telegram")
        chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(chooser)
    }

    private data class PosterPalette(
        val bgColors: IntArray,
        val glow1: Pair<Int, Int>,
        val glow2: Int,
        val glow3: Int,
        val stickerBg: Int,
        val stickerFg: Int,
        val heroTitle: Int,
        val heroSub: Int,
        val heroNumber: Int,
        val cardFill: Int,
        val cardStroke: Int,
        val cardLabel: Int,
        val cardTitle: Int,
        val cardSub: Int,
        val rankColor: Int,
        val footerText: Int
    )

    private fun paletteFor(style: WrappedPosterStyle): PosterPalette {
        return when (style) {
            WrappedPosterStyle.DARK -> PosterPalette(
                bgColors = intArrayOf(
                    Color.parseColor("#09090E"),
                    Color.parseColor("#161124"),
                    Color.parseColor("#08080C")
                ),
                glow1 = Color.argb(95, 254, 212, 43) to Color.TRANSPARENT,
                glow2 = Color.argb(85, 255, 59, 127),
                glow3 = Color.argb(88, 139, 92, 246),
                stickerBg = Color.parseColor("#FFE01B"),
                stickerFg = Color.parseColor("#0B0B0F"),
                heroTitle = Color.WHITE,
                heroSub = Color.parseColor("#C2C2D4"),
                heroNumber = Color.parseColor("#FFE01B"),
                cardFill = Color.argb(218, 20, 20, 28),
                cardStroke = Color.argb(46, 255, 255, 255),
                cardLabel = Color.parseColor("#FFE01B"),
                cardTitle = Color.WHITE,
                cardSub = Color.parseColor("#9C9CAE"),
                rankColor = Color.parseColor("#FFE01B"),
                footerText = Color.parseColor("#9898AA")
            )
            WrappedPosterStyle.YELLOW -> PosterPalette(
                bgColors = intArrayOf(
                    Color.parseColor("#FFE838"),
                    Color.parseColor("#FED42B"),
                    Color.parseColor("#FFAE00")
                ),
                glow1 = Color.argb(75, 255, 255, 255) to Color.TRANSPARENT,
                glow2 = Color.argb(85, 255, 118, 0),
                glow3 = Color.argb(65, 255, 59, 127),
                stickerBg = Color.parseColor("#0C0C10"),
                stickerFg = Color.parseColor("#FFE01B"),
                heroTitle = Color.parseColor("#0C0C10"),
                heroSub = Color.parseColor("#352802"),
                heroNumber = Color.parseColor("#0C0C10"),
                cardFill = Color.argb(238, 16, 16, 22),
                cardStroke = Color.argb(75, 255, 255, 255),
                cardLabel = Color.parseColor("#FFE01B"),
                cardTitle = Color.WHITE,
                cardSub = Color.parseColor("#A7A7B8"),
                rankColor = Color.parseColor("#FFE01B"),
                footerText = Color.parseColor("#2A2102")
            )
            WrappedPosterStyle.NEON -> PosterPalette(
                bgColors = intArrayOf(
                    Color.parseColor("#18082E"),
                    Color.parseColor("#0E0A22"),
                    Color.parseColor("#060712")
                ),
                glow1 = Color.argb(80, 184, 255, 60) to Color.TRANSPARENT,
                glow2 = Color.argb(95, 255, 46, 136),
                glow3 = Color.argb(85, 0, 212, 255),
                stickerBg = Color.parseColor("#B8FF3C"),
                stickerFg = Color.parseColor("#090C12"),
                heroTitle = Color.WHITE,
                heroSub = Color.parseColor("#BDD0EA"),
                heroNumber = Color.parseColor("#B8FF3C"),
                cardFill = Color.argb(215, 16, 15, 32),
                cardStroke = Color.argb(75, 0, 212, 255),
                cardLabel = Color.parseColor("#B8FF3C"),
                cardTitle = Color.WHITE,
                cardSub = Color.parseColor("#9CB0CD"),
                rankColor = Color.parseColor("#00D4FF"),
                footerText = Color.parseColor("#9FB0CC")
            )
        }
    }

    private fun renderStoryPoster(
        report: PeriodReport,
        cacheDir: File,
        posterStyle: WrappedPosterStyle
    ): Bitmap {
        val width = 1080
        val height = 1920
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val pal = paletteFor(posterStyle)

        // Base gradient backdrop
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, 0f, width.toFloat(), height.toFloat(),
                pal.bgColors,
                null,
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), bgPaint)

        // Layered Yandex Music fluid mesh glows + flowing aurora wave ribbons
        drawRadialGlow(canvas, width * 0.20f, height * 0.14f, 540f, pal.glow1.first)
        drawRadialGlow(canvas, width * 0.88f, height * 0.44f, 580f, pal.glow2)
        drawRadialGlow(canvas, width * 0.22f, height * 0.86f, 520f, pal.glow3)
        val wavePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.style = Paint.Style.STROKE
            strokeWidth = 3f
            color = Color.argb(46, Color.red(pal.heroNumber), Color.green(pal.heroNumber), Color.blue(pal.heroNumber))
        }
        for (i in 0..2) {
            val yBase = 410f + i * 540f
            val wp = Path().apply {
                moveTo(-40f, yBase)
                cubicTo(width * 0.30f, yBase - 90f, width * 0.70f, yBase + 90f, width + 40f, yBase - 35f)
            }
            canvas.drawPath(wp, wavePaint)
        }

        val pad = 72f
        val contentWidth = width - pad * 2f

        // Editorial tilted Yandex sticker pill
        val stickerLabel = "РАСПАКОВКА • ${report.periodLabel.uppercase()}"
        val stickerTextPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = pal.stickerFg
            textSize = 27f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val stW = stickerTextPaint.measureText(stickerLabel) + 56f
        canvas.save()
        canvas.rotate(-2.4f, pad + stW / 2f, 118f)
        val stPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = pal.stickerBg }
        canvas.drawRoundRect(RectF(pad, 88f, pad + stW, 148f), 30f, 30f, stPaint)
        canvas.drawText(stickerLabel, pad + 28f, 127f, stickerTextPaint)
        canvas.restore()

        // Top hero artwork collage on right (Artist circle + tilted Track cover)
        val topArtist = report.topArtists.firstOrNull()
        val topTrack = report.topTracks.firstOrNull()
        val artistBmp = loadCachedBitmapSync(cacheDir, topArtist?.imageUrl)
        val trackBmp = loadCachedBitmapSync(cacheDir, topTrack?.coverUrl ?: topTrack?.artistImageUrl)

        if (trackBmp != null) {
            canvas.save()
            canvas.rotate(6f, width - pad - 72f, 292f)
            val trRect = RectF(width - pad - 144f, 220f, width - pad, 364f)
            drawClippedBitmap(canvas, trackBmp, trRect, isCircle = false, cornerRadius = 22f)
            val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb(120, 255, 255, 255)
                this.style = Paint.Style.STROKE
                strokeWidth = 3f
            }
            canvas.drawRoundRect(trRect, 22f, 22f, ringPaint)
            canvas.restore()
        }
        if (artistBmp != null) {
            val artRect = RectF(width - pad - 266f, 200f, width - pad - 110f, 356f)
            drawClippedBitmap(canvas, artistBmp, artRect, isCircle = true)
            val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = pal.stickerBg
                this.style = Paint.Style.STROKE
                strokeWidth = 5f
            }
            canvas.drawOval(artRect, ringPaint)
        }

        // Giant hero readout on left
        val heroMaxWidth = if (artistBmp != null || trackBmp != null) contentWidth - 290f else contentWidth
        val bigNumberPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = pal.heroNumber
            textSize = 128f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        canvas.drawText("${report.totalMinutes}", pad, 294f, bigNumberPaint)

        val unitPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = pal.heroTitle
            textSize = 44f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        canvas.drawText(
            TextUtils.ellipsize("минут на волне", unitPaint, heroMaxWidth, TextUtils.TruncateAt.END).toString(),
            pad,
            352f,
            unitPaint
        )

        val subPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = pal.heroSub
            textSize = 30f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        canvas.drawText(
            "${report.totalPlays} прослуш. • ${report.uniqueArtists} артистов • серия ${report.streakDays} дн.",
            pad,
            428f,
            subPaint
        )

        val cardPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = pal.cardFill }
        val cardStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = pal.cardStroke
            this.style = Paint.Style.STROKE
            strokeWidth = 2f
        }
        val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = pal.cardLabel
            textSize = 25f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }

        // Persona + Genre Color DNA Card
        val personaRect = RectF(pad, 472f, width - pad, 700f)
        canvas.drawRoundRect(personaRect, 36f, 36f, cardPaint)
        canvas.drawRoundRect(personaRect, 36f, 36f, cardStroke)

        canvas.drawText("МУЗЫКАЛЬНЫЙ ХАРАКТЕР И ДНК", pad + 36f, 524f, labelPaint)
        val personaTitle = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = pal.cardTitle
            textSize = 44f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        canvas.drawText(
            TextUtils.ellipsize(report.persona.title, personaTitle, contentWidth - 72f, TextUtils.TruncateAt.END).toString(),
            pad + 36f,
            582f,
            personaTitle
        )

        // Proportional Genre DNA bar
        val dnaLeft = pad + 36f
        val dnaRight = width - pad - 36f
        val dnaTop = 612f
        val dnaBottom = 632f
        val dnaWidth = dnaRight - dnaLeft
        val genres = report.genreStats.take(5)
        if (genres.isNotEmpty()) {
            val totalWeight = genres.sumOf { it.listenedMinutes.coerceAtLeast(1) }.toFloat()
            val barPath = Path().apply {
                addRoundRect(RectF(dnaLeft, dnaTop, dnaRight, dnaBottom), 10f, 10f, Path.Direction.CW)
            }
            canvas.save()
            canvas.clipPath(barPath)
            var curX = dnaLeft
            for (g in genres) {
                val segW = (g.listenedMinutes.coerceAtLeast(1) / totalWeight) * dnaWidth
                val segPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = g.colorHex.toInt() }
                canvas.drawRect(curX, dnaTop, curX + segW + 1f, dnaBottom, segPaint)
                curX += segW
            }
            canvas.restore()

            val dnaSummary = genres.take(3).joinToString("  •  ") { "${it.genre} ${it.sharePercent}%" }
            val dnaTextPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = pal.cardSub
                textSize = 26f
            }
            canvas.drawText(
                TextUtils.ellipsize(dnaSummary, dnaTextPaint, dnaWidth, TextUtils.TruncateAt.END).toString(),
                dnaLeft,
                674f,
                dnaTextPaint
            )
        }

        // Shared row typography
        val rowTitlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = pal.cardTitle
            textSize = 34f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val rowSubPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = pal.cardSub
            textSize = 27f
        }
        val rankPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = pal.rankColor
            textSize = 35f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }

        // Top 5 Artists Card
        val artistsRect = RectF(pad, 724f, width - pad, 1204f)
        canvas.drawRoundRect(artistsRect, 36f, 36f, cardPaint)
        canvas.drawRoundRect(artistsRect, 36f, 36f, cardStroke)
        canvas.drawText("ТОП-5 ИСПОЛНИТЕЛЕЙ", pad + 36f, 780f, labelPaint)

        for ((index, artist) in report.topArtists.take(5).withIndex()) {
            val cy = 838f + index * 76f
            val y = cy + 12f
            canvas.drawText("${index + 1}", pad + 38f, y, rankPaint)
            val avatarBmp = loadCachedBitmapSync(cacheDir, artist.imageUrl)
            val textX = if (avatarBmp != null) {
                drawClippedBitmap(canvas, avatarBmp, RectF(pad + 84f, cy - 26f, pad + 136f, cy + 26f), isCircle = true)
                pad + 154f
            } else {
                pad + 96f
            }
            val rightText = "${artist.playCount}× • ${artist.listenedMinutes} м"
            val rightW = rowSubPaint.measureText(rightText)
            val name = TextUtils.ellipsize(
                artist.artistName,
                rowTitlePaint,
                (width - pad - 36f - rightW - 20f - textX).coerceAtLeast(120f),
                TextUtils.TruncateAt.END
            ).toString()
            canvas.drawText(name, textX, y, rowTitlePaint)
            canvas.drawText(rightText, width - pad - 36f - rightW, y, rowSubPaint)
        }

        // Top 5 Tracks Card
        val tracksRect = RectF(pad, 1228f, width - pad, 1708f)
        canvas.drawRoundRect(tracksRect, 36f, 36f, cardPaint)
        canvas.drawRoundRect(tracksRect, 36f, 36f, cardStroke)
        canvas.drawText("ТОП-5 ТРЕКОВ", pad + 36f, 1284f, labelPaint)

        for ((index, track) in report.topTracks.take(5).withIndex()) {
            val cy = 1342f + index * 76f
            val y = cy + 12f
            canvas.drawText("${index + 1}", pad + 38f, y, rankPaint)
            val coverBmp = loadCachedBitmapSync(cacheDir, track.coverUrl ?: track.artistImageUrl)
            val textX = if (coverBmp != null) {
                drawClippedBitmap(canvas, coverBmp, RectF(pad + 84f, cy - 26f, pad + 136f, cy + 26f), isCircle = false)
                pad + 154f
            } else {
                pad + 96f
            }
            val rightText = "${track.playCount}×"
            val rightW = rowSubPaint.measureText(rightText)
            val label = "${track.title} — ${track.artistName}"
            val ellipsized = TextUtils.ellipsize(
                label,
                rowTitlePaint,
                (width - pad - 36f - rightW - 20f - textX).coerceAtLeast(120f),
                TextUtils.TruncateAt.END
            ).toString()
            canvas.drawText(ellipsized, textX, y, rowTitlePaint)
            canvas.drawText(rightText, width - pad - 36f - rightW, y, rowSubPaint)
        }

        // Footer with drawn 5-bar wave emblem + mini sound-wave barcode
        drawWaveEmblemMark(canvas, pad, 1784f)
        val footerPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = pal.footerText
            textSize = 29f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        canvas.drawText("ТГ Волна • Итоги Telegram", pad + 68f, 1814f, footerPaint)
        val rightTag = report.periodLabel
        val bw = footerPaint.measureText(rightTag)
        canvas.drawText(rightTag, width - pad - bw, 1814f, footerPaint)
        val barcodePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(120, Color.red(pal.footerText), Color.green(pal.footerText), Color.blue(pal.footerText))
        }
        val bcSeed = report.totalMinutes + report.totalPlays * 7
        for (i in 0 until 28) {
            val h = 10f + (kotlin.math.abs(kotlin.math.sin((bcSeed + i * 29) * 1.13)) * 22f).toFloat()
            val bx = pad + i * 11f
            canvas.drawRoundRect(RectF(bx, 1862f - h / 2f, bx + 5f, 1862f + h / 2f), 2.5f, 2.5f, barcodePaint)
        }

        return bitmap
    }

    private fun drawRadialGlow(canvas: Canvas, cx: Float, cy: Float, radius: Float, centerColor: Int) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                cx, cy, radius,
                intArrayOf(centerColor, Color.TRANSPARENT),
                null,
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawCircle(cx, cy, radius, paint)
    }

    private fun drawWaveEmblemMark(canvas: Canvas, leftX: Float, topY: Float) {
        val heights = floatArrayOf(18f, 34f, 48f, 30f, 20f)
        val barW = 7f
        val gap = 4f
        val maxH = 48f
        val totalW = heights.size * barW + (heights.size - 1) * gap
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                leftX, topY, leftX + totalW, topY + maxH,
                intArrayOf(
                    Color.parseColor("#FFE01B"),
                    Color.parseColor("#FF5A5F"),
                    Color.parseColor("#9B51E0"),
                    Color.parseColor("#2AABEE")
                ),
                null,
                Shader.TileMode.CLAMP
            )
        }
        for (i in heights.indices) {
            val h = heights[i]
            val x = leftX + i * (barW + gap)
            val y = topY + (maxH - h) / 2f
            canvas.drawRoundRect(RectF(x, y, x + barW, y + h), 3.5f, 3.5f, paint)
        }
    }

    private fun drawClippedBitmap(
        canvas: Canvas,
        bmp: Bitmap,
        dest: RectF,
        isCircle: Boolean,
        cornerRadius: Float = 10f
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
            path.addRoundRect(dest, cornerRadius, cornerRadius, Path.Direction.CW)
        }
        canvas.clipPath(path)
        canvas.drawBitmap(bmp, src, dest, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
        canvas.restore()
    }
}
