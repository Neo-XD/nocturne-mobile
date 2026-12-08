package com.nocturne.music.spotifynative

import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.net.Uri
import android.os.Build
import android.util.Log
import androidx.annotation.Keep
import com.nocturne.music.data.Http
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.nio.ByteBuffer
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import java.util.Locale
import java.util.UUID

sealed interface SquareSpotifyState {
    data object SignedOut : SquareSpotifyState
    data object Authorizing : SquareSpotifyState
    data object Connecting : SquareSpotifyState
    data class Connected(val username: String) : SquareSpotifyState
    data class Failed(val message: String) : SquareSpotifyState
}

data class SquareConnectDevice(
    val id: String,
    val name: String,
    val type: String,
    val isActive: Boolean,
    val volume: Int,
)

/**
 * Manages Square's native Rust Spotify engine ([NativeBridge] / `libsquarecore.so`) on Android:
 * one-click keymaster OAuth PKCE (`127.0.0.1:5588/login`), persistent librespot session,
 * Connect receiver & remote control, Pathfinder/spclient library, and scrobbling.
 */
object SquareSpotifyEngine {
    private const val TAG = "SquareSpotifyEngine"
    const val CLIENT_ID = "65b708073fc0480ea92a077233ca87bd"
    private const val REDIRECT_PORT = 5588
    private const val REDIRECT_URI = "http://127.0.0.1:$REDIRECT_PORT/login"
    private const val AUTHORIZE_URL = "https://accounts.spotify.com/authorize"
    private const val TOKEN_URL = "https://accounts.spotify.com/api/token"
    private const val PREFS_NAME = "square_spotify_engine"
    private const val KEY_DEVICE_ID = "device_id"
    private const val KEY_REFRESH_TOKEN = "refresh_token"
    private const val KEY_ACCESS_TOKEN = "access_token"
    private const val KEY_EXPIRES_AT = "expires_at_ms"

    private val SCOPES = listOf(
        "app-remote-control",
        "playlist-modify",
        "playlist-modify-private",
        "playlist-modify-public",
        "playlist-read",
        "playlist-read-collaborative",
        "playlist-read-private",
        "streaming",
        "user-follow-modify",
        "user-follow-read",
        "user-library-modify",
        "user-library-read",
        "user-modify",
        "user-modify-playback-state",
        "user-modify-private",
        "user-personalized",
        "user-read-currently-playing",
        "user-read-email",
        "user-read-play-history",
        "user-read-playback-position",
        "user-read-playback-state",
        "user-read-private",
        "user-read-recently-played",
        "user-top-read",
    )

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val random = SecureRandom()

    private val _state = MutableStateFlow<SquareSpotifyState>(SquareSpotifyState.SignedOut)
    val state: StateFlow<SquareSpotifyState> = _state.asStateFlow()

    private val _devices = MutableStateFlow<List<SquareConnectDevice>>(emptyList())
    val devices: StateFlow<List<SquareConnectDevice>> = _devices.asStateFlow()

    @Volatile
    private var appContext: Context? = null

    @Volatile
    private var nativeReady = false

    private var authJob: Job? = null
    private var activeServer: ServerSocket? = null
    private val audioSink = SquareAudioSink()
    private val eventListeners = java.util.concurrent.CopyOnWriteArraySet<NativeEvents>()

    val isConnected: Boolean
        get() = nativeReady && NativeBridge.isConnected

    fun hasSavedCredentials(context: Context): Boolean =
        File(File(context.applicationContext.filesDir, "spotify_native_creds"), "credentials.json").exists()

    fun addEventsListener(listener: NativeEvents) {
        eventListeners.add(listener)
    }

    fun removeEventsListener(listener: NativeEvents) {
        eventListeners.remove(listener)
    }

    fun setAudioDuck(factor: Float) {
        audioSink.setDuck(factor)
    }

    private val eventsListener = object : NativeEvents {
        override fun onEvent(type: String, uri: String, positionMs: Long) {
            Log.d(TAG, "event type=$type uri=$uri pos=$positionMs")
            for (l in eventListeners) {
                runCatching { l.onEvent(type, uri, positionMs) }
            }
        }
    }

