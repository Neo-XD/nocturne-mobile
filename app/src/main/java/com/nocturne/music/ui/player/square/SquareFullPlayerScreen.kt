package com.nocturne.music.ui.player.square

import androidx.activity.compose.BackHandler
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MicOff
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.Player
import coil3.compose.AsyncImage
import com.nocturne.music.data.NerdStats
import com.nocturne.music.data.lyrics.LyricLine
import com.nocturne.music.data.model.LikeStatus
import com.nocturne.music.data.model.Song
import com.nocturne.music.data.settings.AppSettings
import com.nocturne.music.ui.haptics.Haptic
import com.nocturne.music.ui.haptics.rememberHaptics
import com.nocturne.music.ui.player.AudioOutputKind
import com.nocturne.music.ui.player.AudioOutputSheet
import com.nocturne.music.ui.player.CanvasArtworkPlayer
import com.nocturne.music.ui.player.CanvasContentMode
import com.nocturne.music.ui.player.PlayerPlatform
import com.nocturne.music.ui.player.rememberArtworkColors
import com.nocturne.music.ui.player.rememberAudioOutputs
import com.nocturne.music.ui.player.rememberCanvasArtwork
import com.nocturne.music.ui.player.rememberOutputPicker
import com.nocturne.music.ui.squareglass.LiquidBottomTab
import com.nocturne.music.ui.squareglass.LiquidBottomTabs
import com.nocturne.music.ui.squareglass.LiquidButton
import com.nocturne.music.ui.squareglass.LiquidSlider
import com.nocturne.music.ui.squareglass.LocalGlassEffectConfig
import com.nocturne.music.ui.squareglass.backdrop.Backdrop
import com.nocturne.music.ui.squareglass.backdrop.backdrops.layerBackdrop
import com.nocturne.music.ui.squareglass.backdrop.backdrops.rememberLayerBackdrop
import com.nocturne.music.ui.squareglass.liquidGlass
import com.nocturne.music.ui.squareglass.rememberSquareGlassConfig
import com.nocturne.music.ui.squareglass.shapes.ContinuousCapsule
import com.nocturne.music.ui.squareglass.shapes.ContinuousRoundedRectangle
import dev.chrisbanes.haze.HazeState
import kotlin.math.abs
import kotlin.math.roundToInt

private enum class SquareStage(val label: String, val icon: ImageVector) {
    COVER("Cover", Icons.Rounded.Album),
    LYRICS("Lyrics", Icons.Rounded.Lyrics),
    QUEUE("Queue", Icons.Rounded.QueueMusic),
    EFFECTS("FX", Icons.Rounded.Tune),
    INFO("Info", Icons.Rounded.Info),
}

private data class SquareFxPreset(
    val name: String,
    val speed: Float,
    val pitch: Float,
    val reverb: Float,
    val vocalReduction: Float = 0f,
)

private val SQUARE_FX_PRESETS = listOf(
    SquareFxPreset("Original", 1.0f, 1.0f, 0.0f, 0.0f),
    SquareFxPreset("Slowed + Reverb", 0.85f, 0.85f, 0.55f, 0.0f),
    SquareFxPreset("Sped Up", 1.25f, 1.20f, 0.0f, 0.0f),
    SquareFxPreset("Deep Slowed", 0.78f, 0.75f, 0.70f, 0.0f),
    SquareFxPreset("Nightcore", 1.30f, 1.28f, 0.12f, 0.0f),
)

private val GlassInk = Color.White
private val GlassInkDim = Color.White.copy(alpha = 0.68f)

