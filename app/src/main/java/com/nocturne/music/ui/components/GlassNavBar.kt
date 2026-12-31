/*
 * The bar's structure and its inline/expanded behaviour are
 * EchoMusicApp/Echo-Music's AppFloatingNavBar + FloatingMiniPlayer (GPL-3.0),
 * over the FloatingTabBar vendored in [com.nocturne.music.ui.components.floatingtabbar].
 * BitChord's own tabs, song model, transport and haptics are wired through it in
 * place of Echo's Screens routing and PlayerConnection.
 */
package com.nocturne.music.ui.components

import android.os.Build
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.layoutId
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.fastCoerceIn
import androidx.compose.ui.util.lerp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.nocturne.music.R
import com.nocturne.music.data.model.ROW_ART_PX
import com.nocturne.music.data.model.Song
import com.nocturne.music.data.model.artworkAt
import com.nocturne.music.data.settings.AppSettings
import com.nocturne.music.playback.MusicOnlyPlayback
import com.nocturne.music.ui.components.backdrop.Backdrop
import com.nocturne.music.ui.components.backdrop.backdrops.layerBackdrop
import com.nocturne.music.ui.components.backdrop.backdrops.rememberLayerBackdrop
import com.nocturne.music.ui.components.backdrop.drawBackdrop
import com.nocturne.music.ui.components.backdrop.effects.lens
import com.nocturne.music.ui.components.backdrop.highlight.Highlight
import com.nocturne.music.ui.components.backdrop.shadow.Shadow
import com.nocturne.music.ui.components.floatingtabbar.FloatingTabBarScrollConnection
import com.nocturne.music.ui.haptics.Haptic
import com.nocturne.music.ui.haptics.rememberHaptics
import com.nocturne.music.ui.player.AndroidMusicVideo
import com.nocturne.music.ui.player.PlayerDock
import com.nocturne.music.ui.player.rememberArtworkColors
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.materials.ExperimentalHazeMaterialsApi
import dev.chrisbanes.haze.materials.HazeMaterials
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.height
import androidx.compose.material3.LocalTextStyle
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.style.LineHeightStyle
import com.nocturne.music.ui.squareglass.GlassWarmUp
import com.nocturne.music.ui.squareglass.LiquidBottomTab
import com.nocturne.music.ui.squareglass.LiquidBottomTabs
import com.nocturne.music.ui.squareglass.LocalAppBackdrop as SquareAppBackdrop
import com.nocturne.music.ui.squareglass.LocalGlassEffectConfig as SquareGlassConfig
import com.nocturne.music.ui.squareglass.LocalLightTheme as SquareLightTheme
import com.nocturne.music.ui.squareglass.LocalLiquidBottomTabsReplica
import com.nocturne.music.ui.squareglass.floatingtabbar.FloatingTabBar as SquareFloatingTabBar
import com.nocturne.music.ui.squareglass.floatingtabbar.FloatingTabBarDefaults as SquareFloatingTabBarDefaults
import com.nocturne.music.ui.squareglass.floatingtabbar.LocalFloatingTabBarInline
import com.nocturne.music.ui.squareglass.floatingtabbar.LocalGeometricFloatingTabBar
import com.nocturne.music.ui.squareglass.floatingtabbar.sharedSearchTab
import com.nocturne.music.ui.squareglass.isGlassAllowed as isSquareGlassAllowed
import com.nocturne.music.ui.squareglass.liquidGlass as squareLiquidGlass
import com.nocturne.music.ui.squareglass.rememberSquareGlassConfig
import com.nocturne.music.ui.squareglass.shapes.ContinuousCapsule
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * The liquid glass navigation bar: the iOS 26 shape where the now playing
 * controls and the tabs are one component rather than two stacked bars.
 *
 * Expanded, it is a full width now playing pill sitting over the tab pill and a
 * separate circular Search tab. Scrolling down collapses it inline — the tabs
 * fold down to just the selected one, the now playing controls narrow into the
 * gap between it and Search, and the whole thing becomes a single row the width
 * of the screen. Scrolling back up expands it. The fold is driven by
 * [scrollConnection], which the page's scroll has to be dispatched into for any
 * of this to move; see MainActivity's `nestedScroll`.
 *
 * Every surface here samples the app backdrop through [Modifier.liquidGlass], so
 * this is only ever used where that is supported and switched on — off either,
 * MainActivity draws [MiniPlayer] and [FloatingBottomBar] instead.
 *
 * [song] null means nothing is playing, and the accessory is simply absent: the
 * bar is then the tab pill and Search alone, and the collapse still works.
 */
/** Surface rendering style for the unified scroll-collapsing floating nav bar. */
enum class NavBarSurfaceStyle {
    LIQUID_GLASS,
    FROSTED,
    M3E,
    NOCTURNE,
}

