package com.nocturne.music.cmfwatch

import java.io.ByteArrayOutputStream
import java.text.Normalizer

/** Pure-Kotlin encoder/decoder for the Nocturne CMF Watch Pro 2 `N1` BLE protocol (<= 128 bytes/frame). */
object CmfWatchProtocol {
    const val MAGIC_0: Byte = 'N'.code.toByte()
    const val MAGIC_1: Byte = '1'.code.toByte()
    const val MSG_MAX = 128

    const val TITLE_MAX = 34
    const val ARTIST_MAX = 20
    const val QUALITY_MAX = 12
    const val DEV_NAME_MAX = 22
    const val QUERY_MAX = 24
    const val MAX_QUEUE = 20
    const val MAX_BROWSE = 20
    const val MAX_DEVICES = 8

    // Watch -> phone
    const val HELLO: Byte = '?'.code.toByte()
    const val TRANSPORT: Byte = 't'.code.toByte()
    const val VOLUME: Byte = 'v'.code.toByte()
    const val QUEUE_REQ: Byte = 'q'.code.toByte()
    const val QUEUE_PLAY: Byte = 'j'.code.toByte()
    const val DEVICES_REQ: Byte = 'd'.code.toByte()
    const val DEVICE_SELECT: Byte = 'x'.code.toByte()
    const val BROWSE_REQ: Byte = 'b'.code.toByte()
    const val BROWSE_PLAY: Byte = 'p'.code.toByte()
    const val SEARCH_REQ: Byte = 's'.code.toByte()

    // Phone -> watch
    const val NOW: Byte = 'S'.code.toByte()
    const val QUEUE: Byte = 'Q'.code.toByte()
    const val QUEUE_ITEMS: Byte = 'J'.code.toByte()
    const val DEVICES: Byte = 'D'.code.toByte()
    const val LIST_HDR: Byte = 'L'.code.toByte()
    const val LIST_ITEMS: Byte = 'I'.code.toByte()
    const val HEARTBEAT: Byte = 'H'.code.toByte()

    // Library / browse categories
    const val CAT_QUICK_PICKS = 1
    const val CAT_LISTEN_AGAIN = 2
    const val CAT_LIKED = 3
    const val CAT_PLAYLISTS = 4
    const val CAT_OFFLINE = 5
    const val CAT_SEARCH = 6
    const val SUB_NONE = 0xFF
    const val LIST_FLAG_FOLDER = 0x01

    const val NOW_PLAYING = 0x01
    const val NOW_LIKED = 0x02
    const val NOW_HAS_TRACK = 0x04

    const val DEV_ACTIVE = 0x01
    const val DEV_ONLINE = 0x02
    const val DEV_THIS_PHONE = 0x04

    const val CMD_TOGGLE = 0
    const val CMD_NEXT = 1
    const val CMD_PREV = 2
    const val CMD_LIKE = 3

    sealed interface WatchCommand {
        data object Hello : WatchCommand
        data class Transport(val cmd: Int) : WatchCommand
        data class Volume(val level: Int) : WatchCommand
        data object QueueRequest : WatchCommand
        data class QueuePlay(val index: Int) : WatchCommand
        data object DevicesRequest : WatchCommand
        data class DeviceSelect(val index: Int) : WatchCommand
        data class BrowseRequest(val cat: Int, val sub: Int) : WatchCommand
        data class BrowsePlay(val cat: Int, val sub: Int, val index: Int) : WatchCommand
        data class SearchRequest(val query: String) : WatchCommand
    }

    data class QueueEntry(val title: String, val artist: String, val colour565: Int = 0)
    data class BrowseEntry(val title: String, val subtitle: String)
    data class DeviceEntry(val id: String, val name: String, val active: Boolean, val online: Boolean, val isThisPhone: Boolean)

