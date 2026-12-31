package com.nocturne.music.ui.player

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.OpenInFull
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.graphics.graphicsLayer
import com.nocturne.music.data.lyrics.LyricLine
import com.nocturne.music.data.lyrics.LyricsSource
import com.nocturne.music.data.model.LikeStatus
import com.nocturne.music.data.model.Song
import com.nocturne.music.playback.PlaybackPosition
import com.nocturne.music.ui.components.liveMenuFrost
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeSource
import com.nocturne.music.ui.haptics.Haptic
import com.nocturne.music.ui.haptics.rememberHaptics
import com.nocturne.music.ui.icons.NocturneIcons
import java.util.Locale

data class NocturneArtistInfo(
    val name: String,
    val thumbnailUrl: String?,
    val subtitle: String?,
    val bio: String?,
)

internal enum class NocturnePlayerTab {
    ART,
    LYRICS,
    DEVICES,
    QUEUE,
    FX,
}

@Composable
internal fun NocturnePlayerLayout(
    song: Song,
    contextLabel: String?,
    artUrl: String?,
    isPlaying: Boolean,
    isLoading: Boolean,
    position: PlaybackPosition,
    positionMs: Long,
    durationMs: Long,
    shuffleEnabled: Boolean,
    repeatMode: Int,
    likeStatus: LikeStatus?,
    lyrics: List<LyricLine>?,
    lyricsSource: LyricsSource?,
    lyricsLoading: Boolean,
    queue: List<Song>,
    queueIndex: Int,
    accentColor: Color,
    backdropColor: Color,
    backdropContent: @Composable () -> Unit,
    motionArtContent: @Composable (Modifier) -> Unit = {},
    qualityBadge: @Composable () -> Unit,
    playbackSpeed: Float,
    playbackPitch: Float,
    playbackReverb: Float,
    vocalReduction: Float,
    activeTab: NocturnePlayerTab,
    onSelectTab: (NocturnePlayerTab) -> Unit,
    onDismiss: () -> Unit,
    onMoreClick: () -> Unit,
    onOpenAlbum: (String) -> Unit,
    onOpenArtist: (browseId: String?, name: String) -> Unit,
    onToggleLike: () -> Unit,
    onAddToPlaylist: (() -> Unit)? = null,
    loadArtistInfo: (suspend (browseId: String?, name: String) -> NocturneArtistInfo?)? = null,
    onSeekTo: (Long) -> Unit,
    onToggleShuffle: () -> Unit,
    onPrevious: () -> Unit,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onCycleRepeat: () -> Unit,
    onQueueItemClick: (Int) -> Unit,
    onOpenLyricsSource: () -> Unit,
    onOpenAudioOutput: () -> Unit,
    onPlaybackSpeedChange: (Float) -> Unit,
    onPlaybackPitchChange: (Float) -> Unit,
    onPlaybackReverbChange: (Float) -> Unit,
    onVocalReductionChange: (Float) -> Unit,
    hazeState: HazeState? = null,
    modifier: Modifier = Modifier,
) {
    val haptics = rememberHaptics()
    val corner = RoundedCornerShape(8.dp)
    val artCorner = RoundedCornerShape(18.dp)
    val surfaceColor = Color(0xFF171717)
    val hasNext = queueIndex < queue.lastIndex
    val hasPrev = queueIndex > 0
    val isExplicit = song.isExplicit == true
    val aiVerdict = com.nocturne.music.ui.components.rememberAiVerdict(song)
    val isAi = aiVerdict.music || aiVerdict.art

    // Driving mode transforms this player UI directly in place (keeps the normal player background).
    var isDrivingMode by remember { mutableStateOf(false) }
    var isArtExpanded by remember { mutableStateOf(false) }
    var creditsPickerOpen by remember { mutableStateOf(false) }
    val credits = remember(song.artist, song.artists, song.artistId) {
        artistCredits(song.artist, song.artists, song.artistId)
    }
    val hasAlbumLink = !song.albumId.isNullOrBlank() && !song.albumName.isNullOrBlank()
    val artExpandProgress by animateFloatAsState(
        targetValue = if (isArtExpanded && activeTab == NocturnePlayerTab.ART) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.88f, stiffness = 420f),
        label = "nocturneArtExpand",
    )
    var lastTapMs by remember { mutableLongStateOf(0L) }
    var tapCount by remember { mutableStateOf(0) }
    // Brief delay so a triple-tap toggles driving mode while single-tap still feels snappy.
    LaunchedEffect(tapCount, lastTapMs) {
        if (tapCount == 1 && lastTapMs > 0L) {
            kotlinx.coroutines.delay(180L)
            if (tapCount == 1) {
                tapCount = 0
                haptics.play(Haptic.Select)
                isArtExpanded = !isArtExpanded
            }
        } else if (tapCount == 2) {
            kotlinx.coroutines.delay(240L)
            if (tapCount == 2) {
                tapCount = 0
            }
        }
    }
    val handleArtTap = {
        val now = System.currentTimeMillis()
        if (now - lastTapMs <= 360L) tapCount += 1 else tapCount = 1
        lastTapMs = now
        if (tapCount >= 3) {
            tapCount = 0
            haptics.play(Haptic.Select)
            isDrivingMode = !isDrivingMode
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        // Normal player background (artwork blur/mesh gradient) — NOT flat black!
        Box(
            modifier = Modifier
                .fillMaxSize()
                .then(if (hazeState != null) Modifier.hazeSource(hazeState) else Modifier)
                .background(
                    Brush.verticalGradient(
                        0f to lerp(Color(0xFF141414), backdropColor, 0.42f),
                        0.55f to lerp(Color(0xFF0E0E0E), backdropColor, 0.24f),
                        1f to Color(0xFF090909),
                    ),
                ),
        ) {
            backdropContent()
            // Subtle readability scrim matching the normal player.
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.28f)),
            )
        }

        if (isDrivingMode) {
            // Clean Driving Mode with large artwork, bold typography, and flat slide/fade transitions.
            var driveDragX by remember { mutableFloatStateOf(0f) }
            val smoothDragX by animateFloatAsState(
                targetValue = driveDragX,
                animationSpec = if (driveDragX == 0f) {
                    spring(dampingRatio = 0.88f, stiffness = 380f)
                } else {
                    androidx.compose.animation.core.snap()
                },
                label = "driveSwipeX",
            )
            val artPlayScale by animateFloatAsState(
                targetValue = if (isPlaying) 1f else 0.94f,
                animationSpec = spring(dampingRatio = 0.90f, stiffness = 240f),
                label = "driveArtScale",
            )
            val pauseScrimAlpha by animateFloatAsState(
                targetValue = if (isPlaying) 0f else 0.42f,
                animationSpec = androidx.compose.animation.core.tween(220),
                label = "drivePauseScrim",
            )
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .pointerInput(Unit) {
                        detectTapGestures(
                            onTap = {
                                haptics.play(Haptic.Select)
                                onPlayPause()
                            },
                            onLongPress = {
                                haptics.play(Haptic.Select)
                                isDrivingMode = false
                            },
                        )
                    }
                    .pointerInput(Unit) {
                        detectHorizontalDragGestures(
                            onDragStart = { driveDragX = 0f },
                            onDragEnd = {
                                if (driveDragX < -120f) {
                                    haptics.play(Haptic.Select)
                                    onNext()
                                } else if (driveDragX > 120f) {
                                    haptics.play(Haptic.Select)
                                    onPrevious()
                                }
                                driveDragX = 0f
                            },
                            onDragCancel = { driveDragX = 0f },
                        ) { _, delta -> driveDragX += delta }
                    }
                    .padding(horizontal = 20.dp, vertical = 18.dp),
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .clip(corner)
                            .background(surfaceColor.copy(alpha = 0.72f))
                            .border(0.75.dp, Color.White.copy(alpha = 0.14f), corner)
                            .padding(horizontal = 10.dp, vertical = 5.dp),
                    ) {
                        Text(
                            text = "DRIVING MODE",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 1.2.sp,
                            ),
                            color = Color.White,
                        )
                    }
                    Box(
                        modifier = Modifier
                            .clip(corner)
                            .background(surfaceColor.copy(alpha = 0.72f))
                            .border(0.75.dp, Color.White.copy(alpha = 0.14f), corner)
                            .clickable {
                                haptics.play(Haptic.Select)
                                isDrivingMode = false
                            }
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                    ) {
                        Text(
                            text = "EXIT",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = Color.White,
                        )
                    }
                }

                androidx.compose.animation.AnimatedContent(
                    targetState = Triple(song.videoId, song.title, song.artist),
                    transitionSpec = {
                        (androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(220)) +
                            androidx.compose.animation.slideInHorizontally(androidx.compose.animation.core.tween(240)) { it / 6 }) togetherWith
                            (androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(180)) +
                                androidx.compose.animation.slideOutHorizontally(androidx.compose.animation.core.tween(200)) { -it / 6 })
                    },
                    label = "driveTrackSwap",
                ) { (_, title, artist) ->
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .graphicsLayer {
                                translationX = smoothDragX * 0.35f
                                alpha = (1f - kotlin.math.abs(smoothDragX) / 900f).coerceIn(0.65f, 1f)
                            },
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        val driveArtCorner = RoundedCornerShape(24.dp)
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 4.dp)
                                .aspectRatio(1f)
                                .graphicsLayer {
                                    scaleX = artPlayScale
                                    scaleY = artPlayScale
                                }
                                .clip(driveArtCorner)
                                .background(surfaceColor)
                                .border(0.75.dp, Color.White.copy(alpha = 0.14f), driveArtCorner),
                        ) {
                            AsyncImage(
                                model = artUrl ?: song.thumbnailUrl,
                                contentDescription = title,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize(),
                            )
                            if (pauseScrimAlpha > 0.01f) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .background(Color.Black.copy(alpha = pauseScrimAlpha)),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Pause,
                                        contentDescription = null,
                                        tint = Color.White.copy(alpha = 0.92f),
                                        modifier = Modifier.size(64.dp),
                                    )
                                }
                            }
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = title,
                            style = MaterialTheme.typography.displaySmall.copy(
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 38.sp,
                                lineHeight = 42.sp,
                            ),
                            color = Color.White,
                            textAlign = TextAlign.Center,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (isExplicit || isAi) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                if (isExplicit) {
                                    com.nocturne.music.ui.components.ExplicitBadge(color = Color.White.copy(alpha = 0.85f))
                                }
                                if (isAi) {
                                    com.nocturne.music.ui.components.AiBadges(song, Color.White.copy(alpha = 0.85f))
                                }
                            }
                        }
                        Text(
                            text = artist,
                            style = MaterialTheme.typography.headlineSmall.copy(
                                fontSize = 23.sp,
                                fontWeight = FontWeight.Medium,
                            ),
                            color = Color.White.copy(alpha = 0.78f),
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = if (isPlaying) "Tap anywhere to pause · Swipe to skip" else "PAUSED · Tap to resume",
                            style = MaterialTheme.typography.labelMedium,
                            color = Color.White.copy(alpha = 0.54f),
                        )
                    }
                }

                // Thin full-width bottom progress bar
                val frac = (positionMs.toFloat() / durationMs.coerceAtLeast(1L).toFloat()).coerceIn(0f, 1f)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(3.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(Color.White.copy(alpha = 0.2f)),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(frac)
                            .fillMaxHeight()
                            .background(Color.White),
                    )
                }
            }
            return@Box
        }

    val primaryCredit = credits.firstOrNull()
    var artistInfo by remember(song.videoId, primaryCredit?.browseId, primaryCredit?.name) {
        mutableStateOf<NocturneArtistInfo?>(null)
    }
    LaunchedEffect(song.videoId, primaryCredit?.browseId, primaryCredit?.name, loadArtistInfo) {
        if (loadArtistInfo == null) return@LaunchedEffect
        val targetName = primaryCredit?.name ?: song.artist
        if (targetName.isBlank()) return@LaunchedEffect
        artistInfo = runCatching {
            loadArtistInfo(primaryCredit?.browseId, targetName)
        }.getOrNull()
    }
    val mainScrollState = rememberScrollState()
    var lyricsControlsVisible by remember { mutableStateOf(true) }
    LaunchedEffect(activeTab) {
        if (activeTab == NocturnePlayerTab.LYRICS) {
            lyricsControlsVisible = true
        }
    }
    val lyricsScrollConnection = remember {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                // Scrolling down into lyrics hides controls; scrolling up reveals them.
                if (available.y < -12f) lyricsControlsVisible = false
                else if (available.y > 12f) lyricsControlsVisible = true
                return Offset.Zero
            }
        }
    }
    val controlsHiddenForLyrics = activeTab == NocturnePlayerTab.LYRICS && !lyricsControlsVisible
    val topBarScrolled by remember(activeTab) {
        derivedStateOf { activeTab == NocturnePlayerTab.ART && mainScrollState.value > 24 }
    }

    val transportBlock: @Composable () -> Unit = {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 10.dp),
            contentAlignment = Alignment.Center,
        ) {
            if (activeTab == NocturnePlayerTab.LYRICS) {
                Text(
                    text = if (lyricsSource != null) "Lyrics from ${lyricsSource.label}" else "Choose lyrics source",
                    style = MaterialTheme.typography.labelMedium,
                    color = Color.White.copy(alpha = 0.65f),
                    modifier = Modifier
                        .clip(corner)
                        .clickable {
                            haptics.play(Haptic.Select)
                            onOpenLyricsSource()
                        }
                        .padding(horizontal = 12.dp, vertical = 4.dp),
                )
            } else {
                qualityBadge()
            }
        }

        var scrubbingValue by remember(song.videoId) { mutableStateOf<Float?>(null) }
        val safeDuration = durationMs.coerceAtLeast(1L)
        val livePosMs = position.positionMs
        val sliderVal = scrubbingValue ?: (livePosMs.toFloat() / safeDuration.toFloat()).coerceIn(0f, 1f)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp),
        ) {
            ThinNocturneSeekbar(
                fraction = sliderVal,
                onScrub = { scrubbingValue = it },
                onScrubFinished = {
                    scrubbingValue?.let { frac -> onSeekTo((frac * safeDuration).toLong()) }
                    scrubbingValue = null
                },
            )
            Spacer(Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = formatTimeMs((sliderVal * safeDuration).toLong()),
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White.copy(alpha = 0.68f),
                )
                Text(
                    text = formatTimeMs(durationMs),
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White.copy(alpha = 0.68f),
                )
            }
        }

        val transportScope = rememberCoroutineScope()
        val prevAnim = remember { Animatable(0f) }
        val nextAnim = remember { Animatable(0f) }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp)
                .padding(top = 6.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(44.dp)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                    ) {
                        haptics.play(Haptic.Select)
                        onToggleShuffle()
                    },
            ) {
                Icon(
                    imageVector = NocturneIcons.Shuffle,
                    contentDescription = "Shuffle",
                    tint = if (shuffleEnabled) accentColor else Color.White.copy(alpha = 0.80f),
                    modifier = Modifier.size(26.dp),
                )
            }
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(50.dp)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                    ) {
                        haptics.play(Haptic.SkipPrevious)
                        transportScope.launch {
                            prevAnim.snapTo(0f)
                            prevAnim.animateTo(1f, tween(320))
                            prevAnim.snapTo(0f)
                        }
                        onPrevious()
                    },
            ) {
                NocturneSkipButtonIcon(
                    icon = Icons.Rounded.SkipPrevious,
                    contentDescription = "Previous",
                    progress = prevAnim.value,
                    direction = -1f,
                    tint = Color.White.copy(alpha = if (hasPrev || livePosMs > 3000L) 0.95f else 0.35f),
                )
            }
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(72.dp)
                    .clip(CircleShape)
                    .background(Color.White)
                    .clickable {
                        haptics.play(Haptic.Select)
                        onPlayPause()
                    },
            ) {
                if (isLoading) {
                    CircularProgressIndicator(
                        color = Color(0xFF070707),
                        strokeWidth = 3.dp,
                        modifier = Modifier.size(26.dp),
                    )
                } else {
                    Icon(
                        imageVector = if (isPlaying) Icons.Rounded.Pause else NocturneIcons.Play,
                        contentDescription = if (isPlaying) "Pause" else "Play",
                        tint = Color(0xFF070707),
                        modifier = Modifier.size(38.dp),
                    )
                }
            }
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(50.dp)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                    ) {
                        haptics.play(Haptic.SkipNext)
                        transportScope.launch {
                            nextAnim.snapTo(0f)
                            nextAnim.animateTo(1f, tween(320))
                            nextAnim.snapTo(0f)
                        }
                        onNext()
                    },
            ) {
                NocturneSkipButtonIcon(
                    icon = Icons.Rounded.SkipNext,
                    contentDescription = "Next",
                    progress = nextAnim.value,
                    direction = 1f,
                    tint = Color.White.copy(alpha = if (hasNext) 0.95f else 0.35f),
                )
            }
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(44.dp)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                    ) {
                        haptics.play(Haptic.Select)
                        onCycleRepeat()
                    },
            ) {
                Icon(
                    imageVector = if (repeatMode == 1) Icons.Rounded.RepeatOne else NocturneIcons.Repeat,
                    contentDescription = "Repeat",
                    tint = if (repeatMode != 0) accentColor else Color.White.copy(alpha = 0.80f),
                    modifier = Modifier.size(26.dp),
                )
            }
        }
    }

    Box(
        modifier = Modifier.fillMaxSize(),
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Compact song header shown only when viewing non-ART tabs (Lyrics / Queue / Devices / FX)
            if (activeTab != NocturnePlayerTab.ART) {
                Spacer(Modifier.statusBarsPadding().height(60.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .size(54.dp)
                            .clip(corner)
                            .background(surfaceColor)
                            .border(0.75.dp, Color.White.copy(alpha = 0.12f), corner)
                            .clickable { onSelectTab(NocturnePlayerTab.ART) },
                    ) {
                        AsyncImage(
                            model = artUrl ?: song.thumbnailUrl,
                            contentDescription = song.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = song.title,
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = song.artist,
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White.copy(alpha = 0.72f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .clickable {
                                haptics.play(Haptic.Select)
                                onToggleLike()
                            },
                    ) {
                        val liked = likeStatus == LikeStatus.LIKE
                        Icon(
                            imageVector = if (liked) NocturneIcons.HeartFilled else NocturneIcons.Heart,
                            contentDescription = "Like",
                            tint = if (liked) accentColor else Color.White.copy(alpha = 0.78f),
                            modifier = Modifier.size(21.dp),
                        )
                    }
                }
            }

            // 2. Center Stage: Scrollable ART view (art + controls + cards) or Lyrics / Queue / Devices / FX
            // Keep hazeSource strictly on the static backdrop so Haze never re-blurs the whole scroll layer every frame.
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
            ) {
                Crossfade(
                    targetState = activeTab,
                    label = "nocturnePlayerTab",
                ) { tab ->
                    when (tab) {
                        NocturnePlayerTab.ART -> Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .verticalScroll(mainScrollState),
                        ) {
                            // Hero area sizes naturally for compact square art so it never clips header or title.
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .then(
                                        if (artExpandProgress > 0.01f) Modifier.height(452.dp)
                                        else Modifier,
                                    ),
                            ) {
                                if (artExpandProgress > 0.01f) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .fillMaxHeight()
                                            .align(Alignment.TopCenter)
                                            .graphicsLayer {
                                                val s = 0.94f + 0.06f * artExpandProgress
                                                scaleX = s
                                                scaleY = s
                                                alpha = (artExpandProgress * 1.15f).coerceIn(0f, 1f)
                                                compositingStrategy = CompositingStrategy.Offscreen
                                            }
                                            .drawWithContent {
                                                drawContent()
                                                drawRect(
                                                    brush = Brush.verticalGradient(
                                                        0f to Color.White.copy(alpha = 0.92f),
                                                        0.16f to Color.White,
                                                        0.58f to Color.White,
                                                        0.82f to Color.White.copy(alpha = 0.42f),
                                                        1f to Color.Transparent,
                                                    ),
                                                    blendMode = BlendMode.DstIn,
                                                )
                                            }
                                            .pointerInput(hasNext, hasPrev) {
                                                var dragTotal = 0f
                                                detectHorizontalDragGestures(
                                                    onDragStart = { dragTotal = 0f },
                                                    onDragEnd = {
                                                        if (dragTotal < -100f && hasNext) {
                                                            haptics.play(Haptic.SkipNext)
                                                            onNext()
                                                        } else if (dragTotal > 100f) {
                                                            haptics.play(Haptic.SkipPrevious)
                                                            onPrevious()
                                                        }
                                                        dragTotal = 0f
                                                    },
                                                    onDragCancel = { dragTotal = 0f },
                                                ) { _, delta -> dragTotal += delta }
                                            }
                                            .clickable(
                                                interactionSource = remember { MutableInteractionSource() },
                                                indication = null,
                                                onClick = handleArtTap,
                                            ),
                                    ) {
                                        AsyncImage(
                                            model = artUrl ?: song.thumbnailUrl,
                                            contentDescription = song.title,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize(),
                                        )
                                        motionArtContent(Modifier.fillMaxSize())
                                    }
                                }

                                if (artExpandProgress < 0.99f) {
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .statusBarsPadding()
                                            .padding(top = 68.dp, start = 22.dp, end = 22.dp, bottom = 14.dp)
                                            .graphicsLayer {
                                                val inv = 1f - artExpandProgress
                                                alpha = inv
                                                val s = 0.94f + 0.06f * inv
                                                scaleX = s
                                                scaleY = s
                                            }
                                            .pointerInput(hasNext, hasPrev) {
                                                var dragTotal = 0f
                                                detectHorizontalDragGestures(
                                                    onDragStart = { dragTotal = 0f },
                                                    onDragEnd = {
                                                        if (dragTotal < -100f && hasNext) {
                                                            haptics.play(Haptic.SkipNext)
                                                            onNext()
                                                        } else if (dragTotal > 100f) {
                                                            haptics.play(Haptic.SkipPrevious)
                                                            onPrevious()
                                                        }
                                                        dragTotal = 0f
                                                    },
                                                    onDragCancel = { dragTotal = 0f },
                                                ) { _, delta -> dragTotal += delta }
                                            }
                                            .clickable(
                                                interactionSource = remember { MutableInteractionSource() },
                                                indication = null,
                                                onClick = handleArtTap,
                                            ),
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .aspectRatio(1f)
                                                .clip(artCorner)
                                                .background(surfaceColor)
                                                .border(0.75.dp, Color.White.copy(alpha = 0.16f), artCorner),
                                        ) {
                                            AsyncImage(
                                                model = artUrl ?: song.thumbnailUrl,
                                                contentDescription = song.title,
                                                contentScale = ContentScale.Crop,
                                                modifier = Modifier.fillMaxSize(),
                                            )
                                            motionArtContent(Modifier.fillMaxSize())
                                        }
                                    }
                                }
                            }

                            Spacer(Modifier.height(6.dp))
                            // Metadata row (Heart + Add to playlist)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 20.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clickable(
                                            interactionSource = remember { MutableInteractionSource() },
                                            indication = null,
                                        ) {
                                            if (credits.isNotEmpty() || hasAlbumLink) {
                                                haptics.play(Haptic.Select)
                                                creditsPickerOpen = true
                                            }
                                        },
                                    verticalArrangement = Arrangement.spacedBy(2.dp),
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        Text(
                                            text = song.title,
                                            style = MaterialTheme.typography.headlineSmall.copy(
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 23.sp,
                                            ),
                                            color = Color.White,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f, fill = false),
                                        )
                                        if (isExplicit) {
                                            com.nocturne.music.ui.components.ExplicitBadge(color = Color.White.copy(alpha = 0.78f))
                                        }
                                        if (isAi) {
                                            com.nocturne.music.ui.components.AiBadges(song, Color.White.copy(alpha = 0.78f))
                                        }
                                    }
                                    Text(
                                        text = song.artist,
                                        style = MaterialTheme.typography.bodyLarge,
                                        color = Color.White.copy(alpha = 0.74f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .size(40.dp)
                                        .clip(CircleShape)
                                        .clickable {
                                            haptics.play(Haptic.Select)
                                            onToggleLike()
                                        },
                                ) {
                                    val liked = likeStatus == LikeStatus.LIKE
                                    Icon(
                                        imageVector = if (liked) NocturneIcons.HeartFilled else NocturneIcons.Heart,
                                        contentDescription = "Like",
                                        tint = if (liked) accentColor else Color.White.copy(alpha = 0.85f),
                                        modifier = Modifier.size(24.dp),
                                    )
                                }
                                if (onAddToPlaylist != null) {
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier
                                            .size(40.dp)
                                            .clip(CircleShape)
                                            .clickable {
                                                haptics.play(Haptic.Select)
                                                onAddToPlaylist()
                                            },
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Add,
                                            contentDescription = "Add to playlist",
                                            tint = Color.White.copy(alpha = 0.88f),
                                            modifier = Modifier.size(24.dp),
                                        )
                                    }
                                }
                            }

                            // Scrollable Seekbar & Transport Controls
                            transportBlock()

                            Spacer(Modifier.height(18.dp))
                            // Desktop Now Playing sidebar cards revealed when scrolling down.
                            Box(Modifier.padding(horizontal = 16.dp)) {
                                NocturneDesktopCardsStack(
                                    song = song,
                                    lyrics = lyrics,
                                    lyricsLoading = lyricsLoading,
                                    position = position,
                                    isPlaying = isPlaying,
                                    primaryArtist = primaryCredit,
                                    artistInfo = artistInfo,
                                    nextSong = queue.getOrNull(queueIndex + 1),
                                    onExpandLyrics = {
                                        haptics.play(Haptic.Select)
                                        onSelectTab(NocturnePlayerTab.LYRICS)
                                    },
                                    onViewArtist = {
                                        haptics.play(Haptic.Select)
                                        onOpenArtist(primaryCredit?.browseId, primaryCredit?.name ?: song.artist)
                                    },
                                    onOpenQueue = {
                                        haptics.play(Haptic.Select)
                                        onSelectTab(NocturnePlayerTab.QUEUE)
                                    },
                                    onPlayNext = {
                                        if (hasNext) {
                                            haptics.play(Haptic.Select)
                                            onQueueItemClick(queueIndex + 1)
                                        }
                                    },
                                )
                            }
                            Spacer(Modifier.height(84.dp))
                        }
                        NocturnePlayerTab.LYRICS -> if (lyrics.isNullOrEmpty() && !lyricsLoading) {
                            Box(Modifier.fillMaxSize().padding(horizontal = 20.dp), contentAlignment = Alignment.Center) {
                                Text(
                                    text = "No lyrics available yet.\nTap below to choose a source or contribute.",
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = Color.White.copy(alpha = 0.58f),
                                    textAlign = TextAlign.Center,
                                )
                            }
                        } else {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(horizontal = 20.dp)
                                    .nestedScroll(lyricsScrollConnection),
                            ) {
                                SyncedLyricsPanel(
                                    lines = lyrics.orEmpty(),
                                    trackKey = song.videoId,
                                    position = position,
                                    looking = lyricsLoading,
                                    isPlaying = isPlaying,
                                    onSeekToLine = onSeekTo,
                                    centerFocus = true,
                                    modifier = Modifier.fillMaxSize(),
                                )
                                androidx.compose.animation.AnimatedVisibility(
                                    visible = !lyricsControlsVisible,
                                    enter = androidx.compose.animation.fadeIn(tween(180)),
                                    exit = androidx.compose.animation.fadeOut(tween(140)),
                                    modifier = Modifier
                                        .align(Alignment.BottomCenter)
                                        .padding(bottom = 12.dp),
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                                        modifier = Modifier
                                            .clip(CircleShape)
                                            .background(Color(0xFF141020).copy(alpha = 0.76f))
                                            .border(0.75.dp, Color.White.copy(alpha = 0.16f), CircleShape)
                                            .clickable {
                                                haptics.play(Haptic.Select)
                                                lyricsControlsVisible = true
                                            }
                                            .padding(horizontal = 14.dp, vertical = 6.dp),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.KeyboardArrowUp,
                                            contentDescription = null,
                                            tint = Color.White.copy(alpha = 0.85f),
                                            modifier = Modifier.size(16.dp),
                                        )
                                        Text(
                                            text = "Scroll up for controls",
                                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                            color = Color.White.copy(alpha = 0.85f),
                                        )
                                    }
                                }
                            }
                        }
                        NocturnePlayerTab.QUEUE -> Box(Modifier.fillMaxSize().padding(horizontal = 20.dp)) {
                            NocturneQueueBody(
                                queue = queue,
                                currentIndex = queueIndex,
                                accentColor = accentColor,
                                onItemClick = onQueueItemClick,
                            )
                        }
                        NocturnePlayerTab.DEVICES -> Box(Modifier.fillMaxSize().padding(horizontal = 20.dp)) {
                            NocturneDevicesBody(
                                onOpenAudioOutput = onOpenAudioOutput,
                            )
                        }
                        NocturnePlayerTab.FX -> Box(Modifier.fillMaxSize().padding(horizontal = 20.dp)) {
                            NocturneFxBody(
                                speed = playbackSpeed,
                                pitch = playbackPitch,
                                reverb = playbackReverb,
                                vocalReduction = vocalReduction,
                                accentColor = accentColor,
                                onSpeedChange = onPlaybackSpeedChange,
                                onPitchChange = onPlaybackPitchChange,
                                onReverbChange = onPlaybackReverbChange,
                                onVocalReductionChange = onVocalReductionChange,
                            )
                        }
                    }
                }
            }

            // Pinned controls only on the LYRICS tab (DEVICES and FX stay clean and unobstructed).
            androidx.compose.animation.AnimatedVisibility(
                visible = activeTab == NocturnePlayerTab.LYRICS && !controlsHiddenForLyrics,
                enter = androidx.compose.animation.expandVertically(tween(240)) + androidx.compose.animation.fadeIn(tween(200)),
                exit = androidx.compose.animation.shrinkVertically(tween(220)) + androidx.compose.animation.fadeOut(tween(160)),
            ) {
                Column(modifier = Modifier.fillMaxWidth().padding(bottom = 56.dp)) {
                    transportBlock()
                }
            }
            if (activeTab == NocturnePlayerTab.DEVICES || activeTab == NocturnePlayerTab.FX || activeTab == NocturnePlayerTab.QUEUE || (activeTab == NocturnePlayerTab.LYRICS && controlsHiddenForLyrics)) {
                Spacer(Modifier.height(56.dp))
            }
        }

        // Floating transparent bottom tab bar overlapping content so cards/lyrics scroll visibly behind it.
        NocturnePlayerBottomBar(
            activeTab = activeTab,
            onSelectTab = onSelectTab,
            hazeState = hazeState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding(),
        )

        // Full-bleed top header extending all the way to the top edge of the screen (including behind status bar)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.TopCenter)
                .background(
                    if (topBarScrolled) {
                        Brush.verticalGradient(
                            0f to Color(0xFF0A0612).copy(alpha = 0.90f),
                            1f to Color(0xFF0E0916).copy(alpha = 0.72f),
                        )
                    } else if (artExpandProgress > 0.1f && activeTab == NocturnePlayerTab.ART) {
                        Brush.verticalGradient(
                            0f to Color.Black.copy(alpha = 0.48f),
                            1f to Color.Transparent,
                        )
                    } else {
                        Brush.verticalGradient(
                            0f to Color.Transparent,
                            1f to Color.Transparent,
                        )
                    },
                )
                .statusBarsPadding()
                .padding(horizontal = 14.dp, vertical = 8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(surfaceColor.copy(alpha = if (artExpandProgress > 0.1f) 0.48f else 0.28f))
                        .border(0.75.dp, Color.White.copy(alpha = 0.12f), CircleShape)
                        .clickable {
                            haptics.play(Haptic.Select)
                            if (activeTab == NocturnePlayerTab.LYRICS) {
                                onSelectTab(NocturnePlayerTab.ART)
                            } else {
                                onDismiss()
                            }
                        },
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Close player",
                        tint = Color.White.copy(alpha = 0.94f),
                        modifier = Modifier.size(20.dp),
                    )
                }
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 12.dp),
                ) {
                    Text(
                        text = "PLAYING FROM",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 9.5.sp,
                            letterSpacing = 1.2.sp,
                            fontWeight = FontWeight.SemiBold,
                        ),
                        color = Color.White.copy(alpha = 0.62f),
                        maxLines = 1,
                    )
                    Text(
                        text = contextLabel?.takeIf { it.isNotBlank() } ?: "Now Playing",
                        style = MaterialTheme.typography.labelLarge.copy(
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.1.sp,
                        ),
                        color = Color.White.copy(alpha = 0.95f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center,
                    )
                }
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(surfaceColor.copy(alpha = if (artExpandProgress > 0.1f) 0.48f else 0.28f))
                        .border(0.75.dp, Color.White.copy(alpha = 0.12f), CircleShape)
                        .clickable {
                            haptics.play(Haptic.Select)
                            onMoreClick()
                        },
                ) {
                    Icon(
                        imageVector = Icons.Rounded.MoreHoriz,
                        contentDescription = "More options",
                        tint = Color.White.copy(alpha = 0.94f),
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }
    }

        // Credits picker popup: lets the user jump to any credited artist profile or the album.
        androidx.compose.animation.AnimatedVisibility(
            visible = creditsPickerOpen,
            enter = androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(150)),
            exit = androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(120)),
            modifier = Modifier.fillMaxSize(),
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.56f))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = { creditsPickerOpen = false },
                    )
                    .padding(horizontal = 24.dp),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color(0xFF141414).copy(alpha = 0.96f))
                        .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(14.dp))
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = {},
                        )
                        .padding(vertical = 10.dp),
                ) {
                    Text(
                        text = "Go to",
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                        color = Color.White.copy(alpha = 0.72f),
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                    )
                    credits.forEach { credit ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    creditsPickerOpen = false
                                    haptics.play(Haptic.Select)
                                    onOpenArtist(credit.browseId, credit.name)
                                }
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Person,
                                contentDescription = null,
                                tint = Color.White.copy(alpha = 0.85f),
                                modifier = Modifier.size(20.dp),
                            )
                            Column(Modifier.weight(1f)) {
                                Text(
                                    text = credit.name,
                                    style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
                                    color = Color.White,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = "Artist",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color.White.copy(alpha = 0.56f),
                                )
                            }
                        }
                    }
                    if (hasAlbumLink) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    creditsPickerOpen = false
                                    haptics.play(Haptic.Select)
                                    song.albumId?.let(onOpenAlbum)
                                }
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Album,
                                contentDescription = null,
                                tint = Color.White.copy(alpha = 0.85f),
                                modifier = Modifier.size(20.dp),
                            )
                            Column(Modifier.weight(1f)) {
                                Text(
                                    text = song.albumName.orEmpty(),
                                    style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
                                    color = Color.White,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = "Album",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color.White.copy(alpha = 0.56f),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ThinNocturneSeekbar(
    fraction: Float,
    onScrub: (Float) -> Unit,
    onScrubFinished: () -> Unit,
) {
    var dragging by remember { mutableStateOf(false) }
    var dragFrac by remember { mutableFloatStateOf(fraction) }
    val shown = if (dragging) dragFrac else fraction

    Box(
        contentAlignment = Alignment.CenterStart,
        modifier = Modifier
            .fillMaxWidth()
            .height(20.dp)
            .pointerInput(Unit) {
                detectTapGestures { offset ->
                    val frac = (offset.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                    onScrub(frac)
                    onScrubFinished()
                }
            }
            .pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onDragStart = { offset ->
                        dragging = true
                        dragFrac = (offset.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                        onScrub(dragFrac)
                    },
                    onDragEnd = {
                        dragging = false
                        onScrubFinished()
                    },
                    onDragCancel = {
                        dragging = false
                        onScrubFinished()
                    },
                ) { change, _ ->
                    change.consume()
                    dragFrac = (change.position.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                    onScrub(dragFrac)
                }
            },
    ) {
        val trackHeight = if (dragging) 6.dp else 4.5.dp
        val clamped = shown.coerceIn(0f, 1f)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(trackHeight)
                .clip(RoundedCornerShape(999.dp))
                .background(Color.White.copy(alpha = 0.22f)),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(clamped)
                    .fillMaxHeight()
                    .background(Color.White),
            )
        }
        // Desktop-style crisp circular thumb riding along the thicker seekbar.
        androidx.compose.foundation.Canvas(modifier = Modifier.fillMaxSize()) {
            val thumbR = (if (dragging) 7.5.dp else 6.dp).toPx()
            val x = (clamped * size.width).coerceIn(thumbR, (size.width - thumbR).coerceAtLeast(thumbR))
            drawCircle(
                color = Color.White,
                radius = thumbR,
                center = androidx.compose.ui.geometry.Offset(x, size.height / 2f),
            )
        }
    }
}

@Composable
internal fun NocturnePlayerBottomBar(
    activeTab: NocturnePlayerTab,
    onSelectTab: (NocturnePlayerTab) -> Unit,
    hazeState: HazeState? = null,
    modifier: Modifier = Modifier,
) {
    val haptics = rememberHaptics()
    val reduceDynamicBlur by PlayerSettings.reduceDynamicBlur.collectAsStateWithLifecycle()
    val items = listOf(
        Triple(NocturnePlayerTab.ART, Icons.Rounded.Album, "Art"),
        Triple(NocturnePlayerTab.DEVICES, Icons.Rounded.Devices, "Devices"),
        Triple(NocturnePlayerTab.FX, Icons.Rounded.Tune, "FX"),
    )
    // Transparent outer bar with per-tab blurred pills that follow the app's blur settings.
    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(Color.Transparent)
            .padding(horizontal = 20.dp)
            .padding(top = 4.dp, bottom = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        items.forEachIndexed { index, (tab, icon, cd) ->
            val selected = activeTab == tab
            val isFirst = index == 0
            val isLast = index == items.lastIndex
            val segShape = RoundedCornerShape(
                topStart = if (isFirst) 18.dp else 8.dp,
                bottomStart = if (isFirst) 18.dp else 8.dp,
                topEnd = if (isLast) 18.dp else 8.dp,
                bottomEnd = if (isLast) 18.dp else 8.dp,
            )
            val tint = if (selected) {
                Color.White.copy(alpha = if (reduceDynamicBlur) 0.90f else 0.72f)
            } else {
                Color(0xFF12101A).copy(alpha = if (reduceDynamicBlur) 0.62f else 0.22f)
            }
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .weight(1f)
                    .height(38.dp)
                    .clip(segShape)
                    .then(
                        if (hazeState != null && !reduceDynamicBlur) {
                            Modifier.liveMenuFrost(hazeState, tint)
                        } else {
                            Modifier.background(tint)
                        },
                    )
                    .border(
                        width = 0.75.dp,
                        color = if (selected) Color.White.copy(alpha = 0.85f) else Color.White.copy(alpha = 0.20f),
                        shape = segShape,
                    )
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {
                            haptics.play(Haptic.Select)
                            onSelectTab(tab)
                        },
                    ),
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = cd,
                    tint = if (selected) Color(0xFF070707) else Color.White.copy(alpha = 0.88f),
                    modifier = Modifier.size(21.dp),
                )
            }
        }
    }
}

