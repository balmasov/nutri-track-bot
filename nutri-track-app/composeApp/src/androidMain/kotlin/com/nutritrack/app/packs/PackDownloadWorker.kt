package com.nutritrack.app.packs

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.nutritrack.app.core.AppCore
import com.nutritrack.app.core.PackDownloads
import com.nutritrack.shared.packs.PackKind
import com.nutritrack.shared.packs.PackManager
import com.nutritrack.shared.packs.PackOutcome
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.util.concurrent.TimeUnit

/** The application class implements this, so that a worker started by the system finds the app's one domain. */
interface AppCoreOwner {
    val appCore: AppCore
}

/**
 * [PackDownloads] on WorkManager: an install is a unique piece of work per pack that
 * - runs only with a network, and only with an unmetered one when the pack is set to "Wi-Fi only";
 * - goes on when the user leaves the screen or the app, and is started again by the system after the process died;
 * - is tried again with a growing pause when the server cannot be reached ([PackDownloadWorker]).
 *
 * The work itself is `PackManager.install`, which continues a partly downloaded file, so being stopped by the
 * system (no network any more, the time limit of background work) costs nothing but the wait. There is no
 * foreground service and no notification: progress is shown on the Food databases screen.
 */
class WorkManagerPackDownloads(context: Context, private val packs: PackManager) : PackDownloads {
    private val appContext = context.applicationContext
    private val work: WorkManager by lazy { WorkManager.getInstance(appContext) }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    init {
        // Work that is queued (also from before the app was closed) shows as "Waiting for …" on the screen.
        scope.launch {
            work.getWorkInfosByTagFlow(TAG).collect { infos ->
                for (info in infos) {
                    val kind = kindOf(info.tags) ?: continue
                    if (info.state == WorkInfo.State.ENQUEUED) packs.markWaiting(kind, forWifi = TAG_WIFI in info.tags)
                }
            }
        }
    }

    override fun start(kind: PackKind, wifiOnly: Boolean) {
        val request = OneTimeWorkRequestBuilder<PackDownloadWorker>()
            .setInputData(workDataOf(KEY_PACK to kind.id))
            .setConstraints(
                Constraints.Builder()
                    .setRequiredNetworkType(if (wifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED)
                    .build(),
            )
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, RETRY_AFTER_SECONDS, TimeUnit.SECONDS)
            .addTag(TAG)
            .addTag(TAG_PACK + kind.id)
            .apply { if (wifiOnly) addTag(TAG_WIFI) }
            .build()
        work.enqueueUniqueWork(workName(kind), ExistingWorkPolicy.REPLACE, request)
        packs.markWaiting(kind, forWifi = wifiOnly)
    }

    override fun cancel(kind: PackKind) {
        work.cancelUniqueWork(workName(kind))
        packs.clearActivity(kind)
    }

    override fun cancelAll() {
        work.cancelAllWorkByTag(TAG)
        PackKind.entries.forEach(packs::clearActivity)
    }

    companion object {
        const val KEY_PACK = "pack"
        const val TAG = "nutritrack-pack"
        const val TAG_PACK = "nutritrack-pack:"
        const val TAG_WIFI = "nutritrack-pack-wifi"
        const val RETRY_AFTER_SECONDS = 30L

        fun workName(kind: PackKind) = "nutritrack-pack-${kind.id}"

        fun kindOf(tags: Set<String>): PackKind? =
            tags.firstOrNull { it.startsWith(TAG_PACK) }?.removePrefix(TAG_PACK)?.let(PackKind::of)
    }
}

/**
 * Downloads and installs one pack. The mode is checked by the domain itself: in offline-only mode
 * `PackManager.install` sends nothing and the work ends.
 */
class PackDownloadWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val kind = inputData.getString(WorkManagerPackDownloads.KEY_PACK)?.let(PackKind::of) ?: return Result.failure()
        val app = (applicationContext as? AppCoreOwner)?.appCore ?: return Result.failure()
        return when (app.core.packs.install(kind)) {
            PackOutcome.INSTALLED -> {
                app.changed() // the screens show the new foods
                Result.success()
            }
            // The server could not be reached: what was downloaded is kept, the next try goes on from there.
            PackOutcome.UNREACHABLE -> if (runAttemptCount + 1 < MAX_ATTEMPTS) Result.retry() else Result.failure()
            PackOutcome.OFFLINE_ONLY, PackOutcome.FAILED -> Result.failure()
        }
    }

    private companion object {
        /** After this many tries in a row the pack shows "Couldn't reach the server" with "Try again". */
        const val MAX_ATTEMPTS = 6
    }
}
