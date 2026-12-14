package com.nocturne.music

import android.app.Application
import androidx.annotation.OptIn
import androidx.compose.ui.ComposeUiFlags
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.media3.common.util.UnstableApi
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.disk.DiskCache
import coil3.disk.directory
import coil3.memory.MemoryCache
import coil3.request.allowHardware
import coil3.request.allowRgb565
import coil3.request.crossfade
import coil3.svg.SvgDecoder
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import okhttp3.OkHttpClient
import com.nocturne.music.auth.AuthStore
import com.nocturne.music.data.DebugLog
import com.nocturne.music.data.lyrics.LyricsTranslation
import androidx.appcompat.app.AppCompatDelegate
import com.nocturne.music.ui.player.AndroidPlayerHost
import com.nocturne.music.ui.player.PlayerPlatform
import com.nocturne.music.data.canvas.CanvasCache
import com.nocturne.music.data.smb.SmbCoverFetcher
import com.nocturne.music.data.webdav.WebDavCoilAuth
import com.nocturne.music.data.canvas.SpotifyToken
import com.nocturne.music.data.spotify.SpotifyAuth
import com.nocturne.music.data.spotify.SpotifyImporter
import com.nocturne.music.data.spotify.SpotifyLibrary
import com.nocturne.music.data.spotify.SpotifyMatchOverrides
import com.nocturne.music.playback.AudioCache
import com.nocturne.music.playback.LastPlayed
import com.nocturne.music.playback.BoundedContextPersistence
import com.nocturne.music.playback.OriginalVersion
import com.nocturne.music.data.innertube.Innertube
import com.nocturne.music.data.innertube.AndroidStreamHooks
import com.nocturne.music.data.devicelink.DeviceLink
import com.nocturne.music.data.listentogether.ListenTogether
import com.nocturne.music.data.scrobbling.LastFM
import com.nocturne.music.data.settings.AppSettings
import com.nocturne.music.data.settings.SearchHistory
import com.nocturne.music.data.sources.SourceRegistry
import com.nocturne.music.data.stats.ArtistFacts
import com.nocturne.music.data.stats.ListeningStats
import com.nocturne.music.download.Downloads
import com.nocturne.music.download.PlaylistSync
import com.nocturne.music.download.SmartDownloads
import androidx.work.Configuration
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlin.concurrent.thread

class NocturneApplication : Application(), SingletonImageLoader.Factory, Configuration.Provider {

    /** Asked for on first use rather than at launch; see [PlaylistSync.init]. */
    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder().build()

