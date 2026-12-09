package com.nocturne.music.spotifynative

import android.util.Log
import com.nocturne.music.data.LikeState
import com.nocturne.music.data.model.ArtistRef
import com.nocturne.music.data.model.BrowseItem
import com.nocturne.music.data.model.BrowseType
import com.nocturne.music.data.model.HomeShelf
import com.nocturne.music.data.model.SearchFilter
import com.nocturne.music.data.model.SearchResult
import com.nocturne.music.data.model.ShelfItem
import com.nocturne.music.data.model.ShelfLayout
import com.nocturne.music.data.model.Song
import com.nocturne.music.data.spotify.SpotifyPlaylist
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale
import java.util.TimeZone

/**
 * Spotify catalog queries via Square's native librespot/Pathfinder core ([NativeBridge]).
 * Maps Spotify home, search, playlists, and contexts into Nocturne's shared UI models.
 */
object SquareSpotifyCatalog {
    private const val TAG = "SquareSpotifyCatalog"

    const val CONTEXT_BROWSE_PREFIX = "sp_ctx:"
    private const val LIKED_SONGS_COVER = "https://misc.scdn.co/liked-songs/liked-songs-300.png"

    // Persisted query hashes ported from Square's PathfinderKeys.kt.
    private const val HASH_HOME = "76243c78b0e20ecdbe41b794dec8cbe73f75e585b0a7201b8d2e84578412847a"
    private const val HASH_LIKED = "c2c53c28f71da143c0753c22dc84d98b315cb4275472ea5a597c29338ae20b23"
    private const val HASH_SEARCH = "db61238974d27839a136c9dc02bfdbe3fab7635f21cf85976ebff9a1ee281345"
    private const val APP_VERSION = "1.2.97.155.g5dd0dcaf-development"

    fun isSpotifyBrowseId(browseId: String): Boolean =
        browseId.startsWith(CONTEXT_BROWSE_PREFIX) || browseId.startsWith("spotify:")

    fun unwrapContextUri(browseId: String): String =
        browseId.removePrefix(CONTEXT_BROWSE_PREFIX)

    fun wrapContextUri(uri: String): String =
        if (uri.startsWith(CONTEXT_BROWSE_PREFIX)) uri else "$CONTEXT_BROWSE_PREFIX$uri"

    private fun languageTag(): String = Locale.getDefault().language.ifBlank { "en" }

    /** Fetches personalized Spotify Home shelves, falling back to the user's playlists. */
    suspend fun home(): Result<List<HomeShelf>> = withContext(Dispatchers.IO) {
        if (!SquareSpotifyEngine.isConnected) {
            return@withContext Result.failure(IllegalStateException("Sign in to Spotify in Settings first."))
        }
        val shelves = mutableListOf<HomeShelf>()
        runCatching {
            val raw = NativeBridge.homeFeed(
                timeZone = TimeZone.getDefault().id,
                language = languageTag(),
                hash = HASH_HOME,
                appVersion = APP_VERSION,
            )
            shelves.addAll(parseHomeShelves(raw))
        }.onFailure { err ->
            Log.w(TAG, "Pathfinder homeFeed failed, falling back to playlists: ${err.message}")
        }

        if (shelves.isEmpty()) {
            val userPlaylists = playlists().getOrDefault(emptyList())
            if (userPlaylists.isNotEmpty()) {
                shelves.add(
                    HomeShelf(
                        title = "Your Spotify Library",
                        items = userPlaylists.map { pl ->
                            ShelfItem(
                                title = pl.name,
                                subtitle = pl.owner ?: "Playlist",
                                thumbnailUrl = pl.imageUrl,
                                videoId = null,
                                browseId = wrapContextUri(pl.id),
                            )
                        },
                        layout = ShelfLayout.CARDS,
                    ),
                )
            }
        }
        Result.success(shelves)
    }

    /** Searches Spotify via Pathfinder `searchDesktop`. */
    suspend fun search(query: String, filter: SearchFilter): Result<List<SearchResult>> =
        withContext(Dispatchers.IO) {
            if (!SquareSpotifyEngine.isConnected) {
                return@withContext Result.failure(IllegalStateException("Sign in to Spotify in Settings first."))
            }
            runCatching {
                val escaped = JSONObject.quote(query.trim())
                val variables = """{"searchTerm":$escaped,"offset":0,"limit":20,"numberOfTopResults":5,"includeAudiobooks":false,"includeArtistHasConcertsField":false,"includePreReleases":false,"includeLocalConcertsField":false}"""
                val raw = NativeBridge.gatewayQuery(
                    operation = "searchDesktop",
                    hash = HASH_SEARCH,
                    variables = variables,
                    language = languageTag(),
                    appVersion = APP_VERSION,
                )
                parseSearchResults(raw, filter)
            }
        }

