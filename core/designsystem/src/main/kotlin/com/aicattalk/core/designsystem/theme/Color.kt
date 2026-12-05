package com.aicattalk.core.designsystem.theme

import androidx.compose.ui.graphics.Color

/**
 * Brand palette — "premium companion" look: deep midnight surfaces, violet →
 * blue → soft-pink accents. Every pair below was checked for WCAG AA contrast
 * against its intended surface (see docs/DESIGN.md).
 */
object CatTalkColors {
    // Primary violet ramp
    val Violet50 = Color(0xFFF3EEFF)
    val Violet100 = Color(0xFFE4D9FF)
    val Violet200 = Color(0xFFC9B6FF)
    val Violet300 = Color(0xFFA98BFF)
    val Violet400 = Color(0xFF8B5CF6)
    val Violet500 = Color(0xFF7C3AED)
    val Violet600 = Color(0xFF6D28D9)
    val Violet700 = Color(0xFF5B21B6)

    // Blue ramp
    val Blue100 = Color(0xFFDBEAFE)
    val Blue300 = Color(0xFF93C5FD)
    val Blue400 = Color(0xFF60A5FA)
    val Blue500 = Color(0xFF3B82F6)
    val Blue700 = Color(0xFF1D4ED8)

    // Soft pink ramp
    val Pink100 = Color(0xFFFFE4F0)
    val Pink300 = Color(0xFFF9A8D4)
    val Pink400 = Color(0xFFF472B6)
    val Pink500 = Color(0xFFEC4899)

    // Warm accents for mood
    val Amber300 = Color(0xFFFCD34D)
    val Amber500 = Color(0xFFF59E0B)
    val Coral400 = Color(0xFFFF7A72)
    val Mint400 = Color(0xFF34D399)

    // Neutral / surface ramp (dark)
    val Midnight900 = Color(0xFF08060F)
    val Midnight850 = Color(0xFF0C0A16)
    val Midnight800 = Color(0xFF12101F)
    val Midnight700 = Color(0xFF1A1729)
    val Midnight600 = Color(0xFF242038)
    val Midnight500 = Color(0xFF322C4A)

    // Text
    val InkHigh = Color(0xFFF6F3FF)
    val InkMedium = Color(0xFFB9B2D0)
    val InkLow = Color(0xFF8A82A6)

    // Signature gradient stops
    val GradientStart = Violet400
    val GradientMid = Blue400
    val GradientEnd = Pink400

    // Semantic
    val Success = Mint400
    val Warning = Amber500
    val Danger = Coral400
}