    @OptIn(UnstableApi::class)
    @kotlin.OptIn(ExperimentalComposeUiApi::class)
    override fun onCreate() {
        super.onCreate()
        // The player is drawn by the shared UI module; this is what it reads
        // underneath — settings, the Canvas decoder, outputs, the party.
        AndroidStreamHooks.installEarly()
        PlayerPlatform.install(AndroidPlayerHost(this))
        com.nocturne.music.cmfwatch.CmfWatchBridge.init(this)
        com.nocturne.music.ui.AppUi.install(com.nocturne.music.ui.AndroidAppUiHost)
        // The shared data layer (lyrics, the YouTube Music client) logs to
        // logcat on debug builds only, as the app's own DebugLog always has.
        if (BuildConfig.DEBUG) {
            DebugLog.sink = DebugLog.Sink { level, tag, message, error ->
                when (level) {
                    'D' -> android.util.Log.d(tag, message, error)
                    'I' -> android.util.Log.i(tag, message, error)
                    'W' -> android.util.Log.w(tag, message, error)
                    else -> android.util.Log.e(tag, message, error)
                }
            }
        } else {
            // R8 strips android.util.Log from a release build (proguard-rules.pro);
            // this stops Media3 composing the lines it would have handed it.
            androidx.media3.common.util.Log.setLogLevel(androidx.media3.common.util.Log.LOG_LEVEL_OFF)
            // java.util.logging reaches logcat without android.util.Log, through
            // the handler Android installs on its root logger — the Discord
            // gateway's connection chatter went out that way.
            java.util.logging.LogManager.getLogManager().reset()
            java.util.logging.Logger.getLogger("").level = java.util.logging.Level.OFF
        }
        // Compose re-votes the window's frame rate from dispatchDraw on every
        // frame (API 35+), and Samsung's View logs each vote together with a
        // stack walk of its caller: measured on an S22, 8,000 lines in two
        // minutes, two stack traces built on the main thread per frame. The app
        // asks for its refresh rate itself (MainActivity.applyPerformanceMode),
        // so those votes buy nothing — and they kept resetting that request.
        ComposeUiFlags.isAdaptiveRefreshRateEnabled = false
        // The Spotify library and import live in the shared module; the tokens are the WebView's.
        SpotifyLibrary.auth = SpotifyLibrary.Auth {
            SpotifyToken.accessToken()?.let { SpotifyLibrary.Tokens(it, SpotifyToken.clientToken()) }
        }
        SpotifyLibrary.oauthToken = { SpotifyAuth.accessToken() }
        SpotifyImporter.overrideLookup = { SpotifyMatchOverrides.get(it) }
        // The per-app language picker, which YouTube Music's `hl` follows.
        // Full tag (zh-Hant / zh-Hans preserved); Innertube maps to hl/gl.
        Innertube.appLanguage = { AppCompatDelegate.getApplicationLocales().get(0)?.toLanguageTag() }
        migrateScriptOnlyAppLocale()
        LyricsTranslation.cacheDir = cacheDir
        com.nocturne.music.ui.components.AiDetector.cacheDir = filesDir
        // PlaybackService shares this process, so seeding the cookie here means
        // stream resolution is authenticated from the first play onwards.
        authStore = AuthStore(this)
        SpotifyAuth.init(authStore)
        // Migration-safe: an old single cookie becomes the first encrypted
        // session, while newer installs restore the profile the listener chose.
        val restoredSession = authStore.activeSession
        if (restoredSession != null && authStore.activeAccountId == null) {
            authStore.select(restoredSession.accountId, restoredSession.activeProfileId)
        }
        authStore.cookie = restoredSession?.cookie
        Innertube.cookie = restoredSession?.cookie
        if (restoredSession != null) {
            restoredSession.profiles.firstOrNull { it.profileId == restoredSession.activeProfileId }
                ?.let { Innertube.selectChannel(it.pageId, it.dataSyncId, it.authUser) }
            if (AppSettings.musicSource.value != "spotify") {
                CoroutineScope(Dispatchers.IO).launch { Innertube.ensureSessionScope() }
            }
        }
        AppSettings.init(this, authStore)
        initLikeStatePersistence()
        LastPlayed.init(this)
        ListenTogether.init(this)
        DeviceLink.init(this, authStore)
        com.nocturne.music.data.presence.AndroidPresence.install(this)

        // Heavy disk, Keystore, Media3 SimpleCache, and non-frame-1 inits run off the main thread
        // in parallel so MainActivity renders its first frame immediately without blocking startup.
        val appCtx = this
        val startupScope = CoroutineScope(Dispatchers.IO)
        startupScope.launch {
            com.nocturne.music.data.settings.BlockedArtists.init(appCtx)
            SearchHistory.init(appCtx)
            BoundedContextPersistence.init(appCtx)
            com.nocturne.music.playback.PartyPersonalQueueStash.init(appCtx)
            OriginalVersion.init(appCtx)
            SpotifyToken.init(appCtx)
            initLastfm()
        }
        if (AppSettings.musicSource.value == "spotify") {
            startupScope.launch { com.nocturne.music.spotifynative.SquareSpotifyEngine.init(appCtx) }
        }
        startupScope.launch { SourceRegistry.init(appCtx) }
        startupScope.launch { AndroidStreamHooks.initInnerTubeX(appCtx) }
        startupScope.launch { CanvasCache.init(appCtx) }
        startupScope.launch { AudioCache.init(appCtx) }
        startupScope.launch {
            Downloads.init(appCtx)
            kotlinx.coroutines.withContext(Dispatchers.Main) {
                PlaylistSync.init(appCtx)
                SmartDownloads.init(appCtx)
            }
        }
        startupScope.launch {
            SpotifyMatchOverrides.init(appCtx)
            com.nocturne.music.data.sources.addon.AddonAuth.init(appCtx)
            com.nocturne.music.playback.audio.LosslessOutput.init(appCtx)
            ListeningStats.init(appCtx)
            ArtistFacts.init(appCtx)
            if (AppSettings.consumeVersionUpdate(BuildConfig.VERSION_CODE)) {
                SingletonImageLoader.get(appCtx).let { loader ->
                    loader.memoryCache?.clear()
                    loader.diskCache?.clear()
                }
            }
        }
    }

    /**
     * Coil's own transport, separate from [Http][com.nocturne.music.data.Http]'s
     * playback-tuned client.
     *
     * Wikimedia (which serves signature art) answers generic clients with
     * HTTP 403 under its User-Agent policy, so every image request carries an
     * identifying agent. Anything else falls through to Coil's own fetchers.
     */
    private val coilHttpClient: OkHttpClient by lazy {
        val dispatcher = okhttp3.Dispatcher().apply {
            maxRequests = 64
            maxRequestsPerHost = 10
        }
        OkHttpClient.Builder()
            .dispatcher(dispatcher)
            .connectionPool(okhttp3.ConnectionPool(8, 5, java.util.concurrent.TimeUnit.MINUTES))
            .addInterceptor { chain ->
                chain.proceed(
                    chain.request().newBuilder()
                        .header(
                            "User-Agent",
                            "Nocturne/${BuildConfig.VERSION_NAME} (Android; +https://github.com/Neo-XD/nocturne-mobile)",
                        )
                        .build(),
                )
            }
            .build()
    }

