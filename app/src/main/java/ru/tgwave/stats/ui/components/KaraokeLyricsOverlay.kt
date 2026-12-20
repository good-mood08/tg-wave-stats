package ru.tgwave.stats.ui.components

import android.graphics.Bitmap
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
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import ru.tgwave.stats.data.LyricLine
import ru.tgwave.stats.data.TrackLyrics
import ru.tgwave.stats.domain.LiveNowPlaying
import ru.tgwave.stats.ui.audio.BeatFrame
import ru.tgwave.stats.ui.theme.YandexColors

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
    onRetry: () -> Unit,
    onClose: () -> Unit
) {
    val coroutineScope = rememberCoroutineScope()
    var rawColors by remember(artist, title) {
        mutableStateOf(Color(0xFF3E2A68) to Color(0xFF1A1626))
    }
    val primaryColor by animateColorAsState(rawColors.first, tween(700), label = "karaokePrimary")
    val secondaryColor by animateColorAsState(rawColors.second, tween(700), label = "karaokeSecondary")

    var quoteMode by remember(artist, title) { mutableStateOf(false) }
    val selectedQuoteIndices = remember(artist, title) { mutableStateListOf<Int>() }

    val isPlaying = isLiveTrack && liveNowPlaying?.isPlaying == true
    val durMs = if (isLiveTrack) (liveNowPlaying?.durationMs ?: 0L) else 0L

    // Smooth 60fps interpolated position synced directly to service elapsedRealtime timestamp
    val livePosInput = liveNowPlaying?.positionMs ?: 0L
    val serviceTs = liveNowPlaying?.positionTimestampElapsedMs ?: 0L
    val speed = liveNowPlaying?.playbackSpeed?.takeIf { it > 0f } ?: 1f
    var localAnchorElapsedMs by remember(artist, title) { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    LaunchedEffect(livePosInput, serviceTs, isPlaying, artist, title) {
        localAnchorElapsedMs = if (serviceTs > 0L) serviceTs else SystemClock.elapsedRealtime()
    }

    var smoothPosMs by remember(artist, title) { mutableLongStateOf(livePosInput) }
    LaunchedEffect(isPlaying, artist, title, livePosInput, localAnchorElapsedMs, speed) {
        if (!isPlaying) {
            smoothPosMs = livePosInput
            return@LaunchedEffect
        }
        while (true) {
            withFrameNanos {
                val delta = (SystemClock.elapsedRealtime() - localAnchorElapsedMs).coerceAtLeast(0L)
                val next = livePosInput + (delta * speed).toLong()
                smoothPosMs = if (durMs > 0L) next.coerceIn(0L, durMs) else next
            }
        }
    }

    val hasAnyLines = lyrics != null && (lyrics.syncedLines.isNotEmpty() || lyrics.plainLines.isNotEmpty())

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF0B0B0F))
    ) {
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
                    .blur(48.dp)
                    .alpha(0.45f)
            )
        }

        Canvas(modifier = Modifier.fillMaxSize()) {
            val kickGlow = if (isPlaying) beat.kick * 0.14f else 0f
            drawRect(
                brush = Brush.verticalGradient(
                    colorStops = arrayOf(
                        0.0f to primaryColor.copy(alpha = 0.62f + kickGlow),
                        0.55f to secondaryColor.copy(alpha = 0.78f),
                        1.0f to Color(0xEE09090D)
                    )
                )
            )
            if (isPlaying) {
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            primaryColor.copy(alpha = 0.18f + beat.bass * 0.22f),
                            Color.Transparent
                        ),
                        center = Offset(size.width * 0.5f, size.height * 0.34f),
                        radius = size.maxDimension * (0.48f + beat.kick * 0.08f)
                    )
                )
            }
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            // Header: cover + title/artist + Цитата toggle + close
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                ArtworkImage(
                    imageUrl = coverUrl,
                    directBitmap = directBitmap,
                    fallbackTitle = artist,
                    cornerRadius = 10.dp,
                    modifier = Modifier.size(44.dp)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        color = Color.White,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = if (quoteMode) "Выбери 1–4 строки" else artist,
                        color = if (quoteMode) YandexColors.Yellow else Color.White.copy(alpha = 0.72f),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (hasAnyLines) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(if (quoteMode) YandexColors.Yellow else Color.White.copy(alpha = 0.14f))
                            .clickable {
                                quoteMode = !quoteMode
                                if (!quoteMode) selectedQuoteIndices.clear()
                            }
                            .padding(horizontal = 11.dp, vertical = 7.dp)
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
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.14f))
                        .clickable(onClick = onClose),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = AppIcons.Close,
                        contentDescription = "Закрыть",
                        tint = Color.White,
                        modifier = Modifier.size(18.dp)
                    )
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
                            Box(modifier = Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(14.dp)
                                ) {
                                    Text(
                                        text = err ?: "Текст пока не найден",
                                        color = Color.White.copy(alpha = 0.90f),
                                        fontSize = 17.sp,
                                        fontWeight = FontWeight.Bold,
                                        textAlign = TextAlign.Center
                                    )
                                    Text(
                                        text = "Попробуй ещё раз позже или уточни название в карточке трека.",
                                        color = Color.White.copy(alpha = 0.62f),
                                        fontSize = 13.sp,
                                        textAlign = TextAlign.Center
                                    )
                                    Button(
                                        onClick = onRetry,
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = Color.White.copy(alpha = 0.18f),
                                            contentColor = Color.White
                                        ),
                                        shape = RoundedCornerShape(50)
                                    ) {
                                        Text("Повторить", fontWeight = FontWeight.Bold)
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
                        .padding(horizontal = 22.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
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
                        CrispProgressBar(
                            progress = progress,
                            color = Color.White,
                            trackColor = Color.White.copy(alpha = 0.24f),
                            height = 4.dp
                        )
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
                        horizontalArrangement = Arrangement.spacedBy(28.dp, Alignment.CenterHorizontally),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(CircleShape)
                                .clickable(onClick = onSkipPrevious),
                            contentAlignment = Alignment.Center
                        ) {
                            Text("⏮", color = Color.White.copy(alpha = 0.9f), fontSize = 20.sp)
                        }
                        Box(
                            modifier = Modifier
                                .size(56.dp)
                                .clip(CircleShape)
                                .background(Color.White)
                                .clickable(onClick = onTogglePlayPause),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = if (isPlaying) "❚❚" else "▶",
                                color = Color.Black,
                                fontSize = 19.sp,
                                fontWeight = FontWeight.Black
                            )
                        }
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(CircleShape)
                                .clickable(onClick = onSkipNext),
                            contentAlignment = Alignment.Center
                        ) {
                            Text("⏭", color = Color.White.copy(alpha = 0.9f), fontSize = 20.sp)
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

    // Advance highlight by +480ms so the active line hits right on the first syllable
    val activeIndex = remember(lines, currentPosMs, isLiveTrack) {
        if (!isLiveTrack) -1
        else lines.indexOfLast { it.timeMs <= currentPosMs + 480L }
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
            val showBreakDots = isActive && isPlaying && nextLine != null &&
                (nextLine.timeMs - line.timeMs > 4_500L) &&
                (currentPosMs - line.timeMs > 2_200L) &&
                (nextLine.timeMs - currentPosMs > 1_200L)

            Column {
                Text(
                    text = line.text,
                    color = color,
                    fontSize = if (isActive && !quoteMode) 26.sp else 23.sp,
                    lineHeight = if (isActive && !quoteMode) 33.sp else 30.sp,
                    fontWeight = if ((isActive && !quoteMode) || isSelected) FontWeight.ExtraBold else FontWeight.Bold,
                    modifier = Modifier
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
                )
                if (showBreakDots) {
                    Spacer(modifier = Modifier.height(6.dp))
                    InstrumentalDots()
                }
            }
        }
    }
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
