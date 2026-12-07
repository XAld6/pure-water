package com.water.pure.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

enum class ThemeMode { SYSTEM, LIGHT, DARK }

/** 苹果风格语义令牌集合，供全应用设计系统组件统一消费 */
@Immutable
data class AppleColors(
    val isDark: Boolean,
    val canvas: Color,
    val card: Color,
    val cardSecondary: Color,
    val fill: Color,
    val fillSecondary: Color,
    val separator: Color,
    val cardStroke: Color,
    val labelPrimary: Color,
    val labelSecondary: Color,
    val labelTertiary: Color,
    val accent: Color,
    val aqua: Color,
    val teal: Color,
    val indigo: Color,
    val green: Color,
    val orange: Color,
    val red: Color,
    val glassChrome: Color,
    val glassRimTop: Color,
    val glassRimBottom: Color,
    val walletStart: Color,
    val walletMid: Color,
    val walletEnd: Color,
    val onWallet: Color,
)

private val AppleLightTokens = AppleColors(
    isDark = false,
    canvas = appleCanvasLight,
    card = appleCardLight,
    cardSecondary = appleCardSecondaryLight,
    fill = appleFillLight,
    fillSecondary = appleFillSecondaryLight,
    separator = appleSeparatorLight,
    cardStroke = appleCardStrokeLight,
    labelPrimary = appleLabelPrimaryLight,
    labelSecondary = appleLabelSecondaryLight,
    labelTertiary = appleLabelTertiaryLight,
    accent = appleBlueLight,
    aqua = appleAquaLight,
    teal = appleTealLight,
    indigo = appleIndigoLight,
    green = appleGreenLight,
    orange = appleOrangeLight,
    red = appleRedLight,
    glassChrome = appleGlassChromeLight,
    glassRimTop = appleGlassRimTopLight,
    glassRimBottom = appleGlassRimBottomLight,
    walletStart = appleWalletStartLight,
    walletMid = appleWalletMidLight,
    walletEnd = appleWalletEndLight,
    onWallet = Color.White,
)

private val AppleDarkTokens = AppleColors(
    isDark = true,
    canvas = appleCanvasDark,
    card = appleCardDark,
    cardSecondary = appleCardSecondaryDark,
    fill = appleFillDark,
    fillSecondary = appleFillSecondaryDark,
    separator = appleSeparatorDark,
    cardStroke = appleCardStrokeDark,
    labelPrimary = appleLabelPrimaryDark,
    labelSecondary = appleLabelSecondaryDark,
    labelTertiary = appleLabelTertiaryDark,
    accent = appleBlueDark,
    aqua = appleAquaDark,
    teal = appleTealDark,
    indigo = appleIndigoDark,
    green = appleGreenDark,
    orange = appleOrangeDark,
    red = appleRedDark,
    glassChrome = appleGlassChromeDark,
    glassRimTop = appleGlassRimTopDark,
    glassRimBottom = appleGlassRimBottomDark,
    walletStart = appleWalletStartDark,
    walletMid = appleWalletMidDark,
    walletEnd = appleWalletEndDark,
    onWallet = Color.White,
)

val LocalAppleColors = staticCompositionLocalOf { AppleLightTokens }

private val MaterialLightScheme = lightColorScheme(
    primary = appleBlueLight,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFE5F1FF),
    onPrimaryContainer = Color(0xFF003B7A),
    secondary = appleAquaLight,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFE6F6FD),
    onSecondaryContainer = Color(0xFF0B465F),
    tertiary = appleIndigoLight,
    onTertiary = Color.White,
    error = appleRedLight,
    onError = Color.White,
    errorContainer = Color(0xFFFFE5E4),
    onErrorContainer = Color(0xFF7A140F),
    background = appleCanvasLight,
    onBackground = appleLabelPrimaryLight,
    surface = appleCardLight,
    onSurface = appleLabelPrimaryLight,
    surfaceVariant = appleCardSecondaryLight,
    onSurfaceVariant = appleLabelSecondaryLight,
    outline = appleLabelTertiaryLight,
    outlineVariant = appleSeparatorLight,
    surfaceContainerLowest = appleCardLight,
    surfaceContainerLow = appleCardLight,
    surfaceContainer = appleCardSecondaryLight,
    surfaceContainerHigh = Color(0xFFEAEAEF),
    surfaceContainerHighest = Color(0xFFE2E2E8),
)

private val MaterialDarkScheme = darkColorScheme(
    primary = appleBlueDark,
    onPrimary = Color.White,
    primaryContainer = Color(0xFF0A2E57),
    onPrimaryContainer = Color(0xFFCDE5FF),
    secondary = appleAquaDark,
    onSecondary = Color(0xFF002D3E),
    secondaryContainer = Color(0xFF103747),
    onSecondaryContainer = Color(0xFFC9EEFF),
    tertiary = appleIndigoDark,
    onTertiary = Color.White,
    error = appleRedDark,
    onError = Color.White,
    errorContainer = Color(0xFF4D1411),
    onErrorContainer = Color(0xFFFFD8D5),
    background = appleCanvasDark,
    onBackground = appleLabelPrimaryDark,
    surface = appleCardDark,
    onSurface = appleLabelPrimaryDark,
    surfaceVariant = appleCardSecondaryDark,
    onSurfaceVariant = appleLabelSecondaryDark,
    outline = appleLabelTertiaryDark,
    outlineVariant = appleSeparatorDark,
    surfaceContainerLowest = appleCanvasDark,
    surfaceContainerLow = appleCardDark,
    surfaceContainer = appleCardDark,
    surfaceContainerHigh = appleCardSecondaryDark,
    surfaceContainerHighest = Color(0xFF3A3A3C),
)

@Composable
fun PureWaterTheme(
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    content: @Composable () -> Unit,
) {
    val darkTheme = when (themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }

    val appleColors = if (darkTheme) AppleDarkTokens else AppleLightTokens
    val colorScheme = if (darkTheme) MaterialDarkScheme else MaterialLightScheme

    CompositionLocalProvider(LocalAppleColors provides appleColors) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = AppTypography,
            shapes = AppShapes,
            content = content,
        )
    }
}
