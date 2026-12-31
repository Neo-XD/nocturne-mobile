package com.nocturne.music.playback

import androidx.media3.common.Player
import com.nocturne.music.data.DebugLog as Log
import com.nocturne.music.data.devicelink.DeviceLink
import com.nocturne.music.data.listentogether.ListenTogether
import com.nocturne.music.data.listentogether.toPartyTrack
import com.nocturne.music.data.listentogether.toTrackInfo
import com.nocturne.music.data.listentogether.limusic.LinkConnection
import com.nocturne.music.data.listentogether.limusic.LinkEvent
import com.nocturne.music.data.listentogether.limusic.LinkItem
import com.nocturne.music.data.listentogether.limusic.LinkSend
import com.nocturne.music.data.listentogether.limusic.LinkStatus
import com.nocturne.music.data.listentogether.limusic.PlaybackActionPayload
import com.nocturne.music.data.listentogether.limusic.PlaybackActions
import com.nocturne.music.data.listentogether.limusic.RemoteAction
import com.nocturne.music.data.listentogether.limusic.TrackInfo
import com.nocturne.music.data.model.Song
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Bridges ExoPlayer in [PlaybackService] with [DeviceLink] (Play Anywhere).
 * Stays inactive whenever a Listen Together party is running so the two sync systems never fight.
 */
