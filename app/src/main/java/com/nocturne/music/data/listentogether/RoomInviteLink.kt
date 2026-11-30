package com.nocturne.music.data.listentogether

import android.content.Intent
import com.nocturne.music.data.listentogether.limusic.RoomInvite
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** A room to join: its code, and the relay it is on when the invite named one (as `wss://host/ws`). */
data class ParsedRoomInvite(
    val code: String,
    val serverUrl: String? = null,
)

/** Relays a room invite from [com.nocturne.music.MainActivity] (a `limusic://listen` link) to Compose. */
object RoomInviteLink {

    private const val EXTRA_CONSUMED = "nocturne.roomInviteConsumed"

    private val _pending = MutableStateFlow<ParsedRoomInvite?>(null)
    val pending: StateFlow<ParsedRoomInvite?> = _pending.asStateFlow()

    /** Reads a room link from a cold launch or a new intent on the existing task. */
    fun consume(intent: Intent?): Boolean {
        if (
            intent == null ||
            intent.action != Intent.ACTION_VIEW ||
            intent.getBooleanExtra(EXTRA_CONSUMED, false)
        ) return false

        val link = intent.dataString ?: return false
        val invite = RoomInvite.inviteOfLink(link)?.let(::parseInvite) ?: return false
        intent.putExtra(EXTRA_CONSUMED, true)
        _pending.value = invite
        return true
    }

    fun handled() {
        _pending.value = null
    }

    /**
     * A room from pasted text: a room link, `CODE@host`, a bare `CODE`, or a whole share message
     * holding one of those. Null when there is no room in it.
     */
    fun parseInvite(text: String?): ParsedRoomInvite? {
        val trimmed = text?.trim().orEmpty()
        if (trimmed.isEmpty()) return null
        val tokens = trimmed.split(Regex("\\s+")).map { it.trimEnd('.', ',', ';', ')') }
        // A link is the most specific thing a message can hold, then an invite naming its server.
        val invite = tokens.firstNotNullOfOrNull(RoomInvite::inviteOfLink)
            ?: tokens.firstOrNull { '@' in it && RoomInvite.parseInvite(it) != null }
            ?: tokens.singleOrNull()
            ?: return null
        val (server, code) = RoomInvite.parseInvite(invite) ?: return null
        return ParsedRoomInvite(code = code, serverUrl = server.ifEmpty { null })
    }
}
