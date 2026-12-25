package com.nocturne.music.ui.screens

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Casino
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.nocturne.music.data.model.CARD_ART_PX
import com.nocturne.music.data.model.HomeShelf
import com.nocturne.music.data.model.ROW_ART_PX
import com.nocturne.music.data.model.ShelfItem
import com.nocturne.music.data.model.ShelfLayout
import com.nocturne.music.data.model.Song
import com.nocturne.music.data.model.TopPickMood
import com.nocturne.music.data.model.UiState
import com.nocturne.music.data.model.artworkAt
import com.nocturne.music.sharedui.resources.Res
import com.nocturne.music.sharedui.resources.retry
import com.nocturne.music.ui.components.MessageState
import com.nocturne.music.ui.components.PAGE_GUTTER
import com.nocturne.music.ui.components.PullToRefresh
import com.nocturne.music.ui.components.SearchPlayingBars
import com.nocturne.music.ui.components.ShelfRow
import com.nocturne.music.ui.components.SignInBanner
import com.nocturne.music.ui.components.contextClick
import com.nocturne.music.ui.components.feedMoreSkeleton
import com.nocturne.music.ui.components.feedSkeleton
import com.nocturne.music.ui.components.longPressMenuClickable
import com.nocturne.music.ui.components.thumbnailBorder
import com.nocturne.music.ui.components.trackColumnWidth
import org.jetbrains.compose.resources.stringResource
import java.util.Calendar

private data class MoodChipEntry(
    val label: String,
    val mood: TopPickMood?,
)

private val NocturneMoodChips = listOf(
    MoodChipEntry("All", null),
    MoodChipEntry("Relax", TopPickMood.RELAX),
    MoodChipEntry("Energize", TopPickMood.ENERGY),
    MoodChipEntry("Workout", TopPickMood.FITNESS),
    MoodChipEntry("Focus", TopPickMood.FOCUS),
    MoodChipEntry("Feel good", TopPickMood.FEEL_GOOD),
    MoodChipEntry("Party", TopPickMood.PARTY),
    MoodChipEntry("Commute", TopPickMood.COMMUTING),
    MoodChipEntry("Sad", TopPickMood.FEELING_BLUE),
    MoodChipEntry("Sleep", TopPickMood.SLEEP),
)

