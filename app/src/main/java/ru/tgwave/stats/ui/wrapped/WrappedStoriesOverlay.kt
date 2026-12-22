package ru.tgwave.stats.ui.wrapped

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import kotlin.math.abs
import kotlin.math.roundToInt
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import ru.tgwave.stats.R
import ru.tgwave.stats.domain.MediaSourceGroup
import ru.tgwave.stats.domain.PeriodReport
import ru.tgwave.stats.domain.SourceStat
import ru.tgwave.stats.share.WrappedPosterStyle
import ru.tgwave.stats.ui.components.AppIcons
import ru.tgwave.stats.ui.components.ArtworkImage
import ru.tgwave.stats.ui.components.CrispProgressBar
import ru.tgwave.stats.ui.components.rememberContinuousTimeSec
import ru.tgwave.stats.ui.theme.YandexColors
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

private const val TOTAL_SLIDES = 9
private const val SLIDE_DURATION_MS = 6500L
private val LocalStoryPaused = compositionLocalOf { false }

@Composable
fun WrappedStoriesOverlay(
    report: PeriodReport,
    onClose: () -> Unit,
    externalPaused: Boolean = false,
    onShareReport: (WrappedPosterStyle) -> Unit
) {
    var currentSlide by remember { mutableIntStateOf(0) }
    var progress by remember { mutableFloatStateOf(0f) }
    var isPaused by remember { mutableStateOf(false) }
    val effectivePaused = isPaused || externalPaused

    LaunchedEffect(currentSlide, effectivePaused) {
        if (effectivePaused) return@LaunchedEffect
        val stepMs = 40L
        val step = stepMs.toFloat() / SLIDE_DURATION_MS.toFloat()
        while (progress < 1f) {
            delay(stepMs)
            if (!effectivePaused) {
                progress = (progress + step).coerceAtMost(1f)
            }
        }
        if (currentSlide < TOTAL_SLIDES - 1) {
            currentSlide++
            progress = 0f
        }
    }

    val slideBackdropUrl = when (currentSlide) {
        1 -> report.topArtists.firstOrNull()?.imageUrl
        2 -> report.topTracks.firstOrNull()?.coverUrl ?: report.topTracks.firstOrNull()?.artistImageUrl
        4 -> report.topArtists.firstOrNull()?.imageUrl ?: report.topTracks.firstOrNull()?.coverUrl
        else -> report.topTracks.firstOrNull()?.coverUrl ?: report.topArtists.firstOrNull()?.imageUrl
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(YandexColors.Background)
            .pointerInput(currentSlide) {
                detectTapGestures(
                    onPress = {
                        isPaused = true
                        tryAwaitRelease()
                        isPaused = false
                    },
                    onTap = { offset ->
                        if (offset.x < size.width * 0.28f) {
                            if (currentSlide > 0) {
                                currentSlide--
                                progress = 0f
                            } else {
                                progress = 0f
                            }
                        } else {
                            if (currentSlide < TOTAL_SLIDES - 1) {
                                currentSlide++
                                progress = 0f
                            } else {
                                onClose()
                            }
                        }
                    }
                )
            }
    ) {
        WrappedFluidBackground(
            slide = currentSlide,
            backdropUrl = slideBackdropUrl,
            fallbackTitle = report.persona.title,
            paused = effectivePaused
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 18.dp, vertical = 12.dp)
        ) {
            // Segmented story progress bars
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                for (i in 0 until TOTAL_SLIDES) {
                    val value = when {
                        i < currentSlide -> 1f
                        i == currentSlide -> progress
                        else -> 0f
                    }
                    CrispProgressBar(
                        progress = value,
                        color = YandexColors.Yellow,
                        trackColor = Color.White.copy(alpha = 0.22f),
                        height = 3.dp,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            // Top editorial header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(YandexColors.Yellow)
                            .padding(horizontal = 11.dp, vertical = 5.dp)
                    ) {
                        Text(
                            text = "РАСПАКОВКА • ${report.periodLabel.uppercase()}",
                            color = YandexColors.OnYellow,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.ExtraBold,
                            letterSpacing = 0.5.sp
                        )
                    }
                    Text(
                        text = "${currentSlide + 1}/$TOTAL_SLIDES",
                        color = Color.White.copy(alpha = 0.65f),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        style = LocalTextStyle.current.copy(fontFeatureSettings = "tnum")
                    )
                }

                IconButton(onClick = onClose, modifier = Modifier.size(36.dp)) {
                    Icon(
                        imageVector = AppIcons.Close,
                        contentDescription = "Закрыть",
                        tint = Color.White
                    )
                }
            }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                CompositionLocalProvider(LocalStoryPaused provides effectivePaused) {
                    AnimatedContent(
                        targetState = currentSlide,
                        transitionSpec = {
                            fadeIn(tween(260)) togetherWith fadeOut(tween(180))
                        },
                        label = "yandexWrappedSlide"
                    ) { slide ->
                        if (slide < TOTAL_SLIDES - 1) {
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .verticalScroll(rememberScrollState()),
                                verticalArrangement = Arrangement.Center
                            ) {
                                when (slide) {
                                    0 -> SlideUnpackIntro(report)
                                    1 -> SlideFavoriteArtist(report)
                                    2 -> SlideOnRepeatTrack(report)
                                    3 -> SlideTopFiveInteractive(report)
                                    4 -> SlideMusicColorDna(report)
                                    5 -> SlideBiorhythmFacts(report)
                                    6 -> SlideFavoritePlayer(report)
                                    else -> SlideMusicPersona(report)
                                }
                            }
                        } else {
                            SlideCollectiblePoster(report, onShareReport)
                        }
                    }
                }
            }

            if (currentSlide < TOTAL_SLIDES - 1) {
                Text(
                    text = "Нажми справа — дальше • Удерживай — пауза",
                    color = YandexColors.TextMuted,
                    fontSize = 11.sp,
                    modifier = Modifier.align(Alignment.CenterHorizontally)
                )
            }
        }
    }
}

