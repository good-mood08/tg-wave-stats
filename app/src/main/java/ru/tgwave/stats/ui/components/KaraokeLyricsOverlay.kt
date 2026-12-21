package ru.tgwave.stats.ui.components

import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.SystemClock
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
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
import ru.tgwave.stats.data.TrackLyrics
import ru.tgwave.stats.domain.LiveNowPlaying
import ru.tgwave.stats.ui.audio.BeatFrame
import ru.tgwave.stats.ui.theme.YandexColors
import java.net.URLEncoder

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

    var rawColors by remember(artist, title) {
        mutableStateOf(Color(0xFF3A295F) to Color(0xFF14111E))
    }
    val primaryColor by animateColorAsState(rawColors.first, tween(900), label = "karaokePrimary")
    val secondaryColor by animateColorAsState(rawColors.second, tween(900), label = "karaokeSecondary")

    var quoteMode by remember(artist, title) { mutableStateOf(false) }
    val selectedQuoteIndices = remember(artist, title) { mutableStateListOf<Int>() }

    val isPlaying = isLiveTrack && liveNowPlaying?.isPlaying == true
    val durMs = if (isLiveTrack) (liveNowPlaying?.durationMs ?: 0L) else 0L

    // Smooth 60fps interpolated position reading (pos, ts, speed) atomically from the same snapshot
    val livePosInput = liveNowPlaying?.positionMs ?: 0L
    val serviceTs = liveNowPlaying?.positionTimestampElapsedMs ?: 0L
    val speed = liveNowPlaying?.playbackSpeed?.takeIf { it > 0f } ?: 1f
    val latestClock by rememberUpdatedState(Triple(livePosInput, serviceTs, speed))
    val latestDurMs by rememberUpdatedState(durMs)

    var smoothPosMs by remember(artist, title) { mutableLongStateOf(livePosInput) }
    LaunchedEffect(isPlaying, artist, title) {
        if (!isPlaying) {
            smoothPosMs = latestClock.first
            return@LaunchedEffect
        }
        while (true) {
            withFrameNanos {
                val (pos, ts, spd) = latestClock
                val maxDur = latestDurMs
                val delta = if (ts > 0L) (SystemClock.elapsedRealtime() - ts).coerceIn(0L, 4000L) else 0L
                val next = pos + (delta * spd).toLong()
                smoothPosMs = if (maxDur > 0L) next.coerceIn(0L, maxDur) else next
            }
        }
    }

    val hasAnyLines = lyrics != null && (lyrics.syncedLines.isNotEmpty() || lyrics.plainLines.isNotEmpty())
    val hasSyncedLines = lyrics != null && lyrics.syncedLines.isNotEmpty()

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF07070B))
    ) {
        // Calm, steady blurred cover backdrop (no beat-driven brightness pulsing!)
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
                    .blur(62.dp)
                    .alpha(0.32f)
            )
        }

        // Steady atmospheric reading backdrop with dark top vignette (eliminates eye-straining top flicker)
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawRect(
                brush = Brush.verticalGradient(
                    colorStops = arrayOf(
                        0.0f to Color(0xE008080D),
                        0.28f to secondaryColor.copy(alpha = 0.62f),
                        0.68f to secondaryColor.copy(alpha = 0.72f),
                        1.0f to Color(0xF507070B)
                    )
                )
            )
            // Soft static ambient glow tucked behind the middle-lower lyrics area
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        primaryColor.copy(alpha = 0.34f),
                        Color.Transparent
                    ),
                    center = Offset(size.width * 0.50f, size.height * 0.58f),
                    radius = size.maxDimension * 0.52f
                )
            )
            // Delicate static contour wave line for editorial texture
            val wavePath = Path().apply {
                val yBase = size.height * 0.76f
                moveTo(0f, yBase)
                cubicTo(
                    size.width * 0.30f, yBase - 38.dp.toPx(),
                    size.width * 0.68f, yBase + 42.dp.toPx(),
                    size.width, yBase - 14.dp.toPx()
                )
            }
            drawPath(
                path = wavePath,
                color = Color.White.copy(alpha = 0.045f),
                style = Stroke(width = 1.2.dp.toPx())
            )
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            // Frosted dark-glass header card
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
                ArtworkImage(
                    imageUrl = coverUrl,
                    directBitmap = directBitmap,
                    fallbackTitle = artist,
                    cornerRadius = 11.dp,
                    modifier = Modifier
                        .size(44.dp)
                        .border(0.8.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(11.dp))
                )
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

            // Compact sub-header bar: mode badge + manual recognition chip + live sync calibration pill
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
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(
                                    if (hasSyncedLines) YandexColors.Yellow.copy(alpha = 0.16f)
                                    else Color.White.copy(alpha = 0.08f)
                                )
                                .border(
                                    0.7.dp,
                                    if (hasSyncedLines) YandexColors.Yellow.copy(alpha = 0.42f)
                                    else Color.White.copy(alpha = 0.12f),
                                    RoundedCornerShape(50)
                                )
                                .padding(horizontal = 9.dp, vertical = 4.dp)
                        ) {
                            Text(
                                text = if (hasSyncedLines) "Караоке" else "Текст",
                                color = if (hasSyncedLines) YandexColors.Yellow else Color.White.copy(alpha = 0.72f),
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold
                            )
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
                                currentPosMs = smoothPosMs,
                                isLiveTrack = isLiveTrack,
                                isPlaying = isPlaying,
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

@Composable
private fun InstrumentalDots() {
    val infinite = rememberInfiniteTransition(label = "interludeDots")
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.padding(vertical = 8.dp)
    ) {
        for (i in 0 until 3) {
            val alpha by infinite.animateFloat(
                initialValue = 0.25f,
                targetValue = 1.0f,
                animationSpec = infiniteRepeatable(
                    animation = tween(580, delayMillis = i * 160),
                    repeatMode = RepeatMode.Reverse
                ),
                label = "dot$i"
            )
            Box(
                modifier = Modifier
                    .size(10.dp)
                    .graphicsLayer { this.alpha = alpha }
                    .clip(CircleShape)
                    .background(Color.White)
            )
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

    // Neutral sync matched directly to MediaSession playback clock (+60ms visual transition ease)
    val activeIndex = remember(lines, currentPosMs, isLiveTrack) {
        if (!isLiveTrack) -1
        else lines.indexOfLast { it.timeMs <= currentPosMs + 60L }
    }

    val showIntroDots = isLiveTrack && isPlaying && lines.isNotEmpty() && (lines.first().timeMs - currentPosMs > 2_500L)

    LaunchedEffect(activeIndex, quoteMode) {
        if (activeIndex < 0 || isUserDragging || quoteMode) return@LaunchedEffect
        val sinceUserScroll = SystemClock.elapsedRealtime() - lastUserScrollMs
        if (sinceUserScroll < 3_500L) return@LaunchedEffect
        val target = (activeIndex - 2).coerceAtLeast(0)
        listState.animateScrollToItem(target)
    }

    LazyColumn(
        state = listState,
        contentPadding = PaddingValues(horizontal = 24.dp, vertical = 48.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
            .drawWithContent {
                drawContent()
                drawRect(
                    brush = Brush.verticalGradient(
                        0.0f to Color.Transparent,
                        0.10f to Color.Black,
                        0.86f to Color.Black,
                        1.0f to Color.Transparent
                    ),
                    blendMode = BlendMode.DstIn
                )
            }
    ) {
        if (showIntroDots) {
            item(key = "intro_dots") { InstrumentalDots() }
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
                isPast -> Color.White.copy(alpha = 0.34f)
                else -> Color.White.copy(alpha = 0.60f)
            }
            val color by animateColorAsState(targetColor, tween(110), label = "lyricColor")
            val scale by animateFloatAsState(
                targetValue = if (isActive && !quoteMode) 1.03f else 1.0f,
                animationSpec = spring(stiffness = Spring.StiffnessMedium),
                label = "lyricScale"
            )

            val nextLine = lines.getOrNull(idx + 1)
            val nextTimeMs = nextLine?.timeMs ?: (line.timeMs + 4_200L)
            val showBreakDots = isActive && isPlaying && nextLine != null &&
                (nextLine.timeMs - line.timeMs > 4_500L) &&
                (currentPosMs - line.timeMs > 2_200L) &&
                (nextLine.timeMs - currentPosMs > 1_200L)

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
                    transformOrigin = TransformOrigin(0f, 0.5f)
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

            Column {
                if (isActive && !quoteMode && isLiveTrack) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Box(
                            modifier = Modifier
                                .width(3.5.dp)
                                .height(28.dp)
                                .clip(RoundedCornerShape(50))
                                .background(
                                    Brush.verticalGradient(
                                        listOf(YandexColors.Yellow, YandexColors.Yellow.copy(alpha = 0.35f))
                                    )
                                )
                        )
                        if (line.wordTimestampsMs != null) {
                            WordSyncedLyricText(
                                line = line,
                                currentPosMs = currentPosMs,
                                nextLineTimeMs = nextTimeMs,
                                modifier = itemModifier.weight(1f)
                            )
                        } else {
                            Text(
                                text = line.text,
                                color = Color.White,
                                fontSize = 27.sp,
                                lineHeight = 34.sp,
                                fontWeight = FontWeight.Black,
                                modifier = itemModifier.weight(1f)
                            )
                        }
                    }
                } else {
                    Text(
                        text = line.text,
                        color = color,
                        fontSize = if (isActive && !quoteMode) 26.sp else 23.sp,
                        lineHeight = if (isActive && !quoteMode) 33.sp else 30.sp,
                        fontWeight = if ((isActive && !quoteMode) || isSelected) FontWeight.ExtraBold else FontWeight.Bold,
                        modifier = itemModifier
                    )
                }
                if (showBreakDots) {
                    Spacer(modifier = Modifier.height(6.dp))
                    InstrumentalDots()
                }
            }
        }
    }
}

