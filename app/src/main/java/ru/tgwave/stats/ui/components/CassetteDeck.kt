package ru.tgwave.stats.ui.components

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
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
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ru.tgwave.stats.ui.audio.BeatFrame
import ru.tgwave.stats.ui.theme.YandexColors
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun CassetteDeckView(
    title: String,
    artist: String,
    metaSubtitle: String? = null,
    coverUrl: String?,
    directBitmap: Bitmap? = null,
    accentColor: Color = YandexColors.Yellow,
    secondaryColor: Color = YandexColors.WavePink,
    isPlaying: Boolean,
    progress: Float,
    positionLabel: String,
    durationLabel: String,
    beat: BeatFrame,
    compact: Boolean = false,
    onBitmapLoaded: ((ImageBitmap) -> Unit)? = null,
    onClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    var leftAngleDeg by remember { mutableFloatStateOf(0f) }
    var rightAngleDeg by remember { mutableFloatStateOf(0f) }
    val latestProgress by rememberUpdatedState(progress)

    val lifecycleOwner = LocalLifecycleOwner.current
    var isStarted by remember(lifecycleOwner) {
        mutableStateOf(lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED))
    }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START, Lifecycle.Event.ON_RESUME -> isStarted = true
                Lifecycle.Event.ON_STOP, Lifecycle.Event.ON_DESTROY -> isStarted = false
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(isPlaying, isStarted) {
        if (!isPlaying || !isStarted) return@LaunchedEffect
        var lastNs = withFrameNanos { it }
        while (true) {
            withFrameNanos { now ->
                val elapsedNs = now - lastNs
                if (elapsedNs >= 33_000_000L) {
                    val dt = (elapsedNs / 1_000_000_000f).coerceIn(0f, 0.12f)
                    val p = latestProgress.coerceIn(0f, 1f)
                    val leftSpeed = 58f + p * 44f
                    val rightSpeed = 102f - p * 44f
                    leftAngleDeg = (leftAngleDeg + dt * leftSpeed) % 360f
                    rightAngleDeg = (rightAngleDeg + dt * rightSpeed) % 360f
                    lastNs = now
                }
            }
        }
    }

    val clampedProgress = progress.coerceIn(0f, 1f)
    val shellBorderAlpha = if (isPlaying) 0.16f + beat.kick * 0.28f else 0.14f

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(
                Brush.verticalGradient(
                    listOf(Color(0xFF21222A), Color(0xFF15161C), Color(0xFF101116))
                )
            )
            .border(1.dp, accentColor.copy(alpha = shellBorderAlpha), RoundedCornerShape(20.dp))
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 12.dp, vertical = 11.dp),
        verticalArrangement = Arrangement.spacedBy(if (compact) 8.dp else 10.dp)
    ) {
        // Upper screw corners + Printed cassette sticker with blurred cover & crisp mini art
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(Color(0xFF0E0E12))
                .border(0.7.dp, Color.White.copy(alpha = 0.10f), RoundedCornerShape(14.dp))
        ) {
            ArtworkImage(
                imageUrl = coverUrl,
                directBitmap = directBitmap,
                fallbackTitle = artist,
                cornerRadius = 0.dp,
                onBitmapLoaded = onBitmapLoaded,
                modifier = Modifier
                    .matchParentSize()
                    .blur(18.dp)
                    .alpha(0.36f)
            )
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .background(
                        Brush.horizontalGradient(
                            listOf(Color(0xD60C0C10), Color(0x9E0E0E14))
                        )
                    )
            )

            Column(modifier = Modifier.fillMaxWidth()) {
                // Signature hi-fi top stripe on cassette label
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(3.5.dp)
                        .background(Brush.horizontalGradient(listOf(accentColor, secondaryColor)))
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    ArtworkImage(
                        imageUrl = coverUrl,
                        directBitmap = directBitmap,
                        fallbackTitle = artist,
                        cornerRadius = 8.dp,
                        expandable = true,
                        expandTitle = title,
                        expandSubtitle = artist,
                        modifier = Modifier.size(if (compact) 42.dp else 48.dp)
                    )
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "SIDE A · TG-90",
                                color = Color.White.copy(alpha = 0.62f),
                                fontSize = 9.sp,
                                fontWeight = FontWeight.ExtraBold,
                                letterSpacing = 1.1.sp
                            )
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .background(accentColor.copy(alpha = 0.22f))
                                    .padding(horizontal = 7.dp, vertical = 2.dp)
                            ) {
                                Text(
                                    text = if (beat.isLiveAudioFft) "LIVE FFT" else "${beat.effectiveBpm} BPM",
                                    color = accentColor,
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.ExtraBold
                                )
                            }
                        }
                        Text(
                            text = title,
                            color = Color.White,
                            fontSize = if (compact) 14.sp else 15.sp,
                            fontWeight = FontWeight.ExtraBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        val artistMeta = if (!metaSubtitle.isNullOrBlank()) {
                            "$artist · $metaSubtitle"
                        } else {
                            artist
                        }
                        Text(
                            text = artistMeta,
                            color = Color.White.copy(alpha = 0.78f),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }

        // Smoked-glass tape transport window with spinning 6-tooth hubs & dynamic magnetic tape packs
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(if (compact) 68.dp else 80.dp)
                .clip(RoundedCornerShape(50))
                .background(Color(0xFF08080B))
                .border(1.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(50))
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val w = size.width
                val h = size.height
                if (w <= 0f || h <= 0f) return@Canvas

                val cy = h * 0.5f
                val leftCenter = Offset(w * 0.24f, cy)
                val rightCenter = Offset(w * 0.76f, cy)

                val hubRadius = h * 0.23f
                val minTapeR = hubRadius * 1.18f
                val maxTapeR = h * 0.45f

                // Left reel empties as progress advances; right reel fills
                val leftTapeR = maxTapeR - (maxTapeR - minTapeR) * clampedProgress
                val rightTapeR = minTapeR + (maxTapeR - minTapeR) * clampedProgress

                drawTapePack(leftCenter, leftTapeR)
                drawTapePack(rightCenter, rightTapeR)

                // Connecting magnetic tape line + center calibration scale
                val bridgeStartX = w * 0.38f
                val bridgeEndX = w * 0.62f
                drawRoundRect(
                    color = Color(0xFF131319),
                    topLeft = Offset(bridgeStartX, h * 0.22f),
                    size = Size(bridgeEndX - bridgeStartX, h * 0.56f),
                    cornerRadius = CornerRadius(6.dp.toPx(), 6.dp.toPx())
                )
                val tapeAlpha = if (isPlaying) (0.24f + beat.kick * 0.38f + beat.snare * 0.18f).coerceIn(0f, 1f) else 0.18f
                drawLine(
                    color = accentColor.copy(alpha = tapeAlpha),
                    start = Offset(leftCenter.x, h * 0.76f),
                    end = Offset(rightCenter.x, h * 0.76f),
                    strokeWidth = 1.8.dp.toPx()
                )
                for (tick in 0..4) {
                    val tx = bridgeStartX + ((bridgeEndX - bridgeStartX) * (tick / 4f))
                    val tickH = if (tick == 2) h * 0.28f else h * 0.16f
                    drawLine(
                        color = Color.White.copy(alpha = if (tick == 2) 0.45f else 0.22f),
                        start = Offset(tx, cy - tickH * 0.5f),
                        end = Offset(tx, cy + tickH * 0.5f),
                        strokeWidth = 1.2.dp.toPx()
                    )
                }

                if (isPlaying && beat.kick > 0.04f) {
                    val haloR = hubRadius * (1.24f + beat.kick * 0.30f)
                    val haloAlpha = (beat.kick * 0.28f).coerceIn(0f, 0.36f)
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(accentColor.copy(alpha = haloAlpha), Color.Transparent),
                            center = leftCenter,
                            radius = haloR
                        ),
                        radius = haloR,
                        center = leftCenter
                    )
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(secondaryColor.copy(alpha = haloAlpha), Color.Transparent),
                            center = rightCenter,
                            radius = haloR
                        ),
                        radius = haloR,
                        center = rightCenter
                    )
                }

                // Dual mechanical spoked reels rotating proportionally to tape spool load
                drawMechanicalReel(leftCenter, hubRadius, leftAngleDeg, accentColor)
                drawMechanicalReel(rightCenter, hubRadius, rightAngleDeg, accentColor)
            }
        }

        // Lower head bridge + 16-band LED VU meter + digital tape counter
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(Color(0xFF0A0A0E))
                .padding(horizontal = 10.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Segmented Stereo LED VU meter driven by BeatFrame bands & peak caps
            Canvas(
                modifier = Modifier
                    .weight(1f)
                    .height(18.dp)
            ) {
                val cols = 16
                val rows = 6
                val colGap = 3.dp.toPx()
                val rowGap = 1.6.dp.toPx()
                val segW = ((size.width - colGap * (cols - 1)) / cols.toFloat()).coerceAtLeast(2f)
                val segH = ((size.height - rowGap * (rows - 1)) / rows.toFloat()).coerceAtLeast(1.5f)
                val segRadius = CornerRadius(1.dp.toPx(), 1.dp.toPx())
                val unlitColor = Color.White.copy(alpha = 0.07f)

                for (c in 0 until cols) {
                    val pos = (c / (cols - 1).toFloat()) * 11f
                    val i0 = pos.toInt().coerceIn(0, 11)
                    val i1 = (i0 + 1).coerceAtMost(11)
                    val frac = pos - i0
                    val b0 = beat.bands.getOrElse(i0) { 0f }
                    val b1 = beat.bands.getOrElse(i1) { 0f }
                    val level = (b0 + (b1 - b0) * frac).coerceIn(0f, 1f)

                    val p0 = beat.peaks.getOrElse(i0) { level }
                    val p1 = beat.peaks.getOrElse(i1) { level }
                    val peakLevel = (p0 + (p1 - p0) * frac).coerceIn(level, 1f)

                    val litCount = if (isPlaying && level > 0.04f) {
                        (level * rows.toFloat() + 0.35f).toInt().coerceIn(1, rows)
                    } else {
                        0
                    }
                    val peakSeg = if (isPlaying && peakLevel > 0.06f) {
                        (peakLevel * (rows - 0.01f)).toInt().coerceIn(0, rows - 1)
                    } else {
                        -1
                    }

                    val x = c * (segW + colGap)
                    for (seg in 0 until rows) {
                        val y = size.height - (seg + 1) * segH - seg * rowGap
                        val segColor = when {
                            seg == rows - 1 -> YandexColors.WavePink
                            seg == rows - 2 -> YandexColors.Yellow
                            else -> accentColor
                        }
                        val fillColor = when {
                            seg < litCount -> segColor
                            seg == peakSeg -> segColor.copy(alpha = 0.92f)
                            else -> unlitColor
                        }
                        drawRoundRect(
                            color = fillColor,
                            topLeft = Offset(x, y),
                            size = Size(segW, segH),
                            cornerRadius = segRadius
                        )
                    }
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(if (isPlaying) YandexColors.WaveEmerald else YandexColors.Yellow.copy(alpha = 0.7f))
                )
                Text(
                    text = "$positionLabel / $durationLabel",
                    color = YandexColors.TextSecondary,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    style = LocalTextStyle.current.copy(fontFeatureSettings = "tnum")
                )
            }
        }
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawTapePack(
    center: Offset,
    outerRadius: Float
) {
    drawCircle(
        color = Color(0xFF28201E),
        radius = outerRadius,
        center = center
    )
    drawCircle(
        color = Color.White.copy(alpha = 0.06f),
        radius = outerRadius * 0.84f,
        center = center,
        style = Stroke(width = 1.dp.toPx())
    )
    drawCircle(
        color = Color.White.copy(alpha = 0.04f),
        radius = outerRadius * 0.68f,
        center = center,
        style = Stroke(width = 0.8.dp.toPx())
    )
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawMechanicalReel(
    center: Offset,
    hubRadius: Float,
    angleDeg: Float,
    accentColor: Color
) {
    drawCircle(
        color = Color(0xFFDDE0EA),
        radius = hubRadius,
        center = center
    )
    drawCircle(
        color = Color(0xFF0A0A0D),
        radius = hubRadius * 0.74f,
        center = center
    )
    // 6 drive teeth around inner spindle
    val toothInner = hubRadius * 0.34f
    val toothOuter = hubRadius * 0.72f
    for (t in 0 until 6) {
        val rad = (angleDeg + t * 60f) * (PI / 180.0)
        val dx = cos(rad).toFloat()
        val dy = sin(rad).toFloat()
        drawLine(
            color = if (t % 2 == 0) accentColor else Color.White.copy(alpha = 0.85f),
            start = Offset(center.x + dx * toothInner, center.y + dy * toothInner),
            end = Offset(center.x + dx * toothOuter, center.y + dy * toothOuter),
            strokeWidth = 2.dp.toPx()
        )
    }
    drawCircle(
        color = Color(0xFF23242C),
        radius = hubRadius * 0.34f,
        center = center
    )
}
