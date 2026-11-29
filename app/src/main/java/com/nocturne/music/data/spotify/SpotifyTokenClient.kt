package com.nocturne.music.data.spotify

import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import okhttp3.FormBody
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request

sealed interface RefreshResult {
    data class Refreshed(val tokens: SpotifyTokens) : RefreshResult
    data object Revoked : RefreshResult
    data object Failed : RefreshResult
}

class SpotifyAuthException(val httpCode: Int, val error: String?) :
    IOException("Spotify auth failed: HTTP $httpCode ${error.orEmpty()}")

@Serializable
private data class SpotifyProfilePayload(
    @SerialName("display_name") val displayName: String? = null,
    val id: String? = null,
)

private val profileJson = Json { ignoreUnknownKeys = true }

class SpotifyTokenClient(
    private val http: OkHttpClient,
    private val tokenUrl: HttpUrl,
    private val apiBaseUrl: HttpUrl,
) {

    suspend fun exchange(
        clientId: String,
        code: String,
        verifier: String,
        nowMs: Long,
    ): SpotifyTokens {
        val form = FormBody.Builder()
            .add("grant_type", "authorization_code")
            .add("code", code)
            .add("redirect_uri", SPOTIFY_REDIRECT_URI)
            .add("client_id", clientId)
            .add("code_verifier", verifier)
            .build()
        val request = Request.Builder().url(tokenUrl).post(form).build()
        return withContext(Dispatchers.IO) {
            http.newCall(request).execute().use { response ->
                val body = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    throw SpotifyAuthException(response.code, parseTokenError(body))
                }
                try {
                    parseTokenResponse(body, nowMs, previousRefreshToken = null)
                } catch (_: IllegalArgumentException) {
                    throw SpotifyAuthException(response.code, null)
                }
            }
        }
    }

    suspend fun refresh(
        clientId: String,
        refreshToken: String,
        nowMs: Long,
    ): RefreshResult {
        val form = FormBody.Builder()
            .add("grant_type", "refresh_token")
            .add("refresh_token", refreshToken)
            .add("client_id", clientId)
            .build()
        val request = Request.Builder().url(tokenUrl).post(form).build()
        return withContext(Dispatchers.IO) {
            try {
                http.newCall(request).execute().use { response ->
                    val body = response.body?.string().orEmpty()
                    if (response.isSuccessful) {
                        return@withContext RefreshResult.Refreshed(
                            parseTokenResponse(body, nowMs, previousRefreshToken = refreshToken),
                        )
                    }
                    if (response.code == 400 && parseTokenError(body) == "invalid_grant") {
                        RefreshResult.Revoked
                    } else {
                        RefreshResult.Failed
                    }
                }
            } catch (_: IOException) {
                RefreshResult.Failed
            } catch (_: IllegalArgumentException) {
                RefreshResult.Failed
            }
        }
    }

    suspend fun displayName(accessToken: String): String? {
        val url = requireNotNull(apiBaseUrl.resolve("v1/me")) { "Invalid Spotify API base URL" }
        val request = Request.Builder()
            .url(url)
            .header("Authorization", "Bearer $accessToken")
            .get()
            .build()
        return withContext(Dispatchers.IO) {
            http.newCall(request).execute().use { response ->
                if (response.code == 403 || !response.isSuccessful) {
                    throw SpotifyAuthException(response.code, null)
                }
                val body = response.body?.string().orEmpty()
                try {
                    val profile = profileJson.decodeFromString<SpotifyProfilePayload>(body)
                    profile.displayName?.takeIf { it.isNotBlank() }
                        ?: profile.id?.takeIf { it.isNotBlank() }
                } catch (_: SerializationException) {
                    throw SpotifyAuthException(response.code, null)
                }
            }
        }
    }
}
