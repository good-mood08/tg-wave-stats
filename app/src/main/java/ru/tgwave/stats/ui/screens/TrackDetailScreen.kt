package ru.tgwave.stats.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.ui.platform.LocalContext
import java.net.URLEncoder
import kotlinx.coroutines.launch
import ru.tgwave.stats.data.AiResolvedTrack
import ru.tgwave.stats.data.BatchAiPromptHelper
import ru.tgwave.stats.data.LyricsSearchHit
import ru.tgwave.stats.domain.GenreMapper
import ru.tgwave.stats.domain.LiveNowPlaying
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import ru.tgwave.stats.domain.MediaSourceGroup
import ru.tgwave.stats.domain.MediaSources
import ru.tgwave.stats.domain.TrackDetailReport
import ru.tgwave.stats.domain.TrackPlayEntry
import ru.tgwave.stats.ui.audio.BeatFrame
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
    followLive: Boolean,
    liveNowPlaying: LiveNowPlaying?,
    liveBeat: BeatFrame,
    hasAudioPermission: Boolean,
    aiEnabled: Boolean,
    onRequestAudioPermission: () -> Unit,
    onTogglePlayPause: () -> Unit = {},
    onSkipPrevious: () -> Unit = {},
    onSkipNext: () -> Unit = {},
    onOpenLyrics: (artist: String, title: String, coverUrl: String?, durationMs: Long, followLive: Boolean) -> Unit,
    onSearchByLyrics: suspend (String) -> List<LyricsSearchHit>,
    onIdentifyWithAi: suspend (String, String, String?) -> AiResolvedTrack?,
    onSaveManualEdit: (oldPrimary: String, oldTitle: String, newArtist: String, newTitle: String, newGenre: String, newYear: Int?) -> Unit,
    isBusy: Boolean = false,
    onRefreshTrackInfo: (primaryArtist: String, title: String) -> Unit = { _, _ -> },
    onOpenTrackRecognition: (TrackDetailReport) -> Unit = {},
    onDeleteTrack: (primaryArtist: String, title: String) -> Unit = { _, _ -> },
    telegramMusicBot: String = "",
    onLaunchTrack: (artist: String, title: String, sourcePackage: String?, targetOverride: MediaSourceGroup?) -> Unit = { _, _, _, _ -> },
    onCopyTrackQuery: (artist: String, title: String) -> Unit = { _, _ -> },
    onBack: () -> Unit,
    onOpenArtist: (String) -> Unit,
    onOpenGenre: (String) -> Unit
) {
    val coroutineScope = rememberCoroutineScope()
    var showCassette by remember { mutableStateOf(true) }
    var showEditDialog by remember { mutableStateOf(false) }
    var showDeleteConfirm by remember { mutableStateOf(false) }
    var showLaunchChooser by remember { mutableStateOf(false) }

    val isThisTrackLive = liveNowPlaying != null && run {
        fun norm(s: String) = s.trim().lowercase().replace('ё', 'е')
        val lTitle = norm(liveNowPlaying.title)
        val dTitle = norm(detail.title)
        val titleOk = lTitle == dTitle || (lTitle.substringBefore(" (").trim() == dTitle.substringBefore(" (").trim())
        val lArt = norm(liveNowPlaying.artist)
        val dArt = norm(detail.artistName)
        val dPrim = norm(detail.primaryArtist)
        val artistOk = lArt == dArt || lArt == dPrim ||
            (dPrim.length >= 2 && lArt.contains(dPrim)) ||
            (lArt.length >= 2 && dArt.contains(lArt))
        titleOk && artistOk
    }

    val effectivePlaying = isThisTrackLive && liveNowPlaying?.isPlaying == true
    val effectivePosMs = if (isThisTrackLive) (liveNowPlaying?.positionMs ?: 0L) else 0L
    val effectiveDurMs = if (isThisTrackLive) {
        liveNowPlaying?.durationMs ?: 0L
    } else {
        detail.recentPlays.firstOrNull { it.durationMs > 0L }?.durationMs ?: 0L
    }
    val effectiveProgress = if (isThisTrackLive && effectiveDurMs > 0L) {
        (effectivePosMs.toFloat() / effectiveDurMs.toFloat()).coerceIn(0f, 1f)
    } else {
        0f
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

    // FIX: Non-live tracks ALWAYS use BeatFrame.IDLE — never fake a beat on another song!
    val beat = if (effectivePlaying) liveBeat else BeatFrame.IDLE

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
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    // Header row: Back button + Rank/Live badge + Кассета/Обложка toggle
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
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
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(CircleShape)
                                    .background(Color.Black.copy(alpha = 0.48f))
                                    .clickable(enabled = !isBusy) {
                                        onRefreshTrackInfo(detail.primaryArtist, detail.title)
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                if (isBusy) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(16.dp),
                                        strokeWidth = 2.dp,
                                        color = YandexColors.Yellow
                                    )
                                } else {
                                    Text(
                                        text = "↻",
                                        color = YandexColors.Yellow,
                                        fontSize = 18.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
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

                    // Smooth transition when track switches automatically in followLive mode
                    AnimatedContent(
                        targetState = Pair(detail.artistName, detail.title),
                        transitionSpec = { fadeIn(tween(300)) togetherWith fadeOut(tween(220)) },
                        label = "trackDeckTransition"
                    ) { (_, _) ->
                        if (showCassette) {
                            CassetteDeckView(
                                title = detail.title,
                                artist = detail.artistName,
                                metaSubtitle = detail.genre,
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
                    }

                    // Clean Yandex Music-style live controls (only when track is actually playing/paused in Telegram)
                    if (isThisTrackLive) {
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
                                Text("⏮", color = Color.White, fontSize = 18.sp)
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
                                    text = if (effectivePlaying) "❚❚" else "▶",
                                    color = Color.Black,
                                    fontSize = 19.sp,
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
                                Text("⏭", color = Color.White, fontSize = 18.sp)
                            }
                        }
                    }

                    // Title + Artist + Chips + Action Buttons (Текст + Уточнить трек)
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
                            if (!detail.primarySourcePackage.isNullOrBlank()) {
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(50))
                                        .background(Color.White.copy(alpha = 0.09f))
                                        .padding(horizontal = 12.dp, vertical = 6.dp)
                                ) {
                                    Text(
                                        text = MediaSources.humanAppName(detail.primarySourcePackage),
                                        color = YandexColors.TextSecondary,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .weight(1.15f)
                                    .height(46.dp)
                                    .clip(RoundedCornerShape(50))
                                    .background(YandexColors.Yellow)
                                    .clickable { showLaunchChooser = true },
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "▶ Слушать",
                                    color = YandexColors.OnYellow,
                                    fontWeight = FontWeight.ExtraBold,
                                    fontSize = 14.sp,
                                    maxLines = 1
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(46.dp)
                                    .clip(RoundedCornerShape(50))
                                    .background(Color.White.copy(alpha = 0.13f))
                                    .border(0.8.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(50))
                                    .clickable {
                                        onOpenLyrics(
                                            detail.primaryArtist,
                                            detail.title,
                                            effectiveCover,
                                            if (isThisTrackLive && (liveNowPlaying?.durationMs ?: 0L) > 0L) liveNowPlaying!!.durationMs else effectiveDurMs,
                                            followLive || isThisTrackLive
                                        )
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "Текст",
                                    color = Color.White,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 14.sp,
                                    maxLines = 1
                                )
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
                        text = "История прослушиваний",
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

        // Secondary actions: refresh catalog info or manually refine track
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Button(
                    onClick = { onRefreshTrackInfo(detail.primaryArtist, detail.title) },
                    enabled = !isBusy,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = YandexColors.Surface,
                        contentColor = YandexColors.Yellow
                    ),
                    shape = RoundedCornerShape(50),
                    modifier = Modifier.weight(1f)
                ) {
                    if (isBusy) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(14.dp),
                            strokeWidth = 2.dp,
                            color = YandexColors.Yellow
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                    }
                    Text("↻ Обновить инфу", fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                }
                Button(
                    onClick = { onOpenTrackRecognition(detail) },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = YandexColors.Surface,
                        contentColor = YandexColors.TextPrimary
                    ),
                    shape = RoundedCornerShape(50),
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Уточнить трек", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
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
                    text = "Удалить трек из статистики",
                    color = Color(0xFFFF5A5F),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }

    if (showLaunchChooser) {
        val originGroup = MediaSources.classifyPackage(detail.primarySourcePackage)
        val originAppName = detail.primarySourcePackage?.takeIf { it.isNotBlank() }?.let { MediaSources.humanAppName(it) }
        AlertDialog(
            onDismissRequest = { showLaunchChooser = false },
            containerColor = YandexColors.SurfaceElevated,
            title = {
                Text(
                    text = "Где открыть трек?",
                    color = YandexColors.TextPrimary,
                    fontWeight = FontWeight.Bold,
                    fontSize = 18.sp
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                    val tgLabel = if (telegramMusicBot.isNotBlank()) {
                        "Telegram (@$telegramMusicBot)"
                    } else {
                        "Telegram (скопировать в буфер)"
                    }
                    val baseChoices = listOf(
                        MediaSourceGroup.TELEGRAM to tgLabel,
                        MediaSourceGroup.YANDEX_MUSIC to "Яндекс Музыка (поиск)",
                        MediaSourceGroup.VK_MUSIC to "VK / VK Музыка (поиск)",
                        MediaSourceGroup.YOUTUBE_MUSIC to "YouTube Music",
                        MediaSourceGroup.YOUTUBE to "YouTube (поиск)",
                        MediaSourceGroup.LOCAL_AND_OTHER to "Локальный плеер"
                    )
                    val sortedChoices = if (originGroup != null) {
                        baseChoices.sortedByDescending { it.first == originGroup }
                    } else {
                        baseChoices
                    }
                    sortedChoices.forEach { (grp, lbl) ->
                        val isOrigin = originGroup != null && grp == originGroup
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (isOrigin) YandexColors.YellowSoft else YandexColors.Surface)
                                .then(
                                    if (isOrigin) Modifier.border(1.dp, YandexColors.Yellow.copy(alpha = 0.55f), RoundedCornerShape(12.dp))
                                    else Modifier
                                )
                                .clickable {
                                    showLaunchChooser = false
                                    onLaunchTrack(detail.primaryArtist, detail.title, detail.primarySourcePackage, grp)
                                }
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                Text(
                                    text = lbl,
                                    color = if (isOrigin) YandexColors.Yellow else YandexColors.TextPrimary,
                                    fontSize = 14.sp,
                                    fontWeight = if (isOrigin) FontWeight.ExtraBold else FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (isOrigin) {
                                    Text(
                                        text = if (!originAppName.isNullOrBlank()) "Из $originAppName" else "Отсюда трек",
                                        color = YandexColors.Yellow.copy(alpha = 0.82f),
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Medium
                                    )
                                }
                            }
                            if (isOrigin) {
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(50))
                                        .background(YandexColors.Yellow)
                                        .padding(horizontal = 8.dp, vertical = 3.dp)
                                ) {
                                    Text(
                                        text = "Отсюда",
                                        color = YandexColors.OnYellow,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.ExtraBold
                                    )
                                }
                            } else {
                                Text("›", color = YandexColors.TextMuted, fontSize = 16.sp)
                            }
                        }
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color.White.copy(alpha = 0.06f))
                            .clickable {
                                showLaunchChooser = false
                                onCopyTrackQuery(detail.primaryArtist, detail.title)
                            }
                            .padding(horizontal = 14.dp, vertical = 11.dp),
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Text("Скопировать название", color = YandexColors.Yellow, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showLaunchChooser = false }) {
                    Text("Закрыть", color = YandexColors.Yellow)
                }
            }
        )
    }

    if (showDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            containerColor = YandexColors.SurfaceElevated,
            title = {
                Text("Удалить трек?", color = YandexColors.TextPrimary, fontWeight = FontWeight.Bold)
            },
            text = {
                Text(
                    text = "«${detail.title}» (${detail.artistName}) и все его прослушивания будут удалены из статистики.",
                    color = YandexColors.TextSecondary,
                    fontSize = 14.sp
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showDeleteConfirm = false
                        onDeleteTrack(detail.primaryArtist, detail.title)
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

    if (showEditDialog) {
        FixTrackDialog(
            detail = detail,
            aiEnabled = aiEnabled,
            onSearchByLyrics = onSearchByLyrics,
            onIdentifyWithAi = onIdentifyWithAi,
            onSave = { newArtist, newTitle, newGenre, newYear ->
                onSaveManualEdit(detail.primaryArtist, detail.title, newArtist, newTitle, newGenre, newYear)
                showEditDialog = false
            },
            onDismiss = { showEditDialog = false }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FixTrackDialog(
    detail: TrackDetailReport,
    aiEnabled: Boolean,
    onSearchByLyrics: suspend (String) -> List<LyricsSearchHit>,
    onIdentifyWithAi: suspend (String, String, String?) -> AiResolvedTrack?,
    onSave: (String, String, String, Int?) -> Unit,
    onDismiss: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var tabIndex by remember { mutableStateOf(0) } // 0 = По тексту / ИИ, 1 = Вручную

    var titleText by remember { mutableStateOf(detail.title) }
    var artistText by remember { mutableStateOf(detail.artistName) }
    var yearText by remember { mutableStateOf(detail.releaseYear?.toString().orEmpty()) }
    var selectedGenre by remember { mutableStateOf(detail.genre.ifBlank { GenreMapper.DEFAULT_TG_GENRE }) }

    var snippet by remember { mutableStateOf("") }
    var aiPromptCopied by remember { mutableStateOf(false) }
    var aiResponseText by remember { mutableStateOf("") }
    var searching by remember { mutableStateOf(false) }
    var statusNote by remember { mutableStateOf<String?>(null) }
    var hits by remember { mutableStateOf<List<LyricsSearchHit>>(emptyList()) }

    val textFieldColors = OutlinedTextFieldDefaults.colors(
        focusedTextColor = YandexColors.TextPrimary,
        unfocusedTextColor = YandexColors.TextPrimary,
        focusedBorderColor = YandexColors.Yellow,
        unfocusedBorderColor = Color.White.copy(alpha = 0.22f),
        focusedLabelColor = YandexColors.Yellow,
        unfocusedLabelColor = YandexColors.TextSecondary,
        cursorColor = YandexColors.Yellow
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = YandexColors.SurfaceElevated,
        title = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Уточнить трек",
                    color = YandexColors.TextPrimary,
                    fontWeight = FontWeight.Bold,
                    fontSize = 18.sp
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(50))
                        .background(Color.Black.copy(alpha = 0.3f))
                        .padding(3.dp)
                ) {
                    DetailViewToggle("Спросить у ИИ", selected = tabIndex == 0) { tabIndex = 0 }
                    Spacer(modifier = Modifier.width(4.dp))
                    DetailViewToggle("Вручную", selected = tabIndex == 1) { tabIndex = 1 }
                }
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 380.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (tabIndex == 0) {
                    val ctx = LocalContext.current
                    val googleQuery = remember(detail.artistName, detail.title) {
                        URLEncoder.encode(
                            "${detail.artistName.takeUnless { it == "Неизвестный артист" }.orEmpty()} ${detail.title} песня исполнитель год".trim(),
                            "UTF-8"
                        )
                    }

                    Text(
                        text = "Без API-ключа: скопируй промпт, отправь в любой бесплатный чат ИИ и вставь JSON-ответ обратно.",
                        color = YandexColors.TextSecondary,
                        fontSize = 12.sp
                    )

                    Button(
                        onClick = {
                            val prompt = BatchAiPromptHelper.buildSingleTrackPrompt(
                                artist = detail.artistName,
                                title = detail.title,
                                lyricsSnippet = snippet.ifBlank { null }
                            )
                            val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                            cm?.setPrimaryClip(ClipData.newPlainText("Волна — трек", prompt))
                            aiPromptCopied = true
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = YandexColors.Yellow,
                            contentColor = YandexColors.OnYellow
                        ),
                        shape = RoundedCornerShape(50),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = if (aiPromptCopied) "Скопировано! Открой чат ниже" else "1. Скопировать промпт для трека",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    val quickLinks = listOf(
                        "ChatGPT" to "https://chatgpt.com/",
                        "Gemini" to "https://gemini.google.com/",
                        "DeepSeek" to "https://chat.deepseek.com/",
                        "Алиса" to "https://alice.yandex.ru/",
                        "Google" to "https://www.google.com/search?q=$googleQuery"
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        quickLinks.forEach { (label, url) ->
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .background(Color.White.copy(alpha = 0.10f))
                                    .clickable {
                                        runCatching {
                                            ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                                        }
                                    }
                                    .padding(horizontal = 11.dp, vertical = 6.dp)
                            ) {
                                Text(
                                    text = label,
                                    color = if (label == "Google") YandexColors.Yellow else Color.White,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }

                    OutlinedTextField(
                        value = aiResponseText,
                        onValueChange = { aiResponseText = it },
                        label = { Text("2. Вставь JSON-ответ ИИ") },
                        singleLine = false,
                        maxLines = 4,
                        colors = textFieldColors,
                        modifier = Modifier.fillMaxWidth()
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = {
                                val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                val clipText = cm?.primaryClip?.getItemAt(0)?.coerceToText(ctx)?.toString().orEmpty()
                                if (clipText.isNotBlank()) aiResponseText = clipText
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Color.White.copy(alpha = 0.10f),
                                contentColor = Color.White
                            ),
                            shape = RoundedCornerShape(50),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                        ) {
                            Text("Из буфера", fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                        }
                        Button(
                            onClick = {
                                val parsed = BatchAiPromptHelper.parseSingleResponse(aiResponseText)
                                if (parsed != null) {
                                    artistText = parsed.artist
                                    titleText = parsed.title
                                    if (parsed.releaseYear != null) yearText = parsed.releaseYear.toString()
                                    if (!parsed.genre.isNullOrBlank()) {
                                        selectedGenre = GenreMapper.pickBestGenre(listOf(parsed.genre), parsed.artist, parsed.title)
                                    }
                                    statusNote = "Распознано! Проверь и нажми «Сохранить»"
                                    tabIndex = 1
                                } else {
                                    statusNote = "Не удалось разобрать JSON — проверь ответ"
                                }
                            },
                            enabled = aiResponseText.isNotBlank(),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = YandexColors.Yellow,
                                contentColor = YandexColors.OnYellow
                            ),
                            shape = RoundedCornerShape(50),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Применить ответ ИИ", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }

                    HorizontalDivider(
                        thickness = 0.5.dp,
                        color = Color.White.copy(alpha = 0.12f),
                        modifier = Modifier.padding(vertical = 2.dp)
                    )

                    Text(
                        text = "Или найди по строчке текста (LRCLIB):",
                        color = YandexColors.TextMuted,
                        fontSize = 11.sp
                    )
                    OutlinedTextField(
                        value = snippet,
                        onValueChange = { snippet = it },
                        label = { Text("Строчка текста песни") },
                        singleLine = false,
                        maxLines = 2,
                        colors = textFieldColors,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = {
                                if (snippet.trim().length < 4) {
                                    statusNote = "Введи хотя бы 4 символа текста"
                                    return@Button
                                }
                                scope.launch {
                                    searching = true
                                    statusNote = null
                                    hits = onSearchByLyrics(snippet)
                                    if (hits.isEmpty()) statusNote = "По тексту ничего не нашлось"
                                    searching = false
                                }
                            },
                            enabled = !searching,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Color.White.copy(alpha = 0.12f),
                                contentColor = Color.White
                            ),
                            shape = RoundedCornerShape(50),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Искать по тексту", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }

                    if (searching) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = YandexColors.Yellow
                            )
                            Text("Поиск…", color = YandexColors.TextSecondary, fontSize = 12.sp)
                        }
                    }
                    if (!statusNote.isNullOrBlank()) {
                        Text(statusNote!!, color = YandexColors.Yellow, fontSize = 12.sp)
                    }
                    hits.forEach { hit ->
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(Color.White.copy(alpha = 0.08f))
                                .clickable {
                                    artistText = hit.artistName
                                    titleText = hit.trackName
                                    tabIndex = 1
                                }
                                .padding(10.dp)
                        ) {
                            Text(hit.trackName, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                            Text(
                                buildString {
                                    append(hit.artistName)
                                    hit.albumName?.let { append(" • $it") }
                                },
                                color = YandexColors.TextSecondary,
                                fontSize = 11.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                } else {
                    OutlinedTextField(
                        value = titleText,
                        onValueChange = { titleText = it },
                        label = { Text("Название трека") },
                        singleLine = true,
                        colors = textFieldColors,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = artistText,
                        onValueChange = { artistText = it },
                        label = { Text("Исполнитель") },
                        singleLine = true,
                        colors = textFieldColors,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = yearText,
                        onValueChange = { if (it.length <= 4) yearText = it.filter(Char::isDigit) },
                        label = { Text("Год оригинального выхода") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        colors = textFieldColors,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text("Жанр", color = YandexColors.TextSecondary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        GenreMapper.allBaseGenres.forEach { g ->
                            val selected = selectedGenre == g
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .background(if (selected) YandexColors.Yellow else Color.White.copy(alpha = 0.09f))
                                    .clickable { selectedGenre = g }
                                    .padding(horizontal = 10.dp, vertical = 5.dp)
                            ) {
                                Text(
                                    text = g,
                                    color = if (selected) YandexColors.OnYellow else YandexColors.TextPrimary,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            if (tabIndex == 1) {
                TextButton(
                    onClick = {
                        val y = yearText.toIntOrNull()?.takeIf { it in 1900..2035 }
                        onSave(artistText.trim(), titleText.trim(), selectedGenre, y)
                    },
                    enabled = artistText.isNotBlank() && titleText.isNotBlank()
                ) {
                    Text("Сохранить", color = YandexColors.Yellow, fontWeight = FontWeight.Bold)
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Закрыть", color = YandexColors.TextPrimary)
            }
        }
    )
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
