package com.nocturne.music

import com.nocturne.music.data.listentogether.JamInviteLink
import com.nocturne.music.data.listentogether.ListenTogether
import com.nocturne.music.data.listentogether.ProbeResult
import com.nocturne.music.data.listentogether.ServerConnectionState
import com.nocturne.music.data.listentogether.ServerUrlError
import com.nocturne.music.data.listentogether.ServerUrlValidationResult
import com.nocturne.music.data.listentogether.latencyMs
import com.nocturne.music.data.listentogether.relayUrls
import com.nocturne.music.data.listentogether.webSocketUrl
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class JamInviteLinkTest {

    @Test
    fun `parses and normalizes a public invite`() {
        assertEquals(
            "A1B2C3D4",
            JamInviteLink.parse("https://bitchord.kushagrasingh.in/invite/a1b2c3d4"),
        )
    }

    @Test
    fun `accepts query parameters without making them part of the code`() {
        assertEquals(
            "ABCD1234",
            JamInviteLink.parse("https://bitchord.kushagrasingh.in/invite/ABCD1234?from=share"),
        )
    }

    @Test
    fun `rejects other hosts schemes paths and malformed codes`() {
        assertNull(JamInviteLink.parse("http://bitchord.kushagrasingh.in/invite/ABCD1234"))
        assertNull(JamInviteLink.parse("https://example.com/invite/ABCD1234"))
        assertNull(JamInviteLink.parse("https://bitchord.kushagrasingh.in/"))
        assertNull(JamInviteLink.parse("https://bitchord.kushagrasingh.in/download"))
        assertNull(JamInviteLink.parse("https://bitchord.kushagrasingh.in/invite/ABCD1234/"))
        assertNull(JamInviteLink.parse("https://bitchord.kushagrasingh.in/invite/ABCD1234/extra"))
        assertNull(JamInviteLink.parse("https://bitchord.kushagrasingh.in/invite/TOO-LONG"))
    }

    @Test
    fun `builds the canonical share URL`() {
        assertEquals(
            "https://bitchord.kushagrasingh.in/invite/ABCD1234",
            JamInviteLink.url("abcd1234"),
        )
    }

    @Test
    fun `builds the custom server share URL`() {
        assertEquals(
            "https://my-party.onrender.com/invite/ABCD1234",
            JamInviteLink.url("abcd1234", "https://my-party.onrender.com"),
        )
        assertEquals(
            "https://my-party.onrender.com/invite/ABCD1234",
            JamInviteLink.url("abcd1234", "https://my-party.onrender.com/"),
        )
        assertEquals(
            "https://bitchord.kushagrasingh.in/invite/ABCD1234",
            JamInviteLink.url("abcd1234", ""),
        )
        assertEquals(
            "https://bitchord.kushagrasingh.in/invite/ABCD1234",
            JamInviteLink.url("abcd1234", null),
        )
    }

    @Test
    fun `builds custom scheme URL`() {
        assertEquals(
            "nocturne://party/ABCD1234?server=https%3A%2F%2Fmy-party.onrender.com",
            JamInviteLink.schemeUrl("abcd1234", "https://my-party.onrender.com"),
        )
        assertEquals(
            "nocturne://party/ABCD1234",
            JamInviteLink.schemeUrl("abcd1234", null),
        )
    }

    @Test
    fun `parses custom scheme invite with server`() {
        val invite = JamInviteLink.parseInvite("nocturne://party/a1b2c3d4?server=https%3A%2F%2Fmy-party.onrender.com")
        assertEquals("A1B2C3D4", invite?.code)
        assertEquals("https://my-party.onrender.com", invite?.serverUrl)
    }

    @Test
    fun `parses custom scheme invite without server`() {
        val invite = JamInviteLink.parseInvite("nocturne://party/WXYZ6789")
        assertEquals("WXYZ6789", invite?.code)
        assertNull(invite?.serverUrl)
    }

    @Test
    fun `parses web invite with server parameter`() {
        val invite = JamInviteLink.parseInvite("https://bitchord.kushagrasingh.in/invite/ABCD1234?server=https%3A%2F%2Fcustom.example.com")
        assertEquals("ABCD1234", invite?.code)
        assertEquals("https://custom.example.com", invite?.serverUrl)
    }

    // -------------------------------------------------------------------------
    // Server routing: which relays a connection tries
    // -------------------------------------------------------------------------

    @Test
    fun `an invite on this build's own relays is the canonical link`() {
        assertEquals(
            "https://bitchord.kushagrasingh.in/invite/JAMS0001",
            JamInviteLink.url("JAMS0001", null),
        )
    }

    @Test
    fun `a chosen server is the only one tried`() {
        assertEquals(
            listOf("wss://custom.jam.example.com/ws"),
            relayUrls("https://custom.jam.example.com", buildDefault = ""),
        )
        assertEquals(
            listOf("wss://target.party.com/ws"),
            relayUrls("https://target.party.com", buildDefault = "http://192.168.1.5:8080"),
        )
    }

    @Test
    fun `a build pinned to one relay never falls through to production`() {
        assertEquals(listOf("ws://192.168.1.5:8080/ws"), relayUrls("", buildDefault = "http://192.168.1.5:8080"))
    }

    @Test
    fun `with nothing chosen the own relays are tried in order`() {
        assertEquals(
            listOf("wss://sync.amritesh.net/ws", "wss://nocturne-relay.onrender.com/ws"),
            relayUrls("", buildDefault = ""),
        )
    }

    @Test
    fun `server bases become WebSocket addresses`() {
        assertEquals("wss://party.example.com/ws", webSocketUrl("https://party.example.com"))
        assertEquals("wss://party.example.com/ws", webSocketUrl("https://party.example.com/"))
        assertEquals("ws://localhost:8080/ws", webSocketUrl("http://localhost:8080"))
        assertEquals("wss://party.example.com/sync", webSocketUrl("https://party.example.com/sync"))
        assertEquals("wss://party.example.com/ws", webSocketUrl("wss://party.example.com/ws"))
        // A bare host from a CODE@host invite is assumed to be behind TLS.
        assertEquals("wss://party.example.com/ws", webSocketUrl("party.example.com"))
    }

    // -------------------------------------------------------------------------
    // URL Validation Matrix Tests
    // -------------------------------------------------------------------------

    @Test
    fun `url validation matrix - valid inputs`() {
        fun assertValid(input: String, expected: String) {
            val result = ListenTogether.parseAndNormalizeServerUrl(input)
            assertEquals("Expected Valid('$expected') for input '$input'", ServerUrlValidationResult.Valid(expected), result)
        }

        // Empty & surrounding whitespace
        assertValid("", "")
        assertValid("  ", "")
        assertValid(" my-server.com ", "https://my-server.com")

        // Trailing slashes
        assertValid("https://my-server.com/", "https://my-server.com")
        assertValid("https://my-server.com///", "https://my-server.com")

        // Schemes & case normalization
        assertValid("HTTP://my-server.com", "http://my-server.com")
        assertValid("HTTP://LOCALHOST:8080", "http://localhost:8080")
        assertValid("HTTPS://EXAMPLE.COM", "https://example.com")
        assertValid("http://localhost", "http://localhost")
        assertValid("http://127.0.0.1:8080", "http://127.0.0.1:8080")

        // IPv6
        assertValid("http://[::1]", "http://[::1]")
        assertValid("http://[::1]:8080", "http://[::1]:8080")
        assertValid("HTTP://[2001:DB8::1]:8080", "http://[2001:db8::1]:8080")

        // Paths & subpaths
        assertValid("https://example.com/path", "https://example.com/path")
        assertValid("https://example.com//path", "https://example.com/path")
        assertValid("https://example.com/path/to/party/", "https://example.com/path/to/party")
        assertValid("example.com/custom/subpath", "https://example.com/custom/subpath")
        assertValid("http://192.168.1.50:8080/nested/path/", "http://192.168.1.50:8080/nested/path")
        assertValid("https://[::1]:8080/subpath", "https://[::1]:8080/subpath")
    }

    @Test
    fun `url validation matrix - invalid inputs`() {
        fun assertInvalid(input: String, expectedError: ServerUrlError) {
            val result = ListenTogether.parseAndNormalizeServerUrl(input)
            assertEquals("Expected Invalid($expectedError) for input '$input'", ServerUrlValidationResult.Invalid(expectedError), result)
        }

        // Whitespace (internal)
        assertInvalid("http://foo bar.com", ServerUrlError.Whitespace)
        assertInvalid("random shit", ServerUrlError.Whitespace)

        // Path traversal
        assertInvalid("https://example.com/../etc", ServerUrlError.InvalidPath)
        assertInvalid("https://example.com/path/./sub", ServerUrlError.InvalidPath)
        assertInvalid("https://example.com/path/../sub", ServerUrlError.InvalidPath)

        // Query & Fragment
        assertInvalid("https://example.com?foo=bar", ServerUrlError.HasQuery)
        assertInvalid("https://example.com#anchor", ServerUrlError.HasFragment)

        // Host errors
        assertInvalid("https://", ServerUrlError.InvalidHost)
        assertInvalid("http://.", ServerUrlError.InvalidHost)
        assertInvalid("http://foo_bar.com", ServerUrlError.InvalidHost)
        assertInvalid("https://-example.com", ServerUrlError.InvalidHost)
        assertInvalid("https://example-.com", ServerUrlError.InvalidHost)
        assertInvalid("https://foo.-bar.com", ServerUrlError.InvalidHost)
        assertInvalid("https://foo..com", ServerUrlError.InvalidHost)
        assertInvalid("https://.foo.com", ServerUrlError.InvalidHost)
        assertInvalid("https://foo.com.", ServerUrlError.InvalidHost)
        assertInvalid("randomshit", ServerUrlError.InvalidHost)
        assertInvalid("example", ServerUrlError.InvalidHost)

        // Ports
        assertInvalid("http://localhost:99999", ServerUrlError.InvalidPort)
    }

    // -------------------------------------------------------------------------
    // Probe order: the status row
    // -------------------------------------------------------------------------

    @Test
    fun `custom online skips the default probe`() = runBlocking {
        var defaultProbed = false
        val state = ListenTogether.resolveServerConnection(
            customServer = "https://healthy-custom.example.com",
            probeCustom = { ProbeResult(isOnline = true, latencyMs = 42L) },
            probeDefault = {
                defaultProbed = true
                ProbeResult(isOnline = true, latencyMs = 99L)
            },
        )
        assertFalse("Default relays must never be probed when a custom server is set", defaultProbed)
        assertEquals(ServerConnectionState.CustomOnline(42L), state)
        assertEquals(42L, state.latencyMs)
    }

    @Test
    fun `custom offline reports offline without falling back`() = runBlocking {
        var defaultProbed = false
        val state = ListenTogether.resolveServerConnection(
            customServer = "https://failing-custom.example.com",
            probeCustom = { ProbeResult(isOnline = false) },
            probeDefault = {
                defaultProbed = true
                ProbeResult(isOnline = true, latencyMs = 115L)
            },
        )
        assertFalse("A room lives on one relay, so a chosen server never falls back", defaultProbed)
        assertEquals(ServerConnectionState.Offline, state)
        assertNull(state.latencyMs)
    }

    @Test
    fun `no custom server probes the default relays once`() = runBlocking {
        var customProbeCount = 0
        var defaultProbeCount = 0
        val state = ListenTogether.resolveServerConnection(
            customServer = "",
            probeCustom = {
                customProbeCount++
                ProbeResult(isOnline = true, latencyMs = 50L)
            },
            probeDefault = {
                defaultProbeCount++
                ProbeResult(isOnline = true, latencyMs = 50L)
            },
        )
        assertEquals(0, customProbeCount)
        assertEquals(1, defaultProbeCount)
        assertEquals(ServerConnectionState.DefaultOnline(50L), state)
    }

    @Test
    fun `default relays down reports offline`() = runBlocking {
        val state = ListenTogether.resolveServerConnection(
            customServer = "",
            probeCustom = { error("Should not be probed") },
            probeDefault = { ProbeResult(isOnline = false) },
        )
        assertEquals(ServerConnectionState.Offline, state)
    }
}
