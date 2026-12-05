package com.nocturne.music.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material.icons.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.QueueMusic
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.nocturne.music.ui.haptics.Haptic
import com.nocturne.music.ui.haptics.rememberHaptics

private enum class CreateSubMode {
    MENU,
    NEW_PLAYLIST,
    TASTE_MATCH,
}

/** Bottom sheet opened by the center `+` button in the split navbar. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CreateActionSheet(
    onDismiss: () -> Unit,
    onCreateAutoPlaylist: () -> Unit,
    onCreateTasteMatch: (friendName: String) -> Unit,
    onOpenListenTogether: () -> Unit,
    onCreateNewPlaylist: (title: String) -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val haptics = rememberHaptics()
    var mode by remember { mutableStateOf(CreateSubMode.MENU) }
    var textInput by remember { mutableStateOf("") }

    val glassTheme = LocalLiquidGlassEnabled.current && isGlassSupported()
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = if (glassTheme) {
            MaterialTheme.colorScheme.surface.copy(alpha = 0.78f)
        } else {
            MaterialTheme.colorScheme.surfaceContainerHigh
        },
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            when (mode) {
                CreateSubMode.MENU -> {
                    Text(
                        text = "Create",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(bottom = 4.dp),
                    )
                    CreateOptionRow(
                        icon = Icons.Rounded.AutoAwesome,
                        iconTint = Color(0xFF8B5CF6),
                        title = "Auto Playlist",
                        subtitle = "Instant mix generated from your recent listening",
                        onClick = {
                            haptics.play(Haptic.Select)
                            onDismiss()
                            onCreateAutoPlaylist()
                        },
                    )
                    CreateOptionRow(
                        icon = Icons.Rounded.QueueMusic,
                        iconTint = Color(0xFF1ED760),
                        title = "Taste Match (Blend)",
                        subtitle = "Create a shareable blend playlist seeded with your top tracks",
                        onClick = {
                            haptics.play(Haptic.Select)
                            textInput = ""
                            mode = CreateSubMode.TASTE_MATCH
                        },
                    )
                    CreateOptionRow(
                        icon = Icons.Rounded.Group,
                        iconTint = Color(0xFF3B82F6),
                        title = "Listen Together Party",
                        subtitle = "Start or join a synchronized listening room with friends",
                        onClick = {
                            haptics.play(Haptic.Select)
                            onDismiss()
                            onOpenListenTogether()
                        },
                    )
                    CreateOptionRow(
                        icon = Icons.Rounded.PlaylistAdd,
                        iconTint = MaterialTheme.colorScheme.primary,
                        title = "New Playlist",
                        subtitle = "Start a fresh custom playlist from scratch",
                        onClick = {
                            haptics.play(Haptic.Select)
                            textInput = ""
                            mode = CreateSubMode.NEW_PLAYLIST
                        },
                    )
                }

                CreateSubMode.NEW_PLAYLIST -> {
                    Text(
                        text = "New Playlist",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                    )
                    OutlinedTextField(
                        value = textInput,
                        onValueChange = { textInput = it },
                        label = { Text("Playlist name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(4.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                    ) {
                        TextButton(onClick = { mode = CreateSubMode.MENU }) { Text("Back") }
                        Button(
                            onClick = {
                                haptics.play(Haptic.Select)
                                onDismiss()
                                onCreateNewPlaylist(textInput.trim())
                            },
                        ) {
                            Text("Create")
                        }
                    }
                }

                CreateSubMode.TASTE_MATCH -> {
                    Text(
                        text = "Taste Match (Blend)",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = "We'll seed a shareable Blend playlist with your top tracks so you and a friend can mix tastes together.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    OutlinedTextField(
                        value = textInput,
                        onValueChange = { textInput = it },
                        label = { Text("Friend's name (optional)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(4.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                    ) {
                        TextButton(onClick = { mode = CreateSubMode.MENU }) { Text("Back") }
                        Button(
                            onClick = {
                                haptics.play(Haptic.Select)
                                onDismiss()
                                onCreateTasteMatch(textInput.trim())
                            },
                        ) {
                            Text("Create Blend")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CreateOptionRow(
    icon: ImageVector,
    iconTint: Color,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(
                if (LocalLiquidGlassEnabled.current && isGlassSupported()) {
                    MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)
                } else {
                    MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.65f)
                },
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Box(
            modifier = Modifier
                .size(42.dp)
                .clip(CircleShape)
                .background(iconTint.copy(alpha = 0.16f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = title,
                tint = iconTint,
                modifier = Modifier.size(22.dp),
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
