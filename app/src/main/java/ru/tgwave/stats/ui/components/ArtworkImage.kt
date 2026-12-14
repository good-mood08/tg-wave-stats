package ru.tgwave.stats.ui.components

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color as AndroidColor
import android.net.Uri
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import ru.tgwave.stats.ui.theme.YandexColors
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import kotlin.math.abs

private object ArtworkMemoryCache {
    private val cache = object : LruCache<String, ImageBitmap>(80) {}
    fun get(key: String): ImageBitmap? = cache.get(key)
    fun put(key: String, bmp: ImageBitmap) {
        cache.put(key, bmp)
    }
}

private val gradientPairs = listOf(
    Color(0xFFFED42B) to Color(0xFFFF6B35),
    Color(0xFFFF4D6D) to Color(0xFF7B61FF),
    Color(0xFF00D2FF) to Color(0xFF7B61FF),
    Color(0xFF00E5A3) to Color(0xFF0099FF),
    Color(0xFFC77DFF) to Color(0xFFFF4D6D),
    Color(0xFFFF9F1C) to Color(0xFFE71D36)
)

@Composable
fun ArtworkImage(
    imageUrl: String?,
    fallbackTitle: String,
    modifier: Modifier = Modifier,
    isCircle: Boolean = false,
    cornerRadius: Dp = 14.dp,
    directBitmap: Bitmap? = null,
    onBitmapLoaded: ((ImageBitmap) -> Unit)? = null,
    expandable: Boolean = false,
    expandTitle: String = fallbackTitle,
    expandSubtitle: String? = null
) {
    val context = LocalContext.current
    val openFullscreen = LocalArtworkViewer.current
    val shape = if (isCircle) CircleShape else RoundedCornerShape(cornerRadius)
    var loadedBitmap by remember(imageUrl) {
        mutableStateOf(imageUrl?.let { ArtworkMemoryCache.get(it) })
    }

    LaunchedEffect(imageUrl) {
        if (!imageUrl.isNullOrBlank() && loadedBitmap == null) {
            val loaded = loadImageBitmap(imageUrl, context.cacheDir)
            if (loaded != null) {
                ArtworkMemoryCache.put(imageUrl, loaded)
                loadedBitmap = loaded
            }
        }
    }

    val shownBitmap = remember(directBitmap, loadedBitmap) {
        loadedBitmap ?: directBitmap?.asImageBitmap()
    }

    LaunchedEffect(shownBitmap) {
        if (shownBitmap != null) {
            onBitmapLoaded?.invoke(shownBitmap)
        }
    }

    val pair = remember(fallbackTitle) {
        val idx = abs(fallbackTitle.hashCode()) % gradientPairs.size
        gradientPairs[idx]
    }
    val initials = remember(fallbackTitle) {
        fallbackTitle.trim()
            .split(' ')
            .filter { it.isNotBlank() }
            .take(2)
            .joinToString("") { it.first().uppercaseChar().toString() }
            .ifEmpty { "♪" }
    }

    Box(
        modifier = modifier
            .clip(shape)
            .background(Brush.linearGradient(listOf(pair.first, pair.second)))
            .then(
                if (expandable && shownBitmap != null) {
                    Modifier.clickable {
                        openFullscreen(
                            FullscreenArtworkRequest(
                                imageUrl = imageUrl,
                                directBitmap = directBitmap,
                                title = expandTitle,
                                subtitle = expandSubtitle,
                                isArtistPortrait = isCircle
                            )
                        )
                    }
                } else {
                    Modifier
                }
            ),
        contentAlignment = Alignment.Center
    ) {
        if (shownBitmap != null) {
            Image(
                bitmap = shownBitmap,
                contentDescription = fallbackTitle,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Text(
                text = initials,
                color = Color.White,
                fontWeight = FontWeight.ExtraBold,
                fontSize = 15.sp
            )
        }
    }
}

suspend fun extractVibrantCoverColors(
    imageBitmap: ImageBitmap,
    fallbackPrimary: Color = YandexColors.Yellow,
    fallbackSecondary: Color = YandexColors.WavePink
): Pair<Color, Color> = withContext(Dispatchers.Default) {
    try {
        val raw = imageBitmap.asAndroidBitmap()
        val bmp = if (raw.config == Bitmap.Config.HARDWARE) {
            raw.copy(Bitmap.Config.ARGB_8888, false)
        } else {
            raw
        }
        val w = bmp.width
        val h = bmp.height
        if (w <= 4 || h <= 4) return@withContext fallbackPrimary to fallbackSecondary

        data class Sample(val hue: Float, val sat: Float, val value: Float, val score: Float)
        val samples = mutableListOf<Sample>()
        val hsv = FloatArray(3)

        for (gx in 0 until 8) {
            for (gy in 0 until 8) {
                val px = ((0.10f + 0.80f * (gx / 7f)) * (w - 1)).toInt().coerceIn(0, w - 1)
                val py = ((0.10f + 0.80f * (gy / 7f)) * (h - 1)).toInt().coerceIn(0, h - 1)
                val pixel = bmp.getPixel(px, py)
                if (AndroidColor.alpha(pixel) < 128) continue
                AndroidColor.colorToHSV(pixel, hsv)
                val s = hsv[1]
                val v = hsv[2]
                if (s >= 0.16f && v >= 0.16f) {
                    val score = s * (0.4f + 0.6f * v)
                    samples.add(Sample(hsv[0], s, v, score))
                }
            }
        }
        if (bmp !== raw) {
            bmp.recycle()
        }
        if (samples.isEmpty()) return@withContext fallbackPrimary to fallbackSecondary

        val best = samples.maxBy { it.score }
        val primaryInt = AndroidColor.HSVToColor(
            floatArrayOf(best.hue, best.sat.coerceIn(0.62f, 0.92f), best.value.coerceIn(0.78f, 0.96f))
        )

        val secondarySample = samples
            .filter { cand ->
                val diff = abs(cand.hue - best.hue)
                minOf(diff, 360f - diff) >= 32f
            }
            .maxByOrNull { it.score }

        val secondaryInt = if (secondarySample != null) {
            AndroidColor.HSVToColor(
                floatArrayOf(
                    secondarySample.hue,
                    secondarySample.sat.coerceIn(0.60f, 0.90f),
                    secondarySample.value.coerceIn(0.75f, 0.94f)
                )
            )
        } else {
            AndroidColor.HSVToColor(floatArrayOf((best.hue + 48f) % 360f, 0.75f, 0.88f))
        }

        Color(primaryInt) to Color(secondaryInt)
    } catch (_: Throwable) {
        fallbackPrimary to fallbackSecondary
    }
}

fun loadCachedBitmapSync(cacheDir: File, imageUrl: String?): Bitmap? {
    if (imageUrl.isNullOrBlank()) return null
    return try {
        val raw = when {
            imageUrl.startsWith("file:", ignoreCase = true) -> {
                val path = Uri.parse(imageUrl).path ?: return null
                val file = File(path)
                if (file.exists()) BitmapFactory.decodeFile(file.absolutePath) else null
            }
            imageUrl.startsWith("http", ignoreCase = true) -> {
                val file = File(File(cacheDir, "http_artwork"), "cover_${imageUrl.hashCode()}.img")
                if (file.exists() && file.length() > 256L) BitmapFactory.decodeFile(file.absolutePath) else null
            }
            else -> null
        } ?: return null

        if (raw.config == Bitmap.Config.HARDWARE) {
            raw.copy(Bitmap.Config.ARGB_8888, false)
        } else {
            raw
        }
    } catch (_: Throwable) {
        null
    }
}

internal suspend fun loadImageBitmap(source: String, cacheDir: File): ImageBitmap? = withContext(Dispatchers.IO) {
    try {
        if (source.startsWith("file:", ignoreCase = true)) {
            val path = Uri.parse(source).path ?: return@withContext null
            val file = File(path)
            if (!file.exists()) return@withContext null
            BitmapFactory.decodeFile(file.absolutePath)?.asImageBitmap()
        } else if (source.startsWith("http", ignoreCase = true)) {
            val dir = File(cacheDir, "http_artwork")
            if (!dir.exists()) dir.mkdirs()
            val cachedFile = File(dir, "cover_${source.hashCode()}.img")
            if (cachedFile.exists() && cachedFile.length() > 256L) {
                BitmapFactory.decodeFile(cachedFile.absolutePath)?.asImageBitmap()?.let { return@withContext it }
            }

            val conn = (URL(source).openConnection() as? HttpURLConnection) ?: return@withContext null
            try {
                conn.connectTimeout = 5000
                conn.readTimeout = 5000
                conn.setRequestProperty("User-Agent", "TGWaveAndroid/1.0")
                if (conn.responseCode !in 200..299) return@withContext null
                val bytes = conn.inputStream.use { it.readBytes() }
                if (bytes.size <= 256) return@withContext null
                val tmp = File(dir, "tmp_${source.hashCode()}.img")
                tmp.writeBytes(bytes)
                tmp.renameTo(cachedFile)
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
            } finally {
                conn.disconnect()
            }
        } else {
            null
        }
    } catch (_: Throwable) {
        null
    }
}