/**
 * Nocturne Music styled Home screen adapted from LiMusic Android:
 * - Ambient blurred currently-playing header backdrop fading smoothly into the page
 * - Time-of-day greeting with user avatar + chevron opening account settings
 * - Horizontal mood chip strip
 * - 2-column compact Quick Shortcuts grid
 * - Centered hero carousel ("Quick Picks") with rounded 28.dp art cards & gradient overlay
 * - Clean horizontal shelves & 4-row track lists below
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun NocturneMusicHomeScreen(
    state: UiState<List<HomeShelf>>,
    listState: LazyListState,
    onItemClick: (ShelfItem, String) -> Unit,
    onRetry: () -> Unit,
    refreshing: Boolean,
    onRefresh: () -> Unit,
    pullState: PullToRefreshState,
    contentPadding: PaddingValues,
    listenerName: String? = null,
    avatarUrl: String? = null,
    onOpenAccountSettings: (() -> Unit)? = null,
    signedIn: Boolean = true,
    onSignIn: (() -> Unit)? = null,
    onItemLongPress: ((ShelfItem) -> Unit)? = null,
    onLoadMore: (() -> Unit)? = null,
    loadingMore: Boolean = false,
    currentSong: Song? = null,
    isPlaying: Boolean = false,
    onMoodClick: ((TopPickMood, String) -> Unit)? = null,
    onRandomRadio: (() -> Unit)? = null,
    musicSource: String = "ytm",
    spotifyConnected: Boolean = false,
    onSelectMusicSource: ((String) -> Unit)? = null,
    m3eWaveHeader: (@Composable () -> Unit)? = null,
    showGreeting: Boolean = true,
    greetingLogo: (@Composable () -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val pageBackground = MaterialTheme.colorScheme.background
    val greeting = remember {
        val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        when {
            hour < 5 -> "Good night"
            hour < 12 -> "Good morning"
            hour < 18 -> "Good afternoon"
            else -> "Good evening"
        }
    }
    val firstName = remember(listenerName) {
        listenerName?.trim()?.substringBefore(' ')?.takeIf { it.isNotBlank() }
    }
    var selectedChip by remember { mutableStateOf("All") }
    val activeEntry = remember(selectedChip) {
        NocturneMoodChips.firstOrNull { it.label == selectedChip }
    }
    val allShelves = (state as? UiState.Success)?.data
    val shelves = remember(allShelves, selectedChip) {
        if (allShelves == null) {
            emptyList()
        } else if (selectedChip == "All" || activeEntry?.mood == null) {
            allShelves
        } else {
            val needle = selectedChip.lowercase()
            val filtered = allShelves.mapNotNull { shelf ->
                val titleMatches = shelf.title.lowercase().contains(needle)
                val matchingItems = if (titleMatches) {
                    shelf.items
                } else {
                    shelf.items.filter { item ->
                        item.title.lowercase().contains(needle) ||
                            item.subtitle.lowercase().contains(needle)
                    }
                }
                if (matchingItems.isNotEmpty()) shelf.copy(items = matchingItems) else null
            }
            filtered.ifEmpty { allShelves }
        }
    }
    val quickPicksIdx = remember(shelves) {
        val historyKeywords = listOf("quick", "listen again", "forgotten", "for you", "mixed", "favorite", "recommended")
        shelves.indexOfFirst { shelf ->
            historyKeywords.any { kw -> shelf.title.contains(kw, ignoreCase = true) }
        }.takeIf { it >= 0 }
            ?: shelves.indexOfFirst { it.layout == ShelfLayout.LIST }.takeIf { it >= 0 }
            ?: 0
    }
    val speedDialEntries = remember(shelves) {
        val seen = HashSet<String>()
        buildList {
            for (shelf in shelves) {
                for (item in shelf.items) {
                    val key = item.videoId ?: item.browseId ?: item.title
                    if (seen.add(key)) {
                        add(item to shelf.title)
                        if (size >= 27) return@buildList
                    }
                }
            }
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        // Anchored behind the LazyColumn so overscroll bounce at the top never
        // detaches or cuts off the header wash.
        if (currentSong == null) {
            NocturneHomeBackdrop(
                coverUrl = null,
                pageBackground = Color.Transparent,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(340.dp)
                    .align(Alignment.TopCenter),
            )
        }
        PullToRefresh(
            refreshing = refreshing,
            onRefresh = onRefresh,
            state = pullState,
            modifier = Modifier.fillMaxSize(),
        ) {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    top = 0.dp,
                    bottom = contentPadding.calculateBottomPadding(),
                ),
            ) {
                // ── Mood Chips (+ optional scrolling M3E wave header) ─────────
                item(key = "nocturne-home-header", contentType = "mood-chips") {
                    Box(modifier = Modifier.fillMaxWidth()) {
                        m3eWaveHeader?.invoke()
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(
                                    top = when {
                                        m3eWaveHeader != null -> 96.dp
                                        showGreeting -> (contentPadding.calculateTopPadding() - 42.dp).coerceAtLeast(16.dp)
                                        else -> contentPadding.calculateTopPadding()
                                    },
                                ),
                        ) {
                        if (showGreeting) {
                            // Larger home-only greeting with logo on the left, pulled up next to the compact top-bar pill.
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier
                                    .padding(horizontal = PAGE_GUTTER)
                                    .padding(bottom = 6.dp),
                            ) {
                                greetingLogo?.invoke()
                                Text(
                                    text = if (firstName != null) "$greeting, $firstName" else greeting,
                                    style = MaterialTheme.typography.headlineMedium.copy(
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 31.sp,
                                        lineHeight = 36.sp,
                                    ),
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        // Horizontal Mood Chips
                        if (onMoodClick != null) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState())
                                    .padding(horizontal = PAGE_GUTTER, vertical = 8.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                NocturneMoodChips.forEach { entry ->
                                    val selected = selectedChip == entry.label
                                    Surface(
                                        shape = MaterialTheme.shapes.small,
                                        color = if (selected) {
                                            MaterialTheme.colorScheme.primary
                                        } else {
                                            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.72f)
                                        },
                                        modifier = Modifier
                                            .clip(MaterialTheme.shapes.small)
                                            .border(
                                                width = 0.75.dp,
                                                color = if (selected) Color.Transparent else MaterialTheme.colorScheme.outline.copy(alpha = 0.35f),
                                                shape = MaterialTheme.shapes.small,
                                            )
                                            .clickable {
                                                selectedChip = entry.label
                                                if (entry.mood == null) {
                                                    onRefresh()
                                                }
                                            },
                                    ) {
                                        Text(
                                            text = entry.label,
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                            color = if (selected) {
                                                MaterialTheme.colorScheme.onPrimary
                                            } else {
                                                MaterialTheme.colorScheme.onSurface
                                            },
                                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                                        )
                                    }
                                }
                            }
                        }
                        Spacer(Modifier.height(6.dp))
                    }
                    }
                }

            if (!signedIn && onSignIn != null) {
                item(key = "nocturne-signin", contentType = "signin") {
                    SignInBanner(
                        onSignIn = onSignIn,
                        modifier = Modifier.padding(bottom = 12.dp),
                        motion = !listState.isScrollInProgress,
                    )
                }
            }

            when (state) {
                is UiState.Loading -> feedSkeleton()
                is UiState.Error -> item {
                    MessageState(
                        state.message,
                        actionLabel = stringResource(Res.string.retry),
                        onAction = onRetry,
                    )
                }
                is UiState.Success -> {
                    if (selectedChip != "All" && activeEntry?.mood != null && onMoodClick != null) {
                        item(key = "nocturne-mood-banner-$selectedChip", contentType = "mood-banner") {
                            Surface(
                                shape = MaterialTheme.shapes.small,
                                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = PAGE_GUTTER, vertical = 6.dp)
                                    .clip(MaterialTheme.shapes.small)
                                    .clickable { onMoodClick(activeEntry.mood, activeEntry.label) },
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Column(Modifier.weight(1f)) {
                                        Text(
                                            text = "$selectedChip Mix",
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                                        )
                                        Text(
                                            text = "Tap to start a personalized $selectedChip radio",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f),
                                        )
                                    }
                                    Icon(
                                        imageVector = Icons.Rounded.PlayArrow,
                                        contentDescription = "Play $selectedChip",
                                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                    )
                                }
                            }
                        }
                    }

                    if (speedDialEntries.size >= 3) {
                        item(key = "nocturne-shortcuts", contentType = "shortcuts") {
                            NocturneSpeedDialGrid(
                                entries = speedDialEntries,
                                listenerName = listenerName,
                                avatarUrl = avatarUrl,
                                onItemClick = onItemClick,
                                onItemLongPress = onItemLongPress,
                                currentSong = currentSong,
                                isPlaying = isPlaying,
                                onRandomRadio = {
                                    if (onRandomRadio != null) {
                                        onRandomRadio()
                                    } else {
                                        speedDialEntries.randomOrNull()?.let { (item, title) ->
                                            onItemClick(item, title)
                                        }
                                    }
                                },
                            )
                        }
                    }

                    val heroShelf = shelves.getOrNull(quickPicksIdx)
                    if (heroShelf != null && heroShelf.items.isNotEmpty()) {
                        item(key = "nocturne-hero-carousel", contentType = "hero-carousel") {
                            NocturneHeroCarousel(
                                shelf = heroShelf,
                                onItemClick = { item -> onItemClick(item, heroShelf.title) },
                                onItemLongPress = onItemLongPress,
                            )
                        }
                    }

                    shelves.forEachIndexed { index, shelf ->
                        if (index == quickPicksIdx) return@forEachIndexed
                        val shelfType = if (shelf.layout == ShelfLayout.LIST) "list-shelf" else "card-shelf"
                        item(key = "nocturne-shelf-${shelf.title}-$index", contentType = shelfType) {
                            val openItem: (ShelfItem) -> Unit = { item -> onItemClick(item, shelf.title) }
                            if (shelf.layout == ShelfLayout.LIST) {
                                NocturneListShelf(
                                    shelf = shelf,
                                    onItemClick = openItem,
                                    onItemLongPress = onItemLongPress,
                                    currentSong = currentSong,
                                    isPlaying = isPlaying,
                                )
                            } else {
                                NocturneCardShelf(
                                    shelf = shelf,
                                    onItemClick = openItem,
                                    onItemLongPress = onItemLongPress,
                                    currentSong = currentSong,
                                    isPlaying = isPlaying,
                                )
                            }
                        }
                    }

                    if (loadingMore) feedMoreSkeleton()
                }
            }
        }
        }
    }

    if (onLoadMore != null && state is UiState.Success) {
        val loadMore by rememberUpdatedState(onLoadMore)
        LaunchedEffect(listState, loadingMore) {
            snapshotFlow {
                val layout = listState.layoutInfo
                (layout.visibleItemsInfo.lastOrNull()?.index ?: -1) to layout.totalItemsCount
            }.collect { (lastVisible, total) ->
                if (!loadingMore && total > 0 && lastVisible >= total - 3) loadMore()
            }
        }
    }
}

@Composable
private fun NocturneHomeBackdrop(
    coverUrl: String?,
    pageBackground: Color,
    modifier: Modifier = Modifier,
) {
    val primary = MaterialTheme.colorScheme.primary
    Box(modifier) {
        if (coverUrl != null) {
            AsyncImage(
                model = coverUrl,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .blur(40.dp)
                    .alpha(0.65f),
            )
        } else {
            Box(
                Modifier
                    .fillMaxSize()
                    .drawBehind {
                        drawRect(
                            Brush.radialGradient(
                                listOf(primary.copy(alpha = 0.22f), Color.Transparent),
                                center = Offset(size.width * 0.15f, 0f),
                                radius = size.width * 0.9f,
                            ),
                        )
                    },
            )
        }
        Box(
            Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        listOf(
                            pageBackground.copy(alpha = 0.25f),
                            pageBackground.copy(alpha = 0.72f),
                            pageBackground,
                        ),
                    ),
                ),
        )
        Box(
            Modifier
                .fillMaxSize()
                .background(
                    Brush.horizontalGradient(
                        listOf(
                            pageBackground.copy(alpha = 0.55f),
                            pageBackground.copy(alpha = 0.12f),
                            Color.Transparent,
                        ),
                    ),
                ),
        )
    }
}

/** YouTube Music–style Speed Dial: swipeable 3×3 pages of square artwork tiles with titles overlaid. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun NocturneSpeedDialGrid(
    entries: List<Pair<ShelfItem, String>>,
    listenerName: String?,
    avatarUrl: String?,
    onItemClick: (ShelfItem, String) -> Unit,
    onItemLongPress: ((ShelfItem) -> Unit)?,
    currentSong: Song?,
    isPlaying: Boolean,
    onRandomRadio: () -> Unit,
) {
    // 8 artwork tiles per 3x3 page + 1 bottom-right Dice tile = 9 tiles per page.
    val pages = remember(entries) { entries.chunked(8).take(3) }
    if (pages.isEmpty()) return
    val pagerState = rememberPagerState(pageCount = { pages.size })
    val kicker = remember(listenerName) {
        listenerName?.trim()?.takeIf { it.isNotBlank() }?.uppercase() ?: "YOUR FAVOURITES"
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 6.dp, bottom = 14.dp),
    ) {
        // Header row matching YTM Speed Dial: small avatar + kicker + bold "Speed dial"
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = PAGE_GUTTER, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (!avatarUrl.isNullOrBlank()) {
                AsyncImage(
                    model = avatarUrl,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .border(0.75.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.25f), CircleShape),
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = kicker,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "Speed dial",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        Spacer(Modifier.height(4.dp))

        HorizontalPager(
            state = pagerState,
            pageSpacing = 0.dp,
            modifier = Modifier.fillMaxWidth(),
        ) { pageIndex ->
            val pageEntries = pages[pageIndex]
            val slots: List<Pair<ShelfItem, String>?> = buildList(9) {
                addAll(pageEntries.take(8))
                while (size < 8) add(null)
                // Slot 8 (index 8, bottom-right) is reserved for the Random Radio dice tile.
                add(null)
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = PAGE_GUTTER),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                for (rowIdx in 0 until 3) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        for (colIdx in 0 until 3) {
                            val slotIdx = rowIdx * 3 + colIdx
                            val tileShape = MaterialTheme.shapes.small
                            if (slotIdx == 8) {
                                // Bottom-right tile IS a full die that rolls on tap and starts a personalized radio.
                                SpeedDialDiceTile(
                                    onRoll = onRandomRadio,
                                    modifier = Modifier
                                        .weight(1f)
                                        .aspectRatio(1f),
                                )
                            } else {
                                val entry = slots[slotIdx]
                                if (entry == null) {
                                    Spacer(Modifier.weight(1f).aspectRatio(1f))
                                } else {
                                    val (item, shelfTitle) = entry
                                    val active = currentSong != null && item.videoId != null && item.videoId == currentSong.videoId
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .aspectRatio(1f)
                                            .clip(tileShape)
                                            .background(MaterialTheme.colorScheme.surfaceVariant)
                                            .then(
                                                if (active) {
                                                    Modifier.border(1.5.dp, MaterialTheme.colorScheme.primary, tileShape)
                                                } else {
                                                    Modifier.border(
                                                        0.5.dp,
                                                        Color.White.copy(alpha = 0.10f),
                                                        tileShape,
                                                    )
                                                },
                                            )
                                            .longPressMenuClickable(
                                                onClick = { onItemClick(item, shelfTitle) },
                                                onLongClick = onItemLongPress?.let { { it(item) } },
                                            )
                                            .contextClick(onItemLongPress?.let { { it(item) } }),
                                    ) {
                                        AsyncImage(
                                            model = item.thumbnailUrl?.artworkAt(CARD_ART_PX),
                                            contentDescription = item.title,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize(),
                                        )
                                        Box(
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .background(
                                                    Brush.verticalGradient(
                                                        0.40f to Color.Transparent,
                                                        1.0f to Color.Black.copy(alpha = 0.85f),
                                                    ),
                                                ),
                                        )
                                        if (active && isPlaying) {
                                            Box(
                                                modifier = Modifier
                                                    .align(Alignment.TopEnd)
                                                    .padding(6.dp)
                                                    .clip(CircleShape)
                                                    .background(Color.Black.copy(alpha = 0.55f))
                                                    .padding(4.dp),
                                            ) {
                                                SearchPlayingBars()
                                            }
                                        }
                                        Text(
                                            text = item.title,
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            color = Color.White,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier
                                                .align(Alignment.BottomStart)
                                                .padding(horizontal = 8.dp, vertical = 7.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        if (pages.size > 1) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                repeat(pages.size) { idx ->
                    val selected = pagerState.currentPage == idx
                    Box(
                        modifier = Modifier
                            .size(if (selected) 7.dp else 5.dp)
                            .clip(CircleShape)
                            .background(
                                if (selected) {
                                    MaterialTheme.colorScheme.onBackground
                                } else {
                                    MaterialTheme.colorScheme.onBackground.copy(alpha = 0.28f)
                                },
                            ),
                    )
                }
            }
        }
    }
}

/**
 * Full-tile stylized die for Speed Dial's bottom-right slot.
 * Tapping spins and bounces the die while cycling its pip face (1–6), then starts a personalized radio.
 */
