package ru.tgwave.stats.ui.wrapped

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import ru.tgwave.stats.R
import ru.tgwave.stats.domain.PeriodReport
import ru.tgwave.stats.ui.components.AppIcons
import ru.tgwave.stats.ui.components.ArtworkImage
import ru.tgwave.stats.ui.components.CrispProgressBar
import ru.tgwave.stats.ui.theme.YandexColors

private const val TOTAL_SLIDES = 6
private const val SLIDE_DURATION_MS = 6000L

@Composable
fun WrappedStoriesOverlay(
    report: PeriodReport,
    onClose: () -> Unit,
    onShareReport: () -> Unit
) {
    var currentSlide by remember { mutableIntStateOf(0) }
    var progress by remember { mutableFloatStateOf(0f) }
    var isPaused by remember { mutableStateOf(false) }

    LaunchedEffect(currentSlide, isPaused) {
        if (isPaused) return@LaunchedEffect
        val stepMs = 40L
        val step = stepMs.toFloat() / SLIDE_DURATION_MS.toFloat()
        while (progress < 1f) {
            delay(stepMs)
            if (!isPaused) {
                progress = (progress + step).coerceAtMost(1f)
            }
        }
        if (currentSlide < TOTAL_SLIDES - 1) {
            currentSlide++
            progress = 0f
        }
    }

    val slideGradientColors = when (currentSlide) {
        0 -> listOf(Color(0xFF1F1906), Color(0xFF0A0A0C), YandexColors.Yellow.copy(alpha = 0.25f))
        1 -> listOf(Color(0xFF280F1E), Color(0xFF0A0A0C), YandexColors.WavePink.copy(alpha = 0.28f))
        2 -> listOf(Color(0xFF1A1030), Color(0xFF0A0A0C), YandexColors.WaveViolet.copy(alpha = 0.28f))
        3 -> listOf(Color(0xFF07222B), Color(0xFF0A0A0C), YandexColors.WaveCyan.copy(alpha = 0.25f))
        4 -> listOf(Color(0xFF08241C), Color(0xFF0A0A0C), YandexColors.WaveEmerald.copy(alpha = 0.24f))
        else -> listOf(Color(0xFF1D180A), Color(0xFF0A0A0C), YandexColors.WavePink.copy(alpha = 0.22f))
    }

    val slideBackdropUrl = when (currentSlide) {
        1 -> report.topArtists.firstOrNull()?.imageUrl
        2 -> report.topTracks.firstOrNull()?.coverUrl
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
                        if (offset.x < size.width * 0.30f) {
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
        if (!slideBackdropUrl.isNullOrBlank()) {
            ArtworkImage(
                imageUrl = slideBackdropUrl,
                fallbackTitle = report.persona.title,
                cornerRadius = 0.dp,
                modifier = Modifier
                    .fillMaxSize()
                    .blur(32.dp)
                    .alpha(0.38f)
            )
        } else {
            Image(
                painter = painterResource(id = R.drawable.art_vibe_card),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .alpha(0.24f)
            )
        }
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawRect(
                brush = Brush.verticalGradient(slideGradientColors)
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(slideGradientColors.last(), Color.Transparent),
                    center = Offset(size.width * 0.78f, size.height * 0.25f),
                    radius = size.width * 0.75f
                ),
                radius = size.width * 0.75f,
                center = Offset(size.width * 0.78f, size.height * 0.25f)
            )
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 14.dp)
        ) {
            // Segmented story progress bars
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(5.dp)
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
                        height = 3.5.dp,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(YandexColors.Yellow)
                        .padding(horizontal = 12.dp, vertical = 5.dp)
                ) {
                    Text(
                        text = "ТГ ВОЛНА • ${report.periodLabel.uppercase()}",
                        color = YandexColors.OnYellow,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                }
                IconButton(onClick = onClose) {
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
                contentAlignment = Alignment.CenterStart
            ) {
                AnimatedContent(targetState = currentSlide, label = "storySlide") { slide ->
                    when (slide) {
                        0 -> SlideMinutes(report)
                        1 -> SlideTopArtist(report)
                        2 -> SlideTopTrack(report)
                        3 -> SlideGenreDna(report)
                        4 -> SlidePersona(report)
                        else -> SlideFinalPoster(report, onShareReport)
                    }
                }
            }

            if (currentSlide < TOTAL_SLIDES - 1) {
                Text(
                    text = "Нажми справа для продолжения • Удерживай для паузы",
                    color = YandexColors.TextMuted,
                    fontSize = 11.sp,
                    modifier = Modifier.align(Alignment.CenterHorizontally)
                )
            }
        }
    }
}

