package com.focusguard.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

// Google Material 3 Clean Light Palette (inspired by Digital Wellbeing & Pixel Settings)
val BgLight = Color(0xFFF8F9FA)
val SurfaceWhite = Color(0xFFFFFFFF)
val SurfaceTint = Color(0xFFF1F3F4)
val BorderHairline = Color(0xFFE8EAED)
val BorderStrong = Color(0xFFDADCE0)

val GoogleBlue = Color(0xFF1A73E8)
val GoogleBlueSoft = Color(0xFFE8F0FE)
val GoogleGreen = Color(0xFF1E8E3E)
val GoogleGreenSoft = Color(0xFFE6F4EA)
val GoogleAmber = Color(0xFFB06000)
val GoogleAmberBar = Color(0xFFF9AB00)
val GoogleAmberSoft = Color(0xFFFEF7E0)
val GoogleRed = Color(0xFFD93025)
val GoogleRedSoft = Color(0xFFFCE8E6)

val TextPrimary = Color(0xFF202124)
val TextSecondary = Color(0xFF5F6368)
val TextTertiary = Color(0xFF80868B)

private val FocusGuardLightScheme = lightColorScheme(
    primary = GoogleBlue,
    onPrimary = Color.White,
    primaryContainer = GoogleBlueSoft,
    onPrimaryContainer = GoogleBlue,
    secondary = GoogleGreen,
    onSecondary = Color.White,
    secondaryContainer = GoogleGreenSoft,
    onSecondaryContainer = GoogleGreen,
    tertiary = GoogleAmber,
    onTertiary = Color.White,
    tertiaryContainer = GoogleAmberSoft,
    onTertiaryContainer = GoogleAmber,
    background = BgLight,
    onBackground = TextPrimary,
    surface = SurfaceWhite,
    onSurface = TextPrimary,
    surfaceVariant = SurfaceTint,
    onSurfaceVariant = TextSecondary,
    outline = BorderStrong,
    outlineVariant = BorderHairline,
    error = GoogleRed,
    onError = Color.White,
    errorContainer = GoogleRedSoft,
    onErrorContainer = GoogleRed
)

@Composable
fun FocusGuardTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = FocusGuardLightScheme,
        content = content
    )
}