@OptIn(ExperimentalHazeMaterialsApi::class)
@Composable
fun GlassNavBar(
    tabs: List<BottomTab>,
    selectedIndex: Int,
    onTabSelected: (Int) -> Unit,
    scrollConnection: FloatingTabBarScrollConnection,
    song: Song?,
    isPlaying: Boolean,
    isLoading: Boolean,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    onExpand: () -> Unit,
    /** @see com.nocturne.music.data.listentogether.ListenTogether.State.controlsLocked */
    controlsLocked: Boolean = false,
    onBlockedControl: () -> Unit = {},
    /** Where the player's artwork lands when it closes into this bar. */
    dock: PlayerDock? = null,
    /** Dragging the bar's player up into the full player. */
    pull: MiniPlayerPull? = null,
    surfaceStyle: NavBarSurfaceStyle = NavBarSurfaceStyle.LIQUID_GLASS,
    hazeState: HazeState? = null,
    reduceDynamicBlur: Boolean = false,
    onCreateClick: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    // Held for the same reason [tabs] is. The glass factory below closes over
    // this shape, and a fresh RoundedCornerShape each pass means a fresh factory
    // lambda, which the tab bar sees as a changed argument and recomposes on.
    val pillShape = remember { RoundedCornerShape(percent = 50) }
    val contentColor = when (surfaceStyle) {
        NavBarSurfaceStyle.M3E -> MaterialTheme.colorScheme.onSurface
        NavBarSurfaceStyle.FROSTED -> MaterialTheme.colorScheme.onSurface
        NavBarSurfaceStyle.NOCTURNE -> MaterialTheme.colorScheme.onSurface
        NavBarSurfaceStyle.LIQUID_GLASS -> glassContentColor()
    }
    val selectedColor = when (surfaceStyle) {
        NavBarSurfaceStyle.M3E -> MaterialTheme.colorScheme.primary
        else -> contentColor
    }
    val unselectedColor = contentColor.copy(alpha = 0.65f)
    val haptics = rememberHaptics()

    val currentOnTabSelected by rememberUpdatedState(onTabSelected)
    val standaloneIndex = tabs.lastIndex

    val frostedContainer = MaterialTheme.colorScheme.surface.copy(alpha = 0.72f)
    val m3eArtSeed = if (surfaceStyle == NavBarSurfaceStyle.M3E) {
        rememberArtworkColors(song?.thumbnailUrl).colors.firstOrNull()
    } else {
        null
    }
    val m3eBase = MaterialTheme.colorScheme.surfaceContainerHigh
    val m3eContainer = (m3eArtSeed?.let { lerp(m3eBase, it, 0.24f) } ?: m3eBase).copy(alpha = 0.90f)
    val m3eBorder = (m3eArtSeed?.copy(alpha = 0.32f)
        ?: MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.30f))
    val glassSurface: @Composable () -> Modifier = {
        when (surfaceStyle) {
            NavBarSurfaceStyle.LIQUID_GLASS -> Modifier.liquidGlass(shape = pillShape)
            NavBarSurfaceStyle.FROSTED -> Modifier
                .clip(pillShape)
                .then(
                    if (hazeState != null && !reduceDynamicBlur) {
                        Modifier.optimizedHazeEffect(
                            state = hazeState,
                            style = HazeMaterials.regular(frostedContainer),
                        )
                    } else {
                        Modifier.background(frostedContainer)
                    },
                )
                .border(0.75.dp, Color.White.copy(alpha = 0.18f), pillShape)
            NavBarSurfaceStyle.NOCTURNE -> {
                val rShape = RoundedCornerShape(com.nocturne.music.ui.theme.LocalCornerRadiusDp.current.dp)
                Modifier
                    .clip(rShape)
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.86f))
                    .border(0.75.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.8f), rShape)
            }
            NavBarSurfaceStyle.M3E -> Modifier
                .clip(pillShape)
                .then(
                    if (hazeState != null && !reduceDynamicBlur) {
                        Modifier.optimizedHazeEffect(
                            state = hazeState,
                            style = HazeMaterials.ultraThin(m3eContainer),
                        )
                    } else {
                        Modifier.background(m3eContainer)
                    },
                )
                .border(0.75.dp, m3eBorder, pillShape)
        }
    }

    if (surfaceStyle == NavBarSurfaceStyle.M3E) {
        M3EExpandingNavBar(
            tabs = tabs,
            selectedIndex = selectedIndex,
            onTabSelected = onTabSelected,
            scrollConnection = scrollConnection,
            song = song,
            isPlaying = isPlaying,
            isLoading = isLoading,
            onPlayPause = onPlayPause,
            onNext = onNext,
            onPrevious = onPrevious,
            onExpand = onExpand,
            controlsLocked = controlsLocked,
            onBlockedControl = onBlockedControl,
            dock = dock,
            pull = pull,
            hazeState = hazeState,
            reduceDynamicBlur = reduceDynamicBlur,
            modifier = modifier,
        )
        return
    }
    if (surfaceStyle == NavBarSurfaceStyle.NOCTURNE) {
        NocturneUiNavBar(
            tabs = tabs,
            selectedIndex = selectedIndex,
            onTabSelected = onTabSelected,
            scrollConnection = scrollConnection,
            song = song,
            isPlaying = isPlaying,
            isLoading = isLoading,
            onPlayPause = onPlayPause,
            onNext = onNext,
            onPrevious = onPrevious,
            onExpand = onExpand,
            controlsLocked = controlsLocked,
            onBlockedControl = onBlockedControl,
            dock = dock,
            pull = pull,
            hazeState = hazeState,
            reduceDynamicBlur = reduceDynamicBlur,
            modifier = modifier,
        )
        return
    }

    val useLiquidGlass =
        surfaceStyle == NavBarSurfaceStyle.LIQUID_GLASS && !reduceDynamicBlur && isSquareGlassAllowed()
    SquareExactGlassNavBar(
        tabs = tabs,
        selectedIndex = selectedIndex,
        onTabSelected = onTabSelected,
        scrollConnection = scrollConnection,
        song = song,
        isPlaying = isPlaying,
        isLoading = isLoading,
        onPlayPause = onPlayPause,
        onNext = onNext,
        onPrevious = onPrevious,
        onExpand = onExpand,
        controlsLocked = controlsLocked,
        onBlockedControl = onBlockedControl,
        dock = dock,
        pull = pull,
        onCreateClick = onCreateClick,
        useLiquidGlass = useLiquidGlass,
        fallbackSurface = glassSurface,
        modifier = modifier,
    )
    return

    val foldAnim = remember { Animatable(if (scrollConnection.isInline) 1f else 0f) }
    LaunchedEffect(scrollConnection.isInline) {
        foldAnim.animateTo(
            targetValue = if (scrollConnection.isInline) 1f else 0f,
            animationSpec = spring(dampingRatio = 0.9f, stiffness = Spring.StiffnessMediumLow),
        )
    }

    val capsuleTabs = remember(tabs) { if (tabs.size > 1) tabs.dropLast(1) else tabs }
    val standaloneTabItem = remember(tabs) { if (tabs.size > 1) tabs.last() else null }
    val capsuleSelectedIndex = if (selectedIndex < capsuleTabs.size) selectedIndex else 0
    val capsuleIndicatorVisible = selectedIndex < capsuleTabs.size
    val standaloneSelected = standaloneTabItem != null && selectedIndex == standaloneIndex
    val indicatorColor = when (surfaceStyle) {
        NavBarSurfaceStyle.NOCTURNE -> MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
        NavBarSurfaceStyle.M3E -> MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.88f)
        NavBarSurfaceStyle.FROSTED -> contentColor.copy(alpha = 0.22f)
        NavBarSurfaceStyle.LIQUID_GLASS -> glassIndicatorColor()
    }
    val glassBackdrop: Backdrop? = if (
        surfaceStyle == NavBarSurfaceStyle.LIQUID_GLASS && isGlassSupported() && !reduceDynamicBlur
    ) {
        LocalAppBackdrop.current
    } else {
        null
    }

    SquareBottomBar(
        fold = foldAnim.asState(),
        accessoryVisible = song != null,
        standaloneVisible = standaloneTabItem != null,
        modifier = modifier
            .windowInsetsPadding(floatingBarInsets)
            .padding(horizontal = NAV_BAR_GUTTER)
            .padding(bottom = NAV_BAR_LIFT)
            .fillMaxWidth(),
        capsule = { readFold ->
            SquareLiquidCapsuleTabs(
                fold = readFold,
                selectedIndex = capsuleSelectedIndex,
                onTabSelected = { target ->
                    if (target != selectedIndex) haptics.play(Haptic.Select)
                    currentOnTabSelected(target)
                },
                tabsCount = capsuleTabs.size,
                indicatorVisible = capsuleIndicatorVisible,
                indicatorColor = indicatorColor,
                accentColor = selectedColor,
                pillShape = pillShape,
                backdrop = glassBackdrop,
                glassShell = glassSurface,
                padding = PILL_INSET,
                modifier = Modifier.fillMaxSize(),
            ) {
                capsuleTabs.forEachIndexed { index, tab ->
                    val isSelected = index == selectedIndex
                    val tint = if (isSelected) selectedColor else unselectedColor
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                        modifier = Modifier
                            .fillMaxSize()
                            .clip(pillShape)
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = {
                                    if (!isSelected) haptics.play(Haptic.Select)
                                    currentOnTabSelected(index)
                                },
                            ),
                    ) {
                        if (tab.avatarUrl != null) {
                            AsyncImage(
                                model = tab.avatarUrl,
                                contentDescription = tab.label,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(TAB_ICON_SIZE)
                                    .clip(CircleShape),
                            )
                        } else {
                            Icon(
                                imageVector = tab.icon,
                                contentDescription = tab.label,
                                tint = tint,
                                modifier = Modifier.size(TAB_ICON_SIZE),
                            )
                        }
                        Text(
                            text = tab.label,
                            style = tabLabelStyle(),
                            color = tint,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .foldHeight(readFold)
                                .foldAlpha(readFold)
                                .padding(top = TAB_ICON_LABEL_GAP),
                        )
                    }
                }
            }
        },
        standalone = {
            if (standaloneTabItem != null) {
                val tint = if (standaloneSelected) selectedColor else unselectedColor
                val standaloneAlpha by animateFloatAsState(
                    targetValue = if (standaloneSelected) 1f else 0f,
                    animationSpec = tween(200),
                    label = "standaloneSelectedAlpha",
                )
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxSize()
                        .then(glassSurface())
                        .clip(pillShape)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = {
                                if (!standaloneSelected) haptics.play(Haptic.Select)
                                currentOnTabSelected(standaloneIndex)
                            },
                        ),
                ) {
                    if (standaloneAlpha > 0.01f) {
                        Box(
                            Modifier
                                .fillMaxSize()
                                .padding(PILL_INSET)
                                .graphicsLayer { alpha = standaloneAlpha }
                                .background(indicatorColor, pillShape),
                        )
                    }
                    Icon(
                        imageVector = standaloneTabItem.icon,
                        contentDescription = standaloneTabItem.label,
                        tint = tint,
                        modifier = Modifier.size(TAB_ICON_SIZE),
                    )
                }
            }
        },
        accessory = {
            if (song != null) {
                GlassNowPlaying(
                    song = song,
                    isInline = scrollConnection.isInline,
                    isPlaying = isPlaying,
                    isLoading = isLoading,
                    contentColor = contentColor,
                    onPlayPause = onPlayPause,
                    onNext = onNext,
                    onPrevious = onPrevious,
                    onExpand = onExpand,
                    controlsLocked = controlsLocked,
                    onBlockedControl = onBlockedControl,
                    dock = dock,
                    pull = pull,
                    modifier = Modifier.fillMaxSize().then(glassSurface()),
                )
            }
        },
    )
}

private const val SlotCapsule = "capsule"
private const val SlotStandalone = "standalone"
private const val SlotAccessory = "accessory"

/** Single-pass folding bottom bar adapted from Square's SquareBottomBar: zero recomposition per fold frame. */
@Composable
private fun SquareBottomBar(
    fold: State<Float>,
    accessoryVisible: Boolean,
    standaloneVisible: Boolean,
    modifier: Modifier = Modifier,
    tabSpacing: Dp = 8.dp,
    openHeight: Dp = 56.dp,
    foldedHeight: Dp = 46.dp,
    accessoryHeight: Dp = 44.dp,
    accessoryGap: Dp = 8.dp,
    capsule: @Composable (fold: () -> Float) -> Unit,
    standalone: @Composable () -> Unit,
    accessory: @Composable () -> Unit,
) {
    val density = LocalDensity.current
    val spacingPx = with(density) { tabSpacing.roundToPx() }
    val openPx = with(density) { openHeight.roundToPx() }
    val foldedPx = with(density) { foldedHeight.roundToPx() }
    val accessoryPx = with(density) { accessoryHeight.roundToPx() }
    val gapPx = with(density) { accessoryGap.roundToPx() }

    val foldState = rememberUpdatedState(fold.value)
    val readFold = remember { { foldState.value } }

    Layout(
        modifier = modifier,
        content = {
            Box(Modifier.layoutId(SlotCapsule)) { capsule(readFold) }
            if (standaloneVisible) {
                Box(Modifier.layoutId(SlotStandalone)) { standalone() }
            }
            if (accessoryVisible) {
                Box(Modifier.layoutId(SlotAccessory)) { accessory() }
            }
        },
    ) { measurables, constraints ->
        val f = readFold()
        val width = constraints.maxWidth
        val rowHeight = lerp(openPx, foldedPx, f)

        val standaloneNode = measurables.firstOrNull { it.layoutId == SlotStandalone }
        val standalonePlaceable = standaloneNode?.measure(Constraints.fixed(rowHeight, rowHeight))
        val standaloneWidth = standalonePlaceable?.width ?: 0
        val standaloneGap = if (standalonePlaceable != null) spacingPx else 0

        val capsuleNode = measurables.first { it.layoutId == SlotCapsule }
        val capsuleOpen = (width - standaloneWidth - standaloneGap).coerceAtLeast(rowHeight)
        val capsuleWidth = lerp(capsuleOpen, rowHeight, f)
        val capsulePlaceable = capsuleNode.measure(Constraints.fixed(capsuleWidth, rowHeight))

        val accessoryNode = measurables.firstOrNull { it.layoutId == SlotAccessory }
        val accessoryFoldedWidth =
            (width - capsuleWidth - standaloneWidth - spacingPx - standaloneGap).coerceAtLeast(0)
        val accessoryWidth = lerp(width, accessoryFoldedWidth, f)
        val accessoryPlaceable = accessoryNode?.measure(
            Constraints.fixed(accessoryWidth.coerceAtLeast(1), lerp(accessoryPx, rowHeight, f)),
        )

        val totalHeight = if (accessoryPlaceable != null) {
            lerp(accessoryPx + gapPx + openPx, foldedPx, f)
        } else {
            rowHeight
        }

        layout(width, totalHeight) {
            val rowTop = totalHeight - rowHeight
            capsulePlaceable.place(0, rowTop)
            standalonePlaceable?.place(width - standalonePlaceable.width, rowTop)
            accessoryPlaceable?.place(
                x = lerp(0, capsuleWidth + spacingPx, f),
                y = lerp(0, rowTop, f),
            )
        }
    }
}

private fun Modifier.foldAlpha(fold: () -> Float, until: Float = 0.45f): Modifier =
    graphicsLayer { alpha = (1f - fold() / until).coerceIn(0f, 1f) }

