package ru.tgwave.stats.ui.wrapped

import androidx.compose.animation.AnimatedContent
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
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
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
import ru.tgwave.stats.domain.PeriodReport
import ru.tgwave.stats.share.WrappedPosterStyle
import ru.tgwave.stats.ui.components.AppIcons
import ru.tgwave.stats.ui.components.ArtworkImage
import ru.tgwave.stats.ui.components.CrispProgressBar
import ru.tgwave.stats.ui.theme.YandexColors
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

private const val TOTAL_SLIDES = 8
private const val SLIDE_DURATION_MS = 6500L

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
            fallbackTitle = report.persona.title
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
                                else -> SlideMusicPersona(report)
                            }
                        }
                    } else {
                        SlideCollectiblePoster(report, onShareReport)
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
    fallbackTitle: String
) {
    val palette = when (slide) {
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
        6 -> Triple(YandexColors.WaveViolet, YandexColors.Yellow, YandexColors.WaveEmerald)
        else -> Triple(YandexColors.Yellow, YandexColors.WavePink, YandexColors.WaveCyan)
    }

    val watermark = when (slide) {
        0 -> "ИТОГИ"
        1 -> "#1"
        2 -> "ХИТ"
        3 -> "ЧАРТ"
        4 -> "ДНК"
        5 -> "РИТМ"
        6 -> "ВАЙБ"
        else -> "ПОСТЕР"
    }

    val infinite = rememberInfiniteTransition(label = "fluidBg")
    val drift by infinite.animateFloat(
        initialValue = 0f,
        targetValue = (2.0 * PI).toFloat(),
        animationSpec = infiniteRepeatable(tween(9000, easing = LinearEasing), RepeatMode.Restart),
        label = "drift"
    )

    Box(modifier = Modifier.fillMaxSize()) {
        if (!backdropUrl.isNullOrBlank()) {
            ArtworkImage(
                imageUrl = backdropUrl,
                fallbackTitle = fallbackTitle,
                cornerRadius = 0.dp,
                modifier = Modifier
                    .fillMaxSize()
                    .blur(36.dp)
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

        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            drawRect(Color(0xB808080C))

            val c1 = Offset(w * (0.25f + 0.12f * cos(drift)), h * (0.20f + 0.08f * sin(drift)))
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(palette.first.copy(alpha = 0.34f), Color.Transparent),
                    center = c1,
                    radius = w * 0.85f
                ),
                radius = w * 0.85f,
                center = c1
            )

            val c2 = Offset(w * (0.82f + 0.10f * sin(drift * 0.8f)), h * (0.48f + 0.10f * cos(drift)))
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(palette.second.copy(alpha = 0.28f), Color.Transparent),
                    center = c2,
                    radius = w * 0.80f
                ),
                radius = w * 0.80f,
                center = c2
            )

            val c3 = Offset(w * (0.35f + 0.14f * cos(drift * 1.2f)), h * (0.85f + 0.06f * sin(drift)))
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(palette.third.copy(alpha = 0.26f), Color.Transparent),
                    center = c3,
                    radius = w * 0.78f
                ),
                radius = w * 0.78f,
                center = c3
            )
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
            Column {
                AnimatedCounterText(
                    targetValue = report.totalMinutes,
                    suffix = "",
                    color = YandexColors.Yellow,
                    fontSize = 64.sp
                )
                Text(
                    text = "минут на волне в Telegram",
                    color = Color.White,
                    fontSize = 26.sp,
                    lineHeight = 30.sp,
                    fontWeight = FontWeight.ExtraBold
                )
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
    val infinite = rememberInfiniteTransition(label = "artistRing")
    val ringAngle by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(7000, easing = LinearEasing)),
        label = "ringRot"
    )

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
                    modifier = Modifier.size(188.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Canvas(
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer { rotationZ = ringAngle }
                    ) {
                        drawCircle(
                            brush = Brush.sweepGradient(
                                listOf(
                                    YandexColors.Yellow,
                                    YandexColors.WavePink,
                                    YandexColors.WaveViolet,
                                    YandexColors.Yellow
                                )
                            ),
                            style = Stroke(width = 4.dp.toPx())
                        )
                    }
                    ArtworkImage(
                        imageUrl = top.imageUrl,
                        fallbackTitle = top.artistName,
                        isCircle = true,
                        expandable = true,
                        expandTitle = top.artistName,
                        expandSubtitle = "Фаворит #1",
                        modifier = Modifier.size(172.dp)
                    )
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .offset(x = (-6).dp, y = (-4).dp)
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
    val bg = if (highlight) YandexColors.Yellow.copy(alpha = 0.16f) else Color.White.copy(alpha = 0.08f)
    val border = if (highlight) YandexColors.Yellow.copy(alpha = 0.65f) else Color.White.copy(alpha = 0.10f)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(bg)
            .border(1.dp, border, RoundedCornerShape(16.dp))
            .padding(horizontal = 12.dp, vertical = 9.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = "#$rank",
                color = if (highlight) YandexColors.Yellow else Color.White.copy(alpha = 0.65f),
                fontSize = 15.sp,
                fontWeight = FontWeight.Black,
                modifier = Modifier.width(26.dp)
            )
            ArtworkImage(
                imageUrl = imageUrl,
                fallbackTitle = title,
                isCircle = isCircle,
                cornerRadius = if (isCircle) 22.dp else 8.dp,
                expandable = true,
                expandTitle = title,
                expandSubtitle = subtitle,
                modifier = Modifier.size(38.dp)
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
        CrispProgressBar(
            progress = ratio,
            color = if (highlight) YandexColors.Yellow else Color.White.copy(alpha = 0.65f),
            trackColor = Color.White.copy(alpha = 0.10f),
            height = 4.dp
        )
    }
}

