package com.nocturne.music.ui.player

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nocturne.music.sharedui.resources.Res
import com.nocturne.music.sharedui.resources.ic_player_next
import com.nocturne.music.sharedui.resources.ic_player_pause
import com.nocturne.music.sharedui.resources.ic_player_play
import com.nocturne.music.sharedui.resources.ic_player_previous
import com.nocturne.music.sharedui.resources.pause
import com.nocturne.music.sharedui.resources.play
import com.nocturne.music.sharedui.resources.widget_next
import com.nocturne.music.sharedui.resources.widget_previous
import com.nocturne.music.ui.components.pressShrink
import com.nocturne.music.ui.haptics.Haptic
import com.nocturne.music.ui.haptics.rememberHaptics
import com.nocturne.music.ui.icons.NocturneIcons
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import kotlin.math.PI
import kotlin.math.sin

/** Lifts dark artwork accents so the M3E wavy seekbar and controls always stay clearly visible. */
private fun readableM3EAccent(raw: Color): Color {
    val lum = raw.luminance()
    return when {
        lum < 0.22f -> lerp(raw, Color(0xFFFFF2EC), 0.62f)
        lum < 0.42f -> lerp(raw, Color(0xFFFFF6F2), 0.42f)
        else -> raw
    }
}

/**
 * Material 3 Expressive wavy seekbar: draws an animated sine wave along the played track
 * while playing, flattening smoothly to a clean line when paused or when [wavy] is disabled.
 */
@Composable
internal fun M3EWavyScrubber(
    shown: () -> Float,
    durationMs: Long,
    isPlaying: Boolean,
    wavy: Boolean,
    accentColor: Color,
    onScrub: (Float) -> Unit,
    onScrubFinished: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var dragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(0f) }

    val fraction = if (dragging) dragFraction else shown().coerceIn(0f, 1f)
    val waveAmplitude by animateFloatAsState(
        targetValue = if (wavy && isPlaying && !dragging) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.78f, stiffness = 260f),
        label = "m3eWaveAmp",
    )
    val infinite = rememberInfiniteTransition(label = "m3eWavePhase")
    val phase by infinite.animateFloat(
        initialValue = 0f,
        targetValue = (2.0 * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "m3eWavePhaseVal",
    )

    val trackBg = Color.White.copy(alpha = 0.36f)
    val activeColor = readableM3EAccent(accentColor)

    Column(modifier = modifier.fillMaxWidth()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(28.dp)
                .pointerInput(Unit) {
                    detectTapGestures { offset ->
                        val f = (offset.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                        onScrub(f)
                        onScrubFinished()
                    }
                }
                .pointerInput(Unit) {
                    detectHorizontalDragGestures(
                        onDragStart = { offset ->
                            dragging = true
                            dragFraction = (offset.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                            onScrub(dragFraction)
                        },
                        onDragEnd = {
                            dragging = false
                            onScrubFinished()
                        },
                        onDragCancel = {
                            dragging = false
                            onScrubFinished()
                        },
                        onHorizontalDrag = { change, _ ->
                            change.consume()
                            dragFraction = (change.position.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                            onScrub(dragFraction)
                        },
                    )
                },
            contentAlignment = Alignment.Center,
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val cy = size.height / 2f
                val thumbRadius = if (dragging) 8.5.dp.toPx() else 7.dp.toPx()
                val strokeWidth = 4.dp.toPx()
                val playableWidth = (size.width - thumbRadius * 2f).coerceAtLeast(1f)
                val startX = thumbRadius
                val endX = size.width - thumbRadius
                val thumbX = startX + playableWidth * fraction

                // Remaining flat track
                if (thumbX < endX) {
                    drawLine(
                        color = trackBg,
                        start = Offset(thumbX, cy),
                        end = Offset(endX, cy),
                        strokeWidth = strokeWidth,
                        cap = StrokeCap.Round,
                    )
                }

                // Played track: live sine wave when active, smooth flat line otherwise
                val activeWidth = (thumbX - startX).coerceAtLeast(0f)
                if (activeWidth > 0.5f) {
                    if (waveAmplitude > 0.02f) {
                        val ampPx = 3.5.dp.toPx() * waveAmplitude
                        val wavelengthPx = 24.dp.toPx()
                        val path = Path()
                        val steps = (activeWidth / 2.5f).toInt().coerceIn(8, 180)
                        for (i in 0..steps) {
                            val t = i.toFloat() / steps
                            val x = startX + activeWidth * t
                            val edgeTaper = (t * 8f).coerceAtMost(1f) * ((1f - t) * 8f).coerceAtMost(1f)
                            val y = cy + sin((x / wavelengthPx) * 2.0 * PI - phase).toFloat() * ampPx * edgeTaper
                            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                        }
                        drawPath(
                            path = path,
                            color = activeColor,
                            style = Stroke(
                                width = strokeWidth,
                                cap = StrokeCap.Round,
                                join = StrokeJoin.Round,
                            ),
                        )
                    } else {
                        drawLine(
                            color = activeColor,
                            start = Offset(startX, cy),
                            end = Offset(thumbX, cy),
                            strokeWidth = strokeWidth,
                            cap = StrokeCap.Round,
                        )
                    }
                }

                // Expressive thumb dot with subtle bright halo for dark-art readability
                drawCircle(
                    color = Color.White.copy(alpha = 0.40f),
                    radius = thumbRadius + 1.5.dp.toPx(),
                    center = Offset(thumbX, cy),
                )
                drawCircle(
                    color = activeColor,
                    radius = thumbRadius,
                    center = Offset(thumbX, cy),
                )
            }
        }

        val currentMs = if (durationMs > 0L) (durationMs * fraction).toLong() else 0L
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 2.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = formatM3ETime(currentMs),
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                color = Color.White.copy(alpha = 0.72f),
            )
            Text(
                text = formatM3ETime(durationMs.coerceAtLeast(0L)),
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                color = Color.White.copy(alpha = 0.72f),
            )
        }
    }
}