private fun Modifier.foldHeight(fold: () -> Float, until: Float = 0.45f): Modifier =
    layout { measurable, constraints ->
        val placeable = measurable.measure(constraints)
        val keep = (1f - fold() / until).coerceIn(0f, 1f)
        val height = (placeable.height * keep).roundToInt()
        layout(placeable.width, height) { placeable.place(0, 0) }
    }

/** Tabs inside the folding capsule with an expanding above-bar liquid-glass lens selector that refracts icons & text. */
@Composable
private fun FoldingTabs(
    fold: () -> Float,
    selectedIndex: Int,
    indicatorVisible: Boolean,
    padding: Dp = 4.dp,
    puckColor: Color,
    puckShape: RoundedCornerShape,
    backdrop: Backdrop?,
    shellBackdrop: Backdrop,
    tabCount: Int,
    onTabSelected: (Int) -> Unit,
    modifier: Modifier = Modifier,
    tabs: @Composable () -> Unit,
) {
    val density = LocalDensity.current
    val paddingPx = with(density) { padding.roundToPx() }
    val selected = rememberUpdatedState(selectedIndex)
    val puck = remember { Animatable(selectedIndex.toFloat()) }
    val pressAnim = remember { Animatable(0f) }
    val dragVel = remember { Animatable(0f) }
    var dragging by remember { mutableStateOf(false) }

    val customRefraction by AppSettings.glassRefraction.collectAsStateWithLifecycle()
    val customChroma by AppSettings.glassChromaticAberration.collectAsStateWithLifecycle()
    val glassPerformance by AppSettings.glassPerformance.collectAsStateWithLifecycle()
    val tabsBackdrop = rememberLayerBackdrop()

    LaunchedEffect(selectedIndex) {
        if (!dragging) {
            // Brief expand pop while gliding to a tapped tab, then settle cleanly.
            launch {
                pressAnim.animateTo(0.65f, spring(dampingRatio = 0.7f, stiffness = Spring.StiffnessMedium))
                pressAnim.animateTo(0f, spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMediumLow))
            }
            puck.animateTo(
                selectedIndex.toFloat(),
                spring(dampingRatio = 0.78f, stiffness = Spring.StiffnessMediumLow),
            )
        }
    }

    val indicatorAlpha by animateFloatAsState(
        targetValue = if (indicatorVisible) 1f else 0f,
        animationSpec = tween(200),
        label = "foldingPuckAlpha",
    )

    val scope = rememberCoroutineScope()
    val dragCallback = rememberUpdatedState(onTabSelected)
    val puckDrag = if (tabCount > 1) {
        Modifier.pointerInput(tabCount) {
            detectHorizontalDragGestures(
                onDragStart = {
                    dragging = true
                    scope.launch {
                        pressAnim.animateTo(1f, spring(dampingRatio = 0.65f, stiffness = Spring.StiffnessMedium))
                    }
                },
                onDragCancel = {
                    dragging = false
                    scope.launch {
                        launch { pressAnim.animateTo(0f, spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMediumLow)) }
                        launch { dragVel.animateTo(0f, spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessMedium)) }
                        puck.animateTo(selected.value.toFloat())
                    }
                },
                onHorizontalDrag = { _, amount ->
                    val step = ((size.width - paddingPx * 2) / tabCount.toFloat()).coerceAtLeast(1f)
                    val deltaTab = amount / step
                    scope.launch {
                        puck.snapTo((puck.value + deltaTab).coerceIn(0f, (tabCount - 1).toFloat()))
                        dragVel.snapTo((deltaTab * 3.5f).fastCoerceIn(-0.22f, 0.22f))
                    }
                },
                onDragEnd = {
                    dragging = false
                    val nearest = puck.value.roundToInt().coerceIn(0, tabCount - 1)
                    scope.launch {
                        launch { pressAnim.animateTo(0f, spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMediumLow)) }
                        launch { dragVel.animateTo(0f, spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessMedium)) }
                        puck.animateTo(
                            nearest.toFloat(),
                            spring(dampingRatio = 0.78f, stiffness = Spring.StiffnessMediumLow),
                        )
                    }
                    if (nearest != selected.value) dragCallback.value(nearest)
                },
            )
        }
    } else {
        Modifier
    }

    val expandedPuckLayout = Modifier
        .puckLayout(
            fold = fold,
            position = { puck.value },
            count = tabCount,
            paddingPx = paddingPx,
            pressProgress = { pressAnim.value },
            velocityStretch = { dragVel.value },
        )
        .graphicsLayer { alpha = indicatorAlpha }

    val pressTouch = Modifier.pointerInput(tabCount) {
        awaitEachGesture {
            awaitFirstDown(requireUnconsumed = false)
            scope.launch {
                pressAnim.animateTo(1f, spring(dampingRatio = 0.65f, stiffness = Spring.StiffnessMedium))
            }
            try {
                waitForUpOrCancellation()
            } finally {
                if (!dragging) {
                    scope.launch {
                        pressAnim.animateTo(0f, spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMediumLow))
                    }
                }
            }
        }
    }

    Box(modifier.then(pressTouch).then(puckDrag)) {
        // 1. Resting opaque-enough selector pill behind the icons (fades out as the floating glass lens lifts above).
        if (indicatorAlpha > 0.01f) {
            val restingAlpha = (1f - pressAnim.value * 0.92f).coerceIn(0f, 1f)
            if (restingAlpha > 0.01f) {
                Box(
                    Modifier
                        .puckLayout(
                            fold = fold,
                            position = { puck.value },
                            count = tabCount,
                            paddingPx = paddingPx,
                            pressProgress = { pressAnim.value * 0.35f },
                            velocityStretch = { 0f },
                        )
                        .graphicsLayer { alpha = indicatorAlpha * restingAlpha }
                        .background(puckColor, puckShape),
                )
            }
        }

        // 2. Tab row (icons + labels) recorded into tabsBackdrop so the above-bar lens can refract them!
        Layout(
            modifier = Modifier.layerBackdrop(tabsBackdrop),
            content = tabs,
        ) { measurables, constraints ->
            val f = fold()
            val width = constraints.maxWidth
            val height = constraints.maxHeight
            val inner = (width - paddingPx * 2).coerceAtLeast(1)
            val count = measurables.size
            val open = if (count > 0) inner / count else inner
            val chosen = selected.value.coerceIn(0, (count - 1).coerceAtLeast(0))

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

        // 3. Above-the-navbar expanding liquid-glass lens (refracts the navbar's glass shell + icons/text while keeping the bar frosted).
        val lift = pressAnim.value
        if (indicatorAlpha > 0.01f && lift > 0.01f && backdrop != null) {
            val lensScale = (0.4f + customRefraction * 1.2f) * lift
            val compositeBackdrop = remember(backdrop, shellBackdrop) {
                object : Backdrop {
                    override val isCoordinatesDependent = true
                    override fun androidx.compose.ui.graphics.drawscope.DrawScope.drawBackdrop(
                        density: androidx.compose.ui.unit.Density,
                        coordinates: androidx.compose.ui.layout.LayoutCoordinates?,
                        layerBlock: (androidx.compose.ui.graphics.GraphicsLayerScope.() -> Unit)?,
                    ) {
                        with(backdrop) { drawBackdrop(density, coordinates, layerBlock) }
                        with(shellBackdrop) { drawBackdrop(density, coordinates, layerBlock) }
                    }
                }
            }
            // Layer A: refracts the navbar's own glass shell (not a transparent hole) with rim highlight + shadow.
            Box(
                expandedPuckLayout.drawBackdrop(
                    backdrop = compositeBackdrop,
                    shape = { puckShape },
                    effects = {
                        if (!glassPerformance && customRefraction > 0.01f && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            lens(
                                refractionHeight = 11f.dp.toPx() * lensScale,
                                refractionAmount = 16f.dp.toPx() * lensScale,
                                depthEffect = true,
                                chromaticAberration = customChroma,
                            )
                        }
                    },
                    highlight = { Highlight.Default.copy(alpha = 0.85f * lift) },
                    shadow = { Shadow.Default.copy(alpha = 0.55f * lift) },
                    onDrawSurface = { drawRect(puckColor, alpha = 0.24f * lift) },
                ),
            )
            // Layer B: refracts the navbar's own icons & labels right through the floating lens!
            Box(
                expandedPuckLayout.drawBackdrop(
                    backdrop = tabsBackdrop,
                    shape = { puckShape },
                    effects = {
                        if (!glassPerformance && customRefraction > 0.01f && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            lens(
                                refractionHeight = 11f.dp.toPx() * lensScale,
                                refractionAmount = 16f.dp.toPx() * lensScale,
                                depthEffect = true,
                                chromaticAberration = customChroma,
                            )
                        }
                    },
                    highlight = null,
                    shadow = null,
                ),
            )
        }
    }
}

private fun Modifier.puckLayout(
    fold: () -> Float,
    position: () -> Float,
    count: Int,
    paddingPx: Int,
    pressProgress: () -> Float,
    velocityStretch: () -> Float,
): Modifier = layout { measurable, constraints ->
    val f = fold()
    val width = constraints.maxWidth
    val height = constraints.maxHeight
    val inner = (width - paddingPx * 2).coerceAtLeast(1)
    val open = if (count > 0) inner / count else inner
    val baseW = lerp(open, inner, f)
    val baseH = (height - paddingPx * 2).coerceAtLeast(1)

    val p = pressProgress().coerceIn(0f, 1.15f)
    val vel = kotlin.math.abs(velocityStretch())
    val scaleX = lerp(1f, 1.26f, p) * (1f + vel * 0.5f)
    val scaleY = lerp(1f, 1.44f, p) * (1f - vel * 0.25f)
    val expandedW = (baseW * scaleX).roundToInt().coerceAtLeast(1)
    val expandedH = (baseH * scaleY).roundToInt().coerceAtLeast(1)

    val placeable = measurable.measure(Constraints.fixed(expandedW, expandedH))
    layout(width, height) {
        val baseX = paddingPx + lerp((position() * open).roundToInt(), 0, f)
        val x = baseX - (expandedW - baseW) / 2
        val y = paddingPx - (expandedH - baseH) / 2
        placeable.place(x, y)
    }
}

