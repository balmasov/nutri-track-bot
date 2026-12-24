package com.nutritrack.app.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Instant

class CrashReportTextTest {
    private val at = Instant.parse("2026-12-13T21:50:00Z")

    @Test
    fun theReportSaysWhatHappenedWhereAndOnWhichVersion() {
        val text = CrashReportText.of(IllegalStateException("broken"), "main", at, "0.1", "Android 15 (API 35)")
        val lines = text.lines()
        assertEquals("NutriTrack crash report", lines[0])
        assertEquals("App version: 0.1", lines[1])
        assertEquals("System: Android 15 (API 35)", lines[2])
        assertEquals("Time (UTC): 2026-12-13T21:50:00Z", lines[3])
        assertEquals("Thread: main", lines[4])
        assertTrue(lines[6].contains("IllegalStateException: broken"), lines[6])
    }

    @Test
    fun aHugeTraceIsCut() {
        val text = CrashReportText.of(IllegalStateException("x".repeat(100_000)), "main", at, "0.1", "test")
        assertEquals(CrashReportText.MAX_CHARS + "\n[cut]".length, text.length)
        assertTrue(text.endsWith("[cut]"))
    }

    @Test
    fun theNotesTheAppMadeComeAfterTheTraceTheNewestOnly() {
        val error = IllegalStateException("broken")
        val plain = CrashReportText.of(error, "main", at, "0.1", "test")
        assertEquals(plain, CrashReportText.of(error, "main", at, "0.1", "test", notes = " \n"))

        val few = CrashReportText.of(error, "main", at, "0.1", "test", notes = "first note\nsecond note\n")
        assertEquals(plain.trimEnd() + "\n\n" + CrashReportText.NOTES_TITLE + "\nfirst note\nsecond note", few)

        // Many notes: the newest ones are kept, whole lines only, and a huge trace does not push them out.
        val many = (1..2000).joinToString("\n") { "note number $it" }
        val text = CrashReportText.of(IllegalStateException("x".repeat(100_000)), "main", at, "0.1", "test", notes = many)
        val kept = text.substringAfter(CrashReportText.NOTES_TITLE + "\n").lines()
        assertEquals("note number 2000", kept.last())
        assertTrue(kept.all { Regex("note number \\d+").matches(it) }, kept.first())
        assertTrue(kept.size in 300..2000, kept.size.toString())
        assertTrue(kept.joinToString("\n").length <= CrashReportText.MAX_NOTES_CHARS)
        assertTrue("[cut]\n\n" + CrashReportText.NOTES_TITLE in text)
    }
}