@Composable
private fun NocturneLyricsBody(
    lyrics: List<LyricLine>?,
    isLoading: Boolean,
    positionMs: Long,
    onSeekTo: (Long) -> Unit,
) {
    if (isLoading) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(color = Color.White.copy(alpha = 0.7f), strokeWidth = 2.dp)
        }
        return
    }
    if (lyrics.isNullOrEmpty()) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(
                text = "No lyrics available yet.\nTap below to choose a source or contribute.",
                style = MaterialTheme.typography.bodyLarge,
                color = Color.White.copy(alpha = 0.58f),
                textAlign = TextAlign.Center,
            )
        }
        return
    }
    val activeIndex = remember(lyrics, positionMs) {
        var idx = -1
        for (i in lyrics.indices) {
            if (lyrics[i].timeMs <= positionMs) idx = i else break
        }
        idx
    }
    val listState = rememberLazyListState()
    LaunchedEffect(activeIndex) {
        if (activeIndex >= 0) {
            listState.animateScrollToItem((activeIndex - 2).coerceAtLeast(0))
        }
    }
    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item { Spacer(Modifier.height(10.dp)) }
        itemsIndexed(lyrics) { index, line ->
            val isActive = index == activeIndex
            val isPast = index < activeIndex
            Text(
                text = line.text,
                style = MaterialTheme.typography.headlineSmall.copy(
                    fontSize = if (isActive) 24.sp else 20.sp,
                    lineHeight = if (isActive) 31.sp else 26.sp,
                    fontWeight = if (isActive) FontWeight.ExtraBold else FontWeight.SemiBold,
                ),
                color = when {
                    isActive -> Color.White
                    isPast -> Color.White.copy(alpha = 0.45f)
                    else -> Color.White.copy(alpha = 0.38f)
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                    ) {
                        if (line.timeMs >= 0L) onSeekTo(line.timeMs)
                    },
            )
        }
        item { Spacer(Modifier.height(32.dp)) }
    }
}

