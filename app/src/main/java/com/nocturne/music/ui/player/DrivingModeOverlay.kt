package com.nocturne.music.ui.player

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.nocturne.music.data.model.Song
import com.nocturne.music.ui.theme.BricolageGrotesque
import com.nocturne.music.ui.theme.InterFont
import com.nocturne.music.ui.theme.NocturneUiTokens
import kotlinx.coroutines.delay

/**
 * Passive triple-tap detector (within [windowMs] between consecutive taps) that never consumes
 * pointer events, keeping normal single-tap, double-tap, and drag interactions intact.
 */
fun Modifier.tripleTapDetector(
    windowMs: Long = 450L,
    onTripleTap: () -> Unit,
): Modifier = this.pointerInput(windowMs, onTripleTap) {
    var tapCount = 0
    var lastTapMs = 0L
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        val downTime = down.uptimeMillis
        val downPos = down.position
        var movedTooFar = false
        while (true) {
            val event = awaitPointerEvent(pass = PointerEventPass.Initial)
            val change = event.changes.firstOrNull { it.id == down.id } ?: break
            if ((change.position - downPos).getDistance() > viewConfiguration.touchSlop) {
                movedTooFar = true
            }
            if (!change.pressed) {
                if (!movedTooFar && (change.uptimeMillis - downTime) < 350L) {
                    val now = change.uptimeMillis
                    if (now - lastTapMs <= windowMs) {
                        tapCount++
                    } else {
                        tapCount = 1
                    }
                    lastTapMs = now
                    if (tapCount >= 3) {
                        tapCount = 0
                        lastTapMs = 0L
                        onTripleTap()
                    }
                } else if (movedTooFar) {
                    tapCount = 0
                }
                break
            }
        }
    }
}

private fun Context.findActivity(): Activity? {
    var ctx = this
    while (ctx is ContextWrapper) {
        if (ctx is Activity) return ctx
        ctx = ctx.baseContext
    }
    return null
}

/**
 * Full-screen Nocturne UI Driving Mode overlay.
 * - Single tap: toggle play/pause
 * - Swipe left (< -120f): next track
 * - Swipe right (> 120f): previous track
 * - Swipe up (< -120f): open large-button Queue sheet
 * - Triple tap, long press, or EXIT button: exit Driving Mode
 */
/** Thin host wrapper extracted outside BitChordApp to keep its bytecode under the JVM 64 KB method limit. */
@Composable
fun DrivingModeHost(
    visible: Boolean,
    song: Song?,
    isPlaying: Boolean,
    positionMs: Long,
    durationMs: Long,
    queue: List<Song>,
    currentIndex: Int,
    onTogglePlayPause: () -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    onSelectQueueItem: (Int) -> Unit,
    onExit: () -> Unit,
) {
    DrivingModeOverlay(
        visible = visible,
        song = song,
        isPlaying = isPlaying,
        positionMs = positionMs,
        durationMs = durationMs,
        queue = queue,
        currentIndex = currentIndex,
        onTogglePlayPause = onTogglePlayPause,
        onNext = onNext,
        onPrevious = onPrevious,
        onSelectQueueItem = onSelectQueueItem,
        onExit = onExit,
    )
}

