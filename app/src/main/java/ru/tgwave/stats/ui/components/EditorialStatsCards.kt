package ru.tgwave.stats.ui.components

import android.os.SystemClock
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.withFrameNanos
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import ru.tgwave.stats.R
import ru.tgwave.stats.domain.ArtistStat
import ru.tgwave.stats.domain.DecadeStat
import ru.tgwave.stats.domain.PeriodReport
import ru.tgwave.stats.domain.ReleaseYearStat
import ru.tgwave.stats.domain.TrackStat
import ru.tgwave.stats.ui.theme.YandexColors

private fun DrawScope.drawFlowingWaveRibbons(color: Color, secondaryColor: Color = color) {
    val w = size.width
    val h = size.height
    for (i in 0..2) {
        val yOff = h * (0.26f + i * 0.24f)
        val amp = (20f + i * 9f).dp.toPx()
        val p = Path().apply {
            moveTo(-w * 0.05f, yOff + i * 8f)
            cubicTo(
                w * 0.26f, yOff - amp,
                w * 0.62f, yOff + amp * 1.05f,
                w * 1.05f, yOff - amp * 0.45f
            )
        }
        drawPath(
            path = p,
            brush = Brush.horizontalGradient(
                colors = listOf(
                    color.copy(alpha = 0.22f - i * 0.05f),
                    secondaryColor.copy(alpha = 0.14f - i * 0.03f),
                    Color.Transparent
                )
            ),
            style = Stroke(width = (1.6f - i * 0.35f).dp.toPx(), cap = StrokeCap.Round)
        )
    }
    // Subtle studio frequency star/tick constellation in upper-right corner (no vinyl repetition)
    val baseX = w * 0.80f
    val baseY = h * 0.14f
    for (idx in 0 until 6) {
        val px = baseX + idx * 10.dp.toPx()
        val py = baseY + (if (idx % 2 == 0) 0f else 5.dp.toPx())
        val hLen = (4f + (idx % 3) * 4f).dp.toPx()
        drawLine(
            color = (if (idx % 2 == 0) color else secondaryColor).copy(alpha = 0.22f),
            start = Offset(px, py - hLen / 2f),
            end = Offset(px, py + hLen / 2f),
            strokeWidth = 1.4.dp.toPx(),
            cap = StrokeCap.Round
        )
    }
}

fun DrawScope.drawRadialEqualizerCrown(
    center: Offset,
    innerRadius: Float,
    maxBarLength: Float,
    spokeCount: Int,
    rotationDeg: Float,
    primaryColor: Color,
    secondaryColor: Color
) {
    val rotRad = (rotationDeg * PI / 180.0).toFloat()
    for (i in 0 until spokeCount) {
        val angle = rotRad + (i.toFloat() / spokeCount.toFloat()) * (2.0 * PI).toFloat()
        val wave = (0.35f + 0.65f * kotlin.math.abs(sin(i * 0.85f + rotRad * 2f))).coerceIn(0.25f, 1f)
        val len = maxBarLength * wave
        val start = Offset(center.x + cos(angle) * innerRadius, center.y + sin(angle) * innerRadius)
        val end = Offset(center.x + cos(angle) * (innerRadius + len), center.y + sin(angle) * (innerRadius + len))
        val col = if (i % 3 == 0) primaryColor else secondaryColor.copy(alpha = 0.72f)
        drawLine(
            color = col,
            start = start,
            end = end,
            strokeWidth = 1.9.dp.toPx(),
            cap = StrokeCap.Round
        )
    }
}

/**
 * Seamless zero-recomposition frame-delta clock in seconds.
 * - Never resets on loop wrap (wraps only at 10 hours).
 * - Holds its exact position when paused (active == false) with zero CPU cost.
 * - When seedFromWallClock == true, keeps phase continuous even across LazyColumn recycling.
 */
@Composable
fun rememberContinuousTimeSec(
    active: Boolean = true,
    seedFromWallClock: Boolean = false,
    targetFps: Int = 24
): State<Float> {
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

    val state = remember {
        mutableFloatStateOf(
            if (seedFromWallClock) (SystemClock.elapsedRealtime() % 3_600_000L) / 1000f else 0f
        )
    }
    val stepMs = (1000L / targetFps.coerceIn(1, 30)).coerceAtLeast(33L)
    LaunchedEffect(active, isStarted, stepMs) {
        if (!active || !isStarted) return@LaunchedEffect
        var lastMs = SystemClock.elapsedRealtime()
        while (true) {
            val now = SystemClock.elapsedRealtime()
            val sleepMs = (stepMs - (now % stepMs)).coerceAtLeast(16L)
            kotlinx.coroutines.delay(sleepMs)
            val after = SystemClock.elapsedRealtime()
            val dt = ((after - lastMs) / 1000f).coerceIn(0f, 0.2f)
            lastMs = after
            val next = state.floatValue + dt
            state.floatValue = if (next >= 36_000f) next - 36_000f else next
        }
    }
    return state
}

@Composable
fun rememberVinylSpinState(
    spinning: Boolean,
    durationMs: Int = 9500,
    targetFps: Int = 24
): State<Float> {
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

    val angle = remember { mutableFloatStateOf(0f) }
    val degPerSec = 360_000f / durationMs.coerceAtLeast(100)
    val stepMs = (1000L / targetFps.coerceIn(1, 30)).coerceAtLeast(33L)
    LaunchedEffect(spinning, isStarted, degPerSec, stepMs) {
        if (!spinning || !isStarted) return@LaunchedEffect
        var lastMs = SystemClock.elapsedRealtime()
        while (true) {
            val now = SystemClock.elapsedRealtime()
            val sleepMs = (stepMs - (now % stepMs)).coerceAtLeast(16L)
            kotlinx.coroutines.delay(sleepMs)
            val after = SystemClock.elapsedRealtime()
            val dt = ((after - lastMs) / 1000f).coerceIn(0f, 0.2f)
            lastMs = after
            angle.floatValue = (angle.floatValue + dt * degPerSec) % 360f
        }
    }
    return angle
}

