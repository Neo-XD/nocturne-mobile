package com.nocturne.music.data.devicelink

import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.Build
import android.os.SystemClock
import com.nocturne.music.BuildConfig
import com.nocturne.music.auth.AuthStore
import com.nocturne.music.data.DebugLog as Log
import com.nocturne.music.data.listentogether.ListenTogether
import com.nocturne.music.data.listentogether.limusic.ClaimResult
import com.nocturne.music.data.listentogether.limusic.DeviceLinkSession
import com.nocturne.music.data.listentogether.limusic.LinkConnection
import com.nocturne.music.data.listentogether.limusic.LinkEvent
import com.nocturne.music.data.listentogether.limusic.LinkSend
import com.nocturne.music.data.listentogether.limusic.LinkState
import com.nocturne.music.data.listentogether.limusic.LinkStatus
import com.nocturne.music.data.listentogether.limusic.ListenTogetherClient
import com.nocturne.music.data.listentogether.limusic.PairStartResult
import com.nocturne.music.data.listentogether.limusic.PlaybackActionPayload
import com.nocturne.music.data.listentogether.limusic.RemoteAction
import com.nocturne.music.data.listentogether.relayUrls
import com.nocturne.music.data.settings.AppColorScheme
import com.nocturne.music.data.settings.AppSettings
import com.nocturne.music.data.settings.ThemeMode
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.websocket.WebSockets
import java.security.SecureRandom
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * App-scoped coordinator for Play Anywhere (device link) over the Limusic relay.
 * Persists the link secret in encrypted [AuthStore] and keeps the session out of the way of Listen Together rooms.
 */
object DeviceLink {
    private const val TAG = "DeviceLink"
    private const val SECRET_BYTES = 32
    private const val CONNECT_WAIT_MS = 8_000L

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val appVisible = MutableStateFlow(true)
    private val online = MutableStateFlow(true)
    private val networkSwitches = MutableSharedFlow<Unit>(extraBufferCapacity = 4)

    @Volatile
    private var authStore: AuthStore? = null

    @Volatile
    private var serverOverride: String = ""

    private val http: HttpClient by lazy {
        HttpClient(OkHttp) {
            install(WebSockets)
            engine {
                config {
                    connectTimeout(10, TimeUnit.SECONDS)
                    readTimeout(0, TimeUnit.MILLISECONDS)
                }
            }
        }
    }

    private val client: ListenTogetherClient by lazy {
        ListenTogetherClient(
            http = http,
            serverUrls = {
                val chosen = serverOverride.ifBlank { ListenTogether.customServerUrl.value }
                relayUrls(chosen, BuildConfig.LISTEN_TOGETHER_SERVER)
            },
            elapsedRealtime = SystemClock::elapsedRealtime,
            appVisible = appVisible,
            hasNetwork = online,
            networkChanges = networkSwitches,
            log = { Log.d(TAG, it) },
        )
    }

    private val session: DeviceLinkSession by lazy {
        DeviceLinkSession(
            client = client,
            onServerOverride = { serverOverride = it },
            log = { Log.d(TAG, it) },
        )
    }

    val state: StateFlow<LinkState> get() = session.state
    val events: SharedFlow<LinkEvent> get() = session.events

    private val _takeOverRequests = MutableSharedFlow<Unit>(extraBufferCapacity = 4)
    val takeOverRequests: SharedFlow<Unit> = _takeOverRequests.asSharedFlow()

    private val _pendingLinkCode = MutableStateFlow<String?>(null)
    val pendingLinkCode: StateFlow<String?> = _pendingLinkCode

    private val themePeers = ConcurrentHashMap<String, Boolean>()

    @Volatile
    private var themeSyncStarted = false

    /** Extracts a 6-char pairing code from a `nocturne://link?code=XXXXXX` QR deep link. */
    fun consumeLinkIntent(intent: Intent?) {
        val data = intent?.data ?: return
        val scheme = data.scheme?.lowercase()
        val host = data.host?.lowercase()
        if ((scheme == "nocturne" || scheme == "limusic") && host == "link") {
            val code = normalizePairCode(data.getQueryParameter("code").orEmpty())
            if (code.length == PAIR_CODE_LENGTH) {
                _pendingLinkCode.value = code
            }
        }
    }

