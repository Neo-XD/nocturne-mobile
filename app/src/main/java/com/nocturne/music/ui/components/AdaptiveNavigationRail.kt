package com.nocturne.music.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.ui.res.painterResource
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.UnfoldMore
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.nocturne.music.R
import com.nocturne.music.data.model.HomeShelf
import com.nocturne.music.data.model.ShelfItem
import com.nocturne.music.ui.icons.NocturneIcons
import com.nocturne.music.ui.screens.LibraryLink

/** Width threshold where the bottom tab bar transitions into a left navigation rail. */
val ADAPTIVE_RAIL_MIN_WIDTH: Dp = 600.dp

/** Width threshold where the narrow rail expands into the full tablet Library sidebar. */
val ADAPTIVE_SIDEBAR_MIN_WIDTH: Dp = 840.dp

/** Fixed width of the medium-tablet floating navigation rail. */
val ADAPTIVE_RAIL_WIDTH: Dp = 76.dp

/** Fixed width of the large-tablet floating Library sidebar. */
val ADAPTIVE_SIDEBAR_WIDTH: Dp = 264.dp

/** Maximum width for the floating mini player on tablet/large-screen layouts. */
val ADAPTIVE_MINI_PLAYER_MAX_WIDTH: Dp = 720.dp

private val SidebarCardShape = RoundedCornerShape(18.dp)

/** Returns true when the window is wide enough to replace the bottom tab bar with a left rail/sidebar. */
fun useAdaptiveRail(windowWidth: Dp): Boolean = windowWidth >= ADAPTIVE_RAIL_MIN_WIDTH

/** Returns true when the window is wide enough for the full Library sidebar (840dp+). */
fun useAdaptiveSidebar(windowWidth: Dp): Boolean = windowWidth >= ADAPTIVE_SIDEBAR_MIN_WIDTH

/**
 * Floating translucent vertical navigation rail for medium tablets (600–839dp) or collapsed sidebar.
 */
