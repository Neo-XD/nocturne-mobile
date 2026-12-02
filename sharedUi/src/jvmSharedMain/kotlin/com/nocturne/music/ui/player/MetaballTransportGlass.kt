package com.nocturne.music.ui.player

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset

/**
 * Renders the three central transport buttons (Previous, Play/Pause, Next) as a
 * liquid-glass metaball surface with tight proximity-driven smooth-min blending,
 * spherical Fresnel rim lighting, and subtle chromatic edge dispersion.
 */
@Composable
internal expect fun MetaballTransportGlassLayer(
    prevCenter: Offset,
    playCenter: Offset,
    nextCenter: Offset,
    prevRadius: Float,
    playRadius: Float,
    nextRadius: Float,
    blendRadiusPx: Float,
    touchPos: Offset,
    pressAmount: Float,
    modifier: Modifier = Modifier,
)

/**
 * Applies a real Android 13+ AGSL RenderEffect refractive liquid-glass lens with
 * 7-band chromatic aberration over a sliding pill bar (e.g. SquareBottomPanelPill).
 * Pixels inside the lens capsule (icons + track) are physically refracted, magnified,
 * and chromatically dispersed along the curved glass rim.
 */
expect fun Modifier.liquidGlassPillLens(
    lensCenterPx: Offset,
    lensHalfSizePx: Offset,
    refractionStrength: Float,
    activeAmount: Float,
): Modifier
