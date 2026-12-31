package com.nocturne.music.data.folders

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.util.UUID

/** Shared cross-device playlist folder matching nocturne-music's sync_folders v1 schema. */
@Serializable
data class PlaylistFolder(
    val id: String,
    val name: String,
    @SerialName("parent_id") val parentId: String? = null,
    @SerialName("playlist_ids") val playlistIds: List<String> = emptyList(),
    @SerialName("created_at_ms") val createdAtMs: Long,
    @SerialName("updated_at_ms") val updatedAtMs: Long,
)

@Serializable
data class PlaylistFolderTombstone(
    val id: String,
    @SerialName("at_ms") val atMs: Long,
)

/** Wire payload exchanged over Device Link remote messages (`kind = "sync_folders"`). */
@Serializable
data class SyncFoldersPayload(
    val kind: String = "sync_folders",
    val v: Int = 1,
    @SerialName("at_ms") val atMs: Long,
    val folders: List<PlaylistFolder> = emptyList(),
    val deleted: List<PlaylistFolderTombstone> = emptyList(),
)

@Serializable
private data class FolderStoreSnapshot(
    val folders: List<PlaylistFolder> = emptyList(),
    val deleted: List<PlaylistFolderTombstone> = emptyList(),
    val collapsedIds: Set<String> = emptySet(),
)

/** Local store + LWW merge engine for playlist folders (collapsed state stays device-local). */
object PlaylistFolderStore {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private var storeFile: File? = null
    private val lock = Any()

    private val _folders = MutableStateFlow<List<PlaylistFolder>>(emptyList())
    val folders: StateFlow<List<PlaylistFolder>> = _folders.asStateFlow()

    private val _collapsedIds = MutableStateFlow<Set<String>>(emptySet())
    val collapsedIds: StateFlow<Set<String>> = _collapsedIds.asStateFlow()

    private var tombstones: MutableMap<String, Long> = mutableMapOf()

    fun init(context: Context) {
        synchronized(lock) {
            val file = File(context.filesDir, "playlist_folders.json")
            storeFile = file
            if (!file.exists()) return
            runCatching {
                val snap = json.decodeFromString<FolderStoreSnapshot>(file.readText())
                tombstones = snap.deleted.associate { it.id to it.atMs }.toMutableMap()
                _folders.value = snap.folders.sortedBy { it.createdAtMs }
                _collapsedIds.value = snap.collapsedIds
            }
        }
    }

    fun createFolder(name: String, parentId: String? = null): PlaylistFolder {
        val now = System.currentTimeMillis()
        val folder = PlaylistFolder(
            id = "fld_${UUID.randomUUID().toString().replace("-", "").take(12)}",
            name = name.trim().ifEmpty { "New Folder" },
            parentId = parentId,
            playlistIds = emptyList(),
            createdAtMs = now,
            updatedAtMs = now,
        )
        synchronized(lock) {
            tombstones.remove(folder.id)
            _folders.value = _folders.value + folder
            persistLocked()
        }
        return folder
    }

    fun renameFolder(folderId: String, newName: String) {
        val trimmed = newName.trim()
        if (trimmed.isEmpty()) return
        val now = System.currentTimeMillis()
        synchronized(lock) {
            _folders.value = _folders.value.map { folder ->
                if (folder.id == folderId) folder.copy(name = trimmed, updatedAtMs = now) else folder
            }
            persistLocked()
        }
    }

    fun deleteFolder(folderId: String) {
        val now = System.currentTimeMillis()
        synchronized(lock) {
            tombstones[folderId] = now
            // Re-parent direct children to root so no folder is orphaned.
            _folders.value = _folders.value
                .filterNot { it.id == folderId }
                .map { if (it.parentId == folderId) it.copy(parentId = null, updatedAtMs = now) else it }
            _collapsedIds.value = _collapsedIds.value - folderId
            persistLocked()
        }
    }

    fun addPlaylistToFolder(folderId: String, playlistId: String) {
        val now = System.currentTimeMillis()
        synchronized(lock) {
            _folders.value = _folders.value.map { folder ->
                if (folder.id == folderId && playlistId !in folder.playlistIds) {
                    folder.copy(playlistIds = folder.playlistIds + playlistId, updatedAtMs = now)
                } else {
                    folder
                }
            }
            persistLocked()
        }
    }

    fun removePlaylistFromFolder(folderId: String, playlistId: String) {
        val now = System.currentTimeMillis()
        synchronized(lock) {
            _folders.value = _folders.value.map { folder ->
                if (folder.id == folderId) {
                    folder.copy(playlistIds = folder.playlistIds - playlistId, updatedAtMs = now)
                } else {
                    folder
                }
            }
            persistLocked()
        }
    }

    fun toggleCollapsed(folderId: String) {
        synchronized(lock) {
            val current = _collapsedIds.value
            _collapsedIds.value = if (folderId in current) current - folderId else current + folderId
            persistLocked()
        }
    }

    fun exportSyncPayload(): SyncFoldersPayload = synchronized(lock) {
        SyncFoldersPayload(
            atMs = System.currentTimeMillis(),
            folders = _folders.value,
            deleted = tombstones.map { (id, atMs) -> PlaylistFolderTombstone(id = id, atMs = atMs) },
        )
    }

    /** Applies remote `sync_folders` payload using per-folder LWW by `updatedAtMs` (tombstone wins on tie). */
    fun mergeSyncPayload(payload: SyncFoldersPayload) {
        synchronized(lock) {
            val merged = _folders.value.associateBy { it.id }.toMutableMap()
            for (tomb in payload.deleted) {
                val prevTomb = tombstones[tomb.id] ?: Long.MIN_VALUE
                if (tomb.atMs > prevTomb) {
                    tombstones[tomb.id] = tomb.atMs
                }
                val existing = merged[tomb.id]
                if (existing != null && tomb.atMs >= existing.updatedAtMs) {
                    merged.remove(tomb.id)
                }
            }
            for (remote in payload.folders) {
                val tombAt = tombstones[remote.id]
                if (tombAt != null && tombAt >= remote.updatedAtMs) continue
                val local = merged[remote.id]
                if (local == null || remote.updatedAtMs > local.updatedAtMs) {
                    merged[remote.id] = remote
                }
            }
            _folders.value = merged.values.sortedBy { it.createdAtMs }
            _collapsedIds.value = _collapsedIds.value.intersect(merged.keys)
            persistLocked()
        }
    }

    private fun persistLocked() {
        val file = storeFile ?: return
        runCatching {
            val snap = FolderStoreSnapshot(
                folders = _folders.value,
                deleted = tombstones.map { (id, atMs) -> PlaylistFolderTombstone(id = id, atMs = atMs) },
                collapsedIds = _collapsedIds.value,
            )
            file.writeText(json.encodeToString(snap))
        }
    }
}