@Composable
fun AdaptiveNavigationRail(
    tabs: List<BottomTab>,
    selectedIndex: Int,
    onTabSelected: (Int) -> Unit,
    onExpandSidebar: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val activeColor = MaterialTheme.colorScheme.primary
    val inactiveColor = MaterialTheme.colorScheme.onSurfaceVariant
    val pillColor = activeColor.copy(alpha = 0.16f)
    val cardBg = MaterialTheme.colorScheme.surface.copy(alpha = 0.54f)
    val cardBorder = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.24f)

    Box(
        modifier = modifier
            .fillMaxHeight()
            .windowInsetsPadding(WindowInsets.displayCutout)
            .windowInsetsPadding(WindowInsets.statusBars)
            .windowInsetsPadding(WindowInsets.navigationBars)
            .padding(start = 10.dp, top = 10.dp, bottom = 10.dp, end = 4.dp),
    ) {
        Column(
            modifier = Modifier
                .width(ADAPTIVE_RAIL_WIDTH)
                .fillMaxHeight()
                .clip(SidebarCardShape)
                .background(cardBg)
                .border(0.75.dp, cardBorder, SidebarCardShape)
                .padding(horizontal = 8.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (onExpandSidebar != null) {
                IconButton(
                    onClick = onExpandSidebar,
                    modifier = Modifier.size(36.dp),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                        contentDescription = null,
                        tint = inactiveColor,
                        modifier = Modifier.size(20.dp),
                    )
                }
                Spacer(Modifier.height(8.dp))
            }
            Column(
                modifier = Modifier.weight(1f),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically),
            ) {
                tabs.forEachIndexed { index, tab ->
                    val isSelected = index == selectedIndex
                    val interactionSource = remember { MutableInteractionSource() }
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .pressShrink(pressedScale = 0.93f)
                            .clip(RoundedCornerShape(14.dp))
                            .background(if (isSelected) pillColor else Color.Transparent)
                            .semantics { selected = isSelected }
                            .clickable(
                                interactionSource = interactionSource,
                                indication = null,
                                role = Role.Tab,
                                onClick = { onTabSelected(index) },
                            )
                            .padding(vertical = 10.dp, horizontal = 4.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        if (!tab.avatarUrl.isNullOrBlank()) {
                            AsyncImage(
                                model = tab.avatarUrl,
                                contentDescription = tab.label,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(24.dp)
                                    .clip(CircleShape),
                            )
                        } else {
                            Icon(
                                imageVector = tab.icon,
                                contentDescription = tab.label,
                                tint = if (isSelected) activeColor else inactiveColor,
                                modifier = Modifier.size(24.dp),
                            )
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = tab.label,
                            style = tabLabelStyle().copy(
                                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                            ),
                            color = if (isSelected) activeColor else inactiveColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

/**
 * Desktop-inspired floating translucent Library sidebar for tablets (840dp+),
 * collapsible into the compact icon rail on demand.
 */
@Composable
fun AdaptiveTabletSidebar(
    tabs: List<BottomTab>,
    selectedTab: Int,
    homeTabIndex: Int,
    libraryTabIndex: Int,
    youTabIndex: Int,
    searchTabIndex: Int,
    onTabSelected: (Int) -> Unit,
    libraryLinks: List<LibraryLink>,
    libraryShelves: List<HomeShelf>,
    onLibraryItemClick: (ShelfItem) -> Unit,
    onNewPlaylist: () -> Unit,
    signedIn: Boolean,
    accountName: String?,
    channelName: String?,
    avatarUrl: String?,
    accounts: List<com.nocturne.music.auth.GoogleAccountSession> = emptyList(),
    activeAccountId: String? = null,
    activeProfileId: String? = null,
    onSelectProfile: (String, String) -> Unit = { _, _ -> },
    onLoadChannels: () -> Unit = {},
    onSwitchProfile: () -> Unit,
    onSignIn: () -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var collapsed by rememberSaveable { mutableStateOf(false) }

    val activeColor = MaterialTheme.colorScheme.primary
    val inactiveColor = MaterialTheme.colorScheme.onSurfaceVariant
    val pillColor = activeColor.copy(alpha = 0.16f)
    val cardBg = MaterialTheme.colorScheme.surface.copy(alpha = 0.54f)
    val cardBorder = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.24f)
    val dividerColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.20f)
    val animatedWidth by animateDpAsState(
        targetValue = if (collapsed) ADAPTIVE_RAIL_WIDTH else ADAPTIVE_SIDEBAR_WIDTH,
        animationSpec = spring(dampingRatio = 0.78f, stiffness = 400f),
        label = "tabletSidebarWidth",
    )

    Box(
        modifier = modifier
            .fillMaxHeight()
            .windowInsetsPadding(WindowInsets.displayCutout)
            .windowInsetsPadding(WindowInsets.statusBars)
            .windowInsetsPadding(WindowInsets.navigationBars)
            .padding(start = 10.dp, top = 10.dp, bottom = 10.dp, end = 4.dp),
    ) {
        AnimatedContent(
            targetState = collapsed,
            transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(110)) },
            modifier = Modifier
                .width(animatedWidth)
                .fillMaxHeight()
                .clip(SidebarCardShape)
                .background(cardBg)
                .border(0.75.dp, cardBorder, SidebarCardShape),
            label = "tabletSidebarMode",
        ) { isCollapsed ->
            if (isCollapsed) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 8.dp, vertical = 12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    IconButton(
                        onClick = { collapsed = false },
                        modifier = Modifier.size(36.dp),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                            contentDescription = null,
                            tint = inactiveColor,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    Icon(
                        painter = painterResource(R.drawable.ic_logo),
                        contentDescription = stringResource(R.string.app_name),
                        tint = activeColor,
                        modifier = Modifier.size(22.dp),
                    )
                    Column(
                        modifier = Modifier.weight(1f),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically),
                    ) {
                        tabs.forEachIndexed { index, tab ->
                            val isSelected = index == selectedTab
                            val interactionSource = remember { MutableInteractionSource() }
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .pressShrink(pressedScale = 0.93f)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(if (isSelected) pillColor else Color.Transparent)
                                    .clickable(
                                        interactionSource = interactionSource,
                                        indication = null,
                                        onClick = { onTabSelected(index) },
                                    )
                                    .padding(vertical = 10.dp, horizontal = 4.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Icon(
                                    imageVector = tab.icon,
                                    contentDescription = tab.label,
                                    tint = if (isSelected) activeColor else inactiveColor,
                                    modifier = Modifier.size(22.dp),
                                )
                                Text(
                                    text = tab.label,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (isSelected) activeColor else inactiveColor,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            } else {
        Column(
            modifier = Modifier.fillMaxSize(),
        ) {
            // Header: Nocturne logo + wordmark + collapse button (mirrors Desktop left sidebar)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 14.dp, end = 8.dp, top = 14.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(9.dp),
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_logo),
                        contentDescription = null,
                        tint = activeColor,
                        modifier = Modifier.size(22.dp),
                    )
                    Text(
                        text = stringResource(R.string.app_name),
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
                IconButton(
                    onClick = { collapsed = true },
                    modifier = Modifier.size(32.dp),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowLeft,
                        contentDescription = null,
                        tint = inactiveColor,
                        modifier = Modifier.size(19.dp),
                    )
                }
            }

            // Top nav: Home & Search side-by-side pills + full-width "+ New playlist" button
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                SidebarTopPill(
                    label = stringResource(R.string.home),
                    icon = NocturneIcons.Home,
                    selected = selectedTab == homeTabIndex,
                    activeColor = activeColor,
                    inactiveColor = inactiveColor,
                    pillColor = pillColor,
                    onClick = { onTabSelected(homeTabIndex) },
                    modifier = Modifier.weight(1f),
                )
                SidebarTopPill(
                    label = stringResource(R.string.search),
                    icon = NocturneIcons.TabSearch,
                    selected = selectedTab == searchTabIndex,
                    activeColor = activeColor,
                    inactiveColor = inactiveColor,
                    pillColor = pillColor,
                    onClick = { onTabSelected(searchTabIndex) },
                    modifier = Modifier.weight(1f),
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 6.dp)
                    .pressShrink(pressedScale = 0.96f)
                    .clip(RoundedCornerShape(10.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.42f))
                    .border(0.75.dp, dividerColor, RoundedCornerShape(10.dp))
                    .clickable(onClick = onNewPlaylist)
                    .padding(vertical = 9.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Add,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = stringResource(R.string.new_playlist),
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Medium),
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }

            HorizontalDivider(
                color = dividerColor,
                thickness = 0.5.dp,
                modifier = Modifier.padding(top = 4.dp),
            )

            // Middle: Crisp scrollable Playlists & Library list
            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                if (libraryLinks.isNotEmpty()) {
                    items(libraryLinks, key = { "link:${it.item.browseId ?: it.item.title}" }) { link ->
                        SidebarLibraryLinkRow(link = link, onClick = { onLibraryItemClick(link.item) })
                    }
                }
                libraryShelves.forEach { shelf ->
                    if (shelf.items.isNotEmpty()) {
                        item(key = "header:${shelf.title}") {
                            Text(
                                text = shelf.title.uppercase(),
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = inactiveColor.copy(alpha = 0.68f),
                                modifier = Modifier.padding(start = 10.dp, top = 10.dp, bottom = 4.dp),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        items(
                            shelf.items.take(16),
                            key = { "${shelf.title}:${it.browseId ?: it.videoId ?: it.title}" },
                        ) { item ->
                            SidebarLibraryItemRow(item = item, onClick = { onLibraryItemClick(item) })
                        }
                    }
                }
            }

            HorizontalDivider(color = dividerColor, thickness = 0.5.dp)

            // Pinned Desktop-style footer links: Library & Listening Stats (You)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                SidebarFooterRow(
                    label = stringResource(R.string.library),
                    icon = NocturneIcons.TabLibrary,
                    selected = selectedTab == libraryTabIndex,
                    activeColor = activeColor,
                    inactiveColor = inactiveColor,
                    pillColor = pillColor,
                    onClick = { onTabSelected(libraryTabIndex) },
                )
            }

            HorizontalDivider(color = dividerColor, thickness = 0.5.dp)

            // Bottom: User Profile (tap -> You page) + Switcher popup (arrows only) + Settings
            var showSwitcherPopup by remember { mutableStateOf(false) }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                val onYouTab = signedIn && selectedTab == youTabIndex
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (onYouTab) pillColor else Color.Transparent)
                        .clickable {
                            if (signedIn) onTabSelected(youTabIndex) else onSignIn()
                        }
                        .padding(horizontal = 6.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (!avatarUrl.isNullOrBlank()) {
                        AsyncImage(
                            model = avatarUrl,
                            contentDescription = accountName,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(34.dp)
                                .clip(CircleShape),
                        )
                    } else {
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(activeColor.copy(alpha = 0.16f)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Person,
                                contentDescription = null,
                                tint = activeColor,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (signedIn) {
                                channelName?.takeIf { it.isNotBlank() }
                                    ?: accountName?.takeIf { it.isNotBlank() }
                                    ?: "You"
                            } else {
                                stringResource(R.string.sign_in)
                            },
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (signedIn && !accountName.isNullOrBlank() && !channelName.isNullOrBlank() && channelName != accountName) {
                            Text(
                                text = accountName,
                                style = MaterialTheme.typography.labelSmall,
                                color = inactiveColor,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
                if (signedIn) {
                    Box {
                        IconButton(
                            onClick = {
                                onLoadChannels()
                                showSwitcherPopup = true
                            },
                            modifier = Modifier.size(32.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.UnfoldMore,
                                contentDescription = stringResource(R.string.switch_account),
                                tint = inactiveColor,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                        DropdownMenu(
                            expanded = showSwitcherPopup,
                            onDismissRequest = { showSwitcherPopup = false },
                        ) {
                            accounts.forEach { acc ->
                                acc.profiles.forEach { profile ->
                                    val isActive = acc.accountId == activeAccountId && profile.profileId == activeProfileId
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                text = profile.name.ifBlank { acc.name.ifBlank { acc.email } },
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        },
                                        leadingIcon = {
                                            if (profile.avatar != null) {
                                                AsyncImage(
                                                    model = profile.avatar,
                                                    contentDescription = null,
                                                    contentScale = ContentScale.Crop,
                                                    modifier = Modifier.size(22.dp).clip(CircleShape),
                                                )
                                            } else {
                                                Icon(
                                                    imageVector = Icons.Rounded.Person,
                                                    contentDescription = null,
                                                    modifier = Modifier.size(20.dp),
                                                )
                                            }
                                        },
                                        trailingIcon = if (isActive) {
                                            {
                                                Icon(
                                                    imageVector = Icons.Rounded.Check,
                                                    contentDescription = null,
                                                    tint = activeColor,
                                                    modifier = Modifier.size(18.dp),
                                                )
                                            }
                                        } else null,
                                        onClick = {
                                            showSwitcherPopup = false
                                            onSelectProfile(acc.accountId, profile.profileId)
                                        },
                                    )
                                }
                            }
                            if (accounts.isNotEmpty()) {
                                HorizontalDivider(color = dividerColor, thickness = 0.5.dp)
                            }
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.add_account)) },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Rounded.Add,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp),
                                    )
                                },
                                onClick = {
                                    showSwitcherPopup = false
                                    onSignIn()
                                },
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.manage_accounts)) },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Rounded.SwapHoriz,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp),
                                    )
                                },
                                onClick = {
                                    showSwitcherPopup = false
                                    onSwitchProfile()
                                },
                            )
                        }
                    }
                }
                IconButton(
                    onClick = onOpenSettings,
                    modifier = Modifier.size(32.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Settings,
                        contentDescription = stringResource(R.string.settings),
                        tint = inactiveColor,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }
            }
        }
    }
}

