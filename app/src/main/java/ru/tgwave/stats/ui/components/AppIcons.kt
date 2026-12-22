package ru.tgwave.stats.ui.components

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

object AppIcons {

    val Wave: ImageVector by lazy {
        ImageVector.Builder(
            name = "Wave",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            // Central radio node (outlined)
            path(
                stroke = SolidColor(Color.White),
                strokeLineWidth = 1.85f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(12f, 9.7f)
                curveTo(13.27f, 9.7f, 14.3f, 10.73f, 14.3f, 12f)
                curveTo(14.3f, 13.27f, 13.27f, 14.3f, 12f, 14.3f)
                curveTo(10.73f, 14.3f, 9.7f, 13.27f, 9.7f, 12f)
                curveTo(9.7f, 10.73f, 10.73f, 9.7f, 12f, 9.7f)
                close()
                // Inner symmetric audio arcs
                moveTo(8.1f, 8.6f)
                curveTo(6.3f, 10.4f, 6.3f, 13.6f, 8.1f, 15.4f)
                moveTo(15.9f, 8.6f)
                curveTo(17.7f, 10.4f, 17.7f, 13.6f, 15.9f, 15.4f)
                // Outer symmetric audio arcs
                moveTo(4.9f, 5.8f)
                curveTo(1.9f, 9.0f, 1.9f, 15.0f, 4.9f, 18.2f)
                moveTo(19.1f, 5.8f)
                curveTo(22.1f, 9.0f, 22.1f, 15.0f, 19.1f, 18.2f)
            }
        }.build()
    }

    val WaveFilled: ImageVector by lazy {
        ImageVector.Builder(
            name = "WaveFilled",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            path(fill = SolidColor(Color.White)) {
                moveTo(12f, 9.1f)
                curveTo(13.6f, 9.1f, 14.9f, 10.4f, 14.9f, 12f)
                curveTo(14.9f, 13.6f, 13.6f, 14.9f, 12f, 14.9f)
                curveTo(10.4f, 14.9f, 9.1f, 13.6f, 9.1f, 12f)
                curveTo(9.1f, 10.4f, 10.4f, 9.1f, 12f, 9.1f)
                close()
            }
            path(
                stroke = SolidColor(Color.White),
                strokeLineWidth = 2.2f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(8.1f, 8.6f)
                curveTo(6.3f, 10.4f, 6.3f, 13.6f, 8.1f, 15.4f)
                moveTo(15.9f, 8.6f)
                curveTo(17.7f, 10.4f, 17.7f, 13.6f, 15.9f, 15.4f)
                moveTo(4.9f, 5.8f)
                curveTo(1.9f, 9.0f, 1.9f, 15.0f, 4.9f, 18.2f)
                moveTo(19.1f, 5.8f)
                curveTo(22.1f, 9.0f, 22.1f, 15.0f, 19.1f, 18.2f)
            }
        }.build()
    }

    val Chart: ImageVector by lazy {
        ImageVector.Builder(
            name = "Chart",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            path(
                stroke = SolidColor(Color.White),
                strokeLineWidth = 1.85f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                // Left podium bar (medium)
                moveTo(4.8f, 11.2f)
                curveTo(4.8f, 10.4f, 5.4f, 9.8f, 6.2f, 9.8f)
                lineTo(7.4f, 9.8f)
                curveTo(8.2f, 9.8f, 8.8f, 10.4f, 8.8f, 11.2f)
                lineTo(8.8f, 18.4f)
                curveTo(8.8f, 19.2f, 8.2f, 19.8f, 7.4f, 19.8f)
                lineTo(6.2f, 19.8f)
                curveTo(5.4f, 19.8f, 4.8f, 19.2f, 4.8f, 18.4f)
                close()
                // Center podium bar (tallest)
                moveTo(10.0f, 5.6f)
                curveTo(10.0f, 4.8f, 10.6f, 4.2f, 11.4f, 4.2f)
                lineTo(12.6f, 4.2f)
                curveTo(13.4f, 4.2f, 14.0f, 4.8f, 14.0f, 5.6f)
                lineTo(14.0f, 18.4f)
                curveTo(14.0f, 19.2f, 13.4f, 19.8f, 12.6f, 19.8f)
                lineTo(11.4f, 19.8f)
                curveTo(10.6f, 19.8f, 10.0f, 19.2f, 10.0f, 18.4f)
                close()
                // Right podium bar (lower)
                moveTo(15.2f, 13.2f)
                curveTo(15.2f, 12.4f, 15.8f, 11.8f, 16.6f, 11.8f)
                lineTo(17.8f, 11.8f)
                curveTo(18.6f, 11.8f, 19.2f, 12.4f, 19.2f, 13.2f)
                lineTo(19.2f, 18.4f)
                curveTo(19.2f, 19.2f, 18.6f, 19.8f, 17.8f, 19.8f)
                lineTo(16.6f, 19.8f)
                curveTo(15.8f, 19.8f, 15.2f, 19.2f, 15.2f, 18.4f)
                close()
            }
        }.build()
    }

