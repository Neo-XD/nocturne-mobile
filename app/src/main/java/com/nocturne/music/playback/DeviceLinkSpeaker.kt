package com.nocturne.music.playback

import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import com.nocturne.music.data.devicelink.DeviceLink
import com.nocturne.music.data.listentogether.ListenTogether
import com.nocturne.music.data.listentogether.limusic.LinkConnection
import com.nocturne.music.data.listentogether.limusic.LinkState
import com.nocturne.music.data.listentogether.limusic.RemoteAction
import com.nocturne.music.data.listentogether.toPartyTrack
import com.nocturne.music.data.listentogether.toTrackInfo
import com.nocturne.music.playback.cast.CastSink
import com.nocturne.music.playback.cast.RemoteSpeaker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * Exposes an active remote Play Anywhere device as a [RemoteSpeaker] so [PlaybackService]'s
 * SessionPlayer, NowPlayingScreen, MiniPlayer, notification, and lock screen all drive it.
 */
class DeviceLinkSpeaker(
    private val scope: CoroutineScope,
    private val localPlayer: () -> Player?,
    private val onChanged: () -> Unit = {},
) : RemoteSpeaker {

    override var sink: CastSink? = null

    private var job: Job? = null
    private var wasActive: Boolean = false
    private var mirroring: Boolean = false
    private var lastMirroredIds: List<String> = emptyList()
    private var lastMirroredTrackId: String? = null

    override val active: Boolean
        get() = !ListenTogether.state.value.inParty && DeviceLink.state.value.isRemoteDeviceActive()

    override val playWhenReady: Boolean
        get() = active && DeviceLink.state.value.isPlaying

    override val isPlaying: Boolean
        get() = active && DeviceLink.state.value.isPlaying

    override val playbackState: Int
        get() = if (active) Player.STATE_READY else Player.STATE_IDLE

    override val positionMs: Long
        get() = if (active) DeviceLink.positionNow().coerceAtLeast(0L) else 0L

    override val durationMs: Long
        get() = DeviceLink.state.value.currentTrack?.duration?.takeIf { it > 0L } ?: C.TIME_UNSET

    override val deviceVolume: Int
        get() = (DeviceLink.state.value.volume * 100f).roundToInt().coerceIn(0, 100)

    fun start() {
        stop()
        job = scope.launch(Dispatchers.Main) {
            DeviceLink.state.collect { state ->
                applyLinkState(state)
            }
        }
    }

    fun stop() {
        job?.cancel()
        job = null
    }

    override fun play() {
        if (!active) return
        DeviceLink.remote(RemoteAction.Play)
    }

    override fun pause() {
        if (!active) return
        DeviceLink.remote(RemoteAction.Pause)
    }

    override fun seekTo(positionMs: Long) {
        if (!active) return
        DeviceLink.remote(RemoteAction.Seek(positionMs.coerceAtLeast(0L)))
    }

    override fun setVolume(fraction: Float) {
        if (!active) return
        DeviceLink.remote(RemoteAction.SetVolume(fraction.coerceIn(0f, 1f).toDouble()))
    }

    override fun onLocalTransition(item: MediaItem?, reason: Int) {
        if (!active || mirroring) return
        val exo = localPlayer() ?: return
        val index = exo.currentMediaItemIndex
        if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_SEEK && index in 0 until exo.mediaItemCount) {
            DeviceLink.remote(RemoteAction.PlayIndex(index = index, id = item?.mediaId.orEmpty()))
            return
        }
        val song = item?.toSong() ?: return
        DeviceLink.remote(RemoteAction.PlayTrack(song.toPartyTrack(0L).toTrackInfo()))
    }

    override fun onLocalQueueChanged() = Unit

    override fun onLocalRepeatChanged(repeatMode: Int) {
        if (!active || mirroring) return
        DeviceLink.remote(RemoteAction.SetRepeat(repeatModeToWire(repeatMode)))
    }

    override fun onLocalStartedPlaying(player: Player) {
        if (!active || mirroring) return
        if (player.playWhenReady || player.isPlaying) {
            player.pause()
        }
    }

    private fun applyLinkState(state: LinkState) {
        val nowActive = !ListenTogether.state.value.inParty && state.isRemoteDeviceActive()
        val routeChanged = nowActive != wasActive
        wasActive = nowActive

        if (nowActive) {
            mirrorRemoteToLocalPlayer(state)
        } else if (routeChanged) {
            lastMirroredIds = emptyList()
            lastMirroredTrackId = null
        }

        if (routeChanged) {
            sink?.onRemoteRouteChanged()
        }
        if (nowActive || routeChanged) {
            sink?.onRemotePlaybackChanged()
            onChanged()
        }
    }

    private fun mirrorRemoteToLocalPlayer(state: LinkState) {
        val exo = localPlayer() ?: return
        val track = state.currentTrack ?: return
        val queueTracks = state.status?.items?.map { it.track }?.takeIf { it.isNotEmpty() }
            ?: state.queue.takeIf { it.isNotEmpty() }
            ?: listOf(track)
        val ids = queueTracks.map { it.id }
        val targetIndex = queueTracks.indexOfFirst { it.id == track.id }.coerceAtLeast(0)

        val startPos = DeviceLink.positionNow().coerceAtLeast(0L)
        mirroring = true
        try {
            if (exo.playWhenReady || exo.isPlaying) {
                exo.pause()
            }
            if (ids != lastMirroredIds) {
                val items = queueTracks.map { it.toPartyTrack().toSong().toMediaItem() }
                // Avoid exo.prepare() while mirroring a remote speaker: it buffers the stream
                // unnecessarily and fires async STATE_BUFFERING/isPlaying=false to MediaController.
                exo.setMediaItems(items, targetIndex, startPos)
                exo.pause()
                lastMirroredIds = ids
                lastMirroredTrackId = track.id
            } else if (track.id != lastMirroredTrackId && targetIndex in 0 until exo.mediaItemCount) {
                exo.seekTo(targetIndex, startPos)
                exo.pause()
                lastMirroredTrackId = track.id
            }
        } finally {
            mirroring = false
        }
    }
}

/** True when another linked device is connected and actively owns playback. */
internal fun LinkState.isRemoteDeviceActive(): Boolean =
    connection == LinkConnection.CONNECTED &&
        hostId.isNotEmpty() &&
        !isPlayer &&
        currentTrack != null