@Composable
private fun SlideMinutes(report: PeriodReport) {
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text(
            text = "СТОЛЬКО ВРЕМЕНИ ТЫ БЫЛ НА ВОЛНЕ",
            color = YandexColors.Yellow,
            fontSize = 12.sp,
            fontWeight = FontWeight.ExtraBold,
            letterSpacing = 0.8.sp
        )
        Text(
            text = "${report.totalMinutes}\nминут",
            color = Color.White,
            fontSize = 54.sp,
            lineHeight = 56.sp,
            fontWeight = FontWeight.ExtraBold
        )
        Text(
            text = report.funComparison,
            color = YandexColors.TextPrimary,
            fontSize = 20.sp,
            fontWeight = FontWeight.SemiBold
        )
        Spacer(modifier = Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            StoryStatBadge("${report.totalPlays}", "прослушиваний")
            StoryStatBadge("${report.uniqueTracks}", "треков")
            StoryStatBadge("${report.uniqueArtists}", "артистов")
        }
    }
}

@Composable
private fun SlideTopArtist(report: PeriodReport) {
    val top = report.topArtists.firstOrNull()
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text(
            text = "АРТИСТ, КОТОРЫЙ ЗВУЧАЛ ЧАЩЕ ВСЕХ",
            color = YandexColors.WavePink,
            fontSize = 12.sp,
            fontWeight = FontWeight.ExtraBold,
            letterSpacing = 0.8.sp
        )
        if (top != null) {
            ArtworkImage(
                imageUrl = top.imageUrl,
                fallbackTitle = top.artistName,
                isCircle = true,
                modifier = Modifier
                    .size(164.dp)
                    .border(3.dp, YandexColors.Yellow, CircleShape)
            )
            Text(
                text = top.artistName,
                color = Color.White,
                fontSize = 36.sp,
                lineHeight = 40.sp,
                fontWeight = FontWeight.ExtraBold
            )
            Text(
                text = "${top.playCount} прослушиваний • ${top.listenedMinutes} минут • ${top.sharePercent}% всей музыки",
                color = YandexColors.Yellow,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = "Главный трек: ${top.topTrackTitle}",
                color = YandexColors.TextSecondary,
                fontSize = 15.sp
            )
        }
    }
}

@Composable
private fun SlideTopTrack(report: PeriodReport) {
    val top = report.topTracks.firstOrNull()
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text(
            text = "ГЛАВНЫЙ ТРЕК НА РЕПИТЕ",
            color = YandexColors.WaveViolet,
            fontSize = 12.sp,
            fontWeight = FontWeight.ExtraBold,
            letterSpacing = 0.8.sp
        )
        if (top != null) {
            ArtworkImage(
                imageUrl = top.coverUrl,
                fallbackTitle = top.artistName,
                cornerRadius = 26.dp,
                modifier = Modifier
                    .size(176.dp)
                    .border(2.dp, Color.White.copy(alpha = 0.25f), RoundedCornerShape(26.dp))
            )
            Text(
                text = top.title,
                color = Color.White,
                fontSize = 32.sp,
                lineHeight = 36.sp,
                fontWeight = FontWeight.ExtraBold
            )
            Text(
                text = top.artistName,
                color = YandexColors.TextSecondary,
                fontSize = 18.sp,
                fontWeight = FontWeight.SemiBold
            )
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                StoryStatBadge("${top.playCount}×", "включений")
                StoryStatBadge("${top.maxPlaysInSingleDay}×", "макс. за день")
                StoryStatBadge("${top.listenedMinutes} м", "в эфире")
            }
        }
    }
}

@Composable
private fun SlideGenreDna(report: PeriodReport) {
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text(
            text = "ИЗ ЧЕГО СОСТОИТ ТВОЙ ВКУС",
            color = YandexColors.WaveCyan,
            fontSize = 12.sp,
            fontWeight = FontWeight.ExtraBold,
            letterSpacing = 0.8.sp
        )
        Text(
            text = report.genreStats.firstOrNull()?.genre ?: "Твоя волна",
            color = Color.White,
            fontSize = 34.sp,
            fontWeight = FontWeight.ExtraBold
        )
        Spacer(modifier = Modifier.height(4.dp))
        report.genreStats.take(4).forEach { g ->
            val color = Color(g.colorHex)
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(g.genre, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                    Text("${g.sharePercent}%", color = color, fontWeight = FontWeight.ExtraBold, fontSize = 15.sp)
                }
                CrispProgressBar(
                    progress = (g.sharePercent / 100f).coerceIn(0.05f, 1f),
                    color = color,
                    trackColor = Color.White.copy(alpha = 0.14f),
                    height = 10.dp
                )
            }
        }
    }
}