fun DrawScope.drawGroovedVinylDisc(
    center: Offset,
    radius: Float,
    labelColor: Color,
    rotationDeg: Float = 0f
) {
    // Base dark vinyl body
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(Color(0xFF23232E), Color(0xFF0A0A0E), Color(0xFF191922)),
            center = center,
            radius = radius
        ),
        radius = radius,
        center = center
    )
    // Twin rotating specular sheen wedges so spinning is unmistakably visible
    val sheenTopLeft = Offset(center.x - radius * 0.84f, center.y - radius * 0.84f)
    val sheenSize = Size(radius * 1.68f, radius * 1.68f)
    drawArc(
        color = Color.White.copy(alpha = 0.14f),
        startAngle = -55f + rotationDeg,
        sweepAngle = 48f,
        useCenter = false,
        topLeft = sheenTopLeft,
        size = sheenSize,
        style = Stroke(width = radius * 0.18f, cap = StrokeCap.Round)
    )
    drawArc(
        color = Color.White.copy(alpha = 0.08f),
        startAngle = 125f + rotationDeg,
        sweepAngle = 48f,
        useCenter = false,
        topLeft = sheenTopLeft,
        size = sheenSize,
        style = Stroke(width = radius * 0.15f, cap = StrokeCap.Round)
    )
    // Concentric micro-grooves
    for (i in 1..4) {
        val gr = radius * (0.46f + i * 0.115f)
        drawCircle(
            color = Color.White.copy(alpha = if (i % 2 == 0) 0.12f else 0.05f),
            radius = gr,
            center = center,
            style = Stroke(width = 0.75.dp.toPx())
        )
    }
    // Outer rotating groove glint arc
    val glintR = radius * 0.76f
    drawArc(
        color = labelColor.copy(alpha = 0.28f),
        startAngle = -15f + rotationDeg * 1.0f,
        sweepAngle = 38f,
        useCenter = false,
        topLeft = Offset(center.x - glintR, center.y - glintR),
        size = Size(glintR * 2f, glintR * 2f),
        style = Stroke(width = 1.2.dp.toPx(), cap = StrokeCap.Round)
    )
    // Outer rim ring
    drawCircle(
        color = Color.White.copy(alpha = 0.18f),
        radius = radius - 0.5.dp.toPx(),
        center = center,
        style = Stroke(width = 0.9.dp.toPx())
    )
    // Center record label with rotating printed detail arcs & catalog dot
    val labelR = radius * 0.35f
    drawCircle(color = labelColor.copy(alpha = 0.92f), radius = labelR, center = center)
    val labelArcR = labelR * 0.72f
    drawArc(
        color = Color.Black.copy(alpha = 0.42f),
        startAngle = 15f + rotationDeg,
        sweepAngle = 110f,
        useCenter = false,
        topLeft = Offset(center.x - labelArcR, center.y - labelArcR),
        size = Size(labelArcR * 2f, labelArcR * 2f),
        style = Stroke(width = maxOf(1f, labelR * 0.14f), cap = StrokeCap.Round)
    )
    drawArc(
        color = Color.White.copy(alpha = 0.55f),
        startAngle = 195f + rotationDeg,
        sweepAngle = 95f,
        useCenter = false,
        topLeft = Offset(center.x - labelArcR, center.y - labelArcR),
        size = Size(labelArcR * 2f, labelArcR * 2f),
        style = Stroke(width = maxOf(1f, labelR * 0.11f), cap = StrokeCap.Round)
    )
    val dotAngleRad = ((rotationDeg - 35f) * PI / 180.0).toFloat()
    drawCircle(
        color = Color(0xFF0E0E13),
        radius = maxOf(1.2f, labelR * 0.14f),
        center = Offset(
            center.x + cos(dotAngleRad) * labelR * 0.62f,
            center.y + sin(dotAngleRad) * labelR * 0.62f
        )
    )
    // Center spindle hole
    drawCircle(color = Color(0xFF0E0E13), radius = radius * 0.10f, center = center)
}

@Composable
fun SleeveWithPeekingVinyl(
    imageUrl: String?,
    fallbackTitle: String,
    sleeveSize: Dp,
    vinylPeek: Dp,
    labelColor: Color,
    cornerRadius: Dp = 14.dp,
    spinning: Boolean = true,
    spinDurationMs: Int = 9500,
    directBitmap: android.graphics.Bitmap? = null,
    onBitmapLoaded: ((ImageBitmap) -> Unit)? = null,
    expandable: Boolean = false,
    expandTitle: String = "",
    expandSubtitle: String = "",
    modifier: Modifier = Modifier
) {
    val spinAngle = rememberVinylSpinState(spinning = spinning, durationMs = spinDurationMs, targetFps = 15)
    Box(
        modifier = modifier
            .width(sleeveSize + vinylPeek)
            .height(sleeveSize),
        contentAlignment = Alignment.CenterStart
    ) {
        Canvas(
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .size(sleeveSize * 0.92f)
        ) {
            drawGroovedVinylDisc(
                center = Offset(size.width / 2f, size.height / 2f),
                radius = size.minDimension / 2f,
                labelColor = labelColor,
                rotationDeg = spinAngle.value
            )
        }
        ArtworkImage(
            imageUrl = imageUrl,
            directBitmap = directBitmap,
            fallbackTitle = fallbackTitle,
            cornerRadius = cornerRadius,
            onBitmapLoaded = onBitmapLoaded,
            expandable = expandable,
            expandTitle = expandTitle,
            expandSubtitle = expandSubtitle,
            modifier = Modifier
                .size(sleeveSize)
                .border(1.dp, Color.White.copy(alpha = 0.22f), RoundedCornerShape(cornerRadius))
        )
    }
}

