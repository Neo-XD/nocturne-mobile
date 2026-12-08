package com.nocturne.music.ui.player

import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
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
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.tanh
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MicNone
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import kotlin.math.cos
import kotlin.math.sin
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nocturne.music.data.NerdStats
import com.nocturne.music.data.model.Song
import com.nocturne.music.sharedui.resources.Res
import com.nocturne.music.sharedui.resources.ic_player_next
import com.nocturne.music.sharedui.resources.ic_player_pause
import com.nocturne.music.sharedui.resources.ic_player_play
import com.nocturne.music.sharedui.resources.ic_player_previous
import com.nocturne.music.sharedui.resources.pause
import com.nocturne.music.sharedui.resources.play
import com.nocturne.music.sharedui.resources.widget_next
import com.nocturne.music.sharedui.resources.widget_previous
import com.nocturne.music.ui.components.liquidGlassPress
import com.nocturne.music.ui.haptics.Haptic
import com.nocturne.music.ui.haptics.rememberHaptics
import com.nocturne.music.ui.icons.NocturneIcons
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Material 3 Expressive (M3E) player backdrop:
 * Extracts expressive tonal surfaces from the artwork palette and paints
 * layered tonal container gradients with soft radial accent blooms for high
 * contrast and a clean Material You expressive aesthetic.
 */
@Composable
internal fun M3EPlayerBackdrop(
    imageUrl: String?,
    modifier: Modifier = Modifier,
) {
    val palette = rememberArtworkColors(imageUrl)
    val seedPrimary = palette.colors.getOrNull(0) ?: Color(0xFF4F378B)
    val seedSecondary = palette.colors.getOrNull(1) ?: Color(0xFF332D41)
    val seedTertiary = palette.colors.getOrNull(2) ?: Color(0xFF492532)

    val tonalSurface by animateColorAsState(
        targetValue = lerp(Color(0xFF121018), seedPrimary, 0.28f),
        animationSpec = tween(550),
        label = "m3eSurface",
    )
    val tonalAccent by animateColorAsState(
        targetValue = lerp(Color(0xFF1F1A2B), seedSecondary, 0.45f),
        animationSpec = tween(550),
        label = "m3eAccent",
    )
    val tonalHighlight by animateColorAsState(
        targetValue = lerp(Color(0xFF2B2238), seedTertiary, 0.40f),
        animationSpec = tween(550),
        label = "m3eHighlight",
    )

    Box(modifier = modifier.fillMaxSize().background(tonalSurface)) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawRect(
                brush = Brush.verticalGradient(
                    0.0f to tonalAccent.copy(alpha = 0.85f),
                    0.55f to tonalSurface,
                    1.0f to Color(0xFF0E0C12),
                ),
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(tonalHighlight.copy(alpha = 0.48f), Color.Transparent),
                    center = Offset(size.width * 0.82f, size.height * 0.18f),
                    radius = size.maxDimension * 0.58f,
                ),
                center = Offset(size.width * 0.82f, size.height * 0.18f),
                radius = size.maxDimension * 0.58f,
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(tonalAccent.copy(alpha = 0.42f), Color.Transparent),
                    center = Offset(size.width * 0.16f, size.height * 0.78f),
                    radius = size.maxDimension * 0.52f,
                ),
                center = Offset(size.width * 0.16f, size.height * 0.78f),
                radius = size.maxDimension * 0.52f,
            )
        }
    }
}

/** Active middle stage in Nocturne player mode. */
internal enum class SquareStage {
    COVER,
    LYRICS,
    QUEUE,
    EFFECTS,
    INFO,
}

/**
 * Top bar inside the expanded Nocturne player:
 * - Left: optional circular glass collapse button
 * - Center: crossfading playback source or active panel label with soft shadow
 * - Right: circular glass Audio Output / Devices button
 */