@Composable
private fun SpeedDialDiceTile(
    onRoll: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scope = rememberCoroutineScope()
    var face by remember { mutableIntStateOf(5) }
    var rolling by remember { mutableStateOf(false) }
    val rotation = remember { Animatable(0f) }
    val scale = remember { Animatable(1f) }
    val tileShape = MaterialTheme.shapes.small
    val bgStart = MaterialTheme.colorScheme.primaryContainer
    val bgEnd = MaterialTheme.colorScheme.secondaryContainer
    val pipColor = MaterialTheme.colorScheme.onPrimaryContainer
    val borderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.42f)

    Box(
        modifier = modifier
            .graphicsLayer {
                rotationZ = rotation.value
                scaleX = scale.value
                scaleY = scale.value
            }
            .clip(tileShape)
            .background(Brush.linearGradient(listOf(bgStart, bgEnd)))
            .border(1.dp, borderColor, tileShape)
            .clickable(enabled = !rolling) {
                rolling = true
                scope.launch {
                    // Kick off bounce + 360° roll while cycling pip faces mid-air.
                    launch {
                        scale.animateTo(0.84f, tween(90))
                        scale.animateTo(1.06f, spring(dampingRatio = 0.55f, stiffness = Spring.StiffnessMedium))
                        scale.animateTo(1f, spring(dampingRatio = 0.75f, stiffness = Spring.StiffnessMediumLow))
                    }
                    launch {
                        repeat(4) {
                            delay(75)
                            face = ((face % 6) + 1)
                        }
                        face = (1..6).random()
                    }
                    rotation.snapTo(0f)
                    rotation.animateTo(360f, tween(420, easing = FastOutSlowInEasing))
                    rotation.snapTo(0f)
                    rolling = false
                    onRoll()
                }
            },
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val pipR = minOf(w, h) * 0.088f
            val lo = 0.27f
            val mid = 0.50f
            val hi = 0.73f

            // Subtle inner die recess highlight
            drawRect(
                brush = Brush.verticalGradient(
                    0f to Color.White.copy(alpha = 0.16f),
                    0.5f to Color.Transparent,
                    1f to Color.Black.copy(alpha = 0.14f),
                ),
            )

            val coords: List<Pair<Float, Float>> = when (face) {
                1 -> listOf(mid to mid)
                2 -> listOf(lo to lo, hi to hi)
                3 -> listOf(lo to lo, mid to mid, hi to hi)
                4 -> listOf(lo to lo, hi to lo, lo to hi, hi to hi)
                5 -> listOf(lo to lo, hi to lo, mid to mid, lo to hi, hi to hi)
                else -> listOf(lo to lo, hi to lo, lo to mid, hi to mid, lo to hi, hi to hi)
            }
            coords.forEach { (fx, fy) ->
                val cx = w * fx
                val cy = h * fy
                // Soft pip shadow for tactile depth
                drawCircle(
                    color = Color.Black.copy(alpha = 0.22f),
                    radius = pipR,
                    center = Offset(cx, cy + pipR * 0.18f),
                )
                drawCircle(
                    color = pipColor,
                    radius = pipR,
                    center = Offset(cx, cy),
                )
            }
        }
    }
}

