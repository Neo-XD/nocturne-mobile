package com.nocturne.music.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max

/**
 * SwiftUI / Square GlassSpring helper: converts (durationMs, bounce) into Compose SpringSpec.
 */
private fun <T> glassSpring(durationMs: Int, bounce: Float) = spring<T>(
    dampingRatio = if (bounce >= 0f) 1f - bounce else 1f / (1f + bounce),
    stiffness = (2f * PI.toFloat() / (durationMs / 1000f)).let { it * it },
)

/**
 * Tactile "liquid-yet-solid" press & drag physics ported from Square's GlassInteraction:
 * - Inflates by ~17dp along the longest side on a snappy spring, undershooting once on release
 * - While holding and moving the finger, stretches along the drag axis and squashes perpendicularly
 *   (conserving volume like a water droplet) anchored from the opposite far edge
 * - Draws a pointer-tracking radial specular sheen + rim lift strictly clipped to [shape]
 */
fun Modifier.liquidGlassPress(
    enabled: Boolean = true,
    shape: Shape = CircleShape,
    inflateScale: Float? = null,
    maxLeanPx: Float = 11f,
    glowAlpha: Float = 0.30f,
    washAlpha: Float = 0.13f,
): Modifier = composed {
    if (!enabled) return@composed this

    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val growPx = with(density) { 17.dp.toPx() }
    val scale = remember { Animatable(1f) }
    val glow = remember { Animatable(0f) }
    val lean = remember { Animatable(Offset.Zero, Offset.VectorConverter) }
    var size by remember { mutableStateOf(IntSize.Zero) }
    var touchPoint by remember { mutableStateOf(Offset.Unspecified) }

    this
        .onSizeChanged { size = it }
        .graphicsLayer {
            val s = scale.value
            val lx = lean.value.x
            val ly = lean.value.y
            val mag = hypot(lx, ly)
            val normMag = (mag / maxLeanPx.coerceAtLeast(1f)).coerceIn(0f, 1f)
            // Volume-conserving liquid droplet stretch along drag axis + perpendicular squash.
            val ax = if (mag > 0.5f) abs(lx) / mag else 0f
            val ay = if (mag > 0.5f) abs(ly) / mag else 0f
            val stretchAmount = 0.11f * normMag
            val squashAmount = 0.055f * normMag
            val deformX = 1f + stretchAmount * ax - squashAmount * ay
            val deformY = 1f + stretchAmount * ay - squashAmount * ax

            // Anchor slightly toward the far edge opposite the finger pull.
            val pivotX = (0.5f - (lx / maxLeanPx.coerceAtLeast(1f)) * 0.22f).coerceIn(0.25f, 0.75f)
            val pivotY = (0.5f - (ly / maxLeanPx.coerceAtLeast(1f)) * 0.22f).coerceIn(0.25f, 0.75f)
            transformOrigin = TransformOrigin(pivotX, pivotY)
            scaleX = s * deformX
            scaleY = s * deformY
            translationX = lx
            translationY = ly
        }
        // Clip BEFORE drawWithContent so the radial sheen and wash never bleed into a square box.
        .clip(shape)
        .pointerInput(enabled, inflateScale, maxLeanPx) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                val origin = down.position
                touchPoint = origin
                val longest = max(size.width, size.height).coerceAtLeast(1).toFloat()
                val targetScale = inflateScale ?: ((longest + growPx) / longest).coerceIn(1.06f, 1.24f)

                scope.launch {
                    scale.animateTo(
                        targetValue = targetScale,
                        animationSpec = glassSpring(durationMs = 150, bounce = 0.14f),
                    )
                }
                scope.launch {
                    glow.animateTo(
                        targetValue = 1f,
                        animationSpec = glassSpring(durationMs = 140, bounce = 0f),
                    )
                }

                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                    if (!change.pressed) break
                    touchPoint = change.position
                    val delta = change.position - origin
                    val dist = hypot(delta.x, delta.y)
                    // Rubber-band resistance: fluid near center, firm like solid glass near maxLeanPx.
                    val damped = if (dist > 0.1f) {
                        val factor = (maxLeanPx * (1f - 1f / (1f + dist / (maxLeanPx * 2.2f)))) / dist
                        Offset(delta.x * factor, delta.y * factor)
                    } else {
                        Offset.Zero
                    }
                    scope.launch {
                        lean.snapTo(damped)
                    }
                }

                scope.launch {
                    scale.animateTo(
                        targetValue = 1f,
                        animationSpec = glassSpring(durationMs = 420, bounce = 0.36f),
                    )
                }
                scope.launch {
                    lean.animateTo(
                        targetValue = Offset.Zero,
                        animationSpec = glassSpring(durationMs = 380, bounce = 0.34f),
                    )
                }
                scope.launch {
                    glow.animateTo(
                        targetValue = 0f,
                        animationSpec = glassSpring(durationMs = 260, bounce = 0f),
                    )
                }
            }
        }
        .drawWithContent {
            drawContent()
            val g = glow.value
            if (g > 0.005f) {
                drawRect(color = Color.White.copy(alpha = washAlpha * g))
                val center = if (touchPoint != Offset.Unspecified) {
                    touchPoint
                } else {
                    Offset(this.size.width / 2f, this.size.height / 2f)
                }
                val radius = (this.size.maxDimension * 0.90f).coerceAtLeast(1f)
                drawRect(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            Color.White.copy(alpha = glowAlpha * g),
                            Color.White.copy(alpha = glowAlpha * 0.38f * g),
                            Color.Transparent,
                        ),
                        center = center,
                        radius = radius,
                    ),
                )
            }
        }
}

/**
 * Crisp spring shrink-on-press modifier for Frosted Glass / non-Liquid-Glass controls
 * (including lower Android versions where AGSL Liquid Glass falls back to Frosted Glass).
 */
fun Modifier.pressShrink(
    enabled: Boolean = true,
    pressedScale: Float = 0.92f,
): Modifier = composed {
    if (!enabled) return@composed this
    val scope = rememberCoroutineScope()
    val scale = remember { Animatable(1f) }

    this
        .pointerInput(enabled, pressedScale) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                scope.launch {
                    scale.animateTo(
                        targetValue = pressedScale,
                        animationSpec = spring(dampingRatio = 0.72f, stiffness = 560f),
                    )
                }
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                    if (!change.pressed) break
                }
                scope.launch {
                    scale.animateTo(
                        targetValue = 1f,
                        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = 460f),
                    )
                }
            }
        }
        .graphicsLayer {
            scaleX = scale.value
            scaleY = scale.value
        }
}
