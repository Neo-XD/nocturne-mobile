package com.nocturne.music.ui.squareglass

import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Color
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nocturne.music.data.settings.AppSettings

internal const val BarHighlightAlpha = 0.3f

val LocalLightTheme = compositionLocalOf { false }
val LocalInkOverride = compositionLocalOf<Color?> { null }

val Ink: Color
    @Composable get() = LocalInkOverride.current ?: if (LocalLightTheme.current) {
        Color(0xFF1A1A1A)
    } else {
        Color.White
    }

/** Maps Nocturne's Liquid Glass customization settings into Square's [GlassEffectConfig]. */
@Composable
fun rememberSquareGlassConfig(): GlassEffectConfig {
    val blurRadius by AppSettings.glassBlurRadius.collectAsStateWithLifecycle()
    val surfaceOpacity by AppSettings.glassSurfaceOpacity.collectAsStateWithLifecycle()
    val refraction by AppSettings.glassRefraction.collectAsStateWithLifecycle()
    val chromatic by AppSettings.glassChromaticAberration.collectAsStateWithLifecycle()
    return GlassEffectConfig(
        blurRadius = blurRadius,
        surfaceOpacity = surfaceOpacity,
        lensHeight = (refraction * 0.72f).coerceIn(0f, 1f),
        lensAmount = refraction.coerceIn(0f, 1f),
        chromaticAberration = chromatic,
        ios27 = true,
        frost = true,
    )
}
