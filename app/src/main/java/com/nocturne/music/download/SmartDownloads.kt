package com.nocturne.music.download

import android.app.Application
import android.content.Context
import androidx.core.content.edit
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.nocturne.music.R
import com.nocturne.music.data.DebugLog as Log
import com.nocturne.music.data.settings.AppSettings
import com.nocturne.music.data.stats.ListeningStats
import com.nocturne.music.data.stats.ReplayPeriod
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.TimeUnit

/** Planned diff for one smart-download sync pass. */
internal data class SmartDownloadPlan(
    val toDownload: List<String>,
    val toPrune: List<String>,
    val retainedManaged: Set<String>,
)

/**
 * Pure diff between the listener's top-N tracks, what is currently saved on disk,
 * and which track IDs were auto-downloaded by [SmartDownloads].
 *
 * Manual downloads are never added to [retainedManaged] and never placed in [toPrune].
 */
internal fun planSmartDownloadSync(
    rankedIds: List<String>,
    limit: Int,
    savedIds: Set<String>,
    autoManagedIds: Set<String>,
): SmartDownloadPlan {
    val targetIds = rankedIds.asSequence()
        .filter { it.isNotBlank() && !it.startsWith("local:") }
        .distinct()
        .take(limit.coerceAtLeast(0))
        .toList()
    val targetSet = targetIds.toSet()

    val toDownload = targetIds.filter { it !in savedIds }
    val toPrune = autoManagedIds.filter { it !in targetSet && it in savedIds }
    val retainedManaged = autoManagedIds.filterTo(LinkedHashSet()) { it in targetSet && it in savedIds }

    return SmartDownloadPlan(
        toDownload = toDownload,
        toPrune = toPrune,
        retainedManaged = retainedManaged,
    )
}

/**
 * Keeps the listener's most-played tracks available offline while [AppSettings.autoDownloadTopSongs]
 * is enabled, pruning older auto-downloaded tracks when they drop out of the top N.
 */
object SmartDownloads {

    private const val TAG = "BitChord"
    private const val PERIODIC_WORK = "smart_downloads_periodic"
    private const val ONE_OFF_WORK = "smart_downloads_now"
    private const val PREFS = "bitchord_smart_downloads"
    private const val KEY_MANAGED_IDS = "managed_ids"
    private const val KEY_LAST_SYNC = "last_sync_ms"

    private const val PERIOD_HOURS = 12L
    private const val FLEX_HOURS = 4L
    private const val PLAY_SYNC_COOLDOWN_MS = 10L * 60 * 1000
    private const val FOREGROUND_SYNC_COOLDOWN_MS = 30L * 60 * 1000

    private val running = Mutex()
    @Volatile
    private var appContext: Context? = null

