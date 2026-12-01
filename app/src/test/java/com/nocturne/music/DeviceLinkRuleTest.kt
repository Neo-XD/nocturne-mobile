package com.nocturne.music

import androidx.media3.common.Player
import com.nocturne.music.data.devicelink.DeviceLink
import com.nocturne.music.playback.repeatModeFromWire
import com.nocturne.music.playback.repeatModeToWire
import org.junit.Assert.assertEquals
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
}