private fun formatM3ETime(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val min = totalSec / 60L
    val sec = totalSec % 60L
    return "%d:%02d".format(min, sec)
}

/**
 * Material 3 Expressive transport row following Nocturne's player layout:
 * - Tonal pill Previous & Next buttons with spring press-shrink
 * - Central Play/Pause button that morphs between a Squircle (playing) and Circle (paused)
 */
@Composable
internal fun M3ETransportRow(
    isPlaying: Boolean,
    isLoading: Boolean,
    previousEnabled: Boolean,
    nextEnabled: Boolean,
    shuffleEnabled: Boolean,
    repeatMode: Int,
    accentColor: Color,
    onPrevious: () -> Unit,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptics = rememberHaptics()
    val scope = rememberCoroutineScope()
    val prevAnim = remember { Animatable(0f) }
    val nextAnim = remember { Animatable(0f) }
    val playCorner by animateDpAsState(
        targetValue = if (isPlaying) 20.dp else 36.dp,
        animationSpec = spring(dampingRatio = 0.58f, stiffness = 340f),
        label = "m3ePlayCorner",
    )
    val playWidth by animateDpAsState(
        targetValue = if (isPlaying) 88.dp else 74.dp,
        animationSpec = spring(dampingRatio = 0.62f, stiffness = 340f),
        label = "m3ePlayWidth",
    )
    val prevCorner by animateDpAsState(
        targetValue = if (prevAnim.value > 0.05f && prevAnim.value < 0.95f) 16.dp else 28.dp,
        animationSpec = spring(dampingRatio = 0.65f, stiffness = 420f),
        label = "m3ePrevCorner",
    )
    val nextCorner by animateDpAsState(
        targetValue = if (nextAnim.value > 0.05f && nextAnim.value < 0.95f) 16.dp else 28.dp,
        animationSpec = spring(dampingRatio = 0.65f, stiffness = 420f),
        label = "m3eNextCorner",
    )
    val shuffleSpin by animateFloatAsState(
        targetValue = if (shuffleEnabled) 360f else 0f,
        animationSpec = spring(dampingRatio = 0.62f, stiffness = 320f),
        label = "m3eShuffleSpin",
    )
    val repeatSpin by animateFloatAsState(
        targetValue = repeatMode * 360f,
        animationSpec = spring(dampingRatio = 0.62f, stiffness = 320f),
        label = "m3eRepeatSpin",
    )
    val tonalSurface = lerp(Color.White.copy(alpha = 0.16f), accentColor.copy(alpha = 0.28f), 0.45f)
    val playFill by animateColorAsState(
        targetValue = lerp(accentColor, Color.White, 0.12f),
        animationSpec = tween(300),
        label = "m3ePlayFill",
    )

    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        M3ESmallToggle(
            icon = NocturneIcons.Shuffle,
            contentDescription = "Shuffle",
            active = shuffleEnabled,
            activeBg = accentColor.copy(alpha = 0.30f),
            iconRotation = shuffleSpin,
            onClick = {
                haptics.play(if (shuffleEnabled) Haptic.ToggleOff else Haptic.ToggleOn)
                onToggleShuffle()
            },
        )

        Box(
            modifier = Modifier
                .width(72.dp)
                .height(54.dp)
                .pressShrink(enabled = previousEnabled, pressedScale = 0.90f)
                .clip(RoundedCornerShape(prevCorner))
                .background(tonalSurface)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    enabled = previousEnabled,
                ) {
                    haptics.play(Haptic.SkipPrevious)
                    scope.launch {
                        prevAnim.snapTo(0f)
                        prevAnim.animateTo(1f, tween(durationMillis = 340))
                        prevAnim.snapTo(0f)
                    }
                    onPrevious()
                },
            contentAlignment = Alignment.Center,
        ) {
            M3EOverlappingSkipIcon(
                painter = painterResource(Res.drawable.ic_player_previous),
                contentDescription = stringResource(Res.string.widget_previous),
                progress = prevAnim.value,
                direction = -1f,
                alpha = if (previousEnabled) 1f else 0.35f,
            )
        }

        Box(
            modifier = Modifier
                .width(playWidth)
                .height(64.dp)
                .pressShrink(pressedScale = 0.91f)
                .clip(RoundedCornerShape(playCorner))
                .background(playFill)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                ) {
                    haptics.play(if (isPlaying) Haptic.Pause else Haptic.Resume)
                    onPlayPause()
                },
            contentAlignment = Alignment.Center,
        ) {
            if (isLoading) {
                CircularProgressIndicator(
                    color = Color.White,
                    strokeWidth = 2.5.dp,
                    modifier = Modifier.size(26.dp),
                )
            } else {
                AnimatedContent(
                    targetState = isPlaying,
                    transitionSpec = {
                        (scaleIn(initialScale = 0.6f, animationSpec = spring(dampingRatio = 0.6f, stiffness = 420f)) + fadeIn(tween(120))) togetherWith
                            (scaleOut(targetScale = 0.6f, animationSpec = tween(100)) + fadeOut(tween(100)))
                    },
                    label = "m3ePlayPauseIcon",
                ) { playing ->
                    Icon(
                        painter = painterResource(
                            if (playing) Res.drawable.ic_player_pause else Res.drawable.ic_player_play,
                        ),
                        contentDescription = stringResource(if (playing) Res.string.pause else Res.string.play),
                        tint = Color.White,
                        modifier = Modifier.size(30.dp),
                    )
                }
            }
        }

        Box(
            modifier = Modifier
                .width(72.dp)
                .height(54.dp)
                .pressShrink(enabled = nextEnabled, pressedScale = 0.90f)
                .clip(RoundedCornerShape(nextCorner))
                .background(tonalSurface)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    enabled = nextEnabled,
                ) {
                    haptics.play(Haptic.SkipNext)
                    scope.launch {
                        nextAnim.snapTo(0f)
                        nextAnim.animateTo(1f, tween(durationMillis = 340))
                        nextAnim.snapTo(0f)
                    }
                    onNext()
                },
            contentAlignment = Alignment.Center,
        ) {
            M3EOverlappingSkipIcon(
                painter = painterResource(Res.drawable.ic_player_next),
                contentDescription = stringResource(Res.string.widget_next),
                progress = nextAnim.value,
                direction = 1f,
                alpha = if (nextEnabled) 1f else 0.35f,
            )
        }

        M3ESmallToggle(
            icon = if (repeatMode == 1) Icons.Rounded.RepeatOne else NocturneIcons.Repeat,
            contentDescription = "Repeat",
            active = repeatMode != 0,
            activeBg = accentColor.copy(alpha = 0.30f),
            iconRotation = repeatSpin,
            onClick = {
                haptics.play(Haptic.ToggleOn)
                onCycleRepeat()
            },
        )
    }
}