@Composable
private fun WrappedFluidBackground(
    slide: Int,
    backdropUrl: String?,
    fallbackTitle: String,
    paused: Boolean = false
) {
    val rawPalette = when (slide) {
        0 -> Triple(YandexColors.Yellow, YandexColors.WavePink, YandexColors.WaveViolet)
        1 -> Triple(YandexColors.WavePink, YandexColors.Yellow, YandexColors.WaveViolet)
        2 -> Triple(Color(0xFFB8FF3C), YandexColors.WaveCyan, YandexColors.WaveViolet)
        3 -> Triple(YandexColors.WaveCyan, YandexColors.Yellow, YandexColors.WavePink)
        4 -> Triple(
            Color(0xFF00D4FF),
            YandexColors.WaveViolet,
            YandexColors.WavePink
        )
        5 -> Triple(YandexColors.WaveEmerald, YandexColors.WaveCyan, YandexColors.Yellow)
        6 -> Triple(Color(0xFF2AABEE), YandexColors.WaveEmerald, YandexColors.Yellow)
        7 -> Triple(YandexColors.WaveViolet, YandexColors.Yellow, YandexColors.WaveEmerald)
        else -> Triple(YandexColors.Yellow, YandexColors.WavePink, YandexColors.WaveCyan)
    }
    val pal0 by animateColorAsState(rawPalette.first, tween(520), label = "storyPal0")
    val pal1 by animateColorAsState(rawPalette.second, tween(520), label = "storyPal1")
    val pal2 by animateColorAsState(rawPalette.third, tween(520), label = "storyPal2")
    val palette = Triple(pal0, pal1, pal2)

    val watermark = when (slide) {
        0 -> "ИТОГИ"
        1 -> "#1"
        2 -> "ХИТ"
        3 -> "ЧАРТ"
        4 -> "ДНК"
        5 -> "РИТМ"
        6 -> "ПЛЕЕР"
        7 -> "ВАЙБ"
        else -> "ПОСТЕР"
    }

    val bgTime = rememberContinuousTimeSec(active = !paused, seedFromWallClock = true, targetFps = 24)

    Box(modifier = Modifier.fillMaxSize()) {
        AnimatedContent(
            targetState = backdropUrl,
            transitionSpec = { fadeIn(tween(420)) togetherWith fadeOut(tween(420)) },
            label = "storyBackdropFade"
        ) { url ->
            if (!url.isNullOrBlank()) {
                ArtworkImage(
                    imageUrl = url,
                    fallbackTitle = fallbackTitle,
                    cornerRadius = 0.dp,
                    modifier = Modifier
                        .fillMaxSize()
                        .blur(20.dp)
                        .alpha(0.30f)
                )
            } else {
                Image(
                    painter = painterResource(id = R.drawable.art_vibe_card),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxSize()
                        .alpha(0.22f)
                )
            }
        }

        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val drift = bgTime.value * 0.65f
            drawRect(
                brush = Brush.linearGradient(
                    colors = listOf(Color(0xD407070C), Color(0xBD0D0B16), Color(0xDC06060A)),
                    start = Offset.Zero,
                    end = Offset(w, h)
                )
            )

            // Diagonal ambient wash tailored per slide palette (no plain drawCircle blobs!)
            drawRect(
                brush = Brush.linearGradient(
                    colorStops = arrayOf(
                        0.0f to palette.first.copy(alpha = 0.24f),
                        0.48f to palette.second.copy(alpha = 0.14f),
                        1.0f to palette.third.copy(alpha = 0.22f)
                    ),
                    start = Offset(w * (0.15f + 0.10f * cos(drift)), 0f),
                    end = Offset(w * (0.85f - 0.10f * sin(drift)), h)
                )
            )

            // 3 undulating silk aurora wave ribbons
            val ribbons = listOf(
                Triple(0.24f, 44f, palette.first.copy(alpha = 0.22f)),
                Triple(0.54f, 52f, palette.second.copy(alpha = 0.18f)),
                Triple(0.80f, 38f, palette.third.copy(alpha = 0.18f))
            )
            ribbons.forEachIndexed { idx, (yFrac, ampDp, rCol) ->
                val yMid = h * yFrac
                val amp = ampDp.dp.toPx()
                val sh = drift + idx * 1.9f
                val s1 = sin(sh) * amp
                val s2 = cos(sh * 0.9f) * amp
                val path = Path().apply {
                    moveTo(-w * 0.06f, yMid + s1 * 0.6f)
                    cubicTo(w * 0.30f, yMid - s2, w * 0.68f, yMid + s1, w * 1.06f, yMid - s2 * 0.5f)
                }
                drawPath(
                    path = path,
                    brush = Brush.horizontalGradient(listOf(Color.Transparent, rCol, Color.Transparent)),
                    style = Stroke(width = (3.0f - idx * 0.6f).dp.toPx(), cap = StrokeCap.Round)
                )
                val glowPath = Path().apply {
                    addPath(path)
                    lineTo(w * 1.06f, minOf(h, yMid + h * 0.28f))
                    lineTo(-w * 0.06f, minOf(h, yMid + h * 0.28f))
                    close()
                }
                drawPath(
                    path = glowPath,
                    brush = Brush.verticalGradient(
                        listOf(rCol.copy(alpha = 0.16f), Color.Transparent),
                        startY = yMid - amp,
                        endY = minOf(h, yMid + h * 0.28f)
                    )
                )
            }

            // Slide-specific geometric stage framing motif
            when (slide) {
                0 -> { // Sound-horizon arcs from bottom-left
                    val origin = Offset(0f, h * 0.92f)
                    for (rIdx in 1..4) {
                        drawCircle(
                            color = palette.first.copy(alpha = 0.09f - rIdx * 0.015f),
                            radius = (110f + rIdx * 72f + 12f * sin(drift + rIdx)).dp.toPx(),
                            center = origin,
                            style = Stroke(width = 1.dp.toPx())
                        )
                    }
                }
                1 -> { // Concert stage spotlight beams from top corners
                    val sway = sin(drift) * w * 0.06f
                    val beam = Path().apply {
                        moveTo(w * 0.18f, 0f); lineTo(w * 0.42f, 0f)
                        lineTo(w * 0.72f + sway, h * 0.85f); lineTo(w * 0.12f + sway, h * 0.85f); close()
                    }
                    drawPath(beam, Brush.verticalGradient(listOf(palette.first.copy(alpha = 0.10f), Color.Transparent)))
                }
                2 -> { // Stroboscopic turntable pitch dots on right edge
                    for (d in 0 until 18) {
                        val yy = h * (0.14f + d * 0.042f)
                        val pulse = 0.25f + 0.75f * abs(sin(drift * 2f + d * 0.45f))
                        drawCircle(
                            color = palette.first.copy(alpha = 0.20f * pulse),
                            radius = (1.6f + pulse * 1.4f).dp.toPx(),
                            center = Offset(w - 14.dp.toPx(), yy)
                        )
                    }
                }
                3 -> { // Equalizer dB gridlines
                    for (g in 1..6) {
                        val yy = h * (g / 7f)
                        drawLine(
                            color = Color.White.copy(alpha = 0.045f),
                            start = Offset(0f, yy),
                            end = Offset(w, yy),
                            strokeWidth = 0.8.dp.toPx(),
                            pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 10f), drift * 8f)
                        )
                    }
                }
                4 -> { // Rotating prism ring upper-right
                    val pc = Offset(w * 0.88f, h * 0.16f)
                    drawCircle(color = palette.first.copy(alpha = 0.14f), radius = 84.dp.toPx(), center = pc, style = Stroke(width = 1.2.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 10f), drift * 22f)))
                    drawCircle(color = palette.second.copy(alpha = 0.12f), radius = 56.dp.toPx(), center = pc, style = Stroke(width = 1.dp.toPx()))
                }
                5 -> { // Celestial orbit arcs
                    drawArc(
                        color = palette.first.copy(alpha = 0.12f),
                        startAngle = 190f, sweepAngle = 160f, useCenter = false,
                        topLeft = Offset(-w * 0.2f, h * 0.12f),
                        size = Size(w * 1.4f, h * 0.45f),
                        style = Stroke(width = 1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 12f), 0f))
                    )
                }
                6 -> { // Diagonal holographic guilloche lines
                    for (l in -2..8) {
                        val sx = l * w * 0.22f + sin(drift) * 14f
                        drawLine(
                            color = palette.first.copy(alpha = 0.055f),
                            start = Offset(sx, 0f),
                            end = Offset(sx - w * 0.35f, h),
                            strokeWidth = 1.dp.toPx()
                        )
                    }
                }
                else -> { // Collector corner ticks
                    val m = 18.dp.toPx(); val len = 20.dp.toPx(); val tc = palette.first.copy(alpha = 0.28f)
                    drawLine(tc, Offset(m, m), Offset(m + len, m), 1.4.dp.toPx())
                    drawLine(tc, Offset(m, m), Offset(m, m + len), 1.4.dp.toPx())
                    drawLine(tc, Offset(w - m, h - m), Offset(w - m - len, h - m), 1.4.dp.toPx())
                    drawLine(tc, Offset(w - m, h - m), Offset(w - m, h - m - len), 1.4.dp.toPx())
                }
            }

            // 14 drifting glowing sound-spark bokeh particles
            val normDrift = drift / (2.0 * PI).toFloat()
            for (p in 0 until 14) {
                val xBase = ((p * 0.31f + 0.08f) % 0.92f) + 0.04f
                val yWrap = (((p * 0.17f + 0.1f) - normDrift * (0.4f + (p % 3) * 0.22f)) % 1f + 1f) % 1f
                val px = w * xBase + sin(drift + p * 1.4f) * 12.dp.toPx()
                val py = h * yWrap
                val fade = sin(yWrap * PI).toFloat().coerceIn(0f, 1f)
                val col = when (p % 3) { 0 -> palette.first; 1 -> palette.second; else -> palette.third }
                val pr = (1.8f + (p % 4) * 1.1f).dp.toPx()
                drawCircle(color = col.copy(alpha = fade * 0.26f), radius = pr * 2.2f, center = Offset(px, py))
                drawCircle(color = Color.White.copy(alpha = fade * 0.42f), radius = pr * 0.5f, center = Offset(px, py))
            }
        }

        // Oversized diagonal editorial watermark kept safely inside viewport bounds
        val wmSize = if (watermark.length >= 5) 56.sp else 78.sp
        Text(
            text = watermark,
            color = Color.White.copy(alpha = 0.055f),
            fontSize = wmSize,
            fontWeight = FontWeight.Black,
            letterSpacing = 2.sp,
            maxLines = 1,
            softWrap = false,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .navigationBarsPadding()
                .padding(end = 16.dp, bottom = 112.dp)
                .graphicsLayer { rotationZ = -10f }
        )
    }
}

