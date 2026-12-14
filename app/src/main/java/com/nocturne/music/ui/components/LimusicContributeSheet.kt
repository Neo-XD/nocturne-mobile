package com.nocturne.music.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.nocturne.music.data.lyrics.LimusicLyricsClient
import com.nocturne.music.data.model.Song
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LimusicContributeSheet(
    currentSong: Song?,
    currentPositionMs: () -> Long,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var providers by remember { mutableStateOf(LimusicLyricsClient.Providers()) }
    var account by remember { mutableStateOf<LimusicLyricsClient.Account?>(null) }
    var notes by remember { mutableStateOf<List<LimusicLyricsClient.ModerationNote>>(emptyList()) }
    var pendingAuth by remember { mutableStateOf<LimusicLyricsClient.PendingAuth?>(null) }
    var authJob by remember { mutableStateOf<Job?>(null) }
    var lrcText by remember { mutableStateOf("") }
    var instrumental by remember { mutableStateOf(false) }
    var submitting by remember { mutableStateOf(false) }
    var statusMessage by remember { mutableStateOf<String?>(null) }
    var statusError by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        providers = LimusicLyricsClient.providers()
        account = LimusicLyricsClient.me(context)
        if (account != null) {
            notes = LimusicLyricsClient.notes(context)
        }
    }

    ModalBottomSheet(
        onDismissRequest = {
            authJob?.cancel()
            onDismiss()
        },
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .navigationBarsPadding()
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "Contribute Lyrics",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = "Sync and share community lyrics (Powered by Limusic).",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            // Account card
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = "YOUR ACCOUNT",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    val acct = account
                    if (acct != null && !acct.anonymous && !acct.handle.isNullOrBlank()) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Column {
                                Text(
                                    text = "@${acct.handle}",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                Text(
                                    text = "Score: ${acct.score}${if (acct.trusted) " · Trusted" else ""}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            TextButton(
                                onClick = {
                                    scope.launch {
                                        LimusicLyricsClient.signOut(context)
                                        account = null
                                        notes = emptyList()
                                    }
                                },
                            ) {
                                Text("Sign out")
                            }
                        }
                    } else if (pendingAuth != null) {
                        val pending = pendingAuth!!
                        Text(
                            text = "Confirm in your browser with code:",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = pending.code,
                                style = MaterialTheme.typography.titleLarge,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary,
                            )
                            TextButton(
                                onClick = {
                                    authJob?.cancel()
                                    pendingAuth = null
                                },
                            ) {
                                Text("Cancel")
                            }
                        }
                    } else {
                        Text(
                            text = "Contributing works anonymously by default, or link Discord/GitHub for credit.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        val available = providers.providers.ifEmpty { listOf("discord", "github") }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            available.forEach { provider ->
                                OutlinedButton(
                                    onClick = {
                                        authJob?.cancel()
                                        authJob = scope.launch {
                                            val pending = LimusicLyricsClient.startSignIn(context, provider)
                                            pendingAuth = pending
                                            if (pending != null) {
                                                val signed = LimusicLyricsClient.pollSignIn(context, pending)
                                                pendingAuth = null
                                                if (signed != null) {
                                                    account = signed
                                                    notes = LimusicLyricsClient.notes(context)
                                                }
                                            }
                                        }
                                    },
                                ) {
                                    Text("Sign in with ${provider.replaceFirstChar { it.uppercase() }}")
                                }
                            }
                        }
                    }
                }
            }

            // Submit lyrics card
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = "SUBMIT FOR CURRENT TRACK",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    val playableSong = currentSong?.takeIf { it.localUri == null && it.videoId.isNotBlank() }
                    if (playableSong == null) {
                        Text(
                            text = "Play a YouTube Music track to submit synced or plain lyrics for it.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        Column {
                            Text(
                                text = playableSong.title,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                text = playableSong.artist,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text("Instrumental track", style = MaterialTheme.typography.bodyMedium)
                            IosSwitch(checked = instrumental, onCheckedChange = { instrumental = it })
                        }

                        if (!instrumental) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = "LRC or plain lyrics",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                TextButton(
                                    onClick = {
                                        val ms = currentPositionMs().coerceAtLeast(0L)
                                        val mins = ms / 60_000
                                        val secs = (ms % 60_000) / 1000
                                        val cs = (ms % 1000) / 10
                                        val stamp = String.format(Locale.US, "[%02d:%02d.%02d] ", mins, secs, cs)
                                        lrcText = if (lrcText.isEmpty() || lrcText.endsWith('\n')) {
                                            "$lrcText$stamp"
                                        } else {
                                            "$lrcText\n$stamp"
                                        }
                                    },
                                ) {
                                    Text("+ Stamp time")
                                }
                            }
                            OutlinedTextField(
                                value = lrcText,
                                onValueChange = { lrcText = it },
                                placeholder = { Text("[00:12.40] First line of lyrics...") },
                                minLines = 5,
                                maxLines = 10,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }

                        statusMessage?.let { msg ->
                            Text(
                                text = msg,
                                style = MaterialTheme.typography.bodySmall,
                                color = if (statusError) MaterialTheme.colorScheme.error else Color(0xFF10B981),
                            )
                        }

                        Button(
                            onClick = {
                                submitting = true
                                statusMessage = null
                                scope.launch {
                                    val durationSec = playableSong.durationText
                                        ?.split(':')
                                        ?.mapNotNull { it.trim().toLongOrNull() }
                                        ?.let { parts ->
                                            when (parts.size) {
                                                2 -> (parts[0] * 60 + parts[1]).toDouble()
                                                3 -> (parts[0] * 3600 + parts[1] * 60 + parts[2]).toDouble()
                                                else -> null
                                            }
                                        }
                                    val res = LimusicLyricsClient.submitLrc(
                                        context = context,
                                        videoId = playableSong.videoId,
                                        title = playableSong.title,
                                        artist = playableSong.artist,
                                        album = playableSong.albumName,
                                        durationSec = durationSec,
                                        lrcText = lrcText,
                                        instrumental = instrumental,
                                    )
                                    submitting = false
                                    when (res) {
                                        is LimusicLyricsClient.SubmitResult.Published -> {
                                            statusError = false
                                            statusMessage = "Published live (revision #${res.revision})!"
                                            notes = LimusicLyricsClient.notes(context)
                                        }
                                        is LimusicLyricsClient.SubmitResult.Pending -> {
                                            statusError = false
                                            statusMessage = "Submitted for moderation (revision #${res.revision})."
                                            notes = LimusicLyricsClient.notes(context)
                                        }
                                        is LimusicLyricsClient.SubmitResult.Failed -> {
                                            statusError = true
                                            statusMessage = res.detail ?: "Failed (${res.code})"
                                        }
                                    }
                                }
                            },
                            enabled = !submitting && (instrumental || lrcText.isNotBlank()),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(if (submitting) "Submitting…" else "Submit to Limusic")
                        }
                    }
                }
            }

            // Past submissions / moderation notes
            if (notes.isNotEmpty()) {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            text = "MODERATION HISTORY",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        notes.take(15).forEach { note ->
                            val badgeColor = when (note.verdict.lowercase()) {
                                "approve" -> Color(0xFF10B981)
                                "reject", "takedown" -> Color(0xFFEF4444)
                                else -> Color(0xFFF59E0B)
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.6f))
                                    .border(0.5.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.3f), RoundedCornerShape(12.dp))
                                    .padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        text = note.title.ifBlank { note.videoId },
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.Medium,
                                    )
                                    if (note.artist.isNotBlank()) {
                                        Text(
                                            text = note.artist,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    note.reason?.let { r ->
                                        Text(
                                            text = r,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                                Box(
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .background(badgeColor.copy(alpha = 0.16f))
                                        .padding(horizontal = 8.dp, vertical = 3.dp),
                                ) {
                                    Text(
                                        text = note.verdict.replaceFirstChar { it.uppercase() },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = badgeColor,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                }
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(4.dp))
        }
    }
}