class DeviceLinkSync(
    private val scope: CoroutineScope,
    private val player: () -> Player?,
) {
    private val jobs = mutableListOf<Job>()
    private var lastTrackId: String? = null
    private var lastPlaying: Boolean = false

    fun start() {
        stop()
        jobs += scope.launch {
            DeviceLink.events.collect { event ->
                when (event) {
                    is LinkEvent.HostChanged -> onHostChanged(event.hostId)
                    is LinkEvent.Remote -> onRemote(event.action)
                    LinkEvent.Kicked -> DeviceLink.handleKicked()
                    LinkEvent.Joined, is LinkEvent.Sync, is LinkEvent.PeerOnline -> Unit
                }
            }
        }
        jobs += scope.launch {
            DeviceLink.takeOverRequests.collect {
                takeOverLocally()
            }
        }
    }

    fun stop() {
        jobs.forEach { it.cancel() }
        jobs.clear()
    }

    /** Called from [PlaybackService] when the user drives playback locally. */
    fun onLocalIntent() {
        if (ListenTogether.state.value.inParty) return
        val current = DeviceLink.state.value
        if (current.connection != LinkConnection.CONNECTED) return
        if (current.isRemoteDeviceActive()) return
        scope.launch(Dispatchers.Main) {
            publishLocalPlayerState()
        }
    }

    private suspend fun onHostChanged(newHostId: String) {
        if (ListenTogether.state.value.inParty) return
        if (newHostId.isEmpty() || newHostId == DeviceLink.deviceId) return
        // One player at a time: pause locally the moment another linked device claims playback.
        withContext(Dispatchers.Main) {
            val exo = player() ?: return@withContext
            if (exo.isPlaying || exo.playWhenReady) {
                Log.i(TAG, "pausing local player because linked device $newHostId took over")
                exo.pause()
            }
        }
    }

    private suspend fun onRemote(action: RemoteAction) {
        if (ListenTogether.state.value.inParty) return
        if (action == RemoteAction.TakeOver) {
            takeOverLocally()
            return
        }
        withContext(Dispatchers.Main) {
            val exo = player() ?: return@withContext
            applyRemoteAction(exo, action)
            publishLocalPlayerState()
        }
    }

    private suspend fun takeOverLocally() {
        if (ListenTogether.state.value.inParty) return
        val remote = DeviceLink.state.value
        val track = remote.currentTrack ?: return
        val targetPos = DeviceLink.positionNow().coerceAtLeast(0L)
        withContext(Dispatchers.Main) {
            val exo = player() ?: return@withContext
            val queueTracks = remote.queue.ifEmpty { listOf(track) }
            val startIndex = queueTracks.indexOfFirst { it.id == track.id }.coerceAtLeast(0)
            val currentId = exo.currentMediaItem?.mediaId
            if (currentId != track.id) {
                val items = queueTracks.map { it.toPartyTrack().toSong().toMediaItem() }
                exo.setMediaItems(items, startIndex, targetPos)
                exo.prepare()
            } else {
                exo.seekTo(targetPos)
            }
            exo.play()
            publishChangeTrack(exo, playing = true)
        }
    }

    private fun publishLocalPlayerState() {
        val exo = player() ?: return
        val song = exo.currentMediaItem?.toSong() ?: return
        if (song.isUnshareableFile()) return
        val playing = exo.playWhenReady
        val pos = exo.currentPosition.coerceAtLeast(0L)
        val trackChanged = song.videoId != lastTrackId

        if (trackChanged) {
            publishChangeTrack(exo, playing = playing)
        } else {
            val action = if (playing) PlaybackActions.PLAY else PlaybackActions.PAUSE
            val decision = DeviceLink.publish(
                PlaybackActionPayload(
                    action = action,
                    trackId = song.videoId,
                    position = pos,
                    trackInfo = song.toPartyTrack(exo.duration).toTrackInfo(),
                    playing = playing,
                ),
            )
            if (decision == LinkSend.TAKEOVER) {
                publishChangeTrack(exo, playing = true)
            }
        }
        lastTrackId = song.videoId
        lastPlaying = playing
        DeviceLink.publishStatus(buildLinkStatus(exo))
    }

    private fun publishChangeTrack(exo: Player, playing: Boolean) {
        val song = exo.currentMediaItem?.toSong() ?: return
        val queue = (0 until exo.mediaItemCount).mapNotNull { i ->
            exo.getMediaItemAt(i).toSong().takeUnless(Song::isUnshareableFile)?.toPartyTrack(0L)?.toTrackInfo()
        }
        DeviceLink.publish(
            PlaybackActionPayload(
                action = PlaybackActions.CHANGE_TRACK,
                trackId = song.videoId,
                position = exo.currentPosition.coerceAtLeast(0L),
                trackInfo = song.toPartyTrack(exo.duration).toTrackInfo(),
                queue = queue,
                playing = playing,
            ),
        )
        DeviceLink.publishStatus(buildLinkStatus(exo))
    }

    private fun applyRemoteAction(exo: Player, action: RemoteAction) {
        when (action) {
            RemoteAction.Play -> exo.play()
            RemoteAction.Pause -> exo.pause()
            RemoteAction.Next -> if (exo.hasNextMediaItem()) exo.seekToNextMediaItem()
            RemoteAction.Previous -> if (exo.hasPreviousMediaItem()) exo.seekToPreviousMediaItem()
            is RemoteAction.Seek -> exo.seekTo(action.positionMs.coerceAtLeast(0L))
            is RemoteAction.PlayIndex ->
                if (action.index in 0 until exo.mediaItemCount) {
                    exo.seekToDefaultPosition(action.index)
                    exo.play()
                }
            is RemoteAction.Remove ->
                if (action.index in 0 until exo.mediaItemCount) exo.removeMediaItem(action.index)
            is RemoteAction.Move ->
                if (action.from in 0 until exo.mediaItemCount && action.to in 0 until exo.mediaItemCount) {
                    exo.moveMediaItem(action.from, action.to)
                }
            is RemoteAction.PlayTrack -> {
                exo.setMediaItem(action.track.toPartyTrack().toSong().toMediaItem())
                exo.prepare()
                exo.play()
            }
            is RemoteAction.PlayTracks -> {
                if (action.tracks.isEmpty()) return
                val start = (action.start ?: 0).coerceIn(0, action.tracks.lastIndex)
                exo.setMediaItems(action.tracks.map { it.toPartyTrack().toSong().toMediaItem() }, start, 0L)
                exo.prepare()
                exo.play()
            }
            is RemoteAction.PlayNext -> {
                val at = (exo.currentMediaItemIndex + 1).coerceIn(0, exo.mediaItemCount)
                exo.addMediaItems(at, action.tracks.map { it.toPartyTrack().toSong().toMediaItem() })
            }
            is RemoteAction.AddToQueue ->
                exo.addMediaItems(action.tracks.map { it.toPartyTrack().toSong().toMediaItem() })
            RemoteAction.ClearQueued -> {
                val next = exo.currentMediaItemIndex + 1
                if (next < exo.mediaItemCount) exo.removeMediaItems(next, exo.mediaItemCount)
            }
            is RemoteAction.SetShuffle -> exo.shuffleModeEnabled = action.on
            is RemoteAction.SetRepeat -> exo.repeatMode = repeatModeFromWire(action.mode)
            is RemoteAction.SetVolume -> {
                exo.volume = action.volume.toFloat().coerceIn(0f, 1f)
            }
            is RemoteAction.SetAudioFx -> {
                com.nocturne.music.data.settings.AppSettings.setPlaybackSpeed(action.speed.toFloat())
                val pitch = Math.pow(2.0, action.semitones / 12.0).toFloat()
                com.nocturne.music.data.settings.AppSettings.setPlaybackPitch(pitch)
                com.nocturne.music.data.settings.AppSettings.setPlaybackReverb(action.reverb.toFloat())
                com.nocturne.music.data.settings.AppSettings.setVocalReduction(action.vocalReduction.toFloat())
            }
            is RemoteAction.SetAutoplay,
            RemoteAction.TakeOver,
            is RemoteAction.SyncHello,
            is RemoteAction.SyncTheme,
            is RemoteAction.SyncFolders,
            -> Unit
        }
    }

    private companion object {
        private const val TAG = "DeviceLinkSync"
    }
}

internal fun repeatModeToWire(mode: Int): String = when (mode) {
    Player.REPEAT_MODE_ONE -> "one"
    Player.REPEAT_MODE_ALL -> "all"
    else -> "off"
}

internal fun repeatModeFromWire(mode: String): Int = when (mode.lowercase()) {
    "one" -> Player.REPEAT_MODE_ONE
    "all" -> Player.REPEAT_MODE_ALL
    else -> Player.REPEAT_MODE_OFF
}

private fun buildLinkStatus(exo: Player): LinkStatus {
    val items = (0 until exo.mediaItemCount).mapNotNull { i ->
        exo.getMediaItemAt(i).toSong().takeUnless(Song::isUnshareableFile)?.let { song ->
            LinkItem(track = song.toPartyTrack(0L).toTrackInfo())
        }
    }
    return LinkStatus(
        items = items,
        offset = 0,
        current = exo.currentMediaItemIndex.coerceAtLeast(0),
        shuffle = exo.shuffleModeEnabled,
        repeat = repeatModeToWire(exo.repeatMode),
    )
}

private fun Song.isUnshareableFile(): Boolean =
    videoId.startsWith("content://") || videoId.startsWith("file://")
