package com.nocturne.music.cmfwatch

import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.media.AudioManager
import android.os.Bundle
import androidx.core.content.ContextCompat
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionToken
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import com.nocturne.music.data.OfflinePlaylists
import com.nocturne.music.data.YtMusicRepository
import com.nocturne.music.data.devicelink.DeviceLink
import com.nocturne.music.data.listentogether.limusic.RemoteAction
import com.nocturne.music.data.model.SearchFilter
import com.nocturne.music.data.model.SearchResult
import com.nocturne.music.data.model.Song
import com.nocturne.music.data.model.UserPlaylist
import com.nocturne.music.playback.ACTION_TOGGLE_FAVORITE
import com.nocturne.music.playback.PlaybackService
import com.nocturne.music.playback.toMediaItem
import com.nocturne.music.widget.MediaWidgetSnapshot
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

data class CmfWatchStatus(
    val enabled: Boolean = false,
    val connected: Boolean = false,
    val deviceName: String? = null,
    val statusText: String = "Off",
    val installing: Boolean = false,
    val installProgress: Float = 0f,
)

/**
 * Bridges Nocturne Mobile playback and Play Anywhere linked devices to the CMF Watch Pro 2 app (`N1`).
 */
object CmfWatchBridge {
    private const val PREFS = "cmf_watch_prefs"
    private const val KEY_ENABLED = "enabled"
    private const val ASSET_PACKAGE = "nocturne.wp2app"

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _status = MutableStateFlow(CmfWatchStatus())
    val status: StateFlow<CmfWatchStatus> = _status.asStateFlow()

    @Volatile private var appContext: Context? = null
    @Volatile private var channel: CmfWatchChannel? = null
    @Volatile private var heartbeatJob: Job? = null
    @Volatile private var linkObserveJob: Job? = null
    @Volatile private var colourJob: Job? = null
    @Volatile private var lastArtworkUrl: String? = null

    @Volatile private var lastTitle = ""
    @Volatile private var lastArtist = ""
    @Volatile private var lastQuality = ""
    @Volatile private var lastPlaying = false
    @Volatile private var lastLiked = false
    @Volatile private var lastPosPct = 0
    @Volatile private var lastColour565 = 0x529F
    @Volatile private var lastQueue: List<CmfWatchProtocol.QueueEntry> = emptyList()
    @Volatile private var lastQueueIndex = 0
    @Volatile private var lastDevices: List<CmfWatchProtocol.DeviceEntry> = emptyList()
    @Volatile private var lastPlaylists: List<UserPlaylist> = emptyList()
    @Volatile private var lastBrowseKey: Pair<Int, Int> = 0 to CmfWatchProtocol.SUB_NONE
    @Volatile private var lastBrowseSongs: List<Song> = emptyList()