@Composable
internal fun SquarePlayerTopBar(
    stage: SquareStage,
    sourceLabel: String,
    onOpenSource: () -> Unit,
    onCollapse: (() -> Unit)?,
    onOpenOutput: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptics = rememberHaptics()
    val partyState by PlayerPlatform.host.party.collectAsStateWithLifecycle()
    val inParty = partyState.inParty
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (onCollapse != null) {
            SquareGlassDisc(
                size = 40.dp,
                onClick = {
                    haptics.play(Haptic.Tap)
                    onCollapse()
                },
            ) {
                Icon(
                    imageVector = Icons.Rounded.KeyboardArrowDown,
                    contentDescription = "Collapse",
                    tint = Color.White,
                    modifier = Modifier.size(24.dp),
                )
            }
        } else {
            Spacer(Modifier.size(40.dp))
        }

        Crossfade(
            targetState = when (stage) {
                SquareStage.LYRICS -> "Lyrics"
                SquareStage.QUEUE -> "Up Next"
                SquareStage.EFFECTS -> "Playback Effects"
                SquareStage.INFO -> "Track Info"
                SquareStage.COVER -> sourceLabel.ifBlank { "Now Playing" }
            },
            animationSpec = tween(220),
            label = "squareTopTitle",
            modifier = Modifier.weight(1f).padding(horizontal = 10.dp),
        ) { title ->
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall.copy(
                    fontWeight = FontWeight.SemiBold,
                    shadow = Shadow(
                        color = Color.Black.copy(alpha = 0.55f),
                        offset = Offset(0f, 1f),
                        blurRadius = 12f,
                    ),
                ),
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .then(
                        if (stage == SquareStage.COVER) {
                            Modifier.clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                            ) { onOpenSource() }
                        } else Modifier,
                    ),
            )
        }

        SquareGlassDisc(
            size = 40.dp,
            onClick = {
                haptics.play(Haptic.Tap)
                onOpenOutput()
            },
        ) {
            Icon(
                imageVector = Icons.Rounded.Headphones,
                contentDescription = "Audio Output",
                tint = if (inParty) Color(0xFF1ED760) else Color.White,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

/**
 * 5-control transport row:
 * [Shuffle] — [60dp SkipBack] — [76dp Play/Pause] — [60dp SkipForward] — [Repeat]
 * Honors [transparentButtons] to hide the circular disc background if the user prefers.
 */
@Composable
internal fun SquareTransportRow(
    isPlaying: Boolean,
    isLoading: Boolean,
    previousEnabled: Boolean,
    nextEnabled: Boolean,
    shuffleEnabled: Boolean,
    repeatMode: Int,
    transparentButtons: Boolean = false,
    onPrevious: () -> Unit,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptics = rememberHaptics()
    val density = LocalDensity.current

    // Unified metaball cluster geometry: 3 liquid-glass droplets (Prev, Play, Next).
    val clusterWidth = 224.dp
    val clusterHeight = 92.dp
    val restPrevX = with(density) { 36.dp.toPx() }
    val restPlayX = with(density) { 112.dp.toPx() }
    val restNextX = with(density) { 188.dp.toPx() }
    val restY = with(density) { 46.dp.toPx() }
    val restSideR = with(density) { 28.dp.toPx() }
    val restPlayR = with(density) { 34.dp.toPx() }
    val maxPullX = with(density) { 7.dp.toPx() }
    val maxPullY = with(density) { 2.5.dp.toPx() }
    val blendMaxPx = with(density) { 4.5.dp.toPx() }

    // Active drag state across the 3-button cluster (-1 = none, 0 = prev, 1 = play, 2 = next).
    var pressedSlot by remember { mutableIntStateOf(-1) }
    var hoveredSlot by remember { mutableIntStateOf(-1) }
    var dragOrigin by remember { mutableStateOf(Offset(restPlayX, restY)) }
    var dragPos by remember { mutableStateOf(Offset(restPlayX, restY)) }

    val activePullX = if (pressedSlot >= 0) {
        tanh(((dragPos.x - dragOrigin.x) / (maxPullX * 1.4f)).toDouble()).toFloat() * maxPullX
    } else 0f
    val activePullY = if (pressedSlot >= 0) {
        tanh(((dragPos.y - dragOrigin.y) / (maxPullY * 1.6f)).toDouble()).toFloat() * maxPullY
    } else 0f

    val blobSpring = spring<Float>(dampingRatio = 0.56f, stiffness = 360f)
    val dragSpring = spring<Float>(dampingRatio = 0.82f, stiffness = 920f)
    val activeSpec = if (pressedSlot >= 0) dragSpring else blobSpring

    val prevTargetX = restPrevX + when {
        pressedSlot == 0 -> activePullX
        pressedSlot == 1 && activePullX < -4f -> (-activePullX * 0.16f).coerceAtMost(with(density) { 6.dp.toPx() })
        else -> 0f
    }
    val playTargetX = restPlayX + when {
        pressedSlot == 1 -> activePullX
        pressedSlot == 0 && activePullX > 4f -> (-activePullX * 0.14f)
        pressedSlot == 2 && activePullX < -4f -> (-activePullX * 0.14f)
        else -> 0f
    }
    val nextTargetX = restNextX + when {
        pressedSlot == 2 -> activePullX
        pressedSlot == 1 && activePullX > 4f -> (-activePullX * 0.16f).coerceAtLeast(-with(density) { 6.dp.toPx() })
        else -> 0f
    }

    val prevCx by animateFloatAsState(prevTargetX, activeSpec, label = "mbPrevX")
    val prevCy by animateFloatAsState(restY + if (pressedSlot == 0) activePullY else 0f, activeSpec, label = "mbPrevY")
    val playCx by animateFloatAsState(playTargetX, activeSpec, label = "mbPlayX")
    val playCy by animateFloatAsState(restY + if (pressedSlot == 1) activePullY else 0f, activeSpec, label = "mbPlayY")
    val nextCx by animateFloatAsState(nextTargetX, activeSpec, label = "mbNextX")
    val nextCy by animateFloatAsState(restY + if (pressedSlot == 2) activePullY else 0f, activeSpec, label = "mbNextY")

    val prevR by animateFloatAsState(
        targetValue = restSideR + when {
            pressedSlot == 0 -> with(density) { 6.5.dp.toPx() }
            hoveredSlot == 0 && pressedSlot >= 0 -> with(density) { 4.5.dp.toPx() }
            else -> 0f
        },
        animationSpec = blobSpring,
        label = "mbPrevR",
    )
    val playR by animateFloatAsState(
        targetValue = restPlayR + when {
            pressedSlot == 1 -> with(density) { 8.dp.toPx() }
            hoveredSlot == 1 && pressedSlot >= 0 -> with(density) { 4.dp.toPx() }
            else -> 0f
        },
        animationSpec = blobSpring,
        label = "mbPlayR",
    )
    val nextR by animateFloatAsState(
        targetValue = restSideR + when {
            pressedSlot == 2 -> with(density) { 6.5.dp.toPx() }
            hoveredSlot == 2 && pressedSlot >= 0 -> with(density) { 4.5.dp.toPx() }
            else -> 0f
        },
        animationSpec = blobSpring,
        label = "mbNextR",
    )
    val dragProximity = if (pressedSlot >= 0 && maxPullX > 0f) {
        (abs(activePullX) / maxPullX).coerceIn(0f, 1f)
    } else 0f
    val blendK by animateFloatAsState(
        targetValue = blendMaxPx * dragProximity,
        animationSpec = spring(dampingRatio = 0.78f, stiffness = 520f),
        label = "mbBlendK",
    )
    val pressAmt by animateFloatAsState(
        targetValue = if (pressedSlot >= 0) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.8f, stiffness = 450f),
        label = "mbPressAmt",
    )

    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceEvenly,
    ) {
        SquareToggleGlyph(
            icon = Icons.Rounded.Shuffle,
            contentDescription = "Shuffle",
            active = shuffleEnabled,
            transparent = transparentButtons,
            onClick = {
                haptics.play(if (shuffleEnabled) Haptic.ToggleOff else Haptic.ToggleOn)
                onToggleShuffle()
            },
        )

        Box(
            modifier = Modifier
                .width(clusterWidth)
                .height(clusterHeight)
                .pointerInput(previousEnabled, nextEnabled, isPlaying) {
                    val slotCenters = listOf(
                        Offset(restPrevX, restY),
                        Offset(restPlayX, restY),
                        Offset(restNextX, restY),
                    )
                    fun nearestSlot(pos: Offset): Int {
                        if (abs(pos.y - restY) > restPlayR * 1.9f) return -1
                        if (pos.x < -restSideR * 0.5f || pos.x > size.width + restSideR * 0.5f) return -1
                        var best = -1
                        var bestDist = Float.MAX_VALUE
                        slotCenters.forEachIndexed { idx, c ->
                            val d = hypot(pos.x - c.x, pos.y - c.y)
                            if (d < bestDist) {
                                bestDist = d
                                best = idx
                            }
                        }
                        return if (bestDist <= restPlayR * 1.75f) best else -1
                    }
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val startSlot = nearestSlot(down.position)
                        if (startSlot < 0) return@awaitEachGesture
                        pressedSlot = startSlot
                        hoveredSlot = startSlot
                        dragOrigin = slotCenters[startSlot]
                        dragPos = down.position
                        down.consume()

                        var pointerId = down.id
                        var released = false
                        var targetSlot = startSlot
                        var maxDragDist = 0f
                        val tapSlopPx = 14.dp.toPx()
                        try {
                            while (true) {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull { it.id == pointerId }
                                    ?: event.changes.firstOrNull()
                                    ?: break
                                pointerId = change.id
                                if (!change.pressed) {
                                    released = true
                                    change.consume()
                                    break
                                }
                                dragPos = change.position
                                val dist = hypot(change.position.x - down.position.x, change.position.y - down.position.y)
                                if (dist > maxDragDist) maxDragDist = dist
                                val nowHover = nearestSlot(change.position)
                                if (nowHover != hoveredSlot) {
                                    hoveredSlot = nowHover
                                    if (nowHover >= 0) haptics.play(Haptic.Select)
                                }
                                targetSlot = hoveredSlot
                                change.consume()
                            }
                        } finally {
                            // Always reset even if a parent scroll/sheet cancels the gesture.
                            pressedSlot = -1
                            hoveredSlot = -1
                        }
                        val wasDragged = maxDragDist > tapSlopPx
                        if (released && targetSlot >= 0) {
                            when (targetSlot) {
                                0 -> if (previousEnabled && (!wasDragged || startSlot != 0)) {
                                    haptics.play(Haptic.SkipPrevious)
                                    onPrevious()
                                }
                                // Only a clean tap triggers Play/Pause; dragging Play around never toggles it.
                                1 -> if (!wasDragged) {
                                    haptics.play(if (isPlaying) Haptic.Pause else Haptic.Resume)
                                    onPlayPause()
                                }
                                2 -> if (nextEnabled && (!wasDragged || startSlot != 2)) {
                                    haptics.play(Haptic.SkipNext)
                                    onNext()
                                }
                            }
                        }
                    }
                },
        ) {
            if (!transparentButtons) {
                MetaballTransportGlassLayer(
                    prevCenter = Offset(prevCx, prevCy),
                    playCenter = Offset(playCx, playCy),
                    nextCenter = Offset(nextCx, nextCy),
                    prevRadius = prevR,
                    playRadius = playR,
                    nextRadius = nextR,
                    blendRadiusPx = blendK,
                    touchPos = dragPos,
                    pressAmount = pressAmt,
                    modifier = Modifier.fillMaxSize(),
                )
            }

            // Crisp un-distorted icons floating cleanly over each liquid droplet.
            val prevIconScale = 1f + ((prevR - restSideR) / restSideR) * 0.25f
            Box(
                modifier = Modifier
                    .offset {
                        IntOffset(
                            (prevCx - 24.dp.toPx()).roundToInt(),
                            (prevCy - 24.dp.toPx()).roundToInt(),
                        )
                    }
                    .size(48.dp)
                    .graphicsLayer {
                        scaleX = prevIconScale
                        scaleY = prevIconScale
                    },
                contentAlignment = Alignment.Center,
            ) {
                if (LocalClassicSkipIcons.current) {
                    Icon(
                        imageVector = androidx.compose.material.icons.Icons.Rounded.SkipPrevious,
                        contentDescription = stringResource(Res.string.widget_previous),
                        tint = Color.White.copy(alpha = if (previousEnabled) 1f else 0.35f),
                        modifier = Modifier.size(26.dp),
                    )
                } else {
                    SquareDrawableIcon(
                        icon = Res.drawable.ic_player_previous,
                        contentDescription = stringResource(Res.string.widget_previous),
                        size = 24.dp,
                        alpha = if (previousEnabled) 1f else 0.35f,
                    )
                }
            }

            val playIconScale = 1f + ((playR - restPlayR) / restPlayR) * 0.22f
            Box(
                modifier = Modifier
                    .offset {
                        IntOffset(
                            (playCx - 28.dp.toPx()).roundToInt(),
                            (playCy - 28.dp.toPx()).roundToInt(),
                        )
                    }
                    .size(56.dp)
                    .graphicsLayer {
                        scaleX = playIconScale
                        scaleY = playIconScale
                    },
                contentAlignment = Alignment.Center,
            ) {
                if (isLoading) {
                    CircularProgressIndicator(
                        color = Color.White.copy(alpha = 0.6f),
                        strokeWidth = 2.5.dp,
                        modifier = Modifier.size(52.dp),
                    )
                }
                Crossfade(
                    targetState = isPlaying,
                    animationSpec = tween(180),
                    label = "squarePlayPause",
                ) { playing ->
                    SquareDrawableIcon(
                        icon = if (playing) Res.drawable.ic_player_pause else Res.drawable.ic_player_play,
                        contentDescription = stringResource(if (playing) Res.string.pause else Res.string.play),
                        size = 30.dp,
                        alpha = 1f,
                    )
                }
            }

            val nextIconScale = 1f + ((nextR - restSideR) / restSideR) * 0.25f
            Box(
                modifier = Modifier
                    .offset {
                        IntOffset(
                            (nextCx - 24.dp.toPx()).roundToInt(),
                            (nextCy - 24.dp.toPx()).roundToInt(),
                        )
                    }
                    .size(48.dp)
                    .graphicsLayer {
                        scaleX = nextIconScale
                        scaleY = nextIconScale
                    },
                contentAlignment = Alignment.Center,
            ) {
                if (LocalClassicSkipIcons.current) {
                    Icon(
                        imageVector = androidx.compose.material.icons.Icons.Rounded.SkipNext,
                        contentDescription = stringResource(Res.string.widget_next),
                        tint = Color.White.copy(alpha = if (nextEnabled) 1f else 0.35f),
                        modifier = Modifier.size(26.dp),
                    )
                } else {
                    SquareDrawableIcon(
                        icon = Res.drawable.ic_player_next,
                        contentDescription = stringResource(Res.string.widget_next),
                        size = 24.dp,
                        alpha = if (nextEnabled) 1f else 0.35f,
                    )
                }
            }
        }

        SquareToggleGlyph(
            icon = if (repeatMode == RepeatModes.ONE) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat,
            contentDescription = "Repeat",
            active = repeatMode != RepeatModes.OFF,
            transparent = transparentButtons,
            onClick = {
                haptics.play(Haptic.Select)
                onCycleRepeat()
            },
        )
    }
}

