package com.nocturne.music.spotifynative

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.SimpleBasePlayer
import androidx.media3.common.util.UnstableApi
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.nocturne.music.data.model.durationMillis
import com.nocturne.music.playback.toSong
import java.util.concurrent.Executors

/**
 * Media3 [SimpleBasePlayer] backed by Square's native Rust librespot core ([NativeBridge]).
 * Marshals native tokio events onto [applicationLooper] and serializes native commands off-main.
 */
@UnstableApi
class SquareSpotifyPlayer(
    context: Context,
    looper: Looper,
) : SimpleBasePlayer(looper), NativeEvents {

    companion object {
        private const val TAG = "SquareSpotifyPlayer"
        private const val DUCK_FACTOR = 0.25f

        fun isSpotifyMediaId(id: String?): Boolean {
            if (id.isNullOrBlank()) return false
            return id.startsWith("spotify:track:") || id.startsWith("sp_track:")
        }

        fun toSpotifyTrackUri(id: String): String = when {
            id.startsWith("spotify:track:") -> id
            id.startsWith("sp_track:") -> "spotify:track:${id.removePrefix("sp_track:")}"
            else -> "spotify:track:$id"
        }
    }

    private val appContext = context.applicationContext
    private val mainHandler = Handler(looper)
    private val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val commands = Executors.newSingleThreadExecutor { task ->
        Thread(task, "nocturne-librespot-cmd").apply { isDaemon = true }
    }

    private val items = mutableListOf<MediaItem>()
    private var currentIndex = 0
    private var wantPlay = false
    private var enginePlaying = false
    private var playbackState = Player.STATE_IDLE
    private var shuffleEnabled = false
    private var repeatModeState = Player.REPEAT_MODE_OFF
    private var volumeLevel = 1.0f

    private var anchorPositionMs = 0L
    private var anchorElapsedMs = SystemClock.elapsedRealtime()
    private var resumeAfterFocusLoss = false

    private val focusListener = AudioManager.OnAudioFocusChangeListener { change ->
        mainHandler.post {
            when (change) {
                AudioManager.AUDIOFOCUS_LOSS -> {
                    resumeAfterFocusLoss = false
                    if (wantPlay) pauseInternal(abandonFocus = true)
                }
                AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> {
                    resumeAfterFocusLoss = wantPlay
                    if (wantPlay) pauseInternal(abandonFocus = false)
                }
                AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> {
                    SquareSpotifyEngine.setAudioDuck(DUCK_FACTOR)
                }
                AudioManager.AUDIOFOCUS_GAIN -> {
                    SquareSpotifyEngine.setAudioDuck(1.0f)
                    if (resumeAfterFocusLoss) {
                        resumeAfterFocusLoss = false
                        playInternal()
                    }
                }
            }
        }
    }

    private val focusRequest: AudioFocusRequest = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                .build(),
        )
        .setOnAudioFocusChangeListener(focusListener)
        .build()

    init {
        SquareSpotifyEngine.addEventsListener(this)
    }

    private fun currentPositionLocked(): Long {
        if (items.isEmpty()) return 0L
        val base = if (enginePlaying && wantPlay) {
            anchorPositionMs + (SystemClock.elapsedRealtime() - anchorElapsedMs).coerceAtLeast(0L)
        } else {
            anchorPositionMs
        }
        val dur = currentDurationMs()
        return if (dur > 0L) base.coerceIn(0L, dur) else base.coerceAtLeast(0L)
    }

    private fun currentDurationMs(): Long {
        val item = items.getOrNull(currentIndex) ?: return 0L
        return item.toSong().durationMillis()
    }

    private fun setPositionAnchor(posMs: Long) {
        anchorPositionMs = posMs.coerceAtLeast(0L)
        anchorElapsedMs = SystemClock.elapsedRealtime()
    }

    private fun requestFocus(): Boolean =
        audioManager.requestAudioFocus(focusRequest) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED

    private fun abandonFocus() {
        runCatching { audioManager.abandonAudioFocusRequest(focusRequest) }
        SquareSpotifyEngine.setAudioDuck(1.0f)
    }

    private fun runNative(label: String, block: () -> Unit) {
        commands.execute {
            if (!SquareSpotifyEngine.isConnected) {
                Log.w(TAG, "$label skipped: Spotify engine not connected")
                return@execute
            }
            runCatching(block).onFailure { err ->
                Log.w(TAG, "$label failed: ${err.message}")
            }
        }
    }

    private fun loadCurrentQueueToNative(startPosMs: Long, startPlaying: Boolean) {
        val uris = items.map { toSpotifyTrackUri(it.mediaId) }
        val idx = currentIndex.coerceIn(0, (uris.size - 1).coerceAtLeast(0))
        if (uris.isEmpty()) return
        runNative("loadQueue") {
            runCatching { NativeBridge.setBitrate(SquareSpotifyEngine.desiredBitrateKbps()) }
            NativeBridge.loadQueue(
                uris = uris,
                index = idx,
                startPlaying = startPlaying,
                positionMs = startPosMs.coerceAtLeast(0L).toInt(),
            )
        }
    }

    private fun playInternal() {
        if (items.isEmpty()) return
        if (!requestFocus()) return
        wantPlay = true
        if (playbackState == Player.STATE_IDLE || playbackState == Player.STATE_ENDED) {
            playbackState = Player.STATE_BUFFERING
            loadCurrentQueueToNative(anchorPositionMs, startPlaying = true)
        } else {
            runNative("play") { NativeBridge.play() }
        }
        invalidateState()
    }

    private fun pauseInternal(abandonFocus: Boolean) {
        setPositionAnchor(currentPositionLocked())
        wantPlay = false
        enginePlaying = false
        if (abandonFocus) abandonFocus()
        runNative("pause") { NativeBridge.pause() }
        invalidateState()
    }

    override fun onEvent(type: String, uri: String, positionMs: Long) {
        mainHandler.post {
            when (type) {
                "loading" -> {
                    syncIndexForUri(uri)
                    playbackState = Player.STATE_BUFFERING
                    enginePlaying = false
                    setPositionAnchor(positionMs)
                }
                "playing" -> {
                    syncIndexForUri(uri)
                    playbackState = Player.STATE_READY
                    wantPlay = true
                    enginePlaying = true
                    setPositionAnchor(positionMs)
                }
                "paused" -> {
                    syncIndexForUri(uri)
                    playbackState = Player.STATE_READY
                    wantPlay = false
                    enginePlaying = false
                    setPositionAnchor(positionMs)
                }
                "position" -> {
                    if (uri.isNotEmpty()) syncIndexForUri(uri)
                    setPositionAnchor(positionMs)
                }
                "stopped" -> {
                    enginePlaying = false
                    wantPlay = false
                    playbackState = if (items.isEmpty()) Player.STATE_IDLE else Player.STATE_READY
                    setPositionAnchor(0L)
                }
                "end_of_track" -> {
                    enginePlaying = false
                    if (items.isNotEmpty() && currentIndex + 1 < items.size) {
                        currentIndex += 1
                        setPositionAnchor(0L)
                        playbackState = Player.STATE_BUFFERING
                    } else if (repeatModeState == Player.REPEAT_MODE_ALL && items.isNotEmpty()) {
                        currentIndex = 0
                        setPositionAnchor(0L)
                        playbackState = Player.STATE_BUFFERING
                    } else {
                        wantPlay = false
                        playbackState = Player.STATE_ENDED
                    }
                }
                "unavailable" -> {
                    Log.w(TAG, "Track unavailable on Spotify: $uri")
                    enginePlaying = false
                }
                else -> return@post
            }
            invalidateState()
        }
    }

    private fun syncIndexForUri(uri: String) {
        if (uri.isBlank() || items.isEmpty()) return
        val normalized = toSpotifyTrackUri(uri)
        val found = items.indexOfFirst { toSpotifyTrackUri(it.mediaId) == normalized }
        if (found >= 0) currentIndex = found
    }

    override fun getState(): State {
        val mediaItemData = items.map { item ->
            val durMs = item.toSong().durationMillis()
            val durUs = if (durMs > 0L) durMs * 1_000L else C.TIME_UNSET
            MediaItemData.Builder(item.mediaId)
                .setMediaItem(item)
                .setMediaMetadata(item.mediaMetadata)
                .setDurationUs(durUs)
                .setIsSeekable(true)
                .build()
        }

        val commandsBuilder = Player.Commands.Builder().addAll(
            Player.COMMAND_PLAY_PAUSE,
            Player.COMMAND_PREPARE,
            Player.COMMAND_STOP,
            Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM,
            Player.COMMAND_SEEK_TO_DEFAULT_POSITION,
            Player.COMMAND_SEEK_TO_MEDIA_ITEM,
            Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM,
            Player.COMMAND_SEEK_TO_NEXT,
            Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM,
            Player.COMMAND_SEEK_TO_PREVIOUS,
            Player.COMMAND_SET_SHUFFLE_MODE,
            Player.COMMAND_SET_REPEAT_MODE,
            Player.COMMAND_SET_MEDIA_ITEM,
            Player.COMMAND_CHANGE_MEDIA_ITEMS,
            Player.COMMAND_GET_CURRENT_MEDIA_ITEM,
            Player.COMMAND_GET_TIMELINE,
            Player.COMMAND_GET_METADATA,
            Player.COMMAND_SET_VOLUME,
            Player.COMMAND_GET_VOLUME,
        )

        val builder = State.Builder()
            .setAvailableCommands(commandsBuilder.build())
            .setPlaylist(mediaItemData)
            .setPlayWhenReady(wantPlay, Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST)
            .setPlaybackState(if (items.isEmpty()) Player.STATE_IDLE else playbackState)
            .setShuffleModeEnabled(shuffleEnabled)
            .setRepeatMode(repeatModeState)
            .setVolume(volumeLevel)

        if (mediaItemData.isNotEmpty()) {
            val idx = currentIndex.coerceIn(0, mediaItemData.lastIndex)
            builder.setCurrentMediaItemIndex(idx)
            builder.setContentPositionMs { currentPositionLocked() }
        }
        return builder.build()
    }

    override fun handlePrepare(): ListenableFuture<*> {
        if (items.isNotEmpty() && playbackState == Player.STATE_IDLE) {
            playbackState = Player.STATE_BUFFERING
            loadCurrentQueueToNative(anchorPositionMs, startPlaying = wantPlay)
        }
        return Futures.immediateVoidFuture()
    }

    override fun handleSetMediaItems(
        mediaItems: MutableList<MediaItem>,
        startIndex: Int,
        startPositionMs: Long,
    ): ListenableFuture<*> {
        items.clear()
        items.addAll(mediaItems)
        currentIndex = if (items.isEmpty()) 0 else startIndex.coerceIn(0, items.lastIndex)
        val pos = if (startPositionMs == C.TIME_UNSET) 0L else startPositionMs.coerceAtLeast(0L)
        setPositionAnchor(pos)
        enginePlaying = false
        if (items.isEmpty()) {
            wantPlay = false
            playbackState = Player.STATE_IDLE
            abandonFocus()
            runNative("stop") { NativeBridge.stop() }
        } else {
            playbackState = Player.STATE_BUFFERING
            if (wantPlay) requestFocus()
            loadCurrentQueueToNative(pos, startPlaying = wantPlay)
        }
        return Futures.immediateVoidFuture()
    }

    override fun handleAddMediaItems(index: Int, mediaItems: MutableList<MediaItem>): ListenableFuture<*> {
        val insertAt = index.coerceIn(0, items.size)
        items.addAll(insertAt, mediaItems)
        if (insertAt <= currentIndex && items.size > mediaItems.size) {
            currentIndex += mediaItems.size
        }
        val uris = items.map { toSpotifyTrackUri(it.mediaId) }
        val idx = currentIndex.coerceIn(0, (uris.size - 1).coerceAtLeast(0))
        runNative("setQueueOrder") { NativeBridge.setQueueOrder(uris, idx) }
        return Futures.immediateVoidFuture()
    }

    override fun handleRemoveMediaItems(fromIndex: Int, toIndex: Int): ListenableFuture<*> {
        val from = fromIndex.coerceIn(0, items.size)
        val to = toIndex.coerceIn(from, items.size)
        if (from < to) {
            items.subList(from, to).clear()
            if (items.isEmpty()) {
                currentIndex = 0
                wantPlay = false
                enginePlaying = false
                playbackState = Player.STATE_IDLE
                runNative("stop") { NativeBridge.stop() }
            } else {
                currentIndex = currentIndex.coerceIn(0, items.lastIndex)
                val uris = items.map { toSpotifyTrackUri(it.mediaId) }
                val idx = currentIndex
                runNative("setQueueOrder") { NativeBridge.setQueueOrder(uris, idx) }
            }
        }
        return Futures.immediateVoidFuture()
    }

    override fun handleMoveMediaItems(fromIndex: Int, toIndex: Int, newIndex: Int): ListenableFuture<*> {
        if (items.isEmpty()) return Futures.immediateVoidFuture()
        val from = fromIndex.coerceIn(0, items.lastIndex)
        val to = toIndex.coerceIn(from + 1, items.size)
        val slice = items.subList(from, to).toList()
        items.subList(from, to).clear()
        val dest = newIndex.coerceIn(0, items.size)
        items.addAll(dest, slice)
        val uris = items.map { toSpotifyTrackUri(it.mediaId) }
        val idx = currentIndex.coerceIn(0, items.lastIndex)
        runNative("setQueueOrder") { NativeBridge.setQueueOrder(uris, idx) }
        return Futures.immediateVoidFuture()
    }

    override fun handleSetPlayWhenReady(playWhenReady: Boolean): ListenableFuture<*> {
        if (playWhenReady) {
            playInternal()
        } else {
            resumeAfterFocusLoss = false
            pauseInternal(abandonFocus = true)
        }
        return Futures.immediateVoidFuture()
    }

    override fun handleSeek(mediaItemIndex: Int, positionMs: Long, seekCommand: Int): ListenableFuture<*> {
        if (items.isEmpty()) return Futures.immediateVoidFuture()
        val targetIndex = if (mediaItemIndex == C.INDEX_UNSET) currentIndex else mediaItemIndex.coerceIn(0, items.lastIndex)
        val targetPos = if (positionMs == C.TIME_UNSET) 0L else positionMs.coerceAtLeast(0L)
        val indexChanged = targetIndex != currentIndex

        currentIndex = targetIndex
        setPositionAnchor(targetPos)
        if (indexChanged) {
            playbackState = Player.STATE_BUFFERING
            enginePlaying = false
            if (wantPlay) requestFocus()
            loadCurrentQueueToNative(targetPos, startPlaying = wantPlay)
        } else {
            runNative("seek") { NativeBridge.seek(targetPos) }
        }
        return Futures.immediateVoidFuture()
    }

    override fun handleSetShuffleModeEnabled(shuffleModeEnabled: Boolean): ListenableFuture<*> {
        shuffleEnabled = shuffleModeEnabled
        runNative("setShuffle") { NativeBridge.setShuffle(shuffleModeEnabled) }
        return Futures.immediateVoidFuture()
    }

    override fun handleSetRepeatMode(repeatMode: Int): ListenableFuture<*> {
        repeatModeState = repeatMode
        val repeatAll = repeatMode == Player.REPEAT_MODE_ALL
        val repeatOne = repeatMode == Player.REPEAT_MODE_ONE
        runNative("setRepeat") { NativeBridge.setRepeat(repeatAll, repeatOne) }
        return Futures.immediateVoidFuture()
    }

    override fun handleSetVolume(volume: Float): ListenableFuture<*> {
        volumeLevel = volume.coerceIn(0f, 1f)
        val raw = (volumeLevel * 65535f).toInt().coerceIn(0, 65535)
        runNative("setVolume") { NativeBridge.volume = raw }
        return Futures.immediateVoidFuture()
    }

    override fun handleStop(): ListenableFuture<*> {
        wantPlay = false
        enginePlaying = false
        playbackState = Player.STATE_IDLE
        setPositionAnchor(0L)
        abandonFocus()
        runNative("stop") { NativeBridge.stop() }
        return Futures.immediateVoidFuture()
    }

    override fun handleRelease(): ListenableFuture<*> {
        SquareSpotifyEngine.removeEventsListener(this)
        abandonFocus()
        runNative("pause") { NativeBridge.pause() }
        commands.shutdown()
        return Futures.immediateVoidFuture()
    }
}
