package com.nocturne.music.ui.components

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nocturne.music.data.settings.AppSettings
import com.nocturne.music.ui.haptics.Haptic
import com.nocturne.music.ui.haptics.rememberHaptics
import com.nocturne.music.ui.squareglass.liquidGlass as squareLiquidGlass
import com.nocturne.music.ui.squareglass.rememberSquareGlassConfig
import com.nocturne.music.ui.squareglass.shapes.ContinuousRoundedRectangle

private enum class CreateSubMode {
    MENU,
    CUSTOM_MIX,
    AI_PLAYLIST,
    NEW_PLAYLIST,
    TASTE_MATCH,
}

private val MIX_GENRE_CHIPS = listOf(
    "Pop", "Hip-Hop", "R&B", "Indie", "Rock", "Electronic",
    "Lo-Fi", "Jazz", "Metal", "Chill", "Workout", "Late Night",
)

/**
 * In-window overlay sheet opened by the center `+` button in the split navbar.
 * Rendered inside the Activity window (not a separate Dialog) so Square's real
 * Liquid Glass engine refracts the live page behind it transparently.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CreateActionSheet(
    recentArtists: List<String> = emptyList(),
    onDismiss: () -> Unit,
    onCreateCustomMix: (genres: List<String>, seeds: List<String>) -> Unit,
    onCreateAiPlaylist: (apiKey: String, prompt: String) -> Unit,
    onCreateTasteMatch: (friendName: String) -> Unit,
    onOpenListenTogether: () -> Unit,
    onCreateNewPlaylist: (title: String) -> Unit,
) {
    val context = LocalContext.current
    val haptics = rememberHaptics()
    var mode by remember { mutableStateOf(CreateSubMode.MENU) }
    var textInput by remember { mutableStateOf("") }
    val selectedGenres = remember { mutableStateListOf<String>() }
    val selectedArtists = remember { mutableStateListOf<String>() }

    val savedGeminiKey by AppSettings.geminiApiKey.collectAsStateWithLifecycle()
    var geminiKeyInput by remember(savedGeminiKey) { mutableStateOf(savedGeminiKey) }
    var editingKey by remember(savedGeminiKey) { mutableStateOf(savedGeminiKey.isBlank()) }

    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { visible = true }

    val reduceDynamicBlur by AppSettings.reduceDynamicBlur.collectAsStateWithLifecycle()
    val glassTheme = LocalLiquidGlassEnabled.current && isGlassSupported() && !reduceDynamicBlur
    val glassConfig = rememberSquareGlassConfig()
    val sheetShape = ContinuousRoundedRectangle(28.dp)

    BackHandler {
        if (mode != CreateSubMode.MENU) mode = CreateSubMode.MENU else onDismiss()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .zIndex(90f),
    ) {
        // Translucent scrim behind the sheet
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = if (glassTheme) 0.28f else 0.45f))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onDismiss,
                ),
        )

        AnimatedVisibility(
            visible = visible,
            enter = fadeIn() + slideInVertically { it / 2 },
            exit = fadeOut() + slideOutVertically { it / 2 },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 12.dp, vertical = 10.dp),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(sheetShape)
                    .then(
                        if (glassTheme) {
                            Modifier
                                .squareLiquidGlass(
                                    config = glassConfig,
                                    shape = sheetShape,
                                    blurRadiusDp = glassConfig.blurRadius,
                                    highlightAlpha = 0.34f,
                                    backdropScale = 0.5f,
                                )
                                .background(
                                    MaterialTheme.colorScheme.surface.copy(
                                        alpha = (glassConfig.surfaceOpacity * 0.28f).coerceIn(0.08f, 0.32f),
                                    ),
                                    sheetShape,
                                )
                                .border(
                                    width = 0.75.dp,
                                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.18f),
                                    shape = sheetShape,
                                )
                        } else {
                            Modifier.background(MaterialTheme.colorScheme.surfaceContainerHigh, sheetShape)
                        },
                    )
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {},
                    )
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 18.dp, vertical = 18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                when (mode) {
                    CreateSubMode.MENU -> {
                        Text(
                            text = "Create",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(bottom = 2.dp),
                        )
                        CreateOptionRow(
                            icon = Icons.Rounded.AutoAwesome,
                            iconTint = Color(0xFFA855F7),
                            title = "AI Playlist (Gemini)",
                            subtitle = "Describe a vibe or prompt and let Gemini build it",
                            glassTheme = glassTheme,
                            onClick = {
                                haptics.play(Haptic.Select)
                                textInput = ""
                                mode = CreateSubMode.AI_PLAYLIST
                            },
                        )
                        CreateOptionRow(
                            icon = Icons.Rounded.Tune,
                            iconTint = Color(0xFF06B6D4),
                            title = "Custom Auto Mix",
                            subtitle = "Pick genres, artists, or songs to base your mix on",
                            glassTheme = glassTheme,
                            onClick = {
                                haptics.play(Haptic.Select)
                                textInput = ""
                                selectedGenres.clear()
                                selectedArtists.clear()
                                mode = CreateSubMode.CUSTOM_MIX
                            },
                        )
                        CreateOptionRow(
                            icon = Icons.Rounded.QueueMusic,
                            iconTint = Color(0xFF1ED760),
                            title = "Taste Match (YouTube Music)",
                            subtitle = "Start an official YouTube Music Taste Match or instant blend",
                            glassTheme = glassTheme,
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
                            glassTheme = glassTheme,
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
                            glassTheme = glassTheme,
                            onClick = {
                                haptics.play(Haptic.Select)
                                textInput = ""
                                mode = CreateSubMode.NEW_PLAYLIST
                            },
                        )
                    }

                    CreateSubMode.AI_PLAYLIST -> {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "AI Playlist (Gemini)",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            if (savedGeminiKey.isNotBlank() && !editingKey) {
                                TextButton(onClick = { editingKey = true }) {
                                    Icon(
                                        imageVector = Icons.Rounded.Key,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp),
                                    )
                                    Spacer(Modifier.width(4.dp))
                                    Text("API Key")
                                }
                            }
                        }

                        if (editingKey) {
                            OutlinedTextField(
                                value = geminiKeyInput,
                                onValueChange = { geminiKeyInput = it },
                                label = { Text("Gemini API Key (AIza...)") },
                                singleLine = true,
                                visualTransformation = PasswordVisualTransformation(),
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Text(
                                text = "Stored locally on your device. Get a free key at aistudio.google.com.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }

                        OutlinedTextField(
                            value = textInput,
                            onValueChange = { textInput = it },
                            label = { Text("Describe your playlist") },
                            placeholder = { Text("e.g. Late night synthwave drive in the rain") },
                            minLines = 2,
                            maxLines = 4,
                            modifier = Modifier.fillMaxWidth(),
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End,
                        ) {
                            TextButton(onClick = { mode = CreateSubMode.MENU }) { Text("Back") }
                            Button(
                                enabled = textInput.isNotBlank() && geminiKeyInput.isNotBlank(),
                                onClick = {
                                    haptics.play(Haptic.Select)
                                    val keyToUse = geminiKeyInput.trim()
                                    AppSettings.setGeminiApiKey(keyToUse)
                                    onDismiss()
                                    onCreateAiPlaylist(keyToUse, textInput.trim())
                                },
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.AutoAwesome,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                )
                                Spacer(Modifier.width(6.dp))
                                Text("Generate")
                            }
                        }
                    }

                    CreateSubMode.CUSTOM_MIX -> {
                        Text(
                            text = "Custom Auto Mix",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = "Pick genres, moods, artists, or songs — or leave blank for a mix from your recent listening.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )

                        Text(
                            text = "Genres & Moods",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            MIX_GENRE_CHIPS.forEach { genre ->
                                val selected = genre in selectedGenres
                                MixSeedChip(
                                    label = genre,
                                    selected = selected,
                                    onClick = {
                                        haptics.play(Haptic.Select)
                                        if (selected) selectedGenres.remove(genre) else selectedGenres.add(genre)
                                    },
                                )
                            }
                        }

                        if (recentArtists.isNotEmpty()) {
                            Text(
                                text = "Your Recent Artists",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                recentArtists.take(10).forEach { artist ->
                                    val selected = artist in selectedArtists
                                    MixSeedChip(
                                        label = artist,
                                        selected = selected,
                                        onClick = {
                                            haptics.play(Haptic.Select)
                                            if (selected) selectedArtists.remove(artist) else selectedArtists.add(artist)
                                        },
                                    )
                                }
                            }
                        }

                        OutlinedTextField(
                            value = textInput,
                            onValueChange = { textInput = it },
                            label = { Text("Artists or songs (comma-separated)") },
                            placeholder = { Text("e.g. The Weeknd, Frank Ocean, Numb") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End,
                        ) {
                            TextButton(onClick = { mode = CreateSubMode.MENU }) { Text("Back") }
                            Button(
                                onClick = {
                                    haptics.play(Haptic.Select)
                                    val typedSeeds = textInput
                                        .split(',')
                                        .map { it.trim() }
                                        .filter { it.isNotBlank() }
                                    val allSeeds = (selectedArtists.toList() + typedSeeds).distinct()
                                    val genres = selectedGenres.toList()
                                    onDismiss()
                                    onCreateCustomMix(genres, allSeeds)
                                },
                            ) {
                                Text("Generate Mix")
                            }
                        }
                    }

                    CreateSubMode.NEW_PLAYLIST -> {
                        Text(
                            text = "New Playlist",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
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
                            text = "YouTube Music Taste Match",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = "Create an official Taste Match invite in YouTube Music (Library → + New → Taste Match). Once created, the shared daily-updating playlist syncs automatically into your Nocturne Library.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Button(
                            onClick = {
                                haptics.play(Haptic.Select)
                                onDismiss()
                                val ytIntent = Intent(
                                    Intent.ACTION_VIEW,
                                    Uri.parse("https://music.youtube.com/library/playlists"),
                                ).apply {
                                    setPackage("com.google.android.apps.youtube.music")
                                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                }
                                runCatching { context.startActivity(ytIntent) }.onFailure {
                                    val webIntent = Intent(
                                        Intent.ACTION_VIEW,
                                        Uri.parse("https://music.youtube.com/library/playlists"),
                                    ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                    runCatching { context.startActivity(webIntent) }
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.width(8.dp))
                            Text("Open YouTube Music Taste Match")
                        }
                        Spacer(Modifier.height(2.dp))
                        OutlinedTextField(
                            value = textInput,
                            onValueChange = { textInput = it },
                            label = { Text("Or create instant Blend (friend's name)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End,
                        ) {
                            TextButton(onClick = { mode = CreateSubMode.MENU }) { Text("Back") }
                            OutlinedButton(
                                onClick = {
                                    haptics.play(Haptic.Select)
                                    onDismiss()
                                    onCreateTasteMatch(textInput.trim())
                                },
                            ) {
                                Text("Instant Blend")
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MixSeedChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = if (selected) {
            MaterialTheme.colorScheme.primary
        } else {
            MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)
        },
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
        )
    }
}

@Composable
private fun CreateOptionRow(
    icon: ImageVector,
    iconTint: Color,
    title: String,
    subtitle: String,
    glassTheme: Boolean,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(
                if (glassTheme) {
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
                .background(iconTint.copy(alpha = 0.18f)),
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
