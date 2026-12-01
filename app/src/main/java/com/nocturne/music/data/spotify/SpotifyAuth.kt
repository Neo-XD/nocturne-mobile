package com.nocturne.music.data.spotify

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.core.net.toUri
import com.nocturne.music.auth.AuthStore
import com.nocturne.music.data.Http
import java.io.IOException
import java.net.BindException
import java.net.InetAddress
import java.net.ServerSocket
import java.net.SocketTimeoutException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl

sealed interface SpotifyAuthState {
    data object SignedOut : SpotifyAuthState
    data object Authorizing : SpotifyAuthState
    data class SignedIn(val displayName: String?) : SpotifyAuthState
    data class Failed(val reason: SpotifyAuthFailure) : SpotifyAuthState
}

enum class SpotifyAuthFailure {
    DENIED,
    STATE_MISMATCH,
    TIMEOUT,
    PORT_IN_USE,
    NO_BROWSER,
    NOT_ALLOWLISTED,
    REJECTED,
    NETWORK,
}

object SpotifyAuth {
    private const val TAG = "SpotifyAuth"
    private const val CALLBACK_TIMEOUT_MS = 5 * 60 * 1000
    // Room for a browser preconnect queued beside the real redirect.
    private const val LOOPBACK_BACKLOG = 4
    private const val TOKEN_URL = "https://accounts.spotify.com/api/token"
    private const val API_BASE_URL = "https://api.spotify.com/"

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val refreshMutex = Mutex()
    private val attemptLock = Any()
    private val _state = MutableStateFlow<SpotifyAuthState>(SpotifyAuthState.SignedOut)
    val state: StateFlow<SpotifyAuthState> = _state.asStateFlow()

    val savedClientId: String
        get() = authStore?.spotifyClientId.orEmpty()

    @Volatile
    private var authStore: AuthStore? = null

    private var activeAttempt: Job? = null
    private var activeServer: ServerSocket? = null

    private val tokenClient by lazy {
        SpotifyTokenClient(Http.client, TOKEN_URL.toHttpUrl(), API_BASE_URL.toHttpUrl())
    }

    fun init(authStore: AuthStore) {
        this.authStore = authStore
        _state.value = if (authStore.spotifyTokens != null) {
            SpotifyAuthState.SignedIn(authStore.spotifyDisplayName)
        } else {
            SpotifyAuthState.SignedOut
        }
    }

    fun signIn(context: Context, clientId: String, page: CallbackPage) {
        val store = authStore ?: error("SpotifyAuth.init must be called before signIn")
        val trimmedId = clientId.trim()
        store.spotifyClientId = trimmedId
        val appContext = context.applicationContext
        synchronized(attemptLock) {
            cancelActiveAttemptLocked()
            activeAttempt = scope.launch {
                runSignIn(appContext, store, trimmedId, page)
            }
        }
    }

    suspend fun accessToken(): String? {
        val store = authStore ?: return null
        val tokens = store.spotifyTokens ?: return null
        val clientId = store.spotifyClientId?.takeIf { it.isNotBlank() } ?: return null
        if (!needsRefresh(tokens.expiresAtMs, System.currentTimeMillis())) {
            return tokens.accessToken
        }
        return refreshMutex.withLock {
            val current = store.spotifyTokens ?: return@withLock null
            val currentClientId = store.spotifyClientId?.takeIf { it.isNotBlank() } ?: return@withLock null
            if (!needsRefresh(current.expiresAtMs, System.currentTimeMillis())) {
                return@withLock current.accessToken
            }
            when (val result = tokenClient.refresh(currentClientId, current.refreshToken, System.currentTimeMillis())) {
                is RefreshResult.Refreshed -> {
                    store.spotifyTokens = result.tokens
                    result.tokens.accessToken
                }
                RefreshResult.Revoked -> {
                    Log.w(TAG, "spotify token refresh revoked")
                    store.clearSpotifyOAuth()
                    _state.value = SpotifyAuthState.SignedOut
                    null
                }
                RefreshResult.Failed -> {
                    Log.w(TAG, "spotify token refresh failed")
                    null
                }
            }
        }
    }

    fun signOut() {
        synchronized(attemptLock) {
            cancelActiveAttemptLocked()
        }
        authStore?.clearSpotifyOAuth()
        _state.value = SpotifyAuthState.SignedOut
    }

    fun dismissFailure() {
        if (_state.value !is SpotifyAuthState.Failed) return
        val store = authStore
        _state.value = if (store?.spotifyTokens != null) {
            SpotifyAuthState.SignedIn(store.spotifyDisplayName)
        } else {
            SpotifyAuthState.SignedOut
        }
    }