@Composable
private fun WordSyncedLyricText(
    line: LyricLine,
    currentPosMs: Long,
    nextLineTimeMs: Long,
    modifier: Modifier = Modifier
) {
    val tokens = remember(line.text) {
        Regex("\\S+\\s*").findAll(line.text).map { it.value }.toList()
    }
    val wordBounds = remember(line.timeMs, line.text, line.wordTimestampsMs, nextLineTimeMs) {
        if (tokens.isEmpty()) return@remember emptyList<Pair<Long, Long>>()
        val explicit = line.wordTimestampsMs
        if (explicit != null && explicit.size == tokens.size) {
            tokens.indices.map { i ->
                val start = explicit[i]
                val end = explicit.getOrNull(i + 1)
                    ?: minOf(nextLineTimeMs, start + maxOf(450L, tokens[i].trim().length * 95L))
                start to end.coerceAtLeast(start + 120L)
            }
        } else {
            val vowels = "аеёиоуыэюяaeiouy"
            val gapSpan = (nextLineTimeMs - line.timeMs - 140L).coerceAtLeast(800L)
            val weights = tokens.mapIndexed { i, tok ->
                val cleanWord = tok.trim().trimEnd('.', ',', '!', '?', ';', ':', '—', '–', '-', '"', '»', ')', ']')
                var w = cleanWord.length + 1.4f
                val lastChar = cleanWord.lastOrNull()?.lowercaseChar()
                if (lastChar != null && lastChar in vowels) {
                    w *= 1.25f
                }
                if (i == tokens.lastIndex && gapSpan > 2500L) {
                    w *= 2.2f
                }
                w
            }
            val totalWeight = weights.sum().coerceAtLeast(1f)
            val naturalSpan = if (gapSpan <= 6000L) {
                (gapSpan * 0.92).toLong()
            } else {
                minOf(gapSpan, maxOf(1700L, line.text.length * 112L) + 1200L)
            }
            var cursor = line.timeMs
            tokens.indices.map { i ->
                val dur = (naturalSpan * (weights[i] / totalWeight)).toLong().coerceAtLeast(120L)
                val start = cursor
                val end = start + dur
                cursor = end
                start to end
            }
        }
    }

    val pos = currentPosMs
    val styled = buildAnnotatedString {
        tokens.forEachIndexed { idx, token ->
            val (wStart, wEnd) = wordBounds.getOrElse(idx) { line.timeMs to nextLineTimeMs }
            when {
                pos >= wEnd -> withStyle(SpanStyle(color = Color.White)) { append(token) }
                pos <= wStart -> withStyle(SpanStyle(color = Color.White.copy(alpha = 0.36f))) { append(token) }
                else -> {
                    val frac = ((pos - wStart).toFloat() / (wEnd - wStart).coerceAtLeast(1L).toFloat()).coerceIn(0f, 1f)
                    val splitIdx = (frac * token.length).toInt().coerceIn(1, token.length)
                    withStyle(SpanStyle(color = YandexColors.Yellow)) {
                        append(token.substring(0, splitIdx))
                    }
                    if (splitIdx < token.length) {
                        withStyle(SpanStyle(color = Color.White.copy(alpha = 0.72f))) {
                            append(token.substring(splitIdx))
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
        modifier = modifier
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun PlainLyricsList(
    lines: List<String>,
    quoteMode: Boolean,
    selectedIndices: List<Int>,
    onEnterQuoteMode: (Int) -> Unit,
    onToggleQuoteIndex: (Int) -> Unit
) {
    LazyColumn(
        contentPadding = PaddingValues(horizontal = 24.dp, vertical = 40.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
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
        itemsIndexed(lines) { idx, line ->
            if (line.isBlank()) {
                Spacer(modifier = Modifier.height(10.dp))
            } else {
                val isSelected = quoteMode && selectedIndices.contains(idx)
                Text(
                    text = line,
                    color = when {
                        isSelected -> Color.White
                        quoteMode -> Color.White.copy(alpha = 0.48f)
                        else -> Color.White.copy(alpha = 0.88f)
                    },
                    fontSize = 20.sp,
                    lineHeight = 27.sp,
                    fontWeight = FontWeight.Bold,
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
                            onClick = { if (quoteMode) onToggleQuoteIndex(idx) },
                            onLongClick = { onEnterQuoteMode(idx) }
                        )
                )
            }
        }
    }
}