@Composable
private fun SlidePersona(report: PeriodReport) {
    val persona = report.persona
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text(
            text = "ТВОЙ МУЗЫКАЛЬНЫЙ ХАРАКТЕР",
            color = YandexColors.WaveEmerald,
            fontSize = 12.sp,
            fontWeight = FontWeight.ExtraBold,
            letterSpacing = 0.8.sp
        )
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(50))
                .background(Color(persona.accentHex))
                .padding(horizontal = 14.dp, vertical = 6.dp)
        ) {
            Text(
                text = persona.badgeTag,
                color = YandexColors.OnYellow,
                fontWeight = FontWeight.ExtraBold,
                fontSize = 12.sp
            )
        }
        Text(
            text = persona.title,
            color = Color.White,
            fontSize = 38.sp,
            lineHeight = 42.sp,
            fontWeight = FontWeight.ExtraBold
        )
        Text(
            text = persona.description,
            color = YandexColors.TextPrimary,
            fontSize = 17.sp
        )
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            StoryStatBadge(report.peakDayPeriodLabel.substringBefore(" "), "пик активности")
            StoryStatBadge("${report.streakDays} дн.", "лучшая серия")
        }
    }
}

@Composable
private fun SlideFinalPoster(
    report: PeriodReport,
    onShareReport: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text(
            text = "ИТОГОВАЯ ОТКРЫТКА",
            color = YandexColors.Yellow,
            fontSize = 12.sp,
            fontWeight = FontWeight.ExtraBold,
            letterSpacing = 0.8.sp
        )
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(24.dp))
                .background(Color(0xCC14141B))
                .border(1.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(24.dp))
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "${report.totalMinutes} мин • ${report.persona.title}",
                color = YandexColors.Yellow,
                fontWeight = FontWeight.ExtraBold,
                fontSize = 18.sp
            )
            Text(
                text = "ТОП АРТИСТОВ",
                color = YandexColors.TextMuted,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold
            )
            report.topArtists.take(3).forEachIndexed { idx, a ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    ArtworkImage(
                        imageUrl = a.imageUrl,
                        fallbackTitle = a.artistName,
                        isCircle = true,
                        modifier = Modifier.size(30.dp)
                    )
                    Text(
                        text = "${idx + 1}. ${a.artistName} (${a.playCount}×)",
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Text(
                text = "ТОП ТРЕКОВ",
                color = YandexColors.TextMuted,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold
            )
            report.topTracks.take(3).forEachIndexed { idx, t ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    ArtworkImage(
                        imageUrl = t.coverUrl ?: t.artistImageUrl,
                        fallbackTitle = t.artistName,
                        cornerRadius = 6.dp,
                        modifier = Modifier.size(30.dp)
                    )
                    Text(
                        text = "${idx + 1}. ${t.title} — ${t.artistName}",
                        color = YandexColors.TextPrimary,
                        fontSize = 14.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        Button(
            onClick = onShareReport,
            colors = ButtonDefaults.buttonColors(
                containerColor = YandexColors.Yellow,
                contentColor = YandexColors.OnYellow
            ),
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(54.dp)
        ) {
            Icon(
                imageVector = AppIcons.Share,
                contentDescription = null,
                tint = YandexColors.OnYellow,
                modifier = Modifier.size(20.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = "Поделиться в Telegram",
                fontWeight = FontWeight.ExtraBold,
                fontSize = 16.sp
            )
        }
    }
}

@Composable
private fun StoryStatBadge(value: String, label: String) {
    Column(
        modifier = Modifier
            .clip(RoundedCornerShape(16.dp))
            .background(Color.White.copy(alpha = 0.09f))
            .padding(horizontal = 14.dp, vertical = 10.dp)
    ) {
        Text(
            text = value,
            color = YandexColors.Yellow,
            fontWeight = FontWeight.ExtraBold,
            fontSize = 18.sp
        )
        Text(
            text = label,
            color = YandexColors.TextSecondary,
            fontSize = 11.sp
        )
    }
}