@Composable
private fun FannedAlbumCollage(
    covers: List<String>,
    modifier: Modifier = Modifier
) {
    if (covers.isEmpty()) return
    val items = covers.take(3)
    Box(modifier = modifier.height(78.dp).width(96.dp), contentAlignment = Alignment.Center) {
        items.forEachIndexed { idx, url ->
            val rot = when {
                items.size == 1 -> 0f
                items.size == 2 -> if (idx == 0) -7f else 7f
                else -> when (idx) {
                    0 -> -11f
                    1 -> 9f
                    else -> 0f
                }
            }
            val offX = when {
                items.size == 1 -> 0.dp
                items.size == 2 -> if (idx == 0) (-10).dp else 10.dp
                else -> when (idx) {
                    0 -> (-18).dp
                    1 -> 18.dp
                    else -> 0.dp
                }
            }
            val offY = when {
                items.size == 3 && idx == 2 -> (-3).dp
                idx == 0 -> 5.dp
                else -> 3.dp
            }
            ArtworkImage(
                imageUrl = url,
                fallbackTitle = "A",
                cornerRadius = 11.dp,
                modifier = Modifier
                    .offset(x = offX, y = offY)
                    .size(if (idx == items.lastIndex) 62.dp else 54.dp)
                    .graphicsLayer { rotationZ = rot }
                    .border(1.dp, Color.White.copy(alpha = 0.30f), RoundedCornerShape(11.dp))
            )
        }
    }
}

/**
 * Tactile editorial Taste Hero card: textured vibe artwork, flowing Bezier sound-wave ribbons,
 * vinyl micro-arcs, fanned 3-cover album collage, and specular border (zero Modifier.blur lag).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TasteAuraHeroCard(
    report: PeriodReport,
    onOpenWrapped: () -> Unit,
    modifier: Modifier = Modifier
) {
    val persona = report.persona
    val auraColors = remember(report.genreStats) {
        val fromGenres = report.genreStats.take(3).map { Color(it.colorHex) }
        when (fromGenres.size) {
            0 -> listOf(YandexColors.Yellow, YandexColors.WavePink, YandexColors.WaveCyan)
            1 -> listOf(fromGenres[0], YandexColors.WavePink, YandexColors.Yellow)
            2 -> listOf(fromGenres[0], fromGenres[1], YandexColors.Yellow)
            else -> fromGenres
        }
    }
    val collageCovers = remember(report.topTracks) {
        report.topTracks
            .mapNotNull { it.coverUrl?.takeIf { u -> u.startsWith("http", ignoreCase = true) } }
            .distinct()
            .take(3)
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(26.dp))
            .background(Color(0xFF101016))
            .border(
                width = 1.dp,
                brush = Brush.linearGradient(
                    listOf(
                        auraColors[0].copy(alpha = 0.50f),
                        Color.White.copy(alpha = 0.14f),
                        auraColors[1].copy(alpha = 0.28f)
                    )
                ),
                shape = RoundedCornerShape(26.dp)
            )
            .clickable(enabled = report.totalPlays > 0, onClick = onOpenWrapped)
    ) {
        Image(
            painter = painterResource(id = R.drawable.art_vibe_card),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .matchParentSize()
                .alpha(0.22f)
        )
        Canvas(modifier = Modifier.matchParentSize()) {
            drawRect(
                brush = Brush.linearGradient(
                    colorStops = arrayOf(
                        0.0f to auraColors[0].copy(alpha = 0.34f),
                        0.45f to Color(0xCC111118),
                        1.0f to auraColors[1].copy(alpha = 0.26f)
                    ),
                    start = Offset.Zero,
                    end = Offset(size.width, size.height)
                )
            )
            drawFlowingWaveRibbons(color = auraColors[0], secondaryColor = auraColors[1])
            drawRect(
                brush = Brush.verticalGradient(
                    listOf(Color(0x2208080C), Color(0xC80C0C11))
                )
            )
        }

        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(auraColors[0])
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = persona.badgeTag,
                        color = Color.Black,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = 0.4.sp
                    )
                }
                if (report.totalPlays > 0) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(Color.Black.copy(alpha = 0.44f))
                            .border(0.8.dp, Color.White.copy(alpha = 0.20f), RoundedCornerShape(50))
                            .padding(horizontal = 11.dp, vertical = 5.dp)
                    ) {
                        Text(
                            text = "Сторис-итоги ▶",
                            color = Color.White,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = persona.title,
                        color = Color.White,
                        fontSize = 24.sp,
                        lineHeight = 28.sp,
                        fontWeight = FontWeight.Black,
                        letterSpacing = (-0.5).sp
                    )
                    Text(
                        text = persona.subtitle,
                        color = auraColors[0],
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
                if (collageCovers.isNotEmpty()) {
                    FannedAlbumCollage(covers = collageCovers)
                }
            }

            Text(
                text = persona.description,
                color = Color.White.copy(alpha = 0.78f),
                fontSize = 12.sp,
                lineHeight = 17.sp
            )

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                val eraPill = report.averageReleaseYear?.let { "Эпоха $it" }
                    ?: "${report.uniqueArtists} артистов"
                listOf(
                    report.peakDayPeriodLabel,
                    eraPill,
                    "Дослушивание ${report.avgCompletionPercent}%"
                ).forEach { tag ->
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(Color.Black.copy(alpha = 0.42f))
                            .border(0.7.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(50))
                            .padding(horizontal = 10.dp, vertical = 5.dp)
                    ) {
                        Text(
                            text = tag,
                            color = Color.White.copy(alpha = 0.92f),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}

/**
 * Twin vertical editorial posters for #1 Artist (acoustic ring halo) and #1 Track (vinyl peeking from sleeve),
 * backed by dimmed full-bleed artwork and specular borders.
 */
