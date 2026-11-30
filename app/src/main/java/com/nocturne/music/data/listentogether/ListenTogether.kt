package com.nocturne.music.data.listentogether

import android.content.Context
import android.content.SharedPreferences
import android.net.ConnectivityManager
import android.net.Network
import android.os.SystemClock
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import com.nocturne.music.BuildConfig
import com.nocturne.music.NocturneApplication
import com.nocturne.music.data.DebugLog as Log
import com.nocturne.music.data.listentogether.limusic.ConnectionState
import com.nocturne.music.data.listentogether.limusic.HostChangedPayload
import com.nocturne.music.data.listentogether.limusic.ListenTogetherClient
import com.nocturne.music.data.listentogether.limusic.ListenTogetherEvent
import com.nocturne.music.data.listentogether.limusic.ListenTogetherSession
import com.nocturne.music.data.listentogether.limusic.ListenTogetherState
import com.nocturne.music.data.listentogether.limusic.MessageTypes
import com.nocturne.music.data.listentogether.limusic.PendingJoin
import com.nocturne.music.data.listentogether.limusic.PendingSuggestion
import com.nocturne.music.data.listentogether.limusic.PlaybackActionPayload
import com.nocturne.music.data.listentogether.limusic.PlaybackActions
import com.nocturne.music.data.listentogether.limusic.RoomInvite
import com.nocturne.music.data.listentogether.limusic.SuggestionReceivedPayload
import com.nocturne.music.data.listentogether.limusic.TrackInfo
import com.nocturne.music.data.listentogether.limusic.UserJoinedPayload
import com.nocturne.music.data.listentogether.limusic.UserLeftPayload
import com.nocturne.music.data.settings.AppSettings
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.websocket.WebSocketException
import io.ktor.client.plugins.websocket.WebSockets
import io.ktor.client.plugins.websocket.webSocketSession
import io.ktor.websocket.close
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.updateAndGet
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import java.io.IOException
import java.net.URI
import java.util.concurrent.TimeUnit

sealed interface ServerUrlError {
    data object Whitespace : ServerUrlError
    data object InvalidScheme : ServerUrlError
    data object InvalidHost : ServerUrlError
    data object InvalidPort : ServerUrlError
    data object InvalidPath : ServerUrlError
    data object HasPath : ServerUrlError
    data object HasQuery : ServerUrlError
    data object HasFragment : ServerUrlError
    data object Malformed : ServerUrlError
}

sealed interface ServerUrlValidationResult {
    data class Valid(val normalizedUrl: String) : ServerUrlValidationResult
    data class Invalid(val error: ServerUrlError) : ServerUrlValidationResult
}

/** Whether a relay answers: health is "can a WebSocket open", since the relay has no HTTP endpoint. */
sealed interface ServerConnectionState {
    data object Checking : ServerConnectionState
    data class DefaultOnline(val latencyMs: Long) : ServerConnectionState
    data class CustomOnline(val latencyMs: Long) : ServerConnectionState
    data object Offline : ServerConnectionState
}

data class ProbeResult(val isOnline: Boolean, val latencyMs: Long = 0L)

val ServerConnectionState.latencyMs: Long?
    get() = when (this) {
        is ServerConnectionState.DefaultOnline -> latencyMs
        is ServerConnectionState.CustomOnline -> latencyMs
        ServerConnectionState.Checking, ServerConnectionState.Offline -> null
    }

/**
 * Listen together: a host-led room on a Limusic relay, shared with Limusic's own clients.
 *
 * An adapter over one [ListenTogetherSession], keeping the surface the player and the screens
 * were built against. It does **not** touch the player: [PartySync][com.nocturne.music.playback.PartySync]
 * binds [state] and [partyPositionMs] to Media3 from the playback service.
 *
 * ## Host-led
 *
 * Only the host drives playback. Its controls go out as Limusic `playback` frames and are applied
 * to [state] here at once, because the relay never echoes a host's own command. A guest follows
 * `sync_playback` / `sync_state`; its controls are locked ([State.controlsLocked]) and adding to
 * the queue becomes a suggestion the host approves.
 *
 * ## Staying in the room
 *
 * The client reconnects on its own and resumes the seat with the session token the relay handed
 * out, so a tunnel or a network switch is invisible to everyone else. Closing the app ends it:
 * the token lives in memory only.
 */
object ListenTogether {

    enum class Connection { OFFLINE, CONNECTING, LIVE }

    data class State(
        val code: String? = null,
        val you: PartyMember? = null,
        val members: List<PartyMember> = emptyList(),
        val maxMembers: Int = MAX_ROOM_MEMBERS,
        /** @see controlsLocked */
        val hostOnlyControl: Boolean = false,
        val playback: PartyPlayback = PartyPlayback(),
        val queue: PartyQueue = PartyQueue(),
        val connection: Connection = Connection.OFFLINE,
        /** False until a socket has opened; the relay's times can't be read before that. */
        val clockSynced: Boolean = false,
        /** How long the socket took to open, the nearest thing to a round trip this relay offers. */
        val roundTripMs: Long = 0,
        /** The last thing that went wrong, for the screen to show. */
        val error: String? = null,
        val isHost: Boolean = false,
        /** Host only: people waiting to be let in. */
        val joinRequests: List<PendingJoin> = emptyList(),
        /** Host only: tracks guests asked for. */
        val suggestions: List<PendingSuggestion> = emptyList(),
        /** The code asked to join while the host has not answered yet. */
        val pendingJoinCode: String? = null,
    ) {
        val inParty: Boolean get() = code != null
        val isFull: Boolean get() = members.size >= maxMembers

        /**
         * Whether this device may not drive the music: every guest in a room.
         *
         * Host is reassigned when a host leaves or hands over, so this can go false under a
         * listener mid-room. Everything reading it has to follow.
         */
        val controlsLocked: Boolean
            get() = inParty && hostOnlyControl && !isHost
    }

