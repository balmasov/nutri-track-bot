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

    fun of(error: Throwable, thread: String, at: Instant, appVersion: String, system: String): String {
        val text = buildString {
            appendLine("NutriTrack crash report")
            appendLine("App version: $appVersion")
            appendLine("System: $system")
            appendLine("Time (UTC): $at")
            appendLine("Thread: $thread")
            appendLine()
            append(error.stackTraceToString())
        }
        return if (text.length <= MAX_CHARS) text else text.take(MAX_CHARS) + "\n[cut]"
    }
}
