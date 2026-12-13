package com.nutritrack.app.core

import com.nutritrack.shared.packs.PackKind
import com.nutritrack.shared.packs.PackManager
import com.nutritrack.shared.packs.PackOutcome
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * Runs the installs of offline packs (`PackManager.install`: download, check, import) off the screen that asked
 * for them. What a pack is doing is read from `PackManager.state`, whoever runs it.
 *
 * Android has its own implementation on WorkManager, so a download survives leaving the app and waits for Wi-Fi
 * when the pack is set to "Wi-Fi only". [InAppPackDownloads] is the plain one for the other platforms.
 */
interface PackDownloads {
    /** Queues the download and install (or update) of [kind]; it replaces a queued or running one of that pack. */
    fun start(kind: PackKind, wifiOnly: Boolean)

    /** Stops the queued or running install of [kind]. What was downloaded is kept for the next time. */
    fun cancel(kind: PackKind)

    /** Stops every install: the app goes to offline-only mode. */
    fun cancelAll()
}

/**
 * Installs in the app's own scope: the download goes on while the process lives, whatever screen is shown, and
 * starts at once (there is no waiting for Wi-Fi here: [PackDownloads.start]'s `wifiOnly` is not enforced).
 *
 * @param onInstalled called after a pack was installed (its foods are new data for the screens)
 */
class InAppPackDownloads(
    private val packs: PackManager,
    private val scope: CoroutineScope,
    private val onInstalled: () -> Unit,
) : PackDownloads {
    private val jobs = mutableMapOf<PackKind, Job>()

    override fun start(kind: PackKind, wifiOnly: Boolean) {
        jobs.remove(kind)?.cancel()
        jobs[kind] = scope.launch {
            if (packs.install(kind) == PackOutcome.INSTALLED) onInstalled()
        }
    }

    override fun cancel(kind: PackKind) {
        jobs.remove(kind)?.cancel()
        packs.clearActivity(kind)
    }

    override fun cancelAll() = PackKind.entries.forEach(::cancel)
}
