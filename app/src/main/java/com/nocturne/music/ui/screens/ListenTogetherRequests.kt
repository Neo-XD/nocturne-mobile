package com.nocturne.music.ui.screens

import androidx.compose.foundation.layout.Row
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.res.stringResource
import com.nocturne.music.R
import com.nocturne.music.data.listentogether.ListenTogether
import com.nocturne.music.data.listentogether.limusic.PendingJoin
import com.nocturne.music.data.listentogether.limusic.PendingSuggestion
import com.nocturne.music.ui.icons.SfIcons

/**
 * What the host has to answer: people waiting to be let in, and tracks guests asked for.
 *
 * Above the member list because nothing happens for those people until the host taps, and a
 * request buried under the room's details reads as a join that silently hangs.
 */
@Composable
internal fun HostRequests(state: ListenTogether.State) {
    if (!state.isHost) return
    if (state.joinRequests.isNotEmpty()) {
        SettingsGroup(header = stringResource(R.string.listen_together_join_requests)) {
            state.joinRequests.forEachIndexed { index, request ->
                if (index > 0) RowDivider()
                JoinRequestRow(request)
            }
        }
    }
    if (state.suggestions.isNotEmpty()) {
        SettingsGroup(header = stringResource(R.string.listen_together_suggestions)) {
            state.suggestions.forEachIndexed { index, suggestion ->
                if (index > 0) RowDivider()
                SuggestionRow(suggestion)
            }
        }
    }
}

@Composable
private fun JoinRequestRow(request: PendingJoin) {
    SettingsRow(
        icon = SfIcons.Person,
        title = request.username,
        subtitle = stringResource(R.string.listen_together_wants_to_join),
        trailing = {
            AnswerButtons(
                onApprove = { ListenTogether.approveJoin(request.userId) },
                onReject = { ListenTogether.rejectJoin(request.userId) },
                approveLabel = stringResource(R.string.listen_together_let_in),
            )
        },
    )
}

@Composable
private fun SuggestionRow(suggestion: PendingSuggestion) {
    val track = suggestion.track
    SettingsRow(
        icon = SfIcons.MusicNote,
        title = track.title.ifBlank { track.id },
        subtitle = stringResource(R.string.listen_together_suggested_by, track.artist, suggestion.fromUsername),
        trailing = {
            AnswerButtons(
                onApprove = { ListenTogether.approveSuggestion(suggestion.suggestionId) },
                onReject = { ListenTogether.rejectSuggestion(suggestion.suggestionId) },
                approveLabel = stringResource(R.string.listen_together_add),
            )
        },
    )
}

@Composable
private fun AnswerButtons(onApprove: () -> Unit, onReject: () -> Unit, approveLabel: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        TextButton(onClick = onReject) {
            Text(stringResource(R.string.listen_together_decline), color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        TextButton(onClick = onApprove) {
            Text(approveLabel, color = MaterialTheme.colorScheme.primary)
        }
    }
}
