package com.nocturne.music

import com.nocturne.music.cmfwatch.CmfWatchProtocol
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CmfWatchProtocolTest {
    @Test
    fun decodesWatchCommands() {
        assertEquals(CmfWatchProtocol.WatchCommand.Hello, CmfWatchProtocol.decode("N1?".toByteArray()))
        assertEquals(
            CmfWatchProtocol.WatchCommand.Transport(CmfWatchProtocol.CMD_LIKE),
            CmfWatchProtocol.decode(byteArrayOf('N'.code.toByte(), '1'.code.toByte(), 't'.code.toByte(), 3)),
        )
        assertEquals(
            CmfWatchProtocol.WatchCommand.Volume(80),
            CmfWatchProtocol.decode(byteArrayOf('N'.code.toByte(), '1'.code.toByte(), 'v'.code.toByte(), 80)),
        )
        assertEquals(
            CmfWatchProtocol.WatchCommand.DeviceSelect(1),
            CmfWatchProtocol.decode(byteArrayOf('N'.code.toByte(), '1'.code.toByte(), 'x'.code.toByte(), 1)),
        )
    }

    @Test
    fun encodesNowPlayingAndDevicesWithinBleLimit() {
        val now = CmfWatchProtocol.encodeNowPlaying(
            hasTrack = true,
            playing = true,
            liked = true,
            posPercent = 42,
            volPercent = 75,
            quality = "HIRES",
            title = "Midnight City — Deluxe",
            artist = "M83",
            colour565 = 0xF81F,
        )
        assertTrue(now.size <= CmfWatchProtocol.MSG_MAX)
        assertEquals('S'.code.toByte(), now[2])

        val devs = CmfWatchProtocol.encodeDevices(
            listOf(
                CmfWatchProtocol.DeviceEntry("phone", "This Phone", active = true, online = true, isThisPhone = true),
                CmfWatchProtocol.DeviceEntry("pc", "Nocturne PC", active = false, online = true, isThisPhone = false),
            ),
        )
        assertTrue(devs.size <= CmfWatchProtocol.MSG_MAX)
        assertEquals('D'.code.toByte(), devs[2])
        assertEquals(2.toByte(), devs[3])
    }
}
