package com.nocturne.music.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.LinkOff
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nocturne.music.R
import com.nocturne.music.data.devicelink.DeviceLink
import com.nocturne.music.data.listentogether.limusic.ClaimResult
import com.nocturne.music.data.listentogether.limusic.LinkConnection
import com.nocturne.music.data.listentogether.limusic.PairStartResult
import kotlinx.coroutines.launch

@Composable
fun DeviceLinkScreen(
    contentPadding: PaddingValues = PaddingValues(),
) {
    val musicSource by com.nocturne.music.data.settings.AppSettings.musicSource.collectAsStateWithLifecycle()
    if (musicSource == "spotify") {
        SpotifyConnectDevicesScreen(contentPadding = contentPadding)
        return
    }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val state by DeviceLink.state.collectAsStateWithLifecycle()

    var deviceName by remember { mutableStateOf(DeviceLink.deviceName) }
    var showRenameDialog by remember { mutableStateOf(false) }
    var renameDraft by remember { mutableStateOf(deviceName) }

    var pairCode by remember { mutableStateOf<String?>(null) }
    var pairExpiresMin by remember { mutableIntStateOf(5) }
    var generatingCode by remember { mutableStateOf(false) }

    var claimInput by remember { mutableStateOf("") }
    var claiming by remember { mutableStateOf(false) }
    var feedback by remember { mutableStateOf<String?>(null) }

    val statusText = when (state.connection) {
        LinkConnection.OFF -> stringResource(R.string.device_link_status_not_linked)
        LinkConnection.CONNECTING -> stringResource(R.string.device_link_status_connecting)
        LinkConnection.CONNECTED -> stringResource(R.string.device_link_status_connected)
        LinkConnection.UNSUPPORTED -> stringResource(R.string.device_link_status_unsupported)
    }
    val copiedLabel = stringResource(R.string.device_link_code_copied)
    val pairedOkLabel = stringResource(R.string.device_link_paired_ok)
    val invalidCodeLabel = stringResource(R.string.device_link_invalid_code)
    val unreachableLabel = stringResource(R.string.device_link_unreachable)
    val unsupportedLabel = stringResource(R.string.device_link_status_unsupported)

    val pendingCode by DeviceLink.pendingLinkCode.collectAsStateWithLifecycle()
    LaunchedEffect(pendingCode) {
        val code = pendingCode ?: return@LaunchedEffect
        DeviceLink.clearPendingLinkCode()
        claimInput = code
        if (!claiming) {
            claiming = true
            feedback = null
            when (DeviceLink.pairClaim(code)) {
                is ClaimResult.Paired -> {
                    claimInput = ""
                    pairCode = null
                    feedback = pairedOkLabel
                }
                ClaimResult.InvalidCode -> feedback = invalidCodeLabel
                ClaimResult.Unsupported -> feedback = unsupportedLabel
                ClaimResult.Unreachable -> feedback = unreachableLabel
            }
            claiming = false
        }
    }

    val peers = remember(state.users, state.selfId) {
        state.users.filter { it.userId != state.selfId }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            top = contentPadding.calculateTopPadding() + 8.dp,
            bottom = contentPadding.calculateBottomPadding() + 24.dp,
            start = 16.dp,
            end = 16.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item {
            SettingsPageTitle(stringResource(R.string.device_link_title))
        }

        item {
            SettingsGroup {
                SettingsRow(
                    icon = Icons.Rounded.Devices,
                    title = deviceName,
                    subtitle = "${stringResource(R.string.device_link_this_device)} • $statusText",
                    badge = if (state.isPlayer && state.currentTrack != null) {
                        stringResource(R.string.device_link_playing_badge)
                    } else {
                        null
                    },
                    onClick = {
                        renameDraft = deviceName
                        showRenameDialog = true
                    },
                    trailing = {
                        Icon(
                            imageVector = Icons.Rounded.Edit,
                            contentDescription = stringResource(R.string.device_link_rename_title),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp),
                        )
                    },
                )
            }
        }

        item {
            SettingsGroup(header = stringResource(R.string.device_link_pair_section)) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    val activeCode = pairCode
                    if (activeCode != null) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHighest,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = activeCode.chunked(3).joinToString(" "),
                                        style = MaterialTheme.typography.headlineMedium.copy(
                                            fontFamily = FontFamily.Monospace,
                                            fontWeight = FontWeight.Bold,
                                            letterSpacing = 2.sp,
                                        ),
                                    )
                                    Spacer(Modifier.height(2.dp))
                                    Text(
                                        text = stringResource(R.string.device_link_code_hint, pairExpiresMin),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                IconButton(
                                    onClick = {
                                        val cm = context.getSystemService(ClipboardManager::class.java)
                                        cm?.setPrimaryClip(ClipData.newPlainText("Pairing code", activeCode))
                                        Toast.makeText(context, copiedLabel, Toast.LENGTH_SHORT).show()
                                    },
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.ContentCopy,
                                        contentDescription = copiedLabel,
                                    )
                                }
                            }
                        }
                    }

                    OutlinedButton(
                        onClick = {
                            if (generatingCode) return@OutlinedButton
                            generatingCode = true
                            feedback = null
                            scope.launch {
                                when (val res = DeviceLink.pairStart()) {
                                    is PairStartResult.Code -> {
                                        pairCode = res.code
                                        pairExpiresMin = (res.expiresInS / 60).coerceAtLeast(1)
                                    }
                                    PairStartResult.Unsupported -> feedback = unsupportedLabel
                                    PairStartResult.NotConnected -> feedback = unreachableLabel
                                }
                                generatingCode = false
                            }
                        },
                        enabled = !generatingCode,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        if (generatingCode) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                            Spacer(Modifier.width(8.dp))
                            Text(stringResource(R.string.device_link_generating_code))
                        } else {
                            Icon(Icons.Rounded.QrCode2, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(stringResource(R.string.device_link_show_code))
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedTextField(
                            value = claimInput,
                            onValueChange = { claimInput = it.uppercase().take(8) },
                            label = { Text(stringResource(R.string.device_link_enter_code_label)) },
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                        )
                        Button(
                            onClick = {
                                if (claiming) return@Button
                                claiming = true
                                feedback = null
                                scope.launch {
                                    when (DeviceLink.pairClaim(claimInput)) {
                                        is ClaimResult.Paired -> {
                                            claimInput = ""
                                            pairCode = null
                                            feedback = pairedOkLabel
                                        }
                                        ClaimResult.InvalidCode -> feedback = invalidCodeLabel
                                        ClaimResult.Unsupported -> feedback = unsupportedLabel
                                        ClaimResult.Unreachable -> feedback = unreachableLabel
                                    }
                                    claiming = false
                                }
                            },
                            enabled = !claiming && claimInput.trim().length >= DeviceLink.PAIR_CODE_LENGTH,
                        ) {
                            if (claiming) {
                                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                            } else {
                                Icon(Icons.Rounded.Link, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(stringResource(R.string.device_link_link_button))
                            }
                        }
                    }

                    val msg = feedback ?: state.error
                    if (!msg.isNullOrBlank()) {
                        Text(
                            text = msg,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            }
        }

        item {
            SettingsGroup(header = stringResource(R.string.device_link_devices_section)) {
                if (peers.isEmpty()) {
                    SettingsRow(
                        icon = Icons.Rounded.Devices,
                        title = stringResource(R.string.device_link_no_peers),
                        enabled = false,
                    )
                } else {
                    peers.forEach { peer ->
                        val isPlayingHere = state.hostId == peer.userId && state.currentTrack != null
                        val presence = stringResource(
                            if (peer.isConnected) R.string.device_link_online else R.string.device_link_offline,
                        )
                        val actionHint = when {
                            isPlayingHere -> stringResource(R.string.device_link_play_here)
                            peer.isConnected -> stringResource(R.string.device_link_play_on)
                            else -> ""
                        }
                        val rowSubtitle = if (actionHint.isNotEmpty()) "$presence • $actionHint" else presence
                        SettingsRow(
                            icon = if (isPlayingHere) Icons.Rounded.PlayArrow else Icons.Rounded.Devices,
                            title = peer.username.ifBlank { peer.userId.take(8) },
                            subtitle = rowSubtitle,
                            badge = if (isPlayingHere) stringResource(R.string.device_link_playing_badge) else null,
                            onClick = if (peer.isConnected || isPlayingHere) {
                                {
                                    if (isPlayingHere) {
                                        DeviceLink.continueHere()
                                    } else {
                                        DeviceLink.playOn(peer.userId)
                                    }
                                }
                            } else {
                                null
                            },
                            trailing = {
                                IconButton(onClick = { DeviceLink.unlinkDevice(peer.userId) }) {
                                    Icon(
                                        imageVector = Icons.Rounded.DeleteOutline,
                                        contentDescription = stringResource(R.string.device_link_unlink_device),
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(20.dp),
                                    )
                                }
                            },
                        )
                    }
                }
            }
        }

        if (DeviceLink.isLinked || state.connection != LinkConnection.OFF) {
            item {
                SettingsGroup {
                    SettingsRow(
                        icon = Icons.Rounded.LinkOff,
                        title = stringResource(R.string.device_link_unlink_self),
                        subtitle = stringResource(R.string.device_link_unlink_self_subtitle),
                        onClick = {
                            pairCode = null
                            feedback = null
                            DeviceLink.unlinkSelf()
                        },
                    )
                }
            }
        }
    }

    if (showRenameDialog) {
        AlertDialog(
            onDismissRequest = { showRenameDialog = false },
            title = { Text(stringResource(R.string.device_link_rename_title)) },
            text = {
                OutlinedTextField(
                    value = renameDraft,
                    onValueChange = { renameDraft = it.take(48) },
                    label = { Text(stringResource(R.string.device_link_rename_hint)) },
                    singleLine = true,
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val trimmed = renameDraft.trim()
                        if (trimmed.isNotEmpty()) {
                            DeviceLink.renameDevice(trimmed)
                            deviceName = trimmed
                        }
                        showRenameDialog = false
                    },
                ) {
                    Text(stringResource(R.string.save))
                }
            },
            dismissButton = {
                TextButton(onClick = { showRenameDialog = false }) {
                    Text(stringResource(R.string.cancel))
                }
            },
        )
    }
}

