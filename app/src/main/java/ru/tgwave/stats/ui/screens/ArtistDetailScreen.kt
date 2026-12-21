package ru.tgwave.stats.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ru.tgwave.stats.domain.ArtistDetailReport
import ru.tgwave.stats.domain.GenreMapper
import ru.tgwave.stats.domain.TrackStat
import ru.tgwave.stats.ui.components.AppIcons
import ru.tgwave.stats.ui.components.ArtworkImage
import ru.tgwave.stats.ui.components.HourlyActivityCard
import ru.tgwave.stats.ui.components.SegmentedWeekdayVuCard
import ru.tgwave.stats.ui.theme.YandexColors

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ArtistDetailScreen(
    detail: ArtistDetailReport,
    periodLabel: String,
    onDeleteArtist: (String) -> Unit = {},
    onBack: () -> Unit,
    onOpenGenre: (String) -> Unit,
    onOpenTrack: (String, String) -> Unit
) {
    var showDeleteConfirm by remember { mutableStateOf(false) }
    val maxTrackMinutes = remember(detail.tracks) {
        (detail.tracks.maxOfOrNull { it.listenedMinutes } ?: 1).coerceAtLeast(1)
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(YandexColors.Background)
            .navigationBarsPadding(),
        contentPadding = PaddingValues(bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Photographic blurred artist backdrop header
        item {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(278.dp)
                    .background(YandexColors.Surface)
            ) {
                ArtworkImage(
                    imageUrl = detail.imageUrl,
                    fallbackTitle = detail.artistName,
                    cornerRadius = 0.dp,
                    modifier = Modifier
                        .fillMaxSize()
                        .blur(26.dp)
                        .alpha(0.65f)
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                colorStops = arrayOf(
                                    0.0f to Color(0x88000000),
                                    0.5f to Color(0x66000000),
                                    1.0f to YandexColors.Background
                                )
                            )
                        )
                )

                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .statusBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .background(Color.Black.copy(alpha = 0.45f))
                                .clickable(onClick = onBack),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = AppIcons.Back,
                                contentDescription = "Назад",
                                tint = Color.White,
                                modifier = Modifier.size(20.dp)
                            )
                        }

                        if (detail.rankInPeriod != null) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .background(YandexColors.Yellow)
                                    .padding(horizontal = 12.dp, vertical = 5.dp)
                            ) {
                                Text(
                                    text = "#${detail.rankInPeriod} в топе · $periodLabel",
                                    color = YandexColors.OnYellow,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.ExtraBold
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.weight(1f))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        ArtworkImage(
                            imageUrl = detail.imageUrl,
                            fallbackTitle = detail.artistName,
                            isCircle = true,
                            expandable = true,
                            expandTitle = detail.artistName,
                            expandSubtitle = "Исполнитель",
                            modifier = Modifier.size(88.dp)
                        )
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = detail.artistName,
                                color = Color.White,
                                fontSize = 26.sp,
                                lineHeight = 29.sp,
                                fontWeight = FontWeight.ExtraBold,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                detail.genres.take(4).forEach { genre ->
                                    val dotColor = Color(GenreMapper.colorForGenre(genre))
                                    Row(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(50))
                                            .background(Color.Black.copy(alpha = 0.50f))
                                            .clickable { onOpenGenre(genre) }
                                            .padding(horizontal = 10.dp, vertical = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(7.dp)
                                                .clip(CircleShape)
                                                .background(dotColor)
                                        )
                                        Text(
                                            text = "$genre ›",
                                            color = Color.White,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // 3-column summary metrics strip
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .background(YandexColors.Surface)
                    .padding(vertical = 14.dp, horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                ArtistMetricColumn(
                    value = "${detail.listenedMinutes} мин",
                    label = "Время",
                    sub = if (detail.sharePercent > 0) "${detail.sharePercent}% эфира" else "всего",
                    modifier = Modifier.weight(1f)
                )
                Box(
                    modifier = Modifier
                        .width(0.5.dp)
                        .height(36.dp)
                        .background(YandexColors.Divider)
                )
                ArtistMetricColumn(
                    value = "${detail.playCount}",
                    label = "Прослушиваний",
                    sub = "${detail.activeDays} дн. с треками",
                    modifier = Modifier.weight(1f)
                )
                Box(
                    modifier = Modifier
                        .width(0.5.dp)
                        .height(36.dp)
                        .background(YandexColors.Divider)
                )
                ArtistMetricColumn(
                    value = "${detail.uniqueTracks}",
                    label = "Песен",
                    sub = detail.favoriteWeekdayLabel,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        // When you listen to this artist (hours + day parts + weekdays)
        item {
            Column(
                modifier = Modifier.padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                HourlyActivityCard(
                    hourlyMinutes = detail.hourlyMinutes,
                    dayParts = detail.dayParts,
                    peakLabel = detail.peakDayPeriodLabel,
                    title = "Когда ты слушаешь артиста"
                )
                SegmentedWeekdayVuCard(
                    weekdayMinutes = detail.weekdayMinutes,
                    title = "Дни недели"
                )
            }
        }

        // All songs by this artist
        if (detail.tracks.isNotEmpty()) {
            item {
                Column(
                    modifier = Modifier.padding(horizontal = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "Песни в твоём эфире",
                        style = MaterialTheme.typography.titleLarge,
                        color = YandexColors.TextPrimary
                    )
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(22.dp))
                            .background(YandexColors.Surface)
                    ) {
                        detail.tracks.forEachIndexed { idx, track ->
                            ArtistDetailTrackRow(
                                rank = idx + 1,
                                track = track,
                                ratio = track.listenedMinutes.toFloat() / maxTrackMinutes.toFloat(),
                                onClick = { onOpenTrack(track.artistName, track.title) }
                            )
                            if (idx < detail.tracks.lastIndex) {
                                HorizontalDivider(
                                    modifier = Modifier.padding(start = 102.dp, end = 14.dp),
                                    thickness = 0.5.dp,
                                    color = YandexColors.Divider
                                )
                            }
                        }
                    }
                }
            }
        }

        item {
            TextButton(
                onClick = { showDeleteConfirm = true },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
            ) {
                Text(
                    text = "Удалить исполнителя из статистики",
                    color = Color(0xFFFF5A5F),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }

    if (showDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            containerColor = YandexColors.SurfaceElevated,
            title = {
                Text("Удалить исполнителя?", color = YandexColors.TextPrimary, fontWeight = FontWeight.Bold)
            },
            text = {
                Text(
                    text = "«${detail.artistName}», все его треки и прослушивания будут удалены из статистики.",
                    color = YandexColors.TextSecondary,
                    fontSize = 14.sp
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showDeleteConfirm = false
                        onDeleteArtist(detail.artistName)
                    }
                ) {
                    Text("Удалить", color = Color(0xFFFF5A5F), fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) {
                    Text("Отмена", color = YandexColors.TextPrimary)
                }
            }
        )
    }
}

@Composable
private fun ArtistMetricColumn(
    value: String,
    label: String,
    sub: String,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.padding(horizontal = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Text(
            text = value,
            color = YandexColors.TextPrimary,
            fontSize = 20.sp,
            fontWeight = FontWeight.ExtraBold
        )
        Text(
            text = label,
            color = YandexColors.TextSecondary,
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium
        )
        Text(
            text = sub,
            color = YandexColors.TextMuted,
            fontSize = 10.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun ArtistWeekdayCard(
    weekdayMinutes: List<Int>,
    favoriteWeekdayLabel: String
) {
    val labels = listOf("Пн", "Вт", "Ср", "Чт", "Пт", "Сб", "Вс")
    val maxVal = (weekdayMinutes.maxOrNull() ?: 1).coerceAtLeast(1)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(YandexColors.Surface)
            .padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Дни недели",
                style = MaterialTheme.typography.titleLarge,
                color = YandexColors.TextPrimary
            )
            Text(
                text = "Пик: $favoriteWeekdayLabel",
                color = YandexColors.Yellow,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold
            )
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(82.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.Bottom
        ) {
            weekdayMinutes.forEachIndexed { idx, mins ->
                val ratio = (mins.toFloat() / maxVal.toFloat()).coerceIn(0.08f, 1f)
                Column(
                    modifier = Modifier.weight(1f),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Bottom
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height((56f * ratio).dp)
                            .clip(RoundedCornerShape(7.dp))
                            .background(
                                when {
                                    mins == maxVal && mins > 0 -> YandexColors.Yellow
                                    mins > 0 -> YandexColors.WavePink
                                    else -> Color.White.copy(alpha = 0.08f)
                                }
                            )
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = labels.getOrElse(idx) { "" },
                        color = YandexColors.TextSecondary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
    }
}

@Composable
private fun ArtistDetailTrackRow(
    rank: Int,
    track: TrackStat,
    ratio: Float,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = "$rank",
            color = if (rank == 1) YandexColors.Yellow else YandexColors.TextMuted,
            fontWeight = FontWeight.Bold,
            fontSize = 15.sp,
            modifier = Modifier.width(28.dp)
        )
        ArtworkImage(
            imageUrl = track.coverUrl,
            fallbackTitle = track.artistName,
            cornerRadius = 8.dp,
            expandable = true,
            expandTitle = track.title,
            expandSubtitle = track.artistName,
            modifier = Modifier.size(48.dp)
        )
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = track.title,
                color = YandexColors.TextPrimary,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            val sub = buildString {
                append(track.genre)
                if (track.releaseYear != null) append(" • ${track.releaseYear}")
            }
            Text(
                text = sub,
                color = YandexColors.TextSecondary,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(5.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(3.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(Color.White.copy(alpha = 0.08f))
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(ratio.coerceIn(0.06f, 1f))
                        .height(3.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(Brush.horizontalGradient(listOf(YandexColors.Yellow, YandexColors.WavePink)))
                )
            }
        }
        Spacer(modifier = Modifier.width(10.dp))
        Column(horizontalAlignment = Alignment.End) {
            Text(
                text = "${track.playCount}×",
                color = if (rank == 1) YandexColors.Yellow else YandexColors.TextPrimary,
                fontWeight = FontWeight.Bold,
                fontSize = 14.sp
            )
            Text(
                text = "${track.listenedMinutes} мин",
                color = YandexColors.TextMuted,
                fontSize = 11.sp
            )
        }
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = "›",
            color = YandexColors.TextMuted,
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold
        )
    }
}