    fun init(app: Application) {
        appContext = app.applicationContext
        CoroutineScope(SupervisorJob() + Dispatchers.Default).launch {
            var wasOn: Boolean? = null
            var lastLimit: Int? = null
            combine(
                AppSettings.autoDownloadTopSongs,
                AppSettings.autoDownloadTopCount,
                AppSettings.autoDownloadWifiOnly,
            ) { on, limit, wifiOnly -> Triple(on, limit, wifiOnly) }
                .distinctUntilChanged()
                .collect { (on, limit, wifiOnly) ->
                    val firstLook = wasOn == null
                    if (on) {
                        schedule(app, wifiOnly, replace = !firstLook)
                        if (wasOn == false || (lastLimit != null && lastLimit != limit)) {
                            syncNow(app, replace = true)
                        }
                    } else if (!firstLook) {
                        cancel(app)
                    }
                    wasOn = on
                    lastLimit = limit
                }
        }
        ProcessLifecycleOwner.get().lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onStart(owner: LifecycleOwner) {
                if (AppSettings.autoDownloadTopSongs.value && syncDue(app, FOREGROUND_SYNC_COOLDOWN_MS)) {
                    syncNow(app)
                }
            }
        })
    }

    /** Called when a full track play is recorded; schedules a throttled background sync. */
    fun onTrackPlayed() {
        val ctx = appContext ?: return
        if (!AppSettings.autoDownloadTopSongs.value) return
        if (!syncDue(ctx, PLAY_SYNC_COOLDOWN_MS)) return
        syncNow(ctx)
    }

    fun syncNow(context: Context, replace: Boolean = false) {
        val request = OneTimeWorkRequestBuilder<SmartDownloadsWorker>()
            .setConstraints(constraints(AppSettings.autoDownloadWifiOnly.value))
            .build()
        val policy = if (replace) ExistingWorkPolicy.REPLACE else ExistingWorkPolicy.KEEP
        WorkManager.getInstance(context).enqueueUniqueWork(ONE_OFF_WORK, policy, request)
    }

    internal fun cancel(context: Context) {
        val work = WorkManager.getInstance(context)
        work.cancelUniqueWork(PERIODIC_WORK)
        work.cancelUniqueWork(ONE_OFF_WORK)
    }

    private fun schedule(context: Context, wifiOnly: Boolean, replace: Boolean) {
        val request = PeriodicWorkRequestBuilder<SmartDownloadsWorker>(
            PERIOD_HOURS,
            TimeUnit.HOURS,
            FLEX_HOURS,
            TimeUnit.HOURS,
        ).setConstraints(constraints(wifiOnly)).build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            PERIODIC_WORK,
            if (replace) ExistingPeriodicWorkPolicy.UPDATE else ExistingPeriodicWorkPolicy.KEEP,
            request,
        )
    }

    private fun constraints(wifiOnly: Boolean): Constraints = Constraints.Builder()
        .setRequiredNetworkType(if (wifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED)
        .setRequiresBatteryNotLow(true)
        .setRequiresStorageNotLow(true)
        .build()

    private fun syncDue(context: Context, cooldownMs: Long): Boolean =
        System.currentTimeMillis() - prefs(context).getLong(KEY_LAST_SYNC, 0L) >= cooldownMs

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun readManagedIds(context: Context): Set<String> =
        prefs(context).getStringSet(KEY_MANAGED_IDS, emptySet()).orEmpty().toSet()

    private fun writeManagedIds(context: Context, ids: Set<String>) {
        prefs(context).edit {
            putStringSet(KEY_MANAGED_IDS, ids.toSet())
            putLong(KEY_LAST_SYNC, System.currentTimeMillis())
        }
    }

    internal suspend fun sync(context: Context) = running.withLock {
        if (!AppSettings.autoDownloadTopSongs.value) return@withLock
        val limit = AppSettings.autoDownloadTopCount.value
        val ranked = ListeningStats.summary(ReplayPeriod.ALL_TIME).songs
            .filter { it.song.videoId.isNotBlank() && it.song.localUri == null }
        val songById = ranked.associate { it.song.videoId to it.song }
        val savedIds = Downloads.saved.value.keys
        val managedIds = readManagedIds(context)

        val plan = planSmartDownloadSync(
            rankedIds = ranked.map { it.song.videoId },
            limit = limit,
            savedIds = savedIds,
            autoManagedIds = managedIds,
        )

        // Prune dropped auto-downloaded tracks first to free space before fetching new ones.
        for (id in plan.toPrune) {
            runCatching { Downloads.delete(context, id) }
                .onFailure { Log.w(TAG, "SmartDownloads failed to prune $id", it) }
        }

        val nextManaged = plan.retainedManaged.toMutableSet()
        if (plan.toDownload.isNotEmpty() && AppSettings.autoDownloadsAllowedNow) {
            val songsToFetch = plan.toDownload.mapNotNull { songById[it] }
            if (songsToFetch.isNotEmpty()) {
                val label = context.getString(R.string.auto_download_top_songs)
                val handled = Downloads.downloadNow(
                    context = context,
                    songs = songsToFetch,
                    from = label,
                    allowDownload = { AppSettings.autoDownloadsAllowedNow },
                )
                val nowSaved = Downloads.saved.value.keys
                handled.filterTo(nextManaged) { it in nowSaved }
            }
        }

        writeManagedIds(context, nextManaged)
    }
}

/** WorkManager runner for [SmartDownloads]. */
class SmartDownloadsWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        if (!AppSettings.autoDownloadTopSongs.value) {
            SmartDownloads.cancel(applicationContext)
            return Result.success()
        }
        SmartDownloads.sync(applicationContext)
        return Result.success()
    }
}