    /** Initializes native context and auto-starts if cached librespot credentials exist. */
    fun init(context: Context) {
        val app = context.applicationContext
        appContext = app
        if (!ensureNativeLoaded(app)) return
        val credsDir = File(app.filesDir, "spotify_native_creds")
        val credsFile = File(credsDir, "credentials.json")
        if (credsFile.exists()) {
            scope.launch {
                val refreshed = refreshAccessTokenIfNeeded(app).orEmpty()
                startEngine(app, refreshed)
            }
        }
    }

    /** Re-starts the native Spotify engine using saved credentials when switching into Spotify mode. */
    fun ensureStarted(context: Context) {
        val cur = _state.value
        if (cur is SquareSpotifyState.Connected || cur is SquareSpotifyState.Connecting || cur is SquareSpotifyState.Authorizing) {
            return
        }
        init(context)
    }

    /** Shuts down the native Spotify engine without erasing saved credentials (used when switching to YTM mode). */
    fun stopEngine() {
        authJob?.cancel()
        runCatching { activeServer?.close() }
        activeServer = null
        scope.launch {
            runCatching {
                if (nativeReady) NativeBridge.shutdown()
            }
            _devices.value = emptyList()
            _state.value = SquareSpotifyState.SignedOut
        }
    }

    private fun ensureNativeLoaded(context: Context): Boolean {
        if (nativeReady) return true
        return runCatching {
            NativeBridge.initContext(context)
            NativeBridge.setAudioOutput(audioSink)
            nativeReady = true
            true
        }.onFailure { err ->
            Log.e(TAG, "Failed to load squarecore JNI: ${err.message}", err)
            _state.value = SquareSpotifyState.Failed("Native engine unavailable: ${err.message}")
        }.getOrDefault(false)
    }

    /** Launches one-click Spotify OAuth PKCE in the system browser and starts the native engine. */
    fun signIn(context: Context) {
        val app = context.applicationContext
        appContext = app
        if (!ensureNativeLoaded(app)) return
        authJob?.cancel()
        runCatching { activeServer?.close() }
        activeServer = null
        authJob = scope.launch {
            runOAuthSignIn(app)
        }
    }

    fun signOut() {
        authJob?.cancel()
        runCatching { activeServer?.close() }
        activeServer = null
        scope.launch {
            runCatching {
                if (nativeReady) NativeBridge.shutdown()
            }
            appContext?.let { ctx ->
                ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
                    .remove(KEY_ACCESS_TOKEN)
                    .remove(KEY_REFRESH_TOKEN)
                    .remove(KEY_EXPIRES_AT)
                    .apply()
                File(ctx.filesDir, "spotify_native_creds").deleteRecursively()
            }
            _devices.value = emptyList()
            _state.value = SquareSpotifyState.SignedOut
        }
    }

    fun refreshDevices() {
        if (!nativeReady || !NativeBridge.isConnected) return
        scope.launch {
            runCatching {
                val raw = NativeBridge.remoteDevices()
                val arr = JSONArray(raw)
                val list = buildList {
                    for (i in 0 until arr.length()) {
                        val obj = arr.optJSONObject(i) ?: continue
                        add(
                            SquareConnectDevice(
                                id = obj.optString("id"),
                                name = obj.optString("name", "Spotify Device"),
                                type = obj.optString("type", "Unknown"),
                                isActive = obj.optBoolean("is_active", false),
                                volume = obj.optInt("volume", 0),
                            ),
                        )
                    }
                }
                _devices.value = list
            }.onFailure { err ->
                Log.w(TAG, "refreshDevices failed: ${err.message}")
            }
        }
    }

    suspend fun fetchRootlistJson(): String? = withContext(Dispatchers.IO) {
        if (!nativeReady || !NativeBridge.isConnected) return@withContext null
        runCatching { NativeBridge.rootlist() }.getOrNull()
    }