/**
 * Bottom segmented frosted capsule (44dp tall, 88% width)
 * switching between Cover, Lyrics, Queue, Playback Effects (Sliders), and Track Info.
 */
@Composable
internal fun SquareBottomPanelPill(
    stage: SquareStage,
    effectsActive: Boolean,
    onSelectStage: (SquareStage) -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptics = rememberHaptics()
    val stages = remember {
        listOf(
            Triple(SquareStage.COVER, Icons.Rounded.Album, "Cover"),
            Triple(SquareStage.LYRICS, NocturneIcons.LyricsQuote, "Lyrics"),
            Triple(SquareStage.QUEUE, NocturneIcons.Queue, "Queue"),
            Triple(SquareStage.EFFECTS, Icons.Rounded.Tune, "Effects"),
            Triple(SquareStage.INFO, Icons.Rounded.Info, "Info"),
        )
    }
    val selectedIndex = stages.indexOfFirst { it.first == stage }.coerceAtLeast(0)
    var dragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(selectedIndex.toFloat()) }
    var lastHapticIndex by remember { mutableIntStateOf(selectedIndex) }

    val animatedIndex by animateFloatAsState(
        targetValue = if (dragging) dragFraction else selectedIndex.toFloat(),
        animationSpec = if (dragging) {
            spring(dampingRatio = 0.9f, stiffness = 1400f)
        } else {
            spring(dampingRatio = 0.68f, stiffness = 360f)
        },
        label = "squarePillSlide",
    )
    val density = LocalDensity.current
    val activeAmt by animateFloatAsState(
        targetValue = if (dragging) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.62f, stiffness = 440f),
        label = "squarePillActiveAmt",
    )
    val lensScaleX by animateFloatAsState(
        targetValue = if (dragging) 1.18f else 1f,
        animationSpec = spring(dampingRatio = 0.58f, stiffness = 420f),
        label = "squarePillLensScaleX",
    )
    val lensScaleY by animateFloatAsState(
        targetValue = if (dragging) 1.38f else 1f,
        animationSpec = spring(dampingRatio = 0.56f, stiffness = 420f),
        label = "squarePillLensScaleY",
    )

    // Extra vertical headroom (52dp container around slender 38dp pill) for the AGSL RenderEffect lens.
    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth(0.90f)
            .height(52.dp)
            .pointerInput(stages, stage) {
                val count = stages.size
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val widthPx = size.width.coerceAtLeast(1).toFloat()
                    fun fractionFor(x: Float): Float =
                        ((x / widthPx) * count - 0.5f).coerceIn(0f, (count - 1).toFloat())
                    val startFrac = fractionFor(down.position.x)
                    val startIdx = startFrac.roundToInt().coerceIn(0, count - 1)
                    dragging = true
                    dragFraction = startFrac
                    lastHapticIndex = startIdx
                    haptics.play(Haptic.Select)
                    down.consume()

                    var moved = false
                    var pointerId = down.id
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == pointerId }
                            ?: event.changes.firstOrNull()
                            ?: break
                        pointerId = change.id
                        if (!change.pressed) {
                            change.consume()
                            break
                        }
                        if (abs(change.position.x - down.position.x) > 8f) moved = true
                        val f = fractionFor(change.position.x)
                        dragFraction = f
                        val hovered = f.roundToInt().coerceIn(0, count - 1)
                        if (hovered != lastHapticIndex) {
                            lastHapticIndex = hovered
                            haptics.play(Haptic.Select)
                        }
                        change.consume()
                    }

                    val chosen = dragFraction.roundToInt().coerceIn(0, count - 1)
                    dragging = false
                    val target = stages[chosen].first
                    if (!moved && target == stage && target != SquareStage.COVER) {
                        onSelectStage(SquareStage.COVER)
                    } else {
                        onSelectStage(target)
                    }
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        val innerPadPx = with(density) { 4.dp.toPx() }
        val pillHeightPx = with(density) { 38.dp.toPx() }
        val totalWidthPx = with(density) { maxWidth.toPx() }
        val totalHeightPx = with(density) { maxHeight.toPx() }
        val slotWidthPx = ((totalWidthPx - innerPadPx * 2f) / stages.size).coerceAtLeast(1f)
        val lensCenterX = innerPadPx + (animatedIndex + 0.5f) * slotWidthPx
        val lensCenterY = totalHeightPx * 0.5f
        val lensHalfW = (slotWidthPx * 0.5f) * lensScaleX
        val lensHalfH = ((pillHeightPx - innerPadPx * 2f) * 0.5f) * lensScaleY

        // Entire pill + icons sit inside the real AGSL RenderEffect liquid-glass lens so
        // the curved bubble physically refracts & chromatically disperses the icons beneath it.
        Box(
            modifier = Modifier
                .fillMaxSize()
                .liquidGlassPillLens(
                    lensCenterPx = Offset(lensCenterX, lensCenterY),
                    lensHalfSizePx = Offset(lensHalfW, lensHalfH),
                    refractionStrength = with(density) { 16.dp.toPx() },
                    activeAmount = activeAmt,
                ),
            contentAlignment = Alignment.Center,
        ) {
            // Slender frosted capsule track
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(38.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.13f))
                    .border(0.75.dp, Color.White.copy(alpha = 0.22f), CircleShape),
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(38.dp)
                    .padding(horizontal = 4.dp, vertical = 3.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                stages.forEachIndexed { idx, (target, icon, label) ->
                    val isSelected = if (dragging) {
                        dragFraction.roundToInt().coerceIn(0, stages.lastIndex) == idx
                    } else {
                        target == stage
                    }
                    val marked = target == SquareStage.EFFECTS && effectsActive
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxSize(),
                    contentAlignment = Alignment.Center,
                ) {
                    if (marked && !isSelected) {
                        Box(
                            Modifier
                                .size(28.dp)
                                .background(
                                    Brush.radialGradient(
                                        listOf(Color.White.copy(alpha = 0.26f), Color.Transparent),
                                    ),
                                    CircleShape,
                                ),
                        )
                    }
                    Icon(
                        imageVector = icon,
                        contentDescription = label,
                        tint = when {
                            isSelected -> Color.White
                            marked -> Color.White.copy(alpha = 0.88f)
                            else -> Color.White.copy(alpha = 0.62f)
                        },
                        modifier = Modifier.size(17.dp),
                    )
                }
            }
        }
        }
    }
}