    fun decode(frame: ByteArray): WatchCommand? {
        if (frame.size < 3 || frame[0] != MAGIC_0 || frame[1] != MAGIC_1) return null
        return when (frame[2]) {
            HELLO -> WatchCommand.Hello
            TRANSPORT -> frame.getOrNull(3)?.let { WatchCommand.Transport(it.toInt() and 0xFF) }
            VOLUME -> frame.getOrNull(3)?.let { WatchCommand.Volume((it.toInt() and 0xFF).coerceIn(0, 100)) }
            QUEUE_REQ -> WatchCommand.QueueRequest
            QUEUE_PLAY -> frame.getOrNull(3)?.let { WatchCommand.QueuePlay(it.toInt() and 0xFF) }
            DEVICES_REQ -> WatchCommand.DevicesRequest
            DEVICE_SELECT -> frame.getOrNull(3)?.let { WatchCommand.DeviceSelect(it.toInt() and 0xFF) }
            BROWSE_REQ -> if (frame.size >= 5) {
                WatchCommand.BrowseRequest(frame[3].toInt() and 0xFF, frame[4].toInt() and 0xFF)
            } else null
            BROWSE_PLAY -> if (frame.size >= 6) {
                WatchCommand.BrowsePlay(
                    frame[3].toInt() and 0xFF,
                    frame[4].toInt() and 0xFF,
                    frame[5].toInt() and 0xFF,
                )
            } else null
            SEARCH_REQ -> if (frame.size >= 4) {
                val len = (frame[3].toInt() and 0xFF).coerceAtMost(frame.size - 4)
                WatchCommand.SearchRequest(String(frame, 4, len, Charsets.UTF_8).trim())
            } else null
            else -> null
        }
    }

    fun encodeHeartbeat(): ByteArray = byteArrayOf(MAGIC_0, MAGIC_1, HEARTBEAT)

    fun encodeNowPlaying(
        hasTrack: Boolean,
        playing: Boolean,
        liked: Boolean,
        posPercent: Int,
        volPercent: Int,
        quality: String,
        title: String,
        artist: String,
        colour565: Int,
    ): ByteArray {
        val q = plainAscii(quality, QUALITY_MAX)
        val t = plainAscii(title, TITLE_MAX)
        val a = plainAscii(artist, ARTIST_MAX)
        var flags = 0
        if (playing) flags = flags or NOW_PLAYING
        if (liked) flags = flags or NOW_LIKED
        if (hasTrack) flags = flags or NOW_HAS_TRACK
        val out = ByteArrayOutputStream(16 + q.size + t.size + a.size)
        out.write(MAGIC_0.toInt())
        out.write(MAGIC_1.toInt())
        out.write(NOW.toInt())
        out.write(flags)
        out.write(posPercent.coerceIn(0, 100))
        out.write(volPercent.coerceIn(0, 100))
        out.write(q.size)
        out.write(q)
        out.write(t.size)
        out.write(t)
        out.write(a.size)
        out.write(a)
        out.write(colour565 and 0xFF)
        out.write((colour565 ushr 8) and 0xFF)
        return out.toByteArray()
    }

    fun encodeQueue(entries: List<QueueEntry>, currentIndex: Int): List<ByteArray> {
        val capped = entries.take(MAX_QUEUE)
        val frames = ArrayList<ByteArray>(1 + (capped.size + 1) / 2)
        frames += byteArrayOf(
            MAGIC_0,
            MAGIC_1,
            QUEUE,
            capped.size.toByte(),
            currentIndex.coerceIn(0, (capped.size - 1).coerceAtLeast(0)).toByte(),
        )
        var start = 0
        while (start < capped.size) {
            val end = (start + 2).coerceAtMost(capped.size)
            val out = ByteArrayOutputStream(MSG_MAX)
            out.write(MAGIC_0.toInt())
            out.write(MAGIC_1.toInt())
            out.write(QUEUE_ITEMS.toInt())
            out.write(start)
            out.write(end - start)
            for (i in start until end) {
                val e = capped[i]
                val t = plainAscii(e.title, TITLE_MAX)
                val a = plainAscii(e.artist, ARTIST_MAX)
                out.write(t.size)
                out.write(t)
                out.write(a.size)
                out.write(a)
                out.write(e.colour565 and 0xFF)
                out.write((e.colour565 ushr 8) and 0xFF)
            }
            frames += out.toByteArray()
            start = end
        }
        return frames
    }