/**
 * The now playing controls docked into [GlassNavBar] as its accessory.
 *
 * Two densities of the same row rather than two components, so the shared
 * element carrying it between the bar's states has one thing to interpolate:
 * [isInline] drops the skip button and draws the play button smaller. The
 * artwork and the type are the same at both, as they are in Apple's accessory,
 * which only changes width between its two placements.
 *
 * The content is [MiniPlayer]'s — same artwork, same transport, same haptics —
 * and not Echo's, which reaches into a player connection this app doesn't have.
 * The press response is Echo's, and belongs to the glass rather than the row:
 * a surface you can push on is the whole point of the material.
 */
@Composable
private fun GlassNowPlaying(
    song: Song,
    isInline: Boolean,
    isPlaying: Boolean,
    isLoading: Boolean,
    contentColor: Color,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    onExpand: () -> Unit,
    controlsLocked: Boolean,
    onBlockedControl: () -> Unit,
    dock: PlayerDock?,
    pull: MiniPlayerPull?,
    modifier: Modifier = Modifier,
) {
    val haptics = rememberHaptics()
    val pressSource = remember { MutableInteractionSource() }
    val isPressed by pressSource.collectIsPressedAsState()
    val pressScale by animateFloatAsState(
        targetValue = if (isPressed) 1.04f else 1f,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "accessoryPressScale",
    )

    val titleStyle = MaterialTheme.typography.titleMedium.copy(
        fontSize = ACCESSORY_TITLE_SIZE,
        fontWeight = ACCESSORY_TITLE_WEIGHT,
        letterSpacing = ACCESSORY_TITLE_TRACKING,
    )
    val artistStyle = MaterialTheme.typography.bodyMedium.copy(
        fontSize = ACCESSORY_ARTIST_SIZE,
        letterSpacing = ACCESSORY_ARTIST_TRACKING,
    )
    val glyphSlot = if (isInline) 32.dp else 40.dp
    val glyphSize = if (isInline) 24.dp else EXPANDED_GLYPH_SIZE

    Box(
        // Inline, the accessory is stretched to the row's height by the tab bar
        // (`fillMaxHeight` on a row measured at IntrinsicSize.Max), and this row
        // is shorter than that — the tab pill beside it, with a 28dp glyph in
        // 10dp of padding, is the tallest thing in the row and sets the height.
        // A Box defaults to TopStart, so the artwork and the transport sat a
        // couple of dp above the pill's centre line. Expanded the Box wraps its
        // content, so centring is a no-op there.
        contentAlignment = Alignment.Center,
        // The gestures and the tap belong to the whole glass surface, not the
        // row centred in it. Inline, that row is shorter than the pill it sits
        // in, and a pull started in the strip above or below it went nowhere —
        // on a bar only 48dp tall to begin with.
        modifier = Modifier
            // Outside the press scale, which it lifts along with everything else.
            .miniPlayerGestures(
                pull = pull,
                onNext = {
                    haptics.play(Haptic.SkipNext)
                    onNext()
                },
                onPrevious = {
                    haptics.play(Haptic.SkipPrevious)
                    onPrevious()
                },
                locked = controlsLocked,
                onBlocked = onBlockedControl,
            )
            .graphicsLayer {
                scaleX = pressScale
                scaleY = pressScale
            }
            .then(modifier)
            .clickable(
                interactionSource = pressSource,
                indication = null,
                onClick = onExpand,
            ),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    // The artwork sits in the end of a capsule, which curves
                    // away from it; at 8dp its corner met the curve.
                    start = 16.dp,
                    end = if (isInline) 8.dp else 12.dp,
                    // Expanded, the 40dp play button and these come to the 48dp
                    // Apple's accessory is.
                    top = 4.dp,
                    bottom = 4.dp,
                ),
        ) {
            // A music video plays in the cover's place at its own 16:9, as in
            // the floating mini player; the full player takes it over when up.
            val showsPicture = song.isVideo && MusicOnlyPlayback.showsPicture(song.videoId)
            val artWidth by animateDpAsState(
                targetValue = if (showsPicture && !VideoThumbnails.square) ACCESSORY_ART_SIZE * (16f / 9f) else ACCESSORY_ART_SIZE,
                label = "glassMiniArtWidth",
            )
            Box(
                modifier = Modifier
                    .size(width = artWidth, height = ACCESSORY_ART_SIZE)
                    // Whichever of the two densities is on screen is the one
                    // the player flies to: only one is composed at rest.
                    .playerDockArt(dock, ACCESSORY_ART_CORNER)
                    .clip(RoundedCornerShape(ACCESSORY_ART_CORNER))
                    .background(MaterialTheme.colorScheme.surfaceVariant),
            ) {
                AsyncImage(
                    model = rememberRemoteArtworkUrl(song)?.artworkAt(ROW_ART_PX),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
                if (showsPicture) {
                    AndroidMusicVideo(
                        videoId = song.videoId,
                        fit = false,
                        onRenderedChanged = {},
                        modifier = Modifier.fillMaxSize(),
                        priority = 0,
                    )
                }
            }
            Spacer(Modifier.width(if (isInline) 8.dp else 9.dp))
            // Title and artist at both densities, as Apple Music has them, in its
            // small, openly spaced type (see [ACCESSORY_TITLE_SIZE]). The inline
            // row shares its width with the tab pill and the Search circle, so
            // a long line fades out at its end, as Apple's does.
            Column(Modifier.weight(1f)) {
                val secondary = contentColor.copy(alpha = 0.7f)
                ExplicitSongTitle(
                    song = song,
                    style = titleStyle,
                    color = contentColor,
                    badgeColor = secondary,
                    fadeOverflow = true,
                )
                FadingLine(
                    text = song.artist,
                    style = artistStyle,
                    color = secondary,
                )
            }
            if (isLoading) {
                Box(Modifier.size(glyphSlot), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(
                        color = contentColor,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(if (isInline) 18.dp else 20.dp),
                    )
                }
            } else {
                IconButton(
                    onClick = {
                        haptics.play(if (isPlaying) Haptic.Pause else Haptic.Resume)
                        onPlayPause()
                    },
                    modifier = Modifier.size(glyphSlot),
                ) {
                    Icon(
                        imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        contentDescription = stringResource(if (isPlaying) R.string.pause else R.string.play),
                        tint = contentColor,
                        modifier = Modifier.size(glyphSize),
                    )
                }
            }
            // Dropped inline: the collapsed row is sharing its width with the
            // tab pill and the Search circle, and the title is what has to
            // survive that, not a second transport button.
            if (!isInline) {
                // Glyph centres 44dp apart, as Apple's are.
                Spacer(Modifier.width(4.dp))
                IconButton(
                    onClick = {
                        haptics.play(Haptic.SkipNext)
                        onNext()
                    },
                    enabled = !controlsLocked,
                    modifier = Modifier.size(glyphSlot),
                ) {
                    MiniPlayerNextGlyph(
                        tint = contentColor.copy(alpha = if (controlsLocked) 0.3f else 1f),
                    )
                }
            }
        }
    }
}

/** The collapsed row's margin at either side of the screen, and its items' spacing. */
private val INLINE_GUTTER = 28.dp
private val INLINE_SPACING = 14.dp

/**
 * Half the difference between the expanded tab row, 62dp, and the collapsed
 * one, 48 — a 28dp glyph in 10dp of padding — so the one folds onto the
 * other's centre line.
 */
private val INLINE_LIFT = 7.dp

/**
 * The accessory's type, measured off Apple's, collapsed and expanded alike:
 * 13pt over 12pt, set looser than the scale's 16 and 14 as SF Pro Text spaces
 * these sizes — the title less so than measured, tuned by eye on device: in
 * Semibold +0.4 read loose and the cut's own spacing tight.
 */
private val ACCESSORY_TITLE_SIZE = 13.sp

/**
 * W700, which in this app's family draws the Semibold cut (see SFProDisplay):
 * Apple's accessory sets its title in Semibold, and the scale's W600 — the
 * Medium cut — read thin at 13sp.
 */
private val ACCESSORY_TITLE_WEIGHT = FontWeight.W700
private val ACCESSORY_TITLE_TRACKING = 0.15.sp
private val ACCESSORY_ARTIST_SIZE = 12.sp
private val ACCESSORY_ARTIST_TRACKING = 0.35.sp

/** The accessory's artwork, about Apple's 30pt at both densities, and its corner. */
private val ACCESSORY_ART_SIZE = 30.4.dp
private val ACCESSORY_ART_CORNER = 5.7.dp

/** The expanded play glyph: its triangle about Apple's 15pt tall. */
private val EXPANDED_GLYPH_SIZE = 29.dp

private const val SQUARE_SEARCH_CIRCLE_KEY = "square_search_circle"
private val SQUARE_BAR_HEIGHT = 54.dp
private val SQUARE_TAB_ICON_SIZE = 20.dp

/**
 * 3-piece split liquid glass navbar powered by Square's verbatim `LiquidBottomTabs` + iOS 27 AGSL glass:
 * - Left pill: Home | Library
 * - Center floating circular `+` button: Create sheet (Auto Playlist, Taste Match / Blend, Listen Together)
 * - Right pill: Search | You (with full-color PFP inside the glass selector)
 */
