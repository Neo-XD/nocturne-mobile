package com.nocturne.music.data.spotify

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import com.nocturne.music.data.model.Song
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * Persists user-chosen YouTube Music overrides for Spotify tracks so wrong-version fixes stick.
 */
object SpotifyMatchOverrides {
    private const val PREFS_NAME = "spotify_match_overrides"
    private const val KEY_MAP = "overrides_json"

    private val json = Json { ignoreUnknownKeys = true }

    @Volatile
    private var prefs: SharedPreferences? = null

    @Volatile
    private var cache: Map<String, OverrideEntry> = emptyMap()

    @Serializable
    private data class OverrideEntry(
        val videoId: String,
        val title: String,
        val artist: String,
        val thumbnailUrl: String? = null,
        val durationText: String? = null,
        val albumName: String? = null,
    )

    fun init(context: Context) {
        val sp = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs = sp
        val raw = sp.getString(KEY_MAP, null)
        cache = if (!raw.isNullOrBlank()) {
            runCatching { json.decodeFromString<Map<String, OverrideEntry>>(raw) }.getOrDefault(emptyMap())
        } else {
            emptyMap()
        }
    }

    fun get(spotifyTrackId: String): Song? = cache[spotifyTrackId]?.let { e ->
        Song(
            videoId = e.videoId,
            title = e.title,
            artist = e.artist,
            thumbnailUrl = e.thumbnailUrl,
            durationText = e.durationText,
            albumName = e.albumName,
        )
    }

    fun set(spotifyTrackId: String, song: Song) {
        if (spotifyTrackId.isBlank() || song.videoId.isBlank()) return
        val next = cache + (
            spotifyTrackId to OverrideEntry(
                videoId = song.videoId,
                title = song.title,
                artist = song.artist,
                thumbnailUrl = song.thumbnailUrl,
                durationText = song.durationText,
                albumName = song.albumName,
            )
        )
        cache = next
        prefs?.edit { putString(KEY_MAP, json.encodeToString(next)) }
    }

    fun clear(spotifyTrackId: String) {
        if (!cache.containsKey(spotifyTrackId)) return
        val next = cache - spotifyTrackId
        cache = next
        prefs?.edit { putString(KEY_MAP, json.encodeToString(next)) }
    }
}