@Composable
private fun SlideMusicColorDna(report: PeriodReport) {
    val genres = report.genreStats.take(4)
    val c0 = genres.getOrNull(0)?.let { Color(it.colorHex) } ?: YandexColors.WaveCyan
    val c1 = genres.getOrNull(1)?.let { Color(it.colorHex) } ?: YandexColors.WavePink
    val c2 = genres.getOrNull(2)?.let { Color(it.colorHex) } ?: YandexColors.Yellow

    val infinite = rememberInfiniteTransition(label = "colorAura")
    val phase by infinite.animateFloat(
        initialValue = 0f,
        targetValue = (2.0 * PI).toFloat(),
        animationSpec = infiniteRepeatable(tween(4200, easing = LinearEasing), RepeatMode.Restart),
        label = "auraPhase"
    )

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

        // Overlapping breathing 3-orb aura representing top 3 genres
        StaggeredReveal(delayMs = 70) {
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(118.dp)
            ) {
                val cy = size.height * 0.5f
                val r = size.height * 0.44f
                val dx = 14.dp.toPx() * sin(phase)
                drawCircle(
                    brush = Brush.radialGradient(listOf(c0.copy(alpha = 0.85f), Color.Transparent)),
                    radius = r * 1.15f,
                    center = Offset(size.width * 0.30f + dx, cy)
                )
                drawCircle(
                    brush = Brush.radialGradient(listOf(c1.copy(alpha = 0.78f), Color.Transparent)),
                    radius = r * 1.10f,
                    center = Offset(size.width * 0.52f - dx * 0.7f, cy - 6.dp.toPx() * cos(phase))
                )
                drawCircle(
                    brush = Brush.radialGradient(listOf(c2.copy(alpha = 0.75f), Color.Transparent)),
                    radius = r * 1.05f,
                    center = Offset(size.width * 0.72f + dx * 0.5f, cy + 5.dp.toPx() * cos(phase))
                )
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
                        CrispProgressBar(
                            progress = (g.sharePercent / 100f).coerceIn(0.05f, 1f),
                            color = gColor,
                            trackColor = Color.White.copy(alpha = 0.14f),
                            height = 9.dp
                        )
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

        // 24-hour glowing bar skyline
        StaggeredReveal(delayMs = 150) {
            val hourly = report.hourlyMinutes
            val maxHour = (hourly.maxOrNull() ?: 1).coerceAtLeast(1)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(Color.White.copy(alpha = 0.08f))
                    .border(1.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(18.dp))
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(92.dp)
                ) {
                    val gap = 3.dp.toPx()
                    val barW = ((size.width - gap * 23f) / 24f).coerceAtLeast(2f)
                    val radius = CornerRadius(2.dp.toPx(), 2.dp.toPx())
                    for (h in 0 until 24) {
                        val mins = hourly.getOrElse(h) { 0 }
                        val ratio = ((mins.toFloat() / maxHour.toFloat()) * grow).coerceIn(0.06f, 1f)
                        val barH = size.height * ratio
                        val col = when (h) {
                            in 0..5 -> YandexColors.WaveViolet
                            in 6..11 -> YandexColors.WaveEmerald
                            in 12..17 -> YandexColors.WaveCyan
                            else -> YandexColors.Yellow
                        }
                        drawRoundRect(
                            color = if (mins > 0) col else Color.White.copy(alpha = 0.14f),
                            topLeft = Offset(h * (barW + gap), size.height - barH),
                            size = Size(barW, barH),
                            cornerRadius = radius
                        )
                    }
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
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(24.dp))
                    .background(Color(0xCC13131B))
                    .border(1.dp, accent.copy(alpha = 0.45f), RoundedCornerShape(24.dp))
                    .padding(20.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Canvas(modifier = Modifier.size(48.dp, 28.dp)) {
                        val heights = floatArrayOf(0.4f, 0.78f, 1.0f, 0.65f, 0.48f)
                        val gap = 4.dp.toPx()
                        val barW = ((size.width - gap * 4f) / 5f).coerceAtLeast(3f)
                        for (i in 0 until 5) {
                            val h = size.height * heights[i]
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
                        fontSize = 34.sp,
                        lineHeight = 38.sp,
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
                        fontSize = 15.sp,
                        lineHeight = 20.sp
                    )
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
                report.averageReleaseYear?.let {
                    StoryMetaPill("Эпоха: $it г.")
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

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "ТГ Волна",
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
    val infinite = rememberInfiniteTransition(label = "vinylSpin")
    val angle by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(8000, easing = LinearEasing)),
        label = "vinylAngle"
    )

    Box(
        modifier = Modifier
            .width(236.dp)
            .height(172.dp),
        contentAlignment = Alignment.CenterStart
    ) {
        // Rotating grooved vinyl disc peeking out to the right
        Canvas(
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .size(152.dp)
                .graphicsLayer { rotationZ = angle }
        ) {
            val r = size.minDimension / 2f
            drawCircle(Color(0xFF101015), radius = r)
            for (ring in listOf(0.88f, 0.76f, 0.64f, 0.52f)) {
                drawCircle(
                    color = Color.White.copy(alpha = 0.08f),
                    radius = r * ring,
                    style = Stroke(width = 1.dp.toPx())
                )
            }
            // Light reflection highlight notch to make spinning visibly legible
            drawArc(
                color = Color.White.copy(alpha = 0.14f),
                startAngle = -20f,
                sweepAngle = 55f,
                useCenter = true
            )
            drawCircle(accentColor, radius = r * 0.34f)
            drawCircle(Color(0xFF0A0A0D), radius = r * 0.09f)
        }

        ArtworkImage(
            imageUrl = coverUrl,
            fallbackTitle = fallbackTitle,
            cornerRadius = 22.dp,
            expandable = true,
            expandTitle = trackTitle,
            expandSubtitle = fallbackTitle,
            modifier = Modifier
                .size(168.dp)
                .border(1.5.dp, Color.White.copy(alpha = 0.25f), RoundedCornerShape(22.dp))
        )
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
            .height(112.dp),
        contentAlignment = Alignment.Center
    ) {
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
