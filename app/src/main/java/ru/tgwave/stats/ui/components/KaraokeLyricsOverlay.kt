package ru.tgwave.stats.ui.components

import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import ru.tgwave.stats.data.LyricLine
import ru.tgwave.stats.data.LyricsRepository
import ru.tgwave.stats.data.TrackLyrics
import ru.tgwave.stats.domain.LiveNowPlaying
import ru.tgwave.stats.ui.audio.BeatFrame
import ru.tgwave.stats.ui.theme.YandexColors
import java.net.URLEncoder
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun KaraokeLyricsOverlay(
    title: String,
    artist: String,
    coverUrl: String?,
    directBitmap: Bitmap?,
    isLiveTrack: Boolean,
    liveNowPlaying: LiveNowPlaying?,
    beat: BeatFrame,
    lyrics: TrackLyrics?,
    isLoading: Boolean,
    errorMessage: String?,
    syllableHighlightEnabled: Boolean = false,
    translatedLines: List<String>? = null,
    showTranslation: Boolean = false,
    isTranslating: Boolean = false,
    onToggleTranslation: () -> Unit = {},
    onSeekTo: (Long) -> Unit,
    onTogglePlayPause: () -> Unit = {},
    onSkipPrevious: () -> Unit = {},
    onSkipNext: () -> Unit = {},
    onShareQuote: (List<String>) -> Unit = {},
    onOpenRecognitionAssistant: () -> Unit = {},
    onPasteCustomLyrics: (String) -> Unit = {},
    onRetry: () -> Unit,
    onClose: () -> Unit
) {
    val coroutineScope = rememberCoroutineScope()
    val context = LocalContext.current

    var rawColors by remember(artist, title) {
        mutableStateOf(Color(0xFF3A295F) to Color(0xFF14111E))
    }
    val primaryColor by animateColorAsState(rawColors.first, tween(900), label = "karaokePrimary")
    val secondaryColor by animateColorAsState(rawColors.second, tween(900), label = "karaokeSecondary")

    var quoteMode by remember(artist, title) { mutableStateOf(false) }
    val selectedQuoteIndices = remember(artist, title) { mutableStateListOf<Int>() }

    val isPlaying = isLiveTrack && liveNowPlaying?.isPlaying == true
    val durMs = if (isLiveTrack) (liveNowPlaying?.durationMs ?: 0L) else 0L
    val outputLatencyMs = remember(artist, title, isPlaying) { detectOutputLatencyMs(context) }

    // Smooth 60fps interpolated position reading (pos, ts, speed) atomically from the same snapshot
    val livePosInput = liveNowPlaying?.positionMs ?: 0L
    val serviceTs = liveNowPlaying?.positionTimestampElapsedMs ?: 0L
    val speed = (liveNowPlaying?.playbackSpeed ?: 1f).coerceAtLeast(0f)
    val latestClock by rememberUpdatedState(Triple(livePosInput, serviceTs, speed))
    val latestDurMs by rememberUpdatedState(durMs)

    var smoothPosMs by remember(artist, title) { mutableLongStateOf(livePosInput) }
    LaunchedEffect(isPlaying, artist, title) {
        if (!isPlaying) {
            smoothPosMs = latestClock.first
            return@LaunchedEffect
        }
        while (true) {
            kotlinx.coroutines.delay(33L)
            val (pos, ts, spd) = latestClock
            val maxDur = latestDurMs
            val delta = if (ts > 0L) (SystemClock.elapsedRealtime() - ts).coerceIn(0L, 1_200L) else 0L
            val next = pos + (delta * spd).toLong()
            smoothPosMs = if (maxDur > 0L) next.coerceIn(0L, maxDur) else next
        }
    }

    val hasAnyLines = lyrics != null && (lyrics.syncedLines.isNotEmpty() || lyrics.plainLines.isNotEmpty())
    val hasSyncedLines = lyrics != null && lyrics.syncedLines.isNotEmpty()
    val canTranslate = remember(lyrics) { LyricsRepository.needsRussianTranslation(lyrics) }
    val effectivePosMs = (smoothPosMs - outputLatencyMs).coerceAtLeast(0L)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF07070B))
    ) {
        // Static blurred artwork layer (Skia caches static blur — zero per-frame blur pass)
        val stageTime = rememberContinuousTimeSec(active = true, seedFromWallClock = true, targetFps = 24)
        val vocalTime = rememberContinuousTimeSec(active = isPlaying, targetFps = 24)
        if (!coverUrl.isNullOrBlank() || directBitmap != null) {
            ArtworkImage(
                imageUrl = coverUrl,
                directBitmap = directBitmap,
                fallbackTitle = artist,
                cornerRadius = 0.dp,
                onBitmapLoaded = { bmp ->
                    coroutineScope.launch { rawColors = extractVibrantCoverColors(bmp) }
                },
                modifier = Modifier
                    .fillMaxSize()
                    .blur(24.dp)
                    .alpha(0.36f)
            )
        }
        // Soft diffused aurora clouds drawn OUTSIDE blur using radial gradients (frosted glass feel, 0 blur cost)
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val t = stageTime.value * 0.42f

            val c1x = w * (0.28f + 0.16f * sin(t.toDouble()).toFloat())
            val c1y = h * (0.30f + 0.08f * cos((t * 0.7f).toDouble()).toFloat())
            drawRect(
                brush = Brush.radialGradient(
                    colors = listOf(primaryColor.copy(alpha = 0.34f), Color.Transparent),
                    center = Offset(c1x, c1y),
                    radius = w * 0.85f
                )
            )
            val c2x = w * (0.74f - 0.16f * sin((t + 2.1f).toDouble()).toFloat())
            val c2y = h * (0.58f + 0.10f * sin((t * 0.8f).toDouble()).toFloat())
            drawRect(
                brush = Brush.radialGradient(
                    colors = listOf(secondaryColor.copy(alpha = 0.36f), Color.Transparent),
                    center = Offset(c2x, c2y),
                    radius = w * 0.90f
                )
            )
            val c3x = w * (0.48f + 0.18f * cos((t * 0.6f).toDouble()).toFloat())
            val c3y = h * (0.82f + 0.06f * sin((t + 1.2f).toDouble()).toFloat())
            drawRect(
                brush = Brush.radialGradient(
                    colors = listOf(YandexColors.Yellow.copy(alpha = 0.15f), Color.Transparent),
                    center = Offset(c3x, c3y),
                    radius = w * 0.75f
                )
            )
        }

        // Smoked frosted acrylic glass layer + subtle diagonal specular sheen + diffused motes + calm top scrim
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val t = stageTime.value * 0.38f

            // Smoked frosted-glass tint flattening behind-glass colors
            drawRect(
                brush = Brush.verticalGradient(
                    colorStops = arrayOf(
                        0.0f to Color(0xDA07070C),
                        0.26f to Color(0x9E0E0E17),
                        0.72f to Color(0xAE0B0B13),
                        1.0f to Color(0xEE06060A)
                    )
                )
            )

            // Diagonal frosted-glass reflection sheen
            drawRect(
                brush = Brush.linearGradient(
                    colorStops = arrayOf(
                        0.0f to Color.White.copy(alpha = 0.048f),
                        0.32f to Color.White.copy(alpha = 0.012f),
                        0.55f to Color.Transparent,
                        1.0f to Color.White.copy(alpha = 0.022f)
                    ),
                    start = Offset.Zero,
                    end = Offset(w, h)
                )
            )

            // Soft micro-bokeh motes behind glass (continuous phase, zero reset)
            val sparkSeeds = floatArrayOf(0.12f, 0.27f, 0.43f, 0.59f, 0.73f, 0.86f, 0.20f, 0.50f)
            sparkSeeds.forEachIndexed { idx, xFrac ->
                val speed = 0.045f + (idx % 3) * 0.018f
                val wrapped = (((idx * 0.21f + 0.30f) - t * speed) % 0.72f + 0.72f) % 0.72f
                val y = h * (0.24f + wrapped)
                val x = w * xFrac + sin((t * 1.1f + idx * 1.7f).toDouble()).toFloat() * 14.dp.toPx()
                val fade = sin((wrapped / 0.72f * PI)).toFloat().coerceIn(0f, 1f)
                val r = (3.5f + (idx % 3) * 2.2f).dp.toPx()
                val sCol = if (idx % 3 == 0) YandexColors.Yellow else primaryColor
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(sCol.copy(alpha = fade * 0.11f), Color.Transparent),
                        center = Offset(x, y),
                        radius = r * 2.4f
                    ),
                    radius = r * 2.4f,
                    center = Offset(x, y)
                )
            }

            // Steady dark top reading scrim so header never glares
            drawRect(
                brush = Brush.verticalGradient(
                    colorStops = arrayOf(
                        0.0f to Color(0xDC06060A),
                        0.18f to Color.Transparent
                    )
                )
            )
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            // Frosted dark-glass header card with spinning peeking vinyl
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp)
                    .clip(RoundedCornerShape(22.dp))
                    .background(Color(0x66101018))
                    .border(0.8.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(22.dp))
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Expanding acoustic vocal ripple rings around cover (seamless clock, distinct from vinyl!)
                Box(modifier = Modifier.size(54.dp), contentAlignment = Alignment.Center) {
                    if (isPlaying) {
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            val p0 = (vocalTime.value * 0.42f) % 1f
                            val p1 = (p0 + 0.5f) % 1f
                            val baseR = 19.dp.toPx()
                            val maxExtra = 9.dp.toPx()
                            listOf(p0, p1).forEach { p ->
                                drawCircle(
                                    color = YandexColors.Yellow.copy(alpha = (1f - p) * 0.55f),
                                    radius = baseR + p * maxExtra,
                                    style = Stroke(width = 1.5.dp.toPx())
                                )
                            }
                        }
                    }
                    ArtworkImage(
                        imageUrl = coverUrl,
                        directBitmap = directBitmap,
                        fallbackTitle = artist,
                        cornerRadius = 11.dp,
                        modifier = Modifier
                            .size(42.dp)
                            .border(
                                width = 1.dp,
                                color = if (isPlaying) YandexColors.Yellow.copy(alpha = 0.50f) else Color.White.copy(alpha = 0.18f),
                                shape = RoundedCornerShape(11.dp)
                            )
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        color = Color.White,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = if (quoteMode) "Выбери 1–4 строки для цитаты" else artist,
                        color = if (quoteMode) YandexColors.Yellow else Color.White.copy(alpha = 0.68f),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (hasAnyLines) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(if (quoteMode) YandexColors.Yellow else Color.White.copy(alpha = 0.12f))
                            .border(
                                width = 0.7.dp,
                                color = if (quoteMode) YandexColors.Yellow else Color.White.copy(alpha = 0.16f),
                                shape = RoundedCornerShape(50)
                            )
                            .clickable {
                                quoteMode = !quoteMode
                                if (!quoteMode) selectedQuoteIndices.clear()
                            }
                            .padding(horizontal = 12.dp, vertical = 7.dp)
                    ) {
                        Text(
                            text = if (quoteMode) "Готово" else "Цитата",
                            color = if (quoteMode) YandexColors.OnYellow else Color.White,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.12f))
                        .border(0.7.dp, Color.White.copy(alpha = 0.16f), CircleShape)
                        .clickable(onClick = onClose),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = AppIcons.Close,
                        contentDescription = "Закрыть",
                        tint = Color.White,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }

            // Compact sub-header bar: translation chip + find karaoke + manual recognition chip
            if (!isLoading && hasAnyLines && !quoteMode) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp)
                        .padding(bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (canTranslate) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .background(
                                        if (showTranslation) YandexColors.Yellow.copy(alpha = 0.22f)
                                        else Color.White.copy(alpha = 0.10f)
                                    )
                                    .border(
                                        0.7.dp,
                                        if (showTranslation) YandexColors.Yellow.copy(alpha = 0.65f)
                                        else Color.White.copy(alpha = 0.16f),
                                        RoundedCornerShape(50)
                                    )
                                    .clickable(enabled = !isTranslating, onClick = onToggleTranslation)
                                    .padding(horizontal = 10.dp, vertical = 4.dp)
                            ) {
                                if (isTranslating) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(10.dp),
                                        strokeWidth = 1.6.dp,
                                        color = YandexColors.Yellow
                                    )
                                }
                                Text(
                                    text = when {
                                        isTranslating -> "Переводим…"
                                        showTranslation -> "Перевод ✓"
                                        else -> "Перевести"
                                    },
                                    color = if (showTranslation || isTranslating) YandexColors.Yellow else Color.White.copy(alpha = 0.88f),
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                        if (!hasSyncedLines) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .background(YandexColors.Yellow.copy(alpha = 0.14f))
                                    .border(0.7.dp, YandexColors.Yellow.copy(alpha = 0.38f), RoundedCornerShape(50))
                                    .clickable(onClick = onRetry)
                                    .padding(horizontal = 9.dp, vertical = 4.dp)
                            ) {
                                Text(
                                    text = "Найти караоке ↻",
                                    color = YandexColors.Yellow,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(Color.White.copy(alpha = 0.07f))
                                .clickable(onClick = onOpenRecognitionAssistant)
                                .padding(horizontal = 9.dp, vertical = 4.dp)
                        ) {
                            Text(
                                text = "Не тот трек?",
                                color = Color.White.copy(alpha = 0.68f),
                                fontSize = 10.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }

            // Lyrics body
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                AnimatedContent(
                    targetState = Triple(artist, title, Triple(lyrics, isLoading, errorMessage)),
                    transitionSpec = { fadeIn(tween(260)) togetherWith fadeOut(tween(180)) },
                    label = "karaokeBody"
                ) { (_, _, payload) ->
                    val (shownLyrics, loading, err) = payload
                    when {
                        loading -> {
                            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(14.dp)
                                ) {
                                    CircularProgressIndicator(
                                        color = Color.White,
                                        strokeWidth = 3.dp,
                                        modifier = Modifier.size(34.dp)
                                    )
                                    Text(
                                        text = "Загружаем текст…",
                                        color = Color.White.copy(alpha = 0.80f),
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Medium
                                    )
                                }
                            }
                        }

                        shownLyrics?.isInstrumental == true -> {
                            Box(modifier = Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Text("♪", color = Color.White.copy(alpha = 0.85f), fontSize = 48.sp)
                                    Text("Инструментальный трек", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                                    Text(
                                        text = "Слов здесь нет — просто слушай музыку.",
                                        color = Color.White.copy(alpha = 0.65f),
                                        fontSize = 14.sp,
                                        textAlign = TextAlign.Center
                                    )
                                }
                            }
                        }

                        shownLyrics != null && shownLyrics.syncedLines.isNotEmpty() -> {
                            SyncedLyricsList(
                                lines = shownLyrics.syncedLines,
                                currentPosMs = effectivePosMs,
                                isLiveTrack = isLiveTrack,
                                isPlaying = isPlaying,
                                syllableHighlightEnabled = syllableHighlightEnabled,
                                translatedLines = if (showTranslation) translatedLines else null,
                                quoteMode = quoteMode,
                                selectedIndices = selectedQuoteIndices,
                                onEnterQuoteMode = { idx ->
                                    quoteMode = true
                                    if (!selectedQuoteIndices.contains(idx)) selectedQuoteIndices.add(idx)
                                },
                                onToggleQuoteIndex = { idx ->
                                    if (selectedQuoteIndices.contains(idx)) {
                                        selectedQuoteIndices.remove(idx)
                                    } else if (selectedQuoteIndices.size < 4) {
                                        selectedQuoteIndices.add(idx)
                                    }
                                },
                                onSeekTo = onSeekTo
                            )
                        }

                        shownLyrics != null && shownLyrics.plainLines.isNotEmpty() -> {
                            PlainLyricsList(
                                lines = shownLyrics.plainLines,
                                translatedLines = if (showTranslation) translatedLines else null,
                                quoteMode = quoteMode,
                                selectedIndices = selectedQuoteIndices,
                                onEnterQuoteMode = { idx ->
                                    quoteMode = true
                                    if (!selectedQuoteIndices.contains(idx)) selectedQuoteIndices.add(idx)
                                },
                                onToggleQuoteIndex = { idx ->
                                    if (selectedQuoteIndices.contains(idx)) {
                                        selectedQuoteIndices.remove(idx)
                                    } else if (selectedQuoteIndices.size < 4) {
                                        selectedQuoteIndices.add(idx)
                                    }
                                }
                            )
                        }

                        else -> {
                            val ctx = LocalContext.current
                            var pasteHint by remember(artist, title) { mutableStateOf<String?>(null) }
                            Box(modifier = Modifier.fillMaxSize().padding(horizontal = 24.dp, vertical = 28.dp), contentAlignment = Alignment.Center) {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Text(
                                        text = err ?: "Текст пока не найден",
                                        color = Color.White.copy(alpha = 0.90f),
                                        fontSize = 18.sp,
                                        fontWeight = FontWeight.Bold,
                                        textAlign = TextAlign.Center
                                    )
                                    Text(
                                        text = "Если файл назван криво — распознай трек. Если это редкий релиз — найди текст в сети и вставь из буфера (сохранится навсегда).",
                                        color = Color.White.copy(alpha = 0.62f),
                                        fontSize = 13.sp,
                                        lineHeight = 18.sp,
                                        textAlign = TextAlign.Center
                                    )
                                    Button(
                                        onClick = onOpenRecognitionAssistant,
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = YandexColors.Yellow,
                                            contentColor = YandexColors.OnYellow
                                        ),
                                        shape = RoundedCornerShape(50)
                                    ) {
                                        Text("Не тот трек? Распознать песню", fontWeight = FontWeight.Bold)
                                    }
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Button(
                                            onClick = {
                                                val query = URLEncoder.encode(
                                                    "${artist.takeUnless { it == "Неизвестный артист" }.orEmpty()} $title текст песни".trim(),
                                                    "UTF-8"
                                                )
                                                runCatching {
                                                    ctx.startActivity(
                                                        Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/search?q=$query"))
                                                    )
                                                }
                                            },
                                            colors = ButtonDefaults.buttonColors(
                                                containerColor = Color.White.copy(alpha = 0.16f),
                                                contentColor = Color.White
                                            ),
                                            shape = RoundedCornerShape(50),
                                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
                                        ) {
                                            Text("Найти текст в сети", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                        }
                                        Button(
                                            onClick = {
                                                val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                                val clipText = cm?.primaryClip?.getItemAt(0)?.coerceToText(ctx)?.toString()?.trim().orEmpty()
                                                if (clipText.length < 12) {
                                                    pasteHint = "Сначала скопируй текст песни (или LRC) в буфер"
                                                } else {
                                                    pasteHint = null
                                                    onPasteCustomLyrics(clipText)
                                                }
                                            },
                                            colors = ButtonDefaults.buttonColors(
                                                containerColor = Color.White.copy(alpha = 0.16f),
                                                contentColor = Color.White
                                            ),
                                            shape = RoundedCornerShape(50),
                                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
                                        ) {
                                            Text("Вставить из буфера", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                        }
                                    }
                                    if (!pasteHint.isNullOrBlank()) {
                                        Text(
                                            text = pasteHint!!,
                                            color = YandexColors.Yellow,
                                            fontSize = 12.sp,
                                            textAlign = TextAlign.Center
                                        )
                                    }
                                    Button(
                                        onClick = onRetry,
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = Color.White.copy(alpha = 0.08f),
                                            contentColor = Color.White.copy(alpha = 0.85f)
                                        ),
                                        shape = RoundedCornerShape(50),
                                        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 6.dp)
                                    ) {
                                        Text("Повторить", fontSize = 12.sp, fontWeight = FontWeight.Medium)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Bottom area: either Share Quote button OR Yandex Music tappable scrubber + playback controls
            if (quoteMode && selectedQuoteIndices.isNotEmpty() && lyrics != null) {
                val chosenTexts = selectedQuoteIndices.sorted().mapNotNull { idx ->
                    if (lyrics.syncedLines.isNotEmpty()) lyrics.syncedLines.getOrNull(idx)?.text
                    else lyrics.plainLines.getOrNull(idx)
                }.filter { it.isNotBlank() }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 14.dp)
                ) {
                    Button(
                        onClick = {
                            if (chosenTexts.isNotEmpty()) {
                                onShareQuote(chosenTexts)
                                quoteMode = false
                                selectedQuoteIndices.clear()
                            }
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = YandexColors.Yellow,
                            contentColor = YandexColors.OnYellow
                        ),
                        shape = RoundedCornerShape(50),
                        modifier = Modifier.fillMaxWidth().height(48.dp)
                    ) {
                        Text(
                            text = "Поделиться цитатой (${chosenTexts.size})",
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 14.sp
                        )
                    }
                }
            } else if (isLiveTrack) {
                val progress = if (durMs > 0L) (smoothPosMs.toFloat() / durMs.toFloat()).coerceIn(0f, 1f) else 0f
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp)
                        .clip(RoundedCornerShape(24.dp))
                        .background(Color(0x59101018))
                        .border(0.8.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(24.dp))
                        .padding(horizontal = 18.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(22.dp)
                            .pointerInput(durMs) {
                                if (durMs <= 0L) return@pointerInput
                                detectTapGestures { offset ->
                                    val fraction = (offset.x / size.width.toFloat()).coerceIn(0f, 1f)
                                    onSeekTo((fraction * durMs).toLong())
                                }
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Canvas(modifier = Modifier.fillMaxWidth().height(14.dp)) {
                            val cy = size.height / 2f
                            drawLine(
                                color = Color.White.copy(alpha = 0.18f),
                                start = Offset(0f, cy),
                                end = Offset(size.width, cy),
                                strokeWidth = 4.dp.toPx(),
                                cap = StrokeCap.Round
                            )
                            val fillX = size.width * progress
                            if (fillX > 0f) {
                                drawLine(
                                    brush = Brush.horizontalGradient(
                                        listOf(Color.White.copy(alpha = 0.85f), YandexColors.Yellow)
                                    ),
                                    start = Offset(0f, cy),
                                    end = Offset(fillX, cy),
                                    strokeWidth = 4.dp.toPx(),
                                    cap = StrokeCap.Round
                                )
                            }
                            drawCircle(
                                color = YandexColors.Yellow.copy(alpha = 0.30f),
                                radius = 7.dp.toPx(),
                                center = Offset(fillX.coerceIn(5.dp.toPx(), size.width - 5.dp.toPx()), cy)
                            )
                            drawCircle(
                                color = Color.White,
                                radius = 4.2.dp.toPx(),
                                center = Offset(fillX.coerceIn(5.dp.toPx(), size.width - 5.dp.toPx()), cy)
                            )
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = formatTrackTime(smoothPosMs),
                            color = Color.White.copy(alpha = 0.72f),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            style = LocalTextStyle.current.copy(fontFeatureSettings = "tnum")
                        )
                        Text(
                            text = if (durMs > 0L) formatTrackTime(durMs) else "—:—",
                            color = Color.White.copy(alpha = 0.72f),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            style = LocalTextStyle.current.copy(fontFeatureSettings = "tnum")
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(26.dp, Alignment.CenterHorizontally),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = 0.08f))
                                .clickable(onClick = onSkipPrevious),
                            contentAlignment = Alignment.Center
                        ) {
                            Text("⏮", color = Color.White.copy(alpha = 0.92f), fontSize = 19.sp)
                        }
                        Box(
                            modifier = Modifier
                                .size(54.dp)
                                .clip(CircleShape)
                                .background(Color.White)
                                .clickable(onClick = onTogglePlayPause),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = if (isPlaying) "❚❚" else "▶",
                                color = Color.Black,
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Black
                            )
                        }
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = 0.08f))
                                .clickable(onClick = onSkipNext),
                            contentAlignment = Alignment.Center
                        ) {
                            Text("⏭", color = Color.White.copy(alpha = 0.92f), fontSize = 19.sp)
                        }
                    }
                }
            } else {
                Spacer(modifier = Modifier.height(12.dp))
            }
        }
    }
}