    /** Lists Liked Songs + the account's Spotify playlists via spclient rootlist. */
    suspend fun playlists(): Result<List<SpotifyPlaylist>> = withContext(Dispatchers.IO) {
        if (!SquareSpotifyEngine.isConnected) {
            return@withContext Result.failure(IllegalStateException("Spotify engine not connected"))
        }
        runCatching {
            val out = mutableListOf<SpotifyPlaylist>()
            val collectionUri = runCatching { NativeBridge.collectionUri() }.getOrDefault("")
            if (collectionUri.isNotBlank()) {
                out.add(
                    SpotifyPlaylist(
                        id = collectionUri,
                        name = "Liked Songs",
                        owner = "Spotify",
                        imageUrl = LIKED_SONGS_COVER,
                    ),
                )
            }
            val raw = NativeBridge.rootlist()
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val uri = obj.optString("uri").ifBlank { continue }
                if (uri == collectionUri || uri.startsWith("spotify:station:")) continue
                val name = obj.optString("name").ifBlank { "Playlist" }
                val art = obj.optString("artworkUrl").takeIf { it.isNotBlank() }
                    ?: obj.optString("image").takeIf { it.isNotBlank() }
                out.add(
                    SpotifyPlaylist(
                        id = uri,
                        name = name,
                        owner = obj.optString("owner").ifBlank { "Spotify" },
                        imageUrl = art,
                    ),
                )
            }
            out
        }
    }

    /** Resolves a Spotify playlist, album, artist, or Liked Songs URI into playable [Song]s. */
    suspend fun resolveContext(spotifyUri: String): Result<List<Song>> = withContext(Dispatchers.IO) {
        if (!SquareSpotifyEngine.isConnected) {
            return@withContext Result.failure(IllegalStateException("Spotify engine not connected"))
        }
        runCatching {
            if (spotifyUri.contains(":collection")) {
                val liked = fetchLikedSongs()
                if (liked.isNotEmpty()) return@runCatching liked
            }
            val rawUris = NativeBridge.contextTracks(spotifyUri)
            val arr = JSONArray(rawUris)
            val trackUris = buildList {
                for (i in 0 until arr.length()) {
                    val u = arr.optString(i)
                    if (u.startsWith("spotify:track:")) add(u)
                }
            }
            resolveTracksMetadata(trackUris)
        }
    }

    private fun fetchLikedSongs(): List<Song> {
        val out = mutableListOf<Song>()
        var offset = 0
        val pageSize = 100
        while (offset < 500) {
            val raw = runCatching {
                NativeBridge.likedSongs(
                    variables = """{"offset":$offset,"limit":$pageSize}""",
                    language = languageTag(),
                    hash = HASH_LIKED,
                    appVersion = APP_VERSION,
                )
            }.getOrNull() ?: break
            val page = parseLikedSongsPage(raw)
            if (page.isEmpty()) break
            out.addAll(page)
            if (page.size < pageSize) break
            offset += pageSize
        }
        if (out.isNotEmpty()) {
            LikeState.seedLiked(out.mapTo(HashSet()) { it.videoId })
        }
        return out
    }

    private fun resolveTracksMetadata(uris: List<String>): List<Song> {
        if (uris.isEmpty()) return emptyList()
        val out = mutableListOf<Song>()
        uris.chunked(50).forEach { chunk ->
            val reqJson = JSONArray(chunk).toString()
            val raw = runCatching { NativeBridge.tracksMetadata(reqJson) }.getOrNull() ?: return@forEach
            val arr = runCatching { JSONArray(raw) }.getOrNull() ?: return@forEach
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val uri = obj.optString("uri").ifBlank { continue }
                val title = obj.optString("name").ifBlank { continue }
                val artist = obj.optString("artist").ifBlank { "Spotify" }
                val artistUri = obj.optString("artistUri").takeIf { it.isNotBlank() }
                val album = obj.optString("album").takeIf { it.isNotBlank() }
                val albumUri = obj.optString("albumUri").takeIf { it.isNotBlank() }
                val art = obj.optString("artworkUrl").takeIf { it.isNotBlank() }
                val durationMs = obj.optLong("durationMs", 0L)
                out.add(
                    Song(
                        videoId = uri,
                        title = title,
                        artist = artist,
                        thumbnailUrl = art,
                        durationText = formatDuration(durationMs),
                        artistId = artistUri?.let(::wrapContextUri),
                        artists = listOf(ArtistRef(artist, artistUri?.let(::wrapContextUri))),
                        albumId = albumUri?.let(::wrapContextUri),
                        albumName = album,
                        sourceQuality = "HIGH",
                    ),
                )
            }
        }
        return out
    }

    private fun parseHomeShelves(raw: String): List<HomeShelf> {
        val sections = JSONObject(raw)
            .optJSONObject("data")
            ?.optJSONObject("home")
            ?.optJSONObject("sectionContainer")
            ?.optJSONObject("sections")
            ?.optJSONArray("items")
            ?: return emptyList()

        val shelves = mutableListOf<HomeShelf>()
        for (i in 0 until sections.length()) {
            val section = sections.optJSONObject(i) ?: continue
            val data = section.optJSONObject("data") ?: continue
            val title = data.optJSONObject("title")?.optString("transformedLabel").orEmpty()
            if (title.isBlank()) continue
            val itemsArr = section.optJSONObject("sectionItems")?.optJSONArray("items") ?: continue
            val shelfItems = buildList {
                for (j in 0 until itemsArr.length()) {
                    val item = itemsArr.optJSONObject(j) ?: continue
                    val uri = item.optString("uri").ifBlank { continue }
                    val contentData = item.optJSONObject("content")?.optJSONObject("data") ?: continue
                    val typename = contentData.optString("__typename")
                    val entry = when (typename) {
                        "Playlist" -> ShelfItem(
                            title = contentData.optString("name").ifBlank { continue },
                            subtitle = "Playlist",
                            thumbnailUrl = firstImageUrl(contentData.optJSONObject("images")),
                            videoId = null,
                            browseId = wrapContextUri(uri),
                        )
                        "Album" -> ShelfItem(
                            title = contentData.optString("name").ifBlank { continue },
                            subtitle = "Album",
                            thumbnailUrl = bestSourceUrl(contentData.optJSONObject("coverArt")),
                            videoId = null,
                            browseId = wrapContextUri(uri),
                        )
                        "Artist" -> ShelfItem(
                            title = contentData.optJSONObject("profile")?.optString("name").orEmpty().ifBlank { continue },
                            subtitle = "Artist",
                            thumbnailUrl = bestSourceUrl(contentData.optJSONObject("visuals")?.optJSONObject("avatarImage")),
                            videoId = null,
                            browseId = wrapContextUri(uri),
                        )
                        else -> null
                    }
                    if (entry != null) add(entry)
                }
            }
            if (shelfItems.isNotEmpty()) {
                shelves.add(HomeShelf(title = title, items = shelfItems, layout = ShelfLayout.CARDS))
            }
        }
        return shelves
    }

    private fun parseSearchResults(raw: String, filter: SearchFilter): List<SearchResult> {
        val search = JSONObject(raw).optJSONObject("data")?.optJSONObject("searchV2") ?: return emptyList()
        val out = mutableListOf<SearchResult>()

        val includeTracks = filter == SearchFilter.ALL || filter == SearchFilter.SONGS
        val includeArtists = filter == SearchFilter.ALL || filter == SearchFilter.ARTISTS
        val includeAlbums = filter == SearchFilter.ALL || filter == SearchFilter.ALBUMS
        val includePlaylists = filter == SearchFilter.ALL || filter == SearchFilter.PLAYLISTS

        if (includeTracks) {
            val tracks = search.optJSONObject("tracksV2")?.optJSONArray("items")
            if (tracks != null) {
                for (i in 0 until tracks.length()) {
                    val data = tracks.optJSONObject(i)?.optJSONObject("item")?.optJSONObject("data") ?: continue
                    val song = parseGatewayTrack(data) ?: continue
                    if (i == 0 && filter == SearchFilter.ALL) {
                        out.add(SearchResult.TopTrack(song))
                    } else {
                        out.add(SearchResult.Track(song))
                    }
                }
            }
        }

        if (includeArtists) {
            val artists = search.optJSONObject("artists")?.optJSONArray("items")
            if (artists != null) {
                for (i in 0 until artists.length()) {
                    val data = artists.optJSONObject(i)?.optJSONObject("data") ?: continue
                    val uri = data.optString("uri").takeIf { it.startsWith("spotify:artist:") } ?: continue
                    val name = data.optJSONObject("profile")?.optString("name").orEmpty().ifBlank { continue }
                    val art = bestSourceUrl(data.optJSONObject("visuals")?.optJSONObject("avatarImage"))
                    out.add(
                        SearchResult.Browse(
                            BrowseItem(
                                browseId = wrapContextUri(uri),
                                title = name,
                                subtitle = "Artist",
                                thumbnailUrl = art,
                                type = BrowseType.ARTIST,
                            ),
                        ),
                    )
                }
            }
        }

        if (includeAlbums) {
            val albums = search.optJSONObject("albumsV2")?.optJSONArray("items")
            if (albums != null) {
                for (i in 0 until albums.length()) {
                    val data = albums.optJSONObject(i)?.optJSONObject("data") ?: continue
                    val uri = data.optString("uri").takeIf { it.startsWith("spotify:album:") } ?: continue
                    val name = data.optString("name").ifBlank { continue }
                    val art = bestSourceUrl(data.optJSONObject("coverArt"))
                    out.add(
                        SearchResult.Browse(
                            BrowseItem(
                                browseId = wrapContextUri(uri),
                                title = name,
                                subtitle = "Album",
                                thumbnailUrl = art,
                                type = BrowseType.ALBUM,
                            ),
                        ),
                    )
                }
            }
        }

        if (includePlaylists) {
            val playlists = search.optJSONObject("playlists")?.optJSONArray("items")
            if (playlists != null) {
                for (i in 0 until playlists.length()) {
                    val data = playlists.optJSONObject(i)?.optJSONObject("data") ?: continue
                    val uri = data.optString("uri").takeIf { it.startsWith("spotify:playlist:") } ?: continue
                    val name = data.optString("name").ifBlank { continue }
                    val art = firstImageUrl(data.optJSONObject("images"))
                    out.add(
                        SearchResult.Browse(
                            BrowseItem(
                                browseId = wrapContextUri(uri),
                                title = name,
                                subtitle = "Playlist",
                                thumbnailUrl = art,
                                type = BrowseType.PLAYLIST,
                            ),
                        ),
                    )
                }
            }
        }

        return out
    }

    private fun parseLikedSongsPage(raw: String): List<Song> {
        val items = JSONObject(raw)
            .optJSONObject("data")
            ?.optJSONObject("me")
            ?.optJSONObject("library")
            ?.optJSONObject("tracks")
            ?.optJSONArray("items")
            ?: return emptyList()
        return buildList {
            for (i in 0 until items.length()) {
                val data = items.optJSONObject(i)?.optJSONObject("track")?.optJSONObject("data") ?: continue
                parseGatewayTrack(data)?.let(::add)
            }
        }
    }

    private fun parseGatewayTrack(data: JSONObject): Song? {
        val uri = data.optString("uri").takeIf { it.startsWith("spotify:track:") } ?: return null
        val name = data.optString("name").ifBlank { return null }
        val artistItems = data.optJSONObject("artists")?.optJSONArray("items")
        val artistRefs = buildList {
            if (artistItems != null) {
                for (i in 0 until artistItems.length()) {
                    val a = artistItems.optJSONObject(i) ?: continue
                    val aName = a.optJSONObject("profile")?.optString("name").orEmpty()
                    if (aName.isNotBlank()) {
                        val aUri = a.optString("uri").takeIf { it.startsWith("spotify:artist:") }
                        add(ArtistRef(aName, aUri?.let(::wrapContextUri)))
                    }
                }
            }
        }
        val artistText = artistRefs.joinToString(", ") { it.name }.ifBlank { "Spotify" }
        val albumObj = data.optJSONObject("albumOfTrack")
        val albumUri = albumObj?.optString("uri")?.takeIf { it.startsWith("spotify:album:") }
        val albumName = albumObj?.optString("name")?.takeIf { it.isNotBlank() }
        val art = bestSourceUrl(albumObj?.optJSONObject("coverArt"))
        val durationMs = data.optJSONObject("duration")?.optLong("totalMilliseconds", 0L)
            ?: data.optJSONObject("trackDuration")?.optLong("totalMilliseconds", 0L)
            ?: 0L
        return Song(
            videoId = uri,
            title = name,
            artist = artistText,
            thumbnailUrl = art,
            durationText = formatDuration(durationMs),
            artistId = artistRefs.firstOrNull()?.browseId,
            artists = artistRefs,
            albumId = albumUri?.let(::wrapContextUri),
            albumName = albumName,
            sourceQuality = "HIGH",
        )
    }

    private fun firstImageUrl(images: JSONObject?): String? {
        val first = images?.optJSONArray("items")?.optJSONObject(0) ?: return null
        return bestSourceUrl(first)
    }

    private fun bestSourceUrl(obj: JSONObject?): String? {
        val sources = obj?.optJSONArray("sources") ?: return null
        var fallback: String? = null
        for (i in 0 until sources.length()) {
            val s = sources.optJSONObject(i) ?: continue
            val url = s.optString("url").takeIf { it.isNotBlank() } ?: continue
            val w = s.optInt("width", 0)
            if (w in 250..640) return url
            if (fallback == null) fallback = url
        }
        return fallback
    }

    private fun formatDuration(ms: Long): String? {
        if (ms <= 0L) return null
        val totalSec = ms / 1000L
        val mins = totalSec / 60L
        val secs = totalSec % 60L
        return String.format(Locale.US, "%d:%02d", mins, secs)
    }
}
