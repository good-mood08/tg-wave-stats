package ru.tgwave.stats.share

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.os.Build
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import ru.tgwave.stats.ui.components.loadCachedBitmapSync
import java.io.File
import java.io.FileOutputStream

object LyricQuoteExporter {

    suspend fun shareQuoteCard(
        context: Context,
        title: String,
        artist: String,
        coverUrl: String?,
        directBitmap: Bitmap?,
        lines: List<String>
    ) {
        val safeLines = lines.map { it.trim() }.filter { it.isNotBlank() }.ifEmpty { listOf(title) }
        val file = runCatching {
            withContext(Dispatchers.IO) {
                val bmp = renderQuoteBitmap(
                    context = context,
                    title = title,
                    artist = artist,
                    coverUrl = coverUrl,
                    directBitmap = directBitmap,
                    lines = safeLines.take(5)
                )
                val outDir = File(context.cacheDir, "shared_reports").apply { mkdirs() }
                val outFile = File(outDir, "shared_quote.png")
                FileOutputStream(outFile).use { out ->
                    bmp.compress(Bitmap.CompressFormat.PNG, 95, out)
                }
                bmp.recycle()
                outFile
            }
        }.getOrNull() ?: return

        runCatching {
            val uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                file
            )
            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                type = "image/png"
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_TEXT, "«${safeLines.joinToString(" / ")}» — $artist, $title")
                clipData = ClipData.newRawUri("quote", uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            val chooser = Intent.createChooser(shareIntent, "Поделиться цитатой").apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(chooser)
        }
    }

    private fun renderQuoteBitmap(
        context: Context,
        title: String,
        artist: String,
        coverUrl: String?,
        directBitmap: Bitmap?,
        lines: List<String>
    ): Bitmap {
        val w = 1080
        val h = 1350
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)

        val rawCover = runCatching { loadCachedBitmapSync(context.cacheDir, coverUrl) }.getOrNull() ?: directBitmap
        val coverBmp = rawCover?.takeIf { !it.isRecycled }?.let { bmpCandidate ->
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && bmpCandidate.config == Bitmap.Config.HARDWARE) {
                runCatching { bmpCandidate.copy(Bitmap.Config.ARGB_8888, false) }.getOrNull()
            } else {
                bmpCandidate
            }
        }

        // Ambient tinted background derived from cover
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, 0f, w.toFloat(), h.toFloat(),
                intArrayOf(Color.parseColor("#241B3A"), Color.parseColor("#0F0F15"), Color.parseColor("#09090C")),
                floatArrayOf(0f, 0.55f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), bgPaint)

        if (coverBmp != null) {
            val coverScaled = Bitmap.createScaledBitmap(coverBmp, w, h, true)
            val tintPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { alpha = 78 }
            canvas.drawBitmap(coverScaled, 0f, 0f, tintPaint)
            if (coverScaled !== coverBmp) coverScaled.recycle()

            val scrimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = LinearGradient(
                    0f, 0f, 0f, h.toFloat(),
                    intArrayOf(Color.argb(175, 10, 10, 16), Color.argb(215, 9, 9, 14), Color.argb(245, 7, 7, 10)),
                    floatArrayOf(0f, 0.55f, 1f),
                    Shader.TileMode.CLAMP
                )
            }
            canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), scrimPaint)
        }

        // Yellow accent mark top-left
        val accentPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#FED42B")
        }
        canvas.drawRoundRect(RectF(84f, 110f, 168f, 122f), 6f, 6f, accentPaint)

        // Quote text (centered vertically in upper 70%)
        val quoteText = lines.joinToString("\n")
        val textPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = when {
                quoteText.length > 180 -> 50f
                quoteText.length > 110 -> 58f
                else -> 66f
            }
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val textWidth = w - 168
        val layout = StaticLayout.Builder.obtain(quoteText, 0, quoteText.length, textPaint, textWidth)
            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
            .setLineSpacing(14f, 1.05f)
            .build()
        val topY = (200f + (760f - layout.height) * 0.42f).coerceAtLeast(180f)
        canvas.save()
        canvas.translate(84f, topY)
        layout.draw(canvas)
        canvas.restore()

        // Divider above footer
        val dividerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(46, 255, 255, 255)
            strokeWidth = 2f
        }
        canvas.drawLine(84f, 1120f, w - 84f, 1120f, dividerPaint)

        // Footer mini cover
        val coverRect = RectF(84f, 1160f, 204f, 1280f)
        if (coverBmp != null) {
            val clipPath = Path().apply { addRoundRect(coverRect, 20f, 20f, Path.Direction.CW) }
            canvas.save()
            canvas.clipPath(clipPath)
            canvas.drawBitmap(coverBmp, null, coverRect, Paint(Paint.FILTER_BITMAP_FLAG))
            canvas.restore()
        } else {
            canvas.drawRoundRect(coverRect, 20f, 20f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#2A2A34") })
        }

        val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 36f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val artistPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(190, 255, 255, 255)
            textSize = 28f
        }
        canvas.drawText(title.take(28), 232f, 1212f, titlePaint)
        canvas.drawText(artist.take(32), 232f, 1256f, artistPaint)

        val badgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#FED42B")
            textSize = 24f
            textAlign = Paint.Align.RIGHT
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        canvas.drawText("ТГ Волна", w - 84f, 1230f, badgePaint)

        return bmp
    }
}