/** Full Square iOS 27 Liquid Glass Now Playing screen wired into Nocturne's playback stack. */
@Composable
fun SquareFullPlayerScreen(
    song: Song,
    accountName: String?,
    isPlaying: Boolean,
    isLoading: Boolean,
    position: com.nocturne.music.playback.PlaybackPosition,
    durationMs: Long,
    queue: List<Song>,
    queueIndex: Int,
    hasPrevious: Boolean,
    hasNext: Boolean,
    repeatMode: Int,
    shuffleEnabled: Boolean,
    likeStatus: LikeStatus,
    lyrics: List<LyricLine>?,
    lyricsUnavailable: Boolean,
    onCollapse: () -> Unit,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    onSeek: (Long) -> Unit,
    onToggleLike: () -> Unit,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
    onJumpTo: (Int) -> Unit,
    onRemoveFromQueue: (Int) -> Unit,
    onOpenMenu: () -> Unit,
    onOpenAlbum: (String) -> Unit,
    onOpenArtist: (String?, String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val positionState = remember(position) { derivedStateOf { position.positionMs } }
    val haptics = rememberHaptics()
    val glassConfig = rememberSquareGlassConfig().copy(darkGlass = true)
    val playerBackdrop = rememberLayerBackdrop()
    val hazeState = remember { HazeState() }

    val palette = rememberArtworkColors(song.thumbnailUrl)
    val accent by animateColorAsState(
        targetValue = palette.colors.firstOrNull()?.let { brightenForDarkGlass(it) }
            ?: Color(0xFF8EC5FF),
        animationSpec = tween(500),
        label = "squareAccent",
    )

    val canvas = rememberCanvasArtwork(song)
    var stage by remember { mutableStateOf(SquareStage.COVER) }
    var scrubMs by remember { mutableStateOf<Long?>(null) }
    var showAudioOutput by remember { mutableStateOf(false) }
    val openAudioOutput = rememberOutputPicker { showAudioOutput = true }

    val speed by AppSettings.playbackSpeed.collectAsStateWithLifecycle()
    val pitch by AppSettings.playbackPitch.collectAsStateWithLifecycle()
    val reverb by AppSettings.playbackReverb.collectAsStateWithLifecycle()
    val vocalReduction by AppSettings.vocalReduction.collectAsStateWithLifecycle()
    val anyEffectsActive = abs(speed - 1.0f) > 0.01f ||
        abs(pitch - 1.0f) > 0.01f ||
        reverb > 0.01f ||
        vocalReduction > 0.01f

    val outputs = rememberAudioOutputs()
    val cast by PlayerPlatform.host.castState.collectAsStateWithLifecycle()
    val watch by PlayerPlatform.host.watchOutput.collectAsStateWithLifecycle()
    val link by PlayerPlatform.host.deviceLink.collectAsStateWithLifecycle()
    val externalDeviceName: String? = remember(outputs, cast, watch, link) {
        val activeLinked = link.peers.firstOrNull { it.active }?.name?.takeIf { it.isNotBlank() }
        val activeCast = cast.connectedName?.takeIf { it.isNotBlank() }
        val activeWatch = if (watch.active) watch.name?.takeIf { it.isNotBlank() } ?: "Watch" else null
        val activeLocalExternal = outputs.firstOrNull { it.isActive && it.kind != AudioOutputKind.PHONE }
            ?.name?.takeIf { it.isNotBlank() }
        activeLinked ?: activeCast ?: activeWatch ?: activeLocalExternal
    }

    BackHandler(enabled = stage != SquareStage.COVER) {
        stage = SquareStage.COVER
    }

    CompositionLocalProvider(LocalGlassEffectConfig provides glassConfig) {
        Box(
            modifier = modifier
                .fillMaxSize()
                .background(Color(0xFF0A0A0E))
                .pointerInput(stage) {
                    if (stage != SquareStage.COVER) return@pointerInput
                    var dragY = 0f
                    detectVerticalDragGestures(
                        onDragStart = { dragY = 0f },
                        onDragEnd = {
                            if (dragY > 140f) onCollapse()
                            dragY = 0f
                        },
                        onDragCancel = { dragY = 0f },
                    ) { _, dragAmount ->
                        if (dragAmount > 0f) dragY += dragAmount
                    }
                },
        ) {
            // Backdrop recorded once for every liquid-glass surface on the player.
            Box(
                Modifier
                    .fillMaxSize()
                    .layerBackdrop(playerBackdrop),
            ) {
                if (!song.thumbnailUrl.isNullOrBlank()) {
                    AsyncImage(
                        model = song.thumbnailUrl,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxSize()
                            .blur(64.dp)
                            .graphicsLayer { alpha = 0.55f },
                    )
                }
                CoverAura(
                    colors = palette.colors.ifEmpty { listOf(accent, Color(0xFF28344A), Color(0xFF1A1E2E)) },
                    playing = isPlaying,
                    modifier = Modifier.fillMaxSize(),
                )
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                listOf(
                                    Color.Black.copy(alpha = 0.36f),
                                    Color.Black.copy(alpha = 0.24f),
                                    Color.Black.copy(alpha = 0.54f),
                                ),
                            ),
                        ),
                )
            }

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .systemBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 10.dp),
            ) {
                // Top bar: collapse, source/stage pill, audio output.
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    LiquidButton(
                        onClick = {
                            haptics.play(Haptic.Select)
                            onCollapse()
                        },
                        backdrop = playerBackdrop,
                        shape = CircleShape,
                        contentHeight = 42.dp,
                        contentPadding = 0.dp,
                        modifier = Modifier.size(42.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.KeyboardArrowDown,
                            contentDescription = "Collapse",
                            tint = GlassInk,
                            modifier = Modifier.size(24.dp),
                        )
                    }

                    val headerLabel = if (stage == SquareStage.COVER) {
                        song.playbackSource?.takeIf { it.isNotBlank() }
                            ?: song.albumName?.takeIf { it.isNotBlank() }
                            ?: "Now Playing"
                    } else {
                        stage.label
                    }
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .padding(horizontal = 12.dp)
                            .clickable(enabled = stage != SquareStage.COVER) {
                                haptics.play(Haptic.Select)
                                stage = SquareStage.COVER
                            }
                            .padding(vertical = 8.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = headerLabel,
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                            color = GlassInk,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }

                    LiquidButton(
                        onClick = {
                            haptics.play(Haptic.Select)
                            openAudioOutput()
                        },
                        backdrop = playerBackdrop,
                        shape = CircleShape,
                        contentHeight = 42.dp,
                        contentPadding = 0.dp,
                        modifier = Modifier.size(42.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Headphones,
                            contentDescription = "Audio Output",
                            tint = GlassInk,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }

                Spacer(Modifier.height(14.dp))

                // Middle stage: Cover / Lyrics / Queue / Effects / Info.
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentAlignment = Alignment.Center,
                ) {
                    Crossfade(
                        targetState = stage,
                        animationSpec = tween(220),
                        label = "squareStage",
                        modifier = Modifier.fillMaxSize(),
                    ) { currentStage ->
                        when (currentStage) {
                            SquareStage.COVER -> SquareCoverStage(
                                song = song,
                                canvas = canvas,
                                isPlaying = isPlaying,
                                hasPrevious = hasPrevious,
                                hasNext = hasNext,
                                onNext = onNext,
                                onPrevious = onPrevious,
                            )

                            SquareStage.LYRICS -> SquareLyricsStage(
                                lyrics = lyrics,
                                lyricsUnavailable = lyricsUnavailable,
                                position = positionState,
                                vocalReduction = vocalReduction,
                                accent = accent,
                                backdrop = playerBackdrop,
                                onSeek = onSeek,
                                onVocalReductionChange = AppSettings::setVocalReduction,
                            )

                            SquareStage.QUEUE -> SquareQueueStage(
                                queue = queue,
                                queueIndex = queueIndex,
                                accent = accent,
                                backdrop = playerBackdrop,
                                onJumpTo = onJumpTo,
                                onRemoveFromQueue = onRemoveFromQueue,
                            )

                            SquareStage.EFFECTS -> SquareEffectsStage(
                                speed = speed,
                                pitch = pitch,
                                reverb = reverb,
                                vocalReduction = vocalReduction,
                                anyEffectsActive = anyEffectsActive,
                                accent = accent,
                                backdrop = playerBackdrop,
                                onSpeedChange = AppSettings::setPlaybackSpeed,
                                onPitchChange = AppSettings::setPlaybackPitch,
                                onReverbChange = AppSettings::setPlaybackReverb,
                                onVocalReductionChange = AppSettings::setVocalReduction,
                            )

                            SquareStage.INFO -> SquareInfoStage(
                                song = song,
                                durationMs = durationMs,
                                backdrop = playerBackdrop,
                                onOpenAlbum = onOpenAlbum,
                                onOpenArtist = onOpenArtist,
                            )
                        }
                    }
                }

                Spacer(Modifier.height(16.dp))

                // Title + Artist + Like + More row.
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = 12.dp),
                    ) {
                        Text(
                            text = song.title,
                            style = MaterialTheme.typography.titleLarge.copy(
                                fontWeight = FontWeight.Bold,
                                fontSize = 21.sp,
                            ),
                            color = GlassInk,
                            maxLines = 1,
                            modifier = Modifier.basicMarquee(),
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = song.artist,
                            style = MaterialTheme.typography.bodyMedium,
                            color = GlassInkDim,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.clickable {
                                onOpenArtist(song.artistId, song.artist)
                            },
                        )
                    }

                    val liked = likeStatus == LikeStatus.LIKE
                    LiquidButton(
                        onClick = {
                            haptics.play(Haptic.Select)
                            onToggleLike()
                        },
                        backdrop = playerBackdrop,
                        shape = CircleShape,
                        contentHeight = 42.dp,
                        contentPadding = 0.dp,
                        modifier = Modifier.size(42.dp),
                    ) {
                        Icon(
                            imageVector = if (liked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                            contentDescription = "Like",
                            tint = if (liked) Color(0xFFFF5E7E) else GlassInk,
                            modifier = Modifier.size(20.dp),
                        )
                    }

                    Spacer(Modifier.width(8.dp))

                    LiquidButton(
                        onClick = {
                            haptics.play(Haptic.Select)
                            onOpenMenu()
                        },
                        backdrop = playerBackdrop,
                        shape = CircleShape,
                        contentHeight = 42.dp,
                        contentPadding = 0.dp,
                        modifier = Modifier.size(42.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.MoreHoriz,
                            contentDescription = "More",
                            tint = GlassInk,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                }

                Spacer(Modifier.height(10.dp))

                // Progress bar (Square's verbatim GlassProgressBar using LiquidSlider).
                GlassProgressBar(
                    positionMs = positionState,
                    durationMs = durationMs,
                    onSeek = onSeek,
                    accentColor = accent,
                    trackColor = Color.White.copy(alpha = 0.24f),
                    backdrop = playerBackdrop,
                    onScrub = { scrubMs = it },
                )

                val shownMs = scrubMs ?: positionState.value
                val remainingMs = (durationMs - shownMs).coerceAtLeast(0L)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = formatTimeMs(shownMs),
                        style = MaterialTheme.typography.labelSmall,
                        color = GlassInkDim,
                    )
                    Text(
                        text = "-${formatTimeMs(remainingMs)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = GlassInkDim,
                    )
                }

                Spacer(Modifier.height(10.dp))

                // Transport controls row.
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    LiquidButton(
                        onClick = {
                            haptics.play(Haptic.Select)
                            onToggleShuffle()
                        },
                        backdrop = playerBackdrop,
                        shape = CircleShape,
                        surfaceColor = if (shuffleEnabled) accent.copy(alpha = 0.28f) else Color.Unspecified,
                        contentHeight = 42.dp,
                        contentPadding = 0.dp,
                        modifier = Modifier.size(42.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Shuffle,
                            contentDescription = "Shuffle",
                            tint = if (shuffleEnabled) accent else GlassInkDim,
                            modifier = Modifier.size(20.dp),
                        )
                    }

                    LiquidButton(
                        onClick = {
                            haptics.play(Haptic.Select)
                            onPrevious()
                        },
                        backdrop = playerBackdrop,
                        enabled = hasPrevious,
                        shape = CircleShape,
                        contentHeight = 50.dp,
                        contentPadding = 0.dp,
                        modifier = Modifier.size(50.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.SkipPrevious,
                            contentDescription = "Previous",
                            tint = GlassInk,
                            modifier = Modifier.size(28.dp),
                        )
                    }

                    LiquidButton(
                        onClick = {
                            haptics.play(Haptic.Select)
                            onPlayPause()
                        },
                        backdrop = playerBackdrop,
                        shape = CircleShape,
                        surfaceColor = accent.copy(alpha = 0.26f),
                        contentHeight = 66.dp,
                        contentPadding = 0.dp,
                        modifier = Modifier.size(66.dp),
                    ) {
                        if (isLoading) {
                            CircularProgressIndicator(
                                color = GlassInk,
                                strokeWidth = 2.5.dp,
                                modifier = Modifier.size(26.dp),
                            )
                        } else {
                            Icon(
                                imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                contentDescription = if (isPlaying) "Pause" else "Play",
                                tint = GlassInk,
                                modifier = Modifier.size(34.dp),
                            )
                        }
                    }

                    LiquidButton(
                        onClick = {
                            haptics.play(Haptic.Select)
                            onNext()
                        },
                        backdrop = playerBackdrop,
                        enabled = hasNext,
                        shape = CircleShape,
                        contentHeight = 50.dp,
                        contentPadding = 0.dp,
                        modifier = Modifier.size(50.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.SkipNext,
                            contentDescription = "Next",
                            tint = GlassInk,
                            modifier = Modifier.size(28.dp),
                        )
                    }

                    val repeatActive = repeatMode != Player.REPEAT_MODE_OFF
                    LiquidButton(
                        onClick = {
                            haptics.play(Haptic.Select)
                            onCycleRepeat()
                        },
                        backdrop = playerBackdrop,
                        shape = CircleShape,
                        surfaceColor = if (repeatActive) accent.copy(alpha = 0.28f) else Color.Unspecified,
                        contentHeight = 42.dp,
                        contentPadding = 0.dp,
                        modifier = Modifier.size(42.dp),
                    ) {
                        Icon(
                            imageVector = if (repeatMode == Player.REPEAT_MODE_ONE) {
                                Icons.Rounded.RepeatOne
                            } else {
                                Icons.Rounded.Repeat
                            },
                            contentDescription = "Repeat",
                            tint = if (repeatActive) accent else GlassInkDim,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }

                Spacer(Modifier.height(14.dp))

                // Bottom panel switcher using Square's verbatim LiquidBottomTabs.
                LiquidBottomTabs(
                    selectedTabIndex = { stage.ordinal },
                    onTabSelected = { index ->
                        haptics.play(Haptic.Select)
                        stage = SquareStage.entries[index]
                    },
                    backdrop = playerBackdrop,
                    tabsCount = SquareStage.entries.size,
                    accentColor = accent,
                    containerColor = Color.Black.copy(alpha = 0.26f),
                    height = 46.dp,
                    lensDepth = 16.dp,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    SquareStage.entries.forEach { tab ->
                        val selected = stage == tab
                        val showFxDot = tab == SquareStage.EFFECTS && anyEffectsActive
                        LiquidBottomTab(
                            onClick = {
                                haptics.play(Haptic.Select)
                                stage = tab
                            },
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = tab.icon,
                                    contentDescription = tab.label,
                                    tint = if (selected) GlassInk else GlassInkDim,
                                    modifier = Modifier.size(20.dp),
                                )
                                if (showFxDot) {
                                    Box(
                                        Modifier
                                            .align(Alignment.TopEnd)
                                            .size(6.dp)
                                            .clip(CircleShape)
                                            .background(accent),
                                    )
                                }
                            }
                        }
                    }
                }

                // Only show output device caption when playing on an external/remote device.
                if (externalDeviceName != null) {
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                haptics.play(Haptic.Select)
                                openAudioOutput()
                            }
                            .padding(vertical = 2.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Headphones,
                            contentDescription = null,
                            tint = accent,
                            modifier = Modifier.size(14.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = externalDeviceName,
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                            color = GlassInkDim,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            if (showAudioOutput) {
                AudioOutputSheet(
                    hazeState = hazeState,
                    accountName = accountName,
                    onDismiss = { showAudioOutput = false },
                    onOpenPipeline = {
                        showAudioOutput = false
                        stage = SquareStage.INFO
                    },
                    onOpenCast = { showAudioOutput = false },
                )
            }
        }
    }
}