    fun encodeDevices(devices: List<DeviceEntry>): ByteArray {
        val capped = devices.take(MAX_DEVICES)
        val out = ByteArrayOutputStream(MSG_MAX)
        out.write(MAGIC_0.toInt())
        out.write(MAGIC_1.toInt())
        out.write(DEVICES.toInt())
        val written = ArrayList<Pair<Int, ByteArray>>(capped.size)
        var budget = MSG_MAX - 4
        for (d in capped) {
            val nameBytes = plainAscii(d.name, DEV_NAME_MAX)
            if (2 + nameBytes.size > budget) break
            var flags = 0
            if (d.active) flags = flags or DEV_ACTIVE
            if (d.online) flags = flags or DEV_ONLINE
            if (d.isThisPhone) flags = flags or DEV_THIS_PHONE
            written += flags to nameBytes
            budget -= (2 + nameBytes.size)
        }
        out.write(written.size)
        for ((flags, nameBytes) in written) {
            out.write(flags)
            out.write(nameBytes.size)
            out.write(nameBytes)
        }
        return out.toByteArray()
    }

    fun encodeBrowseList(
        cat: Int,
        sub: Int,
        title: String,
        isFolder: Boolean,
        entries: List<BrowseEntry>,
    ): List<ByteArray> {
        val capped = entries.take(MAX_BROWSE)
        val frames = ArrayList<ByteArray>(1 + (capped.size + 1) / 2)
        val titleBytes = plainAscii(title, DEV_NAME_MAX)
        val hdr = ByteArrayOutputStream(8 + titleBytes.size)
        hdr.write(MAGIC_0.toInt())
        hdr.write(MAGIC_1.toInt())
        hdr.write(LIST_HDR.toInt())
        hdr.write(cat and 0xFF)
        hdr.write(sub and 0xFF)
        hdr.write(capped.size)
        hdr.write(if (isFolder) LIST_FLAG_FOLDER else 0)
        hdr.write(titleBytes.size)
        hdr.write(titleBytes)
        frames += hdr.toByteArray()

        var start = 0
        while (start < capped.size) {
            val end = (start + 2).coerceAtMost(capped.size)
            val out = ByteArrayOutputStream(MSG_MAX)
            out.write(MAGIC_0.toInt())
            out.write(MAGIC_1.toInt())
            out.write(LIST_ITEMS.toInt())
            out.write(cat and 0xFF)
            out.write(start)
            out.write(end - start)
            for (i in start until end) {
                val e = capped[i]
                val t = plainAscii(e.title, TITLE_MAX)
                val a = plainAscii(e.subtitle, ARTIST_MAX)
                out.write(t.size)
                out.write(t)
                out.write(a.size)
                out.write(a)
            }
            frames += out.toByteArray()
            start = end
        }
        return frames
    }

    /** Folds Unicode text to printable ASCII because the CMF Watch stock font only has ASCII glyphs. */
    fun plainAscii(raw: String, maxBytes: Int): ByteArray {
        if (raw.isBlank() || maxBytes <= 0) return ByteArray(0)
        val folded = Normalizer.normalize(raw, Normalizer.Form.NFKD)
            .replace('\u2018', '\'')
            .replace('\u2019', '\'')
            .replace('\u201C', '"')
            .replace('\u201D', '"')
            .replace('\u2013', '-')
            .replace('\u2014', '-')
        val sb = StringBuilder(maxBytes)
        var lastSpace = false
        for (ch in folded) {
            val c = ch.code
            if (c in 0x20..0x7E) {
                if (ch == ' ') {
                    if (!lastSpace && sb.isNotEmpty()) {
                        sb.append(' ')
                        lastSpace = true
                    }
                } else {
                    sb.append(ch)
                    lastSpace = false
                }
                if (sb.length >= maxBytes) break
            }
        }
        return sb.toString().trim().take(maxBytes).toByteArray(Charsets.US_ASCII)
    }

    fun argbToRgb565(argb: Int): Int {
        val r = (argb ushr 16) and 0xFF
        val g = (argb ushr 8) and 0xFF
        val b = argb and 0xFF
        return ((r and 0xF8) shl 8) or ((g and 0xFC) shl 3) or (b ushr 3)
    }
}
