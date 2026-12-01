package com.nocturne.music

import androidx.media3.common.Player
import com.nocturne.music.data.devicelink.DeviceLink
import com.nocturne.music.data.listentogether.limusic.LinkConnection
import com.nocturne.music.data.listentogether.limusic.LinkState
import com.nocturne.music.data.listentogether.limusic.TrackInfo
import com.nocturne.music.data.listentogether.limusic.UserInfo
import com.nocturne.music.playback.isRemoteDeviceActive
import com.nocturne.music.playback.repeatModeFromWire
import com.nocturne.music.playback.repeatModeToWire
import com.nocturne.music.ui.player.toDeviceLinkUi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DeviceLinkRuleTest {

    @Test
    fun `pair code normalization strips separators and uppercases`() {
        assertEquals("AB12CD", DeviceLink.normalizePairCode(" ab12-cd "))
        assertEquals("9X8Y7Z", DeviceLink.normalizePairCode("9x8y 7z"))
        assertEquals("", DeviceLink.normalizePairCode("   "))
    }

    @Test
    fun `repeat mode maps cleanly to and from wire strings`() {
        assertEquals("off", repeatModeToWire(Player.REPEAT_MODE_OFF))
        assertEquals("one", repeatModeToWire(Player.REPEAT_MODE_ONE))
        assertEquals("all", repeatModeToWire(Player.REPEAT_MODE_ALL))

        assertEquals(Player.REPEAT_MODE_OFF, repeatModeFromWire("off"))
        assertEquals(Player.REPEAT_MODE_ONE, repeatModeFromWire("one"))
        assertEquals(Player.REPEAT_MODE_ALL, repeatModeFromWire("all"))
        assertEquals(Player.REPEAT_MODE_OFF, repeatModeFromWire("unknown"))
    }

    @Test
    fun `remote device is active only when connected peer is host with a track`() {
        val track = TrackInfo(id = "v1", title = "Song", artist = "Artist", duration = 180_000L)
        val base = LinkState(
            connection = LinkConnection.CONNECTED,
            selfId = "phone",
            hostId = "desktop",
            currentTrack = track,
            users = listOf(
                UserInfo(userId = "phone", username = "Galaxy", isHost = false, isConnected = true),
                UserInfo(userId = "desktop", username = "MacBook", isHost = true, isConnected = true),
                UserInfo(userId = "tablet", username = "iPad", isHost = false, isConnected = false),
            ),
        )
        assertTrue(base.isRemoteDeviceActive())
        assertFalse(base.copy(hostId = "phone").isRemoteDeviceActive())
        assertFalse(base.copy(currentTrack = null).isRemoteDeviceActive())
        assertFalse(base.copy(connection = LinkConnection.OFF).isRemoteDeviceActive())

        val ui = base.toDeviceLinkUi(linked = true)
        assertTrue(ui.remoteActive)
        assertEquals("MacBook", ui.activeDeviceName)
        assertEquals(listOf("desktop", "tablet"), ui.peers.map { it.id })
        assertTrue(ui.peers.first().active)
        assertFalse(ui.peers.last().online)
    }
}
