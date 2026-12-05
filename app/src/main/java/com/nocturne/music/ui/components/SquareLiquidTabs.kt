// Ported from Square's Kyant0/AndroidLiquidGlass LiquidBottomTabs + DampedDragAnimation +
// InteractiveHighlight + DragGestureInspector (Apache-2.0), wired to Nocturne's backdrop & settings.
package com.nocturne.music.ui.components

import android.graphics.RuntimeShader
import android.os.Build
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.EaseOut
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.MutatorMutex
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.fastCoerceIn
import androidx.compose.ui.util.fastFirstOrNull
import androidx.compose.ui.util.fastRoundToInt
import androidx.compose.ui.util.lerp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nocturne.music.data.settings.AppSettings
import com.nocturne.music.ui.components.backdrop.Backdrop
import com.nocturne.music.ui.components.backdrop.BackdropEffectScope
import com.nocturne.music.ui.components.backdrop.backdrops.layerBackdrop
import com.nocturne.music.ui.components.backdrop.backdrops.rememberLayerBackdrop
import com.nocturne.music.ui.components.backdrop.drawBackdrop
import com.nocturne.music.ui.components.backdrop.effects.lens
import com.nocturne.music.ui.components.backdrop.highlight.Highlight
import com.nocturne.music.ui.components.backdrop.shadow.InnerShadow
import com.nocturne.music.ui.components.backdrop.shadow.Shadow
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sign

private suspend fun PointerInputScope.inspectDragGestures(
    onDragStart: (down: PointerInputChange) -> Unit = {},
    onDragEnd: (change: PointerInputChange) -> Unit = {},
    onDragCancel: () -> Unit = {},
    onDrag: (change: PointerInputChange, dragAmount: Offset) -> Unit,
) {
    awaitEachGesture {
        val initialDown = awaitFirstDown(false, PointerEventPass.Initial)
        val down = awaitFirstDown(false)
        val drag = initialDown
        onDragStart(down)
        onDrag(drag, Offset.Zero)
        val upEvent = drag(pointerId = drag.id, onDrag = { onDrag(it, it.positionChange()) })
        if (upEvent == null) onDragCancel() else onDragEnd(upEvent)
    }
}

private suspend inline fun AwaitPointerEventScope.drag(
    pointerId: PointerId,
    onDrag: (PointerInputChange) -> Unit,
): PointerInputChange? {
    val isPointerUp = currentEvent.changes.fastFirstOrNull { it.id == pointerId }?.pressed != true
    if (isPointerUp) return null
    var pointer = pointerId
    while (true) {
        val change = awaitDragOrUp(pointer) ?: return null
        if (change.isConsumed) return null
        if (change.changedToUpIgnoreConsumed()) return change
        onDrag(change)
        pointer = change.id
    }
}

private suspend inline fun AwaitPointerEventScope.awaitDragOrUp(
    pointerId: PointerId,
): PointerInputChange? {
    var pointer = pointerId
    while (true) {
        val event = awaitPointerEvent()
        val dragEvent = event.changes.fastFirstOrNull { it.id == pointer } ?: return null
        if (dragEvent.changedToUpIgnoreConsumed()) {
            val otherDown = event.changes.fastFirstOrNull { it.pressed }
            if (otherDown == null) return dragEvent else pointer = otherDown.id
        } else if (dragEvent.previousPosition != dragEvent.position) {
            return dragEvent
        }
    }
}