@Composable
private fun NocturneQueueBody(
    queue: List<Song>,
    currentIndex: Int,
    accentColor: Color,
    onItemClick: (Int) -> Unit,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item {
            Text(
                text = "Up Next · ${queue.size} tracks",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = Color.White,
                modifier = Modifier.padding(vertical = 8.dp),
            )
        }
        itemsIndexed(queue) { index, item ->
            val current = index == currentIndex
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(5.dp))
                    .background(if (current) accentColor.copy(alpha = 0.22f) else Color.White.copy(alpha = 0.06f))
                    .clickable { onItemClick(index) }
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                AsyncImage(
                    model = item.thumbnailUrl,
                    contentDescription = item.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(42.dp)
                        .clip(RoundedCornerShape(4.dp)),
                )
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        text = item.title,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = if (current) FontWeight.Bold else FontWeight.Medium,
                        color = if (current) accentColor else Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = item.artist,
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White.copy(alpha = 0.65f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun NocturneDevicesBody(
    onOpenAudioOutput: () -> Unit,
) {
    val outputs = rememberAudioOutputs()
    val cast by PlayerPlatform.host.castState.collectAsStateWithLifecycle()
    val watch by PlayerPlatform.host.watchOutput.collectAsStateWithLifecycle()
    val link by PlayerPlatform.host.deviceLink.collectAsStateWithLifecycle()
    val remoteActive = cast.connectedName != null || watch.active || link.peers.any { it.active }
    LaunchedEffect(Unit) { PlayerPlatform.host.refreshWatchOutput() }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item {
            Text(
                text = "Audio Output",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = Color.White,
                modifier = Modifier.padding(bottom = 6.dp),
            )
        }
        itemsIndexed(outputs) { _, device ->
            OutputRow(
                device = device,
                isActive = device.isActive && !remoteActive,
                accountName = null,
                onSelect = { PlayerPlatform.host.selectAudioOutput(device.id) },
            )
        }
        if (watch.available || watch.active) {
            item {
                WatchRow(
                    watch = watch,
                    onClick = { PlayerPlatform.host.selectWatchOutput() },
                )
            }
        }
        if (cast.supported) {
            item {
                CastRow(
                    cast = cast,
                    onClick = onOpenAudioOutput,
                )
            }
        }
        itemsIndexed(link.peers.filter { it.online || it.active }) { _, device ->
            LinkedDeviceRow(
                device = device,
                onClick = {
                    if (device.active) {
                        PlayerPlatform.host.continuePlaybackHere()
                    } else {
                        PlayerPlatform.host.playOnLinkedDevice(device.id)
                    }
                },
            )
        }
        item {
            Spacer(Modifier.height(4.dp))
            VolumeRow(routeKey = listOf(outputs, cast.connectedName, watch.active, link.peers))
        }
    }
}

@Composable
private fun NocturneFxBody(
    speed: Float,
    pitch: Float,
    reverb: Float,
    vocalReduction: Float,
    accentColor: Color,
    onSpeedChange: (Float) -> Unit,
    onPitchChange: (Float) -> Unit,
    onReverbChange: (Float) -> Unit,
    onVocalReductionChange: (Float) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "Audio FX",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = Color.White,
            )
            val fxActive = speed != 1.0f || pitch != 1.0f || reverb > 0.005f || vocalReduction > 0.005f
            if (fxActive) {
                Text(
                    text = "Reset",
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                    color = accentColor,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable {
                            onSpeedChange(1.0f)
                            onPitchChange(1.0f)
                            onReverbChange(0f)
                            onVocalReductionChange(0f)
                        }
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                )
            }
        }
        NocturneFxSlider(
            label = "Speed",
            valueText = String.format(Locale.US, "%.2fx", speed),
            value = speed,
            range = 0.5f..2.0f,
            accentColor = accentColor,
            onValueChange = onSpeedChange,
        )
        NocturneFxSlider(
            label = "Pitch",
            valueText = String.format(Locale.US, "%.2fx", pitch),
            value = pitch,
            range = 0.5f..2.0f,
            accentColor = accentColor,
            onValueChange = onPitchChange,
        )
        NocturneFxSlider(
            label = "Reverb",
            valueText = "${(reverb * 100).toInt()}%",
            value = reverb,
            range = 0f..1f,
            accentColor = accentColor,
            onValueChange = onReverbChange,
        )
        NocturneFxSlider(
            label = "Karaoke (Vocal Reduction)",
            valueText = "${(vocalReduction * 100).toInt()}%",
            value = vocalReduction,
            range = 0f..1f,
            accentColor = accentColor,
            onValueChange = onVocalReductionChange,
        )
    }
}