@OptIn(
    ExperimentalSharedTransitionApi::class,
    ExperimentalHazeMaterialsApi::class,
    androidx.compose.foundation.ExperimentalFoundationApi::class,
)
@Composable
private fun M3EExpandingNavBar(
    tabs: List<BottomTab>,
    selectedIndex: Int,
    onTabSelected: (Int) -> Unit,
    scrollConnection: FloatingTabBarScrollConnection,
    song: Song?,
    isPlaying: Boolean,
    isLoading: Boolean,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    onExpand: () -> Unit,
    controlsLocked: Boolean,
    onBlockedControl: () -> Unit,
    dock: PlayerDock?,
    pull: MiniPlayerPull?,
    hazeState: HazeState?,
    reduceDynamicBlur: Boolean,
    modifier: Modifier = Modifier,
) {
    val haptics = rememberHaptics()
    val pillShape = remember { RoundedCornerShape(percent = 50) }
    val containerBase = androidx.compose.ui.graphics.lerp(
        Color(0xFF040404),
        MaterialTheme.colorScheme.surfaceContainerHigh,
        0.34f,
    )
    val artSeed = rememberArtworkColors(song?.thumbnailUrl).colors.firstOrNull()
    val containerColor = (artSeed?.let { lerp(containerBase, it, 0.12f) } ?: containerBase)
    val activePillColor = androidx.compose.ui.graphics.lerp(containerColor, Color.White, 0.16f)
    val borderColor = artSeed?.copy(alpha = 0.24f) ?: MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.34f)
    // M3E navbar: darker opaque bg, subtle 0.75dp outline, lighter selection pill for contrast.
    val barBg = Modifier
        .clip(pillShape)
        .background(containerColor)
        .border(0.75.dp, borderColor, pillShape)
    val crispSpring = spring<androidx.compose.ui.unit.IntSize>(dampingRatio = 0.96f, stiffness = 460f)
    // Tabs order: main pill [Home (0), Library (1), You (2)], separate circular Search (3).
    val mainIndices = remember(tabs.size) {
        listOf(0, 1, 2).filter { it in tabs.indices }
    }
    val searchIndex = if (tabs.size >= 4) 3 else -1

    var manualWake by remember { mutableStateOf(false) }
    LaunchedEffect(scrollConnection.isInline) {
        if (!scrollConnection.isInline) manualWake = false
    }
    val minimized = song != null && scrollConnection.isInline && !manualWake
    val collapse by animateFloatAsState(
        targetValue = if (minimized) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.88f, stiffness = 380f),
        label = "m3eNavCollapse",
    )

    BoxWithConstraints(
        modifier = modifier
            .windowInsetsPadding(floatingBarInsets)
            .padding(horizontal = 14.dp)
            .padding(bottom = 8.dp)
            .fillMaxWidth(),
    ) {
        val totalW = maxWidth
        val gap = 8.dp
        val sideBtnSize = 56.dp
        val barH = 60.dp
        val expandedMiniH = if (song != null) 52.dp else 0.dp
        val topSlotH = (expandedMiniH + (if (song != null) 8.dp else 0.dp)) * (1f - collapse)
        val totalH = barH + topSlotH

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(totalH),
        ) {
            // 1. Expanded M3E row (shrinks/fades as collapse -> 1f)
            if (collapse < 0.99f) {
                Row(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .graphicsLayer {
                            alpha = (1f - collapse * 1.45f).coerceIn(0f, 1f)
                            scaleX = 1f - 0.12f * collapse
                            scaleY = 1f - 0.06f * collapse
                        }
                        .animateContentSize(crispSpring),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        modifier = Modifier
                            .height(barH)
                            .then(barBg)
                            .padding(horizontal = 6.dp, vertical = 6.dp)
                            .animateContentSize(crispSpring),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        mainIndices.forEach { globalIdx ->
                            val tab = tabs.getOrNull(globalIdx) ?: return@forEach
                            val selected = globalIdx == selectedIndex
                            val activeBg = activePillColor
                            val activeFg = Color.White
                            val idleFg = MaterialTheme.colorScheme.onSurfaceVariant

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center,
                                modifier = Modifier
                                    .height(48.dp)
                                    .clip(pillShape)
                                    .background(if (selected) activeBg else Color.Transparent)
                                    .clickable(
                                        interactionSource = remember { MutableInteractionSource() },
                                        indication = null,
                                        onClick = {
                                            if (!selected) haptics.play(Haptic.Select)
                                            onTabSelected(globalIdx)
                                        },
                                    )
                                    .animateContentSize(crispSpring)
                                    .padding(horizontal = if (selected) 20.dp else 15.dp),
                            ) {
                                if (tab.avatarUrl != null) {
                                    AsyncImage(
                                        model = tab.avatarUrl,
                                        contentDescription = tab.label,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .size(22.dp)
                                            .clip(CircleShape),
                                    )
                                } else {
                                    Icon(
                                        imageVector = tab.icon,
                                        contentDescription = tab.label,
                                        tint = if (selected) activeFg else idleFg,
                                        modifier = Modifier.size(22.dp),
                                    )
                                }
                                AnimatedVisibility(visible = selected) {
                                    Row {
                                        Spacer(Modifier.width(7.dp))
                                        Text(
                                            text = tab.label,
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.Bold,
                                            color = activeFg,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                            }
                        }
                    }

                    if (searchIndex in tabs.indices) {
                        val searchTab = tabs[searchIndex]
                        val searchSelected = selectedIndex == searchIndex
                        val searchBg = if (searchSelected) activePillColor else Color.Transparent
                        val searchFg = if (searchSelected) Color.White else MaterialTheme.colorScheme.onSurface
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(barH)
                                .then(barBg)
                                .background(searchBg, pillShape)
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null,
                                    onClick = {
                                        if (!searchSelected) haptics.play(Haptic.Select)
                                        onTabSelected(searchIndex)
                                    },
                                ),
                        ) {
                            Icon(
                                imageVector = searchTab.icon,
                                contentDescription = searchTab.label,
                                tint = searchFg,
                                modifier = Modifier.size(24.dp),
                            )
                        }
                    }
                }
            }

            // 2. Minimized circular Home (left) and Search (right) icons emerging as collapse -> 1f
            if (collapse > 0.01f) {
                val sideAlpha = ((collapse - 0.15f) / 0.85f).coerceIn(0f, 1f)
                val homeTab = tabs.getOrNull(0)
                if (homeTab != null) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .size(sideBtnSize)
                            .graphicsLayer {
                                alpha = sideAlpha
                                translationX = (-14.dp.toPx()) * (1f - collapse)
                                scaleX = 0.86f + 0.14f * collapse
                                scaleY = 0.86f + 0.14f * collapse
                            }
                            .then(barBg)
                            .combinedClickable(
                                onClick = {
                                    if (selectedIndex != 0) haptics.play(Haptic.Select)
                                    onTabSelected(0)
                                },
                                onLongClick = {
                                    haptics.play(Haptic.Select)
                                    manualWake = true
                                },
                            ),
                    ) {
                        Icon(
                            imageVector = homeTab.icon,
                            contentDescription = homeTab.label,
                            tint = if (selectedIndex == 0) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                }
                if (searchIndex in tabs.indices) {
                    val searchTab = tabs[searchIndex]
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .size(sideBtnSize)
                            .graphicsLayer {
                                alpha = sideAlpha
                                translationX = (14.dp.toPx()) * (1f - collapse)
                                scaleX = 0.86f + 0.14f * collapse
                                scaleY = 0.86f + 0.14f * collapse
                            }
                            .then(barBg)
                            .combinedClickable(
                                onClick = {
                                    if (selectedIndex != searchIndex) haptics.play(Haptic.Select)
                                    onTabSelected(searchIndex)
                                },
                                onLongClick = {
                                    haptics.play(Haptic.Select)
                                    manualWake = true
                                },
                            ),
                    ) {
                        Icon(
                            imageVector = searchTab.icon,
                            contentDescription = searchTab.label,
                            tint = if (selectedIndex == searchIndex) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                }
            }

            // 3. Playerbar smoothly drops into the middle between Home and Search!
            if (song != null) {
                val targetMiniW = (totalW - sideBtnSize * 2 - gap * 2).coerceAtLeast(100.dp)
                val currentMiniW = androidx.compose.ui.unit.lerp(totalW, targetMiniW, collapse)
                val currentMiniH = androidx.compose.ui.unit.lerp(expandedMiniH, sideBtnSize, collapse)
                GlassNowPlaying(
                    song = song,
                    isInline = minimized,
                    isPlaying = isPlaying,
                    isLoading = isLoading,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                    onPlayPause = onPlayPause,
                    onNext = onNext,
                    onPrevious = onPrevious,
                    onExpand = onExpand,
                    controlsLocked = controlsLocked,
                    onBlockedControl = onBlockedControl,
                    dock = dock,
                    pull = pull,
                    modifier = Modifier
                        .align(if (collapse > 0.5f) Alignment.BottomCenter else Alignment.TopCenter)
                        .width(currentMiniW)
                        .height(currentMiniH)
                        .graphicsLayer {
                            if (collapse <= 0.5f) {
                                translationY = (totalH - currentMiniH).toPx() * collapse
                            }
                        }
                        .then(barBg),
                )
            }
        }
    }
}