@Composable
fun PeriodLeadersDuoCard(
    topArtist: ArtistStat?,
    topTrack: TrackStat?,
    onOpenArtist: (String) -> Unit,
    onOpenTrack: (String, String) -> Unit,
    modifier: Modifier = Modifier
) {
    if (topArtist == null && topTrack == null) return

    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (topArtist != null) {
            LeaderPosterTile(
                badge = "#1 АРТИСТ",
                badgeColor = YandexColors.Yellow,
                accentColor = Color(0xFFFFB703),
                imageUrl = topArtist.imageUrl,
                fallbackTitle = topArtist.artistName,
                isCircle = true,
                title = topArtist.artistName,
                subtitle = topArtist.topTrackTitle.takeIf { it.isNotBlank() },
                metric = "${topArtist.listenedMinutes} мин · ${topArtist.sharePercent}%",
                onClick = { onOpenArtist(topArtist.artistName) },
                modifier = Modifier.weight(1f)
            )
        }
        if (topTrack != null) {
            LeaderPosterTile(
                badge = "#1 ТРЕК",
                badgeColor = YandexColors.WaveCyan,
                accentColor = Color(0xFF00D2FF),
                imageUrl = topTrack.coverUrl ?: topTrack.artistImageUrl,
                fallbackTitle = topTrack.artistName,
                isCircle = false,
                title = topTrack.title,
                subtitle = topTrack.artistName,
                metric = "${topTrack.playCount}× · ${topTrack.listenedMinutes} мин",
                onClick = { onOpenTrack(topTrack.artistName, topTrack.title) },
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun LeaderPosterTile(
    badge: String,
    badgeColor: Color,
    accentColor: Color,
    imageUrl: String?,
    fallbackTitle: String,
    isCircle: Boolean,
    title: String,
    subtitle: String?,
    metric: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .height(210.dp)
            .clip(RoundedCornerShape(22.dp))
            .background(Color(0xFF121218))
            .border(
                width = 1.dp,
                brush = Brush.verticalGradient(
                    listOf(accentColor.copy(alpha = 0.44f), Color.White.copy(alpha = 0.08f))
                ),
                shape = RoundedCornerShape(22.dp)
            )
            .clickable(onClick = onClick)
    ) {
        if (!imageUrl.isNullOrBlank()) {
            ArtworkImage(
                imageUrl = imageUrl,
                fallbackTitle = fallbackTitle,
                cornerRadius = 0.dp,
                modifier = Modifier
                    .fillMaxSize()
                    .alpha(0.22f)
            )
        }
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawRect(
                brush = Brush.verticalGradient(
                    colorStops = arrayOf(
                        0.0f to Color(0x99101016),
                        0.55f to Color(0xC8101016),
                        1.0f to Color(0xF50B0B10)
                    )
                )
            )
            // Subtle accent wave contour
            val path = Path().apply {
                moveTo(0f, size.height * 0.62f)
                cubicTo(
                    size.width * 0.35f, size.height * 0.50f,
                    size.width * 0.70f, size.height * 0.70f,
                    size.width, size.height * 0.56f
                )
            }
            drawPath(
                path = path,
                color = accentColor.copy(alpha = 0.22f),
                style = Stroke(width = 1.2.dp.toPx())
            )
        }
        // Subtle oversized rank watermark
        Text(
            text = "01",
            color = Color.White.copy(alpha = 0.06f),
            fontSize = 54.sp,
            fontWeight = FontWeight.Black,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(end = 8.dp, top = 2.dp)
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(14.dp),
            verticalArrangement = Arrangement.SpaceBetween,
            horizontalAlignment = Alignment.Start
        ) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(badgeColor.copy(alpha = 0.20f))
                    .border(0.7.dp, badgeColor.copy(alpha = 0.45f), RoundedCornerShape(50))
                    .padding(horizontal = 8.dp, vertical = 3.dp)
            ) {
                Text(
                    text = badge,
                    color = badgeColor,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 1
                )
            }

            if (isCircle) {
                val crownAngle = rememberVinylSpinState(spinning = true, durationMs = 14000, targetFps = 15)
                Box(contentAlignment = Alignment.Center, modifier = Modifier.size(86.dp)) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        drawRadialEqualizerCrown(
                            center = center,
                            innerRadius = size.minDimension * 0.39f,
                            maxBarLength = 8.dp.toPx(),
                            spokeCount = 28,
                            rotationDeg = crownAngle.value,
                            primaryColor = badgeColor,
                            secondaryColor = accentColor
                        )
                    }
                    ArtworkImage(
                        imageUrl = imageUrl,
                        fallbackTitle = fallbackTitle,
                        isCircle = true,
                        modifier = Modifier
                            .size(62.dp)
                            .border(1.2.dp, badgeColor.copy(alpha = 0.65f), CircleShape)
                    )
                }
            } else {
                SleeveWithPeekingVinyl(
                    imageUrl = imageUrl,
                    fallbackTitle = fallbackTitle,
                    sleeveSize = 68.dp,
                    vinylPeek = 18.dp,
                    labelColor = badgeColor,
                    cornerRadius = 11.dp
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = title,
                    color = YandexColors.TextPrimary,
                    fontSize = 14.sp,
                    lineHeight = 17.sp,
                    fontWeight = FontWeight.Black,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                if (!subtitle.isNullOrBlank()) {
                    Text(
                        text = subtitle,
                        color = YandexColors.TextSecondary,
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(modifier = Modifier.height(3.dp))
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color.White.copy(alpha = 0.08f))
                        .padding(horizontal = 7.dp, vertical = 3.dp)
                ) {
                    Text(
                        text = metric,
                        color = badgeColor,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        style = LocalTextStyle.current.copy(fontFeatureSettings = "tnum")
                    )
                }
            }
        }
    }
}

/**
 * Compact 2-column row: "На репите" (with mini equalizer bars) + "Открытия и серия" (with 7-segment streak bar).
 */