    /** A refusal this side can explain: a bad code, a recent kick, a host who never answered. */
    class PartyException(val code: String, message: String) : Exception(message)

    private val json = Json { ignoreUnknownKeys = true }

    private val http = HttpClient(OkHttp) {
        engine {
            config {
                // Not the shared [Http.client]: its read timeout would take down a socket that is
                // merely quiet. The client's own ping says whether the connection is alive.
                readTimeout(0, TimeUnit.MILLISECONDS)
                connectTimeout(15, TimeUnit.SECONDS)
            }
        }
        install(WebSockets)
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val roomMutex = Mutex()

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()

    private val _activity = MutableStateFlow<List<PartyActivity>>(emptyList())
    /** Last 100 actions for this app session only. */
    val activity: StateFlow<List<PartyActivity>> = _activity.asStateFlow()

    /**
     * A server the user has pointed this install at instead of the built-in relays.
     *
     * Blank means "the ones this build ships with". This is the only server address the app
     * shows back, because it is the only one the user typed.
     */
    fun parseAndNormalizeServerUrl(raw: String): ServerUrlValidationResult {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return ServerUrlValidationResult.Valid("")
        if (trimmed.any { it.isWhitespace() }) return ServerUrlValidationResult.Invalid(ServerUrlError.Whitespace)

        val candidate = if (trimmed.contains("://")) trimmed else "https://$trimmed"

        val uri = try {
            URI(candidate)
        } catch (_: Exception) {
            val authority = candidate.substringAfter("://").substringBefore("/").substringBefore("?").substringBefore("#")
            if (authority.isEmpty()) {
                return ServerUrlValidationResult.Invalid(ServerUrlError.InvalidHost)
            }
            val portStr = authority.substringAfterLast(':', "")
            if (portStr.isNotEmpty() && portStr.all { it.isDigit() }) {
                val portNum = portStr.toLongOrNull()
                if (portNum != null && portNum !in 1..65535) {
                    return ServerUrlValidationResult.Invalid(ServerUrlError.InvalidPort)
                }
            }
            return ServerUrlValidationResult.Invalid(ServerUrlError.InvalidHost)
        }

        val scheme = uri.scheme?.lowercase() ?: return ServerUrlValidationResult.Invalid(ServerUrlError.InvalidScheme)
        if (scheme != "http" && scheme != "https") {
            return ServerUrlValidationResult.Invalid(ServerUrlError.InvalidScheme)
        }

        if (!uri.rawQuery.isNullOrEmpty() || candidate.contains("?")) {
            return ServerUrlValidationResult.Invalid(ServerUrlError.HasQuery)
        }

        if (!uri.rawFragment.isNullOrEmpty() || candidate.contains("#")) {
            return ServerUrlValidationResult.Invalid(ServerUrlError.HasFragment)
        }

        val pathSegments = uri.rawPath.orEmpty().split('/').filter { it.isNotEmpty() }
        for (segment in pathSegments) {
            if (segment == "." || segment == "..") {
                return ServerUrlValidationResult.Invalid(ServerUrlError.InvalidPath)
            }
        }
        val canonicalPath = if (pathSegments.isEmpty()) "" else "/" + pathSegments.joinToString("/")

        val port = uri.port
        if (port != -1 && port !in 1..65535) {
            return ServerUrlValidationResult.Invalid(ServerUrlError.InvalidPort)
        }
        val authority = candidate.substringAfter("://").substringBefore("/").substringBefore("?").substringBefore("#")
        val portStr = authority.substringAfterLast(':', "")
        if (portStr.isNotEmpty() && portStr.all { it.isDigit() } && authority.contains(":")) {
            val portNum = portStr.toLongOrNull()
            if (portNum != null && portNum !in 1..65535) {
                return ServerUrlValidationResult.Invalid(ServerUrlError.InvalidPort)
            }
        }

        val rawHost = uri.host ?: return ServerUrlValidationResult.Invalid(ServerUrlError.InvalidHost)
        if (rawHost.isEmpty()) return ServerUrlValidationResult.Invalid(ServerUrlError.InvalidHost)

        val canonicalHost: String = when {
            rawHost.startsWith("[") && rawHost.endsWith("]") -> {
                val unbracketed = rawHost.substring(1, rawHost.length - 1)
                if (!unbracketed.contains(":")) return ServerUrlValidationResult.Invalid(ServerUrlError.InvalidHost)
                "[${unbracketed.lowercase()}]"
            }
            rawHost.contains(":") -> {
                "[${rawHost.lowercase()}]"
            }
            rawHost.equals("localhost", ignoreCase = true) -> {
                "localhost"
            }
            else -> {
                if (rawHost.length > 253) return ServerUrlValidationResult.Invalid(ServerUrlError.InvalidHost)
                if (rawHost.startsWith(".") || rawHost.endsWith(".")) {
                    return ServerUrlValidationResult.Invalid(ServerUrlError.InvalidHost)
                }
                val labels = rawHost.split('.')
                if (labels.size < 2) return ServerUrlValidationResult.Invalid(ServerUrlError.InvalidHost)
                val labelRegex = Regex("^[a-zA-Z0-9]([a-zA-Z0-9-]*[a-zA-Z0-9])?$")
                for (label in labels) {
                    if (label.isEmpty() || label.length > 63 || !label.matches(labelRegex)) {
                        return ServerUrlValidationResult.Invalid(ServerUrlError.InvalidHost)
                    }
                }
                rawHost.lowercase()
            }
        }

        val portSuffix = if (port != -1) ":$port" else ""
        return ServerUrlValidationResult.Valid("${scheme.lowercase()}://$canonicalHost$portSuffix$canonicalPath")
    }

    private val _customServer = MutableStateFlow("")
    val customServerUrl: StateFlow<String> = _customServer.asStateFlow()

    /**
     * A server this build is pinned to, from `LISTEN_TOGETHER_SERVER` in `local.properties` or the
     * build environment; blank means [RELAY_URLS]. Dev builds point it at a local relay.
     */
    val defaultServer: String = when (val res = parseAndNormalizeServerUrl(BuildConfig.LISTEN_TOGETHER_SERVER)) {
        is ServerUrlValidationResult.Valid -> res.normalizedUrl
        is ServerUrlValidationResult.Invalid -> error("Invalid BuildConfig.LISTEN_TOGETHER_SERVER: ${BuildConfig.LISTEN_TOGETHER_SERVER}")
    }

    /** The relays a `CODE@host` invite points at, for the room joined from it only. */
    @Volatile
    private var inviteUrls: List<String>? = null

    /** Whether [server] (any form an invite or the settings hold) is one of this build's own relays. */
    fun isOwnRelay(server: String): Boolean = webSocketUrl(server) in relayUrls("", defaultServer)

    /** What a guest is sent: `CODE@host` of the relay this room is on, which Limusic reads too. */
    fun roomInvite(): String? {
        val code = _state.value.code ?: return null
        return RoomInvite.makeInvite(client.activeServerUrl.orEmpty(), code)
    }

    /** The room's `limusic://listen` link, for the QR code and the share message. */
    fun roomLink(): String? {
        val code = _state.value.code ?: return null
        return RoomInvite.makeLink(client.activeServerUrl.orEmpty(), code)
    }

    private val visible = MutableStateFlow(false)
    private val online = MutableStateFlow(true)
    private val networkChanged = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    private val client = ListenTogetherClient(
        http = http,
        serverUrls = { inviteUrls ?: relayUrls(_customServer.value, defaultServer) },
        elapsedRealtime = SystemClock::elapsedRealtime,
        appVisible = visible,
        hasNetwork = online,
        networkChanges = networkChanged,
        log = { Log.i(TAG, redact(it)) },
    )
    private val session = ListenTogetherSession(client, log = { Log.w(TAG, redact(it)) })

    /** One sender, so the relay hears the host's commands in the order they were made. */
    private val outbox = Channel<() -> Job>(Channel.UNLIMITED)

    init {
        scope.launch { for (send in outbox) send().join() }
    }

    private fun send(op: () -> Job) {
        outbox.trySend(op)
    }

    private val _serverConnectionState = MutableStateFlow<ServerConnectionState>(ServerConnectionState.Checking)
    val serverConnectionState: StateFlow<ServerConnectionState> = _serverConnectionState.asStateFlow()

    private var isScreenActive: Boolean = false
    private var healthMonitorJob: Job? = null
    private var probeJob: Job? = null
    private var lastHealthProbeMs = 0L
    private var connectStartedAt = 0L
    private var openLatencyMs = 0L

    /** The room code last seen, so a kick can be remembered after the session has already dropped it. */
    @Volatile
    private var lastRoomCode: String? = null

    fun setScreenActive(active: Boolean) {
        isScreenActive = active
        if (active && !shouldSkipIdleProbe(
                screenActive = true,
                connectionLive = _state.value.connection == Connection.LIVE,
                inParty = _state.value.code != null,
                metered = runCatching { AppSettings.meteredConnection.value }.getOrNull(),
            )
        ) {
            refreshServerHealth(showChecking = false)
        }
    }

    /**
     * Whether the periodic idle health poll should be skipped.
     *
     * Pure so it can be unit-tested without Android. Nobody reads the status row unless the screen
     * is open, a live socket already proves reachability, and off-room polls on metered data are
     * not worth what they cost (#788).
     */
    internal fun shouldSkipIdleProbe(
        screenActive: Boolean,
        connectionLive: Boolean,
        inParty: Boolean,
        metered: Boolean?,
    ): Boolean {
        if (!screenActive) return true
        if (connectionLive) return true
        if (!inParty && metered == true) return true
        return false
    }

    private fun startHealthMonitor() {
        healthMonitorJob?.cancel()
        healthMonitorJob = scope.launch {
            while (isActive) {
                delay(HEALTH_POLL_INTERVAL_MS)
                val snapshot = _state.value
                if (!shouldSkipIdleProbe(
                        screenActive = isScreenActive,
                        connectionLive = snapshot.connection == Connection.LIVE,
                        inParty = snapshot.code != null,
                        metered = runCatching { AppSettings.meteredConnection.value }.getOrNull(),
                    )
                ) {
                    refreshServerHealth(showChecking = false)
                }
            }
        }
    }

    /**
     * What the status row says, from probes that open a socket. A custom server is the only one
     * probed when set, since nothing falls back from a server the user chose.
     */
    suspend fun resolveServerConnection(
        customServer: String,
        probeCustom: suspend () -> ProbeResult,
        probeDefault: suspend () -> ProbeResult,
    ): ServerConnectionState = if (customServer.isNotBlank()) {
        val probe = probeCustom()
        if (probe.isOnline) ServerConnectionState.CustomOnline(probe.latencyMs) else ServerConnectionState.Offline
    } else {
        val probe = probeDefault()
        if (probe.isOnline) ServerConnectionState.DefaultOnline(probe.latencyMs) else ServerConnectionState.Offline
    }

    private suspend fun probeIdle(): ServerConnectionState {
        val custom = _customServer.value
        return resolveServerConnection(
            customServer = custom,
            probeCustom = { probeUrls(listOf(webSocketUrl(custom)), CUSTOM_SERVER_TIMEOUT_MS) },
            probeDefault = { probeUrls(relayUrls("", defaultServer), DEFAULT_SERVER_TIMEOUT_MS) },
        )
    }

    fun refreshServerHealth(showChecking: Boolean = false) {
        val now = SystemClock.elapsedRealtime()
        if (!showChecking && now - lastHealthProbeMs < HEALTH_MIN_GAP_MS) return
        lastHealthProbeMs = now
        probeJob?.cancel()
        probeJob = scope.launch {
            if (showChecking) _serverConnectionState.value = ServerConnectionState.Checking
            val result = probeIdle()
            // A live socket speaks for itself; see [onConnection].
            if (!session.state.value.isConnected) _serverConnectionState.value = result
        }
    }

    /** Whether a WebSocket opens at [serverUrl] (an http(s) base, as typed), and how long it took. */
    suspend fun probeServer(serverUrl: String, timeoutMs: Long): ProbeResult =
        probeUrls(listOf(webSocketUrl(serverUrl)), timeoutMs)

    /** The first of [urls] that opens a socket within [timeoutMs], as the client would pick it. */
    private suspend fun probeUrls(urls: List<String>, timeoutMs: Long): ProbeResult {
        for (url in urls) {
            val start = SystemClock.elapsedRealtime()
            val opened = withTimeoutOrNull(timeoutMs) {
                try {
                    http.webSocketSession(url).close()
                    true
                } catch (e: IOException) {
                    Log.w(TAG, "relay probe failed: ${redact(e.message)}")
                    false
                } catch (e: WebSocketException) {
                    Log.w(TAG, "relay refused the upgrade: ${redact(e.message)}")
                    false
                }
            } == true
            if (opened) return ProbeResult(isOnline = true, latencyMs = SystemClock.elapsedRealtime() - start)
        }
        return ProbeResult(isOnline = false)
    }

    private lateinit var prefs: SharedPreferences

    fun init(context: Context) {
        prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val rawSaved = prefs.getString(KEY_SERVER, null)?.trim().orEmpty()
        _customServer.value = when (val res = parseAndNormalizeServerUrl(rawSaved)) {
            is ServerUrlValidationResult.Valid -> res.normalizedUrl
            is ServerUrlValidationResult.Invalid -> ""
        }
        // A membership on the old relay can't be resumed on this one.
        prefs.edit().remove(KEY_CODE).remove(KEY_TOKEN).remove(KEY_DEVICE).apply()

        ProcessLifecycleOwner.get().lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onStart(owner: LifecycleOwner) {
                visible.value = true
            }

            override fun onStop(owner: LifecycleOwner) {
                visible.value = false
            }
        })
        context.getSystemService(ConnectivityManager::class.java)?.let(::watchNetwork)

