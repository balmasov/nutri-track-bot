package com.nutritrack.app.crash

import android.os.Build
import com.nutritrack.app.core.CrashReport
import com.nutritrack.app.core.CrashReportText
import com.nutritrack.app.core.CrashReports
import java.io.File
import kotlin.time.Clock
import kotlin.time.Instant

/**
 * Writes the report of an uncaught exception to `files/crash/last-crash.txt` (only the last one is kept), then
 * lets the crash go on as before. The folder is not in Android's Auto Backup (only `files/autobackup/` is) and
 * nothing is sent anywhere.
 */
class AndroidCrashLog(filesDir: File, private val appVersion: String) : CrashReports {
    private val dir = File(filesDir, DIR)
    private val report = File(dir, REPORT)
    private val seen = File(dir, SEEN)

    /** Call once, in `Application.onCreate`. */
    fun install() {
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            runCatching { record(thread.name, error) }
            previous?.uncaughtException(thread, error)
        }
    }

    internal fun record(thread: String, error: Throwable) {
        val system = "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT}), ${Build.MANUFACTURER} ${Build.MODEL}"
        dir.mkdirs()
        report.writeText(CrashReportText.of(error, thread, Clock.System.now(), appVersion, system))
        seen.delete()
    }

    override fun latest(): CrashReport? =
        report.takeIf { it.isFile }?.let { CrashReport(it.readText(), Instant.fromEpochMilliseconds(it.lastModified())) }

    override fun unseen(): Boolean = report.isFile && !seen.exists()

    override fun markSeen() {
        if (report.isFile) seen.writeText("")
    }

    override fun delete() {
        report.delete()
        seen.delete()
    }

    private companion object {
        const val DIR = "crash"
        const val REPORT = "last-crash.txt"
        const val SEEN = "seen"
    }
}
