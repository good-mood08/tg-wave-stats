package ru.tgwave.stats.ui.components

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ru.tgwave.stats.domain.LiveNowPlaying
import ru.tgwave.stats.domain.TelegramPackages
import ru.tgwave.stats.ui.AppTab
import ru.tgwave.stats.ui.audio.BeatFrame
import ru.tgwave.stats.ui.theme.YandexColors

@Composable
fun AnimatedEqualizerBars(
    isPlaying: Boolean,
    color: Color,
    modifier: Modifier = Modifier
) {
    val infinite = rememberInfiniteTransition(label = "eq")
    val b1 by infinite.animateFloat(
        initialValue = 0.35f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(tween(420), RepeatMode.Reverse),
        label = "b1"
    )
    val b2 by infinite.animateFloat(
        initialValue = 0.95f,
        targetValue = 0.30f,
        animationSpec = infiniteRepeatable(tween(340), RepeatMode.Reverse),
        label = "b2"
    )
    val b3 by infinite.animateFloat(
        initialValue = 0.45f,
        targetValue = 0.90f,
        animationSpec = infiniteRepeatable(tween(500), RepeatMode.Reverse),
        label = "b3"
    )

    val heights = if (isPlaying) listOf(b1, b2, b3) else listOf(0.45f, 0.85f, 0.55f)
    Row(
        modifier = modifier.height(16.dp),
        horizontalArrangement = Arrangement.spacedBy(2.5.dp),
        verticalAlignment = Alignment.Bottom
    ) {
        heights.forEach { h ->
            Box(
                modifier = Modifier
                    .width(3.dp)
                    .height((14f * h).dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(color)
            )
        }
    }
}

@Composable
fun CrispProgressBar(
    progress: Float,
    color: Color = YandexColors.Yellow,
    modifier: Modifier = Modifier,
    brush: Brush? = null,
    trackColor: Color = Color.White.copy(alpha = 0.09f),
    height: Dp = 6.dp
) {
    val fraction = progress.coerceIn(0f, 1f)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .clip(RoundedCornerShape(50))
            .background(trackColor)
    ) {
        if (fraction > 0f) {
            val fillMod = Modifier
                .fillMaxWidth(fraction)
                .fillMaxHeight()
                .clip(RoundedCornerShape(50))
            Box(
                modifier = if (brush != null) fillMod.background(brush) else fillMod.background(color)
            )
        }
    }
}

@Composable
fun BeatEqualizerBars(
    beat: BeatFrame,
    isPlaying: Boolean,
    color: Color,
    modifier: Modifier = Modifier
) {
    Canvas(
        modifier = modifier
            .width(19.dp)
            .height(16.dp)
    ) {
        val h0 = if (isPlaying) beat.bands.getOrElse(1) { 0f }.coerceIn(0.20f, 1f) else 0.36f
        val h1 = if (isPlaying) maxOf(beat.kick, beat.bands.getOrElse(3) { 0f }).coerceIn(0.24f, 1f) else 0.72f
        val h2 = if (isPlaying) maxOf(beat.snare, beat.bands.getOrElse(6) { 0f }).coerceIn(0.22f, 1f) else 0.48f
        val h3 = if (isPlaying) beat.bands.getOrElse(10) { 0f }.coerceIn(0.18f, 1f) else 0.32f
        val levels = floatArrayOf(h0, h1, h2, h3)

        val gap = 2.dp.toPx()
        val barW = ((size.width - gap * 3f) / 4f).coerceAtLeast(2f)
        val radius = CornerRadius(1.5.dp.toPx(), 1.5.dp.toPx())

        for (i in 0 until 4) {
            val barH = size.height * levels[i]
            drawRoundRect(
                color = color,
                topLeft = Offset(i * (barW + gap), size.height - barH),
                size = Size(barW, barH),
                cornerRadius = radius
            )
        }
    }
}

