package com.nocturne.music.data.spotify

import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

const val SPOTIFY_REDIRECT_URI = "http://127.0.0.1:8888/callback"
const val SPOTIFY_LOOPBACK_PORT = 8888

val SPOTIFY_SCOPES: List<String> = listOf(
    "user-read-private",
    "user-read-email",
    "user-library-read",
    "user-library-modify",
    "playlist-read-private",
    "playlist-read-collaborative",
    "playlist-modify-public",
    "playlist-modify-private",
)

private const val AUTHORIZE_URL = "https://accounts.spotify.com/authorize"
private const val CALLBACK_PATH = "/callback"
private const val VERIFIER_BYTES = 32
private const val REFRESH_MARGIN_MS = 60_000L

private val oauthJson = Json { ignoreUnknownKeys = true }

sealed interface SpotifyCallback {
    data class Code(val code: String) : SpotifyCallback
    data class Denied(val error: String) : SpotifyCallback
    data class Invalid(val reason: String) : SpotifyCallback
}

data class SpotifyTokens(
    val accessToken: String,
    val refreshToken: String,
    val expiresAtMs: Long,
)

@Serializable
private data class TokenResponsePayload(
    @SerialName("access_token") val accessToken: String? = null,
    @SerialName("refresh_token") val refreshToken: String? = null,
    @SerialName("expires_in") val expiresIn: Long? = null,
)

@Serializable
private data class TokenErrorPayload(
    val error: String? = null,
)

fun newCodeVerifier(random: SecureRandom = SecureRandom()): String {
    val bytes = ByteArray(VERIFIER_BYTES)
    random.nextBytes(bytes)
    return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
}

fun codeChallenge(verifier: String): String {
    val digest = MessageDigest.getInstance("SHA-256")
        .digest(verifier.toByteArray(Charsets.US_ASCII))
    return Base64.getUrlEncoder().withoutPadding().encodeToString(digest)
}

fun authorizeUrl(clientId: String, codeChallenge: String, state: String): String =
    AUTHORIZE_URL.toHttpUrl().newBuilder()
        .addQueryParameter("client_id", clientId)
        .addQueryParameter("response_type", "code")
        .addQueryParameter("redirect_uri", SPOTIFY_REDIRECT_URI)
        .addQueryParameter("code_challenge_method", "S256")
        .addQueryParameter("code_challenge", codeChallenge)
        .addQueryParameter("state", state)
        .addQueryParameter("scope", SPOTIFY_SCOPES.joinToString(" "))
        .build()
        .toString()

fun parseCallback(requestTarget: String, expectedState: String): SpotifyCallback {
    if (!requestTarget.startsWith("/")) {
        return SpotifyCallback.Invalid("Invalid callback path")
    }
    val url = "http://127.0.0.1:$SPOTIFY_LOOPBACK_PORT$requestTarget".toHttpUrlOrNull()
        ?: return SpotifyCallback.Invalid("Malformed callback URL")
    if (url.encodedPath != CALLBACK_PATH) {
        return SpotifyCallback.Invalid("Unexpected callback path")
    }
    val state = url.queryParameter("state")
    // Verify state before checking error so an unauthenticated caller cannot spoof denial.
    if (state.isNullOrEmpty() || state != expectedState) {
        return SpotifyCallback.Invalid("State mismatch")
    }
    val error = url.queryParameter("error")
    if (!error.isNullOrEmpty()) {
        return SpotifyCallback.Denied(error)
    }
    val code = url.queryParameter("code")
    if (code.isNullOrEmpty()) {
        return SpotifyCallback.Invalid("Missing authorization code")
    }
    return SpotifyCallback.Code(code)
}

/** Parses a Spotify token response; throws IllegalArgumentException on missing fields or invalid JSON. */
fun parseTokenResponse(body: String, nowMs: Long, previousRefreshToken: String?): SpotifyTokens {
    val payload = oauthJson.decodeFromString<TokenResponsePayload>(body)
    val accessToken = payload.accessToken?.takeIf { it.isNotBlank() }
        ?: throw IllegalArgumentException("Missing access_token")
    val expiresIn = payload.expiresIn?.takeIf { it >= 0L }
        ?: throw IllegalArgumentException("Missing or invalid expires_in")
    val refreshToken = payload.refreshToken?.takeIf { it.isNotBlank() }
        ?: previousRefreshToken?.takeIf { it.isNotBlank() }
        ?: throw IllegalArgumentException("Missing refresh_token")
    return SpotifyTokens(
        accessToken = accessToken,
        refreshToken = refreshToken,
        expiresAtMs = nowMs + expiresIn * 1000L,
    )
}

fun parseTokenError(body: String): String? =
    try {
        oauthJson.decodeFromString<TokenErrorPayload>(body).error?.takeIf { it.isNotBlank() }
    } catch (_: SerializationException) {
        null
    }

fun needsRefresh(expiresAtMs: Long, nowMs: Long): Boolean =
    nowMs >= expiresAtMs - REFRESH_MARGIN_MS