    fun clearPendingLinkCode() {
        _pendingLinkCode.value = null
    }

    val isLinked: Boolean
        get() = !authStore?.deviceLinkSecret.isNullOrBlank()

    val deviceId: String
        get() = authStore?.deviceLinkDeviceId?.takeIf { it.isNotBlank() } ?: ensureDeviceId()

    val deviceName: String
        get() = authStore?.deviceLinkDeviceName?.takeIf { it.isNotBlank() } ?: defaultDeviceName()

    fun init(context: Context, store: AuthStore) {
        authStore = store
        ensureDeviceId()
        watchNetwork(context.applicationContext)
        startThemeSync()
        if (AppSettings.musicSource.value == "spotify") return
        val secret = store.deviceLinkSecret?.takeIf { it.isNotBlank() } ?: return
        val server = store.deviceLinkServer.orEmpty()
        session.open(server = server, secret = secret, deviceId = deviceId, name = deviceName)
    }

    private fun startThemeSync() {
        if (themeSyncStarted) return
        themeSyncStarted = true
        scope.launch {
            session.events.collect { event ->
                when (event) {
                    LinkEvent.Joined -> {
                        themePeers.clear()
                        sendHelloToOnlinePeers(reply = true)
                    }
                    is LinkEvent.PeerOnline -> {
                        if (event.userId != deviceId) {
                            sendHello(event.userId, reply = true)
                        }
                    }
                    is LinkEvent.Sync -> onSync(event.from, event.action)
                    else -> Unit
                }
            }
        }
    }

    private fun onSync(from: String, action: RemoteAction) {
        when (action) {
            is RemoteAction.SyncHello -> {
                themePeers[from] = action.theme
                if (action.reply) sendHello(from, reply = false)
                if (action.theme) sendTheme(from)
                if (action.folders) sendFolders(from)
            }
            is RemoteAction.SyncFolders -> {
                com.nocturne.music.data.folders.PlaylistFolderStore.mergeSyncPayload(
                    com.nocturne.music.data.folders.SyncFoldersPayload(
                        v = action.v,
                        atMs = action.atMs,
                        folders = action.folders.map { f ->
                            com.nocturne.music.data.folders.PlaylistFolder(
                                id = f.id,
                                name = f.name,
                                parentId = f.parentId,
                                playlistIds = f.playlistIds,
                                createdAtMs = f.createdAtMs,
                                updatedAtMs = f.updatedAtMs,
                            )
                        },
                        deleted = action.deleted.map { d ->
                            com.nocturne.music.data.folders.PlaylistFolderTombstone(
                                id = d.id,
                                atMs = d.atMs,
                            )
                        },
                    ),
                )
            }
            is RemoteAction.SyncTheme -> {
                if (!AppSettings.matchLinkedTheme.value) return
                if (action.atMs <= AppSettings.themeUpdatedAtMs()) return
                AppSettings.setThemeUpdatedAtMs(action.atMs)
                action.theme?.let { id ->
                    AppColorScheme.fromId(id)?.let { AppSettings.setColorScheme(it, fromSync = true) }
                }
                when (action.mode?.lowercase()) {
                    "light" -> AppSettings.setThemeMode(ThemeMode.LIGHT, fromSync = true)
                    "dark" -> AppSettings.setThemeMode(ThemeMode.DARK, fromSync = true)
                    "system" -> AppSettings.setThemeMode(ThemeMode.SYSTEM, fromSync = true)
                }
                val parsedAccent = parseSyncedAccent(action.accent)
                AppSettings.setAccentColorHex(parsedAccent, fromSync = true)
            }
            else -> Unit
        }
    }

    private fun sendHelloToOnlinePeers(reply: Boolean) {
        val self = deviceId
        for (peer in session.state.value.users) {
            if (peer.userId != self && peer.isConnected) {
                sendHello(peer.userId, reply = reply)
            }
        }
    }

    private fun sendHello(to: String, reply: Boolean) {
        session.remote(
            RemoteAction.SyncHello(
                reply = reply,
                history = false,
                searches = false,
                theme = AppSettings.matchLinkedTheme.value,
                folders = true,
                playsSince = 0L,
            ),
            to = to,
        )
    }