    private suspend fun runSignIn(
        appContext: Context,
        store: AuthStore,
        clientId: String,
        page: CallbackPage,
    ) {
        val server = bindLoopbackSocket() ?: return
        val myJob = currentCoroutineContext()[Job]
        val registered = synchronized(attemptLock) {
            if (activeAttempt === myJob) {
                activeServer = server
                true
            } else {
                false
            }
        }
        if (!registered) {
            closeQuietly(server)
            return
        }
        val callback = try {
            awaitLoopbackCallback(appContext, server, clientId, page) ?: return
        } finally {
            synchronized(attemptLock) {
                if (activeServer === server) activeServer = null
            }
            closeQuietly(server)
        }
        completeSignIn(store, clientId, callback.code, callback.verifier)
    }

    private suspend fun bindLoopbackSocket(): ServerSocket? =
        try {
            ServerSocket(SPOTIFY_LOOPBACK_PORT, LOOPBACK_BACKLOG, InetAddress.getByName("127.0.0.1"))
        } catch (_: BindException) {
            if (currentCoroutineContext().isActive) fail(SpotifyAuthFailure.PORT_IN_USE)
            null
        } catch (_: IOException) {
            if (currentCoroutineContext().isActive) fail(SpotifyAuthFailure.NETWORK)
            null
        }

    private data class VerifiedCode(val code: String, val verifier: String)

    private suspend fun awaitLoopbackCallback(
        appContext: Context,
        server: ServerSocket,
        clientId: String,
        page: CallbackPage,
    ): VerifiedCode? {
        server.soTimeout = CALLBACK_TIMEOUT_MS
        _state.value = SpotifyAuthState.Authorizing
        val verifier = newCodeVerifier()
        val oauthState = newCodeVerifier()
        val url = authorizeUrl(clientId, codeChallenge(verifier), oauthState)
        if (!openBrowser(appContext, url)) return null
        val result = try {
            awaitCallback(server, oauthState, page)
        } catch (_: SocketTimeoutException) {
            fail(SpotifyAuthFailure.TIMEOUT)
            return null
        } catch (_: IOException) {
            // Cancelled attempts close the socket, which surfaces here as a SocketException.
            if (currentCoroutineContext().isActive) fail(SpotifyAuthFailure.NETWORK)
            return null
        }
        return when (result) {
            is SpotifyCallback.Code -> VerifiedCode(result.code, verifier)
            is SpotifyCallback.Denied -> {
                fail(SpotifyAuthFailure.DENIED)
                null
            }
            is SpotifyCallback.Invalid -> {
                fail(SpotifyAuthFailure.STATE_MISMATCH)
                null
            }
        }
    }

    private suspend fun openBrowser(appContext: Context, url: String): Boolean =
        try {
            withContext(Dispatchers.Main) {
                val intent = Intent(Intent.ACTION_VIEW, url.toUri())
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                appContext.startActivity(intent)
            }
            true
        } catch (_: ActivityNotFoundException) {
            fail(SpotifyAuthFailure.NO_BROWSER)
            false
        }

    private suspend fun completeSignIn(
        store: AuthStore,
        clientId: String,
        code: String,
        verifier: String,
    ) {
        try {
            val tokens = tokenClient.exchange(clientId, code, verifier, System.currentTimeMillis())
            val name = tokenClient.displayName(tokens.accessToken)
            if (!currentCoroutineContext().isActive) return
            store.spotifyTokens = tokens
            store.spotifyDisplayName = name
            _state.value = SpotifyAuthState.SignedIn(name)
            Log.i(TAG, "spotify sign-in succeeded")
        } catch (e: SpotifyAuthException) {
            if (!currentCoroutineContext().isActive) return
            when (e.httpCode) {
                403 -> {
                    store.clearSpotifyOAuth()
                    fail(SpotifyAuthFailure.NOT_ALLOWLISTED)
                }
                in 400..499 -> fail(SpotifyAuthFailure.REJECTED)
                else -> fail(SpotifyAuthFailure.NETWORK)
            }
        } catch (_: IOException) {
            if (currentCoroutineContext().isActive) {
                fail(SpotifyAuthFailure.NETWORK)
            }
        }
    }

    private fun cancelActiveAttemptLocked() {
        activeAttempt?.cancel()
        activeAttempt = null
        activeServer?.let(::closeQuietly)
        activeServer = null
    }

    private fun fail(reason: SpotifyAuthFailure) {
        Log.w(TAG, "spotify sign-in failed: $reason")
        _state.value = SpotifyAuthState.Failed(reason)
    }

    private fun closeQuietly(server: ServerSocket) {
        try {
            server.close()
        } catch (e: IOException) {
            Log.w(TAG, "loopback socket close failed", e)
        }
    }
}
