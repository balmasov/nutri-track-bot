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
}
