package com.nutritrack.app.core

import kotlin.time.Instant

/** The last crash, as the text the user can read, copy, save or share. */
data class CrashReport(val text: String, val at: Instant)

/**
 * The report of the app's last crash, kept on this phone only (UX foundation 5.3): there is no crash SDK and the
 * app sends nothing. After a crash the next start offers it once ([unseen], then [markSeen]); About keeps it until
 * the user deletes it. Android: `crash/AndroidCrashLog`.
 */
interface CrashReports {
    fun latest(): CrashReport?

    /** A report the user has not been offered yet. */
    fun unseen(): Boolean

    fun markSeen()

    fun delete()

    companion object {
        /** A platform that does not record crashes yet (iOS). */
        val None = object : CrashReports {
            override fun latest(): CrashReport? = null
            override fun unseen() = false
            override fun markSeen() = Unit
            override fun delete() = Unit
        }
    }
}

/** The text of a report: what happened and where, on which version and system. No diary data is added. */
object CrashReportText {
    /** Longer stack traces are cut here; the start, where the error is, matters most. */
    const val MAX_CHARS = 64 * 1024

    /** The newest notes that go into a report ([com.nutritrack.shared.data.Diagnostics]). */
    const val MAX_NOTES_CHARS = 8 * 1024

    const val NOTES_TITLE = "Notes the app made earlier (kept on this phone only):"

    /**
     * @param notes what the app noted before the crash about things it handled by itself, oldest first; they go
     *   after the stack trace, the newest [MAX_NOTES_CHARS] of them
     */
    fun of(error: Throwable, thread: String, at: Instant, appVersion: String, system: String, notes: String = ""): String {
        val text = buildString {
            appendLine("NutriTrack crash report")
            appendLine("App version: $appVersion")
            appendLine("System: $system")
            appendLine("Time (UTC): $at")
            appendLine("Thread: $thread")
            appendLine()
            append(error.stackTraceToString())
        }
        val report = if (text.length <= MAX_CHARS) text else text.take(MAX_CHARS) + "\n[cut]"
        if (notes.isBlank()) return report
        val all = notes.trim()
        // The newest ones, from the start of a line.
        val newest = if (all.length <= MAX_NOTES_CHARS) all else all.takeLast(MAX_NOTES_CHARS).substringAfter('\n')
        return report.trimEnd() + "\n\n" + NOTES_TITLE + "\n" + newest
    }
}
