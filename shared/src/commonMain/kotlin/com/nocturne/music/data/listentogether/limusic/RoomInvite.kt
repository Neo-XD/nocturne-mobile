// Ported from SimoHypers/limusic-android composeApp/.../viewModel/ListenTogetherViewModel.kt at 6e7ec89 (GPL-3.0).
package com.nocturne.music.data.listentogether.limusic

/**
 * Limusic's room invites, so a code or QR made by either app opens in the other.
 *
 * An invite is `CODE` for the inviter's default relay, else `CODE@host`; a room link is
 * `limusic://listen?room=CODE` plus `&server=host`. Upstream reads links with Android's `Uri`;
 * this parses them by hand so the same code runs in common tests.
 */
object RoomInvite {
    /** The sync server's room codes: eight capital letters and digits. */
    const val CODE_LENGTH = 8

    /** The deep link host a room's QR code points at. */
    const val LINK_HOST = "listen"

    private const val SCHEME = "limusic"

    /** What a guest has to be sent: the bare code for an empty [server], else `CODE@host`. */
    fun makeInvite(
        server: String,
        code: String,
    ): String = if (server.isEmpty()) code else code + "@" + server.removePrefix("wss://").removeSuffix("/ws")

    /** (server, code) from an invite; server is empty for a bare code, null for anything that is not one. */
    fun parseInvite(raw: String): Pair<String, String>? {
        val s = raw.trim()
        if (s.isEmpty()) return null
        val at = s.lastIndexOf('@')
        val code = (if (at < 0) s else s.substring(0, at)).uppercase()
        if (!isCode(code)) return null
        if (at < 0) return "" to code
        var server = s.substring(at + 1)
        if (server.isEmpty() || server.any { it.isWhitespace() || it in "@?#" }) return null
        if (!server.startsWith("wss://") && !server.startsWith("ws://")) server = "wss://$server"
        if ('/' !in server.substringAfter("://")) server += "/ws"
        return server to code
    }

    /** What a room's QR code holds; a camera app opens it as a deep link. */
    fun makeLink(
        server: String,
        code: String,
    ): String {
        val link = "$SCHEME://$LINK_HOST?room=$code"
        if (server.isEmpty()) return link
        return link + "&server=" + percentEncode(makeInvite(server, code).substringAfter('@'))
    }

    /**
     * The invite a room link stands for (`CODE`, or `CODE@host`), or null when [text] is anything
     * else: another app's link, a code of the wrong shape, a server that is not one.
     */
    fun inviteOfLink(text: String): String? {
        val t = text.trim()
        val prefix = "$SCHEME://$LINK_HOST"
        if (!t.startsWith(prefix, ignoreCase = true)) return null
        val rest = t.substring(prefix.length).removePrefix("/")
        if (!rest.startsWith("?")) return null
        val query = queryOf(rest.substring(1).substringBefore('#')) ?: return null
        val code = query["room"]?.trim()?.uppercase() ?: return null
        if (!isCode(code)) return null
        val server = query["server"]?.trim().orEmpty()
        if (server.any { it.isWhitespace() || it in "@?#" }) return null
        return if (server.isEmpty()) code else "$code@$server"
    }

    private fun isCode(code: String): Boolean =
        code.length == CODE_LENGTH && code.all { it in 'A'..'Z' || it in '0'..'9' }

    /** The first value of each key, decoded; null when an escape is broken. */
    private fun queryOf(query: String): Map<String, String>? {
        val out = mutableMapOf<String, String>()
        for (pair in query.split('&')) {
            if (pair.isEmpty()) continue
            val key = percentDecode(pair.substringBefore('=')) ?: return null
            val value = percentDecode(pair.substringAfter('=', "")) ?: return null
            if (key !in out) out[key] = value
        }
        return out
    }

    private fun percentDecode(s: String): String? {
        val bytes = ArrayList<Byte>(s.length)
        var i = 0
        while (i < s.length) {
            val c = s[i]
            when {
                c == '%' -> {
                    if (i + 2 >= s.length) return null
                    val hi = s[i + 1].digitToIntOrNull(16) ?: return null
                    val lo = s[i + 2].digitToIntOrNull(16) ?: return null
                    bytes.add(((hi shl 4) or lo).toByte())
                    i += 3
                }
                // Android's getQueryParameter reads + as a space, and upstream relies on that.
                c == '+' -> {
                    bytes.add(' '.code.toByte())
                    i++
                }
                else -> {
                    c.toString().encodeToByteArray().forEach(bytes::add)
                    i++
                }
            }
        }
        return bytes.toByteArray().decodeToString()
    }

    /** Everything but RFC 3986's unreserved characters as %XX, so `ws://host:port/ws` survives a query. */
    private fun percentEncode(s: String): String =
        buildString {
            s.encodeToByteArray().forEach { b ->
                val c = b.toInt().toChar()
                if (c in 'A'..'Z' || c in 'a'..'z' || c in '0'..'9' || c in "-._~") {
                    append(c)
                } else {
                    append('%').append(HEX[(b.toInt() shr 4) and 0xF]).append(HEX[b.toInt() and 0xF])
                }
            }
        }

    private const val HEX = "0123456789ABCDEF"
}