    private fun sendTheme(to: String) {
        val mode = when (AppSettings.themeMode.value) {
            ThemeMode.LIGHT -> "light"
            ThemeMode.DARK -> "dark"
            ThemeMode.SYSTEM -> "system"
        }
        val accentStr = when (val hex = AppSettings.accentColorHex.value) {
            null -> null
            AppSettings.ACCENT_MONOCHROME -> "monochrome"
            else -> String.format("#%06x", hex and 0xFFFFFFL)
        }
        session.remote(
            RemoteAction.SyncTheme(
                theme = AppSettings.colorScheme.value.id,
                mode = mode,
                accent = accentStr,
                atMs = AppSettings.themeUpdatedAtMs(),
            ),
            to = to,
        )
    }

    private fun parseSyncedAccent(raw: String?): Long? {
        val trimmed = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        if (trimmed.equals("monochrome", ignoreCase = true)) return AppSettings.ACCENT_MONOCHROME
        val hex = trimmed.removePrefix("#")
        if (hex.length == 6) {
            val rgb = hex.toLongOrNull(16) ?: return null
            return 0xFF000000L or rgb
        }
        return null
    }

    /** Pushes the local playlist folders snapshot to all connected linked peers. */
    fun pushFolders() {
        if (session.state.value.connection != LinkConnection.CONNECTED) return
        val self = deviceId
        for (peer in session.state.value.users) {
            if (peer.userId != self && peer.isConnected) {
                sendFolders(peer.userId)
            }
        }
    }

    private fun sendFolders(to: String) {
        val snap = com.nocturne.music.data.folders.PlaylistFolderStore.exportSyncPayload()
        session.remote(
            RemoteAction.SyncFolders(
                v = snap.v,
                atMs = snap.atMs,
                folders = snap.folders.map { f ->
                    com.nocturne.music.data.listentogether.limusic.SyncedFolder(
                        id = f.id,
                        name = f.name,
                        parentId = f.parentId,
                        playlistIds = f.playlistIds,
                        createdAtMs = f.createdAtMs,
                        updatedAtMs = f.updatedAtMs,
                    )
                },
                deleted = snap.deleted.map { d ->
                    com.nocturne.music.data.listentogether.limusic.SyncedFolderTombstone(
                        id = d.id,
                        atMs = d.atMs,
                    )
                },
            ),
            to = to,
        )
    }

    /** Pushes the local colour scheme and light/dark mode to linked peers that opted into theme sync. */
    fun pushTheme() {
        if (session.state.value.connection != LinkConnection.CONNECTED) return
        val self = deviceId
        for (peer in session.state.value.users) {
            if (peer.userId != self && peer.isConnected && themePeers[peer.userId] == true) {
                sendTheme(peer.userId)
            }
        }
    }

    /** Broadcasts updated theme-sync preference to online linked peers. */
    fun onMatchThemeChanged(on: Boolean) {
        if (session.state.value.connection != LinkConnection.CONNECTED) return
        val self = deviceId
        for (peer in session.state.value.users) {
            if (peer.userId != self && peer.isConnected) {
                session.remote(
                    RemoteAction.SyncHello(
                        reply = false,
                        history = false,
                        searches = false,
                        theme = on,
                        playsSince = 0L,
                    ),
                    to = peer.userId,
                )
            }
        }
    }

    /** Closes the Play Anywhere relay socket while in Spotify mode without erasing pairing secrets. */
    fun suspendForSpotifyMode() {
        session.close()
    }

    /** Re-opens the Play Anywhere relay socket when returning to YouTube Music mode. */
    fun resumeForYtmMode() {
        val store = authStore ?: return
        val secret = store.deviceLinkSecret?.takeIf { it.isNotBlank() } ?: return
        if (session.state.value.connection == LinkConnection.OFF) {
            session.open(
                server = store.deviceLinkServer.orEmpty(),
                secret = secret,
                deviceId = deviceId,
                name = deviceName,
            )
        }
    }

    fun setAppVisible(visible: Boolean) {
        appVisible.value = visible
    }

