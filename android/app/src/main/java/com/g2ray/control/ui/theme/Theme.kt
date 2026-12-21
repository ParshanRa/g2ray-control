package com.g2ray.control.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

// Cosmic Indigo (Disconnected & Connecting)
val CosmicTop = Color(0xFF0E102B)
val CosmicMid = Color(0xFF181A3D)
val CosmicBottom = Color(0xFF131533)
val ConnectingTop = Color(0xFF13142F)
val ConnectingMid = Color(0xFF262344)
val ConnectingBottom = Color(0xFF1A1B3A)

// Warm Golden-Champagne (Connected / Protected — full-screen warm glow)
val ChampagneTop = Color(0xFF33261E)
val ChampagneMid = Color(0xFF5A4537)
val ChampagneBottom = Color(0xFF7B614C)

// 3D Celestial Sphere Gradients
val OrbIndigoHighlight = Color(0xFFF3F6FF)
val OrbIndigoLight = Color(0xFFC5CEF6)
val OrbIndigoMid = Color(0xFF7B87CC)
val OrbIndigoDark = Color(0xFF3E4892)

val OrbConnectingLight = Color(0xFFEDEFFF)
val OrbConnectingMid = Color(0xFF9EA6CB)
val OrbConnectingDark = Color(0xFF5D6388)

val OrbGoldHighlight = Color(0xFFFFFBF2)
val OrbGoldLight = Color(0xFFFBE4C4)
val OrbGoldMid = Color(0xFFD9AE83)
val OrbGoldDark = Color(0xFFA07552)

// Frosted Glass Surfaces & Warm Connected Surfaces
val FrostedCard = Color(0x26FFFFFF)
val FrostedCardStrong = Color(0xFF1E2042)
val FrostedBorder = Color(0x30FFFFFF)
val WarmSheetBg = Color(0xFF2B211C)
val WarmCardBg = Color(0xFF3A2C24)
val WarmBorder = Color(0x40F5C78E)

val PeriwinkleText = Color(0xFFA5B4FC)
val GoldText = Color(0xFFF5C78E)

val GlassSurface = Color(0xFF191B3A)
val GlassSurfaceElevated = Color(0xFF24274E)
val GlassBorder = Color(0x33FFFFFF)
val Emerald = Color(0xFF10B981)
val CyanAccent = Color(0xFF9FB4FF)
val VioletAccent = Color(0xFFB5A8FF)
val AmberWarn = Color(0xFFF5C78E)
val CoralRed = Color(0xFFFB7185)
val TextPrimary = Color(0xFFF8FAFC)
val TextSecondary = Color(0xFFB3B8D4)

fun sheetBg(isConnected: Boolean): Color = if (isConnected) WarmSheetBg else FrostedCardStrong
fun cardElevatedBg(isConnected: Boolean): Color = if (isConnected) WarmCardBg else GlassSurfaceElevated
fun borderTone(isConnected: Boolean): Color = if (isConnected) WarmBorder else FrostedBorder
fun accentTone(isConnected: Boolean): Color = if (isConnected) GoldText else PeriwinkleText

private val DarkColorScheme = darkColorScheme(
    primary = PeriwinkleText,
    onPrimary = Color(0xFF0E102B),
    secondary = GoldText,
    onSecondary = Color(0xFF241B14),
    tertiary = VioletAccent,
    background = CosmicTop,
    onBackground = TextPrimary,
    surface = GlassSurface,
    onSurface = TextPrimary,
    surfaceVariant = GlassSurfaceElevated,
    onSurfaceVariant = TextSecondary,
    error = CoralRed,
    onError = Color.White,
    outline = FrostedBorder
)

@Composable
fun G2RayTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = DarkColorScheme,
        content = content
    )
}
