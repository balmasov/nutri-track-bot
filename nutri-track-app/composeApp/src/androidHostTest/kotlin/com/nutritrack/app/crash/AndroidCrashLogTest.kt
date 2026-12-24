package com.nutritrack.app.crash

import com.nutritrack.app.core.CrashReportText
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The diagnostics notes of [AndroidCrashLog]: lines in a file of the app, shown only inside the next crash report. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AndroidCrashLogTest {
    @get:Rule
    val files = TemporaryFolder()

    private fun log() = AndroidCrashLog(files.root, "0.9-test")
    private val notesFile get() = File(files.root, "crash/notes.txt")

    @Test
    fun aNoteIsALineWithTheTimeAndTheAppVersion() {
        val log = log()
        assertEquals("", log.notes())

        log.note("Pack generic 2026-12-24.1: 12 food(s) on this phone moved to the pack's ids.")
        log.note("two\nlines")

        val lines = log.notes().trim().lines()
        assertEquals(2, lines.size)
        assertTrue(Regex("""\d{4}-\d\d-\d\dT\S+Z 0\.9-test: Pack generic 2026-12-24\.1: 12 food\(s\) on this phone moved to the pack's ids\.""").matches(lines[0]), lines[0])
        assertTrue(lines[1].endsWith(" 0.9-test: two lines"), lines[1])
        assertEquals(log.notes(), log().notes()) // they are on the disk: the next start of the app has them
    }

    @Test
    fun notesNeverMakeTheAppOfferAReport() {
        val log = log()
        log.note("something the app handled by itself")

        assertNull(log.latest())
        assertFalse(log.unseen())
    }

    @Test
    fun theNextCrashReportCarriesTheNotes() {
        val log = log()
        log.note("first")
        log.note("second")

        log.record("main", IllegalStateException("broken"))

        val report = assertNotNull(log.latest()).text
        assertTrue("IllegalStateException: broken" in report)
        val notes = report.substringAfter(CrashReportText.NOTES_TITLE + "\n").lines()
        assertEquals(2, notes.size)
        assertTrue(notes[0].endsWith(": first") && notes[1].endsWith(": second"), notes.toString())
        assertTrue(log.unseen())
        // Deleting the report leaves the notes: they are about the app's data, not about that crash.
        log.delete()
        assertTrue(log.notes().isNotEmpty())
    }

    @Test
    fun theNotesFileStaysSmall() {
        val log = log()
        repeat(3000) { log.note("note number $it " + "x".repeat(40)) }

        assertTrue(notesFile.length() <= 70 * 1024, notesFile.length().toString())
        val lines = log.notes().trim().lines()
        assertTrue(lines.last().contains("note number 2999 "))
        assertTrue(lines.all { Regex("""\d{4}-\d\d-\d\dT\S+Z 0\.9-test: note number \d+ x+""").matches(it) }, lines.first()) // cut at a line
        assertTrue(lines.size in 300..1500, lines.size.toString())
    }

    @Test
    fun aNoteThatCannotBeWrittenIsLostQuietly() {
        File(files.root, "crash").writeText("a file where the folder should be")
        val log = log()

        log.note("lost")

        assertEquals("", log.notes())
    }
}
