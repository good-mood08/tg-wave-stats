package ru.tgwave.stats.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import ru.tgwave.stats.domain.GenreMapper
import ru.tgwave.stats.domain.LiveNowPlaying
import ru.tgwave.stats.domain.TrackDetailReport
import ru.tgwave.stats.domain.TrackPlayEntry
import ru.tgwave.stats.ui.audio.BeatFrame
import ru.tgwave.stats.ui.audio.rememberLiveBeatFrame
import ru.tgwave.stats.ui.components.AppIcons
import ru.tgwave.stats.ui.components.ArtworkImage
import ru.tgwave.stats.ui.components.CassetteDeckView
import ru.tgwave.stats.ui.components.CrispProgressBar
import ru.tgwave.stats.ui.components.HourlyActivityCard
import ru.tgwave.stats.ui.components.extractVibrantCoverColors
import ru.tgwave.stats.ui.components.formatTrackTime
import ru.tgwave.stats.ui.theme.YandexColors
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TrackDetailScreen(
    detail: TrackDetailReport,
    periodLabel: String,
    liveNowPlaying: LiveNowPlaying?,
    liveBeat: BeatFrame,
    hasAudioPermission: Boolean,
    onRequestAudioPermission: () -> Unit,
    onBack: () -> Unit,
    onOpenArtist: (String) -> Unit,
    onOpenGenre: (String) -> Unit
) {
    val coroutineScope = rememberCoroutineScope()
    var showCassette by remember { mutableStateOf(true) }

    val isThisTrackLive = liveNowPlaying != null &&
        liveNowPlaying.title.equals(detail.title, ignoreCase = true) &&
        (liveNowPlaying.artist.equals(detail.artistName, ignoreCase = true) ||
            liveNowPlaying.artist.contains(detail.primaryArtist, ignoreCase = true))

    val defaultDurMs = remember(liveNowPlaying?.durationMs, detail.recentPlays) {
        liveNowPlaying?.durationMs?.takeIf { it > 0L }
            ?: detail.recentPlays.firstOrNull { it.durationMs > 0L }?.durationMs
            ?: 195_000L
    }

    var previewSpinning by remember { mutableStateOf(true) }
    var previewPosMs by remember(detail.title, detail.artistName) { mutableLongStateOf(42_000L) }

    LaunchedEffect(isThisTrackLive, previewSpinning) {
        if (isThisTrackLive || !previewSpinning) return@LaunchedEffect
        while (true) {
            delay(250L)
            previewPosMs = (previewPosMs + 250L) % defaultDurMs.coerceAtLeast(30_000L)
        }
    }

    val effectivePlaying = if (isThisTrackLive) liveNowPlaying?.isPlaying == true else previewSpinning
    val effectivePosMs = if (isThisTrackLive) (liveNowPlaying?.positionMs ?: 0L) else previewPosMs
    val effectiveDurMs = if (isThisTrackLive) (liveNowPlaying?.durationMs ?: 0L) else defaultDurMs
    val effectiveProgress = if (effectiveDurMs > 0L) {
        (effectivePosMs.toFloat() / effectiveDurMs.toFloat()).coerceIn(0f, 1f)
    } else {
        0.35f
    }

    val effectiveCover = if (isThisTrackLive) {
        liveNowPlaying?.coverUrl ?: detail.coverUrl ?: detail.artistImageUrl
    } else {
        detail.coverUrl ?: detail.artistImageUrl
    }
    val directBmp = if (isThisTrackLive && effectiveCover.isNullOrBlank()) liveNowPlaying?.coverBitmap else null

    var rawColors by remember(detail.title, detail.artistName) {
        mutableStateOf(Color(GenreMapper.colorForGenre(detail.genre)) to YandexColors.WavePink)
    }
    val primaryColor by animateColorAsState(rawColors.first, tween(650), label = "trackPrimary")
    val secondaryColor by animateColorAsState(rawColors.second, tween(650), label = "trackSecondary")

    val previewBeat = rememberLiveBeatFrame(
        isPlaying = !isThisTrackLive && previewSpinning,
        positionMs = previewPosMs,
        trackBpm = detail.bpm,
        hasAudioPermission = false,
        trackKey = "${detail.artistName}::${detail.title}"
    )
    val beat = if (isThisTrackLive) liveBeat else previewBeat
    val requestAudioPermission = onRequestAudioPermission

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(YandexColors.Background)
            .navigationBarsPadding(),
        contentPadding = PaddingValues(bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Ambient cover backdrop + Top bar + Cassette / Artwork stage
        item {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(YandexColors.Surface)
            ) {
                ArtworkImage(
                    imageUrl = effectiveCover,
                    directBitmap = directBmp,
                    fallbackTitle = detail.artistName,
                    cornerRadius = 0.dp,
                    modifier = Modifier
                        .matchParentSize()
                        .blur(30.dp)
                        .alpha(0.55f)
                )
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .background(
                            Brush.verticalGradient(
                                colorStops = arrayOf(
                                    0.0f to Color(0x99000000),
                                    0.6f to Color(0xCC09090C),
                                    1.0f to YandexColors.Background
                                )
                            )
                        )
                )

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    // Header row: Back button + Rank/Live badge + Кассета/Обложка toggle
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .background(Color.Black.copy(alpha = 0.48f))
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

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (isThisTrackLive) {
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(50))
                                        .background(primaryColor)
                                        .padding(horizontal = 10.dp, vertical = 5.dp)
                                ) {
                                    Text(
                                        text = if (effectivePlaying) "● В ЭФИРЕ" else "❚❚ ПАУЗА",
                                        color = Color.Black,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.ExtraBold
                                    )
                                }
                            } else if (detail.rankInPeriod != null) {
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(50))
                                        .background(YandexColors.Yellow)
                                        .padding(horizontal = 10.dp, vertical = 5.dp)
                                ) {
                                    Text(
                                        text = "#${detail.rankInPeriod} в топе",
                                        color = YandexColors.OnYellow,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.ExtraBold
                                    )
                                }
                            }

                            Row(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .background(Color.Black.copy(alpha = 0.55f))
                                    .padding(2.dp),
                                horizontalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                DetailViewToggle("Кассета", selected = showCassette) { showCassette = true }
                                DetailViewToggle("Обложка", selected = !showCassette) { showCassette = false }
                            }
                        }
                    }

                    // Main Cassette Deck OR Large Pulsing Cover
                    if (showCassette) {
                        CassetteDeckView(
                            title = detail.title,
                            artist = detail.artistName,
                            metaSubtitle = periodLabel,
                            coverUrl = effectiveCover,
                            directBitmap = directBmp,
                            accentColor = primaryColor,
                            secondaryColor = secondaryColor,
                            isPlaying = effectivePlaying,
                            progress = effectiveProgress,
                            positionLabel = formatTrackTime(effectivePosMs),
                            durationLabel = if (effectiveDurMs > 0L) formatTrackTime(effectiveDurMs) else "—:—",
                            beat = beat,
                            compact = false,
                            onBitmapLoaded = { bmp ->
                                coroutineScope.launch { rawColors = extractVibrantCoverColors(bmp) }
                            }
                        )
                    } else {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(236.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Canvas(modifier = Modifier.size(236.dp)) {
                                val kick = if (effectivePlaying) beat.kick else 0f
                                val r = (size.minDimension / 2f) * (0.90f + kick * 0.25f)
                                drawCircle(
                                    brush = Brush.radialGradient(
                                        colors = listOf(
                                            primaryColor.copy(alpha = if (effectivePlaying) 0.22f + kick * 0.45f else 0.14f),
                                            Color.Transparent
                                        ),
                                        center = center,
                                        radius = r
                                    ),
                                    radius = r
                                )
                            }
                            ArtworkImage(
                                imageUrl = effectiveCover,
                                directBitmap = directBmp,
                                fallbackTitle = detail.artistName,
                                cornerRadius = 24.dp,
                                onBitmapLoaded = { bmp ->
                                    coroutineScope.launch { rawColors = extractVibrantCoverColors(bmp) }
                                },
                                expandable = true,
                                expandTitle = detail.title,
                                expandSubtitle = detail.artistName,
                                modifier = Modifier
                                    .size(210.dp)
                                    .graphicsLayer {
                                        val s = 1f + if (effectivePlaying) beat.kick * 0.045f else 0f
                                        scaleX = s
                                        scaleY = s
                                    }
                                    .border(
                                        width = 1.5.dp,
                                        color = primaryColor.copy(
                                            alpha = if (effectivePlaying) 0.22f + beat.kick * 0.30f else 0.22f
                                        ),
                                        shape = RoundedCornerShape(24.dp)
                                    )
                            )
                        }
                    }

                    // Controls row under deck: live FFT permission chip OR cassette demo spin toggle
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (!isThisTrackLive) {
                            Row(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .background(Color.White.copy(alpha = 0.10f))
                                    .clickable { previewSpinning = !previewSpinning }
                                    .padding(horizontal = 12.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = AppIcons.Play,
                                    contentDescription = null,
                                    tint = primaryColor,
                                    modifier = Modifier.size(12.dp)
                                )
                                Text(
                                    text = if (previewSpinning) "Пауза кассеты" else "Крутить кассету",
                                    color = Color.White,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        } else if (!hasAudioPermission) {
                            Row(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .background(YandexColors.YellowSoft)
                                    .clickable(onClick = requestAudioPermission)
                                    .padding(horizontal = 12.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "⚡ Включить точный FFT-бит по звуку",
                                    color = YandexColors.Yellow,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        } else {
                            Text(
                                text = if (beat.isLiveAudioFft) "● Синхронизация по аудиовыходу активна" else "● Ритм ${beat.effectiveBpm} BPM",
                                color = YandexColors.WaveEmerald,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }

                        if (detail.bpm != null) {
                            Text(
                                text = "${detail.bpm} BPM",
                                color = YandexColors.TextSecondary,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }

                    // Title + Clickable Artist Card + Clickable Genre / Year chips
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            text = detail.title,
                            color = Color.White,
                            fontSize = 25.sp,
                            lineHeight = 29.sp,
                            fontWeight = FontWeight.ExtraBold
                        )

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .background(Color.White.copy(alpha = 0.08f))
                                .clickable { onOpenArtist(detail.primaryArtist) }
                                .padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            ArtworkImage(
                                imageUrl = detail.artistImageUrl ?: effectiveCover,
                                fallbackTitle = detail.primaryArtist,
                                isCircle = true,
                                expandable = true,
                                expandTitle = detail.artistName,
                                expandSubtitle = "Исполнитель",
                                modifier = Modifier.size(38.dp)
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = detail.artistName,
                                    color = Color.White,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "Открыть статистику артиста",
                                    color = YandexColors.TextSecondary,
                                    fontSize = 11.sp
                                )
                            }
                            Text(
                                text = "›",
                                color = YandexColors.TextSecondary,
                                fontSize = 20.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }

                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            val genreColor = Color(GenreMapper.colorForGenre(detail.genre))
                            Row(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .background(genreColor.copy(alpha = 0.16f))
                                    .clickable { onOpenGenre(detail.genre) }
                                    .padding(horizontal = 12.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(7.dp)
                                        .clip(CircleShape)
                                        .background(genreColor)
                                )
                                Text(
                                    text = "${detail.genre} ›",
                                    color = Color.White,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }

                            if (detail.releaseYear != null) {
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(50))
                                        .background(Color.White.copy(alpha = 0.09f))
                                        .padding(horizontal = 12.dp, vertical = 6.dp)
                                ) {
                                    Text(
                                        text = "${detail.releaseYear} год",
                                        color = YandexColors.TextPrimary,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // 3-column metrics strip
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
                TrackMetricCol(
                    value = if (detail.listenedMinutes > 0) "${detail.listenedMinutes} мин" else "${detail.totalListenedSeconds} с",
                    label = "Время",
                    sub = periodLabel,
                    modifier = Modifier.weight(1f)
                )
                Box(
                    modifier = Modifier
                        .width(0.5.dp)
                        .height(36.dp)
                        .background(YandexColors.Divider)
                )
                TrackMetricCol(
                    value = "${detail.playCount}×",
                    label = "Включений",
                    sub = "макс. ${detail.maxPlaysInSingleDay}× за день",
                    modifier = Modifier.weight(1f)
                )
                Box(
                    modifier = Modifier
                        .width(0.5.dp)
                        .height(36.dp)
                        .background(YandexColors.Divider)
                )
                TrackMetricCol(
                    value = "${detail.avgCompletionPercent}%",
                    label = "Дослуш.",
                    sub = detail.peakDayPeriodLabel.substringBefore(" "),
                    modifier = Modifier.weight(1f)
                )
            }
        }

        if (detail.playCount > 0) {
            item {
                HourlyActivityCard(
                    hourlyMinutes = detail.hourlyMinutes,
                    dayParts = detail.dayParts,
                    peakLabel = detail.peakDayPeriodLabel,
                    title = "Когда звучит этот трек",
                    modifier = Modifier.padding(horizontal = 16.dp)
                )
            }
        }

        if (detail.recentPlays.isNotEmpty()) {
            item {
                Column(
                    modifier = Modifier.padding(horizontal = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "История включений в Telegram",
                        style = MaterialTheme.typography.titleLarge,
                        color = YandexColors.TextPrimary
                    )
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(22.dp))
                            .background(YandexColors.Surface)
                    ) {
                        detail.recentPlays.forEachIndexed { idx, entry ->
                            TrackPlayHistoryRow(entry = entry)
                            if (idx < detail.recentPlays.lastIndex) {
                                HorizontalDivider(
                                    modifier = Modifier.padding(horizontal = 16.dp),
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
private fun DetailViewToggle(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(if (selected) Color.White else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 5.dp)
    ) {
        Text(
            text = label,
            color = if (selected) Color.Black else YandexColors.TextSecondary,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold
        )
    }
}

@Composable
private fun TrackMetricCol(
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
private fun TrackPlayHistoryRow(entry: TrackPlayEntry) {
    val dateLabel = remember(entry.playedAtEpochMs) {
        val fmt = DateTimeFormatter.ofPattern("d MMM · HH:mm", java.util.Locale("ru"))
        Instant.ofEpochMilli(entry.playedAtEpochMs).atZone(ZoneId.systemDefault()).format(fmt)
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = dateLabel,
                color = YandexColors.TextPrimary,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = "${formatTrackTime(entry.listenedMs)} · ${entry.completionPercent}%",
                color = YandexColors.Yellow,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                style = LocalTextStyle.current.copy(fontFeatureSettings = "tnum")
            )
        }
        CrispProgressBar(
            progress = entry.completionPercent / 100f,
            color = if (entry.completionPercent >= 75) YandexColors.WaveEmerald else YandexColors.Yellow,
            height = 4.dp
        )
    }
}
