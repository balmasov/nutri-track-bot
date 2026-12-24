package com.nutritrack.app.crash

import android.os.Build
import com.nutritrack.app.core.CrashReport
import com.nutritrack.app.core.CrashReportText
import com.nutritrack.app.core.CrashReports
import com.nutritrack.shared.data.Diagnostics
import java.io.File
import kotlin.time.Clock
import kotlin.time.Instant

/**
 * Writes the report of an uncaught exception to `files/crash/last-crash.txt` (only the last one is kept), then
 * lets the crash go on as before. The folder is not in Android's Auto Backup (only `files/autobackup/` is) and
 * nothing is sent anywhere.
 *
 * It is also the app's [Diagnostics]: a note is a line in `files/crash/notes.txt`, in the same folder. Notes are not
 * shown anywhere by themselves and never make the app offer a report; the newest of them go into the next crash
 * report, where the user sees them with it.
 */
class AndroidCrashLog(filesDir: File, private val appVersion: String) : CrashReports, Diagnostics {
    private val dir = File(filesDir, DIR)
    private val report = File(dir, REPORT)
    private val seen = File(dir, SEEN)
    private val notes = File(dir, NOTES)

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
        report.writeText(CrashReportText.of(error, thread, Clock.System.now(), appVersion, system, notes()))
        seen.delete()
    }

    /** Lines that could not be written yet (a full phone is the very thing some notes are about). */
    private val waiting = ArrayDeque<String>()

    /**
     * One line with the time and the app version. It never breaks the caller: a line that cannot be written now
     * waits in memory (the newest [MAX_WAITING]) and is written with the next note or crash report.
     */
    @Synchronized
    override fun note(text: String) {
        waiting.addLast("${Clock.System.now()} $appVersion: ${text.replace('\n', ' ')}\n")
        while (waiting.size > MAX_WAITING) waiting.removeFirst()
        runCatching {
            dir.mkdirs()
            val lines = waiting.joinToString("")
            if (notes.isFile && notes.length() > MAX_NOTES_BYTES) {
                // The older half goes, cut at a line.
                notes.writeText(notes.readText().takeLast(MAX_NOTES_BYTES / 2).substringAfter('\n') + lines)
            } else {
                notes.appendText(lines)
            }
            waiting.clear()
        }
    }

    /** The notes, oldest first; empty when there are none. */
    @Synchronized
    fun notes(): String = runCatching { if (notes.isFile) notes.readText() else "" }.getOrDefault("") + waiting.joinToString("")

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
        const val NOTES = "notes.txt"
        const val MAX_NOTES_BYTES = 64 * 1024
        const val MAX_WAITING = 50
    }
}