    val ChartFilled: ImageVector by lazy {
        ImageVector.Builder(
            name = "ChartFilled",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            path(fill = SolidColor(Color.White)) {
                moveTo(4.6f, 11.1f)
                curveTo(4.6f, 10.2f, 5.3f, 9.5f, 6.2f, 9.5f)
                lineTo(7.4f, 9.5f)
                curveTo(8.3f, 9.5f, 9.0f, 10.2f, 9.0f, 11.1f)
                lineTo(9.0f, 18.5f)
                curveTo(9.0f, 19.4f, 8.3f, 20.1f, 7.4f, 20.1f)
                lineTo(6.2f, 20.1f)
                curveTo(5.3f, 20.1f, 4.6f, 19.4f, 4.6f, 18.5f)
                close()
                moveTo(9.8f, 5.5f)
                curveTo(9.8f, 4.6f, 10.5f, 3.9f, 11.4f, 3.9f)
                lineTo(12.6f, 3.9f)
                curveTo(13.5f, 3.9f, 14.2f, 4.6f, 14.2f, 5.5f)
                lineTo(14.2f, 18.5f)
                curveTo(14.2f, 19.4f, 13.5f, 20.1f, 12.6f, 20.1f)
                lineTo(11.4f, 20.1f)
                curveTo(10.5f, 20.1f, 9.8f, 19.4f, 9.8f, 18.5f)
                close()
                moveTo(15.0f, 13.1f)
                curveTo(15.0f, 12.2f, 15.7f, 11.5f, 16.6f, 11.5f)
                lineTo(17.8f, 11.5f)
                curveTo(18.7f, 11.5f, 19.4f, 12.2f, 19.4f, 13.1f)
                lineTo(19.4f, 18.5f)
                curveTo(19.4f, 19.4f, 18.7f, 20.1f, 17.8f, 20.1f)
                lineTo(16.6f, 20.1f)
                curveTo(15.7f, 20.1f, 15.0f, 19.4f, 15.0f, 18.5f)
                close()
            }
        }.build()
    }

    val Tastes: ImageVector by lazy {
        ImageVector.Builder(
            name = "Tastes",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            path(
                stroke = SolidColor(Color.White),
                strokeLineWidth = 1.85f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(12f, 19.9f)
                curveTo(12f, 19.9f, 4.1f, 15.1f, 3.6f, 9.7f)
                curveTo(3.2f, 6.4f, 5.6f, 4.2f, 8.4f, 4.4f)
                curveTo(10.1f, 4.5f, 11.4f, 5.5f, 12f, 6.7f)
                curveTo(12.6f, 5.5f, 13.9f, 4.5f, 15.6f, 4.4f)
                curveTo(18.4f, 4.2f, 20.8f, 6.4f, 20.4f, 9.7f)
                curveTo(19.9f, 15.1f, 12f, 19.9f, 12f, 19.9f)
                close()
            }
        }.build()
    }

    val TastesFilled: ImageVector by lazy {
        ImageVector.Builder(
            name = "TastesFilled",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            path(fill = SolidColor(Color.White)) {
                moveTo(12f, 20.3f)
                curveTo(12f, 20.3f, 3.8f, 15.3f, 3.3f, 9.6f)
                curveTo(2.9f, 6.2f, 5.4f, 3.9f, 8.3f, 4.1f)
                curveTo(10.1f, 4.2f, 11.4f, 5.2f, 12f, 6.5f)
                curveTo(12.6f, 5.2f, 13.9f, 4.2f, 15.7f, 4.1f)
                curveTo(18.6f, 3.9f, 21.1f, 6.2f, 20.7f, 9.6f)
                curveTo(20.2f, 15.3f, 12f, 20.3f, 12f, 20.3f)
                close()
            }
        }.build()
    }

    val Settings: ImageVector by lazy {
        ImageVector.Builder(
            name = "Settings",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            path(
                stroke = SolidColor(Color.White),
                strokeLineWidth = 2.0f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(4f, 7f); lineTo(20f, 7f)
                moveTo(4f, 17f); lineTo(20f, 17f)
                moveTo(9f, 4f); lineTo(9f, 10f)
                moveTo(15f, 14f); lineTo(15f, 20f)
            }
        }.build()
    }

    val Play: ImageVector by lazy {
        ImageVector.Builder(
            name = "Play",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            path(fill = SolidColor(Color.White)) {
                moveTo(7f, 5f); lineTo(19f, 12f); lineTo(7f, 19f); close()
            }
        }.build()
    }

    val Share: ImageVector by lazy {
        ImageVector.Builder(
            name = "Share",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            path(
                stroke = SolidColor(Color.White),
                strokeLineWidth = 2.1f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(16f, 6f); lineTo(12f, 2f); lineTo(8f, 6f)
                moveTo(12f, 2f); lineTo(12f, 15f)
                moveTo(5f, 12f); lineTo(5f, 20f); lineTo(19f, 20f); lineTo(19f, 12f)
            }
        }.build()
    }

    val Check: ImageVector by lazy {
        ImageVector.Builder(
            name = "Check",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            path(
                stroke = SolidColor(Color.White),
                strokeLineWidth = 2.4f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(5f, 12.5f); lineTo(9.5f, 17f); lineTo(19f, 7f)
            }
        }.build()
    }

    val Close: ImageVector by lazy {
        ImageVector.Builder(
            name = "Close",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            path(
                stroke = SolidColor(Color.White),
                strokeLineWidth = 2.2f,
                strokeLineCap = StrokeCap.Round
            ) {
                moveTo(6f, 6f); lineTo(18f, 18f)
                moveTo(18f, 6f); lineTo(6f, 18f)
            }
        }.build()
    }

    val Back: ImageVector by lazy {
        ImageVector.Builder(
            name = "Back",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            path(
                stroke = SolidColor(Color.White),
                strokeLineWidth = 2.2f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(15f, 5f); lineTo(8f, 12f); lineTo(15f, 19f)
            }
        }.build()
    }

    val Warning: ImageVector by lazy {
        ImageVector.Builder(
            name = "Warning",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            path(
                stroke = SolidColor(Color.White),
                strokeLineWidth = 2.1f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(12f, 3f); lineTo(21f, 19f); lineTo(3f, 19f); close()
                moveTo(12f, 9f); lineTo(12f, 13.5f)
                moveTo(12f, 16.5f); lineTo(12.01f, 16.5f)
            }
        }.build()
    }
}
