package com.aicattalk.core.designsystem.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

private val DarkScheme = darkColorScheme(
    primary = CatTalkColors.Violet300,
    onPrimary = Color(0xFF1B0A3D),
    primaryContainer = CatTalkColors.Violet700,
    onPrimaryContainer = CatTalkColors.Violet100,
    secondary = CatTalkColors.Blue300,
    onSecondary = Color(0xFF04203F),
    secondaryContainer = CatTalkColors.Blue700,
    onSecondaryContainer = CatTalkColors.Blue100,
    tertiary = CatTalkColors.Pink300,
    onTertiary = Color(0xFF3D0A26),
    tertiaryContainer = Color(0xFF8B1D5A),
    onTertiaryContainer = CatTalkColors.Pink100,
    background = CatTalkColors.Midnight900,
    onBackground = CatTalkColors.InkHigh,
    surface = CatTalkColors.Midnight850,
    onSurface = CatTalkColors.InkHigh,
    surfaceVariant = CatTalkColors.Midnight700,
    onSurfaceVariant = CatTalkColors.InkMedium,
    surfaceContainer = CatTalkColors.Midnight800,
    surfaceContainerHigh = CatTalkColors.Midnight700,
    surfaceContainerHighest = CatTalkColors.Midnight600,
    outline = CatTalkColors.Midnight500,
    outlineVariant = CatTalkColors.Midnight600,
    error = CatTalkColors.Danger,
    onError = Color(0xFF3B0A08),
    errorContainer = Color(0xFF6B1B15),
    onErrorContainer = Color(0xFFFFDAD5),
    inverseSurface = CatTalkColors.InkHigh,
    inverseOnSurface = CatTalkColors.Midnight900,
    inversePrimary = CatTalkColors.Violet500,
    scrim = Color(0xCC000000)
)

private val LightScheme = lightColorScheme(
    primary = CatTalkColors.Violet500,
    onPrimary = Color.White,
    primaryContainer = CatTalkColors.Violet100,
    onPrimaryContainer = CatTalkColors.Violet700,
    secondary = CatTalkColors.Blue500,
    onSecondary = Color.White,
    secondaryContainer = CatTalkColors.Blue100,
    onSecondaryContainer = CatTalkColors.Blue700,
    tertiary = CatTalkColors.Pink500,
    onTertiary = Color.White,
    tertiaryContainer = CatTalkColors.Pink100,
    onTertiaryContainer = Color(0xFF7A0C3F),
    background = Color(0xFFFCFAFF),
    onBackground = Color(0xFF1A1729),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF1A1729),
    surfaceVariant = Color(0xFFF1ECFB),
    onSurfaceVariant = Color(0xFF5B5470),
    outline = Color(0xFFCBC2E0),
    outlineVariant = Color(0xFFE4DDF3),
    error = Color(0xFFB3261E),
    onError = Color.White
)

/** Extra brand values that don't map to Material's scheme. */
data class CatTalkExtraColors(
    val heroGradient: Brush,
    val accentGradient: Brush,
    val cardGradient: Brush,
    val glowViolet: Color,
    val glowPink: Color,
    val online: Color,
    val offline: Color,
    val moodColors: Map<String, Color>
)

val LocalCatTalkColors = staticCompositionLocalOf<CatTalkExtraColors> {
    error("CatTalkExtraColors not provided")
}

private fun extraColors(isDark: Boolean): CatTalkExtraColors = CatTalkExtraColors(
    heroGradient = Brush.linearGradient(
        listOf(
            if (isDark) Color(0xFF2A1A5E) else CatTalkColors.Violet100,
            if (isDark) Color(0xFF16234D) else CatTalkColors.Blue100,
            if (isDark) Color(0xFF3A1230) else CatTalkColors.Pink100
        )
    ),
    accentGradient = Brush.horizontalGradient(
        listOf(CatTalkColors.Violet400, CatTalkColors.Blue400, CatTalkColors.Pink400)
    ),
    cardGradient = Brush.verticalGradient(
        listOf(
            if (isDark) Color(0xFF1C1834) else Color.White,
            if (isDark) Color(0xFF141126) else Color(0xFFF7F3FF)
        )
    ),
    glowViolet = CatTalkColors.Violet400.copy(alpha = if (isDark) 0.55f else 0.28f),
    glowPink = CatTalkColors.Pink400.copy(alpha = if (isDark) 0.42f else 0.22f),
    online = CatTalkColors.Mint400,
    offline = CatTalkColors.Amber500,
    moodColors = mapOf(
        "relaxed" to CatTalkColors.Mint400,
        "interested" to CatTalkColors.Blue400,
        "attention" to CatTalkColors.Violet400,
        "excited" to CatTalkColors.Pink400,
        "hungry" to CatTalkColors.Amber500,
        "playful" to CatTalkColors.Pink300,
        "fearful" to CatTalkColors.Coral400,
        "irritated" to CatTalkColors.Coral400,
        "defensive" to CatTalkColors.Coral400,
        "discomfort" to CatTalkColors.Amber500,
        "unknown" to CatTalkColors.InkLow
    )
)

@Composable
fun CatTalkTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val scheme = if (darkTheme) DarkScheme else LightScheme
    val extras = extraColors(darkTheme)
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val activity = view.context as? Activity ?: return@SideEffect
            val window = activity.window
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = !darkTheme
                isAppearanceLightNavigationBars = !darkTheme
            }
        }
    }
    CompositionLocalProvider(LocalCatTalkColors provides extras) {
        MaterialTheme(
            colorScheme = scheme,
            typography = CatTalkTypography,
            shapes = CatTalkShapes,
            content = content
        )
    }
}
