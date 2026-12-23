package xyz.activityplus.android.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import xyz.activityplus.android.R

/** Metric colors, the same as activityplus.xyz and the Mac app. */
object Metric {
    val Cpu = Color(0xFF3E6BFF)
    val Memory = Color(0xFF8B5CF6)
    val Gpu = Color(0xFFE8508A)
    val Disk = Color(0xFFE09412)
    val Network = Color(0xFF10A7AD)
    val Energy = Color(0xFF26A862)
    val Heat = Color(0xFFE5484D)
    val Warn = Color(0xFFF2A33A)
}

/** Brand gradient of the icon: blue top left to violet bottom right. */
val BrandStart = Color(0xFF3E8BFF)
val BrandEnd = Color(0xFF9B5CF6)

/**
 * The gradient behind the white text of the verdict and weekly banners: the brand colours, opaque and
 * a little deeper, so white reads on both ends at 4.5:1 or better (the plain brand blue gave 3.9:1,
 * on the light theme with the old 90 % alpha only 3.0:1).
 */
internal val BannerStart = Color(0xFF2E68BF)
internal val BannerEnd = Color(0xFF8C53DD)
val BannerBrush = Brush.linearGradient(listOf(BannerStart, BannerEnd))

/** Primary on the light theme: the Cpu blue is 4.4:1 on white, which is short for button text; this is 5.4:1. */
internal val LightPrimary = Color(0xFF335DEB)

/** What is selected (navigation, time range): a tint of the primary colour and the text on it. */
internal val LightSelected = Color(0xFFDAE3FF)
internal val LightOnSelected = Color(0xFF2443B8)
internal val DarkSelected = Color(0xFF2E3A78)
internal val DarkOnSelected = Color(0xFFCBD5FF)

/** Primary on the dark theme, and the text on a filled button or pill in it. */
internal val DarkPrimary = Color(0xFF6E8BFF)
internal val DarkOnPrimary = Color(0xFF0B0E22)

@Immutable
data class Surfaces(
    val background: Color,
    val card: Color,
    val cardRaised: Color,
    val line: Color,
    val muted: Color,
)

val LocalSurfaces = staticCompositionLocalOf {
    Surfaces(Color(0xFF0E1024), Color(0xFF1A1D36), Color(0xFF23274A), Color(0x1FFFFFFF), Color(0xFF9AA0BC))
}

internal val DarkSurfaces = Surfaces(
    background = Color(0xFF0E1024),
    card = Color(0xFF171A33),
    cardRaised = Color(0xFF22264A),
    line = Color(0x17FFFFFF),
    muted = Color(0xFF9AA0BC),
)

internal val LightSurfaces = Surfaces(
    background = Color(0xFFEDF0F6),
    card = Color(0xFFFFFFFF),
    cardRaised = Color(0xFFE2E7F1),
    line = Color(0x1715172B),
    muted = Color(0xFF555B75),
)

@OptIn(ExperimentalTextApi::class)
private fun bricolage(weight: Int) = Font(
    R.font.bricolage,
    weight = FontWeight(weight),
    variationSettings = FontVariation.Settings(FontVariation.weight(weight)),
)

val Display = FontFamily(bricolage(500), bricolage(600), bricolage(700), bricolage(800))

private fun typography(base: Typography = Typography()) = base.copy(
    displayLarge = base.displayLarge.copy(fontFamily = Display, fontWeight = FontWeight.Bold),
    displayMedium = base.displayMedium.copy(fontFamily = Display, fontWeight = FontWeight.Bold),
    displaySmall = base.displaySmall.copy(fontFamily = Display, fontWeight = FontWeight.Bold),
    headlineLarge = base.headlineLarge.copy(fontFamily = Display, fontWeight = FontWeight.Bold),
    headlineMedium = base.headlineMedium.copy(fontFamily = Display, fontWeight = FontWeight.Bold),
    headlineSmall = base.headlineSmall.copy(fontFamily = Display, fontWeight = FontWeight.SemiBold),
    titleLarge = base.titleLarge.copy(fontFamily = Display, fontWeight = FontWeight.SemiBold),
)

/** Big numbers on cards: "30%", "27.7 GB". */
val ValueStyle = TextStyle(fontFamily = Display, fontWeight = FontWeight.Bold, fontSize = 30.sp, lineHeight = 34.sp, fontFeatureSettings = "tnum")

@Composable
fun ActivityPlusTheme(dark: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    val surfaces = if (dark) DarkSurfaces else LightSurfaces
    val scheme = if (dark) {
        darkColorScheme(
            primary = DarkPrimary,
            onPrimary = DarkOnPrimary,
            primaryContainer = DarkSelected,
            onPrimaryContainer = DarkOnSelected,
            secondaryContainer = DarkSelected,
            onSecondaryContainer = DarkOnSelected,
            secondary = Metric.Memory,
            background = surfaces.background,
            surface = surfaces.background,
            surfaceContainer = surfaces.card,
            surfaceContainerHigh = surfaces.cardRaised,
            onBackground = Color(0xFFF2F3FA),
            onSurface = Color(0xFFF2F3FA),
            onSurfaceVariant = surfaces.muted,
            outlineVariant = surfaces.line,
        )
    } else {
        lightColorScheme(
            primary = LightPrimary,
            onPrimary = Color.White,
            primaryContainer = LightSelected,
            onPrimaryContainer = LightOnSelected,
            secondaryContainer = LightSelected,
            onSecondaryContainer = LightOnSelected,
            secondary = Metric.Memory,
            background = surfaces.background,
            surface = surfaces.background,
            surfaceContainer = surfaces.card,
            surfaceContainerHigh = surfaces.cardRaised,
            onBackground = Color(0xFF15172B),
            onSurface = Color(0xFF15172B),
            onSurfaceVariant = surfaces.muted,
            outlineVariant = surfaces.line,
        )
    }
    androidx.compose.runtime.CompositionLocalProvider(LocalSurfaces provides surfaces) {
        MaterialTheme(colorScheme = scheme, typography = typography(), content = content)
    }
}
