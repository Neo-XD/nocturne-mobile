// Ported from SimoHypers/limusic-android core/service/listenTogether/src/commonMain/.../DeviceLinkSession.kt at 6e7ec89 (GPL-3.0).
package com.nocturne.music.data.listentogether.limusic

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.CoroutineContext
import kotlin.time.Duration.Companion.seconds

/** What the send rule does with one playback message. */
enum class LinkSend { SENT, TAKEOVER, DROPPED }

/** Only the active player reports playback; another device may only take over by starting or resuming. */
fun linkSendRule(
    isPlayer: Boolean,
    action: String,
    playing: Boolean?,
): LinkSend =
    when {
        isPlayer -> LinkSend.SENT
        action == PlaybackActions.CHANGE_TRACK && playing == true -> LinkSend.SENT
        action == PlaybackActions.PLAY -> LinkSend.TAKEOVER
        else -> LinkSend.DROPPED
    }

enum class LinkConnection { OFF, CONNECTING, CONNECTED, UNSUPPORTED }

/** The link room as the server last described it; [lastUpdate] is server wall time in ms. */
data class LinkState(
    val connection: LinkConnection = LinkConnection.OFF,
    val selfId: String = "",
    val users: List<UserInfo> = emptyList(),
    val hostId: String = "",
    val currentTrack: TrackInfo? = null,
    val isPlaying: Boolean = false,
    val position: Long = 0L,
    val lastUpdate: Long = 0L,
    val volume: Float = 1f,
    val queue: List<TrackInfo> = emptyList(),
    /** The player's queue, shuffle and repeat, when another device plays and has sent them. */
    val status: LinkStatus? = null,
    /** Brief reconnect grace so a mobile-data blip doesn't flip the player view. */
    val reconnecting: Boolean = false,
    val error: String? = null,
) {
    val isPlayer: Boolean get() = hostId.isNotEmpty() && hostId == selfId
}

sealed interface LinkEvent {
    data object Joined : LinkEvent

    data class HostChanged(
        val hostId: String,
    ) : LinkEvent

    data object Kicked : LinkEvent

    /** A control from another device: for this device as the player, or [RemoteAction.TakeOver] while it isn't. */
    data class Remote(
        val action: RemoteAction,
    ) : LinkEvent

    /** A device-to-device sync message (`sync_hello`, `sync_theme`) from [from]. */
    data class Sync(
        val from: String,
        val action: RemoteAction,
    ) : LinkEvent

    /** Another linked device joined or reconnected to the link room. */
    data class PeerOnline(
        val userId: String,
    ) : LinkEvent
}

sealed interface ClaimResult {
    data class Paired(
        val secret: String,
    ) : ClaimResult

    data object InvalidCode : ClaimResult

    data object Unsupported : ClaimResult

    data object Unreachable : ClaimResult
}

sealed interface PairStartResult {
    data class Code(
        val code: String,
        val expiresInS: Int,
    ) : PairStartResult

    data object NotConnected : PairStartResult

    data object Unsupported : PairStartResult
}

/**
 * Protocol state machine for a device-link room over [ListenTogetherClient].
 * Knows nothing about the player; the app bridge publishes through [publish] and reacts to [events].
 */
