// Ported from SimoHypers/limusic-android core/service/listenTogether/src/commonMain/.../ListenTogetherClient.kt at 6e7ec89 (GPL-3.0).
/*
 * The transport half of Listen Together, talking to Limusic's sync server (`crates/sync-server` in
 * the Limusic repo) so Android and desktop share rooms. Originally written against Metrolist's
 * server (GPL-3.0, the same licence as this project).
 *
 * Nocturne changes: the HTTP client, screen visibility, connectivity and logging are injected instead
 * of Limusic's app singletons, and the server is an ordered list tried in turn (SYNC-001 decision 24).
 */
package com.nocturne.music.data.listentogether.limusic

import io.ktor.client.HttpClient
import io.ktor.client.plugins.websocket.DefaultClientWebSocketSession
import io.ktor.client.plugins.websocket.webSocketSession
import io.ktor.websocket.Frame
import io.ktor.websocket.close
import io.ktor.websocket.readText
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.CoroutineContext
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

/**
 * What the socket reports upward.
 *
 * Everything above this class reacts to these and never to frames, which is what lets the state
 * machine in the next layer stay platform-free and testable without a socket.
 */
sealed interface ListenTogetherEvent {
    /**
     * The connection is open and usable. [resumed] means a `reconnect` was sent with a stored session
     * token; only the server's `reconnected` or `error` answer settles whether the room survived.
     */
    data class Connected(
        val serverUrl: String,
        val resumed: Boolean,
    ) : ListenTogetherEvent

    /** One decoded protocol message. [payload] is null for types this client does not model. */
    data class Message(
        val type: String,
        val payload: Any?,
    ) : ListenTogetherEvent

    /**
     * The socket is down. [willRetry] false means this client has given up and the user has to
     * rejoin by hand: the retry budget is spent, or the server refused this client outright.
     */
    data class Disconnected(
        val reason: String?,
        val willRetry: Boolean,
    ) : ListenTogetherEvent
}

/**
 * Owns one WebSocket to a Listen Together server: the frame loop, the keepalive ping, and
 * reconnection with a stored session token.
 *
 * It deliberately holds no room state; that belongs to the layer above. The one piece of protocol
 * knowledge it does keep is the session token, because reconnection has to be transparent: it is
 * read out of `room_created` / `join_approved` as those pass through, and replayed on the next
 * connection.
 */
