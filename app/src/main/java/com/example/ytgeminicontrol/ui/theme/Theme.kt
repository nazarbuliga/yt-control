package com.example.ytgeminicontrol.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.example.ytgeminicontrol.domain.model.AppThemeMode

@Immutable
data class FocusTubeColors(
    val canvas: Color,
    val surface: Color,
    val surfaceMuted: Color,
    val surfaceSubtle: Color,
    val border: Color,
    val borderStrong: Color,
    val inkPrimary: Color,
    val inkSecondary: Color,
    val inkTertiary: Color,
    val accent: Color,
    val onAccent: Color,
    val positiveBg: Color,
    val positiveFg: Color,
    val neutralWarnBg: Color,
    val neutralWarnFg: Color,
    val negativeBg: Color,
    val negativeFg: Color,
    val isDark: Boolean
)

val LightFocusTubeColors = FocusTubeColors(
    canvas = Color(0xFFF6F6F7),
    surface = Color(0xFFFFFFFF),
    surfaceMuted = Color(0xFFEEEEF1),
    surfaceSubtle = Color(0xFFF9F9FA),
    border = Color(0xFFE4E5E9),
    borderStrong = Color(0xFFD1D3DA),
    inkPrimary = Color(0xFF18181B),
    inkSecondary = Color(0xFF555963),
    inkTertiary = Color(0xFF6B707B), // WCAG AA >= 4.9:1 on #FFFFFF
    accent = Color(0xFF232429),
    onAccent = Color.White,
    positiveBg = Color(0xFFEDF6F0),
    positiveFg = Color(0xFF1E5C3B),
    neutralWarnBg = Color(0xFFF7F2E8),
    neutralWarnFg = Color(0xFF704D18),
    negativeBg = Color(0xFFFAF0F0),
    negativeFg = Color(0xFF8A2E2E),
    isDark = false
)

val DarkFocusTubeColors = FocusTubeColors(
    canvas = Color(0xFF0F1115),
    surface = Color(0xFF171A21),
    surfaceMuted = Color(0xFF222630),
    surfaceSubtle = Color(0xFF1C2029),
    border = Color(0xFF2A2F3A),
    borderStrong = Color(0xFF3A4150),
    inkPrimary = Color(0xFFF3F4F6),
    inkSecondary = Color(0xFFB4BAC5),
    inkTertiary = Color(0xFF8E96A4),
    accent = Color(0xFFE5E7EB),
    onAccent = Color(0xFF111318),
    positiveBg = Color(0xFF14291E),
    positiveFg = Color(0xFF6EE7A0),
    neutralWarnBg = Color(0xFF2D2514),
    neutralWarnFg = Color(0xFFFCD34D),
    negativeBg = Color(0xFF31191B),
    negativeFg = Color(0xFFFCA5A5),
    isDark = true
)

private val LocalFocusTubeColors = staticCompositionLocalOf { LightFocusTubeColors }

object MinimalPalette {
    val Canvas: Color
        @Composable @ReadOnlyComposable get() = LocalFocusTubeColors.current.canvas
    val Surface: Color
        @Composable @ReadOnlyComposable get() = LocalFocusTubeColors.current.surface
    val SurfaceMuted: Color
        @Composable @ReadOnlyComposable get() = LocalFocusTubeColors.current.surfaceMuted
    val SurfaceSubtle: Color
        @Composable @ReadOnlyComposable get() = LocalFocusTubeColors.current.surfaceSubtle
    val Border: Color
        @Composable @ReadOnlyComposable get() = LocalFocusTubeColors.current.border
    val BorderStrong: Color
        @Composable @ReadOnlyComposable get() = LocalFocusTubeColors.current.borderStrong
    val InkPrimary: Color
        @Composable @ReadOnlyComposable get() = LocalFocusTubeColors.current.inkPrimary
    val InkSecondary: Color
        @Composable @ReadOnlyComposable get() = LocalFocusTubeColors.current.inkSecondary
    val InkTertiary: Color
        @Composable @ReadOnlyComposable get() = LocalFocusTubeColors.current.inkTertiary
    val AccentDark: Color
        @Composable @ReadOnlyComposable get() = LocalFocusTubeColors.current.accent
    val OnAccent: Color
        @Composable @ReadOnlyComposable get() = LocalFocusTubeColors.current.onAccent

