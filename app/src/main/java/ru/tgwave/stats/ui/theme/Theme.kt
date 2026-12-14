package ru.tgwave.stats.ui.theme

import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import ru.tgwave.stats.R

object YandexColors {
    val Background = Color(0xFF000000)
    val Surface = Color(0xFF141416)
    val SurfaceElevated = Color(0xFF1E1E22)
    val SurfaceBorder = Color(0x14FFFFFF)
    val Divider = Color(0x14FFFFFF)
    val Yellow = Color(0xFFFFCC00)
    val YellowSoft = Color(0x28FFCC00)
    val WavePink = Color(0xFFFF3355)
    val WaveViolet = Color(0xFF7B61FF)
    val WaveCyan = Color(0xFF00D2FF)
    val WaveEmerald = Color(0xFF2ED573)
    val TextPrimary = Color(0xFFFFFFFF)
    val TextSecondary = Color(0xFF8E8E93)
    val TextMuted = Color(0xFF636366)
    val OnYellow = Color(0xFF000000)
    val Danger = Color(0xFFFF453A)
}

@OptIn(ExperimentalTextApi::class)
val TGWaveFontFamily: FontFamily = FontFamily(
    Font(
        resId = R.font.onest_variable,
        weight = FontWeight.Normal,
        variationSettings = FontVariation.Settings(FontVariation.weight(400))
    ),
    Font(
        resId = R.font.onest_variable,
        weight = FontWeight.Medium,
        variationSettings = FontVariation.Settings(FontVariation.weight(500))
    ),
    Font(
        resId = R.font.onest_variable,
        weight = FontWeight.SemiBold,
        variationSettings = FontVariation.Settings(FontVariation.weight(600))
    ),
    Font(
        resId = R.font.onest_variable,
        weight = FontWeight.Bold,
        variationSettings = FontVariation.Settings(FontVariation.weight(700))
    ),
    Font(
        resId = R.font.onest_variable,
        weight = FontWeight.ExtraBold,
        variationSettings = FontVariation.Settings(FontVariation.weight(800))
    ),
    Font(
        resId = R.font.onest_variable,
        weight = FontWeight.Black,
        variationSettings = FontVariation.Settings(FontVariation.weight(900))
    )
)

private val TGWaveDarkScheme = darkColorScheme(
    primary = YandexColors.Yellow,
    onPrimary = YandexColors.OnYellow,
    secondary = YandexColors.WaveViolet,
    onSecondary = Color.White,
    tertiary = YandexColors.WavePink,
    background = YandexColors.Background,
    onBackground = YandexColors.TextPrimary,
    surface = YandexColors.Surface,
    onSurface = YandexColors.TextPrimary,
    surfaceVariant = YandexColors.SurfaceElevated,
    onSurfaceVariant = YandexColors.TextSecondary,
    outline = YandexColors.Divider
)

private val TGWaveTypography = Typography(
    displaySmall = TextStyle(
        fontFamily = TGWaveFontFamily,
        fontSize = 30.sp,
        lineHeight = 36.sp,
        fontWeight = FontWeight.ExtraBold,
        letterSpacing = (-0.6).sp
    ),
    headlineMedium = TextStyle(
        fontFamily = TGWaveFontFamily,
        fontSize = 24.sp,
        lineHeight = 30.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = (-0.4).sp
    ),
    titleLarge = TextStyle(
        fontFamily = TGWaveFontFamily,
        fontSize = 19.sp,
        lineHeight = 24.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = (-0.2).sp
    ),
    titleMedium = TextStyle(
        fontFamily = TGWaveFontFamily,
        fontSize = 15.sp,
        lineHeight = 20.sp,
        fontWeight = FontWeight.SemiBold
    ),
    bodyLarge = TextStyle(
        fontFamily = TGWaveFontFamily,
        fontSize = 16.sp,
        lineHeight = 22.sp,
        fontWeight = FontWeight.Normal
    ),
    bodyMedium = TextStyle(
        fontFamily = TGWaveFontFamily,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        fontWeight = FontWeight.Normal
    ),
    bodySmall = TextStyle(
        fontFamily = TGWaveFontFamily,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        fontWeight = FontWeight.Normal
    ),
    labelLarge = TextStyle(
        fontFamily = TGWaveFontFamily,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        fontWeight = FontWeight.Bold
    ),
    labelMedium = TextStyle(
        fontFamily = TGWaveFontFamily,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        fontWeight = FontWeight.SemiBold
    ),
    labelSmall = TextStyle(
        fontFamily = TGWaveFontFamily,
        fontSize = 10.sp,
        lineHeight = 14.sp,
        fontWeight = FontWeight.Medium
    )
)

@Composable
fun TGWaveTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = TGWaveDarkScheme,
        typography = TGWaveTypography
    ) {
        CompositionLocalProvider(LocalTextStyle provides TGWaveTypography.bodyMedium) {
            content()
        }
    }
}