@Composable
private fun SquarePillTab(
    icon: ImageVector,
    label: String,
    selected: Boolean,
    marked: Boolean = false,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .liquidGlassPress(inflateScale = 1.08f, maxLeanPx = 4f, glowAlpha = 0.24f, washAlpha = 0.10f)
            .clip(CircleShape)
            .background(if (selected) Color.White.copy(alpha = 0.22f) else Color.Transparent)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        if (marked && !selected) {
            Box(
                Modifier
                    .size(28.dp)
                    .background(
                        Brush.radialGradient(
                            listOf(Color.White.copy(alpha = 0.26f), Color.Transparent),
                        ),
                        CircleShape,
                    ),
            )
        }
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = when {
                selected -> Color.White
                marked -> Color.White.copy(alpha = 0.9f)
                else -> Color.White.copy(alpha = 0.62f)
            },
            modifier = Modifier.size(20.dp),
        )
    }
}

@Composable
internal fun SquareGlassDisc(
    size: Dp,
    enabled: Boolean = true,
    highlighted: Boolean = false,
    transparent: Boolean = false,
    onClick: () -> Unit,
    content: @Composable () -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    Box(
        modifier = Modifier
            .size(size)
            .liquidGlassPress(
                enabled = enabled,
                shape = CircleShape,
                maxLeanPx = 11f,
                glowAlpha = if (highlighted) 0.34f else 0.26f,
                washAlpha = if (highlighted) 0.16f else 0.11f,
            )
            .clip(CircleShape)
            .then(
                if (transparent) {
                    Modifier
                } else {
                    Modifier
                        .background(
                            Color.White.copy(alpha = if (highlighted) 0.22f else 0.14f),
                        )
                        .border(
                            width = 0.75.dp,
                            color = Color.White.copy(alpha = if (highlighted) 0.34f else 0.20f),
                            shape = CircleShape,
                        )
                },
            )
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                enabled = enabled,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        content()
    }
}