// Overlapping double-arrow cascade when skipping tracks in M3E mode.
@Composable
private fun M3EOverlappingSkipIcon(
    painter: androidx.compose.ui.graphics.painter.Painter,
    contentDescription: String,
    progress: Float,
    direction: Float,
    alpha: Float,
) {
    if (progress <= 0.001f || progress >= 0.999f) {
        Icon(
            painter = painter,
            contentDescription = contentDescription,
            tint = Color.White.copy(alpha = alpha),
            modifier = Modifier.size(24.dp),
        )
        return
    }
    Box(contentAlignment = Alignment.Center) {
        // Leading arrow: glides forward and fades out.
        val outShift = direction * 22f * progress
        val outScale = 1f - 0.24f * progress
        val outAlpha = (1f - progress * 1.15f).coerceIn(0f, 1f) * alpha
        Icon(
            painter = painter,
            contentDescription = null,
            tint = Color.White.copy(alpha = outAlpha),
            modifier = Modifier
                .size(24.dp)
                .graphicsLayer {
                    translationX = outShift
                    scaleX = outScale
                    scaleY = outScale
                },
        )
        // Mid overlapping echo arrow: bridges the leading and trailing arrows.
        val echoAlpha = sin(progress * PI).toFloat().coerceIn(0f, 1f) * 0.48f * alpha
        val echoShift = direction * (-6f + 16f * progress)
        Icon(
            painter = painter,
            contentDescription = null,
            tint = Color.White.copy(alpha = echoAlpha),
            modifier = Modifier
                .size(24.dp)
                .graphicsLayer {
                    translationX = echoShift
                    scaleX = 0.92f
                    scaleY = 0.92f
                },
        )
        // Trailing arrow: enters from behind and overlaps into resting center.
        val inShift = direction * (-20f * (1f - progress))
        val inScale = 0.76f + 0.24f * progress
        val inAlpha = (progress * 1.25f).coerceIn(0f, 1f) * alpha
        Icon(
            painter = painter,
            contentDescription = contentDescription,
            tint = Color.White.copy(alpha = inAlpha),
            modifier = Modifier
                .size(24.dp)
                .graphicsLayer {
                    translationX = inShift
                    scaleX = inScale
                    scaleY = inScale
                },
        )
    }
}