    val PositiveBg: Color
        @Composable @ReadOnlyComposable get() = LocalFocusTubeColors.current.positiveBg
    val PositiveFg: Color
        @Composable @ReadOnlyComposable get() = LocalFocusTubeColors.current.positiveFg
    val NeutralWarnBg: Color
        @Composable @ReadOnlyComposable get() = LocalFocusTubeColors.current.neutralWarnBg
    val NeutralWarnFg: Color
        @Composable @ReadOnlyComposable get() = LocalFocusTubeColors.current.neutralWarnFg
    val NegativeBg: Color
        @Composable @ReadOnlyComposable get() = LocalFocusTubeColors.current.negativeBg
    val NegativeFg: Color
        @Composable @ReadOnlyComposable get() = LocalFocusTubeColors.current.negativeFg
}

private val MinimalLightColorScheme = lightColorScheme(
    primary = LightFocusTubeColors.accent,
    onPrimary = LightFocusTubeColors.onAccent,
    primaryContainer = LightFocusTubeColors.surfaceMuted,
    onPrimaryContainer = LightFocusTubeColors.inkPrimary,
    secondary = LightFocusTubeColors.inkSecondary,
    onSecondary = Color.White,
    secondaryContainer = LightFocusTubeColors.surfaceMuted,
    onSecondaryContainer = LightFocusTubeColors.inkPrimary,
    background = LightFocusTubeColors.canvas,
    onBackground = LightFocusTubeColors.inkPrimary,
    surface = LightFocusTubeColors.surface,
    onSurface = LightFocusTubeColors.inkPrimary,
    surfaceVariant = LightFocusTubeColors.surfaceMuted,
    onSurfaceVariant = LightFocusTubeColors.inkSecondary,
    outline = LightFocusTubeColors.borderStrong,
    outlineVariant = LightFocusTubeColors.border,
    error = LightFocusTubeColors.negativeFg,
    onError = Color.White,
    errorContainer = LightFocusTubeColors.negativeBg,
    onErrorContainer = LightFocusTubeColors.negativeFg
)

private val MinimalDarkColorScheme = darkColorScheme(
    primary = DarkFocusTubeColors.accent,
    onPrimary = DarkFocusTubeColors.onAccent,
    primaryContainer = DarkFocusTubeColors.surfaceMuted,
    onPrimaryContainer = DarkFocusTubeColors.inkPrimary,
    secondary = DarkFocusTubeColors.inkSecondary,
    onSecondary = DarkFocusTubeColors.onAccent,
    secondaryContainer = DarkFocusTubeColors.surfaceMuted,
    onSecondaryContainer = DarkFocusTubeColors.inkPrimary,
    background = DarkFocusTubeColors.canvas,
    onBackground = DarkFocusTubeColors.inkPrimary,
    surface = DarkFocusTubeColors.surface,
    onSurface = DarkFocusTubeColors.inkPrimary,
    surfaceVariant = DarkFocusTubeColors.surfaceMuted,
    onSurfaceVariant = DarkFocusTubeColors.inkSecondary,
    outline = DarkFocusTubeColors.borderStrong,
    outlineVariant = DarkFocusTubeColors.border,
    error = DarkFocusTubeColors.negativeFg,
    onError = DarkFocusTubeColors.onAccent,
    errorContainer = DarkFocusTubeColors.negativeBg,
    onErrorContainer = DarkFocusTubeColors.negativeFg
)

private val MinimalTypography = Typography(
    headlineSmall = TextStyle(
        fontWeight = FontWeight.SemiBold,
        fontSize = 22.sp,
        lineHeight = 28.sp,
        letterSpacing = (-0.3).sp
    ),
    titleMedium = TextStyle(
        fontWeight = FontWeight.SemiBold,
        fontSize = 15.sp,
        lineHeight = 21.sp,
        letterSpacing = (-0.1).sp
    ),
    titleSmall = TextStyle(
        fontWeight = FontWeight.Medium,
        fontSize = 13.sp,
        lineHeight = 18.sp
    ),
    bodyMedium = TextStyle(
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp
    ),
    bodySmall = TextStyle(
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 17.sp
    ),
    labelMedium = TextStyle(
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 16.sp
    ),
    labelSmall = TextStyle(
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 14.sp
    )
)

@Composable
fun resolveIsDarkTheme(themeMode: AppThemeMode): Boolean = when (themeMode) {
    AppThemeMode.SYSTEM -> isSystemInDarkTheme()
    AppThemeMode.LIGHT -> false
    AppThemeMode.DARK -> true
}

@Composable
fun FocusTubeTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val palette = if (darkTheme) DarkFocusTubeColors else LightFocusTubeColors
    val colorScheme = if (darkTheme) MinimalDarkColorScheme else MinimalLightColorScheme

    CompositionLocalProvider(LocalFocusTubeColors provides palette) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = MinimalTypography,
            content = content
        )
    }
}
