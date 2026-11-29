package com.nocturne.music

import com.nocturne.music.data.spotify.RefreshResult
import com.nocturne.music.data.spotify.SPOTIFY_REDIRECT_URI
import com.nocturne.music.data.spotify.SpotifyAuthException
import com.nocturne.music.data.spotify.SpotifyTokenClient
import java.net.URLDecoder
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class SpotifyAuthTokenTest {

    private lateinit var server: MockWebServer
    private lateinit var client: SpotifyTokenClient

    @Before
    fun setUp() {
        server = MockWebServer().apply { start() }
        client = SpotifyTokenClient(
            http = OkHttpClient(),
            tokenUrl = server.url("/api/token"),
            apiBaseUrl = server.url("/"),
        )
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun exchange_postsFormAndReturnsTokens() = runTest {
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody("""{"access_token":"fake-access-token","refresh_token":"fake-refresh-token","expires_in":3600}"""),
        )

        val tokens = client.exchange(
            clientId = "test-client-id",
            code = "fake-code",
            verifier = "fake-verifier",
            nowMs = 1_000_000L,
        )

        assertEquals("fake-access-token", tokens.accessToken)
        assertEquals("fake-refresh-token", tokens.refreshToken)
        assertEquals(4_600_000L, tokens.expiresAtMs)

        val recorded = server.takeRequest()
        assertEquals("POST", recorded.method)
        assertEquals("/api/token", recorded.path)
        val params = parseForm(recorded.body.readUtf8())
        assertEquals("authorization_code", params["grant_type"])
        assertEquals("fake-code", params["code"])
        assertEquals(SPOTIFY_REDIRECT_URI, params["redirect_uri"])
        assertEquals("test-client-id", params["client_id"])
        assertEquals("fake-verifier", params["code_verifier"])
    }

    @Test
    fun refresh_postsFormAndRetainsPreviousRefreshWhenOmitted() = runTest {
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody("""{"access_token":"new-access-token","expires_in":1800}"""),
        )

        val result = client.refresh(
            clientId = "test-client-id",
            refreshToken = "old-refresh-token",
            nowMs = 2_000_000L,
        )

        assertTrue(result is RefreshResult.Refreshed)
        val refreshed = (result as RefreshResult.Refreshed).tokens
        assertEquals("new-access-token", refreshed.accessToken)
        assertEquals("old-refresh-token", refreshed.refreshToken)
        assertEquals(3_800_000L, refreshed.expiresAtMs)

        val recorded = server.takeRequest()
        assertEquals("POST", recorded.method)
        val params = parseForm(recorded.body.readUtf8())
        assertEquals("refresh_token", params["grant_type"])
        assertEquals("old-refresh-token", params["refresh_token"])
        assertEquals("test-client-id", params["client_id"])
    }

    @Test
    fun refresh_returnsRevokedOnInvalidGrantAndFailedOn500() = runTest {
        server.enqueue(
            MockResponse()
                .setResponseCode(400)
                .setBody("""{"error":"invalid_grant"}"""),
        )
        assertEquals(
            RefreshResult.Revoked,
            client.refresh("test-client-id", "old-refresh-token", 1_000L),
        )

        server.enqueue(MockResponse().setResponseCode(500).setBody("server error"))
        assertEquals(
            RefreshResult.Failed,
            client.refresh("test-client-id", "old-refresh-token", 1_000L),
        )
    }

    @Test
    fun displayName_sendsBearerAndHandles403() = runTest {
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody("""{"display_name":"Test Listener","id":"user-1"}"""),
        )
        assertEquals("Test Listener", client.displayName("fake-access-token"))
        val recorded = server.takeRequest()
        assertEquals("GET", recorded.method)
        assertEquals("/v1/me", recorded.path)
        assertEquals("Bearer fake-access-token", recorded.getHeader("Authorization"))

        server.enqueue(MockResponse().setResponseCode(403).setBody("User not registered"))
        val error = try {
            client.displayName("fake-access-token")
            null
        } catch (e: SpotifyAuthException) {
            e
        }
        assertEquals(403, error?.httpCode)
    }

    @Test
    fun exchange_throwsSpotifyAuthExceptionOnNon2xx() = runTest {
        server.enqueue(
            MockResponse()
                .setResponseCode(400)
                .setBody("""{"error":"invalid_client"}"""),
        )
        val error = try {
            client.exchange("test-client-id", "fake-code", "fake-verifier", 1_000L)
            null
        } catch (e: SpotifyAuthException) {
            e
        }
        assertEquals(400, error?.httpCode)
        assertEquals("invalid_client", error?.error)
    }

    private fun parseForm(body: String): Map<String, String> =
        body.split('&')
            .filter { it.isNotEmpty() }
            .associate { pair ->
                val key = URLDecoder.decode(pair.substringBefore('='), Charsets.UTF_8.name())
                val value = URLDecoder.decode(pair.substringAfter('=', ""), Charsets.UTF_8.name())
                key to value
            }
}