@Composable
private fun SlideUnpackIntro(report: PeriodReport) {
    val coverUrls = remember(report.topTracks, report.topArtists) {
        val list = report.topTracks.mapNotNull { it.coverUrl ?: it.artistImageUrl }
            .ifEmpty { report.topArtists.mapNotNull { it.imageUrl } }
        list.distinct().take(3)
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        StaggeredReveal(delayMs = 0) {
            YandexStickerBadge(
                text = "РАСПАКОВКА ${report.periodLabel.uppercase()}",
                bgColor = YandexColors.Yellow,
                textColor = YandexColors.OnYellow,
                rotationDeg = -2.5f
            )
        }

        if (coverUrls.isNotEmpty()) {
            StaggeredReveal(delayMs = 70) {
                FannedCoverCollage(
                    urls = coverUrls,
                    fallbackTitle = report.persona.title,
                    modifier = Modifier.padding(vertical = 4.dp)
                )
            }
        }

        StaggeredReveal(delayMs = 140) {
            val waveTime = rememberContinuousTimeSec(active = !LocalStoryPaused.current, seedFromWallClock = true, targetFps = 24)
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                AnimatedCounterText(
                    targetValue = report.totalMinutes,
                    suffix = "",
                    color = YandexColors.Yellow,
                    fontSize = 64.sp
                )
                Text(
                    text = "минут на своей волне",
                    color = Color.White,
                    fontSize = 26.sp,
                    lineHeight = 30.sp,
                    fontWeight = FontWeight.ExtraBold
                )
                // Live 32-bar mirrored master audio waveform timeline strip
                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(26.dp)
                ) {
                    val count = 32
                    val gap = 3.dp.toPx()
                    val bw = ((size.width - gap * (count - 1)) / count).coerceAtLeast(2f)
                    val cy = size.height / 2f
                    val p = waveTime.value * 1.9f
                    for (i in 0 until count) {
                        val env = sin((i.toFloat() / (count - 1)) * PI).toFloat()
                        val amp = (0.28f + 0.72f * abs(sin(p + i * 0.52f))) * env
                        val bh = maxOf(3.dp.toPx(), size.height * amp)
                        val col = when {
                            i < count / 3 -> YandexColors.Yellow
                            i < (count * 2) / 3 -> YandexColors.WavePink
                            else -> YandexColors.WaveCyan
                        }
                        drawRoundRect(
                            color = col.copy(alpha = 0.45f + amp * 0.50f),
                            topLeft = Offset(i * (bw + gap), cy - bh / 2f),
                            size = Size(bw, bh),
                            cornerRadius = CornerRadius(bw / 2f, bw / 2f)
                        )
                    }
                }
            }
        }

        StaggeredReveal(delayMs = 220) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = report.funComparison,
                    color = Color.White.copy(alpha = 0.88f),
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Medium
                )
                report.previousPeriodDeltaPercent?.let { delta ->
                    val sign = if (delta >= 0) "+" else ""
                    val bg = if (delta >= 0) YandexColors.WaveEmerald.copy(alpha = 0.20f) else YandexColors.WavePink.copy(alpha = 0.20f)
                    val fg = if (delta >= 0) YandexColors.WaveEmerald else YandexColors.WavePink
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(bg)
                            .padding(horizontal = 10.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = "$sign$delta% к прошлому периоду",
                            color = fg,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }

        StaggeredReveal(delayMs = 300) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                StoryStatBadge("${report.totalPlays}", "включений", Modifier.weight(1f))
                StoryStatBadge("${report.uniqueTracks}", "треков", Modifier.weight(1f))
                StoryStatBadge("${report.uniqueArtists}", "артистов", Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun SlideFavoriteArtist(report: PeriodReport) {
    val top = report.topArtists.firstOrNull()
    val ringTime = rememberContinuousTimeSec(active = !LocalStoryPaused.current, seedFromWallClock = true, targetFps = 24)

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        StaggeredReveal(delayMs = 0) {
            YandexStickerBadge(
                text = "ТВОЙ ФАВОРИТ #1",
                bgColor = YandexColors.WavePink,
                textColor = Color.White,
                rotationDeg = -2.2f
            )
        }

        if (top != null) {
            StaggeredReveal(delayMs = 80) {
                Box(
                    modifier = Modifier.size(204.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val ringAngle = ringTime.value * 48f
                        val rotRad = (ringAngle * PI / 180.0).toFloat()
                        val innerR = size.minDimension * 0.39f
                        val maxBar = 14.dp.toPx()
                        // 36-spoke radial equalizer crown
                        for (i in 0 until 36) {
                            val ang = rotRad + (i / 36f) * (2.0 * PI).toFloat()
                            val amp = 0.35f + 0.65f * abs(sin(i * 0.72f + rotRad * 2f))
                            val len = maxBar * amp
                            val col = when (i % 3) {
                                0 -> YandexColors.Yellow
                                1 -> YandexColors.WavePink
                                else -> YandexColors.WaveViolet
                            }
                            drawLine(
                                color = col.copy(alpha = 0.65f + amp * 0.30f),
                                start = Offset(center.x + cos(ang) * innerR, center.y + sin(ang) * innerR),
                                end = Offset(center.x + cos(ang) * (innerR + len), center.y + sin(ang) * (innerR + len)),
                                strokeWidth = 2.4.dp.toPx(),
                                cap = StrokeCap.Round
                            )
                        }
                        // Counter-rotating dashed orbit ring
                        drawCircle(
                            color = Color.White.copy(alpha = 0.24f),
                            radius = size.minDimension * 0.49f,
                            style = Stroke(
                                width = 1.dp.toPx(),
                                pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 10f), -ringAngle * 0.8f)
                            )
                        )
                    }
                    ArtworkImage(
                        imageUrl = top.imageUrl,
                        fallbackTitle = top.artistName,
                        isCircle = true,
                        expandable = true,
                        expandTitle = top.artistName,
                        expandSubtitle = "Фаворит #1",
                        modifier = Modifier
                            .size(152.dp)
                            .border(2.dp, YandexColors.Yellow.copy(alpha = 0.75f), CircleShape)
                    )
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .offset(x = (-14).dp, y = (-10).dp)
                            .clip(RoundedCornerShape(50))
                            .background(YandexColors.Yellow)
                            .border(2.dp, Color(0xFF0A0A0C), RoundedCornerShape(50))
                            .padding(horizontal = 12.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = "#1",
                            color = YandexColors.OnYellow,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Black
                        )
                    }
                }
            }

            StaggeredReveal(delayMs = 160) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = top.artistName,
                        color = Color.White,
                        fontSize = 34.sp,
                        lineHeight = 38.sp,
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Row(
                        verticalAlignment = Alignment.Bottom,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        AnimatedCounterText(
                            targetValue = top.sharePercent,
                            suffix = "%",
                            color = YandexColors.Yellow,
                            fontSize = 26.sp
                        )
                        Text(
                            text = "всей музыки • ${top.playCount}× • ${top.listenedMinutes} мин",
                            color = Color.White.copy(alpha = 0.85f),
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(bottom = 3.dp)
                        )
                    }
                }
            }

            StaggeredReveal(delayMs = 240) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(Color.White.copy(alpha = 0.09f))
                        .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(16.dp))
                        .padding(horizontal = 14.dp, vertical = 12.dp)
                ) {
                    Text(
                        text = "Главный трек: ${top.topTrackTitle}",
                        color = Color.White,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            val runners = report.topArtists.drop(1).take(2)
            if (runners.isNotEmpty()) {
                StaggeredReveal(delayMs = 310) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        runners.forEachIndexed { idx, r ->
                            Row(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .background(Color.White.copy(alpha = 0.09f))
                                    .padding(start = 4.dp, end = 10.dp, top = 4.dp, bottom = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                ArtworkImage(
                                    imageUrl = r.imageUrl,
                                    fallbackTitle = r.artistName,
                                    isCircle = true,
                                    modifier = Modifier.size(22.dp)
                                )
                                Text(
                                    text = "#${idx + 2} ${r.artistName}",
                                    color = Color.White.copy(alpha = 0.86f),
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SlideOnRepeatTrack(report: PeriodReport) {
    val top = report.topTracks.firstOrNull()
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        StaggeredReveal(delayMs = 0) {
            YandexStickerBadge(
                text = "НА РЕПИТЕ",
                bgColor = Color(0xFFB8FF3C),
                textColor = Color(0xFF0A0D10),
                rotationDeg = -2.8f
            )
        }

        if (top != null) {
            StaggeredReveal(delayMs = 80) {
                SpinningVinylArt(
                    coverUrl = top.coverUrl ?: top.artistImageUrl,
                    trackTitle = top.title,
                    fallbackTitle = top.artistName,
                    accentColor = YandexColors.Yellow
                )
            }

            StaggeredReveal(delayMs = 170) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = top.title,
                        color = Color.White,
                        fontSize = 31.sp,
                        lineHeight = 35.sp,
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = top.artistName,
                        color = Color.White.copy(alpha = 0.82f),
                        fontSize = 18.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = top.genre,
                            color = YandexColors.WaveCyan,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(YandexColors.WaveCyan.copy(alpha = 0.16f))
                                .padding(horizontal = 9.dp, vertical = 3.dp)
                        )
                        if (top.releaseYear != null || top.bpm != null) {
                            val meta = listOfNotNull(
                                top.releaseYear?.toString(),
                                top.bpm?.let { "$it BPM" }
                            ).joinToString(" · ")
                            Text(
                                text = meta,
                                color = Color.White.copy(alpha = 0.85f),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .background(Color.White.copy(alpha = 0.10f))
                                    .padding(horizontal = 9.dp, vertical = 3.dp)
                            )
                        }
                    }
                }
            }

            StaggeredReveal(delayMs = 260) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    StoryStatBadge("${top.playCount}×", "включений", Modifier.weight(1f))
                    StoryStatBadge("${top.maxPlaysInSingleDay}×", "пик за день", Modifier.weight(1f))
                    val thirdVal = if (top.avgCompletionPercent > 0) "${top.avgCompletionPercent}%" else "${top.listenedMinutes} м"
                    val thirdLabel = if (top.avgCompletionPercent > 0) "дослушан" else "в эфире"
                    StoryStatBadge(thirdVal, thirdLabel, Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun SlideTopFiveInteractive(report: PeriodReport) {
    var showTracks by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            YandexStickerBadge(
                text = "ТВОЙ ЧАРТ ТОП-5",
                bgColor = YandexColors.WaveCyan,
                textColor = Color(0xFF081014),
                rotationDeg = -2.0f
            )

            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(Color.White.copy(alpha = 0.12f))
                    .padding(3.dp),
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                StoryToggleChip(
                    label = "Артисты",
                    selected = !showTracks,
                    onClick = { showTracks = false }
                )
                StoryToggleChip(
                    label = "Треки",
                    selected = showTracks,
                    onClick = { showTracks = true }
                )
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (!showTracks) {
                val maxMins = (report.topArtists.maxOfOrNull { it.listenedMinutes } ?: 1).coerceAtLeast(1)
                report.topArtists.take(5).forEachIndexed { idx, artist ->
                    val isFirst = idx == 0
                    val ratio = (artist.listenedMinutes.toFloat() / maxMins.toFloat()).coerceIn(0.08f, 1f)
                    TopLeaderboardRow(
                        rank = idx + 1,
                        title = artist.artistName,
                        subtitle = "${artist.playCount}× • ${artist.listenedMinutes} мин",
                        imageUrl = artist.imageUrl,
                        isCircle = true,
                        ratio = ratio,
                        highlight = isFirst
                    )
                }
            } else {
                val maxPlays = (report.topTracks.maxOfOrNull { it.playCount } ?: 1).coerceAtLeast(1)
                report.topTracks.take(5).forEachIndexed { idx, track ->
                    val isFirst = idx == 0
                    val ratio = (track.playCount.toFloat() / maxPlays.toFloat()).coerceIn(0.08f, 1f)
                    TopLeaderboardRow(
                        rank = idx + 1,
                        title = track.title,
                        subtitle = "${track.artistName} • ${track.playCount}×",
                        imageUrl = track.coverUrl ?: track.artistImageUrl,
                        isCircle = false,
                        ratio = ratio,
                        highlight = isFirst
                    )
                }
            }
        }
    }
}

@Composable
private fun TopLeaderboardRow(
    rank: Int,
    title: String,
    subtitle: String,
    imageUrl: String?,
    isCircle: Boolean,
    ratio: Float,
    highlight: Boolean
) {
    val rankAccent = when (rank) {
        1 -> YandexColors.Yellow
        2 -> Color(0xFFCBD5E1)
        3 -> Color(0xFFF59E0B)
        else -> YandexColors.WaveCyan.copy(alpha = 0.72f)
    }
    val bg = if (highlight) YandexColors.Yellow.copy(alpha = 0.14f) else Color(0xBB14141D)
    val border = if (highlight) YandexColors.Yellow.copy(alpha = 0.60f) else rankAccent.copy(alpha = 0.22f)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(bg)
            .border(1.dp, border, RoundedCornerShape(16.dp))
            .padding(horizontal = 12.dp, vertical = 9.dp),
        verticalArrangement = Arrangement.spacedBy(7.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .width(28.dp)
                    .height(24.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(if (rank <= 3) rankAccent.copy(alpha = 0.22f) else Color.White.copy(alpha = 0.08f))
                    .border(0.7.dp, rankAccent.copy(alpha = if (rank <= 3) 0.55f else 0.16f), RoundedCornerShape(8.dp)),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "0$rank",
                    color = rankAccent,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Black,
                    style = LocalTextStyle.current.copy(fontFeatureSettings = "tnum")
                )
            }
            ArtworkImage(
                imageUrl = imageUrl,
                fallbackTitle = title,
                isCircle = isCircle,
                cornerRadius = if (isCircle) 22.dp else 8.dp,
                expandable = true,
                expandTitle = title,
                expandSubtitle = subtitle,
                modifier = Modifier
                    .size(38.dp)
                    .border(0.8.dp, rankAccent.copy(alpha = 0.45f), if (isCircle) CircleShape else RoundedCornerShape(8.dp))
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    color = Color.White,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = subtitle,
                    color = if (highlight) YandexColors.Yellow else YandexColors.TextSecondary,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        // 18-segment studio LED VU intensity meter
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp)
        ) {
            val segs = 18
            val gap = 2.6.dp.toPx()
            val sw = ((size.width - gap * (segs - 1)) / segs).coerceAtLeast(2f)
            val lit = (ratio * segs).roundToInt().coerceIn(1, segs)
            val r = CornerRadius(2.dp.toPx(), 2.dp.toPx())
            for (s in 0 until segs) {
                val col = when {
                    s >= lit -> Color.White.copy(alpha = 0.08f)
                    highlight -> if (s >= 13) Color.White else YandexColors.Yellow
                    s >= 13 -> YandexColors.WavePink
                    else -> rankAccent
                }
                drawRoundRect(
                    color = col,
                    topLeft = Offset(s * (sw + gap), 0f),
                    size = Size(sw, size.height),
                    cornerRadius = r
                )
            }
        }
    }
}

@Composable
private fun SlideMusicColorDna(report: PeriodReport) {
    val genres = report.genreStats.take(4)
    val c0 = genres.getOrNull(0)?.let { Color(it.colorHex) } ?: YandexColors.WaveCyan
    val c1 = genres.getOrNull(1)?.let { Color(it.colorHex) } ?: YandexColors.WavePink
    val c2 = genres.getOrNull(2)?.let { Color(it.colorHex) } ?: YandexColors.Yellow

    val auraTime = rememberContinuousTimeSec(active = !LocalStoryPaused.current, seedFromWallClock = true, targetFps = 24)

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        StaggeredReveal(delayMs = 0) {
            YandexStickerBadge(
                text = "ЦВЕТ ТВОЕЙ МУЗЫКИ",
                bgColor = Color.White,
                textColor = Color(0xFF0A0A0C),
                rotationDeg = -2.0f
            )
        }

        // Animated Chromatic Frequency Prism & Intertwined 3-Wave Harmonic Oscilloscope
        StaggeredReveal(delayMs = 70) {
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(126.dp)
            ) {
                val w = size.width
                val h = size.height
                val cy = h * 0.5f
                val cx = w * 0.5f
                val p = auraTime.value * 1.45f

                // Central rotating dashed prism ring
                drawCircle(
                    color = c0.copy(alpha = 0.20f),
                    radius = h * 0.44f,
                    center = Offset(cx, cy),
                    style = Stroke(
                        width = 1.4.dp.toPx(),
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f), p * 26f)
                    )
                )
                drawCircle(
                    brush = Brush.radialGradient(
                        listOf(c1.copy(alpha = 0.22f), Color.Transparent),
                        center = Offset(cx, cy),
                        radius = h * 0.46f
                    ),
                    radius = h * 0.46f,
                    center = Offset(cx, cy)
                )

                // 3 intertwined harmonic sinusoidal waves in the top 3 genre colors
                val waveDefs = listOf(
                    Triple(c0, 2.6f, 0f),
                    Triple(c1, 3.8f, 2.0f),
                    Triple(c2, 1.9f, 4.1f)
                )
                waveDefs.forEachIndexed { idx, (wCol, freq, offset) ->
                    val path = Path()
                    val steps = 48
                    val maxAmp = h * (0.36f - idx * 0.05f)
                    for (i in 0..steps) {
                        val t = i.toFloat() / steps.toFloat()
                        val x = t * w
                        val env = sin(t * PI).toFloat()
                        val y = cy + sin(t * freq * PI + p + offset).toFloat() * maxAmp * env
                        if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                    }
                    drawPath(
                        path = path,
                        color = wCol.copy(alpha = 0.88f),
                        style = Stroke(width = (2.6f - idx * 0.35f).dp.toPx(), cap = StrokeCap.Round)
                    )
                    // Glowing node traveling along each wave (continuous wrap, zero jump)
                    val nt = ((auraTime.value * 0.22f + idx * 0.33f) % 1f)
                    val nx = nt * w
                    val nEnv = sin(nt * PI).toFloat()
                    val ny = cy + sin(nt * freq * PI + p + offset).toFloat() * maxAmp * nEnv
                    drawCircle(color = wCol.copy(alpha = 0.32f), radius = 8.dp.toPx(), center = Offset(nx, ny))
                    drawCircle(color = Color.White, radius = 3.2.dp.toPx(), center = Offset(nx, ny))
                }
            }
        }

        StaggeredReveal(delayMs = 150) {
            val topGenre = genres.firstOrNull()
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = topGenre?.genre ?: "Свободная волна",
                    color = Color.White,
                    fontSize = 32.sp,
                    lineHeight = 36.sp,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                if (topGenre != null) {
                    Text(
                        text = "${topGenre.sharePercent}% эфира • ${topGenre.listenedMinutes} минут",
                        color = c0,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        StaggeredReveal(delayMs = 230) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                genres.forEach { g ->
                    val gColor = Color(g.colorHex)
                    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = g.genre,
                                color = Color.White,
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            if (g.topArtistAvatars.isNotEmpty()) {
                                Spacer(modifier = Modifier.width(8.dp))
                                Box(
                                    modifier = Modifier
                                        .width((18 + (g.topArtistAvatars.size - 1) * 9).dp)
                                        .height(18.dp)
                                ) {
                                    g.topArtistAvatars.forEachIndexed { idx, url ->
                                        ArtworkImage(
                                            imageUrl = url,
                                            fallbackTitle = g.genre,
                                            isCircle = true,
                                            modifier = Modifier
                                                .offset(x = (idx * 9).dp)
                                                .size(18.dp)
                                                .border(1.dp, Color(0xFF0E0E14), CircleShape)
                                        )
                                    }
                                }
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "${g.sharePercent}%",
                                color = gColor,
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 14.sp
                            )
                        }
                        // 20-segment chromatic genre LED bar
                        Canvas(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(9.dp)
                        ) {
                            val segs = 20
                            val gap = 2.6.dp.toPx()
                            val sw = ((size.width - gap * (segs - 1)) / segs).coerceAtLeast(2f)
                            val lit = ((g.sharePercent / 100f).coerceIn(0.05f, 1f) * segs).roundToInt().coerceIn(1, segs)
                            val r = CornerRadius(2.5.dp.toPx(), 2.5.dp.toPx())
                            for (s in 0 until segs) {
                                drawRoundRect(
                                    color = if (s < lit) gColor.copy(alpha = 0.58f + (s.toFloat() / segs) * 0.42f) else Color.White.copy(alpha = 0.10f),
                                    topLeft = Offset(s * (sw + gap), 0f),
                                    size = Size(sw, size.height),
                                    cornerRadius = r
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SlideBiorhythmFacts(report: PeriodReport) {
    var animStarted by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { animStarted = true }
    val grow by animateFloatAsState(
        targetValue = if (animStarted) 1f else 0f,
        animationSpec = tween(750, easing = FastOutSlowInEasing),
        label = "skylineGrow"
    )

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        StaggeredReveal(delayMs = 0) {
            YandexStickerBadge(
                text = "КОГДА ТЫ НА ВОЛНЕ",
                bgColor = YandexColors.WaveEmerald,
                textColor = Color(0xFF061611),
                rotationDeg = -2.0f
            )
        }

        StaggeredReveal(delayMs = 80) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = report.peakDayPeriodLabel,
                    color = Color.White,
                    fontSize = 29.sp,
                    lineHeight = 33.sp,
                    fontWeight = FontWeight.ExtraBold
                )
                Text(
                    text = "Твоё главное время суток для музыки",
                    color = Color.White.copy(alpha = 0.72f),
                    fontSize = 14.sp
                )
            }
        }

        // Animated growing 24-Hour Day/Night Horizon Wave with pulsing peak orb
        StaggeredReveal(delayMs = 150) {
            val hourly = report.hourlyMinutes
            val maxHour = (hourly.maxOrNull() ?: 1).coerceAtLeast(1)
            val peakHour = remember(hourly) {
                hourly.indices.maxByOrNull { hourly[it] } ?: 18
            }
            val bioTime = rememberContinuousTimeSec(active = !LocalStoryPaused.current, seedFromWallClock = true, targetFps = 24)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(Color(0xCC0E0E15))
                    .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(18.dp))
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Ночь · Утро · День · Вечер", color = Color.White.copy(alpha = 0.62f), fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(YandexColors.Yellow.copy(alpha = 0.18f))
                            .padding(horizontal = 8.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = "Пик %02d:00".format(peakHour),
                            color = YandexColors.Yellow,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }
                }
                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(106.dp)
                ) {
                    val w = size.width
                    val h = size.height
                    val topPad = 14.dp.toPx()
                    val bottomPad = 6.dp.toPx()
                    val usableH = (h - topPad - bottomPad).coerceAtLeast(1f)
                    val zoneCols = listOf(YandexColors.WaveViolet, YandexColors.WaveEmerald, YandexColors.WaveCyan, YandexColors.Yellow)
                    val bandW = w / 4f
                    for (b in 0..3) {
                        drawRect(
                            color = zoneCols[b].copy(alpha = 0.08f),
                            topLeft = Offset(b * bandW, 0f),
                            size = Size(bandW, h)
                        )
                        if (b > 0) {
                            drawLine(
                                color = Color.White.copy(alpha = 0.12f),
                                start = Offset(b * bandW, 0f),
                                end = Offset(b * bandW, h - bottomPad),
                                strokeWidth = 0.8.dp.toPx(),
                                pathEffect = PathEffect.dashPathEffect(floatArrayOf(4f, 5f), 0f)
                            )
                        }
                    }

                    val pts = (0 until 24).map { hr ->
                        val mins = hourly.getOrElse(hr) { 0 }
                        val ratio = ((mins.toFloat() / maxHour.toFloat()) * grow).coerceIn(0f, 1f)
                        Offset((hr / 23f) * w, topPad + usableH * (1f - ratio))
                    }
                    val strokePath = Path().apply {
                        moveTo(pts.first().x, pts.first().y)
                        for (i in 0 until 23) {
                            val cx = (pts[i].x + pts[i + 1].x) / 2f
                            cubicTo(cx, pts[i].y, cx, pts[i + 1].y, pts[i + 1].x, pts[i + 1].y)
                        }
                    }
                    val fillPath = Path().apply {
                        addPath(strokePath)
                        lineTo(w, h - bottomPad)
                        lineTo(0f, h - bottomPad)
                        close()
                    }
                    drawPath(fillPath, Brush.horizontalGradient(zoneCols.map { it.copy(alpha = 0.30f) }))
                    drawPath(fillPath, Brush.verticalGradient(listOf(Color.Transparent, Color(0xCC0E0E15)), startY = topPad, endY = h - bottomPad))
                    drawPath(strokePath, Brush.horizontalGradient(zoneCols), style = Stroke(width = 2.6.dp.toPx(), cap = StrokeCap.Round))

                    // Pulsing beacon orb at peak hour
                    val pk = pts[peakHour.coerceIn(0, 23)]
                    val pulse = 0.5f + 0.5f * sin(bioTime.value * 3.1f)
                    drawCircle(YandexColors.Yellow.copy(alpha = 0.22f + pulse * 0.20f), radius = (10f + pulse * 4f).dp.toPx(), center = pk)
                    drawCircle(YandexColors.Yellow, radius = 4.5.dp.toPx(), center = pk)
                    drawCircle(Color.White, radius = 2.dp.toPx(), center = pk)
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    listOf("00:00", "06:00", "12:00", "18:00", "23:00").forEach { lbl ->
                        Text(
                            text = lbl,
                            color = YandexColors.TextMuted,
                            fontSize = 10.sp
                        )
                    }
                }
            }
        }

        // 2x2 Editorial Fact Grid
        StaggeredReveal(delayMs = 240) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    StoryStatBadge(
                        value = "${report.peakDateMinutes} мин",
                        label = "пик ${report.peakDateLabel}",
                        modifier = Modifier.weight(1f)
                    )
                    StoryStatBadge(
                        value = "${report.streakDays} дн.",
                        label = "лучшая серия",
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    StoryStatBadge(
                        value = "${report.avgSessionMinutes} мин",
                        label = "средняя сессия",
                        modifier = Modifier.weight(1f)
                    )
                    val fourthVal = report.averageReleaseYear?.let { "$it г." } ?: "${report.listeningSessionsCount}"
                    val fourthLbl = if (report.averageReleaseYear != null) "средняя эпоха" else "сессий эфира"
                    StoryStatBadge(
                        value = fourthVal,
                        label = fourthLbl,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SlideMusicPersona(report: PeriodReport) {
    val persona = report.persona
    val accent = Color(persona.accentHex)

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        StaggeredReveal(delayMs = 0) {
            YandexStickerBadge(
                text = persona.badgeTag,
                bgColor = accent,
                textColor = YandexColors.OnYellow,
                rotationDeg = -2.2f
            )
        }

        StaggeredReveal(delayMs = 80) {
            val holoTime = rememberContinuousTimeSec(active = !LocalStoryPaused.current, seedFromWallClock = true, targetFps = 24)
            // Holographic VIP Festival Backstage Pass
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(26.dp))
                    .background(Color(0xDA12121B))
                    .border(
                        width = 1.4.dp,
                        brush = Brush.linearGradient(
                            listOf(accent.copy(alpha = 0.85f), Color.White.copy(alpha = 0.35f), YandexColors.WaveCyan.copy(alpha = 0.65f))
                        ),
                        shape = RoundedCornerShape(26.dp)
                    )
            ) {
                // Continuous C∞ Lissajous dual holographic radial shimmer (zero modulo jump / reset!)
                Canvas(modifier = Modifier.matchParentSize()) {
                    val phase = holoTime.value * 0.85f
                    val w = size.width
                    val h = size.height
                    val c1 = Offset(
                        x = w * (0.50f + 0.42f * sin(phase)),
                        y = h * (0.45f + 0.30f * cos(phase * 0.7f))
                    )
                    drawRect(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                accent.copy(alpha = 0.18f),
                                Color.White.copy(alpha = 0.06f),
                                Color.Transparent
                            ),
                            center = c1,
                            radius = w * 0.68f
                        )
                    )
                    val c2 = Offset(
                        x = w * (0.50f - 0.38f * cos(phase * 0.65f)),
                        y = h * (0.55f + 0.28f * sin(phase * 0.9f))
                    )
                    drawRect(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                YandexColors.WaveCyan.copy(alpha = 0.14f),
                                Color.Transparent
                            ),
                            center = c2,
                            radius = w * 0.60f
                        )
                    )
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    // Die-cut lanyard slot + micro header
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "VIP BACKSTAGE",
                            color = accent,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Black,
                            letterSpacing = 1.2.sp
                        )
                        Box(
                            modifier = Modifier
                                .width(42.dp)
                                .height(8.dp)
                                .clip(RoundedCornerShape(50))
                                .background(Color(0xFF06060A))
                                .border(0.8.dp, Color.White.copy(alpha = 0.22f), RoundedCornerShape(50))
                        )
                        Text(
                            text = "VOLNA",
                            color = Color.White.copy(alpha = 0.55f),
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.8.sp
                        )
                    }

                    // Animated 9-bar vocal waveform emblem
                    Canvas(modifier = Modifier.size(72.dp, 26.dp)) {
                        val baseH = floatArrayOf(0.32f, 0.56f, 0.88f, 0.62f, 1.0f, 0.72f, 0.90f, 0.50f, 0.34f)
                        val gap = 3.5.dp.toPx()
                        val barW = ((size.width - gap * (baseH.size - 1)) / baseH.size).coerceAtLeast(3f)
                        val ph = holoTime.value * 2.2f
                        for (i in baseH.indices) {
                            val mod = 0.65f + 0.35f * abs(sin(ph + i * 0.7f))
                            val h = size.height * (baseH[i] * mod).coerceIn(0.20f, 1f)
                            drawRoundRect(
                                brush = Brush.verticalGradient(listOf(accent, YandexColors.WavePink)),
                                topLeft = Offset(i * (barW + gap), (size.height - h) / 2f),
                                size = Size(barW, h),
                                cornerRadius = CornerRadius(3.dp.toPx(), 3.dp.toPx())
                            )
                        }
                    }

                    Text(
                        text = persona.title,
                        color = Color.White,
                        fontSize = 32.sp,
                        lineHeight = 36.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                    Text(
                        text = persona.subtitle,
                        color = accent,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = persona.description,
                        color = Color.White.copy(alpha = 0.85f),
                        fontSize = 14.sp,
                        lineHeight = 19.sp
                    )

                    // Perforated ticket stub divider + waveform barcode + serial
                    Canvas(modifier = Modifier.fillMaxWidth().height(1.dp)) {
                        drawLine(
                            color = Color.White.copy(alpha = 0.22f),
                            start = Offset.Zero,
                            end = Offset(size.width, 0f),
                            strokeWidth = 1.dp.toPx(),
                            pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 6f), 0f)
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        StoryWaveformBarcode(
                            seed = report.totalMinutes + report.uniqueArtists * 7,
                            color = Color.White.copy(alpha = 0.72f),
                            modifier = Modifier.width(116.dp).height(20.dp)
                        )
                        Text(
                            text = "#${report.totalMinutes}-${report.uniqueArtists}",
                            color = accent.copy(alpha = 0.90f),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Black,
                            style = LocalTextStyle.current.copy(fontFeatureSettings = "tnum")
                        )
                    }
                }
            }
        }

        StaggeredReveal(delayMs = 200) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                StoryMetaPill("Топ-3 артиста: ${report.top3ArtistsSharePercent}%")
                StoryMetaPill("Новых артистов: ${report.newArtistsCount}")
                report.sourceStats.firstOrNull()?.let {
                    StoryMetaPill("Плеер #1: ${it.appName}")
                }
                report.averageReleaseYear?.let {
                    StoryMetaPill("Эпоха: $it г.")
                }
            }
        }
    }
}