class DeviceLinkSession(
    private val client: ListenTogetherClient,
    private val onServerOverride: (String) -> Unit = {},
    private val log: (String) -> Unit = {},
    dispatcher: CoroutineContext = Dispatchers.Default,
) : CoroutineScope {
    override val coroutineContext: CoroutineContext = SupervisorJob() + dispatcher

    private val _state = MutableStateFlow(LinkState())
    val state: StateFlow<LinkState> = _state.asStateFlow()

    private val _events = MutableSharedFlow<LinkEvent>(extraBufferCapacity = 16)
    val events: SharedFlow<LinkEvent> = _events.asSharedFlow()

    private var server = ""
    private var join: JoinLinkPayload? = null
    private var sentStatus: LinkStatus? = null
    private var claim: Pair<String, CompletableDeferred<ClaimResult>>? = null
    private var pairStartPending: CompletableDeferred<PairStartResult>? = null
    private var joinDeadline: Job? = null
    private var retry: Job? = null
    private var grace: Job? = null

    init {
        launch { client.events.collect { onEvent(it) } }
    }

    /** Join the link room on [server], or do nothing if already active for the same credentials. */
    fun open(
        server: String,
        secret: String,
        deviceId: String,
        name: String,
    ) {
        val payload = JoinLinkPayload(secret = secret, deviceId = deviceId, name = name)
        if (payload == join && this.server == server && _state.value.connection != LinkConnection.OFF) return
        if (this.server != server && client.isConnected) client.disconnect()
        this.server = server
        onServerOverride(server)
        join = payload
        _state.update { it.copy(connection = LinkConnection.CONNECTING, selfId = deviceId, error = null) }
        if (client.isConnected) sendJoin() else client.connect()
    }

    /** Close the socket while keeping this device listed as offline in the link room. */
    fun close() {
        join = null
        grace?.cancel()
        retry?.cancel()
        joinDeadline?.cancel()
        pairStartPending?.cancel()
        pairStartPending = null
        client.disconnect()
        _state.value = LinkState()
    }

    /** Restore the last known room snapshot for up to [RECONNECT_GRACE] on cold start. */
    fun restore(last: LinkState) {
        if (_state.value.connection == LinkConnection.CONNECTED) return
        _state.update {
            it.copy(
                selfId = it.selfId.ifEmpty { last.selfId },
                users = last.users,
                hostId = last.hostId,
                currentTrack = last.currentTrack,
                isPlaying = last.isPlaying,
                position = last.position,
                lastUpdate = last.lastUpdate,
                volume = last.volume,
                queue = last.queue,
                reconnecting = true,
            )
        }
        grace?.cancel()
        grace =
            launch {
                delay(RECONNECT_GRACE)
                _state.update { it.copy(reconnecting = false) }
            }
    }

    /** Leave the link room permanently (unlink this device). */
    fun leave() {
        launch {
            client.send(MessageTypes.LEAVE_ROOM, LeaveRoomPayload())
            close()
        }
    }

    /** Ask the relay for a short-lived 6-char pairing code while already joined to a link room. */
    suspend fun pairStart(): PairStartResult {
        if (_state.value.connection != LinkConnection.CONNECTED || !client.isConnected) {
            return PairStartResult.NotConnected
        }
        val deferred = CompletableDeferred<PairStartResult>()
        pairStartPending?.cancel()
        pairStartPending = deferred
        client.send(MessageTypes.PAIR_START, null)
        val result = withTimeoutOrNull(REPLY_TIMEOUT) { deferred.await() } ?: PairStartResult.Unsupported
        pairStartPending = null
        return result
    }

    /** Trade a 6-char pairing code for a link secret on a fresh socket. */
    suspend fun claim(
        server: String,
        code: String,
    ): ClaimResult {
        if (join != null || client.isConnected) close()
        this.server = server
        onServerOverride(server)
        val result = CompletableDeferred<ClaimResult>()
        claim = code to result
        client.connect()
        val answer =
            withTimeoutOrNull(CLAIM_TIMEOUT) { result.await() }
                ?: if (client.isConnected) ClaimResult.Unsupported else ClaimResult.Unreachable
        claim = null
        if (answer !is ClaimResult.Paired) client.disconnect()
        return answer
    }

    /** Sends a playback change through [linkSendRule]; a [LinkSend.TAKEOVER] tells the caller to send change_track. */
    fun publish(p: PlaybackActionPayload): LinkSend {
        val s = _state.value
        if (s.connection != LinkConnection.CONNECTED) return LinkSend.DROPPED
        val decision = linkSendRule(s.isPlayer, p.action, p.playing)
        if (decision == LinkSend.SENT) {
            launch { client.send(MessageTypes.PLAYBACK_ACTION, p) }
            if (p.action == PlaybackActions.CHANGE_TRACK && p.playing == true) {
                _state.update { it.copy(hostId = it.selfId) }
            }
            _state.update { it.applied(p, client.serverNow() ?: 0L) }
        }
        return decision
    }

    /** Publishes this device's queue/shuffle/repeat while it is the active player. */
    fun publishStatus(status: LinkStatus) {
        val s = _state.value
        if (s.connection != LinkConnection.CONNECTED || !s.isPlayer || status == sentStatus) return
        sentStatus = status
        launch { client.send(MessageTypes.LINK_STATUS, LinkStatusPayload(status)) }
    }

    /** Sends a remote control action to the active player, or to [to] when targeting a specific device. */
    fun remote(
        action: RemoteAction,
        to: String? = null,
    ) {
        launch { client.send(MessageTypes.REMOTE, RemotePayload(action, to = to)) }
    }

    fun unlink(deviceId: String) {
        launch { client.send(MessageTypes.KICK_USER, KickUserPayload(userId = deviceId)) }
        _state.update { s -> s.copy(users = s.users.filter { it.userId != deviceId }) }
    }

    fun positionNow(): Long {
        val s = _state.value
        return client.positionAt(s.position, s.lastUpdate, s.isPlaying)
    }

    fun serverNow(): Long? = client.serverNow()

    private fun sendJoin() {
        val payload = join ?: return
        launch { client.send(MessageTypes.JOIN_LINK, payload) }
        joinDeadline?.cancel()
        joinDeadline =
            launch {
                delay(REPLY_TIMEOUT)
                if (_state.value.connection != LinkConnection.CONNECTED) {
                    log("The server doesn't answer join_link")
                    join = null
                    client.disconnect()
                    _state.update { it.copy(connection = LinkConnection.UNSUPPORTED) }
                }
            }
    }

    private suspend fun onEvent(event: ListenTogetherEvent) {
        when (event) {
            is ListenTogetherEvent.Connected -> {
                val pending = claim
                if (pending != null) {
                    client.send(MessageTypes.PAIR_CLAIM, PairClaimPayload(pending.first))
                } else {
                    sendJoin()
                }
            }
            is ListenTogetherEvent.Disconnected -> {
                if (join == null) return
                _state.update {
                    it.copy(
                        connection = LinkConnection.CONNECTING,
                        reconnecting = it.connection == LinkConnection.CONNECTED || it.reconnecting,
                    )
                }
                if (grace?.isActive != true) {
                    grace =
                        launch {
                            delay(RECONNECT_GRACE)
                            _state.update { it.copy(reconnecting = false) }
                        }
                }
                if (!event.willRetry) {
                    retry?.cancel()
                    retry =
                        launch {
                            delay(RETRY_AFTER)
                            if (join != null) client.connect()
                        }
                }
            }
            is ListenTogetherEvent.Message -> onMessage(event.type, event.payload)
        }
    }

    private suspend fun onMessage(
        type: String,
        payload: Any?,
    ) {
        when (type) {
            MessageTypes.LINK_JOINED -> {
                val joined = payload as? LinkJoinedPayload ?: return
                val room = joined.state
                joinDeadline?.cancel()
                sentStatus = null
                _state.update {
                    it.copy(
                        connection = LinkConnection.CONNECTED,
                        users = room.users,
                        hostId = room.hostId,
                        currentTrack = room.currentTrack,
                        isPlaying = room.isPlaying,
                        position = room.position,
                        lastUpdate = room.lastUpdate,
                        volume = room.volume,
                        queue = room.queue,
                        status = joined.status,
                        reconnecting = false,
                        error = null,
                    )
                }
                grace?.cancel()
                _events.emit(LinkEvent.Joined)
            }
            MessageTypes.PAIR_CODE ->
                (payload as? PairCodePayload)?.let {
                    pairStartPending?.complete(PairStartResult.Code(it.code, it.expiresInS))
                }
            MessageTypes.PAIRED ->
                (payload as? PairedPayload)?.let { claim?.second?.complete(ClaimResult.Paired(it.secret)) }
            MessageTypes.USER_JOINED -> {
                val p = payload as? UserJoinedPayload ?: return
                val user = UserInfo(userId = p.userId, username = p.username, isConnected = true)
                _state.update { s -> s.copy(users = s.users.filter { it.userId != p.userId } + user) }
                _events.emit(LinkEvent.PeerOnline(p.userId))
            }
            MessageTypes.USER_LEFT -> {
                val id = (payload as? UserLeftPayload)?.userId ?: return
                _state.update { s ->
                    val wasHost = s.hostId == id
                    s.copy(
                        users = s.users.filter { it.userId != id },
                        hostId = if (wasHost) "" else s.hostId,
                        isPlaying = if (wasHost) false else s.isPlaying,
                    )
                }
            }
            MessageTypes.USER_DISCONNECTED -> setOnline((payload as? UserDisconnectedPayload)?.userId, false)
            MessageTypes.USER_RECONNECTED -> {
                val id = (payload as? UserReconnectedPayload)?.userId
                setOnline(id, true)
                if (id != null) _events.emit(LinkEvent.PeerOnline(id))
            }
            MessageTypes.HOST_CHANGED -> {
                val id = (payload as? HostChangedPayload)?.newHostId ?: return
                sentStatus = null
                _state.update { s ->
                    s.copy(hostId = id, users = s.users.map { it.copy(isHost = it.userId == id) }, status = null)
                }
                _events.emit(LinkEvent.HostChanged(id))
            }
            MessageTypes.LINK_STATUS ->
                (payload as? LinkStatusPayload)?.let { p -> _state.update { it.copy(status = p.status) } }
            MessageTypes.REMOTE -> {
                val p = payload as? RemotePayload ?: return
                val action = p.action
                when (action) {
                    is RemoteAction.SyncHello, is RemoteAction.SyncTheme, is RemoteAction.SyncFolders ->
                        _events.emit(LinkEvent.Sync(p.from, action))
                    else ->
                        // TakeOver is only for non-players; all other controls are only for the active player.
                        if ((action == RemoteAction.TakeOver) != _state.value.isPlayer) _events.emit(LinkEvent.Remote(action))
                }
            }
            MessageTypes.SYNC_PLAYBACK -> {
                val p = payload as? PlaybackActionPayload ?: return
                _state.update { it.applied(p, client.serverNow() ?: 0L) }
            }
            MessageTypes.KICKED -> {
                close()
                _events.emit(LinkEvent.Kicked)
            }
            MessageTypes.ERROR -> {
                val e = payload as? ErrorPayload ?: return
                when (e.code) {
                    "pair_code_invalid" -> claim?.second?.complete(ClaimResult.InvalidCode)
                    "bad_secret", "room_full", "server_full" -> {
                        join = null
                        client.disconnect()
                        _state.update { it.copy(connection = LinkConnection.OFF, error = e.message) }
                    }
                }
            }
        }
    }

    private fun setOnline(
        id: String?,
        online: Boolean,
    ) {
        if (id == null) return
        _state.update { s -> s.copy(users = s.users.map { if (it.userId == id) it.copy(isConnected = online) else it }) }
    }

    private companion object {
        val REPLY_TIMEOUT = 5.seconds
        val CLAIM_TIMEOUT = 10.seconds
        val RETRY_AFTER = 30.seconds
        val RECONNECT_GRACE = 10.seconds
    }
}

/** One playback change folded into the room the way the server does it. */
internal fun LinkState.applied(
    p: PlaybackActionPayload,
    now: Long,
): LinkState =
    when (p.action) {
        PlaybackActions.PLAY -> copy(isPlaying = true, position = p.position, lastUpdate = now)
        PlaybackActions.PAUSE -> copy(isPlaying = false, position = p.position, lastUpdate = now)
        PlaybackActions.SEEK -> copy(position = p.position, lastUpdate = now)
        PlaybackActions.CHANGE_TRACK ->
            copy(
                currentTrack = p.trackInfo,
                position = p.position,
                isPlaying = p.playing == true,
                lastUpdate = now,
                queue = p.queue,
            )
        PlaybackActions.SYNC_QUEUE -> copy(queue = p.queue)
        PlaybackActions.SET_VOLUME -> copy(volume = p.volume)
        else -> this
    }
