package ru.tgwave.stats.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ru.tgwave.stats.domain.ArtistStat
import ru.tgwave.stats.domain.GenreDetailReport
import ru.tgwave.stats.domain.TelegramMetadataCleaner
import ru.tgwave.stats.domain.TrackStat
import ru.tgwave.stats.ui.components.AppIcons
import ru.tgwave.stats.ui.components.ArtworkImage
import ru.tgwave.stats.ui.theme.YandexColors

@Composable
fun GenreDetailScreen(
    detail: GenreDetailReport,
    periodLabel: String,
    onBack: () -> Unit,
    onOpenArtist: (String) -> Unit,
    onOpenTrack: (String, String) -> Unit
) {
    val genreColor = remember(detail.colorHex) { Color(detail.colorHex) }
    val maxArtistMinutes = remember(detail.artists) {
        (detail.artists.maxOfOrNull { it.listenedMinutes } ?: 1).coerceAtLeast(1)
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(YandexColors.Background)
            .statusBarsPadding()
            .navigationBarsPadding(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(YandexColors.Surface)
                        .clickable(onClick = onBack),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = AppIcons.Back,
                        contentDescription = "Назад",
                        tint = YandexColors.TextPrimary,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(11.dp)
                                .clip(CircleShape)
                                .background(genreColor)
                        )
                        Text(
                            text = detail.genre,
                            style = MaterialTheme.typography.headlineMedium,
                            color = YandexColors.TextPrimary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Text(
                        text = periodLabel,
                        color = YandexColors.TextSecondary,
                        fontSize = 13.sp
                    )
                }
            }
        }

        // Summary strip
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .background(YandexColors.Surface)
                    .padding(vertical = 14.dp, horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                GenreStatCol(
                    value = "${detail.listenedMinutes} мин",
                    label = "Время",
                    sub = "${detail.sharePercent}% эфира",
                    modifier = Modifier.weight(1f)
                )
                Box(
                    modifier = Modifier
                        .width(0.5.dp)
                        .height(36.dp)
                        .background(YandexColors.Divider)
                )
                GenreStatCol(
                    value = "${detail.artists.size}",
                    label = "Групп / артистов",
                    sub = "${detail.playCount} прослуш.",
                    modifier = Modifier.weight(1f)
                )
                Box(
                    modifier = Modifier
                        .width(0.5.dp)
                        .height(36.dp)
                        .background(YandexColors.Divider)
                )
                GenreStatCol(
                    value = "${detail.tracks.size}",
                    label = "Разных песен",
                    sub = "в подборке",
                    modifier = Modifier.weight(1f)
                )
            }
        }

        // Artists / Bands in this genre
        if (detail.artists.isNotEmpty()) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Группы и исполнители",
                        style = MaterialTheme.typography.titleLarge,
                        color = YandexColors.TextPrimary
                    )
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(22.dp))
                            .background(YandexColors.Surface)
                    ) {
                        detail.artists.forEachIndexed { idx, artist ->
                            GenreArtistRow(
                                rank = idx + 1,
                                artist = artist,
                                ratio = artist.listenedMinutes.toFloat() / maxArtistMinutes.toFloat(),
                                accentColor = genreColor,
                                onClick = { onOpenArtist(artist.artistName) }
                            )
                            if (idx < detail.artists.lastIndex) {
                                HorizontalDivider(
                                    modifier = Modifier.padding(start = 104.dp, end = 14.dp),
                                    thickness = 0.5.dp,
                                    color = YandexColors.Divider
                                )
                            }
                        }
                    }
                }
            }
        }

        // Top tracks in this genre
        if (detail.tracks.isNotEmpty()) {
            item {
                val shownTracks = detail.tracks.take(25)
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Треки в жанре",
                        style = MaterialTheme.typography.titleLarge,
                        color = YandexColors.TextPrimary
                    )
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(22.dp))
                            .background(YandexColors.Surface)
                    ) {
                        shownTracks.forEachIndexed { idx, track ->
                            GenreTrackRow(
                                track = track,
                                onClick = { onOpenTrack(track.artistName, track.title) }
                            )
                            if (idx < shownTracks.lastIndex) {
                                HorizontalDivider(
                                    modifier = Modifier.padding(start = 76.dp, end = 14.dp),
                                    thickness = 0.5.dp,
                                    color = YandexColors.Divider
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
private fun GenreStatCol(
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
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = sub,
            color = YandexColors.TextMuted,
            fontSize = 10.sp
        )
    }
}

@Composable
private fun GenreArtistRow(
    rank: Int,
    artist: ArtistStat,
    ratio: Float,
    accentColor: Color,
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
            color = if (rank == 1) accentColor else YandexColors.TextMuted,
            fontWeight = FontWeight.Bold,
            fontSize = 15.sp,
            modifier = Modifier.width(26.dp)
        )
        ArtworkImage(
            imageUrl = artist.imageUrl,
            fallbackTitle = artist.artistName,
            isCircle = true,
            expandable = true,
            expandTitle = artist.artistName,
            expandSubtitle = "Исполнитель",
            modifier = Modifier.size(50.dp)
        )
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = artist.artistName,
                color = YandexColors.TextPrimary,
                fontWeight = FontWeight.SemiBold,
                fontSize = 15.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "Хит: ${artist.topTrackTitle}",
                color = YandexColors.TextSecondary,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(6.dp))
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
                        .background(accentColor)
                )
            }
        }
        Spacer(modifier = Modifier.width(10.dp))
        Column(horizontalAlignment = Alignment.End) {
            Text(
                text = "${artist.listenedMinutes} мин",
                color = YandexColors.TextPrimary,
                fontWeight = FontWeight.Bold,
                fontSize = 14.sp
            )
            Text(
                text = "${artist.sharePercent}%",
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

@Composable
private fun GenreTrackRow(
    track: TrackStat,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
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
                fontWeight = FontWeight.SemiBold,
                fontSize = 15.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            val sub = buildString {
                append(track.artistName)
                if (track.releaseYear != null) append(" • ${track.releaseYear}")
            }
            Text(
                text = sub,
                color = YandexColors.TextSecondary,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(modifier = Modifier.width(8.dp))
        Column(horizontalAlignment = Alignment.End) {
            Text(
                text = "${track.playCount}×",
                color = YandexColors.TextPrimary,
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