@Composable
private fun SquareToggleGlyph(
    icon: ImageVector,
    contentDescription: String,
    active: Boolean,
    transparent: Boolean = false,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .size(40.dp)
            .clip(CircleShape)
            .background(if (active && !transparent) Color.White.copy(alpha = 0.18f) else Color.Transparent)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = if (active) Color.White else Color.White.copy(alpha = 0.55f),
            modifier = Modifier.size(22.dp),
        )
    }
}

@Composable
private fun SquareDrawableIcon(
    icon: DrawableResource,
    contentDescription: String,
    size: Dp,
    alpha: Float,
) {
    Icon(
        painter = painterResource(icon),
        contentDescription = contentDescription,
        tint = Color.White.copy(alpha = alpha),
        modifier = Modifier.size(size),
    )
}

private data class PlaybackPreset(
    val label: String,
    val speed: Float,
    val pitch: Float,
    val reverb: Float = 0f,
)

private val PlaybackEffectPresets = listOf(
    PlaybackPreset("Original", 1.0f, 1.0f, 0f),
    PlaybackPreset("Slowed + Reverb", 0.85f, 0.92f, 0.55f),
    PlaybackPreset("Sped Up", 1.25f, 1.25f, 0f),
    PlaybackPreset("Deep Slowed", 0.78f, 0.82f, 0.65f),
    PlaybackPreset("Nightcore", 1.25f, 1.22f, 0f),
)

