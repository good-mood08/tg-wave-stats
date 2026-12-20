package ru.tgwave.stats.ui.components

import android.content.Context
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
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import ru.tgwave.stats.domain.ListeningEvent
import ru.tgwave.stats.domain.LiveNowPlaying
import ru.tgwave.stats.domain.TelegramMetadataCleaner
import ru.tgwave.stats.ui.audio.BeatFrame
import ru.tgwave.stats.ui.theme.YandexColors
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

@Composable
fun YandexWaveHero(
    liveNowPlaying: LiveNowPlaying?,
    lastPlayedEvent: ListeningEvent?,
    fallbackCoverUrl: String?,
    hasNotificationAccess: Boolean,
    hasAudioPermission: Boolean,
    beat: BeatFrame,
    totalPlays: Int,
    onRequestAudioPermission: () -> Unit,
    onOpenArtist: (String) -> Unit,
    onOpenGenre: (String) -> Unit,
    onOpenTrack: (String, String) -> Unit,
    onOpenLiveTrack: () -> Unit = {},
    onOpenLiveLyrics: () -> Unit = {},
    onOpenWrapped: () -> Unit,
    onOpenNotificationSettings: () -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val prefs = remember(context) {
        context.getSharedPreferences("tg_wave_prefs", Context.MODE_PRIVATE)
    }
    var cassetteMode by remember {
        mutableStateOf(prefs.getBoolean("hero_cassette_mode", false))
    }

    val isPlaying = liveNowPlaying?.isPlaying == true
    val coroutineScope = rememberCoroutineScope()

    val shownTitle = liveNowPlaying?.title ?: lastPlayedEvent?.title
    val shownArtist = liveNowPlaying?.artist ?: lastPlayedEvent?.artistsDisplay

    var rawColors by remember(shownTitle, shownArtist) {
        mutableStateOf(YandexColors.Yellow to YandexColors.WaveViolet)
    }
    val primaryGlow by animateColorAsState(
        targetValue = rawColors.first,
        animationSpec = tween(700),
        label = "primaryGlow"
    )
    val secondaryGlow by animateColorAsState(
        targetValue = rawColors.second,
        animationSpec = tween(700),
        label = "secondaryGlow"
    )

    val kickEnergy = if (isPlaying) beat.kick else 0f
    val snareEnergy = if (isPlaying) (beat.snare * 0.7f + beat.mid * 0.3f).coerceIn(0f, 1f) else 0f

    Box(
        modifier = modifier
            .fillMaxWidth()
            .background(YandexColors.Background)
    ) {
        HeroAmbientAuraCanvas(
            primaryGlow = primaryGlow,
            secondaryGlow = secondaryGlow,
            kick = kickEnergy,
            snare = snareEnergy,
            modifier = Modifier.matchParentSize()
        )

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            HeroTopBar(
                beat = beat,
                isPlaying = isPlaying,
                primaryGlow = primaryGlow,
                totalPlays = totalPlays,
                onOpenWrapped = onOpenWrapped,
                onOpenSettings = onOpenSettings
            )

            HeroShowcaseCard(
                liveNowPlaying = liveNowPlaying,
                lastPlayedEvent = lastPlayedEvent,
                fallbackCoverUrl = fallbackCoverUrl,
                hasNotificationAccess = hasNotificationAccess,
                hasAudioPermission = hasAudioPermission,
                cassetteMode = cassetteMode,
                beat = beat,
                primaryGlow = primaryGlow,
                secondaryGlow = secondaryGlow,
                onToggleCassetteMode = { enabled ->
                    cassetteMode = enabled
                    prefs.edit().putBoolean("hero_cassette_mode", enabled).apply()
                },
                onBitmapLoaded = { bmp ->
                    coroutineScope.launch { rawColors = extractVibrantCoverColors(bmp) }
                },
                onRequestAudioPermission = onRequestAudioPermission,
                onOpenArtist = onOpenArtist,
                onOpenGenre = onOpenGenre,
                onOpenTrack = onOpenTrack,
                onOpenLiveTrack = onOpenLiveTrack,
                onOpenLiveLyrics = onOpenLiveLyrics,
                onOpenNotificationSettings = onOpenNotificationSettings
            )
        }
    }
}

