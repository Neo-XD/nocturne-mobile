package com.nocturne.music.data.settings

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import com.nocturne.music.data.model.Song
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

@Serializable
data class BlockedArtist(
    val id: String? = null,
    val name: String,
)

/**
 * Persisted list of artists the user chose to hide from feeds, search, and autoplay.
 */
object BlockedArtists {

    private const val PREFS = "bitchord_blocked_artists"
    private const val KEY_LIST = "blocked_artists_json"

    private val json = Json { ignoreUnknownKeys = true }
    private val listSerializer = ListSerializer(BlockedArtist.serializer())
    private var prefs: SharedPreferences? = null

    private val _artists = MutableStateFlow<List<BlockedArtist>>(emptyList())
    val artists: StateFlow<List<BlockedArtist>> = _artists.asStateFlow()

    fun init(context: Context) {
        val sp = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        prefs = sp
        _artists.value = runCatching {
            json.decodeFromString(listSerializer, sp.getString(KEY_LIST, null) ?: "[]")
        }.getOrDefault(emptyList())
    }

    fun block(id: String?, name: String) {
        val cleanName = name.trim()
        val cleanId = id?.trim()?.takeIf { it.isNotEmpty() }
        if (cleanName.isEmpty() && cleanId == null) return
        val current = _artists.value
        val already = current.any {
            (cleanId != null && it.id == cleanId) ||
                (cleanName.isNotEmpty() && it.name.equals(cleanName, ignoreCase = true))
        }
        if (already) return
        val next = current + BlockedArtist(id = cleanId, name = cleanName.ifEmpty { cleanId.orEmpty() })
        persist(next)
    }

    fun unblock(entry: BlockedArtist) {
        val next = _artists.value.filterNot {
            (entry.id != null && it.id == entry.id) ||
                it.name.equals(entry.name, ignoreCase = true)
        }
        persist(next)
    }

    fun isBlocked(song: Song): Boolean {
        val list = _artists.value
        if (list.isEmpty()) return false
        val songIds = buildSet {
            song.artistId?.takeIf { it.isNotBlank() }?.let(::add)
            song.artists.mapNotNull { it.browseId?.takeIf(String::isNotBlank) }.forEach(::add)
        }
        val songNames = buildList {
            song.artists.map { it.name.trim() }.filter { it.isNotEmpty() }.forEach(::add)
            if (isEmpty() && song.artist.isNotBlank()) {
                song.artist.split(",", "&", "feat.", "ft.", "×")
                    .map { it.trim() }
                    .filter { it.isNotEmpty() }
                    .forEach(::add)
            }
        }
        return list.any { blocked ->
            (blocked.id != null && blocked.id in songIds) ||
                songNames.any { it.equals(blocked.name, ignoreCase = true) }
        }
    }

    fun isBlocked(item: com.nocturne.music.data.model.ShelfItem): Boolean {
        val list = _artists.value
        if (list.isEmpty()) return false
        val browseId = item.browseId?.takeIf { it.isNotBlank() }
        val tokens = buildList {
            if (item.title.isNotBlank()) add(item.title.trim())
            if (item.subtitle.isNotBlank()) {
                item.subtitle.split("•", "·", ",", "&", "feat.", "ft.", "×")
                    .map { it.trim() }
                    .filter { it.isNotEmpty() }
                    .forEach(::add)
            }
        }
        return list.any { blocked ->
            (blocked.id != null && blocked.id == browseId) ||
                tokens.any { it.equals(blocked.name, ignoreCase = true) }
        }
    }

    private fun persist(next: List<BlockedArtist>) {
        _artists.value = next
        prefs?.edit {
            putString(KEY_LIST, json.encodeToString(listSerializer, next))
        }
    }
}