private fun sourceAccentColor(group: MediaSourceGroup?): Color = when (group) {
    MediaSourceGroup.TELEGRAM -> Color(0xFF2AABEE)
    MediaSourceGroup.YANDEX_MUSIC -> YandexColors.Yellow
    MediaSourceGroup.VK_MUSIC -> Color(0xFF3A8BFF)
    MediaSourceGroup.YOUTUBE_MUSIC -> YandexColors.WavePink
    MediaSourceGroup.YOUTUBE -> Color(0xFFFF4D4F)
    MediaSourceGroup.LOCAL_AND_OTHER -> YandexColors.WaveEmerald
    null -> YandexColors.Yellow
}

@Composable
private fun SlideFavoritePlayer(report: PeriodReport) {
    val sources = report.sourceStats
    val top = sources.firstOrNull()
    val accent = sourceAccentColor(top?.group)
    val signalTime = rememberContinuousTimeSec(
        active = !LocalStoryPaused.current,
        seedFromWallClock = true,
        targetFps = 18
    )

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        StaggeredReveal(delayMs = 0) {
            YandexStickerBadge(
                text = "ЛЮБИМЫЙ ПЛЕЕР",
                bgColor = accent,
                textColor = if (accent == YandexColors.Yellow || accent == YandexColors.WaveEmerald) YandexColors.OnYellow else Color.White,
                rotationDeg = -2.0f
            )
        }

        if (top == null) {
            StaggeredReveal(delayMs = 80) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(24.dp))
                        .background(Color(0xD814141E))
                        .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(24.dp))
                        .padding(22.dp)
                ) {
                    Text(
                        text = "Послушай пару треков, чтобы увидеть, где звучит твоя музыка.",
                        color = Color.White,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
            return@Column
        }

        StaggeredReveal(delayMs = 80) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(26.dp))
                    .background(Color(0xDC12121B))
                    .border(1.4.dp, accent.copy(alpha = 0.58f), RoundedCornerShape(26.dp))
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Animated radio signal rings emblem
                    Box(
                        modifier = Modifier
                            .size(52.dp)
                            .clip(CircleShape)
                            .background(accent.copy(alpha = 0.16f))
                            .border(1.dp, accent.copy(alpha = 0.45f), CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Canvas(modifier = Modifier.size(34.dp)) {
                            val cx = size.width / 2f
                            val cy = size.height / 2f
                            val p = signalTime.value * 1.4f
                            for (i in 1..2) {
                                val phase = ((p + i * 0.5f) % 1f)
                                val r = size.minDimension * (0.20f + 0.30f * phase)
                                drawCircle(
                                    color = accent.copy(alpha = (1f - phase) * 0.72f),
                                    radius = r,
                                    center = Offset(cx, cy),
                                    style = Stroke(width = 1.8.dp.toPx())
                                )
                            }
                            drawCircle(
                                color = accent,
                                radius = 4.2.dp.toPx(),
                                center = Offset(cx, cy)
                            )
                        }
                    }

                    AnimatedCounterText(
                        targetValue = top.sharePercent,
                        suffix = "%",
                        color = accent,
                        fontSize = 44.sp
                    )
                }

                Text(
                    text = top.appName,
                    color = Color.White,
                    fontSize = 30.sp,
                    lineHeight = 34.sp,
                    fontWeight = FontWeight.Black,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )

                Text(
                    text = "${top.listenedMinutes} мин · ${top.playCount} прослушиваний",
                    color = Color.White.copy(alpha = 0.88f),
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    style = LocalTextStyle.current.copy(fontFeatureSettings = "tnum")
                )

                Text(
                    text = if (sources.size == 1) {
                        "100% верность одной площадке в этом периоде"
                    } else {
                        "Главный выбор среди ${sources.size} плееров"
                    },
                    color = YandexColors.TextSecondary,
                    fontSize = 13.sp,
                    lineHeight = 18.sp
                )
            }
        }

        if (sources.size > 1) {
            StaggeredReveal(delayMs = 170) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(22.dp))
                        .background(Color(0xC8111118))
                        .border(0.9.dp, Color.White.copy(alpha = 0.10f), RoundedCornerShape(22.dp))
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    // Segmented horizontal distribution bar
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(10.dp)
                            .clip(RoundedCornerShape(50)),
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        sources.take(5).forEach { src ->
                            val w = src.sharePercent.coerceAtLeast(3).toFloat()
                            Box(
                                modifier = Modifier
                                    .weight(w)
                                    .fillMaxHeight()
                                    .clip(RoundedCornerShape(50))
                                    .background(sourceAccentColor(src.group))
                            )
                        }
                    }

                    sources.take(4).forEach { src ->
                        val srcCol = sourceAccentColor(src.group)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(9.dp)
                                    .clip(CircleShape)
                                    .background(srcCol)
                            )
                            Text(
                                text = src.appName,
                                color = Color.White,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                text = "${src.listenedMinutes} мин",
                                color = YandexColors.TextSecondary,
                                fontSize = 12.sp,
                                style = LocalTextStyle.current.copy(fontFeatureSettings = "tnum")
                            )
                            Text(
                                text = "${src.sharePercent}%",
                                color = srcCol,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.ExtraBold,
                                style = LocalTextStyle.current.copy(fontFeatureSettings = "tnum")
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SlideCollectiblePoster(
    report: PeriodReport,
    onShareReport: (WrappedPosterStyle) -> Unit
) {
    var style by remember { mutableStateOf(WrappedPosterStyle.DARK) }

    val cardBg = when (style) {
        WrappedPosterStyle.DARK -> Brush.verticalGradient(listOf(Color(0xE8161522), Color(0xE80D0D12)))
        WrappedPosterStyle.YELLOW -> Brush.verticalGradient(listOf(Color(0xFFFFE536), Color(0xFFFFB800)))
        WrappedPosterStyle.NEON -> Brush.verticalGradient(listOf(Color(0xEB1A0A32), Color(0xEB090A18)))
    }
    val cardBorder = when (style) {
        WrappedPosterStyle.DARK -> Color.White.copy(alpha = 0.16f)
        WrappedPosterStyle.YELLOW -> Color(0xFF0C0C10).copy(alpha = 0.25f)
        WrappedPosterStyle.NEON -> YandexColors.WaveCyan.copy(alpha = 0.50f)
    }
    val primaryText = if (style == WrappedPosterStyle.YELLOW) Color(0xFF0C0C10) else Color.White
    val secondaryText = if (style == WrappedPosterStyle.YELLOW) Color(0xFF342902) else YandexColors.TextSecondary
    val accentText = when (style) {
        WrappedPosterStyle.DARK -> YandexColors.Yellow
        WrappedPosterStyle.YELLOW -> Color(0xFF0C0C10)
        WrappedPosterStyle.NEON -> Color(0xFFB8FF3C)
    }
    val innerBlockBg = if (style == WrappedPosterStyle.YELLOW) Color(0xEC101016) else Color.White.copy(alpha = 0.06f)

    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        YandexStickerBadge(
            text = "ОТКРЫТКА • ${report.periodLabel.uppercase()}",
            bgColor = YandexColors.Yellow,
            textColor = YandexColors.OnYellow,
            rotationDeg = -2.0f
        )

        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.Center
        ) {
            // Collectible Story Poster Preview
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(24.dp))
                    .background(cardBg)
                    .border(1.dp, cardBorder, RoundedCornerShape(24.dp))
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "${report.totalMinutes} мин",
                            color = accentText,
                            fontSize = 24.sp,
                            fontWeight = FontWeight.Black,
                            maxLines = 1
                        )
                        Text(
                            text = report.persona.title,
                            color = primaryText,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.ExtraBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = report.periodLabel,
                            color = secondaryText,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    val topArt = report.topArtists.firstOrNull()
                    if (topArt != null) {
                        Spacer(modifier = Modifier.width(10.dp))
                        ArtworkImage(
                            imageUrl = topArt.imageUrl,
                            fallbackTitle = topArt.artistName,
                            isCircle = true,
                            expandable = true,
                            expandTitle = topArt.artistName,
                            expandSubtitle = "Исполнитель #1",
                            modifier = Modifier
                                .size(52.dp)
                                .border(2.dp, accentText, CircleShape)
                        )
                    }
                }

                // Proportional Genre DNA bar
                val genres = report.genreStats.take(5)
                if (genres.isNotEmpty()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(7.dp)
                            .clip(RoundedCornerShape(50))
                    ) {
                        genres.forEach { g ->
                            Box(
                                modifier = Modifier
                                    .weight(g.listenedMinutes.coerceAtLeast(1).toFloat())
                                    .fillMaxHeight()
                                    .background(Color(g.colorHex))
                            )
                        }
                    }
                }

                // Side-by-side Top Artists & Top Tracks inside dark glass card
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(innerBlockBg)
                        .padding(10.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Text(
                            text = "ТОП АРТИСТОВ",
                            color = YandexColors.Yellow,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.ExtraBold,
                            maxLines = 1
                        )
                        report.topArtists.take(3).forEachIndexed { idx, a ->
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                ArtworkImage(
                                    imageUrl = a.imageUrl,
                                    fallbackTitle = a.artistName,
                                    isCircle = true,
                                    modifier = Modifier.size(20.dp)
                                )
                                Text(
                                    text = "${idx + 1}. ${a.artistName}",
                                    color = Color.White,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }

                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Text(
                            text = "ТОП ТРЕКОВ",
                            color = YandexColors.Yellow,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.ExtraBold,
                            maxLines = 1
                        )
                        report.topTracks.take(3).forEachIndexed { idx, t ->
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                ArtworkImage(
                                    imageUrl = t.coverUrl ?: t.artistImageUrl,
                                    fallbackTitle = t.artistName,
                                    cornerRadius = 4.dp,
                                    modifier = Modifier.size(20.dp)
                                )
                                Text(
                                    text = "${idx + 1}. ${t.title}",
                                    color = Color.White,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }

                // Perforated souvenir concert ticket tear line with side punch cutouts
                Box(modifier = Modifier.fillMaxWidth().height(16.dp), contentAlignment = Alignment.Center) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val cy = size.height / 2f
                        drawLine(
                            color = secondaryText.copy(alpha = 0.35f),
                            start = Offset(6.dp.toPx(), cy),
                            end = Offset(size.width - 6.dp.toPx(), cy),
                            strokeWidth = 1.dp.toPx(),
                            pathEffect = PathEffect.dashPathEffect(floatArrayOf(7f, 6f), 0f)
                        )
                        drawCircle(color = Color(0xFF0A0A10), radius = 7.dp.toPx(), center = Offset(-10.dp.toPx(), cy))
                        drawCircle(color = Color(0xFF0A0A10), radius = 7.dp.toPx(), center = Offset(size.width + 10.dp.toPx(), cy))
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    StoryWaveformBarcode(
                        seed = report.totalPlays * 13 + report.totalMinutes,
                        color = primaryText.copy(alpha = 0.65f),
                        modifier = Modifier.width(68.dp).height(16.dp)
                    )
                    Text(
                        text = "Волна",
                        color = secondaryText,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = "${report.totalPlays}× • ${report.uniqueArtists} арт.",
                        color = secondaryText,
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        // Pinned theme switcher + Share button always visible above navigation bar
        Box(
            modifier = Modifier.fillMaxWidth(),
            contentAlignment = Alignment.Center
        ) {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(Color.White.copy(alpha = 0.12f))
                    .padding(3.dp),
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                WrappedPosterStyle.entries.forEach { option ->
                    StoryToggleChip(
                        label = option.label,
                        selected = style == option,
                        onClick = { style = option }
                    )
                }
            }
        }

        Button(
            onClick = { onShareReport(style) },
            colors = ButtonDefaults.buttonColors(
                containerColor = YandexColors.Yellow,
                contentColor = YandexColors.OnYellow
            ),
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(50.dp)
        ) {
            Icon(
                imageVector = AppIcons.Share,
                contentDescription = null,
                tint = YandexColors.OnYellow,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = "Поделиться открыткой",
                fontWeight = FontWeight.ExtraBold,
                fontSize = 15.sp,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun YandexStickerBadge(
    text: String,
    bgColor: Color,
    textColor: Color,
    rotationDeg: Float = -2.5f
) {
    Box(
        modifier = Modifier
            .graphicsLayer { rotationZ = rotationDeg }
            .clip(RoundedCornerShape(50))
            .background(bgColor)
            .padding(horizontal = 13.dp, vertical = 5.dp)
    ) {
        Text(
            text = text,
            color = textColor,
            fontSize = 11.sp,
            fontWeight = FontWeight.Black,
            letterSpacing = 0.7.sp
        )
    }
}

@Composable
private fun AnimatedCounterText(
    targetValue: Int,
    suffix: String,
    color: Color,
    fontSize: TextUnit
) {
    var started by remember(targetValue) { mutableStateOf(false) }
    LaunchedEffect(targetValue) { started = true }
    val shown by animateIntAsState(
        targetValue = if (started) targetValue else 0,
        animationSpec = tween(900, easing = FastOutSlowInEasing),
        label = "counter"
    )
    Text(
        text = "$shown$suffix",
        color = color,
        fontSize = fontSize,
        lineHeight = fontSize * 1.05f,
        fontWeight = FontWeight.Black,
        style = LocalTextStyle.current.copy(fontFeatureSettings = "tnum")
    )
}

@Composable
private fun StaggeredReveal(
    delayMs: Int,
    content: @Composable () -> Unit
) {
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (delayMs > 0) delay(delayMs.toLong())
        visible = true
    }
    val progress by animateFloatAsState(
        targetValue = if (visible) 1f else 0f,
        animationSpec = tween(360, easing = FastOutSlowInEasing),
        label = "reveal"
    )
    Box(
        modifier = Modifier.graphicsLayer {
            alpha = progress
            translationY = (1f - progress) * 24.dp.toPx()
        }
    ) {
        content()
    }
}

@Composable
private fun SpinningVinylArt(
    coverUrl: String?,
    trackTitle: String,
    fallbackTitle: String,
    accentColor: Color
) {
    val spinTime = rememberContinuousTimeSec(active = !LocalStoryPaused.current, seedFromWallClock = true, targetFps = 24)

    Box(
        modifier = Modifier
            .width(256.dp)
            .height(178.dp),
        contentAlignment = Alignment.CenterStart
    ) {
        // Rotating grooved vinyl disc peeking out to the right
        Canvas(
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .padding(end = 10.dp)
                .size(152.dp)
                .graphicsLayer { rotationZ = (spinTime.value * 45f) % 360f }
        ) {
            val r = size.minDimension / 2f
            drawCircle(Color(0xFF101016), radius = r)
            for (ring in listOf(0.90f, 0.79f, 0.68f, 0.57f, 0.46f)) {
                drawCircle(
                    color = Color.White.copy(alpha = if (ring > 0.7f) 0.11f else 0.06f),
                    radius = r * ring,
                    style = Stroke(width = 0.9.dp.toPx())
                )
            }
            // Twin specular sheen arcs so rotation is vivid
            drawArc(
                color = Color.White.copy(alpha = 0.16f),
                startAngle = -24f,
                sweepAngle = 52f,
                useCenter = true
            )
            drawArc(
                color = Color.White.copy(alpha = 0.10f),
                startAngle = 156f,
                sweepAngle = 52f,
                useCenter = true
            )
            drawCircle(accentColor, radius = r * 0.34f)
            drawCircle(Color(0xFF0A0A0D), radius = r * 0.23f, style = Stroke(width = 1.2.dp.toPx()))
            drawCircle(Color(0xFF0A0A0D), radius = r * 0.09f)
        }

        // Pivoting metallic Turntable Tonearm, Counterweight & Glowing Stylus Needle
        Canvas(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .size(92.dp, 138.dp)
        ) {
            val pivot = Offset(size.width - 14.dp.toPx(), 16.dp.toPx())
            val microVibe = sin(spinTime.value * 3.5f) * 0.8f
            val headX = size.width * 0.34f + microVibe
            val headY = size.height * 0.70f
            val bend = Offset(pivot.x - 10.dp.toPx(), size.height * 0.48f)

            // Pivot housing
            drawCircle(Color(0xFF2B2B36), radius = 11.dp.toPx(), center = pivot)
            drawCircle(Color.White.copy(alpha = 0.45f), radius = 6.dp.toPx(), center = pivot)
            // Counterweight behind pivot
            drawLine(
                color = Color(0xFF8E95A5),
                start = Offset(pivot.x + 2.dp.toPx(), pivot.y - 10.dp.toPx()),
                end = pivot,
                strokeWidth = 5.dp.toPx(),
                cap = StrokeCap.Round
            )
            // Metallic arm tube
            val armPath = Path().apply {
                moveTo(pivot.x, pivot.y)
                lineTo(bend.x, bend.y)
                lineTo(headX, headY)
            }
            drawPath(armPath, Color(0xFFCBD5E1), style = Stroke(width = 3.2.dp.toPx(), cap = StrokeCap.Round))
            // Headshell + glowing stylus dot
            drawLine(Color(0xFF1F2430), Offset(headX + 2.dp.toPx(), headY - 4.dp.toPx()), Offset(headX - 4.dp.toPx(), headY + 12.dp.toPx()), 7.dp.toPx(), StrokeCap.Round)
            drawCircle(accentColor.copy(alpha = 0.45f), radius = 5.dp.toPx(), center = Offset(headX - 4.dp.toPx(), headY + 12.dp.toPx()))
            drawCircle(Color.White, radius = 2.dp.toPx(), center = Offset(headX - 4.dp.toPx(), headY + 12.dp.toPx()))
        }

        ArtworkImage(
            imageUrl = coverUrl,
            fallbackTitle = fallbackTitle,
            cornerRadius = 22.dp,
            expandable = true,
            expandTitle = trackTitle,
            expandSubtitle = fallbackTitle,
            modifier = Modifier
                .size(164.dp)
                .border(1.5.dp, Color.White.copy(alpha = 0.25f), RoundedCornerShape(22.dp))
        )

        // Repeat infinity badge anchored bottom-left of sleeve
        Box(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .offset(x = 8.dp, y = (-8).dp)
                .clip(RoundedCornerShape(50))
                .background(Color(0xE60A0A10))
                .border(1.dp, accentColor.copy(alpha = 0.72f), RoundedCornerShape(50))
                .padding(horizontal = 9.dp, vertical = 2.dp)
        ) {
            Text(
                text = "∞",
                color = accentColor,
                fontSize = 14.sp,
                fontWeight = FontWeight.Black
            )
        }
    }
}

@Composable
private fun StoryWaveformBarcode(
    seed: Int,
    color: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val bars = 24
        val gap = 1.6.dp.toPx()
        val bw = ((size.width - gap * (bars - 1)) / bars).coerceAtLeast(1.2f)
        val r = CornerRadius(1.dp.toPx(), 1.dp.toPx())
        for (i in 0 until bars) {
            val hash = abs(sin((seed + i * 37) * 1.17))
            val frac = (0.28 + 0.72 * hash).toFloat()
            val bh = size.height * frac
            drawRoundRect(
                color = color,
                topLeft = Offset(i * (bw + gap), (size.height - bh) / 2f),
                size = Size(bw, bh),
                cornerRadius = r
            )
        }
    }
}

@Composable
private fun FannedCoverCollage(
    urls: List<String>,
    fallbackTitle: String,
    modifier: Modifier = Modifier
) {
    val angles = listOf(-10f, 0f, 10f)
    val offsetsX = listOf((-42).dp, 0.dp, 42.dp)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(116.dp),
        contentAlignment = Alignment.Center
    ) {
        // Golden audio-tape wave ribbon weaving behind covers
        Canvas(modifier = Modifier.fillMaxSize()) {
            val cy = size.height / 2f
            val ribbon = Path().apply {
                moveTo(0f, cy + 16.dp.toPx())
                cubicTo(size.width * 0.28f, cy - 28.dp.toPx(), size.width * 0.72f, cy + 28.dp.toPx(), size.width, cy - 12.dp.toPx())
            }
            drawPath(
                path = ribbon,
                brush = Brush.horizontalGradient(listOf(Color.Transparent, YandexColors.Yellow.copy(alpha = 0.65f), YandexColors.WavePink.copy(alpha = 0.50f), Color.Transparent)),
                style = Stroke(width = 2.4.dp.toPx(), cap = StrokeCap.Round)
            )
        }
        urls.take(3).forEachIndexed { idx, url ->
            val rot = angles.getOrElse(idx) { 0f }
            val dx = offsetsX.getOrElse(idx) { 0.dp }
            ArtworkImage(
                imageUrl = url,
                fallbackTitle = fallbackTitle,
                cornerRadius = 16.dp,
                modifier = Modifier
                    .offset(x = dx)
                    .size(if (idx == 1) 104.dp else 90.dp)
                    .graphicsLayer { rotationZ = rot }
                    .border(1.5.dp, Color.White.copy(alpha = 0.28f), RoundedCornerShape(16.dp))
            )
        }
    }
}

@Composable
private fun StoryToggleChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(if (selected) Color.White else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp)
    ) {
        Text(
            text = label,
            color = if (selected) Color(0xFF0A0A0C) else Color.White.copy(alpha = 0.78f),
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            softWrap = false
        )
    }
}

@Composable
private fun StoryMetaPill(text: String) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(Color.White.copy(alpha = 0.11f))
            .border(1.dp, Color.White.copy(alpha = 0.15f), RoundedCornerShape(50))
            .padding(horizontal = 12.dp, vertical = 6.dp)
    ) {
        Text(
            text = text,
            color = Color.White,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold
        )
    }
}

@Composable
private fun StoryStatBadge(
    value: String,
    label: String,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .background(Color.White.copy(alpha = 0.09f))
            .border(1.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(16.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp)
    ) {
        Text(
            text = value,
            color = YandexColors.Yellow,
            fontWeight = FontWeight.ExtraBold,
            fontSize = 17.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            style = LocalTextStyle.current.copy(fontFeatureSettings = "tnum")
        )
        Text(
            text = label,
            color = YandexColors.TextSecondary,
            fontSize = 11.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