internal class SquareDampedDragAnimation(
    private val animationScope: CoroutineScope,
    val initialValue: Float,
    val valueRange: ClosedRange<Float>,
    val visibilityThreshold: Float,
    val initialScale: Float,
    val pressedScale: Float,
    val onDragStarted: SquareDampedDragAnimation.(position: Offset) -> Unit,
    val onDragStopped: SquareDampedDragAnimation.() -> Unit,
    val onDrag: SquareDampedDragAnimation.(size: IntSize, dragAmount: Offset) -> Unit,
) {
    private val valueAnimationSpec = spring(1f, 1000f, visibilityThreshold)
    private val velocityAnimationSpec = spring(0.5f, 300f, visibilityThreshold * 10f)
    private val pressProgressAnimationSpec = spring(1f, 1000f, 0.001f)
    private val scaleXAnimationSpec = spring(0.6f, 250f, 0.001f)
    private val scaleYAnimationSpec = spring(0.7f, 250f, 0.001f)

    private val valueAnimation = Animatable(initialValue, visibilityThreshold)
    private val velocityAnimation = Animatable(0f, 5f)
    private val pressProgressAnimation = Animatable(0f, 0.001f)
    private val scaleXAnimation = Animatable(initialScale, 0.001f)
    private val scaleYAnimation = Animatable(initialScale, 0.001f)
    private val mutatorMutex = MutatorMutex()
    private val velocityTracker = VelocityTracker()

    val value: Float get() = valueAnimation.value
    val targetValue: Float get() = valueAnimation.targetValue
    val pressProgress: Float get() = pressProgressAnimation.value
    val scaleX: Float get() = scaleXAnimation.value
    val scaleY: Float get() = scaleYAnimation.value
    val velocity: Float get() = velocityAnimation.value

    val modifier: Modifier = Modifier.pointerInput(Unit) {
        inspectDragGestures(
            onDragStart = { down ->
                onDragStarted(down.position)
                press()
            },
            onDragEnd = {
                onDragStopped()
                release()
            },
            onDragCancel = {
                onDragStopped()
                release()
            },
        ) { _, dragAmount ->
            onDrag(size, dragAmount)
        }
    }

    fun press() {
        velocityTracker.resetTracking()
        animationScope.launch {
            launch { pressProgressAnimation.animateTo(1f, pressProgressAnimationSpec) }
            launch { scaleXAnimation.animateTo(pressedScale, scaleXAnimationSpec) }
            launch { scaleYAnimation.animateTo(pressedScale, scaleYAnimationSpec) }
        }
    }

    fun release() {
        animationScope.launch {
            withFrameNanos {}
            if (value != targetValue) {
                val threshold = (valueRange.endInclusive - valueRange.start) * 0.025f
                snapshotFlow { valueAnimation.value }
                    .filter { abs(it - valueAnimation.targetValue) < threshold }
                    .first()
            }
            launch { pressProgressAnimation.animateTo(0f, pressProgressAnimationSpec) }
            launch { scaleXAnimation.animateTo(initialScale, scaleXAnimationSpec) }
            launch { scaleYAnimation.animateTo(initialScale, scaleYAnimationSpec) }
        }
    }

    fun updateValue(value: Float) {
        val targetValue = value.coerceIn(valueRange)
        animationScope.launch {
            launch { valueAnimation.animateTo(targetValue, valueAnimationSpec) { updateVelocity() } }
        }
    }

    fun animateToValue(value: Float) {
        animationScope.launch {
            mutatorMutex.mutate {
                press()
                val targetValue = value.coerceIn(valueRange)
                launch { valueAnimation.animateTo(targetValue, valueAnimationSpec) }
                if (velocity != 0f) {
                    launch { velocityAnimation.animateTo(0f, velocityAnimationSpec) }
                }
                release()
            }
        }
    }

    private fun updateVelocity() {
        velocityTracker.addPosition(System.currentTimeMillis(), Offset(value, 0f))
        val span = (valueRange.endInclusive - valueRange.start).coerceAtLeast(1f)
        val targetVelocity = velocityTracker.calculateVelocity().x / span
        animationScope.launch { velocityAnimation.animateTo(targetVelocity, velocityAnimationSpec) }
    }
}