    suspend fun fetchLikedSongsJson(
        variablesJson: String,
        hash: String,
        language: String = Locale.getDefault().language.ifBlank { "en" },
        appVersion: String = "1.2.50.335",
    ): String? = withContext(Dispatchers.IO) {
        if (!nativeReady || !NativeBridge.isConnected) return@withContext null
        runCatching { NativeBridge.likedSongs(variablesJson, language, hash, appVersion) }.getOrNull()
    }

    suspend fun fetchContextTracksJson(contextUri: String): String? = withContext(Dispatchers.IO) {
        if (!nativeReady || !NativeBridge.isConnected) return@withContext null
        runCatching { NativeBridge.contextTracks(contextUri) }.getOrNull()
    }

    suspend fun transferToDevice(deviceId: String): Boolean = withContext(Dispatchers.IO) {
        if (!nativeReady || !NativeBridge.isConnected) return@withContext false
        runCatching {
            NativeBridge.remoteCommand(deviceId, """{"command":{"endpoint":"transfer"}}""")
            true
        }.getOrDefault(false)
    }

    private suspend fun runOAuthSignIn(app: Context) {
        _state.value = SquareSpotifyState.Authorizing
        val verifierBytes = ByteArray(32).also { random.nextBytes(it) }
        val verifier = Base64.getUrlEncoder().withoutPadding().encodeToString(verifierBytes)
        val challenge = Base64.getUrlEncoder().withoutPadding().encodeToString(
            MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray(Charsets.US_ASCII)),
        )
        val stateToken = UUID.randomUUID().toString().replace("-", "")

        val server = runCatching {
            ServerSocket().apply {
                reuseAddress = true
                soTimeout = 5 * 60 * 1000
                bind(InetSocketAddress(InetAddress.getByName("127.0.0.1"), REDIRECT_PORT), 4)
            }
        }.getOrElse { err ->
            _state.value = SquareSpotifyState.Failed("Port $REDIRECT_PORT busy: ${err.message}")
            return
        }
        activeServer = server

        val authUrl = AUTHORIZE_URL.toHttpUrl().newBuilder()
            .addQueryParameter("client_id", CLIENT_ID)
            .addQueryParameter("response_type", "code")
            .addQueryParameter("redirect_uri", REDIRECT_URI)
            .addQueryParameter("code_challenge_method", "S256")
            .addQueryParameter("code_challenge", challenge)
            .addQueryParameter("state", stateToken)
            .addQueryParameter("scope", SCOPES.joinToString(" "))
            .build()
            .toString()

        withContext(Dispatchers.Main) {
            runCatching {
                val intent = Intent(Intent.ACTION_VIEW, Uri.parse(authUrl)).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                app.startActivity(intent)
            }.onFailure { err ->
                _state.value = SquareSpotifyState.Failed("Could not open browser: ${err.message}")
            }
        }

        val code = try {
            awaitOAuthCode(server, stateToken)
        } finally {
            runCatching { server.close() }
            if (activeServer === server) activeServer = null
        } ?: return