private fun detectOutputLatencyMs(context: Context): Long = runCatching {
    val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return@runCatching 0L
    @Suppress("DEPRECATION")
    when {
        am.isBluetoothA2dpOn -> 120L
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && (
            am.communicationDevice?.type == AudioDeviceInfo.TYPE_BLE_HEADSET ||
                am.communicationDevice?.type == AudioDeviceInfo.TYPE_BLE_SPEAKER
            ) -> 60L
        else -> 0L
    }
}.getOrDefault(0L)

@Composable
private fun InterludeCountdown(remainingMs: Long) {
    val countdownDigit = when {
        remainingMs in 2_101L..3_150L -> 3
        remainingMs in 1_051L..2_100L -> 2
        remainingMs in 0L..1_050L -> 1
        else -> 0 // waiting > 3.15s -> show 4 waving dots
    }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(74.dp)
            .padding(vertical = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        AnimatedContent(
            targetState = countdownDigit,
            transitionSpec = {
                (fadeIn(tween(180)) + scaleIn(tween(180), initialScale = 0.84f)) togetherWith
                    (fadeOut(tween(150)) + scaleOut(tween(150), targetScale = 1.08f))
            },
            label = "ymInterlude"
        ) { digit ->
            if (digit == 0) {
                val waveTime = rememberContinuousTimeSec(active = true, targetFps = 30)
                Row(
                    horizontalArrangement = Arrangement.spacedBy(13.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    for (i in 0 until 4) {
                        Box(
                            modifier = Modifier
                                .size(10.dp)
                                .graphicsLayer {
                                    val phase = waveTime.value * 4.0f
                                    val s = (sin((phase - i * 0.85f).toDouble()).toFloat() + 1f) * 0.5f
                                    alpha = 0.24f + s * 0.54f
                                    translationY = -s * 4.dp.toPx()
                                }
                                .clip(CircleShape)
                                .background(Color.White)
                        )
                    }
                }
            } else {
                Text(
                    text = digit.toString(),
                    color = Color.White.copy(alpha = 0.72f),
                    fontSize = 36.sp,
                    fontWeight = FontWeight.Black,
                    style = LocalTextStyle.current.copy(fontFeatureSettings = "tnum"),
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SyncedLyricsList(
    lines: List<LyricLine>,
    currentPosMs: Long,
    isLiveTrack: Boolean,
    isPlaying: Boolean,
    syllableHighlightEnabled: Boolean,
    translatedLines: List<String>?,
    quoteMode: Boolean,
    selectedIndices: List<Int>,
    onEnterQuoteMode: (Int) -> Unit,
    onToggleQuoteIndex: (Int) -> Unit,
    onSeekTo: (Long) -> Unit
) {
    val listState = rememberLazyListState()
    val isUserDragging by listState.interactionSource.collectIsDraggedAsState()
    var lastUserScrollMs by remember { mutableLongStateOf(0L) }

    LaunchedEffect(isUserDragging) {
        if (isUserDragging) {
            lastUserScrollMs = SystemClock.elapsedRealtime()
        }
    }

    // Strict sync matched directly to compensated playback clock (never flip early)
    val activeIndex = remember(lines, currentPosMs, isLiveTrack) {
        if (!isLiveTrack) -1
        else lines.indexOfLast { it.timeMs <= currentPosMs }
    }

    val introRemainingMs = if (lines.isNotEmpty()) lines.first().timeMs - currentPosMs else 0L
    val showIntroCountdown = isLiveTrack && isPlaying && lines.isNotEmpty() && introRemainingMs > 150L && activeIndex < 0

    LaunchedEffect(activeIndex, quoteMode) {
        if (activeIndex < 0 || isUserDragging || quoteMode) return@LaunchedEffect
        val sinceUserScroll = SystemClock.elapsedRealtime() - lastUserScrollMs
        if (sinceUserScroll < 3_500L) return@LaunchedEffect
        listState.animateScrollToItem(index = activeIndex)
    }

    LazyColumn(
        state = listState,
        contentPadding = PaddingValues(start = 26.dp, end = 26.dp, top = 112.dp, bottom = 220.dp),
        verticalArrangement = Arrangement.spacedBy(30.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
            .drawWithContent {
                drawContent()
                drawRect(
                    brush = Brush.verticalGradient(
                        0.0f to Color.Transparent,
                        0.10f to Color.Black,
                        0.84f to Color.Black,
                        1.0f to Color.Transparent
                    ),
                    blendMode = BlendMode.DstIn
                )
            }
    ) {
        if (showIntroCountdown) {
            item(key = "intro_countdown") {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    InterludeCountdown(remainingMs = introRemainingMs)
                    Spacer(modifier = Modifier.height(10.dp))
                }
            }
        }
        itemsIndexed(
            items = lines,
            key = { idx, line -> "${line.timeMs}_$idx" }
        ) { idx, line ->
            val isActive = isLiveTrack && idx == activeIndex
            val isPast = isLiveTrack && activeIndex >= 0 && idx < activeIndex
            val isSelected = quoteMode && selectedIndices.contains(idx)

            val targetColor = when {
                isSelected -> Color.White
                quoteMode -> Color.White.copy(alpha = 0.46f)
                !isLiveTrack -> Color.White.copy(alpha = 0.88f)
                isActive -> Color.White
                isPast -> Color.White.copy(alpha = 0.24f)
                activeIndex >= 0 && idx == activeIndex + 1 -> Color.White.copy(alpha = 0.42f)
                activeIndex >= 0 && idx == activeIndex + 2 -> Color.White.copy(alpha = 0.26f)
                else -> Color.White.copy(alpha = 0.16f)
            }
            val color by animateColorAsState(targetColor, tween(180), label = "lyricColor")
            val scale by animateFloatAsState(
                targetValue = if (isActive && !quoteMode) 1.03f else 1.0f,
                animationSpec = spring(stiffness = Spring.StiffnessMedium),
                label = "lyricScale"
            )

            val nextLine = lines.getOrNull(idx + 1)
            val nextTimeMs = nextLine?.timeMs ?: (line.timeMs + 4_200L)
            val breakRemainingMs = if (nextLine != null) nextLine.timeMs - currentPosMs else 0L
            val showBreakCountdown = isActive && isPlaying && nextLine != null &&
                (nextLine.timeMs - line.timeMs > 4_500L) &&
                (currentPosMs - line.timeMs > 2_000L) &&
                (breakRemainingMs > 150L)

            val ruLine = translatedLines?.getOrNull(idx)?.trim()
                ?.takeIf { it.isNotBlank() && !it.equals(line.text.trim(), ignoreCase = true) }

            val itemModifier = Modifier
                .fillMaxWidth()
                .then(
                    if (isSelected) {
                        Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .background(YandexColors.Yellow.copy(alpha = 0.18f))
                            .border(1.dp, YandexColors.Yellow, RoundedCornerShape(12.dp))
                            .padding(horizontal = 10.dp, vertical = 6.dp)
                    } else {
                        Modifier.padding(vertical = 2.dp)
                    }
                )
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                    transformOrigin = TransformOrigin(0.5f, 0.5f)
                }
                .combinedClickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {
                        if (quoteMode) onToggleQuoteIndex(idx)
                        else if (isLiveTrack) onSeekTo(line.timeMs)
                    },
                    onLongClick = { onEnterQuoteMode(idx) }
                )

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.fillMaxWidth()
            ) {
                if (isActive && !quoteMode && isLiveTrack) {
                    if (syllableHighlightEnabled) {
                        WordSyncedLyricText(
                            line = line,
                            currentPosMs = currentPosMs,
                            nextLineTimeMs = nextTimeMs,
                            textAlign = TextAlign.Center,
                            modifier = itemModifier
                        )
                    } else {
                        Text(
                            text = line.text,
                            color = Color.White,
                            fontSize = 27.sp,
                            lineHeight = 34.sp,
                            fontWeight = FontWeight.ExtraBold,
                            textAlign = TextAlign.Center,
                            modifier = itemModifier
                        )
                    }
                } else {
                    Text(
                        text = line.text,
                        color = color,
                        fontSize = if (isActive && !quoteMode) 26.sp else 23.sp,
                        lineHeight = if (isActive && !quoteMode) 33.sp else 30.sp,
                        fontWeight = if ((isActive && !quoteMode) || isSelected) FontWeight.ExtraBold else FontWeight.Bold,
                        textAlign = TextAlign.Center,
                        modifier = itemModifier
                    )
                }
                if (ruLine != null) {
                    Text(
                        text = ruLine,
                        color = Color.White.copy(alpha = if (isActive && !quoteMode) 0.76f else 0.32f),
                        fontSize = 15.sp,
                        lineHeight = 20.sp,
                        fontWeight = FontWeight.Medium,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(top = 5.dp)
                    )
                }
                if (showBreakCountdown) {
                    Spacer(modifier = Modifier.height(18.dp))
                    InterludeCountdown(remainingMs = breakRemainingMs)
                }
            }
        }
    }
}

private data class SyllableChunk(
    val text: String,
    val wordIndex: Int,
    val weight: Float,
    val pauseAfterMs: Long = 0L
)

private val karaokeVowels = setOf(
    'а', 'е', 'ё', 'и', 'о', 'у', 'ы', 'э', 'ю', 'я',
    'a', 'e', 'i', 'o', 'u', 'y'
)

private fun splitWordIntoSyllables(wordWithSpace: String, wordIndex: Int): List<SyllableChunk> {
    val trailingSpaceStart = wordWithSpace.indexOfLast { !it.isWhitespace() } + 1
    val core = wordWithSpace.substring(0, trailingSpaceStart)
    val trailingSpace = wordWithSpace.substring(trailingSpaceStart)
    val pauseMs = when {
        core.endsWith(".") || core.endsWith("?") || core.endsWith("!") || core.endsWith("…") -> 280L
        core.endsWith("—") || core.endsWith("–") || core.endsWith(":") -> 220L
        core.endsWith(",") || core.endsWith(";") -> 180L
        else -> 0L
    }

    val vowelIndices = core.indices.filter { core[it].lowercaseChar() in karaokeVowels }
    if (vowelIndices.size <= 1) {
        val cleanLen = core.count { it.isLetterOrDigit() }
        val endsVowel = core.trimEnd(',', '.', '!', '?', ';', ':', '—', '–', '-', '"', '»', ')')
            .lastOrNull()?.lowercaseChar() in karaokeVowels
        val w = 1.0f + cleanLen.coerceAtMost(5) * 0.10f + if (endsVowel) 0.22f else 0f
        return listOf(SyllableChunk(wordWithSpace, wordIndex, w, pauseMs))
    }

    val cutPoints = mutableListOf(0)
    for (k in 0 until vowelIndices.lastIndex) {
        val vCur = vowelIndices[k]
        val vNext = vowelIndices[k + 1]
        val between = vNext - vCur - 1
        val cut = when {
            between <= 0 -> vCur + 1
            between == 1 -> vCur + 1
            else -> vCur + 2
        }
        if (cut > cutPoints.last() && cut < core.length) {
            cutPoints.add(cut)
        }
    }
    cutPoints.add(core.length)

    return (0 until cutPoints.lastIndex).map { sIdx ->
        val rawPart = core.substring(cutPoints[sIdx], cutPoints[sIdx + 1])
        val isLast = sIdx == cutPoints.lastIndex - 1
        val fullText = if (isLast) rawPart + trailingSpace else rawPart
        val cleanLen = rawPart.count { it.isLetterOrDigit() }
        val endsVowel = rawPart.trimEnd(',', '.', '!', '?', ';', ':', '—', '–', '-', '"', '»', ')')
            .lastOrNull()?.lowercaseChar() in karaokeVowels
        val w = 1.0f + cleanLen.coerceAtMost(5) * 0.10f + if (endsVowel) 0.22f else 0f
        SyllableChunk(
            text = fullText,
            wordIndex = wordIndex,
            weight = w,
            pauseAfterMs = if (isLast) pauseMs else 0L
        )
    }
}

private fun splitLineIntoSyllables(text: String): List<SyllableChunk> {
    val words = Regex("\\S+\\s*").findAll(text).map { it.value }.toList()
    return words.flatMapIndexed { wIdx, word -> splitWordIntoSyllables(word, wIdx) }
}

@Composable
private fun WordSyncedLyricText(
    line: LyricLine,
    currentPosMs: Long,
    nextLineTimeMs: Long,
    textAlign: TextAlign = TextAlign.Center,
    modifier: Modifier = Modifier
) {
    val syllables = remember(line.text) { splitLineIntoSyllables(line.text) }
    val wordCount = remember(syllables) { (syllables.maxOfOrNull { it.wordIndex } ?: -1) + 1 }

    val syllableBounds = remember(line.timeMs, line.text, line.wordTimestampsMs, nextLineTimeMs) {
        if (syllables.isEmpty()) return@remember emptyList<Pair<Long, Long>>()
        val explicit = line.wordTimestampsMs
        if (explicit != null && explicit.size == wordCount) {
            val grouped = syllables.groupBy { it.wordIndex }
            val result = mutableListOf<Pair<Long, Long>>()
            for (wIdx in 0 until wordCount) {
                val wStart = explicit[wIdx]
                val wEnd = explicit.getOrNull(wIdx + 1)
                    ?: minOf(nextLineTimeMs, wStart + maxOf(420L, (grouped[wIdx]?.size ?: 1) * 210L))
                val wSpan = (wEnd - wStart).coerceAtLeast(100L)
                val chunks = grouped[wIdx].orEmpty()
                val totalW = chunks.sumOf { it.weight.toDouble() }.toFloat().coerceAtLeast(1f)
                var cur = wStart
                chunks.forEach { ch ->
                    val dur = (wSpan * (ch.weight / totalW)).toLong().coerceAtLeast(50L)
                    result.add(cur to (cur + dur))
                    cur += dur
                }
            }
            result
        } else {
            val rawGap = (nextLineTimeMs - line.timeMs - 80L).coerceAtLeast(500L)
            val pauseTotal = syllables.sumOf { it.pauseAfterMs }
            val naturalVocalMs = syllables.size * 235L + pauseTotal + 260L
            val sungSpan = if (rawGap <= naturalVocalMs) {
                (rawGap * 0.92f).toLong()
            } else {
                minOf(
                    (rawGap * 0.88f).toLong(),
                    naturalVocalMs + minOf(900L, ((rawGap - naturalVocalMs) * 0.26f).toLong())
                )
            }
            val effectivePauses = if (pauseTotal > sungSpan * 0.30f && pauseTotal > 0L) {
                (sungSpan * 0.30f) / pauseTotal.toFloat()
            } else {
                1f
            }
            val activeVocalMs = (sungSpan - (pauseTotal * effectivePauses).toLong()).coerceAtLeast(320L)
            val weights = syllables.mapIndexed { idx, s ->
                if (idx == syllables.lastIndex) s.weight * 1.35f else s.weight
            }
            val totalWeight = weights.sum().coerceAtLeast(1f)
            var cursor = line.timeMs
            syllables.indices.map { i ->
                val dur = (activeVocalMs * (weights[i] / totalWeight)).toLong().coerceAtLeast(65L)
                val start = cursor
                val end = start + dur
                cursor = end + (syllables[i].pauseAfterMs * effectivePauses).toLong()
                start to end
            }
        }
    }

    val pos = currentPosMs
    val styled = buildAnnotatedString {
        syllables.forEachIndexed { idx, chunk ->
            val (sStart, sEnd) = syllableBounds.getOrElse(idx) { line.timeMs to nextLineTimeMs }
            when {
                pos >= sEnd -> withStyle(SpanStyle(color = Color.White)) { append(chunk.text) }
                pos <= sStart -> withStyle(SpanStyle(color = Color.White.copy(alpha = 0.36f))) { append(chunk.text) }
                else -> {
                    val frac = ((pos - sStart).toFloat() / (sEnd - sStart).coerceAtLeast(1L).toFloat()).coerceIn(0f, 1f)
                    val splitIdx = (frac * chunk.text.length).toInt().coerceIn(1, chunk.text.length)
                    withStyle(SpanStyle(color = YandexColors.Yellow)) {
                        append(chunk.text.substring(0, splitIdx))
                    }
                    if (splitIdx < chunk.text.length) {
                        withStyle(SpanStyle(color = Color(0xFFFFE57F).copy(alpha = 0.78f))) {
                            append(chunk.text.substring(splitIdx))
                        }
                    }
                }
            }
        }
    }

    Text(
        text = styled,
        fontSize = 27.sp,
        lineHeight = 34.sp,
        fontWeight = FontWeight.Black,
        textAlign = textAlign,
        modifier = modifier
    )
}

private data class PlainLyricEntry(val origIdx: Int, val text: String)
private data class PlainLyricBlock(val header: String?, val entries: List<PlainLyricEntry>)

private fun groupPlainLyricsIntoBlocks(lines: List<String>): List<PlainLyricBlock> {
    val blocks = mutableListOf<PlainLyricBlock>()
    var curHeader: String? = null
    var curEntries = mutableListOf<PlainLyricEntry>()

    fun flush() {
        if (curEntries.isNotEmpty()) {
            if (curEntries.size >= 8) {
                curEntries.chunked(4).forEachIndexed { cIdx, chunk ->
                    blocks.add(PlainLyricBlock(header = if (cIdx == 0) curHeader else null, entries = chunk))
                }
            } else {
                blocks.add(PlainLyricBlock(header = curHeader, entries = curEntries.toList()))
            }
            curHeader = null
            curEntries = mutableListOf()
        }
    }

    lines.forEachIndexed { idx, raw ->
        val trimmed = raw.trim()
        val isSection = trimmed.startsWith("[") && trimmed.endsWith("]") && trimmed.length in 3..48
        when {
            trimmed.isBlank() -> flush()
            isSection -> {
                flush()
                curHeader = trimmed.removePrefix("[").removeSuffix("]").trim()
            }
            else -> curEntries.add(PlainLyricEntry(idx, trimmed))
        }
    }
    flush()
    return blocks
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun PlainLyricsList(
    lines: List<String>,
    translatedLines: List<String>?,
    quoteMode: Boolean,
    selectedIndices: List<Int>,
    onEnterQuoteMode: (Int) -> Unit,
    onToggleQuoteIndex: (Int) -> Unit
) {
    val listState = rememberLazyListState()
    val blocks = remember(lines) { groupPlainLyricsIntoBlocks(lines) }

    LazyColumn(
        state = listState,
        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
            .drawWithContent {
                drawContent()
                drawRect(
                    brush = Brush.verticalGradient(
                        0.0f to Color.Transparent,
                        0.08f to Color.Black,
                        0.88f to Color.Black,
                        1.0f to Color.Transparent
                    ),
                    blendMode = BlendMode.DstIn
                )
            }
    ) {
        itemsIndexed(blocks) { _, block ->
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(Color.White.copy(alpha = 0.055f))
                    .border(0.7.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(18.dp))
                    .padding(horizontal = 18.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                if (!block.header.isNullOrBlank()) {
                    Text(
                        text = block.header,
                        color = YandexColors.Yellow.copy(alpha = 0.78f),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.8.sp,
                        modifier = Modifier.padding(bottom = 2.dp)
                    )
                }
                block.entries.forEach { entry ->
                    val isSelected = quoteMode && selectedIndices.contains(entry.origIdx)
                    val ruLine = translatedLines?.getOrNull(entry.origIdx)?.trim()
                        ?.takeIf { it.isNotBlank() && !it.equals(entry.text.trim(), ignoreCase = true) }
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .then(
                                if (isSelected) {
                                    Modifier
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(YandexColors.Yellow.copy(alpha = 0.18f))
                                        .border(1.dp, YandexColors.Yellow, RoundedCornerShape(10.dp))
                                        .padding(horizontal = 10.dp, vertical = 4.dp)
                                } else Modifier
                            )
                            .combinedClickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = { if (quoteMode) onToggleQuoteIndex(entry.origIdx) },
                                onLongClick = { onEnterQuoteMode(entry.origIdx) }
                            )
                    ) {
                        Text(
                            text = entry.text,
                            color = when {
                                isSelected -> Color.White
                                quoteMode -> Color.White.copy(alpha = 0.48f)
                                else -> Color.White.copy(alpha = 0.92f)
                            },
                            fontSize = 18.sp,
                            lineHeight = 25.sp,
                            fontWeight = if (isSelected) FontWeight.ExtraBold else FontWeight.SemiBold
                        )
                        if (ruLine != null) {
                            Text(
                                text = ruLine,
                                color = Color.White.copy(alpha = 0.56f),
                                fontSize = 14.sp,
                                lineHeight = 19.sp,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier.padding(top = 3.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}
