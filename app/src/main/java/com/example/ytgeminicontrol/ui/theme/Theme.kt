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
    val accentSoft: Color,
    val onAccent: Color,
    val positiveBg: Color,
    val positiveFg: Color,
    val neutralWarnBg: Color,
    val neutralWarnFg: Color,
    val negativeBg: Color,
    val negativeFg: Color,
    val ringTrack: Color,
    val ringActive: Color,
    val isDark: Boolean
)

// Calm wellness palette inspired by Headspace (warm sand/terracotta),
// Forest (grounding sage greens), Endel (low-glare evening charcoal), and Opal (restraint).
val LightFocusTubeColors = FocusTubeColors(
    canvas = Color(0xFFF7F3EE),
    surface = Color(0xFFFFFDFB),
    surfaceMuted = Color(0xFFEFE9E0),
    surfaceSubtle = Color(0xFFFAF6F1),
    border = Color(0xFFE5DDD2),
    borderStrong = Color(0xFFD4C9BA),
    inkPrimary = Color(0xFF2A2622),
    inkSecondary = Color(0xFF625A51),
    inkTertiary = Color(0xFF756C61), // WCAG AA >= 4.7:1 on #FFFDFB
    accent = Color(0xFFB5582C), // Warm terracotta (WCAG AA >= 4.7:1 with white)
    accentSoft = Color(0xFFF6E5DB),
    onAccent = Color(0xFFFFFFFF),
    positiveBg = Color(0xFFE6F0EA),
    positiveFg = Color(0xFF2C5E44),
    neutralWarnBg = Color(0xFFF7EFE1),
    neutralWarnFg = Color(0xFF7A561F),
    negativeBg = Color(0xFFF6E7E3),
    negativeFg = Color(0xFF8E3D2E),
    ringTrack = Color(0xFFEAE1D5),
    ringActive = Color(0xFF3F7356),
    isDark = false
)

val DarkFocusTubeColors = FocusTubeColors(
    canvas = Color(0xFF151311),
    surface = Color(0xFF1E1B18),
    surfaceMuted = Color(0xFF2A2622),
    surfaceSubtle = Color(0xFF24201C),
    border = Color(0xFF342F2A),
    borderStrong = Color(0xFF48413A),
    inkPrimary = Color(0xFFF4EFE9),
    inkSecondary = Color(0xFFBDB4A8),
    inkTertiary = Color(0xFF968C80),
    accent = Color(0xFFE08B5E),
    accentSoft = Color(0xFF332219),
    onAccent = Color(0xFF1A1410),
    positiveBg = Color(0xFF1B2C23),
    positiveFg = Color(0xFF7FC99E),
    neutralWarnBg = Color(0xFF2E2517),
    neutralWarnFg = Color(0xFFE6BE78),
    negativeBg = Color(0xFF311E1A),
    negativeFg = Color(0xFFE89B8B),
    ringTrack = Color(0xFF2E2924),
    ringActive = Color(0xFF6BB88D),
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
    val AccentSoft: Color
        @Composable @ReadOnlyComposable get() = LocalFocusTubeColors.current.accentSoft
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
    val RingTrack: Color
        @Composable @ReadOnlyComposable get() = LocalFocusTubeColors.current.ringTrack
    val RingActive: Color
        @Composable @ReadOnlyComposable get() = LocalFocusTubeColors.current.ringActive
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