@Composable
private fun M3ESmallToggle(
    icon: ImageVector,
    contentDescription: String,
    active: Boolean,
    activeBg: Color,
    iconRotation: Float = 0f,
    onClick: () -> Unit,
) {
    val bgColor by animateColorAsState(
        targetValue = if (active) activeBg else Color.Transparent,
        animationSpec = tween(220),
        label = "m3eToggleBg",
    )
    val iconScale by animateFloatAsState(
        targetValue = if (active) 1.12f else 1f,
        animationSpec = spring(dampingRatio = 0.58f, stiffness = 360f),
        label = "m3eToggleScale",
    )
    val tintColor by animateColorAsState(
        targetValue = Color.White.copy(alpha = if (active) 1f else 0.65f),
        animationSpec = tween(200),
        label = "m3eToggleTint",
    )
    Box(
        modifier = Modifier
            .size(40.dp)
            .pressShrink(pressedScale = 0.88f)
            .clip(CircleShape)
            .background(bgColor)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        AnimatedContent(
            targetState = icon,
            transitionSpec = {
                (scaleIn(initialScale = 0.6f, animationSpec = spring(dampingRatio = 0.6f, stiffness = 420f)) + fadeIn(tween(110))) togetherWith
                    (scaleOut(targetScale = 0.6f, animationSpec = tween(90)) + fadeOut(tween(90)))
            },
            label = "m3eToggleIcon",
        ) { targetIcon ->
            Icon(
                imageVector = targetIcon,
                contentDescription = contentDescription,
                tint = tintColor,
                modifier = Modifier
                    .size(20.dp)
                    .graphicsLayer {
                        rotationZ = iconRotation
                        scaleX = iconScale
                        scaleY = iconScale
                    },
            )
        }
    }
}