internal class SquareInteractiveHighlight(
    val animationScope: CoroutineScope,
    val position: (size: Size, offset: Offset) -> Offset = { _, offset -> offset },
) {
    private val pressProgressAnimationSpec = spring(0.5f, 300f, 0.001f)
    private val positionAnimationSpec = spring(0.5f, 300f, Offset.VisibilityThreshold)
    private val pressProgressAnimation = Animatable(0f, 0.001f)
    private val positionAnimation =
        Animatable(Offset.Zero, Offset.VectorConverter, Offset.VisibilityThreshold)
    private var startPosition = Offset.Zero

    private val shader = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        RuntimeShader(
            """
uniform float2 size;
layout(color) uniform half4 color;
uniform float radius;
uniform float2 position;

half4 main(float2 coord) {
    float dist = distance(coord, position);
    float intensity = smoothstep(radius, radius * 0.5, dist);
    return color * intensity;
}""",
        )
    } else {
        null
    }

    val modifier: Modifier = Modifier.drawWithContent {
        val progress = pressProgressAnimation.value
        if (progress > 0f) {
            if (shader != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                drawRect(Color.White.copy(0.08f * progress), blendMode = BlendMode.Plus)
                val pos = position(size, positionAnimation.value)
                shader.setFloatUniform("size", size.width, size.height)
                shader.setColorUniform("color", Color.White.copy(0.15f * progress).toArgb())
                shader.setFloatUniform("radius", size.minDimension * 1.5f)
                shader.setFloatUniform(
                    "position",
                    pos.x.fastCoerceIn(0f, size.width),
                    pos.y.fastCoerceIn(0f, size.height),
                )
                drawRect(ShaderBrush(shader), blendMode = BlendMode.Plus)
            } else {
                drawRect(Color.White.copy(0.22f * progress), blendMode = BlendMode.Plus)
            }
        }
        drawContent()
    }

    val gestureModifier: Modifier = Modifier.pointerInput(animationScope) {
        inspectDragGestures(
            onDragStart = { down ->
                startPosition = down.position
                animationScope.launch {
                    launch { pressProgressAnimation.animateTo(1f, pressProgressAnimationSpec) }
                    launch { positionAnimation.snapTo(startPosition) }
                }
            },
            onDragEnd = {
                animationScope.launch {
                    launch { pressProgressAnimation.animateTo(0f, pressProgressAnimationSpec) }
                    launch { positionAnimation.animateTo(startPosition, positionAnimationSpec) }
                }
            },
            onDragCancel = {
                animationScope.launch {
                    launch { pressProgressAnimation.animateTo(0f, pressProgressAnimationSpec) }
                    launch { positionAnimation.animateTo(startPosition, positionAnimationSpec) }
                }
            },
        ) { change, _ ->
            animationScope.launch { positionAnimation.snapTo(change.position) }
        }
    }
}

/**
 * Exact Square `LiquidBottomTabs` adapted for Nocturne's folding capsule:
 * - Elastic `SquareDampedDragAnimation` (stays inflated across the whole glide, stretches with velocity)
 * - Subtle panel nudge & growth under the finger (`panelOffset`)
 * - Radial `SquareInteractiveHighlight` touch glint
 * - Above-bar floating lens refracting both the frosted glass shell (`shellBackdrop`) and the tinted tab icons/labels (`tabsBackdrop`)
 */