/**
 * Square-style inline Audio Effects panel (opened from the Sliders tab):
 * Speed, Pitch, Room Reverb (EnvironmentalReverb), Karaoke Vocal Remover (DUET STFT),
 * Square effect presets, and one-tap Reset.
 */
@Composable
internal fun SquareEffectsPanel(
    speed: Float,
    pitch: Float,
    reverb: Float,
    vocalReduction: Float,
    onSpeedChange: (Float) -> Unit,
    onPitchChange: (Float) -> Unit,
    onReverbChange: (Float) -> Unit,
    onVocalReductionChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptics = rememberHaptics()
    val modified = speed != 1.0f || pitch != 1.0f || reverb > 0.005f || vocalReduction > 0.005f
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Presets row
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            PlaybackEffectPresets.forEach { preset ->
                val active = kotlin.math.abs(speed - preset.speed) < 0.02f &&
                    kotlin.math.abs(pitch - preset.pitch) < 0.02f &&
                    kotlin.math.abs(reverb - preset.reverb) < 0.03f
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(
                            if (active) Color.White else Color.White.copy(alpha = 0.14f),
                        )
                        .border(
                            0.75.dp,
                            Color.White.copy(alpha = if (active) 0.8f else 0.22f),
                            CircleShape,
                        )
                        .clickable {
                            haptics.play(Haptic.Select)
                            onSpeedChange(preset.speed)
                            onPitchChange(preset.pitch)
                            onReverbChange(preset.reverb)
                        }
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                ) {
                    Text(
                        text = preset.label,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = if (active) Color.Black else Color.White,
                    )
                }
            }
        }

        // Audio FX controls card
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(22.dp))
                .background(Color.White.copy(alpha = 0.10f))
                .border(0.75.dp, Color.White.copy(alpha = 0.18f), RoundedCornerShape(22.dp))
                .padding(16.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Audio Effects",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                    )
                    if (modified) {
                        Row(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = 0.16f))
                                .clickable {
                                    haptics.play(Haptic.Tap)
                                    onSpeedChange(1.0f)
                                    onPitchChange(1.0f)
                                    onReverbChange(0f)
                                    onVocalReductionChange(0f)
                                }
                                .padding(horizontal = 10.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = "Reset",
                                tint = Color.White,
                                modifier = Modifier.size(14.dp),
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = "Reset",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = Color.White,
                            )
                        }
                    }
                }

                // Speed slider
                Column {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = "Speed",
                            style = MaterialTheme.typography.bodyMedium,
                            color = Color.White.copy(alpha = 0.78f),
                        )
                        Text(
                            text = "%.2fx".format(Locale.ROOT, speed),
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = Color.White,
                        )
                    }
                    Slider(
                        value = speed,
                        onValueChange = { raw ->
                            val snapped = (raw * 20f).roundToInt() / 20f
                            onSpeedChange(snapped.coerceIn(0.5f, 2.0f))
                        },
                        valueRange = 0.5f..2.0f,
                        colors = SliderDefaults.colors(
                            thumbColor = Color.White,
                            activeTrackColor = Color.White,
                            inactiveTrackColor = Color.White.copy(alpha = 0.24f),
                        ),
                    )
                }

                HorizontalDivider(color = Color.White.copy(alpha = 0.12f))

                // Pitch slider
                Column {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = "Pitch",
                            style = MaterialTheme.typography.bodyMedium,
                            color = Color.White.copy(alpha = 0.78f),
                        )
                        Text(
                            text = "%.2fx".format(Locale.ROOT, pitch),
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = Color.White,
                        )
                    }
                    Slider(
                        value = pitch,
                        onValueChange = { raw ->
                            val snapped = (raw * 20f).roundToInt() / 20f
                            onPitchChange(snapped.coerceIn(0.5f, 2.0f))
                        },
                        valueRange = 0.5f..2.0f,
                        colors = SliderDefaults.colors(
                            thumbColor = Color.White,
                            activeTrackColor = Color.White,
                            inactiveTrackColor = Color.White.copy(alpha = 0.24f),
                        ),
                    )
                }

                HorizontalDivider(color = Color.White.copy(alpha = 0.12f))

                // Room Reverb slider (Square's EnvironmentalReverb)
                Column {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = "Reverb",
                            style = MaterialTheme.typography.bodyMedium,
                            color = Color.White.copy(alpha = 0.78f),
                        )
                        Text(
                            text = if (reverb <= 0.005f) "Off" else "${(reverb * 100f).roundToInt()}%",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = Color.White,
                        )
                    }
                    Slider(
                        value = reverb,
                        onValueChange = { raw ->
                            val snapped = (raw * 20f).roundToInt() / 20f
                            onReverbChange(snapped.coerceIn(0f, 1f))
                        },
                        valueRange = 0f..1f,
                        colors = SliderDefaults.colors(
                            thumbColor = Color.White,
                            activeTrackColor = Color.White,
                            inactiveTrackColor = Color.White.copy(alpha = 0.24f),
                        ),
                    )
                }

                HorizontalDivider(color = Color.White.copy(alpha = 0.12f))

                // Vocal Remover (Karaoke) slider — uses local drag state & 5% snap guard to prevent UI freeze.
                var localVocal by remember(vocalReduction) { mutableFloatStateOf(vocalReduction) }
                Column {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = "Vocal Remover (Karaoke)",
                            style = MaterialTheme.typography.bodyMedium,
                            color = Color.White.copy(alpha = 0.78f),
                        )
                        Text(
                            text = if (localVocal <= 0.005f) "Off" else "${(localVocal * 100f).roundToInt()}%",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = Color.White,
                        )
                    }
                    Slider(
                        value = localVocal,
                        onValueChange = { raw ->
                            localVocal = ((raw * 20f).roundToInt() / 20f).coerceIn(0f, 1f)
                        },
                        onValueChangeFinished = {
                            if (abs(localVocal - vocalReduction) >= 0.005f) {
                                onVocalReductionChange(localVocal)
                            }
                        },
                        valueRange = 0f..1f,
                        colors = SliderDefaults.colors(
                            thumbColor = Color.White,
                            activeTrackColor = Color.White,
                            inactiveTrackColor = Color.White.copy(alpha = 0.24f),
                        ),
                    )
                }
            }
        }
    }
}

