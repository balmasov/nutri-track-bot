package com.nutritrack.app.p2

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.nutritrack.app.core.P2Polling
import com.nutritrack.app.packs.AppCoreOwner
import java.util.concurrent.TimeUnit

/**
 * The relay poll in the background (P2-DESIGN.md §5): every 15 minutes (WorkManager's minimum), only with a
 * network, and only while coach mode is on, a coach is connected or phones are linked. No push service: the phone
 * asks.
 */
class WorkManagerP2Polling(context: Context) : P2Polling {
    private val work by lazy { WorkManager.getInstance(context.applicationContext) }
    private var scheduled: Boolean? = null

    override fun sync(wanted: Boolean) {
        if (scheduled == wanted) return
        scheduled = wanted
        if (wanted) {
            val request = PeriodicWorkRequestBuilder<P2PollWorker>(15, TimeUnit.MINUTES)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()
            work.enqueueUniquePeriodicWork(NAME, ExistingPeriodicWorkPolicy.KEEP, request)
        } else {
            work.cancelUniqueWork(NAME)
        }
    }

    private companion object {
        const val NAME = "p2-poll"
    }
}

class P2PollWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val app = applicationContext as? AppCoreOwner ?: return Result.success()
        val core = app.appCore.core
        if (!core.p2.sync.wantsPolling()) return Result.success()
        val report = core.p2.sync.poll()
        if (report.received > 0 || report.sent > 0) app.appCore.changed()
        return Result.success()
    }
}
