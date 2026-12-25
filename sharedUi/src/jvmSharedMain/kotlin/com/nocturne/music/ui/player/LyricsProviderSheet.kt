package com.nocturne.music.ui.player

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nocturne.music.data.lyrics.LyricsSource
import com.nocturne.music.ui.LyricsProviderState
import com.nocturne.music.ui.haptics.Haptic
import com.nocturne.music.ui.haptics.rememberHaptics
import dev.chrisbanes.haze.HazeState

/**
 * Desktop-matched Lyrics Switcher popup.
 * Displays provider radio list with SYNCED / SYNCED - WORD badges,
 * inline search filter, Sync timing (-0.5s / 0 ms / +0.5s) stepper bar,
 * and the "Missing lyrics? Contribute & sync [Limusic]" footer.
 */
@Composable
internal fun LyricsProviderSheet(
    hazeState: HazeState,
    currentSource: LyricsSource?,
    states: Map<LyricsSource, LyricsProviderState>,
    onSelect: (LyricsSource) -> Unit,
    onDismiss: () -> Unit,
    songTitle: String = "",
    songArtist: String = "",
    onOpenContribute: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val haptics = rememberHaptics()
    val savedOrder by PlayerSettings.lyricsSourceOrder.collectAsStateWithLifecycle()
    val offsetMs by PlayerSettings.lyricsOffsetMs.collectAsStateWithLifecycle()
    val sources = remember(savedOrder) { LyricsSource.ordered(savedOrder) }
    var searchOpen by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    var requestedSource by remember { mutableStateOf<LyricsSource?>(null) }

    LaunchedEffect(currentSource, requestedSource) {
        if (requestedSource != null && currentSource == requestedSource) onDismiss()
    }

    val filtered = remember(sources, query) {
        if (query.isBlank()) sources
        else sources.filter { it.label.contains(query, ignoreCase = true) }
    }

    val accent = MaterialTheme.colorScheme.primary
    val pinkHighlight = if (accent == Color.White || accent == Color(0xFFF8F8F8)) Color(0xFFE11D48) else accent

    PlayerDrawer(
        hazeState = hazeState,
        title = "",
        onDismiss = onDismiss,
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            // Header row: "Lyrics source" + song title | Search icon
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = "Lyrics source",
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Bold,
                        ),
                        color = Color.White,
                    )
                    if (songTitle.isNotBlank()) {
                        Text(
                            text = songTitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White.copy(alpha = 0.62f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(34.dp)
                        .clip(RoundedCornerShape(5.dp))
                        .background(if (searchOpen) Color.White.copy(alpha = 0.14f) else Color.Transparent)
                        .clickable { searchOpen = !searchOpen },
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Search,
                        contentDescription = "Filter sources",
                        tint = Color.White.copy(alpha = 0.78f),
                        modifier = Modifier.size(19.dp),
                    )
                }
            }

            if (searchOpen) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text("Search provider...", color = Color.White.copy(alpha = 0.4f)) },
                    singleLine = true,
                    shape = RoundedCornerShape(5.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = Color.White.copy(alpha = 0.35f),
                        unfocusedBorderColor = Color.White.copy(alpha = 0.15f),
                        focusedTextColor = Color.White,
                        unfocusedTextColor = Color.White,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            // Radio provider rows with generous breathing room
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                filtered.forEach { source ->
                    val state = states[source] ?: LyricsProviderState.NOT_FETCHED
                    val isCurrent = source == currentSource
                    DesktopLyricsProviderRow(
                        source = source,
                        state = state,
                        current = isCurrent,
                        songTitle = songTitle,
                        songArtist = songArtist,
                        accent = pinkHighlight,
                        onClick = {
                            val wasFound = state == LyricsProviderState.FOUND
                            requestedSource = source
                            onSelect(source)
                            if (wasFound) onDismiss()
                        },
                    )
                }
            }

            HorizontalDivider(color = Color.White.copy(alpha = 0.10f), thickness = 0.75.dp)

            // Sync timing bar (matches desktop screenshot)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp, vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Schedule,
                        contentDescription = null,
                        tint = Color.White.copy(alpha = 0.68f),
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = "Sync timing",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                    )
                }
                Row(
                    modifier = Modifier
                        .align(Alignment.CenterHorizontally)
                        .clip(RoundedCornerShape(999.dp))
                        .background(Color(0xFF141414))
                        .border(0.75.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(999.dp))
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = "-0.5s",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White.copy(alpha = 0.68f),
                        modifier = Modifier.clickable {
                            haptics.play(Haptic.Select)
                            PlayerSettings.setLyricsOffsetMs(offsetMs - 500)
                        },
                    )
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(26.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.10f))
                            .clickable {
                                haptics.play(Haptic.Select)
                                PlayerSettings.setLyricsOffsetMs(offsetMs - 100)
                            },
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Remove,
                            contentDescription = "Earlier",
                            tint = Color.White,
                            modifier = Modifier.size(15.dp),
                        )
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier
                            .clickable {
                                haptics.play(Haptic.Select)
                                PlayerSettings.setLyricsOffsetMs(0)
                            }
                            .padding(horizontal = 6.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Schedule,
                            contentDescription = null,
                            tint = Color.White.copy(alpha = 0.72f),
                            modifier = Modifier.size(13.dp),
                        )
                        Text(
                            text = "${offsetMs} ms",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = Color.White,
                        )
                    }
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(26.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.10f))
                            .clickable {
                                haptics.play(Haptic.Select)
                                PlayerSettings.setLyricsOffsetMs(offsetMs + 100)
                            },
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Add,
                            contentDescription = "Later",
                            tint = Color.White,
                            modifier = Modifier.size(15.dp),
                        )
                    }
                    Text(
                        text = "+0.5s",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White.copy(alpha = 0.68f),
                        modifier = Modifier.clickable {
                            haptics.play(Haptic.Select)
                            PlayerSettings.setLyricsOffsetMs(offsetMs + 500)
                        },
                    )
                }
            }

            if (onOpenContribute != null) {
                HorizontalDivider(color = Color.White.copy(alpha = 0.10f), thickness = 0.75.dp)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(5.dp))
                        .clickable {
                            haptics.play(Haptic.Select)
                            onDismiss()
                            onOpenContribute()
                        }
                        .padding(horizontal = 4.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.EditNote,
                            contentDescription = null,
                            tint = Color.White.copy(alpha = 0.72f),
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = "Missing lyrics? Contribute & sync",
                            style = MaterialTheme.typography.bodyMedium,
                            color = Color.White.copy(alpha = 0.78f),
                        )
                    }
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(Color(0xFF3A0F1D))
                            .border(0.75.dp, Color(0xFFE11D48).copy(alpha = 0.7f), RoundedCornerShape(999.dp))
                            .padding(horizontal = 9.dp, vertical = 3.dp),
                    ) {
                        Text(
                            text = "Limusic",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 11.sp,
                            ),
                            color = Color(0xFFFB7185),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DesktopLyricsProviderRow(
    source: LyricsSource,
    state: LyricsProviderState,
    current: Boolean,
    songTitle: String,
    songArtist: String,
    accent: Color,
    onClick: () -> Unit,
) {
    val haptics = rememberHaptics()
    val enabled = !current && state != LyricsProviderState.NOT_FOUND
    val isWordSynced = source.label.contains("YouLy", ignoreCase = true) ||
        source.label.contains("Apple", ignoreCase = true) ||
        source.label.contains("Musixmatch", ignoreCase = true)

    val badgeText = when {
        state == LyricsProviderState.FETCHING -> "LOADING"
        state == LyricsProviderState.NOT_FOUND -> "NONE"
        isWordSynced -> "SYNCED - WORD"
        state == LyricsProviderState.FOUND || current -> "SYNCED"
        else -> "TRY"
    }
    val badgeColor = when (badgeText) {
        "SYNCED - WORD" -> Color(0xFF22C55E)
        "SYNCED" -> Color(0xFF38BDF8)
        "NONE" -> Color.White.copy(alpha = 0.35f)
        else -> Color.White.copy(alpha = 0.6f)
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(5.dp))
            .background(if (current) Color.White.copy(alpha = 0.08f) else Color.Transparent)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                enabled = enabled,
            ) {
                haptics.play(Haptic.Select)
                onClick()
            }
            .padding(horizontal = 10.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Radio circle indicator
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(20.dp)
                .clip(CircleShape)
                .border(
                    width = 2.dp,
                    color = if (current) accent else Color.White.copy(alpha = 0.42f),
                    shape = CircleShape,
                ),
        ) {
            when {
                state == LyricsProviderState.FETCHING -> CircularProgressIndicator(
                    color = accent,
                    strokeWidth = 1.8.dp,
                    modifier = Modifier.size(12.dp),
                )
                current -> Box(
                    modifier = Modifier
                        .size(10.dp)
                        .clip(CircleShape)
                        .background(accent),
                )
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = source.label,
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontWeight = if (current) FontWeight.Bold else FontWeight.SemiBold,
                ),
                color = if (state == LyricsProviderState.NOT_FOUND) Color.White.copy(alpha = 0.45f) else Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (songTitle.isNotBlank() && !current) {
                Text(
                    text = if (songArtist.isNotBlank()) "$songTitle · $songArtist" else songTitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White.copy(alpha = 0.50f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Spacer(Modifier.width(8.dp))
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(999.dp))
                .background(badgeColor.copy(alpha = 0.14f))
                .border(0.9.dp, badgeColor.copy(alpha = 0.65f), RoundedCornerShape(999.dp))
                .padding(horizontal = 9.dp, vertical = 3.dp),
        ) {
            Text(
                text = badgeText,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.5.sp,
                ),
                color = badgeColor,
                maxLines = 1,
            )
        }
    }
}
