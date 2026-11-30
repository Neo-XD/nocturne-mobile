package com.nocturne.music

import com.nocturne.music.data.listentogether.RoomInviteLink
import com.nocturne.music.data.listentogether.ParsedRoomInvite
import com.nocturne.music.data.listentogether.limusic.RoomInvite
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

class RoomInviteLinkTest {

    @Test
    fun `reads a Limusic room link with its server`() {
        assertEquals(
            ParsedRoomInvite("AB12CD34", "wss://nocturne-relay.onrender.com/ws"),
            RoomInviteLink.parseInvite("limusic://listen?room=ab12cd34&server=nocturne-relay.onrender.com"),
        )
        assertEquals(ParsedRoomInvite("AB12CD34"), RoomInviteLink.parseInvite("limusic://listen?room=AB12CD34"))
    }

    @Test
    fun `reads a typed or pasted invite`() {
        assertEquals(ParsedRoomInvite("AB12CD34"), RoomInviteLink.parseInvite(" ab12cd34 "))
        assertEquals(
            ParsedRoomInvite("AB12CD34", "wss://sync.amritesh.net/ws"),
            RoomInviteLink.parseInvite("AB12CD34@sync.amritesh.net"),
        )
    }

    @Test
    fun `finds the room inside a whole share message`() {
        val message = "Listen with me on Nocturne — party code AB12CD34@sync.amritesh.net\n\n" +
            "limusic://listen?room=AB12CD34&server=sync.amritesh.net"
        assertEquals(ParsedRoomInvite("AB12CD34", "wss://sync.amritesh.net/ws"), RoomInviteLink.parseInvite(message))
        assertEquals(
            ParsedRoomInvite("AB12CD34", "wss://sync.amritesh.net/ws"),
            RoomInviteLink.parseInvite("join me: AB12CD34@sync.amritesh.net."),
        )
    }

    @Test
    fun `anything else is no room`() {
        listOf(
            null,
            "",
            "Listen with me on Nocturne",
            "https://bitchord.kushagrasingh.in/invite/ABC123",
            "nocturne://party/AB12CD34",
            "AB12CD3",
            "AB12CD34@",
        ).forEach { assertNull(it, RoomInviteLink.parseInvite(it)) }
    }

    @Test
    fun `a room link names the relay the room is on`() {
        assertEquals(
            "limusic://listen?room=JAMS0001&server=nocturne-relay.onrender.com",
            RoomInvite.makeLink("wss://nocturne-relay.onrender.com/ws", "JAMS0001"),
        )
        assertEquals("JAMS0001@nocturne-relay.onrender.com", RoomInvite.makeInvite("wss://nocturne-relay.onrender.com/ws", "JAMS0001"))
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
            listOf("wss://nocturne-relay.onrender.com/ws", "wss://sync.amritesh.net/ws"),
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