    /**
     * Artwork loading, which was previously left entirely on Coil's defaults.
     *
     * The defaults aren't unreasonable, but the disk cache is sized at 2% of
     * free space — which on a full phone is the 10MB floor, a few screens of
     * covers, and covers are exactly the thing worth still having tomorrow.
     * Naming a directory alongside it keeps that cache somewhere identifiable
     * rather than in the process's temp dir.
     */
    override fun newImageLoader(context: PlatformContext): ImageLoader =
        ImageLoader.Builder(context)
            // Covers on the WebDAV server need the credential or every one
            // of them 401s — which reads as "this track has no artwork".
            // Coil's own transport never sees Http.client's interceptor, so
            // the header is attached per request instead. See WebDavCoilAuth.
            .components {
                add(WebDavCoilAuth())
                // Covers filed on the SMB share; anything else falls
                // through to Coil's own fetchers. See SmbCoverFetcher.
                add(SmbCoverFetcher.Factory())
                // Artist signatures are usually SVG, which Coil can't
                // decode without this. See ArtistSignatureRepository.
                add(SvgDecoder.Factory())
                // Wikimedia 403s Coil's default client; see [coilHttpClient].
                add(OkHttpNetworkFetcherFactory(callFactory = { coilHttpClient }))
            }
            .memoryCache {
                MemoryCache.Builder()
                    .maxSizePercent(context, 0.15)
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(cacheDir.resolve("image_cache"))
                    .maxSizeBytes(100L * 1024 * 1024)
                    .build()
            }
            // Shorter crossfade + RGB_565 for opaque covers halves cover bitmap RAM and smooths fast flings.
            .crossfade(120)
            .allowRgb565(true)
            .allowHardware(!emulatedGpu)
            .build()

    /**
     * Whether graphics here go through an emulator's GL translator rather than
     * a real GPU driver — see [newImageLoader].
     *
     * On BlueStacks (Android 9) uploading a hardware bitmap aborts the whole
     * process: the renderer turns a cover into a texture, the translator
     * answers GL_INVALID_ENUM, and hwui's own error check kills the app —
     * `glGenTextures error! GL_INVALID_ENUM`, from RenderThread, each time the
     * app came back to the foreground with a 640px cover to decode. Covers in
     * ordinary bitmaps never take that path.
     *
     * Asked of the driver on disk rather than of build properties, because
     * emulators spoof those — BlueStacks reports itself as a Qualcomm Galaxy
     * S22. `libEGL_emulation` is the AOSP emulator's translator, which no
     * phone ships.
     */
    private val emulatedGpu: Boolean by lazy {
        listOf("/vendor/lib64", "/vendor/lib", "/system/lib64", "/system/lib")
            .any { java.io.File("$it/egl/libEGL_emulation.so").exists() }
    }

    private fun initLastfm() {
        val endpoint = AppSettings.lastfmEndpoint.value.ifBlank { LastFM.DEFAULT_API_ENDPOINT }
        val apiKey = AppSettings.lastfmApiKey.value.trim().ifBlank { BuildConfig.LASTFM_API_KEY }
        val secret = AppSettings.lastfmSecret.value.trim().ifBlank { BuildConfig.LASTFM_SECRET }
        val sessionKey = AppSettings.lastfmSessionKey.value.ifBlank { null }
        if (apiKey.isNotBlank() && secret.isNotBlank()) {
            LastFM.configure(
                endpoint = endpoint,
                apiKey = apiKey,
                secret = secret,
                sessionKey = sessionKey,
            )
        }
    }

    private fun initLikeStatePersistence() {
        val likePrefs = getSharedPreferences("nocturne_likes", MODE_PRIVATE)
        val restored = buildMap {
            for ((videoId, raw) in likePrefs.all) {
                val status = runCatching {
                    com.nocturne.music.data.model.LikeStatus.valueOf(raw as? String ?: continue)
                }.getOrNull() ?: continue
                put(videoId, status)
            }
        }
        com.nocturne.music.data.LikeState.attachPersistence(restored) { map ->
            val edit = likePrefs.edit().clear()
            map.forEach { (id, status) -> edit.putString(id, status.name) }
            edit.apply()
        }
    }

    companion object {
        lateinit var authStore: AuthStore
            private set

        /**
         * One-time move from region-less script tags to regional ones.
         *
         * Early builds of the Simplified/Traditional picker stored `zh-Hant` /
         * `zh-Hans`. Android Views resolve those (script qualifiers), but the
         * shared Compose resources only match language + region — so Settings
         * read Traditional while the player read Simplified. Regional tags
         * match on both systems. Bare `zh` is left alone: it historically
         * meant Simplified.
         */
        private fun migrateScriptOnlyAppLocale() {
            val current = AppCompatDelegate.getApplicationLocales().get(0)?.toLanguageTag()
            val replacement = when (current) {
                "zh-Hant" -> "zh-TW"
                "zh-Hans" -> "zh-CN"
                else -> return
            }
            AppCompatDelegate.setApplicationLocales(
                androidx.core.os.LocaleListCompat.forLanguageTags(replacement),
            )
        }
    }
}