        scope.launch { followRoom() }
        scope.launch { client.events.collect(::onEvent) }
        startHealthMonitor()
        refreshServerHealth(showChecking = true)
    }

    private fun watchNetwork(manager: ConnectivityManager) {
        online.value = manager.activeNetwork != null
        manager.registerDefaultNetworkCallback(
            object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    online.value = true
                    networkChanged.tryEmit(Unit)
                    val snapshot = _state.value
                    if (!shouldSkipIdleProbe(
                            screenActive = isScreenActive,
                            connectionLive = snapshot.connection == Connection.LIVE,
                            inParty = snapshot.code != null,
                            metered = runCatching { AppSettings.meteredConnection.value }.getOrNull(),
                        )
                    ) {
                        refreshServerHealth(showChecking = false)
                    }
                }

                override fun onLost(network: Network) {
                    online.value = false
                    if (!_state.value.inParty) _serverConnectionState.value = ServerConnectionState.Offline
                }
                // onCapabilitiesChanged is deliberately not handled: it fires on every
                // signal-strength change. onAvailable covers a real network switch.
            },
        )
    }

    /** Maps every room snapshot onto [state]; see [reduceRoom]. */
    private suspend fun followRoom() {
        var previous = ListenTogetherState()
        session.state.collect { room ->
            // A host handing over keeps playing what it sent until the relay says where the room is.
            if (previous.isHost && !room.isHost && previous.inRoom && room.inRoom) session.requestSync()
            // Only a connect this app started is timed; a reconnect's start was minutes earlier.
            if (room.isConnected && !previous.isConnected && connectStartedAt > 0L) {
                openLatencyMs = (SystemClock.elapsedRealtime() - connectStartedAt).coerceAtLeast(0L)
                connectStartedAt = 0L
            }
            room.roomCode?.let { lastRoomCode = it }
            val autoplay = runCatching { AppSettings.autoplay.value }.getOrDefault(false)
            _state.update {
                reduceRoom(it, previous, room, client.serverNow(), autoplay).copy(roundTripMs = openLatencyMs)
            }
            if (room.isHost && room.suggestions.isNotEmpty()) {
                handleHostSuggestions(room.suggestions)
            }
            onConnection(room.connection)
            previous = room
        }
    }

    private fun onConnection(connection: ConnectionState) {
        _serverConnectionState.value = when (connection) {
            is ConnectionState.Connected ->
                if (client.activeServerUrl?.let(::isOwnRelay) == false) {
                    ServerConnectionState.CustomOnline(openLatencyMs)
                } else {
                    ServerConnectionState.DefaultOnline(openLatencyMs)
                }
            ConnectionState.Connecting -> ServerConnectionState.Checking
            is ConnectionState.Failed -> ServerConnectionState.Offline
            // Idle: the probes own the row.
            ConnectionState.Disconnected -> return
        }
    }

    /** Points this install at another server, or back at the built-in relays if blank. */
    suspend fun setCustomServerUrl(normalizedUrl: String): ServerConnectionState {
        require(parseAndNormalizeServerUrl(normalizedUrl) == ServerUrlValidationResult.Valid(normalizedUrl)) {
            "setCustomServerUrl accepts only canonical URLs produced by parseAndNormalizeServerUrl"
        }
        prefs.edit().putString(KEY_SERVER, normalizedUrl).apply()
        _customServer.value = normalizedUrl
        probeJob?.cancel()
        _serverConnectionState.value = ServerConnectionState.Checking
        return probeIdle().also { _serverConnectionState.value = it }
    }

    fun nickname(): String = prefs.getString(KEY_NICKNAME, null).orEmpty()

    fun setNickname(value: String) {
        prefs.edit().putString(KEY_NICKNAME, value.trim().take(80)).apply()
    }

    // ------------------------------------------------------------ joining --

    /** Opens a room with this device as host. */
    suspend fun createParty(nickname: String = nickname()): Result<String> = roomMutex.withLock {
        try {
            leaveIfInRoom()
            inviteUrls = null
            connectOrThrow()
            session.createRoom(displayName(nickname)).join()
            val room = withTimeoutOrNull(ROOM_TIMEOUT_MS) {
                session.state.first { it.inRoom || it.error != null || it.connection is ConnectionState.Failed }
            }
            val code = room?.roomCode
            if (code == null) {
                session.disconnect()
                throw PartyException("create_failed", room?.error ?: UNREACHABLE)
            }
            Result.success(code)
        } catch (failure: PartyException) {
            Log.w(TAG, "could not open a room: ${failure.code}")
            Result.failure(failure)
        }
    }

    /**
     * Asks to join [code] and waits for the host to answer. [server] is the relay an invite named:
     * one of this build's own keeps the fallback list, any other is tried alone.
     */
    suspend fun joinParty(code: String, nickname: String = nickname(), server: String? = null): Result<String> =
        roomMutex.withLock {
            try {
                val cleaned = cleanCode(code)
                    ?: throw PartyException("bad_code", "A room code is $CODE_LENGTH letters or digits.")
                refuseIfRecentlyKicked(cleaned)
                leaveIfInRoom()
                inviteUrls = server?.takeIf { it.isNotBlank() }
                    ?.let { if (isOwnRelay(it)) relayUrls("", defaultServer) else listOf(webSocketUrl(it)) }
                joinCancelled = false
                connectOrThrow()
                session.joinRoom(cleaned, displayName(nickname)).join()
                val answer = withTimeoutOrNull(APPROVAL_TIMEOUT_MS) {
                    session.state.first { it.inRoom || it.pendingJoinCode == null }
                }
                // A withdrawn request is said out loud: through Render's proxy the relay hears a
                // closed socket ~10 s late, and a host tapping Let in meanwhile would admit a ghost.
                if (answer == null) {
                    session.cancelJoin()
                    session.leaveRoom().join()
                    throw PartyException("no_answer", "The host hasn’t let you in yet.")
                }
                if (!answer.inRoom) {
                    if (joinCancelled) {
                        session.leaveRoom().join()
                        throw PartyException(CANCELLED, "")
                    }
                    session.disconnect()
                    throw PartyException("refused", answer.error ?: "The host declined.")
                }
                Result.success(answer.roomCode.orEmpty())
            } catch (failure: PartyException) {
                Log.w(TAG, "could not enter a room: ${failure.code}")
                inviteUrls = null
                Result.failure(failure)
            }
        }

    /** Gives up this device's seat. The room carries on without it. */
    suspend fun leaveParty() {
        if (session.state.value.inRoom) session.leaveRoom().join() else session.disconnect()
        inviteUrls = null
    }

    @Volatile
    private var joinCancelled = false

    /** Stops waiting for a host who has not answered; [joinParty] then fails with [CANCELLED]. */
    fun cancelJoin() {
        joinCancelled = true
        session.cancelJoin()
    }

    private suspend fun leaveIfInRoom() {
        if (session.state.value.inRoom) session.leaveRoom().join()
    }

    /** Opens the socket, waiting out a relay that is still waking up (Render's free tier sleeps). */
    private suspend fun connectOrThrow() {
        if (session.state.value.isConnected) return
        connectStartedAt = SystemClock.elapsedRealtime()
        session.connect()
        val settled = withTimeoutOrNull(CONNECT_TIMEOUT_MS) {
            session.state.first { it.isConnected || it.connection is ConnectionState.Failed }
        }
        if (settled?.isConnected != true) {
            session.disconnect()
            throw PartyException("unreachable", UNREACHABLE)
        }
    }

    private fun cleanCode(raw: String): String? =
        raw.filter { it.isLetterOrDigit() }.uppercase().takeIf { it.length == CODE_LENGTH }

    // ------------------------------------------------------------ hosting --

    fun approveJoin(userId: String) {
        session.approveJoin(userId)
    }

    fun rejectJoin(userId: String) {
        session.rejectJoin(userId)
    }

    /** Queues the track for everyone, then tells the guest; the relay leaves the queueing to the host. */
    fun approveSuggestion(suggestionId: String) {
        val suggestion = _state.value.suggestions.firstOrNull { it.suggestionId == suggestionId } ?: return
        queueAdd(listOf(suggestion.track.toPartyTrack()))
        session.approveSuggestion(suggestionId)
    }

    fun rejectSuggestion(suggestionId: String) {
        session.rejectSuggestion(suggestionId)
    }

    fun kick(memberId: String) {
        session.kickUser(memberId)
    }

    fun transferHost(memberId: String) {
        session.transferHost(memberId)
    }

    /** Host toggle: when false, Nocturne guests can also control playback. */
    fun setHostOnlyControl(hostOnly: Boolean) {
        if (!_state.value.isHost) return
        val after = _state.updateAndGet { it.copy(hostOnlyControl = hostOnly) }
        val items = after.queue.items.map { it.toTrackInfo() }
        send { session.sendQueue(items, queueTitle = "", volume = hostVolume()) }
    }

    private fun hostVolume(): Float = if (_state.value.hostOnlyControl) 0f else OPEN_CONTROL_VOLUME

    private fun handleHostSuggestions(suggestions: List<PendingSuggestion>) {
        suggestions.forEach { suggestion ->
            val track = suggestion.track
            if (track.id.startsWith(GUEST_CONTROL_PREFIX)) {
                session.approveSuggestion(suggestion.suggestionId)
                if (!_state.value.hostOnlyControl) applyGuestControl(track)
            } else {
                queueAdd(listOf(track.toPartyTrack()))
                session.approveSuggestion(suggestion.suggestionId)
            }
        }
    }

    private fun applyGuestControl(ctrl: TrackInfo) {
        when (ctrl.id.removePrefix(GUEST_CONTROL_PREFIX)) {
            PlaybackActions.PLAY -> play(ctrl.duration)
            PlaybackActions.PAUSE -> pause(ctrl.duration)
            PlaybackActions.SEEK -> seek(ctrl.duration)
            "track" -> {
                val videoId = ctrl.album?.takeIf { it.isNotBlank() } ?: return
                val rawThumb = ctrl.thumbnail.orEmpty()
                val playing = rawThumb.startsWith("1:")
                val thumb = rawThumb.drop(2).takeIf { it.isNotBlank() }
                setTrack(
                    PartyTrack(videoId = videoId, title = ctrl.title, artist = ctrl.artist, thumbnailUrl = thumb),
                    positionMs = ctrl.duration,
                    isPlaying = playing,
                )
            }
            "move" -> {
                val parts = ctrl.artist.split(":")
                val from = parts.getOrNull(0)?.toIntOrNull() ?: return
                val to = parts.getOrNull(1)?.toIntOrNull() ?: return
                queueMove(from, to, ctrl.album?.takeIf { it.isNotBlank() })
            }
        }
    }

    fun clearError() = session.clearError()

    // ------------------------------------------------------------ controls --
    //
    // Host only. Each one changes [state] here and now, then goes out to the guests; the seq it
    // bumps is what `PartySync` waits on before reconciling again.

    fun play(positionMs: Long? = null) = transport(PlaybackActions.PLAY, positionMs, playing = true)

    fun pause(positionMs: Long? = null) = transport(PlaybackActions.PAUSE, positionMs, playing = false)

    fun seek(positionMs: Long) = transport(PlaybackActions.SEEK, positionMs, playing = null)

    private fun transport(action: String, positionMs: Long?, playing: Boolean?) {
        val position = positionMs ?: partyPositionMs() ?: 0L
        if (!_state.value.isHost) {
            if (_state.value.inParty && !_state.value.hostOnlyControl) {
                session.suggestTracks(listOf(TrackInfo(id = "$GUEST_CONTROL_PREFIX$action", title = "", artist = "", duration = position)))
            }
            return
        }
        val anchor = client.serverNow() ?: 0L
        val after = _state.updateAndGet { s ->
            s.copy(
                playback = s.playback.copy(
                    seq = s.playback.seq + 1,
                    isPlaying = playing ?: s.playback.isPlaying,
                    positionMs = position,
                    anchorMs = anchor,
                    effectivePositionMs = position,
                ),
            )
        }
        val track = after.playback.track ?: return
        send { session.sendPlaybackAction(action, track.videoId, position, track.toTrackInfo(), volume = hostVolume()) }
    }

    /** Carries the queue on the same frame, so a guest never plays the new track against an old queue. */
    fun setTrack(track: PartyTrack, positionMs: Long = 0, isPlaying: Boolean = true) {
        if (!_state.value.isHost) {
            if (_state.value.inParty && !_state.value.hostOnlyControl) {
                val encodedThumb = "${if (isPlaying) 1 else 0}:${track.thumbnailUrl.orEmpty()}"
                session.suggestTracks(
                    listOf(
                        TrackInfo(
                            id = "${GUEST_CONTROL_PREFIX}track",
                            title = track.title,
                            artist = track.artist,
                            album = track.videoId,
                            duration = positionMs,
                            thumbnail = encodedThumb,
                        ),
                    ),
                )
            }
            return
        }
        val anchor = client.serverNow() ?: 0L
        val after = _state.updateAndGet { s ->
            val index = s.queue.index.takeIf { s.queue.items.getOrNull(it)?.videoId == track.videoId }
                ?: s.queue.items.indexOfFirst { it.videoId == track.videoId }
            s.copy(
                playback = s.playback.copy(
                    seq = s.playback.seq + 1,
                    track = track,
                    isPlaying = isPlaying,
                    positionMs = positionMs,
                    anchorMs = anchor,
                    effectivePositionMs = positionMs,
                    queueSeq = s.queue.seq,
                    queueIndex = index,
                    startedBy = s.you?.memberId,
                    startedByName = s.you?.displayName,
                ),
                queue = s.queue.copy(index = index),
            )
        }
        val queue = after.queue.items.map { it.toTrackInfo() }
        send {
            session.sendPlaybackAction(
                action = PlaybackActions.CHANGE_TRACK,
                trackId = track.videoId,
                position = positionMs,
                trackInfo = track.toTrackInfo(),
                queue = queue,
                playing = isPlaying,
                volume = hostVolume(),
            )
        }
    }

    fun setQueue(queue: List<PartyTrack>, index: Int) {
        if (!_state.value.isHost) return
        publishQueue { PartyQueue(seq = it.seq + 1, index = index, items = queue) }
    }

    fun queueMove(fromIndex: Int, toIndex: Int, videoId: String? = null) {
        if (!_state.value.isHost) {
            if (_state.value.inParty && !_state.value.hostOnlyControl) {
                session.suggestTracks(
                    listOf(
                        TrackInfo(
                            id = "${GUEST_CONTROL_PREFIX}move",
                            title = "",
                            artist = "$fromIndex:$toIndex",
                            album = videoId.orEmpty(),
                        ),
                    ),
                )
            }
            return
        }
        val moved = movedQueue(_state.value.queue.items, fromIndex, toIndex, videoId) ?: return
        publishQueue { PartyQueue(seq = it.seq + 1, index = indexAfterMove(it.index, fromIndex, toIndex), items = moved) }
    }

    /** Host: straight into the queue. Guest: sent to the host, which auto-adds it on Nocturne. */
    fun queueAdd(tracks: List<PartyTrack>, playNext: Boolean = false) {
        if (tracks.isEmpty()) return
        if (!_state.value.isHost) {
            if (_state.value.inParty) session.suggestTracks(tracks.map { it.toTrackInfo() })
            return
        }
        publishQueue { q ->
            val at = if (playNext && q.index >= 0) q.index + 1 else q.items.size
            PartyQueue(seq = q.seq + 1, index = q.index, items = q.items.take(at) + tracks + q.items.drop(at))
        }
    }

    private fun publishQueue(next: (PartyQueue) -> PartyQueue) {
        val after = _state.updateAndGet { s ->
            val q = next(s.queue)
            s.copy(queue = q, playback = s.playback.copy(queueSeq = q.seq, queueIndex = q.index))
        }
        val items = after.queue.items.map { it.toTrackInfo() }
        send { session.sendQueue(items, queueTitle = "", volume = hostVolume()) }
    }

    /** The relay has no AutoPlay setting: the host's own switch decides, and only the host supplies. */
    fun setAutoplay(enabled: Boolean) {
        if (!_state.value.isHost) return
        _state.update { it.copy(playback = it.playback.copy(autoplayEnabled = enabled)) }
    }

    /**
     * A resume this device has accepted but is not allowed to perform yet.
     *
     * Written only by `PartySync`, which owns the wait; held here because the player screen is the
     * only thing that needs to see it and the playback service is not something the UI can reach.
     */
    private val _awaitingStart = MutableStateFlow(false)
    val awaitingStart: StateFlow<Boolean> = _awaitingStart.asStateFlow()

    /** @see awaitingStart */
    fun setAwaitingStart(value: Boolean) {
        _awaitingStart.value = value
    }

    // --------------------------------------------------------- the playhead --

    /**
     * Where this device should be in the current track, right now: the room's position advanced by
     * the server time since it was true. Null when there is no room, or nothing playing in it.
     */
    fun partyPositionMs(): Long? {
        val playback = _state.value.playback
        val track = playback.track ?: return null
        val position = client.positionAt(playback.positionMs, playback.anchorMs, playback.isPlaying)
        val duration = track.durationMs
        return if (duration != null) minOf(position, duration) else position
    }

    /** How far in the future the room's resume is anchored, or 0 if it is already under way. */
    fun msUntilStart(): Long {
        val playback = _state.value.playback
        if (!playback.isPlaying) return 0
        val serverNow = client.serverNow() ?: return 0
        return (playback.anchorMs - serverNow).coerceAtLeast(0)
    }

    // ------------------------------------------------------------ activity --

    private fun onEvent(event: ListenTogetherEvent) {
        if (event !is ListenTogetherEvent.Message) return
        val names = _state.value.members.associate { it.memberId to it.displayName }
        val host = _state.value.members.firstOrNull { it.isHost }?.displayName.orEmpty()
        when (val p = event.payload) {
            is UserJoinedPayload -> recordActivity("joined", p.username, "joined")
            is UserLeftPayload -> recordActivity("left", names[p.userId].orEmpty(), "left")
            is HostChangedPayload -> recordActivity("host", names[p.newHostId].orEmpty(), "is now the host")
            is SuggestionReceivedPayload -> recordActivity("suggest", p.fromUsername, "suggested ${p.trackInfo?.title.orEmpty()}")
            is PlaybackActionPayload -> recordActivity(p.action, host, playbackDetail(p))
        }
        // The seat is gone; this device stays out of that room for a while. See [recentKicks].
        if (event.type == MessageTypes.KICKED) lastRoomCode?.let(::recordKick)
    }

    private fun playbackDetail(p: PlaybackActionPayload): String = when (p.action) {
        PlaybackActions.CHANGE_TRACK -> "played ${p.trackInfo?.title.orEmpty()}"
        PlaybackActions.PLAY -> "resumed"
        PlaybackActions.PAUSE -> "paused"
        PlaybackActions.SEEK -> "seeked"
        PlaybackActions.SYNC_QUEUE -> "changed the queue"
        else -> p.action
    }

    private fun recordActivity(action: String, by: String, detail: String) {
        if (by.isBlank()) return
        val entry = PartyActivity(action, by, System.currentTimeMillis(), detail)
        _activity.update { (listOf(entry) + it).take(100) }
    }

    // ------------------------------------------------------------- plumbing --

    private data class Identity(val name: String, val avatar: String?)

    /** The signed-in account's name and picture, or null when there is no account to read them from. */
    private fun identity(nickname: String = nickname()): Identity? {
        val store = NocturneApplication.authStore
        if (!store.isSignedIn) return null
        val account = store.activeSession ?: return null
        val profile = account.profiles.firstOrNull { it.profileId == account.activeProfileId }
            ?: account.profiles.firstOrNull()
        val name = nickname.trim().takeIf { it.isNotBlank() }
            ?: profile?.name?.takeIf { it.isNotBlank() }
            ?: account.name.takeIf { it.isNotBlank() }
            ?: account.email.substringBefore('@').takeIf { it.isNotBlank() }
            ?: return null
        return Identity(name = name, avatar = profile?.avatar?.takeIf { it.startsWith("http") })
    }

    /** The name the room shows: the nickname, else the account's, else a placeholder the relay accepts. */
    private fun displayName(nickname: String): String =
        identity(nickname)?.name ?: nickname.trim().ifBlank { DEFAULT_NAME }

    /**
     * The picture the rest of the room would see against this device's name. Limusic's relay
     * carries no avatar, so it only shows on this device.
     */
    fun myAvatarUrl(): String? = identity()?.avatar

    // ------------------------------------------------------- recent kicks --

    /**
     * Rooms this device was removed from, and when it may ask again.
     *
     * Held here rather than on the relay, which forgets a room minutes after it empties. A host
     * who removes somebody gets a door that stays shut for a day; clearing the app's data opens
     * it, an acceptable trade for a guard rail rather than a ban.
     *
     * Stored as code → the epoch millisecond it lapses, pruned on every read.
     */
    private fun recentKicks(): Map<String, Long> {
        val raw = prefs.getString(KEY_KICKED, null) ?: return emptyMap()
        val stored = runCatching {
            json.decodeFromString(MapSerializer(String.serializer(), Long.serializer()), raw)
        }.getOrNull() ?: return emptyMap()
        val now = System.currentTimeMillis()
        val live = stored.filterValues { it > now }
        if (live.size != stored.size) writeKicks(live)
        return live
    }

    private fun writeKicks(entries: Map<String, Long>) {
        if (entries.isEmpty()) {
            prefs.edit().remove(KEY_KICKED).apply()
            return
        }
        val encoded = json.encodeToString(MapSerializer(String.serializer(), Long.serializer()), entries)
        prefs.edit().putString(KEY_KICKED, encoded).apply()
    }

    /** @see recentKicks */
    private fun recordKick(code: String) {
        val normalised = code.filter { it.isLetterOrDigit() }.uppercase()
        if (normalised.isEmpty()) return
        writeKicks(recentKicks() + (normalised to System.currentTimeMillis() + KICK_BLOCK_MS))
    }

    /** Refuses a room this device was recently removed from, without saying for how long. */
    private fun refuseIfRecentlyKicked(code: String) {
        if (recentKicks().containsKey(code)) {
            throw PartyException("recently_kicked", "Couldn’t let you in — you’ve recently been removed from this room.")
        }
    }

    /**
     * A room, before asking to join it. The relay has no lookup, so this carries the code alone;
     * a room this device was recently removed from is refused here, while the code is on screen.
     */
    fun previewParty(code: String): Result<PartyPreview> {
        val cleaned = cleanCode(code)
            ?: return Result.failure(PartyException("bad_code", "A room code is $CODE_LENGTH letters or digits."))
        return try {
            refuseIfRecentlyKicked(cleaned)
            Result.success(PartyPreview(code = cleaned))
        } catch (refusal: PartyException) {
            Result.failure(refusal)
        }
    }

    /**
     * A message with every server address taken out of it, for logcat and the screen. Failures
     * from the socket layer name the host they were talking to.
     */
    private fun redact(text: String?): String {
        var out = text.orEmpty()
        if (out.isEmpty()) return out
        (listOf(defaultServer, _customServer.value) + inviteUrls.orEmpty() + RELAY_URLS)
            .filter { it.isNotBlank() }
            .flatMap { listOf(it, it.substringAfter("://"), it.substringAfter("://").substringBefore('/').substringBefore(':')) }
            .sortedByDescending(String::length)
            .forEach { out = out.replace(it, SERVER_PLACEHOLDER, ignoreCase = true) }
        return out.replace(ABSOLUTE_URL, SERVER_PLACEHOLDER)
    }

    /** Characters in a Limusic room code. */
    const val CODE_LENGTH = RoomInvite.CODE_LENGTH

    /** [PartyException.code] for a join the user called off; nothing to show. */
    const val CANCELLED = "cancelled"

    /** The relay's own ceiling, pending and admitted together. */
    private const val MAX_ROOM_MEMBERS = 50

    private const val TAG = "ListenTogether"
    private const val PREFS = "bitchord_listen_together"
    private const val KEY_SERVER = "server_url"

    /** What a redacted address reads as. Not a hostname, so it cannot be resolved back. */
    private const val SERVER_PLACEHOLDER = "<party server>"

    private const val UNREACHABLE = "Couldn’t reach the party server."
    private const val DEFAULT_NAME = "Nocturne listener"

    private val ABSOLUTE_URL = Regex("""(?:https?|wss?)://[^\s,;)\]}'\"]+""", RegexOption.IGNORE_CASE)
    private const val KEY_CODE = "party_code"
    private const val KEY_TOKEN = "party_token"
    private const val KEY_DEVICE = "device_id"
    private const val KEY_NICKNAME = "party_nickname"
    private const val KEY_KICKED = "party_kicked_until"

    /** How long a removal keeps this device out of that room. */
    private const val KICK_BLOCK_MS = 24L * 60 * 60 * 1000

    const val CUSTOM_SERVER_TIMEOUT_MS = 6_000L
    // Long enough for a sleeping Render instance to wake and answer.
    const val DEFAULT_SERVER_TIMEOUT_MS = 30_000L
    private const val CONNECT_TIMEOUT_MS = 60_000L
    private const val ROOM_TIMEOUT_MS = 15_000L
    // The host may not be looking at their phone; long enough to reach it, short enough to give up.
    private const val APPROVAL_TIMEOUT_MS = 120_000L
    // Polled only while the Listen Together screen is open and no socket is live (see shouldSkipIdleProbe).
    private const val HEALTH_POLL_INTERVAL_MS = 10_000L
    // Debounces rapid screen toggles and network-callback bursts. Must stay at or below the poll interval.
    private const val HEALTH_MIN_GAP_MS = 5_000L
}