@Composable
private fun SpotifyConnectDevicesScreen(
    contentPadding: PaddingValues,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val engineState by com.nocturne.music.spotifynative.SquareSpotifyEngine.state.collectAsStateWithLifecycle()
    val devices by com.nocturne.music.spotifynative.SquareSpotifyEngine.devices.collectAsStateWithLifecycle()
    val connected = engineState is com.nocturne.music.spotifynative.SquareSpotifyState.Connected

    LaunchedEffect(connected) {
        if (connected) com.nocturne.music.spotifynative.SquareSpotifyEngine.refreshDevices()
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = 16.dp,
            end = 16.dp,
            top = contentPadding.calculateTopPadding() + 12.dp,
            bottom = contentPadding.calculateBottomPadding() + 24.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = "Spotify Connect · Experimental",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = "Play Anywhere is paused while in Spotify mode. Transfer playback across your Spotify Connect devices.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        if (!connected) {
            item {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    tonalElevation = 2.dp,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        val statusLabel = when (val s = engineState) {
                            com.nocturne.music.spotifynative.SquareSpotifyState.Authorizing -> "Waiting for Spotify sign-in in browser..."
                            com.nocturne.music.spotifynative.SquareSpotifyState.Connecting -> "Connecting to Spotify..."
                            is com.nocturne.music.spotifynative.SquareSpotifyState.Failed -> "Connection failed: ${s.message}"
                            else -> "Not connected to Spotify"
                        }
                        Text(text = statusLabel, style = MaterialTheme.typography.bodyMedium)
                        Button(
                            onClick = { com.nocturne.music.spotifynative.SquareSpotifyEngine.signIn(context) },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text("Sign in to Spotify")
                        }
                    }
                }
            }
        } else {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Button(
                        onClick = {
                            scope.launch(kotlinx.coroutines.Dispatchers.IO) {
                                runCatching { com.nocturne.music.spotifynative.NativeBridge.takeOver() }
                                com.nocturne.music.spotifynative.SquareSpotifyEngine.refreshDevices()
                            }
                        },
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Play on This Phone")
                    }
                    OutlinedButton(
                        onClick = { com.nocturne.music.spotifynative.SquareSpotifyEngine.refreshDevices() },
                    ) {
                        Text("Refresh")
                    }
                }
            }

            if (devices.isEmpty()) {
                item {
                    Text(
                        text = "No Spotify Connect devices found yet. Tap Refresh or open Spotify on another device.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                items(devices.size) { index ->
                    val dev = devices[index]
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        tonalElevation = if (dev.isActive) 4.dp else 1.dp,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                modifier = Modifier.weight(1f),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Devices,
                                    contentDescription = null,
                                    tint = if (dev.isActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Column {
                                    Text(
                                        text = dev.name,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = if (dev.isActive) FontWeight.Bold else FontWeight.Medium,
                                    )
                                    Text(
                                        text = if (dev.isActive) "${dev.type} · Active" else dev.type,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                            if (!dev.isActive) {
                                TextButton(
                                    onClick = {
                                        scope.launch {
                                            val ok = com.nocturne.music.spotifynative.SquareSpotifyEngine.transferToDevice(dev.id)
                                            if (ok) {
                                                com.nocturne.music.spotifynative.SquareSpotifyEngine.refreshDevices()
                                                Toast.makeText(context, "Transferred to ${dev.name}", Toast.LENGTH_SHORT).show()
                                            }
                                        }
                                    },
                                ) {
                                    Text("Transfer")
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
