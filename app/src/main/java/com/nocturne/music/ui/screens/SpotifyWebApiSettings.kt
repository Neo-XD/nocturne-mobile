package com.nocturne.music.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.annotation.StringRes
import androidx.core.text.htmlEncode
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nocturne.music.R
import com.nocturne.music.data.spotify.CallbackPage
import com.nocturne.music.data.spotify.SPOTIFY_REDIRECT_URI
import com.nocturne.music.data.spotify.SpotifyAuth
import com.nocturne.music.data.spotify.SpotifyAuthFailure
import com.nocturne.music.data.spotify.SpotifyAuthState
import com.nocturne.music.sharedui.resources.Res
import com.nocturne.music.sharedui.resources.spotify_logo
import com.nocturne.music.spotifynative.SquareSpotifyEngine
import com.nocturne.music.spotifynative.SquareSpotifyState
import org.jetbrains.compose.resources.painterResource

@Composable
internal fun SpotifyWebApiGroup() {
    val context = LocalContext.current
    val nativeState by SquareSpotifyEngine.state.collectAsStateWithLifecycle()
    val nativeDevices by SquareSpotifyEngine.devices.collectAsStateWithLifecycle()
    val authState by SpotifyAuth.state.collectAsStateWithLifecycle()
    var showClientIdDialog by remember { mutableStateOf(false) }

    SettingsGroup(
        header = "Spotify Native Engine",
        footer = "Sign in directly with your Spotify account (no developer app needed) for native Spotify Connect, scrobbling, and library access.",
    ) {
        SettingsRow(
            iconPainter = painterResource(Res.drawable.spotify_logo),
            title = "Quick Sign In",
            subtitle = when (val s = nativeState) {
                SquareSpotifyState.SignedOut -> "Not signed in — tap to connect"
                SquareSpotifyState.Authorizing -> "Waiting for Spotify in browser..."
                SquareSpotifyState.Connecting -> "Connecting to Spotify..."
                is SquareSpotifyState.Connected -> {
                    val devCount = nativeDevices.size
                    if (devCount > 0) "Connected as ${s.username} ($devCount Connect devices)"
                    else "Connected as ${s.username}"
                }
                is SquareSpotifyState.Failed -> "Failed: ${s.message}"
            },
            onClick = if (nativeState is SquareSpotifyState.Connected) {
                { SquareSpotifyEngine.refreshDevices() }
            } else {
                { SquareSpotifyEngine.signIn(context) }
            },
        )
        if (nativeState is SquareSpotifyState.Connected) {
            RowDivider()
            DestructiveRow(
                label = "Disconnect Spotify Engine",
                onClick = SquareSpotifyEngine::signOut,
            )
        }
    }

    SettingsGroup(
        header = stringResource(R.string.spotify_web_api),
        footer = stringResource(R.string.spotify_web_api_footer),
    ) {
        SettingsRow(
            iconPainter = painterResource(Res.drawable.spotify_logo),
            title = stringResource(R.string.spotify_web_api_account),
            subtitle = if (authState is SpotifyAuthState.Failed) null else accountSubtitle(authState),
            subtitleContent = (authState as? SpotifyAuthState.Failed)?.let { failed ->
                { ErrorSubtitle(failed.reason) }
            },
            onClick = if (authState is SpotifyAuthState.SignedIn) {
                null
            } else {
                {
                    if (authState is SpotifyAuthState.Failed) SpotifyAuth.dismissFailure()
                    showClientIdDialog = true
                }
            },
        )
        if (authState is SpotifyAuthState.SignedIn) {
            RowDivider()
            DestructiveRow(
                label = stringResource(R.string.spotify_web_api_sign_out),
                onClick = SpotifyAuth::signOut,
            )
        }
    }

    if (showClientIdDialog) {
        SpotifyClientIdDialog(onDismiss = { showClientIdDialog = false })
    }
}

@Composable
private fun accountSubtitle(state: SpotifyAuthState): String = when (state) {
    SpotifyAuthState.SignedOut -> stringResource(R.string.spotify_web_api_signed_out)
    SpotifyAuthState.Authorizing -> stringResource(R.string.spotify_web_api_waiting)
    is SpotifyAuthState.SignedIn -> state.displayName?.let {
        stringResource(R.string.spotify_web_api_signed_in_as, it)
    } ?: stringResource(R.string.connected)
    is SpotifyAuthState.Failed -> stringResource(failureMessageRes(state.reason))
}

@Composable
private fun ErrorSubtitle(reason: SpotifyAuthFailure) {
    Text(
        text = stringResource(failureMessageRes(reason)),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.error,
        maxLines = 5,
    )
}

@Composable
private fun SpotifyClientIdDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    var clientIdInput by remember { mutableStateOf(SpotifyAuth.savedClientId) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.spotify_web_api_dialog_title)) },
        text = {
            ClientIdDialogContent(
                clientId = clientIdInput,
                onClientIdChange = { clientIdInput = it },
                onCopyRedirectUri = { copyRedirectUri(context) },
            )
        },
        confirmButton = {
            TextButton(
                onClick = {
                    SpotifyAuth.signIn(context, clientIdInput.trim(), callbackPage(context))
                    onDismiss()
                },
                enabled = clientIdInput.trim().isNotEmpty(),
            ) {
                Text(stringResource(R.string.sign_in))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.cancel))
            }
        },
    )
}

@Composable
private fun ClientIdDialogContent(
    clientId: String,
    onClientIdChange: (String) -> Unit,
    onCopyRedirectUri: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = stringResource(R.string.spotify_web_api_help),
            style = MaterialTheme.typography.bodyMedium,
        )
        Text(
            text = SPOTIFY_REDIRECT_URI,
            style = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
        )
        TextButton(onClick = onCopyRedirectUri) {
            Text(stringResource(R.string.spotify_copy_redirect_uri))
        }
        OutlinedTextField(
            value = clientId,
            onValueChange = onClientIdChange,
            label = { Text(stringResource(R.string.spotify_client_id)) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

private fun copyRedirectUri(context: Context) {
    val clipboard = context.getSystemService(ClipboardManager::class.java)
    clipboard?.setPrimaryClip(ClipData.newPlainText("redirect_uri", SPOTIFY_REDIRECT_URI))
}

@StringRes
private fun failureMessageRes(reason: SpotifyAuthFailure): Int = when (reason) {
    SpotifyAuthFailure.DENIED -> R.string.spotify_error_denied
    SpotifyAuthFailure.STATE_MISMATCH -> R.string.spotify_error_state
    SpotifyAuthFailure.TIMEOUT -> R.string.spotify_error_timeout
    SpotifyAuthFailure.PORT_IN_USE -> R.string.spotify_error_port
    SpotifyAuthFailure.NO_BROWSER -> R.string.spotify_error_no_browser
    SpotifyAuthFailure.NOT_ALLOWLISTED -> R.string.spotify_error_not_allowlisted
    SpotifyAuthFailure.REJECTED -> R.string.spotify_error_rejected
    SpotifyAuthFailure.NETWORK -> R.string.spotify_error_network
}

private fun callbackPage(context: Context): CallbackPage = CallbackPage(
    successHtml = buildCallbackHtml(context.getString(R.string.spotify_callback_success)),
    failureHtml = buildCallbackHtml(context.getString(R.string.spotify_callback_failure)),
)

private fun buildCallbackHtml(message: String): String {
    val safe = message.htmlEncode()
    return """<!doctype html><html><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1"></head><body style="font-family:sans-serif;padding:24px;text-align:center"><p>$safe</p></body></html>"""
}
