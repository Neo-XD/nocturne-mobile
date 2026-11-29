package com.nocturne.music

import com.nocturne.music.data.spotify.SPOTIFY_REDIRECT_URI
import com.nocturne.music.data.spotify.SPOTIFY_SCOPES
import com.nocturne.music.data.spotify.SpotifyCallback
import com.nocturne.music.data.spotify.SpotifyTokens
import com.nocturne.music.data.spotify.authorizeUrl
import com.nocturne.music.data.spotify.codeChallenge
import com.nocturne.music.data.spotify.needsRefresh
import com.nocturne.music.data.spotify.newCodeVerifier
import com.nocturne.music.data.spotify.parseCallback
import com.nocturne.music.data.spotify.parseTokenError
import com.nocturne.music.data.spotify.parseTokenResponse
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class SpotifyOAuthTest {

    @Test
    fun codeChallenge_matchesRfc7636Vector() {
        assertEquals(
            "E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM",
            codeChallenge("dBjftJeZ4CVP-mJ92K9qQUMGrTzKgOIQkkPUE37SqL4"),
        )
    }

    @Test
    fun newCodeVerifier_is43UnreservedCharsAndUnique() {
        val first = newCodeVerifier()
        val second = newCodeVerifier()
        assertEquals(43, first.length)
        assertEquals(43, second.length)
        assertTrue(first.matches(Regex("[A-Za-z0-9_-]{43}")))
        assertTrue(second.matches(Regex("[A-Za-z0-9_-]{43}")))
        assertNotEquals(first, second)
    }

    @Test
    fun authorizeUrl_encodesAllRequiredParameters() {
        val raw = authorizeUrl(
            clientId = "test-client-id",
            codeChallenge = "test-challenge",
            state = "test-state+1",
        )
        val parsed = raw.toHttpUrl()
        assertEquals("https", parsed.scheme)
        assertEquals("accounts.spotify.com", parsed.host)
        assertEquals("/authorize", parsed.encodedPath)
        assertEquals("test-client-id", parsed.queryParameter("client_id"))
        assertEquals("code", parsed.queryParameter("response_type"))
        assertEquals(SPOTIFY_REDIRECT_URI, parsed.queryParameter("redirect_uri"))
        assertEquals("S256", parsed.queryParameter("code_challenge_method"))
        assertEquals("test-challenge", parsed.queryParameter("code_challenge"))
        assertEquals("test-state+1", parsed.queryParameter("state"))
        assertEquals(SPOTIFY_SCOPES.joinToString(" "), parsed.queryParameter("scope"))
    }

    @Test
    fun parseCallback_handlesValidDeniedAndInvalidTargets() {
        assertEquals(
            SpotifyCallback.Code("test-auth-code"),
            parseCallback("/callback?code=test-auth-code&state=test-state", "test-state"),
        )
        assertEquals(
            SpotifyCallback.Denied("access_denied"),
            parseCallback("/callback?error=access_denied&state=test-state", "test-state"),
        )
        assertTrue(
            parseCallback("/callback?code=test-auth-code&state=wrong-state", "test-state")
                is SpotifyCallback.Invalid,
        )
        assertTrue(
            parseCallback("/callback?error=access_denied&state=wrong-state", "test-state")
                is SpotifyCallback.Invalid,
        )
        assertTrue(
            parseCallback("/callback?code=test-auth-code", "test-state")
                is SpotifyCallback.Invalid,
        )
        assertTrue(
            parseCallback("/callback?state=test-state", "test-state")
                is SpotifyCallback.Invalid,
        )
        assertTrue(
            parseCallback("/favicon.ico", "test-state")
                is SpotifyCallback.Invalid,
        )
    }

    @Test
    fun parseTokenResponse_parsesTokensAndRetainsPreviousRefresh() {
        val nowMs = 1_000_000L
        val withRefresh = parseTokenResponse(
            body = """{"access_token":"fake-access-token","refresh_token":"fake-refresh-token","expires_in":3600}""",
            nowMs = nowMs,
            previousRefreshToken = "prev-refresh-token",
        )
        assertEquals(
            SpotifyTokens(
                accessToken = "fake-access-token",
                refreshToken = "fake-refresh-token",
                expiresAtMs = 4_600_000L,
            ),
            withRefresh,
        )

        val withoutRefresh = parseTokenResponse(
            body = """{"access_token":"fake-access-token","expires_in":1800}""",
            nowMs = nowMs,
            previousRefreshToken = "prev-refresh-token",
        )
        assertEquals(
            SpotifyTokens(
                accessToken = "fake-access-token",
                refreshToken = "prev-refresh-token",
                expiresAtMs = 2_800_000L,
            ),
            withoutRefresh,
        )
    }

    @Test
    fun parseTokenResponse_rejectsMissingFieldsAndMalformedJson() {
        assertThrows(IllegalArgumentException::class.java) {
            parseTokenResponse(
                body = """{"access_token":"fake-access-token","expires_in":3600}""",
                nowMs = 1_000_000L,
                previousRefreshToken = null,
            )
        }
        assertThrows(IllegalArgumentException::class.java) {
            parseTokenResponse(
                body = """{"refresh_token":"fake-refresh-token","expires_in":3600}""",
                nowMs = 1_000_000L,
                previousRefreshToken = null,
            )
        }
        assertThrows(IllegalArgumentException::class.java) {
            parseTokenResponse(
                body = """{"access_token":"fake-access-token","refresh_token":"fake-refresh-token"}""",
                nowMs = 1_000_000L,
                previousRefreshToken = null,
            )
        }
        assertThrows(IllegalArgumentException::class.java) {
            parseTokenResponse(
                body = "not json",
                nowMs = 1_000_000L,
                previousRefreshToken = "prev-refresh-token",
            )
        }
    }

    @Test
    fun parseTokenError_extractsErrorOrReturnsNull() {
        assertEquals(
            "invalid_grant",
            parseTokenError("""{"error":"invalid_grant","error_description":"x"}"""),
        )
        assertNull(parseTokenError("not json"))
        assertNull(parseTokenError("{}"))
    }

    @Test
    fun needsRefresh_checks60SecondWindow() {
        val expiresAtMs = 1_000_000L
        assertFalse(needsRefresh(expiresAtMs, expiresAtMs - 61_000L))
        assertTrue(needsRefresh(expiresAtMs, expiresAtMs - 60_000L))
        assertTrue(needsRefresh(expiresAtMs, expiresAtMs + 1_000L))
    }
}
