package com.nocturne.music.data

import com.nocturne.music.data.model.LikeStatus
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Ratings changed during this app session, shared by the UI and playback service.
 *
 * The library remains the source for ratings that were already known at load time;
 * these overrides win over it so a notification tap and a player-screen tap paint
 * the same result immediately.
 */
object LikeState {
    private val _overrides = MutableStateFlow<Map<String, LikeStatus>>(emptyMap())
    val overrides: StateFlow<Map<String, LikeStatus>> = _overrides.asStateFlow()

    @Volatile
    private var onPersist: ((Map<String, LikeStatus>) -> Unit)? = null

    /** Restores persisted likes at startup and registers a callback for future updates. */
    fun attachPersistence(
        initial: Map<String, LikeStatus>,
        persist: (Map<String, LikeStatus>) -> Unit,
    ) {
        onPersist = persist
        if (initial.isNotEmpty()) {
            val merged = initial.toMutableMap()
            merged.putAll(_overrides.value)
            _overrides.value = merged
        }
    }

    fun set(videoId: String, status: LikeStatus) {
        val next = _overrides.value + (videoId to status)
        _overrides.value = next
        onPersist?.invoke(next)
    }

    /**
     * Records a rating read off a track's own menu, but only when the menu
     * actually states one. A missing like button or an absent rating (null)
     * must never overwrite what this session already knows — kept null
     * rather than INDIFFERENT so the two stay distinct — and an explicit
     * override already made this session always wins.
     */
    fun rememberStated(videoId: String, stated: LikeStatus?) {
        if (stated != null && stated != LikeStatus.INDIFFERENT && videoId !in _overrides.value) {
            set(videoId, stated)
        }
    }

    /** Seeds only ratings not already changed explicitly during this session. */
    fun seedLiked(videoIds: Set<String>) {
        if (videoIds.isEmpty()) return
        val next = _overrides.value.toMutableMap()
        videoIds.forEach { next.putIfAbsent(it, LikeStatus.LIKE) }
        if (next != _overrides.value) {
            _overrides.value = next
            onPersist?.invoke(next)
        }
    }

    fun clear() {
        _overrides.value = emptyMap()
        onPersist?.invoke(emptyMap())
    }
}
