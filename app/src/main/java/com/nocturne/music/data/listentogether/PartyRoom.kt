package com.nocturne.music.data.listentogether

import com.nocturne.music.data.listentogether.limusic.ConnectionState
import com.nocturne.music.data.listentogether.limusic.ListenTogetherState
import com.nocturne.music.data.listentogether.limusic.RoomMember
import com.nocturne.music.data.listentogether.limusic.TrackInfo

/** This app's own relays, tried in order: Render's own address first, the custom domain if it can't be reached. */
val RELAY_URLS: List<String> = listOf(
    "wss://nocturne-relay.onrender.com/ws",
    "wss://sync.amritesh.net/ws",
)

/**
 * The servers a connection tries. A server someone chose (an invite's host, or one set in
 * settings) is the only one tried, since a room lives on exactly one relay; a build-time server
 * replaces the list, so a dev build never falls through to production.
 */
fun relayUrls(chosen: String, buildDefault: String): List<String> = when {
    chosen.isNotBlank() -> listOf(webSocketUrl(chosen))
    buildDefault.isNotBlank() -> listOf(webSocketUrl(buildDefault))
    else -> RELAY_URLS
}

/** The WebSocket address for a server base: http(s) becomes ws(s), and a bare host gets Limusic's `/ws`. */
fun webSocketUrl(base: String): String {
    val trimmed = base.trim().trimEnd('/')
    val withScheme = when {
        trimmed.startsWith("https://", ignoreCase = true) -> "wss://" + trimmed.substring("https://".length)
        trimmed.startsWith("http://", ignoreCase = true) -> "ws://" + trimmed.substring("http://".length)
        trimmed.startsWith("wss://", ignoreCase = true) || trimmed.startsWith("ws://", ignoreCase = true) -> trimmed
        else -> "wss://$trimmed"
    }
    val path = withScheme.substringAfter("://").substringAfter('/', "")
    return if (path.isEmpty()) "$withScheme/ws" else withScheme
}

fun TrackInfo.toPartyTrack(): PartyTrack = PartyTrack(
    videoId = id,
    title = title,
    artist = artist,
    thumbnailUrl = thumbnail.ifBlank { null },
    durationMs = duration.takeIf { it > 0L },
)

fun PartyTrack.toTrackInfo(): TrackInfo = TrackInfo(
    id = videoId,
    title = title,
    artist = artist,
    duration = durationMs ?: 0L,
    thumbnail = thumbnailUrl.orEmpty(),
)

fun RoomMember.toPartyMember(): PartyMember = PartyMember(
    memberId = userId,
    userId = userId,
    displayName = username,
    isHost = isHost,
    connected = isConnected,
)

fun ConnectionState.toConnection(): ListenTogether.Connection = when (this) {
    is ConnectionState.Connected -> ListenTogether.Connection.LIVE
    ConnectionState.Connecting -> ListenTogether.Connection.CONNECTING
    ConnectionState.Disconnected, is ConnectionState.Failed -> ListenTogether.Connection.OFFLINE
}

/**
 * The app's party state after the room moved from [previous] to [room].
 *
 * A guest takes playback and queue from the room, with a seq bumped on every change so
 * `PartySync` sees each one. The host keeps what it last sent, because the relay never echoes
 * the host's own commands back to it. [serverNow] anchors a position the relay sent without a
 * time, so it still advances from the moment it arrived.
 */
/** Sentinel volume carried on Limusic playback frames to advertise open guest control to Nocturne peers. */
internal const val OPEN_CONTROL_VOLUME = 0.5f

/** Prefix for guest-to-host control messages carried over the relay's suggest channel. */
internal const val GUEST_CONTROL_PREFIX = "__nocturne_ctrl__:"

internal fun isOpenControlVolume(volume: Float): Boolean = volume in 0.49f..0.51f

fun reduceRoom(
    current: ListenTogether.State,
    previous: ListenTogetherState,
    room: ListenTogetherState,
    serverNow: Long?,
    hostAutoplay: Boolean,
): ListenTogether.State {
    val hostOnly = when {
        !room.inRoom -> false
        room.isHost -> if (!previous.inRoom) false else current.hostOnlyControl
        else -> !isOpenControlVolume(room.volume)
    }
    val base = current.copy(
        code = room.roomCode,
        you = room.members.firstOrNull { it.userId == room.selfUserId }?.toPartyMember(),
        members = room.members.map { it.toPartyMember() },
        hostOnlyControl = hostOnly,
        connection = room.connection.toConnection(),
        clockSynced = room.isConnected,
        error = room.error,
        isHost = room.isHost,
        joinRequests = room.joinRequests,
        suggestions = room.suggestions.filterNot { it.track.id.startsWith(GUEST_CONTROL_PREFIX) },
        pendingJoinCode = room.pendingJoinCode,
    )
    if (!room.inRoom) {
        if (!previous.inRoom) return base
        // Seqs keep climbing across rooms, so a seq PartySync already aligned to can never come back.
        return base.copy(
            playback = PartyPlayback(seq = current.playback.seq + 1, queueSeq = current.queue.seq + 1),
            queue = PartyQueue(seq = current.queue.seq + 1),
        )
    }
    if (room.isHost && previous.inRoom) {
        val becameHost = !previous.isHost
        return if (becameHost) base.copy(playback = base.playback.copy(autoplayEnabled = hostAutoplay)) else base
    }

    val entered = !previous.inRoom
    val queue = if (entered || room.queue != previous.queue) {
        PartyQueue(seq = current.queue.seq + 1, items = room.queue.map { it.toPartyTrack() })
    } else {
        current.queue
    }
    val trackId = room.currentTrack?.id?.takeIf { it.isNotBlank() }
    val index = queue.items.indexOfFirst { it.videoId == trackId }
    val indexedQueue = queue.copy(index = index)
    val moved = entered ||
        room.currentTrack != previous.currentTrack ||
        room.isPlaying != previous.isPlaying ||
        room.position != previous.position ||
        room.lastActionServerTime != previous.lastActionServerTime
    val playback = if (moved) {
        PartyPlayback(
            seq = current.playback.seq + 1,
            track = room.currentTrack?.takeIf { trackId != null }?.toPartyTrack(),
            isPlaying = room.isPlaying,
            positionMs = room.position,
            anchorMs = room.lastActionServerTime.takeIf { it > 0L } ?: serverNow ?: 0L,
            effectivePositionMs = room.position,
            autoplayEnabled = room.isHost && hostAutoplay,
        )
    } else {
        current.playback
    }
    return base.copy(
        playback = playback.copy(queueSeq = indexedQueue.seq, queueIndex = index),
        queue = indexedQueue,
    )
}

/** [items] with the row at [from] moved to [to], or null when the indexes or [videoId] don't match it. */
fun movedQueue(items: List<PartyTrack>, from: Int, to: Int, videoId: String?): List<PartyTrack>? {
    if (from !in items.indices || to !in items.indices || from == to) return null
    if (videoId != null && items[from].videoId != videoId) return null
    return items.toMutableList().apply { add(to, removeAt(from)) }
}

/** Where the playing row sits after a move from [from] to [to]. */
fun indexAfterMove(index: Int, from: Int, to: Int): Int = when {
    index == from -> to
    from < index && index <= to -> index - 1
    to <= index && index < from -> index + 1
    else -> index
}
