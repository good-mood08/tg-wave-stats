package ru.tgwave.stats.ui.components

import android.graphics.Bitmap
import android.os.SystemClock
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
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
    onRetry: () -> Unit,
    onClose: () -> Unit
) {
    val coroutineScope = rememberCoroutineScope()
    var rawColors by remember(artist, title) {
        mutableStateOf(Color(0xFF3E2A68) to Color(0xFF1A1626))
    }
    val primaryColor by animateColorAsState(rawColors.first, tween(700), label = "karaokePrimary")
    val secondaryColor by animateColorAsState(rawColors.second, tween(700), label = "karaokeSecondary")

    val isPlaying = isLiveTrack && liveNowPlaying?.isPlaying == true
    val durMs = if (isLiveTrack) (liveNowPlaying?.durationMs ?: 0L) else 0L

    // Smooth 60fps interpolated position synced to live MediaSession position updates
    val livePosInput = liveNowPlaying?.positionMs ?: 0L
    var anchorPosMs by remember(artist, title) { mutableLongStateOf(livePosInput) }
    var anchorElapsedMs by remember(artist, title) { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    LaunchedEffect(livePosInput, isPlaying, artist, title) {
        anchorPosMs = livePosInput
        anchorElapsedMs = SystemClock.elapsedRealtime()
    }

    var smoothPosMs by remember(artist, title) { mutableLongStateOf(livePosInput) }
    LaunchedEffect(isPlaying, artist, title, anchorPosMs, anchorElapsedMs) {
        if (!isPlaying) {
            smoothPosMs = anchorPosMs
            return@LaunchedEffect
        }
        while (true) {
            withFrameNanos {
                val delta = (SystemClock.elapsedRealtime() - anchorElapsedMs).coerceAtLeast(0L)
                val next = anchorPosMs + delta
                smoothPosMs = if (durMs > 0L) next.coerceIn(0L, durMs) else next
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF0B0B0F))
    ) {
        // Dynamic ambient cover backdrop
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

        // Vibrant color gradient + subtle beat breathing glow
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
            // Clean header: artwork + title/artist + close button
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                ArtworkImage(
                    imageUrl = coverUrl,
                    directBitmap = directBitmap,
                    fallbackTitle = artist,
                    cornerRadius = 10.dp,
                    modifier = Modifier.size(46.dp)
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
                        text = if (isLiveTrack) "$artist • Сейчас играет" else artist,
                        color = Color.White.copy(alpha = 0.72f),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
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

            // Smooth track-switching lyrics body
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                AnimatedContent(
                    targetState = Triple(artist, title, Triple(lyrics, isLoading, errorMessage)),
                    transitionSpec = { fadeIn(tween(280)) togetherWith fadeOut(tween(200)) },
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
                                    Text(
                                        text = "♪",
                                        color = Color.White.copy(alpha = 0.85f),
                                        fontSize = 48.sp
                                    )
                                    Text(
                                        text = "Инструментальный трек",
                                        color = Color.White,
                                        fontSize = 20.sp,
                                        fontWeight = FontWeight.Bold
                                    )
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
                                onSeekTo = onSeekTo
                            )
                        }

                        shownLyrics != null && shownLyrics.plainLines.isNotEmpty() -> {
                            PlainLyricsList(lines = shownLyrics.plainLines)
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
                                        text = "Уточни название на экране трека или попробуй ещё раз, когда будет интернет.",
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

            // Minimal bottom live progress bar
            if (isLiveTrack) {
                val progress = if (durMs > 0L) (smoothPosMs.toFloat() / durMs.toFloat()).coerceIn(0f, 1f) else 0f
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    CrispProgressBar(
                        progress = progress,
                        color = Color.White,
                        trackColor = Color.White.copy(alpha = 0.22f),
                        height = 3.dp
                    )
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
                }
            } else {
                Spacer(modifier = Modifier.height(12.dp))
            }
        }
    }
}

@Composable
private fun SyncedLyricsList(
    lines: List<ru.tgwave.stats.data.LyricLine>,
    currentPosMs: Long,
    isLiveTrack: Boolean,
    onSeekTo: (Long) -> Unit
) {
    val listState = rememberLazyListState()
    var lastUserScrollMs by remember { mutableLongStateOf(0L) }

    LaunchedEffect(listState.isScrollInProgress) {
        if (listState.isScrollInProgress) {
            lastUserScrollMs = SystemClock.elapsedRealtime()
        }
    }

    val activeIndex = remember(lines, currentPosMs, isLiveTrack) {
        if (!isLiveTrack) -1
        else lines.indexOfLast { it.timeMs <= currentPosMs + 150L }
    }

    LaunchedEffect(activeIndex) {
        if (activeIndex < 0) return@LaunchedEffect
        val sinceUserScroll = SystemClock.elapsedRealtime() - lastUserScrollMs
        if (sinceUserScroll < 3_500L) return@LaunchedEffect
        val target = (activeIndex - 2).coerceAtLeast(0)
        listState.animateScrollToItem(target)
    }

    LazyColumn(
        state = listState,
        contentPadding = PaddingValues(horizontal = 24.dp, vertical = 48.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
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
        itemsIndexed(
            items = lines,
            key = { idx, line -> "${line.timeMs}_$idx" }
        ) { idx, line ->
            val isActive = isLiveTrack && idx == activeIndex
            val isPast = isLiveTrack && activeIndex >= 0 && idx < activeIndex
            val targetColor = when {
                !isLiveTrack -> Color.White.copy(alpha = 0.88f)
                isActive -> Color.White
                isPast -> Color.White.copy(alpha = 0.34f)
                else -> Color.White.copy(alpha = 0.60f)
            }
            val color by animateColorAsState(targetColor, tween(220), label = "lyricColor")
            val scale by animateFloatAsState(
                targetValue = if (isActive) 1.03f else 1.0f,
                animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                label = "lyricScale"
            )

            Text(
                text = line.text,
                color = color,
                fontSize = if (isActive) 26.sp else 23.sp,
                lineHeight = if (isActive) 33.sp else 30.sp,
                fontWeight = if (isActive) FontWeight.ExtraBold else FontWeight.Bold,
                modifier = Modifier
                    .fillMaxWidth()
                    .graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                        transformOrigin = TransformOrigin(0f, 0.5f)
                    }
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        enabled = isLiveTrack
                    ) { onSeekTo(line.timeMs) }
                    .padding(vertical = 2.dp)
            )
        }
    }
}

@Composable
private fun PlainLyricsList(lines: List<String>) {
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
        itemsIndexed(lines) { _, line ->
            if (line.isBlank()) {
                Spacer(modifier = Modifier.height(10.dp))
            } else {
                Text(
                    text = line,
                    color = Color.White.copy(alpha = 0.88f),
                    fontSize = 20.sp,
                    lineHeight = 27.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}