@Composable
internal fun SquareLiquidCapsuleTabs(
    fold: () -> Float,
    selectedIndex: Int,
    onTabSelected: (Int) -> Unit,
    tabsCount: Int,
    indicatorVisible: Boolean,
    indicatorColor: Color,
    accentColor: Color,
    pillShape: RoundedCornerShape,
    backdrop: Backdrop?,
    glassShell: @Composable () -> Modifier,
    padding: Dp = 4.dp,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val density = LocalDensity.current
    val paddingPx = with(density) { padding.roundToPx() }
    val isLtr = LocalLayoutDirection.current == LayoutDirection.Ltr
    val animationScope = rememberCoroutineScope()
    val currentOnTabSelected by rememberUpdatedState(onTabSelected)
    val selectedState = rememberUpdatedState(selectedIndex)

    val customRefraction by AppSettings.glassRefraction.collectAsStateWithLifecycle()
    val customChroma by AppSettings.glassChromaticAberration.collectAsStateWithLifecycle()
    val glassPerformance by AppSettings.glassPerformance.collectAsStateWithLifecycle()

    val shellBackdrop = rememberLayerBackdrop()
    val tabsBackdrop = rememberLayerBackdrop()
    val widthPx = remember { mutableFloatStateOf(0f) }

    val tabWidth: () -> Float = remember(density, tabsCount) {
        { ((widthPx.floatValue - paddingPx * 2f) / tabsCount.coerceAtLeast(1)).coerceAtLeast(1f) }
    }

    val offsetAnimation = remember { Animatable(0f) }
    val panelOffset by remember(density) {
        derivedStateOf {
            val width = widthPx.floatValue
            val fraction = if (width > 0f) (offsetAnimation.value / width).fastCoerceIn(-1f, 1f) else 0f
            with(density) { 4f.dp.toPx() * fraction.sign * EaseOut.transform(abs(fraction)) }
        }
    }

    var currentIndex by remember { mutableIntStateOf(selectedIndex) }
    val dampedDragAnimation = remember(animationScope, tabsCount) {
        SquareDampedDragAnimation(
            animationScope = animationScope,
            initialValue = selectedIndex.toFloat(),
            valueRange = 0f..(tabsCount - 1).coerceAtLeast(0).toFloat(),
            visibilityThreshold = 0.001f,
            initialScale = 1f,
            pressedScale = 78f / 56f,
            onDragStarted = {},
            onDragStopped = {
                val targetIndex = targetValue.fastRoundToInt().fastCoerceIn(0, (tabsCount - 1).coerceAtLeast(0))
                currentIndex = targetIndex
                currentOnTabSelected(targetIndex)
                animateToValue(targetIndex.toFloat())
                animationScope.launch {
                    offsetAnimation.animateTo(0f, spring(1f, 300f, 0.5f))
                }
            },
            onDrag = { _, dragAmount ->
                updateValue(
                    (targetValue + dragAmount.x / tabWidth() * if (isLtr) 1f else -1f)
                        .fastCoerceIn(0f, (tabsCount - 1).coerceAtLeast(0).toFloat()),
                )
                animationScope.launch {
                    offsetAnimation.snapTo(offsetAnimation.value + dragAmount.x)
                }
            },
        )
    }

    LaunchedEffect(selectedIndex) {
        currentIndex = selectedIndex
    }
    LaunchedEffect(dampedDragAnimation) {
        snapshotFlow { currentIndex }
            .drop(1)
            .collectLatest { index ->
                dampedDragAnimation.animateToValue(index.toFloat())
            }
    }

    val interactiveHighlight = remember(animationScope) {
        SquareInteractiveHighlight(
            animationScope = animationScope,
            position = { size, _ ->
                Offset(
                    if (isLtr) (dampedDragAnimation.value + 0.5f) * tabWidth() + panelOffset
                    else size.width - (dampedDragAnimation.value + 0.5f) * tabWidth() + panelOffset,
                    size.height / 2f,
                )
            },
        )
    }

    val indicatorAlpha by animateFloatAsState(
        targetValue = if (indicatorVisible) 1f else 0f,
        animationSpec = tween(220),
        label = "squareIndicatorAlpha",
    )

    val pressedBackdrop = remember(backdrop, shellBackdrop) {
        backdrop?.let { bg ->
            object : Backdrop {
                override val isCoordinatesDependent = true
                override fun DrawScope.drawBackdrop(
                    density: Density,
                    coordinates: LayoutCoordinates?,
                    layerBlock: (GraphicsLayerScope.() -> Unit)?,
                ) {
                    with(bg) { drawBackdrop(density, coordinates, layerBlock) }
                    with(shellBackdrop) { drawBackdrop(density, coordinates, layerBlock) }
                }
            }
        }
    }

    val slotLens: BackdropEffectScope.() -> Unit = {
        val progress = dampedDragAnimation.pressProgress
        val strength = 0.5f + customRefraction
        if (progress > 0.01f && !glassPerformance && customRefraction > 0.01f && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            lens(
                refractionHeight = 10f.dp.toPx() * progress * strength,
                refractionAmount = 14f.dp.toPx() * progress * strength,
                depthEffect = true,
                chromaticAberration = customChroma,
            )
        }
    }

    Box(
        modifier
            .onSizeChanged { widthPx.floatValue = it.width.toFloat() },
        contentAlignment = Alignment.CenterStart,
    ) {
        // 1. Navbar glass shell, recorded into shellBackdrop so the lifted lens keeps the bar frosted.
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val f = fold()
                    val progress = dampedDragAnimation.pressProgress * (1f - f)
                    translationX = panelOffset * (1f - f)
                    val s = if (size.width > 0f) lerp(1f, 1f + 12f.dp.toPx() / size.width, progress) else 1f
                    scaleX = s
                    scaleY = s
                }
                .layerBackdrop(shellBackdrop)
                .then(glassShell()),
        )

        val pressProgress = dampedDragAnimation.pressProgress
        val slotLayout = Modifier
            .squareSlotLayout(
                fold = fold,
                position = { dampedDragAnimation.value },
                count = tabsCount,
                paddingPx = paddingPx,
                isLtr = isLtr,
                panelOffset = { panelOffset },
                scaleX = { dampedDragAnimation.scaleX },
                scaleY = { dampedDragAnimation.scaleY },
                velocity = { dampedDragAnimation.velocity },
            )
            .graphicsLayer { alpha = indicatorAlpha }

        // 2. Resting pill behind the tabs (zero extra GPU backdrop passes when idle!).
        if (indicatorAlpha > 0.01f && pressProgress < 0.95f) {
            Box(
                slotLayout
                    .graphicsLayer { alpha = indicatorAlpha * (1f - pressProgress * 0.85f).coerceIn(0f, 1f) }
                    .background(indicatorColor, pillShape),
            )
        }

        // 3. Single composed tab row (icons + labels).
        FoldingTabRowLayout(
            fold = fold,
            selectedIndex = { selectedState.value },
            paddingPx = paddingPx,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val f = fold()
                    val progress = dampedDragAnimation.pressProgress * (1f - f)
                    translationX = panelOffset * (1f - f)
                    val s = if (size.width > 0f) lerp(1f, 1f + 12f.dp.toPx() / size.width, progress) else 1f
                    scaleX = s
                    scaleY = s
                }
                .clip(pillShape)
                .then(interactiveHighlight.modifier),
            content = content,
        )

        // 3b. Tinted magnified replica recorded into tabsBackdrop ONLY while pressed/dragging (0 idle cost!).
        if (pressedBackdrop != null && pressProgress > 0.01f && indicatorAlpha > 0.01f) {
            FoldingTabRowLayout(
                fold = fold,
                selectedIndex = { selectedState.value },
                paddingPx = paddingPx,
                modifier = Modifier
                    .fillMaxSize()
                    .clearAndSetSemantics {}
                    .alpha(0f)
                    .layerBackdrop(tabsBackdrop)
                    .graphicsLayer {
                        val f = fold()
                        val zoom = lerp(1f, 1.18f, pressProgress)
                        translationX = panelOffset * (1f - f)
                        scaleX = zoom
                        scaleY = zoom
                        colorFilter = ColorFilter.tint(accentColor)
                    },
                content = content,
            )
        }

        // 4. Above-the-navbar floating refractive lens (visual only; never holds pointerInput so it can toggle cleanly).
        if (pressedBackdrop != null && pressProgress > 0.01f && indicatorAlpha > 0.01f) {
            val restingAlpha = (1f - pressProgress / 0.15f).coerceIn(0f, 1f)
            Box(
                slotLayout.drawBackdrop(
                    backdrop = pressedBackdrop,
                    shape = { pillShape },
                    effects = slotLens,
                    highlight = { Highlight.Default.copy(alpha = pressProgress) },
                    shadow = { Shadow.Default.copy(alpha = 0.5f * pressProgress) },
                    innerShadow = { InnerShadow(radius = 8f.dp * pressProgress, alpha = 0.4f * pressProgress) },
                    onDrawSurface = {
                        if (restingAlpha > 0.01f) drawRect(indicatorColor, alpha = restingAlpha)
                        drawRect(Color.Black.copy(alpha = 0.03f * pressProgress))
                    },
                    backdropScale = 0.5f,
                ),
            )
            Box(
                slotLayout.drawBackdrop(
                    backdrop = tabsBackdrop,
                    shape = { pillShape },
                    effects = slotLens,
                    highlight = null,
                    shadow = null,
                    backdropScale = 0.65f,
                ),
            )
        }

        // 5. Persistent gesture overlay (always mounted in the same tree slot so pointerInput is never cancelled mid-drag!).
        Box(
            slotLayout
                .then(interactiveHighlight.gestureModifier)
                .then(dampedDragAnimation.modifier),
        )
    }
}