class ListenTogetherClient(
    private val http: HttpClient,
    /**
     * Servers to try, in order, read on every connection attempt so a settings change applies on the
     * next connect. A connection that opens pins its server until [connect] is called again, so a
     * reconnect never hops to another server and loses the room.
     */
    private val serverUrls: () -> List<String>,
    /** MUST be monotonic and keep counting in deep sleep (Android's `SystemClock.elapsedRealtime`). */
    private val elapsedRealtime: () -> Long,
    /** Stands in for the server's wall clock, as on desktop: the relay's pong carries no time. */
    private val wallClockMs: () -> Long = System::currentTimeMillis,
    /** Whether the app is on screen: hidden, it pings and judges silence more slowly. */
    private val appVisible: StateFlow<Boolean>,
    private val hasNetwork: StateFlow<Boolean>,
    /** Emits when the device moves to a new network, so a socket left on the old one is checked. */
    private val networkChanges: Flow<Unit>,
    private val log: (String) -> Unit = {},
    dispatcher: CoroutineContext = Dispatchers.IO,
) : CoroutineScope {
    override val coroutineContext: CoroutineContext = SupervisorJob() + dispatcher

    private val serverClock = ServerClock(elapsedRealtime)

    // SUSPEND rather than a dropping overflow policy: losing one protocol frame is a silent desync,
    // which is strictly worse than briefly slowing the reader.
    private val _events = MutableSharedFlow<ListenTogetherEvent>(extraBufferCapacity = 256)
    val events: SharedFlow<ListenTogetherEvent> = _events.asSharedFlow()

    private val codec = MessageCodec()
    private var session: DefaultClientWebSocketSession? = null
    private var connectionJob: Job? = null

    private var sessionToken: String? = null
    private var reconnectDelay = INITIAL_RECONNECT_DELAY
    private var reconnectAttempts = 0

    /** Set when the server tells us retrying cannot help; see [MessageTypes.ERROR] handling. */
    private var fatal = false

    /** Index into [serverUrls] to try next; pinned once a connection opens. */
    private var serverIndex = 0
    private var pinnedUrl: String? = null

    /** The server the open (or last opened) connection is on. */
    val activeServerUrl: String? get() = pinnedUrl

    /** True while the socket is open. */
    val isConnected: Boolean
        get() = session?.isActive == true

    /** Server wall time now, or null before the first connection. */
    fun serverNow(): Long? = serverClock.now()

    /** See [ServerClock.positionAt]. Falls back to [position] whenever the clock cannot help. */
    fun positionAt(
        position: Long,
        effectiveAtServerTime: Long?,
        isPlaying: Boolean,
    ): Long = serverClock.positionAt(position, effectiveAtServerTime, isPlaying)

    /** Opens the connection, or does nothing if one is already open or opening. Reconnects itself. */
    fun connect() {
        // A deliberate start by the user, so the attempt budget and server choice begin again. The
        // retry path calls [startConnection] instead, or the attempt limit would never be reached.
        reconnectAttempts = 0
        reconnectDelay = INITIAL_RECONNECT_DELAY
        fatal = false
        serverIndex = 0
        pinnedUrl = null
        startConnection()
    }

    private fun startConnection() {
        if (connectionJob?.isActive == true) {
            log("Connect ignored: a connection is already active")
            return
        }
        connectionJob =
            launch {
                try {
                    openAndRun()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    log("Connection error: ${e.message}")
                    // Never connected on this server: the next attempt tries the next one.
                    if (pinnedUrl == null) serverIndex++
                }
                scheduleReconnect()
            }
    }

    /**
     * Sends one message. Returns false when there is no live socket, which the caller must treat
     * as "not sent" rather than retrying blindly: the reconnect path replays nothing.
     */
    suspend fun send(
        msgType: String,
        payload: Any? = null,
    ): Boolean {
        val live = session ?: return false
        if (!live.isActive) return false
        // Nothing to send for a message the server has no counterpart for; that is not a failure.
        val frame = codec.encode(msgType, payload) ?: return true
        return runCatching {
            live.send(Frame.Text(frame))
            true
        }.getOrElse { e ->
            log("Send failed for $msgType: ${e.message}")
            false
        }
    }

    /** Leaves for good: stops retrying, forgets the session token, closes the socket. */
    fun disconnect() {
        log("Disconnecting by request")
        sessionToken = null
        reconnectAttempts = 0
        connectionJob?.cancel()
        connectionJob = null
        launch {
            runCatching { session?.close() }
            session = null
        }
    }

    /** Stops this client for good. The HTTP client is the caller's and stays open. */
    fun release() {
        disconnect()
        cancel()
    }

    private suspend fun openAndRun() {
        val urls = serverUrls().filter { it.isNotBlank() }.ifEmpty { listOf(DEFAULT_SERVER_URL) }
        val url = pinnedUrl ?: urls[serverIndex % urls.size]
        log("Connecting to $url")
        val live = http.webSocketSession(url)
        session = live
        pinnedUrl = url
        serverClock.assumeServerTime(wallClockMs())

        try {
            coroutineScope {
                val reader = launch { readFrames(live) }

                val token = sessionToken
                if (token != null) {
                    log("Resuming with stored session token")
                    send(MessageTypes.RECONNECT, ReconnectPayload(sessionToken = token))
                }

                // An open socket is what "connected" means here; there is no handshake.
                reconnectDelay = INITIAL_RECONNECT_DELAY
                reconnectAttempts = 0
                _events.emit(ListenTogetherEvent.Connected(serverUrl = url, resumed = token != null))

                val pinger = launch { pingLoop() }
                val watchdog = launch { watch(live) }
                reader.join()
                pinger.cancel()
                watchdog.cancel()
            }
        } finally {
            session = null
            // NonCancellable: on the disconnect() path the job is already cancelled, and close() is
            // itself a suspend call that would otherwise abort before sending the close frame.
            withContext(NonCancellable) { runCatching { live.close() } }
        }
    }

    private suspend fun readFrames(live: DefaultClientWebSocketSession) {
        lastHeard = TimeSource.Monotonic.markNow()
        for (frame in live.incoming) {
            lastHeard = TimeSource.Monotonic.markNow()
            // Limusic's server writes text frames only.
            if (frame !is Frame.Text) continue
            val text = frame.readText()
            val decoded = codec.decode(text)
            if (decoded == null) {
                log("Undecodable frame dropped (${text.length} chars)")
                continue
            }
            handleMessage(decoded.first, decoded.second)
        }
        log("Read loop ended; socket closed")
    }

    private suspend fun handleMessage(
        type: String,
        payload: Any?,
    ) {
        when (type) {
            // A keepalive answer and nothing else.
            MessageTypes.PONG -> return

            // The token is what makes a drop survivable, so it is captured in passing rather than
            // asked of the layer above, which may not have been listening yet.
            MessageTypes.ROOM_CREATED -> (payload as? RoomCreatedPayload)?.let { sessionToken = it.sessionToken }
            MessageTypes.JOIN_APPROVED -> (payload as? JoinApprovedPayload)?.let { sessionToken = it.sessionToken }

            MessageTypes.ERROR -> {
                val error = payload as? ErrorPayload
                log("Server error: ${error?.code} ${error?.message}")
                if (error != null && error.code in NON_RECOVERABLE_ERROR_CODES) {
                    log("Server rejected this client (${error.code}); not retrying")
                    fatal = true
                }
                // A token the server no longer knows cannot resume anything.
                if (error?.code == "session_expired") sessionToken = null
            }

            // A room we can no longer return to: the token is spent either way.
            MessageTypes.KICKED -> sessionToken = null
        }
        _events.emit(ListenTogetherEvent.Message(type, payload))
    }

    /** Keeps the socket alive: the server drops a connection that says nothing for 90 s. */
    private suspend fun pingLoop() {
        while (send(MessageTypes.PING)) {
            // With no screen on, every 60 s instead of 25; coming back pings at once.
            if (appVisible.value) delay(PING_INTERVAL) else withTimeoutOrNull(PING_INTERVAL_HIDDEN) { appVisible.first { it } }
        }
    }

    /** When the last frame came in. The server answers every ping, so silence means a dead socket. */
    private var lastHeard = TimeSource.Monotonic.markNow()

    /**
     * Ends a socket that died without closing (a network switch), which would otherwise look
     * connected until TCP gives up minutes later. Ending it is what starts the reconnect. After a
     * network change the socket is likely on the old network, so it gets ten seconds to answer a ping.
     */
    private suspend fun watch(live: DefaultClientWebSocketSession): Unit =
        coroutineScope {
            launch {
                networkChanges.collect {
                    val asked = TimeSource.Monotonic.markNow()
                    send(MessageTypes.PING)
                    delay(NETWORK_CHANGE_LIMIT)
                    if (lastHeard < asked) {
                        log("No answer on the old network after a network change; reconnecting")
                        live.cancel()
                    }
                }
            }
            while (lastHeard.elapsedNow() < if (appVisible.value) SILENCE_LIMIT else SILENCE_LIMIT_HIDDEN) delay(1.seconds)
            log("Server went silent; reconnecting")
            live.cancel()
        }

    private suspend fun scheduleReconnect() {
        if (fatal) {
            _events.emit(ListenTogetherEvent.Disconnected("Server rejected this client", willRetry = false))
            return
        }

        if (reconnectAttempts >= MAX_RECONNECT_ATTEMPTS) {
            log("Gave up after $MAX_RECONNECT_ATTEMPTS reconnection attempts")
            // A later connect() is a fresh join, not a resume: a token the server may already have
            // expired would be answered with an error rather than a room.
            sessionToken = null
            _events.emit(
                ListenTogetherEvent.Disconnected(
                    reason = "Could not reconnect after $MAX_RECONNECT_ATTEMPTS attempts",
                    willRetry = false,
                ),
            )
            return
        }

        _events.emit(ListenTogetherEvent.Disconnected("Connection lost", willRetry = true))
        if (!hasNetwork.value) {
            // Offline every try fails: wait for a network without spending any. The server keeps
            // the seat two minutes, so a short dead zone resumes the room.
            log("Offline; reconnecting when a network is back")
            hasNetwork.first { it }
        } else {
            reconnectAttempts++
            log("Reconnecting in $reconnectDelay (attempt $reconnectAttempts of $MAX_RECONNECT_ATTEMPTS)")
            // A network coming back cuts the wait short.
            withTimeoutOrNull(reconnectDelay) { networkChanges.first() }
            reconnectDelay = (reconnectDelay * 2).coerceAtMost(MAX_RECONNECT_DELAY)
        }
        connectionJob = null
        startConnection()
    }

    companion object {
        /** Limusic's public relay: the last resort when no server list is given. */
        const val DEFAULT_SERVER_URL = "wss://sync.limusic.app/ws"

        /** Desktop pings every 25 s; the server's idle limit is 90 s. */
        private val PING_INTERVAL = 25.seconds

        /** With no screen on. Still under the server's 90 s and Cloudflare's 100 s idle limits. */
        private val PING_INTERVAL_HIDDEN = 60.seconds

        private val INITIAL_RECONNECT_DELAY: Duration = 1.seconds
        private val MAX_RECONNECT_DELAY: Duration = 32.seconds

        /** Desktop's: this long without a frame and the socket is taken for dead. */
        private val SILENCE_LIMIT: Duration = 60.seconds
        private val SILENCE_LIMIT_HIDDEN: Duration = PING_INTERVAL_HIDDEN + 35.seconds

        /** How long a socket gets to answer a ping after the phone changed networks. */
        private val NETWORK_CHANGE_LIMIT: Duration = 10.seconds

        /** Desktop's numbers: delay doubles from 1 s to 32 s, so fifteen attempts span about six minutes. */
        private const val MAX_RECONNECT_ATTEMPTS = 15

        /** Errors where reconnecting repeats the same rejection. */
        private val NON_RECOVERABLE_ERROR_CODES = setOf("server_full")
    }
}
