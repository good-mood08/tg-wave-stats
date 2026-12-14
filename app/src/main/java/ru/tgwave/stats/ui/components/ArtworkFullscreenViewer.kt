package ru.tgwave.stats.ui.components

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import ru.tgwave.stats.ui.theme.YandexColors
import java.io.File
import java.io.FileOutputStream

data class FullscreenArtworkRequest(
    val imageUrl: String?,
    val directBitmap: Bitmap? = null,
    val title: String,
    val subtitle: String? = null,
    val isArtistPortrait: Boolean = false
)

val LocalArtworkViewer = staticCompositionLocalOf<(FullscreenArtworkRequest) -> Unit> { {} }

private fun upgradeToHighResUrl(url: String?): String? {
    if (url.isNullOrBlank() || !url.startsWith("http", ignoreCase = true)) return null
    val upgraded = when {
        url.contains("dzcdn.net", ignoreCase = true) ->
            url.replace(Regex("""/\d{3}x\d{3}-"""), "/1000x1000-")
        url.contains("mzstatic.com", ignoreCase = true) ->
            url.replace(Regex("""\d{3}x\d{3}bb"""), "1200x1200bb")
        else -> url
    }
    return upgraded.takeIf { it != url }
}

@Composable
fun ArtworkFullscreenOverlay(
    request: FullscreenArtworkRequest?,
    onDismiss: () -> Unit
) {
    var lastRequest by remember { mutableStateOf(request) }
    if (request != null) {
        lastRequest = request
    }

    BackHandler(enabled = request != null) {
        onDismiss()
    }

    AnimatedVisibility(
        visible = request != null,
        enter = fadeIn(tween(180)) + scaleIn(tween(220), initialScale = 0.93f),
        exit = fadeOut(tween(150)) + scaleOut(tween(150), targetScale = 0.95f)
    ) {
        val active = request ?: lastRequest ?: return@AnimatedVisibility
        val context = LocalContext.current

        var shownBitmap by remember(active.imageUrl, active.directBitmap) {
            mutableStateOf<ImageBitmap?>(active.directBitmap?.asImageBitmap())
        }

        LaunchedEffect(active.imageUrl, active.directBitmap) {
            val origUrl = active.imageUrl
            if (!origUrl.isNullOrBlank() && shownBitmap == null) {
                shownBitmap = loadImageBitmap(origUrl, context.cacheDir)
            }
            val hdUrl = upgradeToHighResUrl(origUrl)
            if (hdUrl != null) {
                loadImageBitmap(hdUrl, context.cacheDir)?.let { hdBmp ->
                    shownBitmap = hdBmp
                }
            }
        }

        var scale by remember(active) { mutableFloatStateOf(1f) }
        var offsetX by remember(active) { mutableFloatStateOf(0f) }
        var offsetY by remember(active) { mutableFloatStateOf(0f) }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xF2060609))
                .pointerInput(active) {
                    detectTapGestures(
                        onDoubleTap = {
                            if (scale > 1.05f) {
                                scale = 1f
                                offsetX = 0f
                                offsetY = 0f
                            } else {
                                scale = 2.2f
                            }
                        },
                        onTap = {
                            if (scale <= 1.05f) {
                                onDismiss()
                            } else {
                                scale = 1f
                                offsetX = 0f
                                offsetY = 0f
                            }
                        }
                    )
                }
        ) {
            // Subtle blurred ambient glow behind the artwork
            shownBitmap?.let { bmp ->
                Image(
                    bitmap = bmp,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxSize()
                        .blur(36.dp)
                        .alpha(0.32f)
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color(0xA6060609))
                )
            }

            // Zoomable HD artwork stage
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 20.dp, vertical = 96.dp)
                    .pointerInput(active) {
                        detectTransformGestures { _, pan, zoom, _ ->
                            val nextScale = (scale * zoom).coerceIn(1f, 3.5f)
                            scale = nextScale
                            if (nextScale > 1.02f) {
                                val maxPanX = size.width * (nextScale - 1f) * 0.45f
                                val maxPanY = size.height * (nextScale - 1f) * 0.45f
                                offsetX = (offsetX + pan.x).coerceIn(-maxPanX, maxPanX)
                                offsetY = (offsetY + pan.y).coerceIn(-maxPanY, maxPanY)
                            } else {
                                offsetX = 0f
                                offsetY = 0f
                            }
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                val bmp = shownBitmap
                if (bmp != null) {
                    val corner = if (scale <= 1.02f) RoundedCornerShape(20.dp) else RoundedCornerShape(0.dp)
                    Image(
                        bitmap = bmp,
                        contentDescription = active.title,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(
                                ratio = (bmp.width.toFloat() / bmp.height.toFloat().coerceAtLeast(1f))
                                    .coerceIn(0.6f, 1.8f)
                            )
                            .graphicsLayer {
                                scaleX = scale
                                scaleY = scale
                                translationX = offsetX
                                translationY = offsetY
                            }
                            .clip(corner)
                            .border(
                                width = if (scale <= 1.02f) 1.dp else 0.dp,
                                color = Color.White.copy(alpha = 0.16f),
                                shape = corner
                            )
                    )
                }
            }

            // Top bar: type pill + Close button
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.TopCenter)
                    .statusBarsPadding()
                    .padding(horizontal = 18.dp, vertical = 14.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(Color.White.copy(alpha = 0.12f))
                        .border(1.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(50))
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Text(
                        text = if (active.isArtistPortrait) "Фото артиста" else "Обложка трека",
                        color = Color.White,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                }

                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.14f))
                        .clickable(onClick = onDismiss),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = AppIcons.Close,
                        contentDescription = "Закрыть",
                        tint = Color.White,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            // Bottom frosted metadata + Share bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(horizontal = 18.dp, vertical = 18.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .background(Color(0xD6121218))
                    .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(20.dp))
                    .clickable(enabled = false) {}
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = active.title,
                        color = Color.White,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (!active.subtitle.isNullOrBlank()) {
                        Text(
                            text = active.subtitle,
                            color = YandexColors.TextSecondary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                shownBitmap?.let { bmp ->
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(YandexColors.Yellow)
                            .clickable {
                                shareBitmapImage(context, bmp.asAndroidBitmap(), active.title)
                            }
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = AppIcons.Share,
                            contentDescription = "Поделиться",
                            tint = YandexColors.OnYellow,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Поделиться",
                            color = YandexColors.OnYellow,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }
                }
            }
        }
    }
}

private fun shareBitmapImage(context: Context, bmp: Bitmap, title: String) {
    runCatching {
        val dir = File(context.cacheDir, "shared_reports")
        if (!dir.exists()) dir.mkdirs()
        val outFile = File(dir, "artwork_share.png")
        FileOutputStream(outFile).use { stream ->
            bmp.compress(Bitmap.CompressFormat.PNG, 100, stream)
        }
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            outFile
        )
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = "image/png"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_TEXT, title)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(shareIntent, "Поделиться изображением")
        chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(chooser)
    }
}