@OptIn(ExperimentalHazeMaterialsApi::class, androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun NocturneUiNavBar(
    tabs: List<BottomTab>,
    selectedIndex: Int,
    onTabSelected: (Int) -> Unit,
    scrollConnection: FloatingTabBarScrollConnection,
    song: Song?,
    isPlaying: Boolean,
    isLoading: Boolean,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    onExpand: () -> Unit,
    controlsLocked: Boolean,
    onBlockedControl: () -> Unit,
    dock: PlayerDock?,
    pull: MiniPlayerPull?,
    hazeState: HazeState?,
    reduceDynamicBlur: Boolean,
    modifier: Modifier = Modifier,
) {
    val haptics = rememberHaptics()
    val nocturneArcUi by AppSettings.nocturneArcUi.collectAsStateWithLifecycle()
    val radius = com.nocturne.music.ui.theme.LocalCornerRadiusDp.current.dp
    val panelShape = RoundedCornerShape(radius)
    val arcBottomShape = remember { NocturneArcBottomShape(curveHeight = 22.dp, curveWidth = 54.dp) }
    val subtleArcBorder = Color.White.copy(alpha = 0.14f)
    val glassBg = androidx.compose.ui.graphics.lerp(
        Color(0xFF070707),
        MaterialTheme.colorScheme.surface,
        0.44f,
    ).copy(alpha = 0.90f)
    val borderColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.88f)
    val activeBarShape = if (nocturneArcUi) arcBottomShape else panelShape
    val panelModifier = Modifier
        .clip(activeBarShape)
        .then(
            if (hazeState != null && !reduceDynamicBlur) {
                Modifier.optimizedHazeEffect(state = hazeState, style = HazeMaterials.regular(glassBg))
            } else {
                Modifier.background(glassBg)
            },
        )
        .then(
            if (nocturneArcUi) {
                Modifier.drawBehind {
                    val r = 22.dp.toPx().coerceAtMost(size.height * 0.45f)
                    val cw = 54.dp.toPx().coerceAtMost(size.width * 0.35f)
                    val path = androidx.compose.ui.graphics.Path().apply {
                        moveTo(0f, 0f)
                        quadraticTo(0f, r, cw, r)
                        lineTo(size.width - cw, r)
                        quadraticTo(size.width, r, size.width, 0f)
                    }
                    drawPath(
                        path = path,
                        color = subtleArcBorder,
                        style = androidx.compose.ui.graphics.drawscope.Stroke(width = 0.75.dp.toPx()),
                    )
                }
            } else {
                Modifier.border(1.5.dp, borderColor, panelShape)
            },
        )
    val miniPillModifier = if (nocturneArcUi) {
        Modifier
            .clip(CircleShape)
            .then(
                if (hazeState != null && !reduceDynamicBlur) {
                    Modifier.optimizedHazeEffect(state = hazeState, style = HazeMaterials.regular(glassBg.copy(alpha = 0.78f)))
                } else {
                    Modifier.background(glassBg.copy(alpha = 0.82f))
                },
            )
            .border(0.75.dp, subtleArcBorder, CircleShape)
    } else {
        panelModifier
    }
    val orderedIndices = remember(tabs.size) {
        if (tabs.size >= 4) listOf(0, 1, 3, 2) else tabs.indices.toList()
    }
    var manualWake by remember { mutableStateOf(false) }
    LaunchedEffect(scrollConnection.isInline) {
        if (!scrollConnection.isInline) manualWake = false
    }
    val minimized = !nocturneArcUi && song != null && scrollConnection.isInline && !manualWake
    // Continuous 0f (expanded) -> 1f (minimized) progress drives both the player flow-in and side shrink simultaneously.
    val collapse by animateFloatAsState(
        targetValue = if (minimized) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.90f, stiffness = 360f),
        label = "nocturneNavCollapse",
    )
    val searchIdx = if (tabs.size >= 4) 3 else tabs.lastIndex

    BoxWithConstraints(
        modifier = modifier
            .windowInsetsPadding(floatingBarInsets)
            .padding(horizontal = if (nocturneArcUi) 0.dp else 10.dp)
            .padding(bottom = if (nocturneArcUi) 0.dp else 6.dp)
            .fillMaxWidth(),
    ) {
        val totalW = maxWidth
        val gap = 6.dp
        val sideBtnW = 52.dp
        val barH = if (nocturneArcUi) 84.dp else 54.dp
        val expandedMiniH = if (song != null) 48.dp else 0.dp
        val topSlotH = (expandedMiniH + (if (song != null) 6.dp else 0.dp)) * (1f - collapse)
        val totalH = barH + topSlotH

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(totalH),
        ) {
            // 1. Expanded nav bar row with continuous sliding thumb picker
            if (collapse < 0.99f) {
                var dragSlotFrac by remember { mutableStateOf<Float?>(null) }
                val activeSlot = orderedIndices.indexOf(selectedIndex).coerceAtLeast(0)
                val targetSlotFrac = dragSlotFrac ?: activeSlot.toFloat()
                val smoothSlotFrac by animateFloatAsState(
                    targetValue = targetSlotFrac,
                    animationSpec = if (dragSlotFrac != null) {
                        androidx.compose.animation.core.snap()
                    } else {
                        // Crisp Liquid-Glass-like snap spring into the closest icon on release.
                        spring(dampingRatio = 0.72f, stiffness = 420f)
                    },
                    label = "nocturneSliderSlot",
                )
                val slotCount = orderedIndices.size.coerceAtLeast(1)

                BoxWithConstraints(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .height(barH)
                        .graphicsLayer {
                            alpha = (1f - collapse * 1.4f).coerceIn(0f, 1f)
                            scaleX = 1f - 0.08f * collapse
                            scaleY = 1f - 0.04f * collapse
                        }
                        .then(panelModifier)
                        .pointerInput(orderedIndices, selectedIndex) {
                            detectHorizontalDragGestures(
                                onDragStart = { offset ->
                                    val w = size.width.coerceAtLeast(1).toFloat()
                                    val raw = (offset.x / w) * slotCount - 0.5f
                                    dragSlotFrac = raw.coerceIn(0f, (slotCount - 1).toFloat())
                                    haptics.play(Haptic.Select)
                                },
                                onDragEnd = {
                                    dragSlotFrac?.let { frac ->
                                        val slot = frac.roundToInt().coerceIn(0, orderedIndices.lastIndex)
                                        val target = orderedIndices[slot]
                                        if (target != selectedIndex) {
                                            haptics.play(Haptic.Select)
                                            onTabSelected(target)
                                        }
                                    }
                                    dragSlotFrac = null
                                },
                                onDragCancel = { dragSlotFrac = null },
                            ) { change, _ ->
                                change.consume()
                                val w = size.width.coerceAtLeast(1).toFloat()
                                val raw = (change.position.x / w) * slotCount - 0.5f
                                // Liquid Glass feel: glide pill freely under finger, switch tab only on release.
                                dragSlotFrac = raw.coerceIn(0f, (slotCount - 1).toFloat())
                            }
                        }
                        .then(
                            if (nocturneArcUi) {
                                Modifier.padding(start = 24.dp, end = 24.dp, top = 16.dp, bottom = 8.dp)
                            } else {
                                Modifier.padding(horizontal = 4.dp, vertical = 4.dp)
                            },
                        ),
                ) {
                    val slotW = maxWidth / slotCount
                    val isDragging = dragSlotFrac != null
                    val thumbScale by animateFloatAsState(
                        targetValue = if (isDragging) 1.07f else 1f,
                        animationSpec = spring(dampingRatio = 0.72f, stiffness = 420f),
                        label = "nocturneThumbScale",
                    )
                    val thumbColor = MaterialTheme.colorScheme.primary.copy(
                        alpha = if (isDragging) 0.28f else 0.16f,
                    )
                    val thumbShape = RoundedCornerShape((radius - 4.dp).coerceAtLeast(0.dp))
                    if (nocturneArcUi) {
                        // Subtle sliding pill indicator positioned directly beneath the active icon.
                        Box(
                            contentAlignment = Alignment.BottomCenter,
                            modifier = Modifier
                                .graphicsLayer {
                                    translationX = smoothSlotFrac * slotW.toPx()
                                    scaleX = thumbScale
                                }
                                .width(slotW)
                                .fillMaxHeight()
                                .padding(bottom = 2.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .width(slotW * 0.28f)
                                    .height(3.5.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.primary.copy(alpha = if (isDragging) 1f else 0.88f)),
                            )
                        }
                    } else {
                        // Sliding highlight pill follows the finger freely while dragging and snaps into the closest icon on release.
                        Box(
                            modifier = Modifier
                                .graphicsLayer {
                                    translationX = smoothSlotFrac * slotW.toPx()
                                    scaleX = thumbScale
                                    scaleY = thumbScale
                                }
                                .width(slotW)
                                .fillMaxHeight()
                                .clip(thumbShape)
                                .background(thumbColor)
                                .border(
                                    width = 0.75.dp,
                                    color = MaterialTheme.colorScheme.primary.copy(alpha = if (isDragging) 0.72f else 0.36f),
                                    shape = thumbShape,
                                ),
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxSize(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        orderedIndices.forEachIndexed { slotIdx, globalIdx ->
                            val tab = tabs.getOrNull(globalIdx) ?: return@forEachIndexed
                            val distance = kotlin.math.abs(smoothSlotFrac - slotIdx)
                            val focus = (1f - distance).coerceIn(0f, 1f)
                            val selected = globalIdx == selectedIndex
                            val fg = androidx.compose.ui.graphics.lerp(
                                MaterialTheme.colorScheme.onSurfaceVariant,
                                MaterialTheme.colorScheme.primary,
                                focus,
                            )
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center,
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                                    .clickable(
                                        interactionSource = remember { MutableInteractionSource() },
                                        indication = null,
                                        onClick = {
                                            if (!selected) haptics.play(Haptic.Select)
                                            onTabSelected(globalIdx)
                                        },
                                    ),
                            ) {
                                if (tab.avatarUrl != null) {
                                    AsyncImage(
                                        model = tab.avatarUrl,
                                        contentDescription = tab.label,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .size(20.dp)
                                            .clip(CircleShape),
                                    )
                                } else {
                                    Icon(
                                        imageVector = tab.icon,
                                        contentDescription = tab.label,
                                        tint = fg,
                                        modifier = Modifier.size((19f + 2f * focus).dp),
                                    )
                                }
                                Text(
                                    text = tab.label,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = if (focus > 0.5f) FontWeight.Bold else FontWeight.Medium,
                                    color = fg,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }

            // 2. Minimized left (Home) and right (Search) buttons smoothly emerge from sides
            if (collapse > 0.01f) {
                val sideAlpha = ((collapse - 0.15f) / 0.85f).coerceIn(0f, 1f)
                val homeTab = tabs.getOrNull(0)
                if (homeTab != null) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .size(width = sideBtnW, height = barH)
                            .graphicsLayer {
                                alpha = sideAlpha
                                translationX = (-14.dp.toPx()) * (1f - collapse)
                                scaleX = 0.86f + 0.14f * collapse
                                scaleY = 0.86f + 0.14f * collapse
                            }
                            .then(panelModifier)
                            .combinedClickable(
                                onClick = {
                                    if (selectedIndex != 0) haptics.play(Haptic.Select)
                                    onTabSelected(0)
                                },
                                onLongClick = {
                                    haptics.play(Haptic.Select)
                                    manualWake = true
                                },
                            ),
                    ) {
                        Icon(
                            imageVector = homeTab.icon,
                            contentDescription = homeTab.label,
                            tint = if (selectedIndex == 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(21.dp),
                        )
                    }
                }
                val searchTab = tabs.getOrNull(searchIdx)
                if (searchTab != null) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .size(width = sideBtnW, height = barH)
                            .graphicsLayer {
                                alpha = sideAlpha
                                translationX = (14.dp.toPx()) * (1f - collapse)
                                scaleX = 0.86f + 0.14f * collapse
                                scaleY = 0.86f + 0.14f * collapse
                            }
                            .then(panelModifier)
                            .combinedClickable(
                                onClick = {
                                    if (selectedIndex != searchIdx) haptics.play(Haptic.Select)
                                    onTabSelected(searchIdx)
                                },
                                onLongClick = {
                                    haptics.play(Haptic.Select)
                                    manualWake = true
                                },
                            ),
                    ) {
                        Icon(
                            imageVector = searchTab.icon,
                            contentDescription = searchTab.label,
                            tint = if (selectedIndex == searchIdx) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(21.dp),
                        )
                    }
                }
            }

            // 3. ONE continuous mini-player that seamlessly flows from full-width top row into the center slot!
            if (song != null) {
                val targetMiniW = (totalW - sideBtnW * 2 - gap * 2).coerceAtLeast(100.dp)
                val arcMiniW = (totalW - 28.dp).coerceAtLeast(100.dp)
                val miniW = if (nocturneArcUi) arcMiniW else totalW + (targetMiniW - totalW) * collapse
                val miniH = expandedMiniH + (barH - expandedMiniH) * collapse
                GlassNowPlaying(
                    song = song,
                    isInline = collapse > 0.55f,
                    isPlaying = isPlaying,
                    isLoading = isLoading,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                    onPlayPause = onPlayPause,
                    onNext = onNext,
                    onPrevious = onPrevious,
                    onExpand = onExpand,
                    controlsLocked = controlsLocked,
                    onBlockedControl = onBlockedControl,
                    dock = dock,
                    pull = pull,
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .graphicsLayer {
                            translationY = if (nocturneArcUi) 18.dp.toPx() else topSlotH.toPx() * collapse
                        }
                        .size(width = miniW, height = miniH)
                        .then(miniPillModifier),
                )
            }
        }
    }
}

@Composable
private fun SquareExactGlassNavBar(
    tabs: List<BottomTab>,
    selectedIndex: Int,
    onTabSelected: (Int) -> Unit,
    scrollConnection: FloatingTabBarScrollConnection,
    song: Song?,
    isPlaying: Boolean,
    isLoading: Boolean,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    onExpand: () -> Unit,
    controlsLocked: Boolean,
    onBlockedControl: () -> Unit,
    dock: PlayerDock?,
    pull: MiniPlayerPull?,
    onCreateClick: () -> Unit,
    useLiquidGlass: Boolean = true,
    fallbackSurface: @Composable () -> Modifier = { Modifier },
    modifier: Modifier = Modifier,
) {
    val pageBackdrop = SquareAppBackdrop.current
    val lightPage = SquareLightTheme.current
    val barConfig = rememberSquareGlassConfig()
    val haptics = rememberHaptics()
    val currentOnTabSelected by rememberUpdatedState(onTabSelected)

    if (useLiquidGlass) {
        // Pre-warm Square's AGSL shader before the first drag.
        GlassWarmUp(pageBackdrop)
    }

    val barInk = if (useLiquidGlass) {
        if (lightPage) Color(0xFF1A1A1A) else Color.White
    } else {
        MaterialTheme.colorScheme.onSurface
    }
    val tabAccent = MaterialTheme.colorScheme.primary
    val glassFilm = Color.Transparent
    val puckWash = if (lightPage) {
        Color.Black.copy(alpha = (barConfig.puckOpacity.coerceIn(0f, 1f) * 0.13f).coerceAtMost(0.11f))
    } else {
        val slider = barConfig.puckOpacity.coerceIn(0f, 1f)
        val sink = (slider * 1.3f).coerceAtMost(0.5f)
        val lift = 0.07f * (slider * 2.5f).coerceAtMost(1f)
        val alpha = 1f - (1f - sink) * (1f - lift)
        val grey = if (alpha > 0f) lift / alpha else 0f
        Color(grey, grey, grey, alpha)
    }

    // Tabs order from MainActivity: 0=Home, 1=Library, 2=You, 3=Search.
    // Left pill: [Home (0), Library (1)]; Right pill: [Search (3), You (2)].
    val leftIndices = remember(tabs.size) {
        listOf(0, 1).filter { it in tabs.indices }
    }
    val rightIndices = remember(tabs.size) {
        if (tabs.size >= 4) listOf(3, 2)
        else tabs.indices.drop(2).toList()
    }

    val isMinimized = scrollConnection.isInline
    var expandedSection by remember { mutableStateOf<String?>(null) }
    var isMorphingWidth by remember { mutableStateOf(false) }
    LaunchedEffect(isMinimized) {
        if (!isMinimized) expandedSection = null
    }

    val barSurface = if (useLiquidGlass) {
        Modifier.squareLiquidGlass(
            config = barConfig,
            shape = ContinuousCapsule(),
            blurRadiusDp = barConfig.blurRadius,
            highlightAlpha = 0.3f,
            heldWhileMoving = { isMorphingWidth },
        )
    } else {
        fallbackSurface()
    }

    val leftLocalSelected = leftIndices.indexOf(selectedIndex)
    val rightLocalSelected = rightIndices.indexOf(selectedIndex)
    val leftHereState = rememberUpdatedState(leftLocalSelected.coerceAtLeast(0))
    val rightHereState = rememberUpdatedState(rightLocalSelected.coerceAtLeast(0))
    val leftSelectedProvider = remember { { leftHereState.value } }
    val rightSelectedProvider = remember { { rightHereState.value } }

    @Composable
    fun ThemedSectionPill(
        indices: List<Int>,
        localSelected: Int,
        selectedProvider: () -> Int,
        pillModifier: Modifier,
        onAfterSelect: () -> Unit,
    ) {
        if (useLiquidGlass) {
            LiquidBottomTabs(
                selectedTabIndex = selectedProvider,
                onTabSelected = { localIdx ->
                    val globalIdx = indices.getOrNull(localIdx) ?: return@LiquidBottomTabs
                    if (globalIdx != selectedIndex) haptics.play(Haptic.Select)
                    currentOnTabSelected(globalIdx)
                    onAfterSelect()
                },
                backdrop = pageBackdrop,
                tabsCount = indices.size,
                accentColor = tabAccent,
                containerColor = glassFilm,
                indicatorColor = puckWash,
                height = SQUARE_BAR_HEIGHT,
                lensDepth = 18.dp,
                indicatorVisible = localSelected >= 0,
                modifier = pillModifier,
                drawContainer = true,
                tintReplica = false,
            ) {
                val isReplica = LocalLiquidBottomTabsReplica.current
                indices.forEach { globalIdx ->
                    val tab = tabs[globalIdx]
                    val isSelected = globalIdx == selectedIndex
                    val tint = if (isReplica || isSelected) tabAccent else barInk
                    LiquidBottomTab(
                        onClick = {
                            if (!isSelected) haptics.play(Haptic.Select)
                            currentOnTabSelected(globalIdx)
                            onAfterSelect()
                        },
                    ) {
                        if (tab.avatarUrl != null) {
                            AsyncImage(
                                model = tab.avatarUrl,
                                contentDescription = tab.label,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(SQUARE_TAB_ICON_SIZE)
                                    .clip(CircleShape),
                            )
                        } else {
                            Icon(
                                imageVector = tab.icon,
                                contentDescription = tab.label,
                                tint = tint,
                                modifier = Modifier.size(SQUARE_TAB_ICON_SIZE),
                            )
                        }
                        Text(
                            text = tab.label,
                            fontSize = 9.sp,
                            lineHeight = 11.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            style = LocalTextStyle.current.copy(
                                platformStyle = PlatformTextStyle(includeFontPadding = false),
                                lineHeightStyle = LineHeightStyle(
                                    alignment = LineHeightStyle.Alignment.Center,
                                    trim = LineHeightStyle.Trim.Both,
                                ),
                            ),
                            fontWeight = FontWeight.Bold,
                            color = tint,
                        )
                    }
                }
            }
        } else {
            Row(
                modifier = pillModifier
                    .height(SQUARE_BAR_HEIGHT)
                    .then(barSurface)
                    .padding(horizontal = 6.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceEvenly,
            ) {
                indices.forEach { globalIdx ->
                    val tab = tabs[globalIdx]
                    val isSelected = globalIdx == selectedIndex
                    val tint = if (isSelected) tabAccent else barInk.copy(alpha = 0.8f)
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .clip(CircleShape)
                            .background(if (isSelected) tabAccent.copy(alpha = 0.14f) else Color.Transparent)
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = {
                                    if (!isSelected) haptics.play(Haptic.Select)
                                    currentOnTabSelected(globalIdx)
                                    onAfterSelect()
                                },
                            ),
                    ) {
                        if (tab.avatarUrl != null) {
                            AsyncImage(
                                model = tab.avatarUrl,
                                contentDescription = tab.label,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(SQUARE_TAB_ICON_SIZE)
                                    .clip(CircleShape),
                            )
                        } else {
                            Icon(
                                imageVector = tab.icon,
                                contentDescription = tab.label,
                                tint = tint,
                                modifier = Modifier.size(SQUARE_TAB_ICON_SIZE),
                            )
                        }
                        Text(
                            text = tab.label,
                            fontSize = 9.sp,
                            lineHeight = 11.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            fontWeight = FontWeight.Bold,
                            color = tint,
                        )
                    }
                }
            }
        }
    }

    CompositionLocalProvider(SquareGlassConfig provides barConfig) {
        Box(modifier = modifier.fillMaxWidth()) {
            // Tapping anywhere outside an expanded section while minimized collapses it back.
            if (isMinimized && expandedSection != null) {
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = { expandedSection = null },
                        ),
                )
            }
            Column(
                modifier = Modifier
                    .windowInsetsPadding(floatingBarInsets)
                    .padding(horizontal = 12.dp)
                    .padding(bottom = 4.dp)
                    .fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                AnimatedVisibility(
                    visible = song != null && !isMinimized,
                    enter = fadeIn(tween(200)) +
                        expandVertically(
                            animationSpec = spring(dampingRatio = 0.86f, stiffness = 380f),
                            expandFrom = Alignment.Bottom,
                        ) +
                        slideInVertically(
                            animationSpec = spring(dampingRatio = 0.86f, stiffness = 380f),
                            initialOffsetY = { it / 2 },
                        ),
                    exit = fadeOut(tween(150)) +
                        shrinkVertically(
                            animationSpec = spring(dampingRatio = 0.9f, stiffness = 420f),
                            shrinkTowards = Alignment.Bottom,
                        ) +
                        slideOutVertically(
                            animationSpec = spring(dampingRatio = 0.9f, stiffness = 420f),
                            targetOffsetY = { it / 2 },
                        ),
                ) {
                    if (song != null) {
                        GlassNowPlaying(
                            song = song,
                            isInline = false,
                            isPlaying = isPlaying,
                            isLoading = isLoading,
                            contentColor = barInk,
                            onPlayPause = onPlayPause,
                            onNext = onNext,
                            onPrevious = onPrevious,
                            onExpand = onExpand,
                            controlsLocked = controlsLocked,
                            onBlockedControl = onBlockedControl,
                            dock = dock,
                            pull = pull,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(46.dp)
                                .then(barSurface),
                        )
                    }
                }

                val unifiedNavBar by AppSettings.unifiedNavBar.collectAsStateWithLifecycle()
                val unifiedSplitProgress by animateFloatAsState(
                    targetValue = if (isMinimized) 1f else 0f,
                    animationSpec = spring(dampingRatio = 0.84f, stiffness = 360f),
                    label = "unifiedSplit",
                )
                BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                    val gap = if (unifiedNavBar) (8.dp * unifiedSplitProgress) else 8.dp
                    val circleW = SQUARE_BAR_HEIGHT
                    val totalW = maxWidth
                    val halfExpandedW = if (unifiedNavBar) {
                        ((totalW - gap) / 2f).coerceAtLeast(circleW)
                    } else {
                        ((totalW - circleW - gap * 2) / 2f).coerceAtLeast(circleW)
                    }
                    val wideMinimizedW = (totalW - circleW * 2 - gap * 2).coerceAtLeast(circleW)

                    val leftExpanded = !isMinimized || expandedSection == "left"
                    val rightExpanded = !isMinimized || expandedSection == "right"
                    val showInlinePlayer = isMinimized && song != null
                    val sectionExpandedW = ((totalW - circleW - gap * 2) * 0.56f).coerceAtLeast(circleW * 2)
                    val sharedCenterW = (totalW - sectionExpandedW - circleW - gap * 2).coerceAtLeast(circleW)

                    val targetLeftW = when {
                        !isMinimized -> halfExpandedW
                        expandedSection == "left" -> if (song != null) sectionExpandedW else wideMinimizedW
                        else -> circleW
                    }
                    val targetRightW = when {
                        !isMinimized -> halfExpandedW
                        expandedSection == "right" -> if (song != null) sectionExpandedW else wideMinimizedW
                        else -> circleW
                    }
                    val targetCenterW = when {
                        unifiedNavBar && !isMinimized -> 0.dp
                        !isMinimized -> circleW
                        expandedSection != null && song != null -> sharedCenterW
                        showInlinePlayer -> wideMinimizedW
                        unifiedNavBar -> 0.dp
                        else -> circleW
                    }

                    val widthSpring = spring<androidx.compose.ui.unit.Dp>(
                        dampingRatio = 0.84f,
                        stiffness = 360f,
                    )
                    val animLeftW by animateDpAsState(targetLeftW, widthSpring, label = "navLeftW")
                    val animCenterW by animateDpAsState(targetCenterW, widthSpring, label = "navCenterW")
                    val animRightW by animateDpAsState(targetRightW, widthSpring, label = "navRightW")
                    isMorphingWidth = animLeftW != targetLeftW || animCenterW != targetCenterW || animRightW != targetRightW

                    // Smooth downward slide + fade for the (+) button when minimizing into the inline player.
                    val plusHideProgress by animateFloatAsState(
                        targetValue = if (showInlinePlayer || unifiedNavBar) 1f else 0f,
                        animationSpec = spring(dampingRatio = 0.86f, stiffness = 380f),
                        label = "plusSlideDown",
                    )

                    if (unifiedNavBar && unifiedSplitProgress < 0.04f) {
                        val allIndices = remember(tabs.size) { tabs.indices.toList() }
                        val allLocalSelected = allIndices.indexOf(selectedIndex)
                        val allHereState = rememberUpdatedState(allLocalSelected.coerceAtLeast(0))
                        val allSelectedProvider = remember { { allHereState.value } }
                        ThemedSectionPill(
                            indices = allIndices,
                            localSelected = allLocalSelected,
                            selectedProvider = allSelectedProvider,
                            pillModifier = Modifier
                                .fillMaxWidth()
                                .height(SQUARE_BAR_HEIGHT),
                            onAfterSelect = {},
                        )
                    } else Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = if (unifiedNavBar && !showInlinePlayer) {
                            Arrangement.SpaceBetween
                        } else {
                            Arrangement.spacedBy(gap)
                        },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        // Left section: smoothly shrinks from [Home | Library] to circular [Home] pill.
                        if (leftIndices.isNotEmpty()) {
                            Box(
                                modifier = Modifier
                                    .width(animLeftW)
                                    .height(SQUARE_BAR_HEIGHT),
                                contentAlignment = Alignment.Center,
                            ) {
                                if (leftExpanded && animLeftW > circleW + 18.dp) {
                                    ThemedSectionPill(
                                        indices = leftIndices,
                                        localSelected = leftLocalSelected,
                                        selectedProvider = leftSelectedProvider,
                                        pillModifier = Modifier.fillMaxWidth(),
                                        onAfterSelect = { if (isMinimized) expandedSection = null },
                                    )
                                } else {
                                    val homeTab = tabs[leftIndices.first()]
                                    val isHomeGroupActive = leftLocalSelected >= 0
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .then(barSurface)
                                            .clip(CircleShape)
                                            .clickable(
                                                interactionSource = remember { MutableInteractionSource() },
                                                indication = null,
                                                onClick = {
                                                    haptics.play(Haptic.Select)
                                                    if (isMinimized) expandedSection = "left"
                                                    else currentOnTabSelected(leftIndices.first())
                                                },
                                            ),
                                    ) {
                                        Icon(
                                            imageVector = homeTab.icon,
                                            contentDescription = homeTab.label,
                                            tint = if (isHomeGroupActive) tabAccent else barInk,
                                            modifier = Modifier.size(SQUARE_TAB_ICON_SIZE),
                                        )
                                    }
                                }
                            }
                        }

                        // Center slot: (+) slides downward out while inline mini player glides in.
                        Box(
                            modifier = Modifier
                                .width(animCenterW)
                                .height(SQUARE_BAR_HEIGHT),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (song != null && plusHideProgress > 0.02f) {
                                GlassNowPlaying(
                                    song = song,
                                    isInline = true,
                                    isPlaying = isPlaying,
                                    isLoading = isLoading,
                                    contentColor = barInk,
                                    onPlayPause = onPlayPause,
                                    onNext = onNext,
                                    onPrevious = onPrevious,
                                    onExpand = onExpand,
                                    controlsLocked = controlsLocked,
                                    onBlockedControl = onBlockedControl,
                                    dock = dock,
                                    pull = pull,
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .graphicsLayer {
                                            alpha = plusHideProgress
                                            translationY = (1f - plusHideProgress) * -18.dp.toPx()
                                        }
                                        .then(barSurface),
                                )
                            }

                            if (plusHideProgress < 0.98f) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .size(SQUARE_BAR_HEIGHT)
                                        .graphicsLayer {
                                            alpha = (1f - plusHideProgress).coerceIn(0f, 1f)
                                            translationY = plusHideProgress * 28.dp.toPx()
                                            val s = 1f - 0.14f * plusHideProgress
                                            scaleX = s
                                            scaleY = s
                                        }
                                        .then(barSurface)
                                        .clip(CircleShape)
                                        .clickable(
                                            interactionSource = remember { MutableInteractionSource() },
                                            indication = null,
                                            onClick = {
                                                haptics.play(Haptic.Select)
                                                if (isMinimized && expandedSection != null) {
                                                    expandedSection = null
                                                } else {
                                                    onCreateClick()
                                                }
                                            },
                                        ),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Add,
                                        contentDescription = if (isMinimized && expandedSection != null) "Close" else "Create",
                                        tint = barInk,
                                        modifier = Modifier.size(24.dp),
                                    )
                                }
                            }
                        }

                        // Right section: smoothly shrinks from [Search | You] to circular [You] pill.
                        if (rightIndices.isNotEmpty()) {
                            Box(
                                modifier = Modifier
                                    .width(animRightW)
                                    .height(SQUARE_BAR_HEIGHT),
                                contentAlignment = Alignment.Center,
                            ) {
                                if (rightExpanded && animRightW > circleW + 18.dp) {
                                    ThemedSectionPill(
                                        indices = rightIndices,
                                        localSelected = rightLocalSelected,
                                        selectedProvider = rightSelectedProvider,
                                        pillModifier = Modifier.fillMaxWidth(),
                                        onAfterSelect = { if (isMinimized) expandedSection = null },
                                    )
                                } else {
                                    val youTab = tabs[rightIndices.last()]
                                    val isRightGroupActive = rightLocalSelected >= 0
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .then(barSurface)
                                            .clip(CircleShape)
                                            .clickable(
                                                interactionSource = remember { MutableInteractionSource() },
                                                indication = null,
                                                onClick = {
                                                    haptics.play(Haptic.Select)
                                                    if (isMinimized) expandedSection = "right"
                                                    else currentOnTabSelected(rightIndices.last())
                                                },
                                            ),
                                    ) {
                                        if (youTab.avatarUrl != null) {
                                            AsyncImage(
                                                model = youTab.avatarUrl,
                                                contentDescription = youTab.label,
                                                contentScale = ContentScale.Crop,
                                                modifier = Modifier
                                                    .size(SQUARE_TAB_ICON_SIZE)
                                                    .clip(CircleShape),
                                            )
                                        } else {
                                            Icon(
                                                imageVector = youTab.icon,
                                                contentDescription = youTab.label,
                                                tint = if (isRightGroupActive) tabAccent else barInk,
                                                modifier = Modifier.size(SQUARE_TAB_ICON_SIZE),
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
    }
}