@Composable
private fun NocturneFxSlider(
    label: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    accentColor: Color,
    onValueChange: (Float) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(label, style = MaterialTheme.typography.bodyMedium, color = Color.White.copy(alpha = 0.85f))
            Text(valueText, style = MaterialTheme.typography.labelMedium, color = accentColor, fontWeight = FontWeight.SemiBold)
        }
        Slider(
            value = value,
            onValueChange = onValueChange,
            valueRange = range,
            colors = SliderDefaults.colors(
                thumbColor = Color.White,
                activeTrackColor = accentColor,
                inactiveTrackColor = Color.White.copy(alpha = 0.16f),
            ),
        )
    }
}

private fun formatTimeMs(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val min = totalSec / 60L
    val sec = totalSec % 60L
    return String.format(Locale.US, "%d:%02d", min, sec)
}

@Composable
private fun NocturneSkipButtonIcon(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    contentDescription: String,
    progress: Float,
    direction: Float,
    tint: Color,
) {
    if (progress <= 0.001f || progress >= 0.999f) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = tint,
            modifier = Modifier.size(44.dp),
        )
        return
    }
    val outShift = direction * 26f * progress
    val outScale = 1f - 0.22f * progress
    val outAlpha = (1f - progress * 1.15f).coerceIn(0f, 1f)
    val inShift = direction * (-24f * (1f - progress))
    val inScale = 0.78f + 0.22f * progress
    val inAlpha = (progress * 1.25f).coerceIn(0f, 1f)
    Box(contentAlignment = Alignment.Center) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tint.copy(alpha = tint.alpha * outAlpha),
            modifier = Modifier
                .size(44.dp)
                .graphicsLayer {
                    translationX = outShift
                    scaleX = outScale
                    scaleY = outScale
                },
        )
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = tint.copy(alpha = tint.alpha * inAlpha),
            modifier = Modifier
                .size(44.dp)
                .graphicsLayer {
                    translationX = inShift
                    scaleX = inScale
                    scaleY = inScale
                },
        )
    }
}