@Composable
private fun SquareCoverStage(
    song: Song,
    canvas: com.nocturne.music.data.canvas.CanvasArtwork?,
    isPlaying: Boolean,
    hasPrevious: Boolean,
    hasNext: Boolean,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
) {
    var swipeOffsetX by remember { mutableFloatStateOf(0f) }
    val shape = ContinuousRoundedRectangle(22.dp)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(hasPrevious, hasNext) {
                detectHorizontalDragGestures(
                    onDragStart = { swipeOffsetX = 0f },
                    onDragEnd = {
                        when {
                            swipeOffsetX < -110f && hasNext -> onNext()
                            swipeOffsetX > 110f && hasPrevious -> onPrevious()
                        }
                        swipeOffsetX = 0f
                    },
                    onDragCancel = { swipeOffsetX = 0f },
                ) { _, dragAmount ->
                    swipeOffsetX = (swipeOffsetX + dragAmount).coerceIn(-180f, 180f)
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        // Static artwork and motion art share the exact same 1:1 CROP box so swapping never zooms.
        Box(
            modifier = Modifier
                .fillMaxWidth(0.92f)
                .aspectRatio(1f)
                .graphicsLayer {
                    translationX = swipeOffsetX * 0.28f
                    alpha = (1f - (abs(swipeOffsetX) / 420f)).coerceIn(0.65f, 1f)
                }
                .shadow(24.dp, shape, clip = false)
                .clip(shape)
                .background(Color(0xFF1A1A22)),
        ) {
            AsyncImage(
                model = song.thumbnailUrl,
                contentDescription = song.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
            if (canvas != null) {
                CanvasArtworkPlayer(
                    canvas = canvas,
                    isPlaying = isPlaying,
                    contentMode = CanvasContentMode.CROP,
                    alignPortraitTop = false,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
    }
}

@Composable
private fun SquareLyricsStage(
    lyrics: List<LyricLine>?,
    lyricsUnavailable: Boolean,
    position: State<Long>,
    vocalReduction: Float,
    accent: Color,
    backdrop: Backdrop,
    onSeek: (Long) -> Unit,
    onVocalReductionChange: (Float) -> Unit,
) {
    val listState = rememberLazyListState()
    val lines = remember(lyrics) { lyrics.orEmpty().filter { !it.isGap && it.text.isNotBlank() } }
    val activeIndex by remember(lines) {
        derivedStateOf {
            val now = position.value
            val idx = lines.indexOfLast { it.timeMs <= now }
            idx.coerceAtLeast(0)
        }
    }

    LaunchedEffect(activeIndex, lines.size) {
        if (lines.isNotEmpty() && activeIndex in lines.indices) {
            listState.animateScrollToItem((activeIndex - 2).coerceAtLeast(0))
        }
    }

    Box(Modifier.fillMaxSize()) {
        when {
            lines.isNotEmpty() -> {
                LazyColumn(
                    state = listState,
                    contentPadding = PaddingValues(top = 24.dp, bottom = 76.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    itemsIndexed(lines, key = { idx, line -> "${line.timeMs}_$idx" }) { index, line ->
                        val active = index == activeIndex
                        Text(
                            text = line.text,
                            style = MaterialTheme.typography.headlineSmall.copy(
                                fontWeight = if (active) FontWeight.Bold else FontWeight.SemiBold,
                                fontSize = if (active) 24.sp else 20.sp,
                                lineHeight = if (active) 31.sp else 27.sp,
                            ),
                            color = if (active) GlassInk else Color.White.copy(alpha = 0.42f),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { onSeek(line.timeMs) }
                                .padding(vertical = 2.dp),
                        )
                    }
                }
            }

            lyricsUnavailable -> {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        text = "No lyrics available",
                        style = MaterialTheme.typography.titleMedium,
                        color = GlassInkDim,
                        textAlign = TextAlign.Center,
                    )
                }
            }

            else -> {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(
                        color = accent,
                        strokeWidth = 2.5.dp,
                        modifier = Modifier.size(28.dp),
                    )
                }
            }
        }

        // Square iOS 27 Liquid Glass Karaoke Dial floating at bottom-end.
        val karaokeActive = vocalReduction > 0.01f
        LiquidButton(
            onClick = {
                val next = when {
                    vocalReduction < 0.05f -> 0.85f
                    vocalReduction < 0.95f -> 1.0f
                    else -> 0.0f
                }
                onVocalReductionChange(next)
            },
            backdrop = backdrop,
            shape = ContinuousCapsule(),
            surfaceColor = if (karaokeActive) accent.copy(alpha = 0.30f) else Color.Unspecified,
            contentHeight = 42.dp,
            contentPadding = 14.dp,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(bottom = 8.dp),
        ) {
            Icon(
                imageVector = if (karaokeActive) Icons.Rounded.MicOff else Icons.Rounded.Mic,
                contentDescription = "Vocal Remover",
                tint = if (karaokeActive) accent else GlassInk,
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = if (karaokeActive) "${(vocalReduction * 100).roundToInt()}%" else "Karaoke",
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                color = GlassInk,
            )
        }
    }
}

@Composable
private fun SquareQueueStage(
    queue: List<Song>,
    queueIndex: Int,
    accent: Color,
    backdrop: Backdrop,
    onJumpTo: (Int) -> Unit,
    onRemoveFromQueue: (Int) -> Unit,
) {
    val config = LocalGlassEffectConfig.current
    val listState = rememberLazyListState()

    LaunchedEffect(queueIndex) {
        if (queueIndex in queue.indices) {
            listState.scrollToItem(queueIndex)
        }
    }

    if (queue.isEmpty()) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(
                text = "Queue is empty",
                style = MaterialTheme.typography.titleMedium,
                color = GlassInkDim,
            )
        }
        return
    }

    LazyColumn(
        state = listState,
        contentPadding = PaddingValues(vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        itemsIndexed(queue, key = { idx, item -> "${item.videoId}_$idx" }) { index, item ->
            val current = index == queueIndex
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .liquidGlass(
                        config = config,
                        shape = ContinuousRoundedRectangle(16.dp),
                        ownBackdrop = backdrop,
                    )
                    .background(
                        if (current) accent.copy(alpha = 0.18f) else Color.Transparent,
                        ContinuousRoundedRectangle(16.dp),
                    )
                    .clickable { onJumpTo(index) }
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                AsyncImage(
                    model = item.thumbnailUrl,
                    contentDescription = item.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(10.dp)),
                )
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        text = item.title,
                        style = MaterialTheme.typography.bodyMedium.copy(
                            fontWeight = if (current) FontWeight.Bold else FontWeight.Medium,
                        ),
                        color = if (current) accent else GlassInk,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = item.artist,
                        style = MaterialTheme.typography.bodySmall,
                        color = GlassInkDim,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (!current) {
                    IconButton(
                        onClick = { onRemoveFromQueue(index) },
                        modifier = Modifier.size(34.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Remove from queue",
                            tint = GlassInkDim,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SquareEffectsStage(
    speed: Float,
    pitch: Float,
    reverb: Float,
    vocalReduction: Float,
    anyEffectsActive: Boolean,
    accent: Color,
    backdrop: Backdrop,
    onSpeedChange: (Float) -> Unit,
    onPitchChange: (Float) -> Unit,
    onReverbChange: (Float) -> Unit,
    onVocalReductionChange: (Float) -> Unit,
) {
    val config = LocalGlassEffectConfig.current

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Presets row
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            SQUARE_FX_PRESETS.forEach { preset ->
                val active = abs(speed - preset.speed) < 0.02f &&
                    abs(pitch - preset.pitch) < 0.02f &&
                    abs(reverb - preset.reverb) < 0.03f &&
                    abs(vocalReduction - preset.vocalReduction) < 0.03f
                LiquidButton(
                    onClick = {
                        onSpeedChange(preset.speed)
                        onPitchChange(preset.pitch)
                        onReverbChange(preset.reverb)
                        onVocalReductionChange(preset.vocalReduction)
                    },
                    backdrop = backdrop,
                    shape = ContinuousCapsule(),
                    surfaceColor = if (active) accent.copy(alpha = 0.30f) else Color.Unspecified,
                    contentHeight = 36.dp,
                    contentPadding = 14.dp,
                ) {
                    Text(
                        text = preset.name,
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                        ),
                        color = if (active) GlassInk else GlassInkDim,
                    )
                }
            }
        }

        // Sliders card with Square's real LiquidSlider
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .liquidGlass(
                    config = config,
                    shape = ContinuousRoundedRectangle(22.dp),
                    ownBackdrop = backdrop,
                )
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            SquareFxSliderRow(
                label = "Speed",
                valueText = "${"%.2f".format(speed)}x",
                value = speed,
                range = 0.5f..2.0f,
                accent = accent,
                backdrop = backdrop,
                onValueChange = onSpeedChange,
            )
            SquareFxSliderRow(
                label = "Pitch",
                valueText = "${"%.2f".format(pitch)}x",
                value = pitch,
                range = 0.5f..2.0f,
                accent = accent,
                backdrop = backdrop,
                onValueChange = onPitchChange,
            )
            SquareFxSliderRow(
                label = "Room Reverb",
                valueText = "${(reverb * 100).roundToInt()}%",
                value = reverb,
                range = 0f..1f,
                accent = accent,
                backdrop = backdrop,
                onValueChange = onReverbChange,
            )
            SquareFxSliderRow(
                label = "Vocal Remover",
                valueText = "${(vocalReduction * 100).roundToInt()}%",
                value = vocalReduction,
                range = 0f..1f,
                accent = accent,
                backdrop = backdrop,
                onValueChange = onVocalReductionChange,
            )
        }

        if (anyEffectsActive) {
            LiquidButton(
                onClick = {
                    onSpeedChange(1.0f)
                    onPitchChange(1.0f)
                    onReverbChange(0.0f)
                    onVocalReductionChange(0.0f)
                },
                backdrop = backdrop,
                shape = ContinuousCapsule(),
                contentHeight = 40.dp,
                contentPadding = 16.dp,
                modifier = Modifier.align(Alignment.CenterHorizontally),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Refresh,
                    contentDescription = "Reset FX",
                    tint = GlassInk,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = "Reset Effects",
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = GlassInk,
                )
            }
        }
    }
}

@Composable
private fun SquareFxSliderRow(
    label: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    accent: Color,
    backdrop: Backdrop,
    onValueChange: (Float) -> Unit,
) {
    Column(Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Medium),
                color = GlassInk,
            )
            Text(
                text = valueText,
                style = MaterialTheme.typography.labelMedium,
                color = GlassInkDim,
            )
        }
        Spacer(Modifier.height(6.dp))
        LiquidSlider(
            value = { value },
            onValueChange = onValueChange,
            valueRange = range,
            visibilityThreshold = 0.005f,
            backdrop = backdrop,
            accentColor = accent,
            trackColor = Color.White.copy(alpha = 0.22f),
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun SquareInfoStage(
    song: Song,
    durationMs: Long,
    backdrop: Backdrop,
    onOpenAlbum: (String) -> Unit,
    onOpenArtist: (String?, String) -> Unit,
) {
    val config = LocalGlassEffectConfig.current
    val stats by NerdStats.current.collectAsStateWithLifecycle()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .liquidGlass(
                    config = config,
                    shape = ContinuousRoundedRectangle(22.dp),
                    ownBackdrop = backdrop,
                )
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = "Track Info",
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                color = GlassInk,
            )
            InfoRow("Title", song.title)
            InfoRow(
                label = "Artist",
                value = song.artist,
                onClick = { onOpenArtist(song.artistId, song.artist) },
            )
            song.albumName?.takeIf { it.isNotBlank() }?.let { album ->
                InfoRow(
                    label = "Album",
                    value = album,
                    onClick = song.albumId?.let { id -> { onOpenAlbum(id) } },
                )
            }
            InfoRow("Duration", formatTimeMs(durationMs))
            song.playbackSource?.takeIf { it.isNotBlank() }?.let { src ->
                InfoRow("Source", src)
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .liquidGlass(
                    config = config,
                    shape = ContinuousRoundedRectangle(22.dp),
                    ownBackdrop = backdrop,
                )
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = "Audio Pipeline",
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                color = GlassInk,
            )
            InfoRow("Format", stats?.mimeType?.substringAfterLast('/')?.uppercase() ?: "—")
            InfoRow("Bitrate", stats?.bitrateKbps?.takeIf { it > 0 }?.let { "$it kbps" } ?: "—")
            InfoRow("Sample Rate", stats?.sampleRateHz?.takeIf { it > 0 }?.let { "$it Hz" } ?: "—")
            InfoRow("Bit Depth", stats?.bitDepth?.takeIf { it > 0 }?.let { "$it-bit" } ?: "—")
            stats?.sourceName?.takeIf { it.isNotBlank() }?.let { src ->
                InfoRow("Provider", src)
            }
        }
    }
}

@Composable
private fun InfoRow(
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
            style = MaterialTheme.typography.bodySmall,
            color = GlassInkDim,
        )
        Spacer(Modifier.width(16.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
            color = GlassInk,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

private fun formatTimeMs(ms: Long): String {
    val totalSec = (ms.coerceAtLeast(0L) / 1000L)
    val min = totalSec / 60L
    val sec = totalSec % 60L
    return "%d:%02d".format(min, sec)
}

private fun brightenForDarkGlass(color: Color): Color {
    val lum = 0.2126f * color.red + 0.7152f * color.green + 0.0722f * color.blue
    return if (lum < 0.45f) {
        val boost = (0.55f - lum).coerceIn(0f, 0.45f)
        Color(
            red = (color.red + boost).coerceAtMost(1f),
            green = (color.green + boost).coerceAtMost(1f),
            blue = (color.blue + boost).coerceAtMost(1f),
            alpha = 1f,
        )
    } else {
        color.copy(alpha = 1f)
    }
}