@Composable
fun RepeatAndDiscoveryRow(
    topTracks: List<TrackStat>,
    topArtists: List<ArtistStat>,
    newArtistsCount: Int,
    streakDays: Int,
    onOpenTrack: (String, String) -> Unit,
    onOpenArtists: () -> Unit,
    modifier: Modifier = Modifier
) {
    val repeatTrack = remember(topTracks) {
        topTracks.maxWithOrNull(
            compareBy<TrackStat> { it.maxPlaysInSingleDay }.thenBy { it.playCount }
        )
    } ?: return

    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .clip(RoundedCornerShape(20.dp))
                .background(YandexColors.Surface)
                .border(0.9.dp, Color.White.copy(alpha = 0.09f), RoundedCornerShape(20.dp))
                .clickable { onOpenTrack(repeatTrack.artistName, repeatTrack.title) }
                .padding(13.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            val loopTime = rememberContinuousTimeSec(active = true, seedFromWallClock = true, targetFps = 15)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "На репите",
                    color = YandexColors.Yellow,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.ExtraBold
                )
                // Animated Tape-Loop Infinity (∞) Glowing Comet (continuous clock, zero reset)
                Canvas(modifier = Modifier.width(34.dp).height(16.dp)) {
                    val cx = size.width / 2f
                    val cy = size.height / 2f
                    val rx = size.width * 0.42f
                    val ry = size.height * 0.38f
                    val infPath = Path()
                    val steps = 40
                    for (i in 0..steps) {
                        val t = (i.toFloat() / steps.toFloat()) * (2.0 * PI).toFloat()
                        val x = cx + sin(t) * rx
                        val y = cy + sin(t * 2f) * ry * 0.85f
                        if (i == 0) infPath.moveTo(x, y) else infPath.lineTo(x, y)
                    }
                    drawPath(
                        path = infPath,
                        color = YandexColors.Yellow.copy(alpha = 0.25f),
                        style = Stroke(width = 1.6.dp.toPx(), cap = StrokeCap.Round)
                    )
                    val p = loopTime.value * 2.3f
                    for (tail in 0..6) {
                        val tt = p - tail * 0.14f
                        val tx = cx + sin(tt) * rx
                        val ty = cy + sin(tt * 2f) * ry * 0.85f
                        val alpha = (1f - tail / 7f)
                        drawCircle(
                            color = YandexColors.Yellow.copy(alpha = alpha * 0.90f),
                            radius = (2.6f - tail * 0.25f).coerceAtLeast(0.8f).dp.toPx(),
                            center = Offset(tx, ty)
                        )
                    }
                }
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(9.dp)
            ) {
                ArtworkImage(
                    imageUrl = repeatTrack.coverUrl ?: repeatTrack.artistImageUrl,
                    fallbackTitle = repeatTrack.artistName,
                    cornerRadius = 9.dp,
                    modifier = Modifier
                        .size(44.dp)
                        .border(0.7.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(9.dp))
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = repeatTrack.title,
                        color = YandexColors.TextPrimary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "до ${repeatTrack.maxPlaysInSingleDay}×/день · всего ${repeatTrack.playCount}×",
                        color = YandexColors.TextSecondary,
                        fontSize = 10.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = LocalTextStyle.current.copy(fontFeatureSettings = "tnum")
                    )
                }
            }
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .clip(RoundedCornerShape(20.dp))
                .background(YandexColors.Surface)
                .border(0.9.dp, Color.White.copy(alpha = 0.09f), RoundedCornerShape(20.dp))
                .clickable(onClick = onOpenArtists)
                .padding(13.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            val sparkleTime = rememberContinuousTimeSec(active = true, seedFromWallClock = true, targetFps = 15)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Открытия и серия",
                    color = YandexColors.WaveEmerald,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.ExtraBold
                )
                // Clean editorial twin 4-point sparkle stars (✦) breathing smoothly
                Canvas(modifier = Modifier.size(18.dp)) {
                    fun drawSparkle(cx: Float, cy: Float, r: Float, color: Color) {
                        val waist = r * 0.24f
                        val star = Path().apply {
                            moveTo(cx, cy - r)
                            quadraticTo(cx + waist, cy - waist, cx + r, cy)
                            quadraticTo(cx + waist, cy + waist, cx, cy + r)
                            quadraticTo(cx - waist, cy + waist, cx - r, cy)
                            quadraticTo(cx - waist, cy - waist, cx, cy - r)
                            close()
                        }
                        drawPath(path = star, color = color)
                    }
                    val t = sparkleTime.value
                    val b1 = 0.72f + 0.28f * sin(t * 2.1f)
                    val b2 = 0.65f + 0.35f * sin(t * 2.1f + 2.2f)
                    drawSparkle(
                        cx = size.width * 0.38f,
                        cy = size.height * 0.56f,
                        r = size.minDimension * 0.38f * (0.86f + 0.14f * b1),
                        color = YandexColors.WaveEmerald.copy(alpha = 0.55f + 0.45f * b1)
                    )
                    drawSparkle(
                        cx = size.width * 0.76f,
                        cy = size.height * 0.26f,
                        r = size.minDimension * 0.22f * (0.82f + 0.18f * b2),
                        color = YandexColors.Yellow.copy(alpha = 0.48f + 0.48f * b2)
                    )
                }
            }
            val avatars = remember(topArtists) {
                topArtists.mapNotNull { it.imageUrl?.takeIf { u -> u.isNotBlank() } }.take(3)
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(9.dp)
            ) {
                if (avatars.isNotEmpty()) {
                    Box(
                        modifier = Modifier
                            .width((28 + (avatars.size - 1) * 14).dp)
                            .height(34.dp),
                        contentAlignment = Alignment.CenterStart
                    ) {
                        avatars.forEachIndexed { idx, url ->
                            ArtworkImage(
                                imageUrl = url,
                                fallbackTitle = "A",
                                isCircle = true,
                                modifier = Modifier
                                    .offset(x = (idx * 14).dp)
                                    .size(30.dp)
                                    .border(1.5.dp, YandexColors.Surface, CircleShape)
                            )
                        }
                    }
                }
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(
                        text = if (newArtistsCount > 0) "+$newArtistsCount новых" else "${topArtists.size} артистов",
                        color = YandexColors.TextPrimary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "Серия: $streakDays дн.",
                        color = YandexColors.TextSecondary,
                        fontSize = 10.sp,
                        maxLines = 1
                    )
                }
            }
            // 7-segment weekly streak indicator bar
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                val activeCount = streakDays.coerceIn(0, 7)
                for (d in 1..7) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(4.dp)
                            .clip(RoundedCornerShape(50))
                            .background(
                                if (d <= activeCount) YandexColors.WaveEmerald
                                else Color.White.copy(alpha = 0.10f)
                            )
                    )
                }
            }
        }
    }
}