@Composable
fun DrivingModeOverlay(
    visible: Boolean,
    song: Song?,
    isPlaying: Boolean,
    positionMs: Long,
    durationMs: Long,
    queue: List<Song>,
    currentIndex: Int,
    onTogglePlayPause: () -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    onSelectQueueItem: (Int) -> Unit,
    onExit: () -> Unit,
) {
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    var queueOpen by remember { mutableStateOf(false) }
    var flashNonce by remember { mutableIntStateOf(0) }
    var flashLabel by remember { mutableStateOf("") }
    var showFlash by remember { mutableStateOf(false) }

    // Keep screen awake while Driving Mode is active.
    if (visible) {
        DisposableEffect(context) {
            val window = context.findActivity()?.window
            window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            onDispose {
                window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            }
        }
        BackHandler {
            if (queueOpen) {
                queueOpen = false
            } else {
                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                onExit()
            }
        }
    }

    LaunchedEffect(flashNonce) {
        if (flashNonce > 0) {
            showFlash = true
            delay(520L)
            showFlash = false
        }
    }

    LaunchedEffect(visible) {
        if (visible) {
            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
        } else {
            queueOpen = false
        }
    }

    val shape5 = remember { RoundedCornerShape(5.dp) }
    val progress = if (durationMs > 0L) (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) else 0f

    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(180)),
        exit = fadeOut(tween(180)),
        modifier = Modifier
            .fillMaxSize()
            .zIndex(200f),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(NocturneUiTokens.Black)
                .tripleTapDetector(windowMs = 450L) {
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    onExit()
                }
                .pointerInput(Unit) {
                    detectTapGestures(
                        onTap = {
                            if (!queueOpen) {
                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                flashLabel = if (isPlaying) "PAUSED" else "PLAYING"
                                flashNonce++
                                onTogglePlayPause()
                            }
                        },
                        onLongPress = {
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            onExit()
                        },
                    )
                }
                .pointerInput(queueOpen) {
                    if (queueOpen) return@pointerInput
                    var dragX = 0f
                    var dragY = 0f
                    detectDragGestures(
                        onDragStart = {
                            dragX = 0f
                            dragY = 0f
                        },
                        onDrag = { _, amount ->
                            dragX += amount.x
                            dragY += amount.y
                        },
                        onDragEnd = {
                            val absX = kotlin.math.abs(dragX)
                            val absY = kotlin.math.abs(dragY)
                            when {
                                absX > absY && dragX < -120f -> {
                                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                    flashLabel = "NEXT"
                                    flashNonce++
                                    onNext()
                                }
                                absX > absY && dragX > 120f -> {
                                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                    flashLabel = "PREVIOUS"
                                    flashNonce++
                                    onPrevious()
                                }
                                absY > absX && dragY < -120f -> {
                                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                    queueOpen = true
                                }
                            }
                        },
                    )
                },
        ) {
            // Top bar: subtle DRIVING MODE badge + EXIT button
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 16.dp)
                    .align(Alignment.TopCenter),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .clip(shape5)
                        .background(NocturneUiTokens.BlackFg)
                        .border(0.75.dp, NocturneUiTokens.BorderDark, shape5)
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                ) {
                    Text(
                        text = "DRIVING MODE",
                        fontFamily = InterFont,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.2.sp,
                        color = NocturneUiTokens.White.copy(alpha = 0.85f),
                    )
                }

                Box(
                    modifier = Modifier
                        .clip(shape5)
                        .background(NocturneUiTokens.BlackFg)
                        .border(0.75.dp, NocturneUiTokens.BorderDark, shape5)
                        .clickable {
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            onExit()
                        }
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                ) {
                    Text(
                        text = "EXIT",
                        fontFamily = InterFont,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.0.sp,
                        color = NocturneUiTokens.White,
                    )
                }
            }

            // Center: oversized track title, artist, and clear playback state indicator
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 28.dp)
                    .align(Alignment.Center),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = song?.title ?: "Nothing playing",
                    fontFamily = BricolageGrotesque,
                    fontSize = 36.sp,
                    lineHeight = 40.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = NocturneUiTokens.White,
                    textAlign = TextAlign.Center,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
                if (!song?.artist.isNullOrBlank()) {
                    Text(
                        text = song?.artist.orEmpty(),
                        fontFamily = BricolageGrotesque,
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Medium,
                        color = NocturneUiTokens.White.copy(alpha = 0.65f),
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                Spacer(Modifier.height(10.dp))

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .clip(shape5)
                        .background(NocturneUiTokens.BlackFg)
                        .border(0.75.dp, NocturneUiTokens.BorderDark, shape5)
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                ) {
                    Icon(
                        imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        contentDescription = null,
                        tint = NocturneUiTokens.White,
                        modifier = Modifier.size(22.dp),
                    )
                    Text(
                        text = if (showFlash && flashLabel.isNotEmpty()) flashLabel else if (isPlaying) "PLAYING" else "PAUSED",
                        fontFamily = InterFont,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.4.sp,
                        color = NocturneUiTokens.White,
                    )
                }
            }

            // Full-width thin progress bar along bottom edge
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .height(5.dp)
                    .background(NocturneUiTokens.BlackFg)
                    .align(Alignment.BottomCenter),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(progress)
                        .fillMaxHeight()
                        .background(NocturneUiTokens.White),
                )
            }

            // Swipe-up minimal large-button Queue sheet
            AnimatedVisibility(
                visible = queueOpen,
                enter = slideInVertically(tween(220)) { it } + fadeIn(tween(180)),
                exit = slideOutVertically(tween(200)) { it } + fadeOut(tween(150)),
                modifier = Modifier.fillMaxSize(),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(NocturneUiTokens.Black)
                        .statusBarsPadding()
                        .navigationBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "Queue",
                            fontFamily = BricolageGrotesque,
                            fontSize = 28.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = NocturneUiTokens.White,
                        )
                        Box(
                            modifier = Modifier
                                .size(52.dp)
                                .clip(shape5)
                                .background(NocturneUiTokens.BlackFg)
                                .border(0.75.dp, NocturneUiTokens.BorderDark, shape5)
                                .clickable { queueOpen = false },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Close queue",
                                tint = NocturneUiTokens.White,
                                modifier = Modifier.size(28.dp),
                            )
                        }
                    }

                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        itemsIndexed(queue) { index, item ->
                            val isCurrent = index == currentIndex
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(shape5)
                                    .background(if (isCurrent) Color(0xFF262626) else NocturneUiTokens.BlackFg)
                                    .border(
                                        width = if (isCurrent) 1.5.dp else 0.75.dp,
                                        color = if (isCurrent) NocturneUiTokens.White else NocturneUiTokens.BorderDark,
                                        shape = shape5,
                                    )
                                    .clickable {
                                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                        onSelectQueueItem(index)
                                        queueOpen = false
                                    }
                                    .padding(horizontal = 18.dp, vertical = 18.dp),
                            ) {
                                Text(
                                    text = item.title,
                                    fontFamily = BricolageGrotesque,
                                    fontSize = 20.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = NocturneUiTokens.White,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                if (item.artist.isNotBlank()) {
                                    Spacer(Modifier.height(3.dp))
                                    Text(
                                        text = item.artist,
                                        fontFamily = InterFont,
                                        fontSize = 14.sp,
                                        color = NocturneUiTokens.White.copy(alpha = 0.65f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