@Composable
fun YandexMiniPlayerBar(
    liveNowPlaying: LiveNowPlaying,
    coverUrl: String? = null,
    beat: BeatFrame? = null,
    onClick: () -> Unit = {},
    onOpenLyrics: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val progress = if (liveNowPlaying.durationMs > 0L) {
        (liveNowPlaying.positionMs.toFloat() / liveNowPlaying.durationMs.toFloat()).coerceIn(0f, 1f)
    } else {
        0f
    }
    val timeLabel = if (liveNowPlaying.durationMs > 0L) {
        "${formatTrackTime(liveNowPlaying.positionMs)} / ${formatTrackTime(liveNowPlaying.durationMs)}"
    } else {
        formatTrackTime(liveNowPlaying.positionMs)
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp, vertical = 6.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(Color(0xFF191920))
            .border(0.8.dp, Color.White.copy(alpha = 0.10f), RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val remoteUrl = (coverUrl ?: liveNowPlaying.artistImageUrl)
                ?.takeIf { it.startsWith("http", ignoreCase = true) }
            SleeveWithPeekingVinyl(
                imageUrl = remoteUrl,
                directBitmap = if (remoteUrl == null) liveNowPlaying.coverBitmap else null,
                fallbackTitle = liveNowPlaying.artist,
                sleeveSize = 40.dp,
                vinylPeek = 13.dp,
                labelColor = YandexColors.Yellow,
                cornerRadius = 8.dp,
                spinning = liveNowPlaying.isPlaying,
                spinDurationMs = 7500,
                expandable = true,
                expandTitle = liveNowPlaying.title,
                expandSubtitle = liveNowPlaying.artist
            )
            Spacer(modifier = Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = liveNowPlaying.title,
                    color = YandexColors.TextPrimary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${liveNowPlaying.artist} • ${TelegramPackages.humanName(liveNowPlaying.packageName)}",
                    color = YandexColors.TextSecondary,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(Color.White.copy(alpha = 0.12f))
                    .clickable { onOpenLyrics() }
                    .padding(horizontal = 9.dp, vertical = 5.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "Текст",
                    color = Color.White,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            if (beat != null) {
                BeatEqualizerBars(
                    beat = beat,
                    isPlaying = liveNowPlaying.isPlaying,
                    color = YandexColors.Yellow
                )
            } else {
                AnimatedEqualizerBars(
                    isPlaying = liveNowPlaying.isPlaying,
                    color = YandexColors.Yellow
                )
            }
            Spacer(modifier = Modifier.width(4.dp))
            Text(
                text = "›",
                color = YandexColors.TextMuted,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold
            )
        }
        CrispProgressBar(
            progress = progress,
            color = YandexColors.Yellow,
            trackColor = Color.White.copy(alpha = 0.08f),
            height = 2.5.dp
        )
    }
}

internal fun formatTrackTime(ms: Long): String {
    val totalSeconds = (ms.coerceAtLeast(0L) / 1000L).toInt()
    val hours = totalSeconds / 3600
    val minutes = (totalSeconds % 3600) / 60
    val seconds = totalSeconds % 60
    return if (hours > 0) {
        "%d:%02d:%02d".format(hours, minutes, seconds)
    } else {
        "%d:%02d".format(minutes, seconds)
    }
}

@Composable
fun YandexBottomBar(
    selectedTab: AppTab,
    onSelectTab: (AppTab) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(Color(0xF20A0A0C))
            .navigationBarsPadding()
    ) {
        HorizontalDivider(thickness = 0.5.dp, color = YandexColors.Divider)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(60.dp)
                .padding(horizontal = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            listOf(AppTab.WAVE, AppTab.CHARTS, AppTab.TASTES).forEach { tab ->
                val selected = selectedTab == tab
                val icon = when (tab) {
                    AppTab.WAVE -> AppIcons.Wave
                    AppTab.CHARTS -> AppIcons.Chart
                    AppTab.TASTES -> AppIcons.Tastes
                    AppTab.SETTINGS -> AppIcons.Settings
                }
                val interaction = remember { MutableInteractionSource() }
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clickable(
                            interactionSource = interaction,
                            indication = null,
                            onClick = { onSelectTab(tab) }
                        )
                        .padding(vertical = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = tab.label,
                        tint = if (selected) YandexColors.Yellow else YandexColors.TextSecondary,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = tab.label,
                        color = if (selected) YandexColors.TextPrimary else YandexColors.TextSecondary,
                        fontSize = 10.sp,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        maxLines = 1
                    )
                }
            }
        }
    }
}