/**
 * Editorial Track Charts header: full-bleed #1 stage with peeking grooved vinyl & 3-column glass metric strip,
 * followed by 2-up vertical Silver/Bronze editorial showcase cards for #2 and #3.
 */
@Composable
fun TrackLeaderHeroCard(
    tracks: List<TrackStat>,
    onOpenTrack: (TrackStat) -> Unit
) {
    val first = tracks.firstOrNull() ?: return
    val totalTrackPlays = remember(tracks) { tracks.sumOf { it.playCount }.coerceAtLeast(1) }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(24.dp))
                .background(Color(0xFF121218))
                .border(
                    width = 1.dp,
                    brush = Brush.linearGradient(
                        listOf(
                            YandexColors.Yellow.copy(alpha = 0.52f),
                            Color.White.copy(alpha = 0.12f),
                            YandexColors.WavePink.copy(alpha = 0.30f)
                        )
                    ),
                    shape = RoundedCornerShape(24.dp)
                )
                .clickable { onOpenTrack(first) }
        ) {
            val bgUrl = first.coverUrl ?: first.artistImageUrl
            if (!bgUrl.isNullOrBlank()) {
                ArtworkImage(
                    imageUrl = bgUrl,
                    fallbackTitle = first.artistName,
                    cornerRadius = 0.dp,
                    modifier = Modifier
                        .matchParentSize()
                        .alpha(0.24f)
                )
            }
            Canvas(modifier = Modifier.matchParentSize()) {
                drawRect(
                    brush = Brush.linearGradient(
                        colorStops = arrayOf(
                            0.0f to Color(0xBB0D0D13),
                            0.55f to Color(0xD612121A),
                            1.0f to Color(0xEE0A0A0F)
                        ),
                        start = Offset.Zero,
                        end = Offset(size.width, size.height)
                    )
                )
                drawFlowingWaveRibbons(color = YandexColors.Yellow, secondaryColor = YandexColors.WavePink)
            }
            Text(
                text = "01",
                color = Color.White.copy(alpha = 0.06f),
                fontSize = 72.sp,
                fontWeight = FontWeight.Black,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(end = 14.dp, top = 0.dp)
            )

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    SleeveWithPeekingVinyl(
                        imageUrl = first.coverUrl ?: first.artistImageUrl,
                        fallbackTitle = first.artistName,
                        sleeveSize = 84.dp,
                        vinylPeek = 22.dp,
                        labelColor = YandexColors.Yellow,
                        cornerRadius = 13.dp,
                        expandable = true,
                        expandTitle = first.title,
                        expandSubtitle = first.artistName
                    )
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(YandexColors.Yellow)
                                .padding(horizontal = 9.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = "#1 ЛИДЕР",
                                color = YandexColors.OnYellow,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                        }
                        Text(
                            text = first.title,
                            color = Color.White,
                            fontSize = 18.sp,
                            lineHeight = 22.sp,
                            fontWeight = FontWeight.Black,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = first.artistName,
                            color = Color.White.copy(alpha = 0.72f),
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                // 3-column frosted glass metric strip
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color.Black.copy(alpha = 0.36f))
                        .border(0.7.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(14.dp))
                        .padding(vertical = 8.dp, horizontal = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    val shareTop = ((first.playCount.toFloat() / totalTrackPlays) * 100).toInt()
                    HeroMetricCell("Включений", "${first.playCount}×", YandexColors.Yellow, Modifier.weight(1f))
                    HeroMetricCell("Время", "${first.listenedMinutes} мин", Color.White, Modifier.weight(1f))
                    HeroMetricCell(
                        label = if (first.releaseYear != null) "Год" else "Доля топ-3",
                        value = first.releaseYear?.toString() ?: "$shareTop%",
                        color = YandexColors.WaveCyan,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        val runnersUp = tracks.drop(1).take(2)
        if (runnersUp.isNotEmpty()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                runnersUp.forEachIndexed { idx, track ->
                    val medalColor = if (idx == 0) Color(0xFFCBD5E1) else Color(0xFFF59E0B)
                    RunnerUpVerticalCard(
                        rankLabel = "0${idx + 2}",
                        accent = medalColor,
                        imageUrl = track.coverUrl ?: track.artistImageUrl,
                        fallbackTitle = track.artistName,
                        isCircle = false,
                        title = track.title,
                        subtitle = track.artistName,
                        metric = "${track.playCount}× · ${track.listenedMinutes} мин",
                        onClick = { onOpenTrack(track) },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

/**
 * Editorial Artist Charts header: full-bleed #1 stage with acoustic ring halo & 3-column glass metric strip,
 * followed by 2-up vertical Silver/Bronze editorial showcase cards for #2 and #3.
 */
@Composable
fun ArtistLeaderHeroCard(
    artists: List<ArtistStat>,
    onOpenArtist: (String) -> Unit
) {
    val first = artists.firstOrNull() ?: return
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(24.dp))
                .background(Color(0xFF121218))
                .border(
                    width = 1.dp,
                    brush = Brush.linearGradient(
                        listOf(
                            YandexColors.WavePink.copy(alpha = 0.52f),
                            Color.White.copy(alpha = 0.12f),
                            YandexColors.Yellow.copy(alpha = 0.30f)
                        )
                    ),
                    shape = RoundedCornerShape(24.dp)
                )
                .clickable { onOpenArtist(first.artistName) }
        ) {
            if (!first.imageUrl.isNullOrBlank()) {
                ArtworkImage(
                    imageUrl = first.imageUrl,
                    fallbackTitle = first.artistName,
                    cornerRadius = 0.dp,
                    modifier = Modifier
                        .matchParentSize()
                        .alpha(0.24f)
                )
            }
            Canvas(modifier = Modifier.matchParentSize()) {
                drawRect(
                    brush = Brush.linearGradient(
                        colorStops = arrayOf(
                            0.0f to Color(0xBB0D0D13),
                            0.55f to Color(0xD612121A),
                            1.0f to Color(0xEE0A0A0F)
                        ),
                        start = Offset.Zero,
                        end = Offset(size.width, size.height)
                    )
                )
                drawFlowingWaveRibbons(color = YandexColors.WavePink, secondaryColor = YandexColors.Yellow)
            }
            Text(
                text = "01",
                color = Color.White.copy(alpha = 0.06f),
                fontSize = 72.sp,
                fontWeight = FontWeight.Black,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(end = 14.dp)
            )

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    val heroCrownSpin = rememberVinylSpinState(spinning = true, durationMs = 15000, targetFps = 15)
                    Box(contentAlignment = Alignment.Center, modifier = Modifier.size(96.dp)) {
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            drawRadialEqualizerCrown(
                                center = center,
                                innerRadius = size.minDimension * 0.39f,
                                maxBarLength = 9.dp.toPx(),
                                spokeCount = 32,
                                rotationDeg = heroCrownSpin.value,
                                primaryColor = YandexColors.Yellow,
                                secondaryColor = YandexColors.WavePink
                            )
                        }
                        ArtworkImage(
                            imageUrl = first.imageUrl,
                            fallbackTitle = first.artistName,
                            isCircle = true,
                            expandable = true,
                            expandTitle = first.artistName,
                            expandSubtitle = "Исполнитель",
                            modifier = Modifier
                                .size(70.dp)
                                .border(1.4.dp, YandexColors.Yellow.copy(alpha = 0.7f), CircleShape)
                        )
                    }
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(YandexColors.Yellow)
                                .padding(horizontal = 9.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = "#1 АРТИСТ",
                                color = YandexColors.OnYellow,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                        }
                        Text(
                            text = first.artistName,
                            color = Color.White,
                            fontSize = 20.sp,
                            lineHeight = 23.sp,
                            fontWeight = FontWeight.Black,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (first.topTrackTitle.isNotBlank()) {
                            Text(
                                text = "Хит: ${first.topTrackTitle}",
                                color = Color.White.copy(alpha = 0.72f),
                                fontSize = 12.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color.Black.copy(alpha = 0.36f))
                        .border(0.7.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(14.dp))
                        .padding(vertical = 8.dp, horizontal = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    HeroMetricCell("Время", "${first.listenedMinutes} мин", YandexColors.Yellow, Modifier.weight(1f))
                    HeroMetricCell("Включений", "${first.playCount}×", Color.White, Modifier.weight(1f))
                    HeroMetricCell("Доля", "${first.sharePercent}%", YandexColors.WavePink, Modifier.weight(1f))
                }
            }
        }

        val runnersUp = artists.drop(1).take(2)
        if (runnersUp.isNotEmpty()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                runnersUp.forEachIndexed { idx, artist ->
                    val medalColor = if (idx == 0) Color(0xFFCBD5E1) else Color(0xFFF59E0B)
                    RunnerUpVerticalCard(
                        rankLabel = "0${idx + 2}",
                        accent = medalColor,
                        imageUrl = artist.imageUrl,
                        fallbackTitle = artist.artistName,
                        isCircle = true,
                        title = artist.artistName,
                        subtitle = artist.topTrackTitle.takeIf { it.isNotBlank() },
                        metric = "${artist.listenedMinutes} мин · ${artist.sharePercent}%",
                        onClick = { onOpenArtist(artist.artistName) },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

@Composable
private fun HeroMetricCell(
    label: String,
    value: String,
    color: Color,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = value,
            color = color,
            fontSize = 14.sp,
            fontWeight = FontWeight.Black,
            style = LocalTextStyle.current.copy(fontFeatureSettings = "tnum"),
            maxLines = 1
        )
        Text(
            text = label,
            color = Color.White.copy(alpha = 0.56f),
            fontSize = 10.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1
        )
    }
}

@Composable
private fun RunnerUpVerticalCard(
    rankLabel: String,
    accent: Color,
    imageUrl: String?,
    fallbackTitle: String,
    isCircle: Boolean,
    title: String,
    subtitle: String?,
    metric: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .height(166.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(Color(0xFF13131A))
            .border(
                width = 0.9.dp,
                brush = Brush.verticalGradient(
                    listOf(accent.copy(alpha = 0.45f), Color.White.copy(alpha = 0.08f))
                ),
                shape = RoundedCornerShape(20.dp)
            )
            .clickable(onClick = onClick)
    ) {
        if (!imageUrl.isNullOrBlank()) {
            ArtworkImage(
                imageUrl = imageUrl,
                fallbackTitle = fallbackTitle,
                cornerRadius = 0.dp,
                modifier = Modifier
                    .fillMaxSize()
                    .alpha(0.14f)
            )
        }
        // Metallic top accent bar
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(2.5.dp)
                .background(
                    Brush.horizontalGradient(
                        listOf(accent.copy(alpha = 0.85f), accent.copy(alpha = 0.15f))
                    )
                )
        )
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(12.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                ArtworkImage(
                    imageUrl = imageUrl,
                    fallbackTitle = fallbackTitle,
                    isCircle = isCircle,
                    cornerRadius = 11.dp,
                    modifier = Modifier
                        .size(54.dp)
                        .border(0.9.dp, accent.copy(alpha = 0.40f), if (isCircle) CircleShape else RoundedCornerShape(11.dp))
                )
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(accent.copy(alpha = 0.18f))
                        .padding(horizontal = 8.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = rankLabel,
                        color = accent,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.ExtraBold,
                        style = LocalTextStyle.current.copy(fontFeatureSettings = "tnum")
                    )
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = title,
                    color = YandexColors.TextPrimary,
                    fontSize = 13.sp,
                    lineHeight = 16.sp,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                if (!subtitle.isNullOrBlank()) {
                    Text(
                        text = subtitle,
                        color = YandexColors.TextSecondary,
                        fontSize = 10.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Text(
                    text = metric,
                    color = accent,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    style = LocalTextStyle.current.copy(fontFeatureSettings = "tnum"),
                    modifier = Modifier.padding(top = 2.dp)
                )
            }
        }
    }
}

/**
 * Compact bridge card inside TastesScreen with subtle time-ruler tick marks and fanned album covers,
 * jumping straight to Топы → Годы (Vertical Album Chronicle).
 */
@Composable
fun EraTimelineBridgeCard(
    averageYear: Int?,
    decadeStats: List<DecadeStat>,
    releaseYearStats: List<ReleaseYearStat>,
    onOpenYearsChart: () -> Unit,
    modifier: Modifier = Modifier
) {
    val dominantDecade = remember(decadeStats) {
        decadeStats.maxByOrNull { it.listenedMinutes }
    }
    val previewCovers = remember(releaseYearStats) {
        releaseYearStats
            .sortedByDescending { it.listenedMinutes }
            .mapNotNull { it.topTrackCoverUrl?.takeIf { u -> u.startsWith("http", ignoreCase = true) } }
            .distinct()
            .take(3)
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(Color(0xFF13121A))
            .border(
                width = 0.9.dp,
                brush = Brush.horizontalGradient(
                    listOf(Color(0xFF8B5CF6).copy(alpha = 0.42f), YandexColors.Yellow.copy(alpha = 0.34f))
                ),
                shape = RoundedCornerShape(22.dp)
            )
            .clickable(onClick = onOpenYearsChart)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 18.dp, end = 18.dp, top = 16.dp, bottom = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Text(
                        text = "Эпоха звучания · FM-шкала",
                        color = YandexColors.TextSecondary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = averageYear?.toString() ?: "—",
                        color = YandexColors.TextPrimary,
                        fontSize = 30.sp,
                        fontWeight = FontWeight.Black,
                        letterSpacing = (-1).sp,
                        style = LocalTextStyle.current.copy(fontFeatureSettings = "tnum")
                    )
                    if (dominantDecade != null) {
                        Text(
                            text = "Пик: ${dominantDecade.label} · ${dominantDecade.sharePercent}%",
                            color = YandexColors.Yellow,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                Column(
                    horizontalAlignment = Alignment.End,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (previewCovers.isNotEmpty()) {
                        FannedAlbumCollage(
                            covers = previewCovers,
                            modifier = Modifier.height(60.dp).width(84.dp)
                        )
                    }
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(YandexColors.Yellow.copy(alpha = 0.16f))
                            .border(0.7.dp, YandexColors.Yellow.copy(alpha = 0.42f), RoundedCornerShape(50))
                            .padding(horizontal = 10.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = "Лента времени ›",
                            color = YandexColors.Yellow,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            // Vintage FM Analog Radio Tuner Scale with glowing needle at averageYear
            val tunerFrac = (((averageYear ?: 2016) - 1970f) / (2026f - 1970f)).coerceIn(0.08f, 0.92f)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0xFF0C0B12))
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    listOf("'70", "'85", "'00", "'15", "'26").forEach { lbl ->
                        Text(
                            text = lbl,
                            color = YandexColors.TextMuted.copy(alpha = 0.72f),
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Bold,
                            style = LocalTextStyle.current.copy(fontFeatureSettings = "tnum")
                        )
                    }
                }
                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(14.dp)
                ) {
                    val tickCount = 38
                    val step = size.width / tickCount
                    for (i in 0..tickCount) {
                        val x = i * step
                        val major = i % 5 == 0
                        val th = if (major) 9.dp.toPx() else 4.5.dp.toPx()
                        drawLine(
                            color = if (major) YandexColors.Yellow.copy(alpha = 0.50f) else Color.White.copy(alpha = 0.16f),
                            start = Offset(x, size.height - th),
                            end = Offset(x, size.height),
                            strokeWidth = if (major) 1.3.dp.toPx() else 0.8.dp.toPx()
                        )
                    }
                    // Glowing analog FM tuner needle
                    val nx = size.width * tunerFrac
                    drawLine(
                        color = Color(0xFFFF5E3A).copy(alpha = 0.35f),
                        start = Offset(nx, 0f),
                        end = Offset(nx, size.height),
                        strokeWidth = 6.dp.toPx(),
                        cap = StrokeCap.Round
                    )
                    drawLine(
                        color = Color(0xFFFF5E3A),
                        start = Offset(nx, 0f),
                        end = Offset(nx, size.height),
                        strokeWidth = 2.dp.toPx(),
                        cap = StrokeCap.Round
                    )
                    drawCircle(
                        color = YandexColors.Yellow,
                        radius = 2.5.dp.toPx(),
                        center = Offset(nx, 2.5.dp.toPx())
                    )
                }
            }
        }
    }
}