/**
 * Expressive tonal capsule for switching between Cover, Lyrics, Queue, Effects, and Info.
 */
@Composable
internal fun M3EBottomPanelPill(
    stage: SquareStage,
    effectsActive: Boolean,
    accentColor: Color,
    onSelectStage: (SquareStage) -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptics = rememberHaptics()
    val pillBg = lerp(Color.White.copy(alpha = 0.14f), accentColor.copy(alpha = 0.22f), 0.35f)
    val activePillBg = accentColor.copy(alpha = 0.55f)

    val entries = listOf(
        Triple(SquareStage.COVER, Icons.Rounded.Album, "Cover"),
        Triple(SquareStage.LYRICS, NocturneIcons.LyricsQuote, "Lyrics"),
        Triple(SquareStage.QUEUE, NocturneIcons.Queue, "Queue"),
        Triple(SquareStage.EFFECTS, Icons.Rounded.Tune, "Effects"),
        Triple(SquareStage.INFO, Icons.Rounded.Info, "Info"),
    )
    val selectedIndex = entries.indexOfFirst { it.first == stage }.coerceAtLeast(0)
    val slotProgress by animateFloatAsState(
        targetValue = selectedIndex.toFloat(),
        animationSpec = spring(dampingRatio = 0.66f, stiffness = 360f),
        label = "m3ePillSlide",
    )

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth(0.90f)
            .height(46.dp)
            .clip(CircleShape)
            .background(pillBg)
            .padding(horizontal = 5.dp, vertical = 5.dp),
    ) {
        val slotW = maxWidth / entries.size
        // Continuous expressive sliding pill indicator.
        Box(
            modifier = Modifier
                .graphicsLayer {
                    translationX = slotProgress * slotW.toPx()
                }
                .width(slotW)
                .fillMaxSize()
                .clip(CircleShape)
                .background(activePillBg),
        )
        Row(
            modifier = Modifier.fillMaxSize(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            entries.forEach { (target, icon, label) ->
                val selected = stage == target
                val marked = target == SquareStage.EFFECTS && effectsActive
                val iconScale by animateFloatAsState(
                    targetValue = if (selected) 1.16f else 1f,
                    animationSpec = spring(dampingRatio = 0.56f, stiffness = 380f),
                    label = "m3eTabScale",
                )
                val iconTint by animateColorAsState(
                    targetValue = when {
                        selected -> Color.White
                        marked -> Color.White.copy(alpha = 0.92f)
                        else -> Color.White.copy(alpha = 0.65f)
                    },
                    animationSpec = tween(180),
                    label = "m3eTabTint",
                )
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxSize()
                        .pressShrink(pressedScale = 0.90f)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                        ) {
                            haptics.play(Haptic.Select)
                            onSelectStage(if (selected && target != SquareStage.COVER) SquareStage.COVER else target)
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = label,
                        tint = iconTint,
                        modifier = Modifier
                            .size(19.dp)
                            .graphicsLayer {
                                scaleX = iconScale
                                scaleY = iconScale
                            },
                    )
                }
            }
        }
    }
}
