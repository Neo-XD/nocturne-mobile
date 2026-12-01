package com.nocturne.music.data.spotify

import com.nocturne.music.data.Http
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

/**
 * Official Spotify Web API v1 client backed by a user's BYO OAuth PKCE bearer token.
 * Provides playlists, liked songs (with ISRCs for accurate YT Music matching), and playlist editing.
 */
object SpotifyWebApi {
    private const val BASE = "https://api.spotify.com/v1"
    private const val LIKED_COVER = "https://misc.scdn.co/liked-songs/liked-songs-640.png"
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val mediaType = "application/json; charset=utf-8".toMediaType()

    suspend fun playlists(token: String): List<SpotifyPlaylist> = withContext(Dispatchers.IO) {
        val collected = mutableListOf<SpotifyPlaylist>()
        var nextUrl: String? = "$BASE/me/playlists?limit=50"
        while (nextUrl != null) {
            val root = getJson(token, nextUrl)
            collected += parsePlaylistsPage(root)
            nextUrl = root["next"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
        }
        listOf(
            SpotifyPlaylist(
                id = SpotifyLibrary.LIKED_ID,
                name = "Liked Songs",
                owner = null,
                imageUrl = LIKED_COVER,
            ),
        ) + collected
    }

    suspend fun tracks(
        token: String,
        playlistId: String,
        onPage: (List<SpotifyTrack>) -> Unit = {},
    ): List<SpotifyTrack> = withContext(Dispatchers.IO) {
        val collected = mutableListOf<SpotifyTrack>()
        var nextUrl: String? = if (playlistId == SpotifyLibrary.LIKED_ID) {
            "$BASE/me/tracks?limit=50"
        } else {
            "$BASE/playlists/$playlistId/tracks?limit=100"
        }
        while (nextUrl != null) {
            val root = getJson(token, nextUrl)
            collected += parseTracksPage(root)
            onPage(collected.toList())
            nextUrl = root["next"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
        }
        collected
    }

    suspend fun cover(token: String, playlistId: String): String? = withContext(Dispatchers.IO) {
        if (playlistId == SpotifyLibrary.LIKED_ID) return@withContext LIKED_COVER
        val req = Request.Builder()
            .url("$BASE/playlists/$playlistId/images")
            .header("Authorization", "Bearer $token")
            .header("Accept", "application/json")
            .build()
        val body = Http.client.newCall(req).execute().use { res ->
            if (!res.isSuccessful) return@withContext null
            res.body.string()
        }
        json.parseToJsonElement(body).jsonArray
            .firstOrNull()?.jsonObject?.get("url")?.jsonPrimitive?.contentOrNull
    }

    suspend fun createPlaylist(
        token: String,
        name: String,
        description: String = "",
        isPublic: Boolean = false,
    ): SpotifyPlaylist = withContext(Dispatchers.IO) {
        val payload = buildCreatePlaylistBody(name, description, isPublic)
        val req = Request.Builder()
            .url("$BASE/me/playlists")
            .header("Authorization", "Bearer $token")
            .header("Accept", "application/json")
            .post(payload.toRequestBody(mediaType))
            .build()
        val root = executeJson(req)
        parseSinglePlaylist(root) ?: error("Unexpected playlist response")
    }

    suspend fun renamePlaylist(token: String, playlistId: String, name: String): Unit = withContext(Dispatchers.IO) {
        val payload = buildJsonObject { put("name", name.trim()) }.toString()
        val req = Request.Builder()
            .url("$BASE/playlists/$playlistId")
            .header("Authorization", "Bearer $token")
            .put(payload.toRequestBody(mediaType))
            .build()
        executeNoContent(req)
    }

    suspend fun addTracks(token: String, playlistId: String, trackIds: List<String>): Unit = withContext(Dispatchers.IO) {
        if (trackIds.isEmpty()) return@withContext
        val payload = buildAddTracksBody(trackIds)
        val req = Request.Builder()
            .url("$BASE/playlists/$playlistId/tracks")
            .header("Authorization", "Bearer $token")
            .post(payload.toRequestBody(mediaType))
            .build()
        executeNoContent(req)
    }

    suspend fun removeTracks(token: String, playlistId: String, trackIds: List<String>): Unit = withContext(Dispatchers.IO) {
        if (trackIds.isEmpty()) return@withContext
        val payload = buildRemoveTracksBody(trackIds)
        val req = Request.Builder()
            .url("$BASE/playlists/$playlistId/tracks")
            .header("Authorization", "Bearer $token")
            .delete(payload.toRequestBody(mediaType))
            .build()
        executeNoContent(req)
    }

    suspend fun reorderTrack(
        token: String,
        playlistId: String,
        rangeStart: Int,
        insertBefore: Int,
    ): Unit = withContext(Dispatchers.IO) {
        val payload = buildReorderBody(rangeStart, insertBefore)
        val req = Request.Builder()
            .url("$BASE/playlists/$playlistId/tracks")
            .header("Authorization", "Bearer $token")
            .put(payload.toRequestBody(mediaType))
            .build()
        executeNoContent(req)
    }

    private fun getJson(token: String, url: String): JsonObject {
        val req = Request.Builder()
            .url(url)
            .header("Authorization", "Bearer $token")
            .header("Accept", "application/json")
            .build()
        return executeJson(req)
    }

    private fun executeJson(req: Request): JsonObject {
        val body = Http.client.newCall(req).execute().use { res ->
            if (!res.isSuccessful) error("Spotify API HTTP ${res.code}")
            res.body.string()
        }
        return json.parseToJsonElement(body).jsonObject
    }

    private fun executeNoContent(req: Request) {
        Http.client.newCall(req).execute().use { res ->
            if (!res.isSuccessful) error("Spotify API HTTP ${res.code}")
        }
    }

    internal fun parsePlaylistsPage(root: JsonObject): List<SpotifyPlaylist> =
        root["items"]?.jsonArray.orEmpty().mapNotNull { el ->
            (el as? JsonObject)?.let(::parseSinglePlaylist)
        }

    internal fun parseSinglePlaylist(obj: JsonObject): SpotifyPlaylist? {
        val id = obj["id"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() } ?: return null
        val name = obj["name"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() } ?: return null
        val owner = obj["owner"]?.jsonObject?.get("display_name")?.jsonPrimitive?.contentOrNull
        val image = obj["images"]?.jsonArray?.firstOrNull()?.jsonObject?.get("url")?.jsonPrimitive?.contentOrNull
        return SpotifyPlaylist(id = id, name = name, owner = owner, imageUrl = image)
    }

    internal fun parseTracksPage(root: JsonObject): List<SpotifyTrack> =
        root["items"]?.jsonArray.orEmpty().mapNotNull { el ->
            val track = (el as? JsonObject)?.get("track") as? JsonObject ?: return@mapNotNull null
            val id = track["id"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            val title = track["name"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            val artist = track["artists"]?.jsonArray.orEmpty()
                .mapNotNull { it.jsonObject["name"]?.jsonPrimitive?.contentOrNull }
                .joinToString(", ")
            val albumObj = track["album"] as? JsonObject
            val album = albumObj?.get("name")?.jsonPrimitive?.contentOrNull
            val imageUrl = albumObj?.get("images")?.jsonArray?.firstOrNull()?.jsonObject?.get("url")?.jsonPrimitive?.contentOrNull
            val durationMs = track["duration_ms"]?.jsonPrimitive?.intOrNull ?: 0
            val isrc = (track["external_ids"] as? JsonObject)?.get("isrc")?.jsonPrimitive?.contentOrNull
                ?.trim()?.takeIf { it.isNotBlank() }
            SpotifyTrack(
                id = id,
                title = title,
                artist = artist,
                album = album,
                durationMs = durationMs,
                imageUrl = imageUrl,
                isrc = isrc,
            )
        }

    internal fun toTrackUri(trackId: String): String =
        if (trackId.startsWith("spotify:track:")) trackId else "spotify:track:$trackId"

    internal fun buildCreatePlaylistBody(name: String, description: String, isPublic: Boolean): String =
        buildJsonObject {
            put("name", name.trim())
            put("description", description.trim())
            put("public", isPublic)
        }.toString()

    internal fun buildAddTracksBody(trackIds: List<String>): String =
        buildJsonObject {
            putJsonArray("uris") {
                trackIds.forEach { add(toTrackUri(it)) }
            }
        }.toString()

    internal fun buildRemoveTracksBody(trackIds: List<String>): String =
        buildJsonObject {
            putJsonArray("tracks") {
                trackIds.forEach { id ->
                    addJsonObject { put("uri", toTrackUri(id)) }
                }
            }
        }.toString()

    internal fun buildReorderBody(rangeStart: Int, insertBefore: Int): String =
        buildJsonObject {
            put("range_start", rangeStart)
            put("insert_before", insertBefore)
            put("range_length", 1)
        }.toString()
}