@Composable
private fun SidebarTopPill(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    selected: Boolean,
    activeColor: Color,
    inactiveColor: Color,
    pillColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .pressShrink(pressedScale = 0.94f)
            .clip(RoundedCornerShape(10.dp))
            .background(if (selected) pillColor else Color.Transparent)
            .semantics { this.selected = selected }
            .clickable(role = Role.Tab, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = if (selected) activeColor else inactiveColor,
            modifier = Modifier.size(17.dp),
        )
        Spacer(Modifier.width(6.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge.copy(
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            ),
            color = if (selected) activeColor else MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun SidebarFooterRow(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    selected: Boolean,
    activeColor: Color,
    inactiveColor: Color,
    pillColor: Color,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(if (selected) pillColor else Color.Transparent)
            .semantics { this.selected = selected }
            .clickable(role = Role.Tab, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = if (selected) activeColor else inactiveColor,
            modifier = Modifier.size(18.dp),
        )
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall.copy(
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            ),
            color = if (selected) activeColor else MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun SidebarLibraryLinkRow(
    link: LibraryLink,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = link.icon,
                contentDescription = link.item.title,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp),
            )
        }
        Text(
            text = link.item.title,
            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun SidebarLibraryItemRow(
    item: ShelfItem,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (!item.thumbnailUrl.isNullOrBlank()) {
            AsyncImage(
                model = item.thumbnailUrl,
                contentDescription = item.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(38.dp)
                    .clip(RoundedCornerShape(8.dp)),
            )
        } else {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = NocturneIcons.TabLibrary,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = item.title,
                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (item.subtitle.isNotBlank()) {
                Text(
                    text = item.subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