/**
 * Centered Hero Carousel ("Quick Picks") adapted from LiMusic's HomeDiscoverSection:
 * large 28.dp rounded artwork cards with smooth bottom scrim, title & artist overlay,
 * and play badge.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun NocturneHeroCarousel(
    shelf: HomeShelf,
    onItemClick: (ShelfItem) -> Unit,
    onItemLongPress: ((ShelfItem) -> Unit)?,
) {
    Column(modifier = Modifier.padding(top = 12.dp, bottom = 22.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = PAGE_GUTTER, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = shelf.title.ifBlank { "Quick picks" },
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            shelf.items.firstOrNull()?.let { first ->
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.8f),
                    modifier = Modifier
                        .clip(CircleShape)
                        .clickable { onItemClick(first) },
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PlayArrow,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = "Play",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            }
        }

        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
            val wide = maxWidth >= 600.dp
            val cardWidth = if (wide) 216.dp else (maxWidth * 0.54f).coerceIn(176.dp, 224.dp)
            val cardHeight = cardWidth

            LazyRow(
                contentPadding = PaddingValues(horizontal = PAGE_GUTTER),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                itemsIndexed(shelf.items) { _, item ->
                    Box(
                        modifier = Modifier
                            .width(cardWidth)
                            .height(cardHeight)
                            .clip(MaterialTheme.shapes.small)
                            .background(MaterialTheme.colorScheme.surfaceVariant)
                            .longPressMenuClickable(
                                onClick = { onItemClick(item) },
                                onLongClick = onItemLongPress?.let { { it(item) } },
                            )
                            .contextClick(onItemLongPress?.let { { it(item) } }),
                    ) {
                        AsyncImage(
                            model = item.thumbnailUrl?.artworkAt(CARD_ART_PX),
                            contentDescription = item.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(
                                    Brush.verticalGradient(
                                        0.25f to Color.Transparent,
                                        1.0f to Color.Black.copy(alpha = 0.86f),
                                    ),
                                ),
                        )
                        Column(
                            modifier = Modifier
                                .align(Alignment.BottomStart)
                                .padding(start = 20.dp, end = 64.dp, bottom = 20.dp),
                        ) {
                            Text(
                                text = item.title,
                                style = MaterialTheme.typography.headlineMedium,
                                fontWeight = FontWeight.Bold,
                                color = Color.White,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (item.subtitle.isNotBlank()) {
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    text = item.subtitle,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = Color.White.copy(alpha = 0.82f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .padding(16.dp)
                                .size(44.dp)
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = 0.22f)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.PlayArrow,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(26.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun NocturneListShelf(
    shelf: HomeShelf,
    onItemClick: (ShelfItem) -> Unit,
    onItemLongPress: ((ShelfItem) -> Unit)?,
    currentSong: Song?,
    isPlaying: Boolean,
) {
    Column(Modifier.padding(bottom = 24.dp)) {
        Text(
            text = shelf.title,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onBackground,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = PAGE_GUTTER, vertical = 8.dp),
        )
        BoxWithConstraints {
            val columnWidth = trackColumnWidth(maxWidth)
            ShelfRow(
                contentPadding = PaddingValues(horizontal = PAGE_GUTTER),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items(shelf.items.chunked(4)) { column ->
                    Column(Modifier.width(columnWidth)) {
                        column.forEach { item ->
                            val isCurrent = currentSong != null && item.videoId != null && item.videoId == currentSong.videoId
                            CompactTrackRow(
                                title = item.title,
                                subtitle = item.subtitle,
                                thumbnailUrl = item.thumbnailUrl,
                                onClick = { onItemClick(item) },
                                onLongPress = onItemLongPress?.let { { it(item) } },
                                isCurrent = isCurrent,
                                isPlaying = isCurrent && isPlaying,
                                isVideo = item.isVideo,
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun NocturneCardShelf(
    shelf: HomeShelf,
    onItemClick: (ShelfItem) -> Unit,
    onItemLongPress: ((ShelfItem) -> Unit)?,
    currentSong: Song?,
    isPlaying: Boolean,
) {
    Column(Modifier.padding(bottom = 24.dp)) {
        Text(
            text = shelf.title,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onBackground,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = PAGE_GUTTER, vertical = 8.dp),
        )
        ShelfRow(
            contentPadding = PaddingValues(horizontal = PAGE_GUTTER),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            items(shelf.items) { item ->
                val isCurrent = currentSong != null && item.videoId != null && item.videoId == currentSong.videoId
                Column(
                    modifier = Modifier
                        .width(156.dp)
                        .longPressMenuClickable(
                            onClick = { onItemClick(item) },
                            onLongClick = onItemLongPress?.let { { it(item) } },
                        )
                        .contextClick(onItemLongPress?.let { { it(item) } }),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(1f)
                            .clip(MaterialTheme.shapes.small)
                            .background(MaterialTheme.colorScheme.surfaceVariant),
                    ) {
                        AsyncImage(
                            model = item.thumbnailUrl?.artworkAt(CARD_ART_PX),
                            contentDescription = item.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                        if (isCurrent && isPlaying) {
                            SearchPlayingBars(Modifier.align(Alignment.Center))
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = item.title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onBackground,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (item.subtitle.isNotBlank()) {
                        Text(
                            text = item.subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}