@Composable
private fun FoldingTabRowLayout(
    fold: () -> Float,
    selectedIndex: () -> Int,
    paddingPx: Int,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Layout(modifier = modifier, content = content) { measurables, constraints ->
        val f = fold()
        val width = constraints.maxWidth
        val height = constraints.maxHeight
        val inner = (width - paddingPx * 2).coerceAtLeast(1)
        val count = measurables.size
        val open = if (count > 0) inner / count else inner
        val chosen = selectedIndex().coerceIn(0, (count - 1).coerceAtLeast(0))

        val widths = IntArray(count) { index ->
            lerp(open, if (index == chosen) inner else 0, f)
        }
        val placeables = measurables.mapIndexed { index, measurable ->
            measurable.measure(
                Constraints.fixed(
                    widths[index].coerceAtLeast(1),
                    (height - paddingPx * 2).coerceAtLeast(1),
                ),
            )
        }
        layout(width, height) {
            var x = paddingPx
            placeables.forEachIndexed { index, placeable ->
                if (widths[index] > 1) {
                    placeable.place(x, paddingPx)
                }
                x += widths[index]
            }
        }
    }
}

private fun Modifier.squareSlotLayout(
    fold: () -> Float,
    position: () -> Float,
    count: Int,
    paddingPx: Int,
    isLtr: Boolean,
    panelOffset: () -> Float,
    scaleX: () -> Float,
    scaleY: () -> Float,
    velocity: () -> Float,
): Modifier = layout { measurable, constraints ->
    val f = fold()
    val width = constraints.maxWidth
    val height = constraints.maxHeight
    val inner = (width - paddingPx * 2).coerceAtLeast(1)
    val open = if (count > 0) inner / count else inner
    val baseW = lerp(open, inner, f)
    val baseH = (height - paddingPx * 2).coerceAtLeast(1)

    val v = velocity() / 10f
    val sx = lerp(scaleX() / (1f - (v * 0.75f).fastCoerceIn(-0.2f, 0.2f)), 1f, f)
    val sy = lerp(scaleY() * (1f - (v * 0.25f).fastCoerceIn(-0.2f, 0.2f)), 1f, f)
    val expandedW = (baseW * sx).roundToInt().coerceAtLeast(1)
    val expandedH = (baseH * sy).roundToInt().coerceAtLeast(1)

    val placeable = measurable.measure(Constraints.fixed(expandedW, expandedH))
    layout(width, height) {
        val pos = position()
        val rawX = if (isLtr) {
            paddingPx + lerp((pos * open).roundToInt(), 0, f)
        } else {
            width - paddingPx - baseW - lerp((pos * open).roundToInt(), 0, f)
        }
        val x = rawX + (panelOffset() * (1f - f)).roundToInt() - (expandedW - baseW) / 2
        val y = paddingPx - (expandedH - baseH) / 2
        placeable.place(x, y)
    }
}
