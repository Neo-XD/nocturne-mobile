package com.nocturne.music.data.spotify

import com.nocturne.music.data.model.Song
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SpotifyWebApiTest {
    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun `parsePlaylistsPage extracts playlists and covers`() {
        val raw = """
            {
              "items": [
                {
                  "id": "pl1",
                  "name": "Late Night",
                  "owner": { "display_name": "Amrit" },
                  "images": [{ "url": "https://img/1.jpg" }]
                }
              ]
            }
        """.trimIndent()
        val list = SpotifyWebApi.parsePlaylistsPage(json.parseToJsonElement(raw).jsonObject)
        assertEquals(1, list.size)
        assertEquals("pl1", list[0].id)
        assertEquals("Late Night", list[0].name)
        assertEquals("Amrit", list[0].owner)
        assertEquals("https://img/1.jpg", list[0].imageUrl)
    }

    @Test
    fun `parseTracksPage extracts track metadata and ISRC`() {
        val raw = """
            {
              "items": [
                {
                  "track": {
                    "id": "tr1",
                    "name": "Starlight",
                    "duration_ms": 240000,
                    "artists": [{ "name": "Muse" }],
                    "album": {
                      "name": "Black Holes",
                      "images": [{ "url": "https://img/a.jpg" }]
                    },
                    "external_ids": { "isrc": "GBAHT0600241" }
                  }
                }
              ]
            }
        """.trimIndent()
        val tracks = SpotifyWebApi.parseTracksPage(json.parseToJsonElement(raw).jsonObject)
        assertEquals(1, tracks.size)
        assertEquals("tr1", tracks[0].id)
        assertEquals("Starlight", tracks[0].title)
        assertEquals("Muse", tracks[0].artist)
        assertEquals("GBAHT0600241", tracks[0].isrc)
    }

    @Test
    fun `playlist edit payloads format URIs and indices`() {
        val addBody = SpotifyWebApi.buildAddTracksBody(listOf("abc", "spotify:track:xyz"))
        assertTrue(addBody.contains("spotify:track:abc"))
        assertTrue(addBody.contains("spotify:track:xyz"))

        val removeBody = SpotifyWebApi.buildRemoveTracksBody(listOf("abc"))
        assertTrue(removeBody.contains("\"uri\":\"spotify:track:abc\""))

        val reorderBody = SpotifyWebApi.buildReorderBody(rangeStart = 1, insertBefore = 4)
        assertTrue(reorderBody.contains("\"range_start\":1"))
        assertTrue(reorderBody.contains("\"insert_before\":4"))
    }

    @Test
    fun `matchTrackWith prefers remembered override then ISRC then text query`() = runBlocking {
        val track = SpotifyTrack(
            id = "sp1",
            title = "Starlight",
            artist = "Muse",
            album = "Black Holes",
            durationMs = 240_000,
            imageUrl = null,
            isrc = "GBAHT0600241",
        )
        val overrideSong = Song(videoId = "yt-override", title = "Starlight (Studio)", artist = "Muse", thumbnailUrl = null, fromAutoplay = false)
        val isrcSong = Song(videoId = "yt-isrc", title = "Starlight", artist = "Muse", thumbnailUrl = null, fromAutoplay = false)
        val fallbackSong = Song(videoId = "yt-text", title = "Starlight", artist = "Muse", thumbnailUrl = null, fromAutoplay = false)

        // 1. Override wins without searching.
        val queries1 = mutableListOf<String>()
        val res1 = SpotifyImporter.matchTrackWith(
            track = track,
            override = { overrideSong },
            searchSongs = { q -> queries1 += q; emptyList() },
        )
        assertEquals("yt-override", res1?.videoId)
        assertTrue(queries1.isEmpty())

        // 2. ISRC search runs first and wins when it finds a match.
        val queries2 = mutableListOf<String>()
        val res2 = SpotifyImporter.matchTrackWith(
            track = track,
            searchSongs = { q ->
                queries2 += q
                if (q == "GBAHT0600241") listOf(isrcSong) else listOf(fallbackSong)
            },
        )
        assertEquals("yt-isrc", res2?.videoId)
        assertEquals(listOf("GBAHT0600241"), queries2)

        // 3. Falls back to title + artist when ISRC returns nothing.
        val queries3 = mutableListOf<String>()
        val res3 = SpotifyImporter.matchTrackWith(
            track = track,
            searchSongs = { q ->
                queries3 += q
                if (q == "GBAHT0600241") emptyList() else listOf(fallbackSong)
            },
        )
        assertEquals("yt-text", res3?.videoId)
        assertEquals(listOf("GBAHT0600241", "Starlight Muse"), queries3)

        // 4. Null when nothing matches.
        assertNull(SpotifyImporter.matchTrackWith(track = track.copy(isrc = null), searchSongs = { emptyList() }))
    }
}
