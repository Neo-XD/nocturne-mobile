package com.nocturne.music.ui.player

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp

@Composable
internal actual fun MetaballTransportGlassLayer(
    prevCenter: Offset,
    playCenter: Offset,
    nextCenter: Offset,
    prevRadius: Float,
    playRadius: Float,
    nextRadius: Float,
    blendRadiusPx: Float,
    touchPos: Offset,
    pressAmount: Float,
    modifier: Modifier,
) {
    Canvas(modifier = modifier) {
        val fill = Color.White.copy(alpha = 0.16f + 0.05f * pressAmount)
        val rim = Color.White.copy(alpha = 0.28f)
        val stroke = Stroke(width = 1.dp.toPx())
        listOf(prevCenter to prevRadius, playCenter to playRadius, nextCenter to nextRadius)
            .forEach { (center, radius) ->
                drawCircle(color = fill, radius = radius, center = center)
                drawCircle(color = rim, radius = radius, center = center, style = stroke)
            }
    }
}

actual fun Modifier.liquidGlassPillLens(
    lensCenterPx: Offset,
    lensHalfSizePx: Offset,
    refractionStrength: Float,
    activeAmount: Float,
): Modifier = this
