package com.nutritrack.shared.backup

import com.nutritrack.shared.diary.model.Meal
import com.nutritrack.shared.support.Fixtures
import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours

class AutomaticBackupTest {
    private val phone = Phone()
    private val local = MemoryStorage()
    private val system = MemoryStorage()
    private val auto = AutomaticBackup(phone.backup, local, system, phone.clock, { Phone.ZONE })
    private val today = LocalDate(2026, 12, 2)

    private fun log(grams: Double = 150.0) = phone.core.diary.logFood(Fixtures.RICE_COOKED, grams, Meal.LUNCH)

    @Test
    fun nothingIsWrittenBeforeTheFirstEntry() {
        assertEquals(AutomaticBackup.Outcome.NOTHING_TO_BACK_UP, auto.onAppStart())
        assertEquals(AutomaticBackup.Outcome.NOTHING_TO_BACK_UP, auto.onAppStop())
        assertTrue(local.files.isEmpty() && system.files.isEmpty())
    }

    @Test
    fun oneSnapshotADayAtTheFirstStart() {
        log()
        assertEquals(AutomaticBackup.Outcome.CREATED, auto.onAppStart())
        log(20.0)
        phone.clock.advance(3.hours)
        assertEquals(AutomaticBackup.Outcome.ALREADY_TODAY, auto.onAppStart())
        assertEquals(1, auto.snapshots().size)

        phone.clock.advance(1.days)
        assertEquals(AutomaticBackup.Outcome.CREATED, auto.onAppStart())
        assertEquals(2, auto.snapshots().size)
        assertEquals(phone.clock.instant, assertNotNull(auto.latest()).createdAt)
    }

    @Test
    fun aDayWithoutChangesAddsNoSnapshot() {
        log()
        auto.onAppStart()
        phone.clock.advance(1.days)
        assertEquals(AutomaticBackup.Outcome.NO_CHANGES, auto.onAppStart())
        assertEquals(1, auto.snapshots().size)
    }

    @Test
    fun theLastSevenAreKept() {
        repeat(10) {
            log(10.0 + it)
            auto.onAppStart()
            phone.clock.advance(1.days)
        }
        val kept = auto.snapshots()
        assertEquals(7, kept.size)
        assertEquals(7, local.files.size)
        assertEquals(kept.sortedByDescending { it.createdAt }, kept)
    }

    @Test
    fun theSystemCopyFollowsTheLatestChanges() {
        log()
        auto.onAppStart()
        assertEquals(1, system.files.size)
        assertEquals(AutomaticBackup.Outcome.NO_CHANGES, auto.onAppStop())

        log(30.0)
        phone.clock.advance(1.hours)
        assertEquals(AutomaticBackup.Outcome.CREATED, auto.onAppStop())
        assertEquals(1, system.files.size)
        val copy = phone.backup.read(system.files.values.single().decodeToString())
        assertEquals(2, copy.preview.entries)
    }

    @Test
    fun aReinstallBringsTheDataBackFromTheSystemCopy() {
        log()
        auto.onAppStop()

        val reinstalled = Phone()
        val autoThere = AutomaticBackup(reinstalled.backup, MemoryStorage(), system, reinstalled.clock, { Phone.ZONE },
            isFreshDatabase = { !reinstalled.core.appState.get().onboarded })
        assertTrue(autoThere.restoreSystemCopyIfEmpty())
        assertEquals(phone.core.diary.day(today), reinstalled.core.diary.day(today))
        // Data exists now: it is never overwritten by the copy again.
        assertFalse(autoThere.restoreSystemCopyIfEmpty())
    }

    @Test
    fun aFreshInstallWithoutACopyStartsEmpty() {
        assertFalse(auto.restoreSystemCopyIfEmpty())
        assertFalse(auto.hasUserData())
    }

    @Test
    fun aRestoreFirstSavesTheDataItReplaces() {
        log()
        val other = Phone()
        other.core.diary.logFood(Fixtures.SALMON_RAW, 100.0, Meal.DINNER)
        auto.restore(other.backup.read(other.backup.exportJson()))

        assertEquals(listOf(Fixtures.SALMON_RAW), phone.core.diary.day(today).map { it.foodId })
        val saved = auto.read(assertNotNull(auto.latest()))
        assertEquals(listOf(Fixtures.RICE_COOKED), restoreInto(saved).map { it.foodId })
    }

    @Test
    fun aFailedWriteIsReportedAndClearedByTheNextSuccess() {
        log()
        local.failWrites = true
        assertEquals(AutomaticBackup.Outcome.FAILED, auto.onAppStart())
        assertNotNull(auto.lastFailure)
        local.failWrites = false
        assertEquals(AutomaticBackup.Outcome.CREATED, auto.onAppStart())
        assertNull(auto.lastFailure)
    }

    @Test
    fun otherFilesInTheFolderAreLeftAlone() {
        local.files["notes.txt"] = byteArrayOf(1)
        log()
        auto.onAppStart()
        assertEquals(1, auto.snapshots().size)
        assertTrue("notes.txt" in local.files)
    }

    @Test
    fun aDiaryEmptiedOnPurposeIsNotRefilledFromTheCopy() {
        val entry = log().entries.single()
        phone.core.appState.markOnboarded()
        auto.onAppStop()
        phone.core.diary.delete(entry.id)
        phone.clock.advance(1.hours)
        assertEquals(AutomaticBackup.Outcome.CREATED, auto.onAppStop()) // the copy follows the deletion

        val onPhone = AutomaticBackup(phone.backup, local, system, phone.clock, { Phone.ZONE },
            isFreshDatabase = { !phone.core.appState.get().onboarded })
        assertFalse(onPhone.restoreSystemCopyIfEmpty())
        assertTrue(phone.core.diary.day(today).isEmpty())
        val copy = phone.backup.read(system.files.values.single().decodeToString())
        assertEquals(0, copy.preview.entries)
    }

    private fun restoreInto(file: BackupFile) = Phone().also { it.backup.restore(file) }.core.diary.day(today)
}