    fun init(context: Context) {
        val app = context.applicationContext
        appContext = app
        val enabled = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_ENABLED, false)
        _status.update { it.copy(enabled = enabled, statusText = if (enabled) "Connecting..." else "Off") }
        if (enabled) start(app)
    }

    fun setEnabled(context: Context, enabled: Boolean) {
        val app = context.applicationContext
        appContext = app
        app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY_ENABLED, enabled).apply()
        if (enabled) {
            _status.update { it.copy(enabled = true, statusText = "Connecting...") }
            start(app)
        } else {
            stop()
            _status.update { CmfWatchStatus(enabled = false, statusText = "Off") }
        }
    }

    fun reconnect(context: Context) {
        val app = context.applicationContext
        appContext = app
        stop()
        _status.update { it.copy(enabled = true, statusText = "Reconnecting...") }
        start(app)
    }

    fun installBundledApp(context: Context, onResult: (Result<Unit>) -> Unit) {
        val ch = channel
        if (ch == null || !_status.value.connected) {
            onResult(Result.failure(IllegalStateException("Connect to your CMF Watch Pro 2 first")))
            return
        }
        scope.launch {
            _status.update { it.copy(installing = true, installProgress = 0f) }
            val result = runCatching {
                val bytes = context.applicationContext.assets.open(ASSET_PACKAGE).use { it.readBytes() }
                ch.installPackage(bytes) { p ->
                    _status.update { it.copy(installProgress = p) }
                }.getOrThrow()
            }
            _status.update { it.copy(installing = false, installProgress = 0f) }
            onResult(result)
        }
    }

    /** Called by PlaybackService alongside WearBridge.publish whenever local playback updates. */
    internal fun onLocalPlayback(
        context: Context,
        snapshot: MediaWidgetSnapshot,
        player: Player,
        playing: Boolean?,
    ) {
        appContext = context.applicationContext
        lastTitle = snapshot.title
        lastArtist = snapshot.artist
        lastPlaying = playing ?: player.playWhenReady
        lastLiked = snapshot.isLiked
        val dur = player.duration.coerceAtLeast(1L)
        lastPosPct = ((player.currentPosition.coerceAtLeast(0L) * 100L) / dur).toInt().coerceIn(0, 100)
        val count = player.mediaItemCount.coerceAtMost(CmfWatchProtocol.MAX_QUEUE)
        val q = ArrayList<CmfWatchProtocol.QueueEntry>(count)
        for (i in 0 until count) {
            val meta = player.getMediaItemAt(i).mediaMetadata
            q += CmfWatchProtocol.QueueEntry(
                title = meta.title?.toString().orEmpty(),
                artist = meta.artist?.toString().orEmpty(),
            )
        }
        lastQueue = q
        lastQueueIndex = player.currentMediaItemIndex.coerceAtLeast(0)
        updateArtworkColour(context.applicationContext, snapshot.artworkUrl)
        if (_status.value.connected) {
            scope.launch { pushNowPlaying() }
        }
    }

    private fun updateArtworkColour(context: Context, artworkUrl: String?) {
        val url = artworkUrl?.takeIf { it.isNotBlank() } ?: return
        if (url == lastArtworkUrl) return
        lastArtworkUrl = url
        colourJob?.cancel()
        colourJob = scope.launch {
            val rgb565 = extractPrimaryRgb565(context, url) ?: return@launch
            if (rgb565 != lastColour565) {
                lastColour565 = rgb565
                if (_status.value.connected) pushNowPlaying()
            }
        }
    }

    private suspend fun extractPrimaryRgb565(context: Context, url: String): Int? = runCatching {
        val req = ImageRequest.Builder(context)
            .data(url)
            .size(48)
            .allowHardware(false)
            .build()
        val result = SingletonImageLoader.get(context).execute(req) as? SuccessResult ?: return null
        val bmp = result.image.toBitmap()
        val w = bmp.width
        val h = bmp.height
        if (w <= 0 || h <= 0) return null
        val hsv = FloatArray(3)
        var bestScore = -1f
        var bestColor = 0
        var rSum = 0L
        var gSum = 0L
        var bSum = 0L
        var count = 0L
        for (y in 0 until h step 2) {
            for (x in 0 until w step 2) {
                val px = bmp.getPixel(x, y)
                val r = Color.red(px)
                val g = Color.green(px)
                val b = Color.blue(px)
                rSum += r
                gSum += g
                bSum += b
                count++
                Color.RGBToHSV(r, g, b, hsv)
                val sat = hsv[1]
                val v = hsv[2]
                // Prefer vivid, mid-to-bright tones that glow cleanly on black AMOLED.
                if (v in 0.22f..0.96f && sat >= 0.20f) {
                    val score = sat * 1.4f + (1f - kotlin.math.abs(v - 0.65f))
                    if (score > bestScore) {
                        bestScore = score
                        bestColor = px
                    }
                }
            }
        }
        val chosen = if (bestScore > 0f) {
            bestColor
        } else if (count > 0L) {
            Color.rgb((rSum / count).toInt(), (gSum / count).toInt(), (bSum / count).toInt())
        } else {
            return null
        }
        Color.RGBToHSV(Color.red(chosen), Color.green(chosen), Color.blue(chosen), hsv)
        hsv[2] = hsv[2].coerceAtLeast(0.55f)
        if (hsv[1] > 0.12f) hsv[1] = hsv[1].coerceAtLeast(0.45f)
        val boosted = Color.HSVToColor(hsv)
        val r5 = (Color.red(boosted) ushr 3) and 0x1F
        val g6 = (Color.green(boosted) ushr 2) and 0x3F
        val b5 = (Color.blue(boosted) ushr 3) and 0x1F
        val rgb565 = (r5 shl 11) or (g6 shl 5) or b5
        rgb565.takeIf { it != 0 }
    }.getOrNull()

    private fun start(app: Context) {
        val ch = CmfWatchChannel(
            context = app,
            onAppMessage = { bytes -> scope.launch { handleWatchFrame(bytes) } },
            onStateChanged = { connected, name, text ->
                _status.update { it.copy(connected = connected, deviceName = name, statusText = text) }
                if (connected) {
                    scope.launch {
                        pushNowPlaying()
                        pushDevices()
                    }
                }
            },
        )
        channel = ch
        ch.connect()

        heartbeatJob?.cancel()
        heartbeatJob = scope.launch {
            while (isActive) {
                delay(10_000L)
                if (_status.value.connected) {
                    channel?.sendAppMessage(CmfWatchProtocol.encodeHeartbeat())
                }
            }
        }

        linkObserveJob?.cancel()
        linkObserveJob = scope.launch {
            DeviceLink.state.collect { link ->
                if (link.hostId.isNotEmpty() && !link.isPlayer && link.currentTrack != null) {
                    val t = link.currentTrack!!
                    lastTitle = t.title
                    lastArtist = t.artist
                    lastPlaying = link.isPlaying
                    val dur = t.duration.coerceAtLeast(1L)
                    lastPosPct = ((DeviceLink.positionNow().coerceAtLeast(0L) * 100L) / dur).toInt().coerceIn(0, 100)
                    lastQueue = link.queue.take(CmfWatchProtocol.MAX_QUEUE).map {
                        CmfWatchProtocol.QueueEntry(it.title, it.artist)
                    }
                    appContext?.let { ctx -> updateArtworkColour(ctx, t.thumbnail) }
                    if (_status.value.connected) pushNowPlaying()
                }
                if (_status.value.connected) pushDevices()
            }
        }
    }

    private fun stop() {
        heartbeatJob?.cancel()
        heartbeatJob = null
        linkObserveJob?.cancel()
        linkObserveJob = null
        channel?.close()
        channel = null
    }

    private suspend fun handleWatchFrame(bytes: ByteArray) {
        when (val cmd = CmfWatchProtocol.decode(bytes)) {
            is CmfWatchProtocol.WatchCommand.Hello -> {
                pushNowPlaying()
                pushDevices()
            }
            is CmfWatchProtocol.WatchCommand.Transport -> handleTransport(cmd.cmd)
            is CmfWatchProtocol.WatchCommand.Volume -> handleVolume(cmd.level)
            is CmfWatchProtocol.WatchCommand.QueueRequest -> pushQueue()
            is CmfWatchProtocol.WatchCommand.QueuePlay -> handleQueueJump(cmd.index)
            is CmfWatchProtocol.WatchCommand.DevicesRequest -> pushDevices()
            is CmfWatchProtocol.WatchCommand.DeviceSelect -> handleDeviceSelect(cmd.index)
            is CmfWatchProtocol.WatchCommand.BrowseRequest -> handleBrowse(cmd.cat, cmd.sub)
            is CmfWatchProtocol.WatchCommand.BrowsePlay -> handleBrowsePlay(cmd.cat, cmd.sub, cmd.index)
            is CmfWatchProtocol.WatchCommand.SearchRequest -> handleSearch(cmd.query)
            null -> Unit
        }
    }

    private suspend fun pushNowPlaying() {
        val vol = currentVolumePercent()
        val frame = CmfWatchProtocol.encodeNowPlaying(
            hasTrack = lastTitle.isNotBlank(),
            playing = lastPlaying,
            liked = lastLiked,
            posPercent = lastPosPct,
            volPercent = vol,
            quality = lastQuality,
            title = lastTitle,
            artist = lastArtist,
            colour565 = lastColour565,
        )
        channel?.sendAppMessage(frame)
    }

    private suspend fun pushQueue() {
        for (frame in CmfWatchProtocol.encodeQueue(lastQueue, lastQueueIndex)) {
            channel?.sendAppMessage(frame)
            delay(35)
        }
    }

    private suspend fun pushDevices() {
        val link = DeviceLink.state.value
        val list = ArrayList<CmfWatchProtocol.DeviceEntry>()
        val phoneActive = link.hostId.isEmpty() || link.isPlayer
        list += CmfWatchProtocol.DeviceEntry(
            id = link.selfId,
            name = "This Phone",
            active = phoneActive,
            online = true,
            isThisPhone = true,
        )
        for (u in link.users) {
            if (u.userId == link.selfId) continue
            list += CmfWatchProtocol.DeviceEntry(
                id = u.userId,
                name = u.username.ifBlank { "Nocturne PC" },
                active = u.userId == link.hostId,
                online = true,
                isThisPhone = false,
            )
        }
        lastDevices = list
        channel?.sendAppMessage(CmfWatchProtocol.encodeDevices(list))
    }

    private fun currentVolumePercent(): Int {
        val link = DeviceLink.state.value
        if (link.hostId.isNotEmpty() && !link.isPlayer) {
            return (link.volume * 100f).toInt().coerceIn(0, 100)
        }
        val audio = appContext?.getSystemService(AudioManager::class.java) ?: return 50
        val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        val cur = audio.getStreamVolume(AudioManager.STREAM_MUSIC)
        return (cur * 100 / max).coerceIn(0, 100)
    }

    private fun handleTransport(cmd: Int) {
        val link = DeviceLink.state.value
        val remoteActive = link.hostId.isNotEmpty() && !link.isPlayer
        if (remoteActive) {
            when (cmd) {
                CmfWatchProtocol.CMD_TOGGLE ->
                    DeviceLink.remote(if (link.isPlaying) RemoteAction.Pause else RemoteAction.Play)
                CmfWatchProtocol.CMD_NEXT -> DeviceLink.remote(RemoteAction.Next)
                CmfWatchProtocol.CMD_PREV -> DeviceLink.remote(RemoteAction.Previous)
            }
            return
        }
        withController { ctrl ->
            when (cmd) {
                CmfWatchProtocol.CMD_TOGGLE -> if (ctrl.isPlaying) ctrl.pause() else ctrl.play()
                CmfWatchProtocol.CMD_NEXT -> ctrl.seekToNext()
                CmfWatchProtocol.CMD_PREV -> ctrl.seekToPrevious()
                CmfWatchProtocol.CMD_LIKE -> {
                    // Keep the MediaController alive until the async custom command completes.
                    val cmdFuture = ctrl.sendCustomCommand(
                        SessionCommand(ACTION_TOGGLE_FAVORITE, Bundle.EMPTY),
                        Bundle.EMPTY,
                    )
                    lastLiked = !lastLiked
                    scope.launch { pushNowPlaying() }
                    cmdFuture.addListener({
                        scope.launch {
                            delay(600)
                            pushNowPlaying()
                        }
                    }, ContextCompat.getMainExecutor(appContext ?: return@withController))
                }
            }
        }
    }

    private fun handleVolume(level: Int) {
        val link = DeviceLink.state.value
        if (link.hostId.isNotEmpty() && !link.isPlayer) {
            DeviceLink.remote(RemoteAction.SetVolume(level / 100.0))
            return
        }
        val audio = appContext?.getSystemService(AudioManager::class.java) ?: return
        val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        val target = (level * max + 50) / 100
        runCatching { audio.setStreamVolume(AudioManager.STREAM_MUSIC, target.coerceIn(0, max), 0) }
    }

    private fun handleQueueJump(index: Int) {
        withController { ctrl ->
            if (index in 0 until ctrl.mediaItemCount) {
                ctrl.seekTo(index, 0L)
                ctrl.play()
            }
        }
    }

    private fun handleDeviceSelect(index: Int) {
        val target = lastDevices.getOrNull(index) ?: return
        if (target.isThisPhone) {
            DeviceLink.continueHere()
        } else {
            DeviceLink.playOn(target.id)
        }
        scope.launch {
            delay(400)
            pushDevices()
        }
    }

    private suspend fun sendBrowseFrames(
        cat: Int,
        sub: Int,
        title: String,
        isFolder: Boolean,
        entries: List<CmfWatchProtocol.BrowseEntry>,
    ) {
        for (frame in CmfWatchProtocol.encodeBrowseList(cat, sub, title, isFolder, entries)) {
            channel?.sendAppMessage(frame)
            delay(35)
        }
    }

    private suspend fun handleBrowse(cat: Int, sub: Int) {
        when (cat) {
            CmfWatchProtocol.CAT_QUICK_PICKS -> {
                val songs = YtMusicRepository.quickPicks().getOrNull().orEmpty().take(CmfWatchProtocol.MAX_BROWSE)
                lastBrowseKey = cat to sub
                lastBrowseSongs = songs
                sendBrowseFrames(
                    cat,
                    sub,
                    "Quick picks",
                    false,
                    songs.map { CmfWatchProtocol.BrowseEntry(it.title, it.artist) },
                )
            }
            CmfWatchProtocol.CAT_LISTEN_AGAIN -> {
                val songs = YtMusicRepository.history().getOrNull().orEmpty().take(CmfWatchProtocol.MAX_BROWSE)
                lastBrowseKey = cat to sub
                lastBrowseSongs = songs
                sendBrowseFrames(
                    cat,
                    sub,
                    "Listen again",
                    false,
                    songs.map { CmfWatchProtocol.BrowseEntry(it.title, it.artist) },
                )
            }
            CmfWatchProtocol.CAT_LIKED -> {
                val songs = YtMusicRepository.browseSongs("VLLM").getOrNull()?.songs.orEmpty()
                    .take(CmfWatchProtocol.MAX_BROWSE)
                lastBrowseKey = cat to sub
                lastBrowseSongs = songs
                sendBrowseFrames(
                    cat,
                    sub,
                    "Liked songs",
                    false,
                    songs.map { CmfWatchProtocol.BrowseEntry(it.title, it.artist) },
                )
            }
            CmfWatchProtocol.CAT_PLAYLISTS -> {
                if (sub == CmfWatchProtocol.SUB_NONE) {
                    val playlists = YtMusicRepository.userPlaylists().getOrNull().orEmpty()
                        .take(CmfWatchProtocol.MAX_BROWSE)
                    lastPlaylists = playlists
                    sendBrowseFrames(
                        cat,
                        sub,
                        "Playlists",
                        true,
                        playlists.map { CmfWatchProtocol.BrowseEntry(it.title, it.subtitle) },
                    )
                } else {
                    val pl = lastPlaylists.getOrNull(sub)
                    val songs = if (pl != null) {
                        YtMusicRepository.browseSongs(pl.browseId).getOrNull()?.songs.orEmpty()
                            .take(CmfWatchProtocol.MAX_BROWSE)
                    } else {
                        emptyList()
                    }
                    lastBrowseKey = cat to sub
                    lastBrowseSongs = songs
                    sendBrowseFrames(
                        cat,
                        sub,
                        pl?.title ?: "Playlist",
                        false,
                        songs.map { CmfWatchProtocol.BrowseEntry(it.title, it.artist) },
                    )
                }
            }
            CmfWatchProtocol.CAT_OFFLINE -> {
                val songs = OfflinePlaylists.playlists.value
                    .flatMap { it.songs }
                    .distinctBy { it.videoId.ifBlank { it.localUri ?: it.title } }
                    .take(CmfWatchProtocol.MAX_BROWSE)
                lastBrowseKey = cat to sub
                lastBrowseSongs = songs
                sendBrowseFrames(
                    cat,
                    sub,
                    "Offline",
                    false,
                    songs.map { CmfWatchProtocol.BrowseEntry(it.title, it.artist) },
                )
            }
        }
    }

    private suspend fun handleSearch(query: String) {
        if (query.isBlank()) {
            sendBrowseFrames(CmfWatchProtocol.CAT_SEARCH, CmfWatchProtocol.SUB_NONE, "Search", false, emptyList())
            return
        }
        val results = YtMusicRepository.search(query, SearchFilter.SONGS).getOrNull().orEmpty()
        val songs = results.mapNotNull { r ->
            when (r) {
                is SearchResult.TopTrack -> r.song
                is SearchResult.Track -> r.song
                else -> null
            }
        }.filter { it.videoId.isNotBlank() }.take(10)
        lastBrowseKey = CmfWatchProtocol.CAT_SEARCH to CmfWatchProtocol.SUB_NONE
        lastBrowseSongs = songs
        sendBrowseFrames(
            CmfWatchProtocol.CAT_SEARCH,
            CmfWatchProtocol.SUB_NONE,
            query,
            false,
            songs.map { CmfWatchProtocol.BrowseEntry(it.title, it.artist) },
        )
    }

    private fun handleBrowsePlay(cat: Int, sub: Int, index: Int) {
        if (lastBrowseKey != (cat to sub) || lastBrowseSongs.isEmpty()) return
        val songs = lastBrowseSongs
        val startIdx = index.coerceIn(0, songs.lastIndex)
        val items = songs.map { it.toMediaItem() }
        withController { ctrl ->
            ctrl.setMediaItems(items, startIdx, 0L)
            ctrl.prepare()
            ctrl.play()
        }
    }

    private fun withController(block: (MediaController) -> Unit) {
        val ctx = appContext ?: return
        val token = SessionToken(ctx, ComponentName(ctx, PlaybackService::class.java))
        val future = MediaController.Builder(ctx, token).buildAsync()
        future.addListener({
            runCatching {
                val ctrl = future.get()
                block(ctrl)
            }
            // Delay release so async commands (e.g. ACTION_TOGGLE_FAVORITE, setMediaItems) finish delivering.
            scope.launch {
                delay(1_500L)
                ContextCompat.getMainExecutor(ctx).execute {
                    runCatching { MediaController.releaseFuture(future) }
                }
            }
        }, ContextCompat.getMainExecutor(ctx))
    }
}