@Composable
private fun NocturneDesktopCardsStack(
    song: Song,
    lyrics: List<LyricLine>?,
    lyricsLoading: Boolean,
    position: PlaybackPosition,
    isPlaying: Boolean,
    primaryArtist: com.nocturne.music.data.model.ArtistCredit?,
    artistInfo: NocturneArtistInfo?,
    nextSong: Song?,
    onExpandLyrics: () -> Unit,
    onViewArtist: () -> Unit,
    onOpenQueue: () -> Unit,
    onPlayNext: () -> Unit,
) {
    val cardShape = RoundedCornerShape(18.dp)
    val cardBg = Color.White.copy(alpha = 0.065f)
    val cardBorder = Color.White.copy(alpha = 0.12f)

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // 1. Larger LYRICS preview card with the same live synced animations as the full page
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(cardShape)
                .background(cardBg)
                .border(0.75.dp, cardBorder, cardShape)
                .clickable(onClick = onExpandLyrics)
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        imageVector = NocturneIcons.LyricsQuote,
                        contentDescription = null,
                        tint = Color.White.copy(alpha = 0.72f),
                        modifier = Modifier.size(14.dp),
                    )
                    Text(
                        text = "LYRICS",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.9.sp,
                        ),
                        color = Color.White.copy(alpha = 0.72f),
                    )
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.14f))
                        .clickable(onClick = onExpandLyrics)
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                ) {
                    Text(
                        text = "Expand",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = Color.White,
                    )
                    Icon(
                        imageVector = Icons.Rounded.OpenInFull,
                        contentDescription = "Expand lyrics",
                        tint = Color.White,
                        modifier = Modifier.size(12.dp),
                    )
                }
            }

            if (lyricsLoading && lyrics.isNullOrEmpty()) {
                Box(
                    modifier = Modifier.fillMaxWidth().height(120.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator(
                        color = Color.White.copy(alpha = 0.65f),
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(22.dp),
                    )
                }
            } else if (lyrics.isNullOrEmpty()) {
                Box(
                    modifier = Modifier.fillMaxWidth().height(100.dp),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    Text(
                        text = "No lyrics available yet. Tap Expand to pick a source.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color.White.copy(alpha = 0.56f),
                    )
                }
            } else {
                // Lightweight animated preview on the ART screen; full word-sweep + blur runs on the expanded Lyrics page.
                val liveMs = position.positionMs
                val activeIdx = remember(lyrics, liveMs) {
                    var idx = 0
                    for (i in lyrics.indices) {
                        if (lyrics[i].timeMs <= liveMs) idx = i else break
                    }
                    idx
                }
                androidx.compose.animation.AnimatedContent(
                    targetState = activeIdx,
                    transitionSpec = {
                        (androidx.compose.animation.fadeIn(tween(260)) +
                            androidx.compose.animation.slideInVertically(tween(280)) { it / 4 }) togetherWith
                            (androidx.compose.animation.fadeOut(tween(200)) +
                                androidx.compose.animation.slideOutVertically(tween(220)) { -it / 4 })
                    },
                    label = "lyricsPreviewCard",
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(146.dp),
                ) { idx ->
                    val prevLine = lyrics.getOrNull(idx - 1)?.text
                    val curLine = lyrics.getOrNull(idx)?.text.orEmpty()
                    val nextLine = lyrics.getOrNull(idx + 1)?.text
                    val next2Line = lyrics.getOrNull(idx + 2)?.text
                    Column(
                        verticalArrangement = Arrangement.Center,
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        if (!prevLine.isNullOrBlank()) {
                            Text(
                                text = prevLine,
                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                color = Color.White.copy(alpha = 0.36f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Spacer(Modifier.height(6.dp))
                        }
                        Text(
                            text = curLine,
                            style = MaterialTheme.typography.titleLarge.copy(
                                fontWeight = FontWeight.ExtraBold,
                                lineHeight = 27.sp,
                            ),
                            color = Color.White,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (!nextLine.isNullOrBlank()) {
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = nextLine,
                                style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
                                color = Color.White.copy(alpha = 0.62f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        if (!next2Line.isNullOrBlank()) {
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = next2Line,
                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                color = Color.White.copy(alpha = 0.34f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }

        // 2. ABOUT THE ARTIST card with live avatar, listeners/subscribers, and bio
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(cardShape)
                .background(cardBg)
                .border(0.75.dp, cardBorder, cardShape)
                .clickable(onClick = onViewArtist)
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "ABOUT THE ARTIST",
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.9.sp,
                    ),
                    color = Color.White.copy(alpha = 0.72f),
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = "View profile",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = Color.White,
                    )
                    Icon(
                        imageVector = Icons.Rounded.ChevronRight,
                        contentDescription = null,
                        tint = Color.White.copy(alpha = 0.85f),
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
            val artistLabel = artistInfo?.name ?: primaryArtist?.name ?: song.artist
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.12f))
                        .border(0.75.dp, Color.White.copy(alpha = 0.18f), CircleShape),
                ) {
                    if (!artistInfo?.thumbnailUrl.isNullOrBlank()) {
                        AsyncImage(
                            model = artistInfo?.thumbnailUrl,
                            contentDescription = artistLabel,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                    } else {
                        Text(
                            text = artistLabel.take(1).uppercase(Locale.getDefault()),
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = Color.White,
                        )
                    }
                }
                Column(Modifier.weight(1f)) {
                    Text(
                        text = artistLabel,
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = artistInfo?.subtitle
                            ?: song.albumName?.takeIf { it.isNotBlank() }
                            ?: "Tap to view artist profile",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White.copy(alpha = 0.65f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (!artistInfo?.bio.isNullOrBlank()) {
                Text(
                    text = artistInfo?.bio.orEmpty(),
                    style = MaterialTheme.typography.bodySmall.copy(lineHeight = 18.sp),
                    color = Color.White.copy(alpha = 0.70f),
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        // 3. NEXT IN QUEUE card
        if (nextSong != null) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(cardShape)
                    .background(cardBg)
                    .border(0.75.dp, cardBorder, cardShape)
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "NEXT IN QUEUE",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.9.sp,
                        ),
                        color = Color.White.copy(alpha = 0.72f),
                    )
                    Text(
                        text = "Open queue",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = Color.White,
                        modifier = Modifier
                            .clip(CircleShape)
                            .clickable(onClick = onOpenQueue)
                            .padding(horizontal = 8.dp, vertical = 2.dp),
                    )
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .clickable(onClick = onPlayNext)
                        .padding(vertical = 2.dp),
                ) {
                    AsyncImage(
                        model = nextSong.thumbnailUrl,
                        contentDescription = nextSong.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(46.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .border(0.75.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(10.dp)),
                    )
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = nextSong.title,
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = nextSong.artist,
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White.copy(alpha = 0.65f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Icon(
                        imageVector = Icons.Rounded.ChevronRight,
                        contentDescription = null,
                        tint = Color.White.copy(alpha = 0.55f),
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }
    }
}