/**
 * Inline Track Info & Credits panel shown when the Info tab is selected.
 */
@Composable
internal fun SquareTrackInfoPanel(
    song: Song,
    onOpenAlbum: (String) -> Unit,
    onOpenArtist: (String?, String) -> Unit,
    onOpenAudioPipeline: () -> Unit,
    modifier: Modifier = Modifier,
    onUpgradeQuality: (() -> Unit)? = null,
    upgradeQualityInProgress: Boolean = false,
) {
    val nerdStats by NerdStats.current.collectAsStateWithLifecycle()
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(22.dp))
                .background(Color.White.copy(alpha = 0.10f))
                .border(0.75.dp, Color.White.copy(alpha = 0.18f), RoundedCornerShape(22.dp))
                .padding(16.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Track Details",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                )
                SquareInfoRow("Title", song.title)
                HorizontalDivider(color = Color.White.copy(alpha = 0.12f))
                SquareInfoRow(
                    label = "Artist",
                    value = song.artist,
                    onClick = { onOpenArtist(song.artistId, song.artist) },
                )
                song.albumName?.takeIf { it.isNotBlank() }?.let { album ->
                    HorizontalDivider(color = Color.White.copy(alpha = 0.12f))
                    SquareInfoRow(
                        label = "Album",
                        value = album,
                        onClick = song.albumId?.let { id -> { onOpenAlbum(id) } },
                    )
                }
                song.playbackSource?.takeIf { it.isNotBlank() }?.let { src ->
                    HorizontalDivider(color = Color.White.copy(alpha = 0.12f))
                    SquareInfoRow("Playing From", src)
                }
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(22.dp))
                .background(Color.White.copy(alpha = 0.10f))
                .border(0.75.dp, Color.White.copy(alpha = 0.18f), RoundedCornerShape(22.dp))
                .clickable { onOpenAudioPipeline() }
                .padding(16.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Audio Stream",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                )
                val stats = nerdStats
                if (stats != null) {
                    stats.mimeType?.let { SquareInfoRow("Format", it.substringAfter('/').uppercase(Locale.ROOT)) }
                    stats.bitrateKbps?.let { SquareInfoRow("Bitrate", "$it kbps") }
                    stats.sampleRateHz?.let { SquareInfoRow("Sample Rate", "%.1f kHz".format(Locale.ROOT, it / 1000f)) }
                    stats.bitDepth?.let { SquareInfoRow("Bit Depth", "$it-bit") }
                } else {
                    Text(
                        text = "Tap to inspect audio pipeline & output",
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color.White.copy(alpha = 0.65f),
                    )
                }
                if (onUpgradeQuality != null) {
                    Spacer(Modifier.height(4.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color.White.copy(alpha = if (upgradeQualityInProgress) 0.12f else 0.22f))
                            .border(0.75.dp, Color.White.copy(alpha = 0.28f), RoundedCornerShape(14.dp))
                            .clickable { if (!upgradeQualityInProgress) onUpgradeQuality() }
                            .padding(vertical = 10.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = if (upgradeQualityInProgress) "Upgrading quality…" else "Upgrade Quality",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = Color.White.copy(alpha = if (upgradeQualityInProgress) 0.7f else 1f),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SquareInfoRow(
    label: String,
    value: String,
    onClick: (() -> Unit)? = null,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = Color.White.copy(alpha = 0.6f),
        )
        Spacer(Modifier.width(12.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp),
            fontWeight = FontWeight.Medium,
            color = Color.White,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.End,
            modifier = Modifier.weight(1f, fill = false),
        )
    }
}

/**
 * Ported from Square's CoverAura: slow-drifting caustic light beams in the artwork's
 * palette behind the player controls, frozen when paused.
 */
@Composable
internal fun SquareCoverAura(
    imageUrl: String?,
    playing: Boolean,
    modifier: Modifier = Modifier,
) {
    val palette = rememberArtworkColors(imageUrl)
    val colors = palette.colors
    if (colors.isEmpty()) return

    val blended = colors.mapIndexed { index, target ->
        animateColorAsState(
            targetValue = target,
            animationSpec = tween(700),
            label = "squareAura$index",
        ).value
    }

    val transition = rememberInfiniteTransition(label = "squareAura")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(AURA_CYCLE_MS, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "squareAuraPhase",
    )

    val frozen = remember { mutableFloatStateOf(0f) }
    if (playing) frozen.floatValue = phase
    val turn = frozen.floatValue * AURA_TAU

    Canvas(
        modifier
            .fillMaxSize()
            .blur(48.dp),
    ) {
        repeat(3) { index ->
            val color = blended[index % blended.size]
            val angle = turn * AURA_DRIFT[index] + index * (AURA_TAU / 3f)
            val centre = Offset(
                x = size.width * (0.5f + 0.34f * cos(angle)),
                y = size.height * (0.42f + 0.30f * sin(angle * 2f)),
            )
            val radius = size.maxDimension * 0.62f
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(color.copy(alpha = 0.42f), Color.Transparent),
                    center = centre,
                    radius = radius,
                ),
                radius = radius,
                center = centre,
            )
        }
        repeat(2) { index ->
            val color = blended[(index + 1) % blended.size]
            val angle = turn * AURA_BEAM[index] + index * 1.7f
            rotate(degrees = 20f * sin(angle) + index * 40f - 20f) {
                auraBeam(
                    color = color,
                    offset = 0.5f + 0.42f * sin(angle * 0.5f + index),
                )
            }
        }
        repeat(3) { index ->
            val color = blended[(index + 2) % blended.size]
            val angle = turn * AURA_CAUSTIC[index] + index * 2.1f
            val centre = Offset(
                x = size.width * (0.5f + 0.40f * sin(angle)),
                y = size.height * (0.45f + 0.34f * cos(angle * 2f)),
            )
            val radius = size.minDimension * 0.10f
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color.White.copy(alpha = 0.24f),
                        color.copy(alpha = 0.34f),
                        Color.Transparent,
                    ),
                    center = centre,
                    radius = radius,
                ),
                radius = radius,
                center = centre,
            )
        }
    }
}