        val accessToken = exchangeCodeForToken(app, code, verifier) ?: return
        startEngine(app, accessToken)
    }

    private fun awaitOAuthCode(server: ServerSocket, expectedState: String): String? {
        while (true) {
            val socket = runCatching { server.accept() }.getOrElse { err ->
                _state.value = SquareSpotifyState.Failed("Sign-in timed out or cancelled: ${err.message}")
                return null
            }
            socket.use { s ->
                s.soTimeout = 5_000
                val line = s.getInputStream().bufferedReader().readLine() ?: return@use
                val target = line.split(" ").getOrNull(1) ?: return@use
                val url = "http://127.0.0.1:$REDIRECT_PORT$target".toHttpUrlOrNull()
                val html = "<html><body style='background:#111;color:#fff;font-family:sans-serif;text-align:center;padding-top:48px'><h2>Signed in to Spotify</h2><p>You can return to Nocturne now.</p></body></html>"
                val resp = "HTTP/1.1 200 OK\r\nContent-Type: text/html; charset=utf-8\r\nContent-Length: ${html.toByteArray().size}\r\nConnection: close\r\n\r\n$html"
                s.getOutputStream().write(resp.toByteArray())
                s.getOutputStream().flush()

                if (url?.encodedPath != "/login") return@use
                val state = url.queryParameter("state")
                if (state != expectedState) {
                    _state.value = SquareSpotifyState.Failed("OAuth state mismatch")
                    return null
                }
                val error = url.queryParameter("error")
                if (!error.isNullOrBlank()) {
                    _state.value = SquareSpotifyState.Failed("Spotify sign-in denied: $error")
                    return null
                }
                val code = url.queryParameter("code")
                if (!code.isNullOrBlank()) return code
            }
        }
    }

    private fun exchangeCodeForToken(app: Context, code: String, verifier: String): String? {
        val body = FormBody.Builder()
            .add("grant_type", "authorization_code")
            .add("code", code)
            .add("redirect_uri", REDIRECT_URI)
            .add("client_id", CLIENT_ID)
            .add("code_verifier", verifier)
            .build()
        val req = Request.Builder().url(TOKEN_URL).post(body).build()
        return runCatching {
            Http.client.newCall(req).execute().use { resp ->
                val text = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    _state.value = SquareSpotifyState.Failed("Token exchange failed (${resp.code})")
                    return null
                }
                val json = JSONObject(text)
                val access = json.optString("access_token")
                val refresh = json.optString("refresh_token")
                val expiresIn = json.optLong("expires_in", 3600L)
                if (access.isBlank()) {
                    _state.value = SquareSpotifyState.Failed("Missing access token")
                    return null
                }
                app.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
                    .putString(KEY_ACCESS_TOKEN, access)
                    .apply { if (refresh.isNotBlank()) putString(KEY_REFRESH_TOKEN, refresh) }
                    .putLong(KEY_EXPIRES_AT, System.currentTimeMillis() + expiresIn * 1000L)
                    .apply()
                access
            }
        }.getOrElse { err ->
            _state.value = SquareSpotifyState.Failed("Network error: ${err.message}")
            null
        }
    }

    private fun refreshAccessTokenIfNeeded(app: Context): String? {
        val prefs = app.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val cached = prefs.getString(KEY_ACCESS_TOKEN, null)
        val expiresAt = prefs.getLong(KEY_EXPIRES_AT, 0L)
        if (!cached.isNullOrBlank() && System.currentTimeMillis() < expiresAt - 60_000L) {
            return cached
        }
        val refresh = prefs.getString(KEY_REFRESH_TOKEN, null) ?: return null
        val body = FormBody.Builder()
            .add("grant_type", "refresh_token")
            .add("refresh_token", refresh)
            .add("client_id", CLIENT_ID)
            .build()
        val req = Request.Builder().url(TOKEN_URL).post(body).build()
        return runCatching {
            Http.client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                val json = JSONObject(resp.body?.string().orEmpty())
                val access = json.optString("access_token").takeIf { it.isNotBlank() } ?: return@use null
                val newRefresh = json.optString("refresh_token").takeIf { it.isNotBlank() } ?: refresh
                val expiresIn = json.optLong("expires_in", 3600L)
                prefs.edit()
                    .putString(KEY_ACCESS_TOKEN, access)
                    .putString(KEY_REFRESH_TOKEN, newRefresh)
                    .putLong(KEY_EXPIRES_AT, System.currentTimeMillis() + expiresIn * 1000L)
                    .apply()
                access
            }
        }.getOrNull()
    }

    fun desiredBitrateKbps(): Int = when (com.nocturne.music.data.settings.AppSettings.effectiveAudioQuality) {
        com.nocturne.music.data.settings.AudioQuality.LOW -> 96
        com.nocturne.music.data.settings.AudioQuality.MEDIUM -> 160
        else -> 320
    }

    private fun startEngine(app: Context, accessToken: String) {
        _state.value = SquareSpotifyState.Connecting
        val prefs = app.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val deviceId = prefs.getString(KEY_DEVICE_ID, null) ?: UUID.randomUUID().toString().also {
            prefs.edit().putString(KEY_DEVICE_ID, it).apply()
        }
        val credsDir = File(app.filesDir, "spotify_native_creds").apply { mkdirs() }
        val cacheDir = File(app.cacheDir, "spotify_native_cache").apply { mkdirs() }
        val deviceName = "Nocturne (${Build.MODEL})"
        val lang = Locale.getDefault().language.ifBlank { "en" }

        runCatching {
            NativeBridge.start(
                clientId = CLIENT_ID,
                deviceName = deviceName,
                deviceId = deviceId,
                accessToken = accessToken,
                credentialsDir = credsDir.absolutePath,
                cacheDir = cacheDir.absolutePath,
                language = lang,
                bitrateKbps = desiredBitrateKbps(),
                crossfadeMs = 0,
                listener = eventsListener,
            )
            val user = runCatching { NativeBridge.username() }.getOrDefault("").ifBlank { "Spotify" }
            _state.value = SquareSpotifyState.Connected(user)
            refreshDevices()
        }.onFailure { err ->
            Log.e(TAG, "NativeBridge.start failed: ${err.message}", err)
            _state.value = SquareSpotifyState.Failed(err.message ?: "Connection failed")
        }
    }

    /** Android AudioTrack sink invoked directly from `spotify-native/src/sink.rs`. */
    @Keep
    private class SquareAudioSink {
        private var track: AudioTrack? = null
        private var currentRate = 0
        private var currentChannels = 0
        @Volatile
        private var duckGain = 1.0f

        fun setDuck(factor: Float) {
            duckGain = factor.coerceIn(0f, 1f)
            synchronized(this) {
                runCatching { track?.setVolume(duckGain) }
            }
        }

        @Keep
        fun start() {
            synchronized(this) {
                runCatching { track?.play() }
            }
        }

        @Keep
        fun stop() {
            synchronized(this) {
                runCatching {
                    track?.pause()
                    track?.flush()
                }
            }
        }

        @Keep
        fun write(buffer: ByteBuffer, sizeInBytes: Int, sampleRate: Int, channels: Int) {
            writePcm(buffer, sizeInBytes, sampleRate, channels)
        }

        @Keep
        fun writeVoice(buffer: ByteBuffer, sizeInBytes: Int, sampleRate: Int, channels: Int) {
            writePcm(buffer, sizeInBytes, sampleRate, channels)
        }

        private fun writePcm(buffer: ByteBuffer, sizeInBytes: Int, sampleRate: Int, channels: Int) {
            if (sizeInBytes <= 0) return
            val audioTrack = synchronized(this) {
                if (track == null || currentRate != sampleRate || currentChannels != channels) {
                    runCatching { track?.release() }
                    val channelMask = if (channels == 1) AudioFormat.CHANNEL_OUT_MONO else AudioFormat.CHANNEL_OUT_STEREO
                    val minBuf = AudioTrack.getMinBufferSize(sampleRate, channelMask, AudioFormat.ENCODING_PCM_16BIT)
                        .coerceAtLeast(16_384)
                    track = AudioTrack.Builder()
                        .setAudioAttributes(
                            AudioAttributes.Builder()
                                .setUsage(AudioAttributes.USAGE_MEDIA)
                                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                                .build(),
                        )
                        .setAudioFormat(
                            AudioFormat.Builder()
                                .setSampleRate(sampleRate)
                                .setChannelMask(channelMask)
                                .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                                .build(),
                        )
                        .setBufferSizeInBytes(minBuf * 2)
                        .setTransferMode(AudioTrack.MODE_STREAM)
                        .build()
                        .also {
                            it.setVolume(duckGain)
                            it.play()
                        }
                    currentRate = sampleRate
                    currentChannels = channels
                }
                track
            } ?: return
            buffer.position(0)
            buffer.limit(sizeInBytes)
            audioTrack.write(buffer, sizeInBytes, AudioTrack.WRITE_BLOCKING)
        }
    }
}