    /** Generates a 6-char pairing code; creates a fresh link room first if this phone isn't linked yet. */
    suspend fun pairStart(server: String = ""): PairStartResult {
        val store = authStore ?: return PairStartResult.NotConnected
        val secret = store.deviceLinkSecret?.takeIf { it.isNotBlank() } ?: newSecret().also {
            store.deviceLinkSecret = it
            store.deviceLinkServer = server
        }
        val targetServer = store.deviceLinkServer.orEmpty().ifBlank { server }
        if (session.state.value.connection != LinkConnection.CONNECTED) {
            session.open(server = targetServer, secret = secret, deviceId = deviceId, name = deviceName)
            val connected = withTimeoutOrNull(CONNECT_WAIT_MS) {
                session.state.first { it.connection == LinkConnection.CONNECTED || it.connection == LinkConnection.UNSUPPORTED }
            }
            if (connected?.connection != LinkConnection.CONNECTED) {
                return if (connected?.connection == LinkConnection.UNSUPPORTED) {
                    PairStartResult.Unsupported
                } else {
                    PairStartResult.NotConnected
                }
            }
        }
        return session.pairStart()
    }

    /** Claims a 6-char pairing code from another device, persists the secret, and joins the link room. */
    suspend fun pairClaim(code: String, server: String = ""): ClaimResult {
        val store = authStore ?: return ClaimResult.Unreachable
        val normalized = normalizePairCode(code)
        if (normalized.length != PAIR_CODE_LENGTH) return ClaimResult.InvalidCode
        val result = session.claim(server = server, code = normalized)
        if (result is ClaimResult.Paired) {
            store.deviceLinkSecret = result.secret
            store.deviceLinkServer = server
            session.open(server = server, secret = result.secret, deviceId = deviceId, name = deviceName)
        }
        return result
    }

    fun renameDevice(newName: String) {
        val cleaned = newName.trim().take(48)
        if (cleaned.isEmpty()) return
        val store = authStore ?: return
        store.deviceLinkDeviceName = cleaned
        val secret = store.deviceLinkSecret?.takeIf { it.isNotBlank() } ?: return
        session.close()
        session.open(server = store.deviceLinkServer.orEmpty(), secret = secret, deviceId = deviceId, name = cleaned)
    }

    fun unlinkDevice(targetDeviceId: String) = session.unlink(targetDeviceId)

    fun unlinkSelf() {
        session.leave()
        authStore?.clearDeviceLink()
    }

    /** Called by [DeviceLinkSync] when another device kicks this phone from the link room. */
    internal fun handleKicked() {
        authStore?.clearDeviceLink()
    }

    /** Hands playback to another linked device by sending it [RemoteAction.TakeOver]. */
    fun playOn(targetDeviceId: String) {
        if (targetDeviceId == deviceId) {
            continueHere()
        } else {
            session.remote(RemoteAction.TakeOver, to = targetDeviceId)
        }
    }

    /** Pulls playback from the active remote player onto this phone. */
    fun continueHere() {
        _takeOverRequests.tryEmit(Unit)
    }

    fun remote(action: RemoteAction, to: String? = null) = session.remote(action, to = to)

    fun publish(payload: PlaybackActionPayload): LinkSend = session.publish(payload)

    fun publishStatus(status: LinkStatus) = session.publishStatus(status)

    fun positionNow(): Long = session.positionNow()

    private fun ensureDeviceId(): String {
        val store = authStore
        val existing = store?.deviceLinkDeviceId?.takeIf { it.isNotBlank() }
        if (existing != null) return existing
        val fresh = UUID.randomUUID().toString()
        store?.deviceLinkDeviceId = fresh
        return fresh
    }

    private fun watchNetwork(appContext: Context) {
        val cm = appContext.getSystemService(ConnectivityManager::class.java) ?: return
        val active = cm.getNetworkCapabilities(cm.activeNetwork)
        online.value = active?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
        cm.registerDefaultNetworkCallback(
            object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    online.value = true
                    networkSwitches.tryEmit(Unit)
                }

                override fun onLost(network: Network) {
                    online.value = false
                }
            },
        )
    }

    internal const val PAIR_CODE_LENGTH = 6

    internal fun normalizePairCode(raw: String): String =
        raw.trim().uppercase().filter { it.isLetterOrDigit() }

    private fun defaultDeviceName(): String =
        Build.MODEL?.takeIf { it.isNotBlank() } ?: "Android"

    private fun newSecret(): String {
        val bytes = ByteArray(SECRET_BYTES)
        SecureRandom().nextBytes(bytes)
        return bytes.joinToString("") { "%02x".format(it) }
    }
}