@Composable
private fun HeroAmbientAuraCanvas(
    primaryGlow: Color,
    secondaryGlow: Color,
    kick: Float,
    snare: Float,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        if (w <= 0f || h <= 0f) return@Canvas

        val leftCenter = Offset(w * 0.22f, h * 0.36f)
        val leftRadius = w * (0.72f + 0.14f * kick)
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(primaryGlow.copy(alpha = 0.20f + 0.24f * kick), Color.Transparent),
                center = leftCenter,
                radius = leftRadius
            ),
            radius = leftRadius,
            center = leftCenter
        )

        val rightCenter = Offset(w * 0.85f, h * 0.44f)
        val rightRadius = w * (0.64f + 0.10f * snare)
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(secondaryGlow.copy(alpha = 0.14f + 0.16f * snare), Color.Transparent),
                center = rightCenter,
                radius = rightRadius
            ),
            radius = rightRadius,
            center = rightCenter
        )

        drawRect(
            brush = Brush.verticalGradient(
                colorStops = arrayOf(
                    0.0f to Color(0x38000000),
                    0.70f to Color.Transparent,
                    1.0f to YandexColors.Background
                )
            )
        )
    }
}

@Composable
private fun HeroTopBar(
    beat: BeatFrame,
    isPlaying: Boolean,
    primaryGlow: Color,
    totalPlays: Int,
    onOpenWrapped: () -> Unit,
    onOpenSettings: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            BeatEqualizerBars(
                beat = beat,
                isPlaying = isPlaying,
                color = if (isPlaying) primaryGlow else YandexColors.Yellow
            )
            Text(
                text = "ТГ Волна",
                color = Color.White,
                fontSize = 17.sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = (-0.3).sp
            )
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (totalPlays > 0) {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(Color.Black.copy(alpha = 0.44f))
                        .clickable(onClick = onOpenWrapped)
                        .padding(horizontal = 12.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Icon(
                        imageVector = AppIcons.Play,
                        contentDescription = null,
                        tint = YandexColors.Yellow,
                        modifier = Modifier.size(12.dp)
                    )
                    Text(
                        text = "Итоги",
                        color = Color.White,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.44f))
                    .clickable(onClick = onOpenSettings),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = AppIcons.Settings,
                    contentDescription = "Настройки",
                    tint = Color.White,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@Composable
private fun HeroShowcaseCard(
    liveNowPlaying: LiveNowPlaying?,
    lastPlayedEvent: ListeningEvent?,
    fallbackCoverUrl: String?,
    hasNotificationAccess: Boolean,
    hasAudioPermission: Boolean,
    cassetteMode: Boolean,
    beat: BeatFrame,
    primaryGlow: Color,
    secondaryGlow: Color,
    onToggleCassetteMode: (Boolean) -> Unit,
    onBitmapLoaded: (ImageBitmap) -> Unit,
    onRequestAudioPermission: () -> Unit,
    onOpenArtist: (String) -> Unit,
    onOpenGenre: (String) -> Unit,
    onOpenTrack: (String, String) -> Unit,
    onOpenLiveTrack: () -> Unit,
    onOpenLiveLyrics: () -> Unit,
    onOpenNotificationSettings: () -> Unit
) {
    val isPlaying = liveNowPlaying?.isPlaying == true
    val shownTitle = liveNowPlaying?.title ?: lastPlayedEvent?.title
    val shownArtist = liveNowPlaying?.artist ?: lastPlayedEvent?.artistsDisplay
    val shownGenre = liveNowPlaying?.genre ?: lastPlayedEvent?.genre
    val shownYear = liveNowPlaying?.releaseYear ?: lastPlayedEvent?.releaseYear
    val shownBpm = liveNowPlaying?.bpm ?: lastPlayedEvent?.bpm
    val shownCoverUrl = when {
        liveNowPlaying != null -> liveNowPlaying.coverUrl ?: fallbackCoverUrl ?: liveNowPlaying.artistImageUrl
        else -> lastPlayedEvent?.coverUrl ?: lastPlayedEvent?.artistImageUrl
    }
    val shownDirectBitmap = if (shownCoverUrl.isNullOrBlank()) liveNowPlaying?.coverBitmap else null

    val lastTimeStr = remember(lastPlayedEvent?.playedAtEpochMs) {
        lastPlayedEvent?.let {
            Instant.ofEpochMilli(it.playedAtEpochMs)
                .atZone(ZoneId.systemDefault())
                .format(DateTimeFormatter.ofPattern("HH:mm"))
        }
    }

    val cardShape = RoundedCornerShape(26.dp)
    val baseModifier = Modifier
        .fillMaxWidth()
        .clip(cardShape)
        .background(Color(0xFF14141A).copy(alpha = 0.84f))
        .border(
            width = 1.dp,
            color = primaryGlow.copy(alpha = if (isPlaying) 0.14f + beat.kick * 0.28f else 0.14f),
            shape = cardShape
        )
    val clickMod = if (shownTitle != null && shownArtist != null) {
        baseModifier.clickable {
            if (liveNowPlaying != null) onOpenLiveTrack() else onOpenTrack(shownArtist, shownTitle)
        }
    } else {
        baseModifier
    }

    Column(
        modifier = clickMod.padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (shownTitle != null && shownArtist != null) {
            HeroCardHeaderRow(
                liveNowPlaying = liveNowPlaying,
                lastTimeStr = lastTimeStr,
                isPlaying = isPlaying,
                hasAudioPermission = hasAudioPermission,
                isLiveAudioFft = beat.isLiveAudioFft,
                effectiveBpm = beat.effectiveBpm,
                kick = beat.kick,
                primaryGlow = primaryGlow,
                cassetteMode = cassetteMode,
                onRequestAudioPermission = onRequestAudioPermission,
                onToggleCassetteMode = onToggleCassetteMode
            )

            val progress = when {
                liveNowPlaying != null && liveNowPlaying.durationMs > 0L ->
                    (liveNowPlaying.positionMs.toFloat() / liveNowPlaying.durationMs.toFloat()).coerceIn(0f, 1f)
                lastPlayedEvent != null && lastPlayedEvent.durationMs > 0L ->
                    (lastPlayedEvent.listenedMs.toFloat() / lastPlayedEvent.durationMs.toFloat()).coerceIn(0f, 1f)
                else -> 0.42f
            }
            val posLabel = when {
                liveNowPlaying != null -> formatTrackTime(liveNowPlaying.positionMs)
                lastPlayedEvent != null -> formatTrackTime(lastPlayedEvent.listenedMs)
                else -> "0:00"
            }
            val durLabel = when {
                liveNowPlaying != null && liveNowPlaying.durationMs > 0L -> formatTrackTime(liveNowPlaying.durationMs)
                lastPlayedEvent != null && lastPlayedEvent.durationMs > 0L -> formatTrackTime(lastPlayedEvent.durationMs)
                else -> "—:—"
            }

            if (cassetteMode) {
                val metaSub = buildString {
                    if (!shownGenre.isNullOrBlank()) append(shownGenre)
                    if (shownYear != null) {
                        if (isNotEmpty()) append(" · ")
                        append(shownYear)
                    }
                }
                CassetteDeckView(
                    title = shownTitle,
                    artist = shownArtist,
                    metaSubtitle = metaSub.takeIf { it.isNotBlank() },
                    coverUrl = shownCoverUrl,
                    directBitmap = shownDirectBitmap,
                    accentColor = primaryGlow,
                    secondaryColor = secondaryGlow,
                    isPlaying = isPlaying,
                    progress = progress,
                    positionLabel = posLabel,
                    durationLabel = durLabel,
                    beat = beat,
                    compact = true,
                    onBitmapLoaded = onBitmapLoaded
                )
            } else {
                HeroCoverRow(
                    title = shownTitle,
                    artist = shownArtist,
                    genre = shownGenre,
                    year = shownYear,
                    bpm = shownBpm,
                    coverUrl = shownCoverUrl,
                    directBitmap = shownDirectBitmap,
                    isPlaying = isPlaying,
                    kick = beat.kick,
                    primaryGlow = primaryGlow,
                    onBitmapLoaded = onBitmapLoaded,
                    onOpenArtist = onOpenArtist,
                    onOpenGenre = onOpenGenre
                )

                if (liveNowPlaying != null) {
                    HeroSpectrumAndProgress(
                        isPlaying = isPlaying,
                        beat = beat,
                        progress = progress,
                        posLabel = posLabel,
                        durLabel = durLabel,
                        accumulatedMs = liveNowPlaying.accumulatedMs,
                        primaryGlow = primaryGlow,
                        secondaryGlow = secondaryGlow
                    )
                }
            }

            HeroCardFooter(
                cassetteMode = cassetteMode,
                liveNowPlaying = liveNowPlaying,
                lastPlayedEvent = lastPlayedEvent,
                shownArtist = shownArtist,
                primaryGlow = primaryGlow,
                onOpenArtist = onOpenArtist,
                onOpenLiveLyrics = onOpenLiveLyrics
            )
        } else {
            HeroEmptyPlaceholder()
        }

        if (!hasNotificationAccess) {
            Button(
                onClick = onOpenNotificationSettings,
                colors = ButtonDefaults.buttonColors(
                    containerColor = YandexColors.Yellow,
                    contentColor = YandexColors.OnYellow
                ),
                contentPadding = PaddingValues(horizontal = 18.dp, vertical = 9.dp),
                shape = RoundedCornerShape(50),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "Подключить Telegram",
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp
                )
            }
        }
    }
}

@Composable
private fun HeroCardHeaderRow(
    liveNowPlaying: LiveNowPlaying?,
    lastTimeStr: String?,
    isPlaying: Boolean,
    hasAudioPermission: Boolean,
    isLiveAudioFft: Boolean,
    effectiveBpm: Int,
    kick: Float,
    primaryGlow: Color,
    cassetteMode: Boolean,
    onRequestAudioPermission: () -> Unit,
    onToggleCassetteMode: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.weight(1f)
        ) {
            val badgeText = when {
                liveNowPlaying != null && liveNowPlaying.isPlaying -> "● В ЭФИРЕ"
                liveNowPlaying != null -> "❚❚ ПАУЗА"
                lastTimeStr != null -> "↺ $lastTimeStr"
                else -> "↺ ПОСЛЕДНИЙ"
            }
            val badgeColor = when {
                liveNowPlaying != null && liveNowPlaying.isPlaying -> primaryGlow
                liveNowPlaying != null -> YandexColors.Yellow
                else -> YandexColors.TextSecondary
            }
            Text(
                text = badgeText,
                color = badgeColor,
                fontSize = 10.sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = 0.9.sp,
                maxLines = 1
            )

            if (isPlaying && !hasAudioPermission) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(YandexColors.YellowSoft)
                        .clickable(onClick = onRequestAudioPermission)
                        .padding(horizontal = 8.dp, vertical = 3.dp)
                ) {
                    Text(
                        text = "⚡ Бит-синк",
                        color = YandexColors.Yellow,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1
                    )
                }
            } else if (isPlaying && isLiveAudioFft) {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(YandexColors.WaveEmerald.copy(alpha = 0.16f))
                        .padding(horizontal = 7.dp, vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(5.dp)
                            .graphicsLayer {
                                val s = 0.85f + kick * 0.50f
                                scaleX = s
                                scaleY = s
                                alpha = (0.50f + kick * 0.50f).coerceIn(0f, 1f)
                            }
                            .clip(CircleShape)
                            .background(YandexColors.WaveEmerald)
                    )
                    Text(
                        text = "LIVE · $effectiveBpm BPM",
                        color = YandexColors.WaveEmerald,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 1
                    )
                }
            }
        }

        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(50))
                .background(Color.White.copy(alpha = 0.08f))
                .padding(2.dp),
            horizontalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            HeroModeChip(
                label = "Обложка",
                selected = !cassetteMode,
                onClick = { onToggleCassetteMode(false) }
            )
            HeroModeChip(
                label = "Кассета",
                selected = cassetteMode,
                onClick = { onToggleCassetteMode(true) }
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HeroCoverRow(
    title: String,
    artist: String,
    genre: String?,
    year: Int?,
    bpm: Int?,
    coverUrl: String?,
    directBitmap: android.graphics.Bitmap?,
    isPlaying: Boolean,
    kick: Float,
    primaryGlow: Color,
    onBitmapLoaded: (ImageBitmap) -> Unit,
    onOpenArtist: (String) -> Unit,
    onOpenGenre: (String) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Box(
            modifier = Modifier.size(106.dp),
            contentAlignment = Alignment.Center
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val r = (size.minDimension / 2f) * (0.98f + kick * 0.22f)
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            primaryGlow.copy(alpha = if (isPlaying) 0.18f + 0.36f * kick else 0.14f),
                            Color.Transparent
                        ),
                        center = center,
                        radius = r
                    ),
                    radius = r
                )
            }

            ArtworkImage(
                imageUrl = coverUrl,
                directBitmap = directBitmap,
                fallbackTitle = artist,
                cornerRadius = 18.dp,
                onBitmapLoaded = onBitmapLoaded,
                expandable = true,
                expandTitle = title,
                expandSubtitle = artist,
                modifier = Modifier
                    .size(96.dp)
                    .graphicsLayer {
                        val s = 1f + if (isPlaying) kick * 0.045f else 0f
                        scaleX = s
                        scaleY = s
                    }
            )
        }

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Text(
                text = title,
                color = Color.White,
                fontSize = 19.sp,
                lineHeight = 22.sp,
                fontWeight = FontWeight.ExtraBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )

            Text(
                text = "$artist ›",
                color = Color.White.copy(alpha = 0.88f),
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable {
                        onOpenArtist(TelegramMetadataCleaner.extractPrimaryArtist(artist))
                    }
                    .padding(vertical = 2.dp)
            )

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                if (!genre.isNullOrBlank()) {
                    Text(
                        text = "$genre ›",
                        color = primaryGlow,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(primaryGlow.copy(alpha = 0.14f))
                            .clickable { onOpenGenre(genre) }
                            .padding(horizontal = 8.dp, vertical = 2.dp)
                    )
                }
                if (year != null || bpm != null) {
                    val yrBpm = buildString {
                        if (year != null) append("$year")
                        if (bpm != null) {
                            if (isNotEmpty()) append(" · ")
                            append("$bpm BPM")
                        }
                    }
                    Text(
                        text = yrBpm,
                        color = YandexColors.TextSecondary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(Color.White.copy(alpha = 0.06f))
                            .padding(horizontal = 8.dp, vertical = 2.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun HeroSpectrumAndProgress(
    isPlaying: Boolean,
    beat: BeatFrame,
    progress: Float,
    posLabel: String,
    durLabel: String,
    accumulatedMs: Long,
    primaryGlow: Color,
    secondaryGlow: Color
) {
    val activeBrush = remember(primaryGlow, secondaryGlow) {
        Brush.verticalGradient(listOf(primaryGlow, secondaryGlow))
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        HeroSpectrumCanvas(
            isPlaying = isPlaying,
            beat = beat,
            activeBrush = activeBrush,
            primaryGlow = primaryGlow
        )

        CrispProgressBar(
            progress = progress,
            brush = Brush.horizontalGradient(listOf(primaryGlow, secondaryGlow)),
            trackColor = Color.White.copy(alpha = 0.12f),
            height = 5.dp
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = posLabel,
                color = YandexColors.TextSecondary,
                fontSize = 11.sp,
                style = LocalTextStyle.current.copy(fontFeatureSettings = "tnum")
            )
            Text(
                text = "в зачёте ${formatTrackTime(accumulatedMs)}",
                color = primaryGlow,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                style = LocalTextStyle.current.copy(fontFeatureSettings = "tnum")
            )
            Text(
                text = durLabel,
                color = YandexColors.TextSecondary,
                fontSize = 11.sp,
                style = LocalTextStyle.current.copy(fontFeatureSettings = "tnum")
            )
        }
    }
}

@Composable
private fun HeroSpectrumCanvas(
    isPlaying: Boolean,
    beat: BeatFrame,
    activeBrush: Brush,
    primaryGlow: Color
) {
    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(26.dp)
    ) {
        val w = size.width
        val h = size.height
        if (w <= 0f || h <= 0f) return@Canvas

        val count = 12
        val gap = 4.dp.toPx()
        val barW = ((w - gap * (count - 1)) / count.toFloat()).coerceAtLeast(3f)
        val radius = CornerRadius(2.dp.toPx(), 2.dp.toPx())
        val minBarH = 2.dp.toPx()
        val capH = 2.2.dp.toPx()
        val idleColor = Color.White.copy(alpha = 0.14f)

        for (i in 0 until count) {
            val x = i * (barW + gap)
            if (!isPlaying) {
                drawRoundRect(
                    color = idleColor,
                    topLeft = Offset(x, h - minBarH),
                    size = Size(barW, minBarH),
                    cornerRadius = radius
                )
            } else {
                val level = beat.bands.getOrElse(i) { 0f }.coerceIn(0f, 1f)
                val barH = maxOf(minBarH, (h - capH - 1.dp.toPx()) * level)
                drawRoundRect(
                    brush = activeBrush,
                    topLeft = Offset(x, h - barH),
                    size = Size(barW, barH),
                    cornerRadius = radius
                )

                val peak = beat.peaks.getOrElse(i) { level }.coerceIn(level, 1f)
                if (peak > 0.06f) {
                    val peakY = (h - peak * (h - capH)).coerceIn(0f, h - capH)
                    val capColor = if (peak > 0.72f) Color.White.copy(alpha = 0.90f) else primaryGlow.copy(alpha = 0.85f)
                    drawRoundRect(
                        color = capColor,
                        topLeft = Offset(x, peakY),
                        size = Size(barW, capH),
                        cornerRadius = radius
                    )
                }
            }
        }
    }
}

@Composable
private fun HeroCardFooter(
    cassetteMode: Boolean,
    liveNowPlaying: LiveNowPlaying?,
    lastPlayedEvent: ListeningEvent?,
    shownArtist: String,
    primaryGlow: Color,
    onOpenArtist: (String) -> Unit,
    onOpenLiveLyrics: () -> Unit
) {
    if (cassetteMode) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "$shownArtist ›",
                color = Color.White.copy(alpha = 0.85f),
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(6.dp))
                    .clickable {
                        onOpenArtist(TelegramMetadataCleaner.extractPrimaryArtist(shownArtist))
                    }
                    .padding(vertical = 2.dp)
            )
            if (liveNowPlaying != null) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(Color.White.copy(alpha = 0.14f))
                        .clickable { onOpenLiveLyrics() }
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = "Текст",
                        color = Color.White,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
            }
            Text(
                text = "Подробнее ›",
                color = primaryGlow,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold
            )
        }
    } else if (liveNowPlaying != null) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(Color.White.copy(alpha = 0.12f))
                    .clickable { onOpenLiveLyrics() }
                    .padding(horizontal = 12.dp, vertical = 5.dp)
            ) {
                Text(
                    text = "Текст песни",
                    color = Color.White,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold
                )
            }
            Text(
                text = "Открыть эфир ›",
                color = primaryGlow,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold
            )
        }
    } else if (lastPlayedEvent != null) {
        val sec = (lastPlayedEvent.listenedMs / 1000L).coerceAtLeast(1L)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Засчитано $sec сек в статистике",
                color = YandexColors.TextSecondary,
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Text(
                text = "Карточка трека ›",
                color = primaryGlow,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@Composable
private fun HeroEmptyPlaceholder() {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = "● ЭФИР TELEGRAM",
            color = YandexColors.Yellow,
            fontSize = 11.sp,
            fontWeight = FontWeight.ExtraBold,
            letterSpacing = 1.2.sp
        )
        Text(
            text = "Ждём первый трек из Telegram",
            color = Color.White,
            fontSize = 20.sp,
            fontWeight = FontWeight.ExtraBold
        )
        Text(
            text = "Включи музыку в Telegram — обложка и кассета оживут прямо под бит трека.",
            color = YandexColors.TextSecondary,
            fontSize = 13.sp
        )
    }
}

@Composable
private fun HeroModeChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(if (selected) Color.White else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 9.dp, vertical = 4.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            color = if (selected) Color.Black else YandexColors.TextSecondary,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold
        )
    }
}
