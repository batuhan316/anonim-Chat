package com.example.ui.theme

import androidx.compose.ui.graphics.Color

// Signature Obsidian Midnight & Luminous Teal Palette
val ObsidianBg = Color(0xFF0B0E14)
val ObsidianSurface = Color(0xFF121722)
val ObsidianSurfaceHigh = Color(0xFF1A2130)
val ObsidianSurfaceHighest = Color(0xFF232C3F)
val ObsidianOutline = Color(0xFF2B354A)
val ObsidianOutlineSubtle = Color(0xFF1F2737)

val LuminousTeal = Color(0xFF38D9C0)
val LuminousTealDark = Color(0xFF0B3A35)
val LuminousTealContainer = Color(0xFF123333)
val SoftIndigo = Color(0xFF7C8CFF)
val SoftIndigoContainer = Color(0xFF1F254A)
val WarmAmber = Color(0xFFFFB86C)
val SoftCoral = Color(0xFFFF6B81)
val CoralContainer = Color(0xFF3A1A22)

val InkPrimary = Color(0xFFEEF2F7)
val InkSecondary = Color(0xFFA0AEC0)
val InkTertiary = Color(0xFF6B7A90)

// Clean Light Companion Palette
val MistBg = Color(0xFFF5F7FB)
val MistSurface = Color(0xFFFFFFFF)
val MistSurfaceHigh = Color(0xFFEBEFF6)
val MistOutline = Color(0xFFD1D9E6)
val TealPrimaryLight = Color(0xFF0D8A7B)
val TealContainerLight = Color(0xFFD2F5EF)
val IndigoSecondaryLight = Color(0xFF4A5AE8)
val IndigoContainerLight = Color(0xFFE2E6FF)
val LightInkPrimary = Color(0xFF111827)
val LightInkSecondary = Color(0xFF4B5563)

// Curated Avatar Badge Hex Palette (matches firestore.rules hex validator ^#[0-9A-Fa-f]{6}$)
val AliasColorHexOptions = listOf(
    "#38D9C0", // Luminous Teal
    "#7C8CFF", // Soft Indigo
    "#FF6B81", // Soft Coral
    "#FFB86C", // Warm Amber
    "#5CC8FF", // Sky Pulse
    "#C084FC", // Electric Orchid
    "#4ADE80", // Mint Signal
    "#F472B6", // Rose Neon
)

fun parseHexColor(hex: String, fallback: Color = LuminousTeal): Color {
    return try {
        val clean = hex.removePrefix("#")
        if (clean.length == 6) {
            Color(("FF$clean").toLong(16))
        } else {
            fallback
        }
    } catch (_: Exception) {
        fallback
    }
}
