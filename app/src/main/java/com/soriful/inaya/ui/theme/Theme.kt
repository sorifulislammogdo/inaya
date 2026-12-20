// Inaya — Copyright 2026 Soriful Islam Mogdo (Mogdo Studio)
// Licensed under the Apache License, Version 2.0.
package com.soriful.inaya.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

val InayaBg = Color(0xFF14100E)
val InayaBgDeep = Color(0xFF0E0B0A)
val InayaPeach = Color(0xFFF2A65A)
val InayaPeachSoft = Color(0xFFFFC98F)
val InayaSage = Color(0xFF8FBF9F)
val InayaSurface = Color(0xFF221A18)
val InayaSurfaceHi = Color(0xFF2E2320)
val InayaOnSurface = Color(0xFFF7ECE4)
val InayaOnSurfaceDim = Color(0xFFCDBCB2)
val InayaGlass = Color(0x66141010)
val InayaError = Color(0xFFFFB4AB)
val InayaErrorContainer = Color(0xFF4A2320)

private val InayaColors = darkColorScheme(
    primary = InayaPeach,
    onPrimary = Color(0xFF2B1606),
    primaryContainer = Color(0xFF5A3A20),
    onPrimaryContainer = Color(0xFFFFDDBB),
    secondary = InayaSage,
    onSecondary = Color(0xFF0F2418),
    secondaryContainer = Color(0xFF2C4234),
    onSecondaryContainer = Color(0xFFCBE9D4),
    tertiary = Color(0xFFE9A8A0),
    onTertiary = Color(0xFF3B1113),
    background = InayaBg,
    onBackground = InayaOnSurface,
    surface = InayaBg,
    onSurface = InayaOnSurface,
    surfaceVariant = InayaSurfaceHi,
    onSurfaceVariant = InayaOnSurfaceDim,
    outline = Color(0xFF8C7A70),
    outlineVariant = Color(0xFF4B3D36),
    error = InayaError,
    onError = Color(0xFF690005),
    errorContainer = InayaErrorContainer,
    onErrorContainer = Color(0xFFFFDAD6),
    surfaceContainer = InayaSurface,
    surfaceContainerHigh = InayaSurfaceHi,
    surfaceContainerLow = Color(0xFF1A1412),
    surfaceContainerLowest = InayaBgDeep,
    surfaceContainerHighest = Color(0xFF372B27)
)

private val InayaTypography = Typography(
    headlineMedium = TextStyle(fontSize = 26.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.2.sp),
    titleLarge = TextStyle(fontSize = 20.sp, fontWeight = FontWeight.SemiBold),
    titleMedium = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.SemiBold),
    titleSmall = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.3.sp),
    bodyLarge = TextStyle(fontSize = 16.sp, lineHeight = 23.sp),
    bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 20.sp),
    bodySmall = TextStyle(fontSize = 12.sp, lineHeight = 17.sp),
    labelLarge = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.Medium),
    labelMedium = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.Medium, letterSpacing = 0.3.sp),
    labelSmall = TextStyle(fontSize = 11.sp, fontWeight = FontWeight.Medium, letterSpacing = 0.4.sp)
)

@Composable
fun InayaTheme(content: @Composable () -> Unit) {
    // Inaya always uses its warm dark glass theme so the avatar stage stays consistent.
    @Suppress("UNUSED_VARIABLE")
    val dark = isSystemInDarkTheme()
    MaterialTheme(
        colorScheme = InayaColors,
        typography = InayaTypography,
        content = content
    )
}
