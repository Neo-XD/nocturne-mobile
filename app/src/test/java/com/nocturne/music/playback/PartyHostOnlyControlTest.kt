package com.nocturne.music.playback

import com.nocturne.music.data.listentogether.ListenTogether
import com.nocturne.music.data.listentogether.limusic.ConnectionState
import com.nocturne.music.data.listentogether.limusic.ListenTogetherState
import com.nocturne.music.data.listentogether.limusic.RoomMember
import com.nocturne.music.data.listentogether.reduceRoom
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * What "only the host controls the music" means on this side of the wire.
 *
 * Every Limusic room is host-led and the relay refuses a guest's playback frame, so what is worth
 * pinning down here is the derivation every player surface reads, from the room as the session
 * reports it.
 */
class PartyHostOnlyControlTest {

    private fun room(host: Boolean, code: String? = "ABCD1234") = ListenTogetherState(
        connection = ConnectionState.Connected("wss://relay.example/ws"),
        roomCode = code,
        selfUserId = "me",
        isHost = host,
        members = listOf(
            RoomMember("me", "Me", isHost = host, isConnected = true),
            RoomMember("them", "Them", isHost = !host, isConnected = true),
        ),
    )

    private fun reduced(room: ListenTogetherState, from: ListenTogetherState = ListenTogetherState()) =
        reduceRoom(ListenTogether.State(), from, room, serverNow = 1_000L, hostAutoplay = false)

    @Test
    fun `a guest is locked out`() {
        assertTrue(reduced(room(host = false)).controlsLocked)
    }

    @Test
    fun `the host is never locked out of their own room`() {
        assertFalse(reduced(room(host = true)).controlsLocked)
    }

    @Test
    fun `no room is not a locked room`() {
        // A stale lock here would silently disable the transport for somebody listening alone.
        val left = reduced(ListenTogetherState(), from = room(host = false))
        assertNull(left.code)
        assertFalse(left.controlsLocked)
    }

    @Test
    fun `being made host unlocks the controls`() {
        // The relay hands the role over on transfer_host, or to a survivor when the host is gone too long.
        val asGuest = room(host = false)
        val guestState = reduced(asGuest)
        assertTrue(guestState.controlsLocked)

        val promoted = reduceRoom(guestState, asGuest, room(host = true), serverNow = 2_000L, hostAutoplay = false)
        assertFalse(promoted.controlsLocked)
    }
}