private fun DrawScope.auraBeam(color: Color, offset: Float) {
    val span = size.maxDimension * 2f
    val x = -span / 4f + span * offset
    val width = size.minDimension * 0.42f
    drawRect(
        brush = Brush.horizontalGradient(
            colorStops = arrayOf(
                0f to Color.Transparent,
                0.62f to color.copy(alpha = 0.22f),
                0.88f to color.copy(alpha = 0.38f),
                0.92f to color.copy(alpha = 0.05f),
                1f to Color.Transparent,
            ),
            startX = x,
            endX = x + width,
        ),
        topLeft = Offset(x, -span / 2f),
        size = Size(width, span * 1.5f),
    )
}

private const val AURA_CYCLE_MS = 60_000
private val AURA_DRIFT = floatArrayOf(1f, 2f, 3f)
private val AURA_BEAM = floatArrayOf(2f, 3f)
private val AURA_CAUSTIC = floatArrayOf(3f, 2f, 4f)
private const val AURA_TAU = (2 * Math.PI).toFloat()

/**
 * Ported from Square's KaraokeDial: a circular mic button that expands into a vertical
 * glass slider on touch/drag to dial vocal removal live over the lyrics panel.
 */
@Composable
internal fun SquareKaraokeDial(
    amount: Float,
    onChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    var open by remember { mutableStateOf(false) }
    var dragging by remember { mutableStateOf(false) }
    var pressed by remember { mutableStateOf(false) }
    val change by rememberUpdatedState(onChange)
    val latest = rememberUpdatedState(amount)
    val openNow = remember { mutableStateOf(false) }
    val density = LocalDensity.current
    var lastTouch by remember { mutableStateOf(0L) }

    LaunchedEffect(open, lastTouch) {
        if (!open) return@LaunchedEffect
        kotlinx.coroutines.delay(KARAOKE_IDLE_MS)
        open = false
    }

    val height by animateDpAsState(
        targetValue = if (open) KARAOKE_OPEN_HEIGHT else KARAOKE_CLOSED_SIZE,
        animationSpec = tween(220),
        label = "karaokeHeight",
    )
    val grip by animateFloatAsState(
        targetValue = when {
            dragging -> 1.08f
            pressed -> 0.94f
            else -> 1f
        },
        animationSpec = tween(140),
        label = "karaokeGrip",
    )
    val lit by animateFloatAsState(
        targetValue = if (pressed || dragging) 0.14f else 0f,
        animationSpec = tween(140),
        label = "karaokePress",
    )
    val fill by animateFloatAsState(
        targetValue = if (open) amount else 0f,
        animationSpec = tween(160),
        label = "karaokeFill",
    )
    val travelPx = with(density) { KARAOKE_OPEN_HEIGHT.toPx() } * 1.25f

    Box(
        modifier
            .width(KARAOKE_CLOSED_SIZE)
            .height(height)
            .graphicsLayer {
                scaleX = grip
                scaleY = grip
            }
            .clip(CircleShape)
            .background(Color.White.copy(alpha = if (amount > 0f) 0.22f else 0.14f))
            .border(0.75.dp, Color.White.copy(alpha = 0.28f), CircleShape)
            .pointerInput(Unit) {
                awaitEachGesture {
                    val first = awaitFirstDown(
                        requireUnconsumed = false,
                        pass = PointerEventPass.Initial,
                    )
                    first.consume()
                    pressed = true
                    lastTouch = System.currentTimeMillis()
                    var moved = 0f
                    var level = latest.value
                    openNow.value = open

                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        val pointer = event.changes.firstOrNull { it.id == first.id } ?: break
                        if (!pointer.pressed) break
                        val step = pointer.positionChange().y
                        pointer.consume()
                        if (step != 0f) {
                            moved += abs(step)
                            if (!openNow.value && moved >= viewConfiguration.touchSlop) {
                                openNow.value = true
                                open = true
                                level = latest.value
                            }
                            if (openNow.value) {
                                dragging = true
                                level = (level - step / travelPx).coerceIn(0f, 1f)
                                if (level < KARAOKE_OFF_BELOW) level = 0f
                                change(level)
                                lastTouch = System.currentTimeMillis()
                            }
                        }
                    }

                    dragging = false
                    pressed = false
                    if (moved < viewConfiguration.touchSlop) {
                        open = !open
                        openNow.value = open
                        lastTouch = System.currentTimeMillis()
                    }
                }
            },
        contentAlignment = Alignment.BottomCenter,
    ) {
        if (lit > 0f) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(height)
                    .background(Color.White.copy(alpha = lit)),
            )
        }
        if (fill > 0f) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(height * fill)
                    .background(Color.White.copy(alpha = 0.28f)),
            )
        }
        Icon(
            imageVector = if (amount > 0f) Icons.Rounded.Mic else Icons.Rounded.MicNone,
            contentDescription = "Vocal Remover",
            tint = Color.White,
            modifier = Modifier
                .align(if (open) Alignment.BottomCenter else Alignment.Center)
                .padding(bottom = if (open) 11.dp else 0.dp)
                .size(20.dp),
        )
    }
}

private val KARAOKE_CLOSED_SIZE = 44.dp
private val KARAOKE_OPEN_HEIGHT = 136.dp
private const val KARAOKE_IDLE_MS = 2_600L
private const val KARAOKE_OFF_BELOW = 0.04f
