package com.nocturne.music

import com.nocturne.music.data.listentogether.ListenTogether
import com.nocturne.music.data.listentogether.PartyTrack
import com.nocturne.music.data.listentogether.indexAfterMove
import com.nocturne.music.data.listentogether.limusic.ConnectionState
import com.nocturne.music.data.listentogether.limusic.ListenTogetherState
import com.nocturne.music.data.listentogether.limusic.RoomMember
import com.nocturne.music.data.listentogether.limusic.TrackInfo
import com.nocturne.music.data.listentogether.movedQueue
import com.nocturne.music.data.listentogether.partyQueueIndexOf
import com.nocturne.music.data.listentogether.reduceRoom
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** How a Limusic room becomes the state `PartySync` follows. */
class PartyRoomTest {

    private val one = TrackInfo(id = "vid1", title = "One", artist = "A", duration = 200_000L, thumbnail = "https://t/1")
    private val two = TrackInfo(id = "vid2", title = "Two", artist = "B", duration = 180_000L)

    private fun room(
        host: Boolean = false,
        track: TrackInfo? = one,
        playing: Boolean = true,
        position: Long = 10_000L,
        at: Long = 0L,
        queue: List<TrackInfo> = listOf(one, two),
    ) = ListenTogetherState(
        connection = ConnectionState.Connected("wss://relay.example/ws"),
        roomCode = "ABCD1234",
        selfUserId = "me",
        isHost = host,
        members = listOf(RoomMember("me", "Me", isHost = host, isConnected = true)),
        currentTrack = track,
        isPlaying = playing,
        position = position,
        queue = queue,
        lastActionServerTime = at,
    )

    private fun step(
        current: ListenTogether.State,
        previous: ListenTogetherState,
        next: ListenTogetherState,
        serverNow: Long? = 5_000L,
    ) = reduceRoom(current, previous, next, serverNow, hostAutoplay = true)

    @Test
    fun `joining takes the room's track, queue and position`() {
        val joined = step(ListenTogether.State(), ListenTogetherState(), room())
        assertEquals("ABCD1234", joined.code)
        assertEquals("vid1", joined.playback.track?.videoId)
        assertEquals(200_000L, joined.playback.track?.durationMs)
        assertEquals(listOf("vid1", "vid2"), joined.queue.items.map { it.videoId })
        assertEquals(0, partyQueueIndexOf(joined.queue, joined.playback, "vid1"))
        assertTrue(joined.playback.isPlaying)
        assertEquals(ListenTogether.Connection.LIVE, joined.connection)
        assertTrue(joined.clockSynced)
    }

    @Test
    fun `every change a guest hears bumps the seq PartySync waits on`() {
        val first = room()
        val joined = step(ListenTogether.State(), ListenTogetherState(), first)
        val paused = first.copy(isPlaying = false, position = 12_000L)
        val afterPause = step(joined, first, paused)
        assertEquals(joined.playback.seq + 1, afterPause.playback.seq)
        assertFalse(afterPause.playback.isPlaying)
        // The queue did not change, so its seq holds and PartySync leaves the queue alone.
        assertEquals(joined.queue.seq, afterPause.queue.seq)
    }

    @Test
    fun `a member change alone moves neither seq`() {
        val first = room()
        val joined = step(ListenTogether.State(), ListenTogetherState(), first)
        val more = first.copy(members = first.members + RoomMember("u2", "Eos", isHost = false, isConnected = true))
        val after = step(joined, first, more)
        assertEquals(joined.playback.seq, after.playback.seq)
        assertEquals(joined.queue.seq, after.queue.seq)
        assertEquals(2, after.members.size)
    }

    @Test
    fun `a position the relay sent without a time is anchored on arrival`() {
        // Only play frames carry server time; a seek or track change must still advance from when it landed.
        val joined = step(ListenTogether.State(), ListenTogetherState(), room(at = 0L), serverNow = 7_777L)
        assertEquals(7_777L, joined.playback.anchorMs)
        val timed = step(ListenTogether.State(), ListenTogetherState(), room(at = 4_000L), serverNow = 7_777L)
        assertEquals(4_000L, timed.playback.anchorMs)
    }

    @Test
    fun `the host keeps what it sent, since the relay never echoes it`() {
        val created = room(host = true, track = null, queue = emptyList())
        val hosting = step(ListenTogether.State(), ListenTogetherState(), created)
        val own = hosting.copy(
            playback = hosting.playback.copy(seq = 9, track = PartyTrack("vid2"), isPlaying = true),
        )
        // A guest arriving changes the room, not what the host is playing.
        val withGuest = created.copy(members = created.members + RoomMember("u2", "Eos", isHost = false, isConnected = true))
        val after = step(own, created, withGuest)
        assertEquals(9L, after.playback.seq)
        assertEquals("vid2", after.playback.track?.videoId)
    }

    @Test
    fun `a new host supplies AutoPlay from its own switch`() {
        val created = step(ListenTogether.State(), ListenTogetherState(), room(host = true))
        assertTrue(created.playback.autoplayEnabled)
        val guest = step(ListenTogether.State(), ListenTogetherState(), room(host = false))
        assertFalse(guest.playback.autoplayEnabled)
        val promoted = step(guest, room(host = false), room(host = true))
        assertTrue(promoted.playback.autoplayEnabled)
    }

    @Test
    fun `guest unlocks controls when host advertises open control volume`() {
        val openRoom = room(host = false).copy(volume = 0.5f)
        val joinedOpen = step(ListenTogether.State(), ListenTogetherState(), openRoom)
        assertFalse(joinedOpen.hostOnlyControl)
        assertFalse(joinedOpen.controlsLocked)

        val lockedRoom = openRoom.copy(volume = 0f)
        val afterLock = step(joinedOpen, openRoom, lockedRoom)
        assertTrue(afterLock.hostOnlyControl)
        assertTrue(afterLock.controlsLocked)
    }

    @Test
    fun `leaving clears the room but never winds the seqs back`() {
        val first = room()
        val joined = step(ListenTogether.State(), ListenTogetherState(), first)
        val left = step(joined, first, ListenTogetherState(connection = ConnectionState.Disconnected))
        assertNull(left.code)
        assertNull(left.playback.track)
        assertTrue(left.playback.seq > joined.playback.seq)
        assertTrue(left.queue.seq > joined.queue.seq)
        assertEquals(ListenTogether.Connection.OFFLINE, left.connection)
    }

    @Test
    fun `a pending join is visible before the host answers`() {
        val waiting = ListenTogetherState(connection = ConnectionState.Connected("wss://relay.example/ws"), pendingJoinCode = "ABCD1234")
        val state = step(ListenTogether.State(), ListenTogetherState(), waiting)
        assertFalse(state.inParty)
        assertEquals("ABCD1234", state.pendingJoinCode)
    }

    @Test
    fun `a queue row moves and the playing row follows it`() {
        val items = listOf(PartyTrack("a"), PartyTrack("b"), PartyTrack("c"))
        assertEquals(listOf("b", "c", "a"), movedQueue(items, 0, 2, "a")?.map { it.videoId })
        assertNull(movedQueue(items, 0, 2, "b"))
        assertNull(movedQueue(items, 0, 3, null))
        assertEquals(2, indexAfterMove(index = 0, from = 0, to = 2))
        assertEquals(0, indexAfterMove(index = 1, from = 0, to = 2))
        assertEquals(2, indexAfterMove(index = 1, from = 2, to = 0))
        assertEquals(1, indexAfterMove(index = 1, from = 2, to = 3))
    }
}
