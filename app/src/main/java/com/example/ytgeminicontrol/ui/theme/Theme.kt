package com.example.ytgeminicontrol.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

object MinimalPalette {
    val Canvas = Color(0xFFF6F6F7)
    val Surface = Color(0xFFFFFFFF)
    val SurfaceMuted = Color(0xFFEEEEF1)
    val SurfaceSubtle = Color(0xFFF9F9FA)
    val Border = Color(0xFFE4E5E9)
    val BorderStrong = Color(0xFFD1D3DA)
    val InkPrimary = Color(0xFF18181B)
    val InkSecondary = Color(0xFF555963)
    val InkTertiary = Color(0xFF6B707B) // WCAG AA >= 4.9:1 on #FFFFFF
    val AccentDark = Color(0xFF232429)

    // Desaturated semantic tints for light minimalist aesthetic
    val PositiveBg = Color(0xFFEDF6F0)
    val PositiveFg = Color(0xFF1E5C3B)
    val NeutralWarnBg = Color(0xFFF7F2E8)
    val NeutralWarnFg = Color(0xFF704D18)
    val NegativeBg = Color(0xFFFAF0F0)
    val NegativeFg = Color(0xFF8A2E2E)
}

private val MinimalLightColorScheme = lightColorScheme(
    primary = MinimalPalette.AccentDark,
    onPrimary = Color.White,
    primaryContainer = MinimalPalette.SurfaceMuted,
    onPrimaryContainer = MinimalPalette.InkPrimary,
    secondary = MinimalPalette.InkSecondary,
    onSecondary = Color.White,
    secondaryContainer = MinimalPalette.SurfaceMuted,
    onSecondaryContainer = MinimalPalette.InkPrimary,
    background = MinimalPalette.Canvas,
    onBackground = MinimalPalette.InkPrimary,
    surface = MinimalPalette.Surface,
    onSurface = MinimalPalette.InkPrimary,
    surfaceVariant = MinimalPalette.SurfaceMuted,
    onSurfaceVariant = MinimalPalette.InkSecondary,
    outline = MinimalPalette.BorderStrong,
    outlineVariant = MinimalPalette.Border,
    error = MinimalPalette.NegativeFg,
    onError = Color.White,
    errorContainer = MinimalPalette.NegativeBg,
    onErrorContainer = MinimalPalette.NegativeFg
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
fun FocusTubeTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = MinimalLightColorScheme,
        typography = MinimalTypography,
        content = content
    )
}
