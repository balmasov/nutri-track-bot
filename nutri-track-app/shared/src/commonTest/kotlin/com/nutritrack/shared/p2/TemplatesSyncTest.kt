package com.nutritrack.shared.p2

import app.cash.sqldelight.db.SqlDriver
import com.nutritrack.shared.NutriCore
import com.nutritrack.shared.data.createDatabase
import com.nutritrack.shared.db.NutriDatabase
import com.nutritrack.shared.diary.DiaryService.EntryEdit
import com.nutritrack.shared.diary.DiaryService.EntryEdit.Amount
import com.nutritrack.shared.diary.model.DiaryEntry
import com.nutritrack.shared.diary.model.Meal
import com.nutritrack.shared.food.model.Nutrients
import com.nutritrack.shared.p2.identity.MemorySeedVault
import com.nutritrack.shared.support.FakeRelay
import com.nutritrack.shared.support.Fixtures
import com.nutritrack.shared.support.MutableClock
import com.nutritrack.shared.support.inMemoryDriver
import com.nutritrack.shared.templates.DayTemplate
import com.nutritrack.shared.templates.TemplateSchedule.Dates
import com.nutritrack.shared.templates.TemplateSchedule.Weeks
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.DayOfWeek.MONDAY
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

/**
 * S5-03 part 2 on several phones of one person (P2-DESIGN.md §7): templates, their history and what they wrote are
 * the same on all of them.
 */
class TemplatesSyncTest {
    private val relay = FakeRelay()
    private val clock = MutableClock(Instant.parse("2026-12-16T17:00:00Z"))
    private val today = LocalDate(2026, 12, 16)

    private class Phone(val driver: SqlDriver, val db: NutriDatabase, val core: NutriCore)

    private fun phone(): Phone {
        val driver = inMemoryDriver()
        val db = createDatabase(driver)
        val core = NutriCore(db, relay.access(), clock, { TimeZone.of("America/New_York") }, seedVault = MemorySeedVault())
        Fixtures.seed(core)
        return Phone(driver, db, core)
    }

    private suspend fun link(old: NutriCore, new: NutriCore) {
        val code = assertIs<P2Devices.Code.Ready>(new.p2.devices.showCode()).text
        val scanned = assertIs<P2Devices.Scanned.Ok>(old.p2.devices.scanned(code))
        assertEquals(P2Devices.Linked.Done, old.p2.devices.link(scanned.code, "Tablet", "Phone", null))
        new.p2.sync.poll()
        old.p2.sync.poll()
    }

    private suspend fun syncAll(vararg phones: Phone) = repeat(2) {
        clock.advance(1.minutes)
        phones.forEach { it.core.p2.sync.poll() }
    }

    /** A template without what is this phone's own: the ids of its rows. */
    private fun DayTemplate.content() = copy(id = 0, items = items.map { it.copy(id = 0) })

    private fun eaten(entries: List<DiaryEntry>) = entries.map { it.copy(id = 0, batchId = 0) }

    @Test
    fun aTemplateIsOnAllPhonesWithItsHistoryAndWhatItWrote() = runTest {
        val (old, new) = phone() to phone()
        old.core.diary.logFood(Fixtures.BANANA_SR, 120.0, Meal.BREAKFAST)
        val rice = old.core.diary.logFood(Fixtures.RICE_COOKED, 150.0, Meal.LUNCH).entries.single()
        assertNotNull(old.core.diary.edit(rice.id, EntryEdit(values = Nutrients(210.0, 4.0, 0.5, 46.0))))
        val saved = assertNotNull(old.core.templates.saveDay(today, "Training day", "High carbs"))
        val applied = assertNotNull(old.core.templates.apply(saved.id, Weeks(setOf(MONDAY), today, 2), replace = false))
        link(old.core, new.core)
        syncAll(old, new)

        val there = new.core.templates.list().single()
        assertEquals(saved.uid, there.uid)
        assertEquals(saved.content(), there.content())
        assertTrue(there.items.last().edited)
        val line = new.core.templates.history(there.id).single()
        assertEquals(applied.application.copy(id = line.id, templateId = there.id), line)
        val monday = LocalDate(2026, 12, 21)
        assertEquals(eaten(old.core.diary.day(monday)), eaten(new.core.diary.day(monday)))
        assertTrue(new.core.diary.day(monday).all { it.batchUid == applied.application.batchUid })

        // Changed on the new phone: a name, an item's amount, an item taken out.
        clock.advance(5.minutes)
        assertTrue(new.core.templates.update(there.id, "Rest day", null))
        assertNotNull(new.core.templates.editItem(there.items[0].id, EntryEdit(amount = Amount(60.0))))
        new.core.templates.deleteItems(listOf(there.items[1].id))
        syncAll(new, old)
        val here = assertNotNull(old.core.templates.get(saved.id))
        assertEquals("Rest day", here.name)
        assertNull(here.description)
        assertEquals(assertNotNull(new.core.templates.get(there.id)).content(), here.content())
        assertEquals(listOf(60.0), here.items.map { it.grams })
        assertEquals(1, old.core.templates.list().size, "the same template, not a second one")
        assertEquals(1, old.core.templates.history(saved.id).size)

        // "Remove these entries" on the phone that did not apply it: both diaries lose them, both histories say so.
        clock.advance(5.minutes)
        assertEquals(4, new.core.templates.removeApplied(line.id).size)
        syncAll(new, old)
        assertEquals(emptyList(), old.core.diary.day(monday))
        assertEquals(emptyList(), old.core.diary.day(LocalDate(2026, 12, 28)))
        assertNotNull(old.core.templates.history(saved.id).single().removedAt)
        assertEquals(0, old.core.templates.history(saved.id).single().liveEntries)

        // Applied on the new phone: the old one gets the entries and the line.
        clock.advance(5.minutes)
        val again = assertNotNull(new.core.templates.apply(there.id, Dates(LocalDate(2026, 12, 20)), replace = false))
        syncAll(new, old)
        assertEquals(listOf(again.application.batchUid), old.core.diary.day(LocalDate(2026, 12, 20)).map { it.batchUid })
        assertEquals(2, old.core.templates.history(saved.id).size)

        // Deleted on one, gone on the other; what it wrote stays on both.
        clock.advance(5.minutes)
        assertNotNull(old.core.templates.delete(saved.id))
        syncAll(old, new)
        assertEquals(emptyList(), new.core.templates.list())
        assertEquals(1, new.core.diary.day(LocalDate(2026, 12, 20)).size)
        assertEquals(1, old.core.diary.day(LocalDate(2026, 12, 20)).size)

        // And it stays so: nothing more is sent.
        syncAll(old, new)
        relay.seen.clear()
        syncAll(old, new)
        assertEquals(0, relay.seen.count { it.method == "POST" && it.path.endsWith("/messages") })
    }

    @Test
    fun aTemplateMadeOnEachPhoneStaysTwoTemplates() = runTest {
        val (old, new) = phone() to phone()
        link(old.core, new.core)
        syncAll(old, new)
        old.core.diary.logFood(Fixtures.BANANA_SR, 120.0, Meal.BREAKFAST)
        syncAll(old, new)
        assertNotNull(old.core.templates.saveDay(today, "Day", null))
        assertNotNull(new.core.templates.saveDay(today, "Day", null))
        syncAll(old, new)
        syncAll(old, new)
        assertEquals(2, old.core.templates.list().size)
        assertEquals(old.core.templates.list().map { it.uid }, new.core.templates.list().map { it.uid }.sorted().let { uids ->
            old.core.templates.list().map { it.uid }.also { assertEquals(it.sorted(), uids) }
        })
    }

    @Test
    fun anEntryChangedOnAPhoneWithTheOlderAppKeepsItsBatchName() = runTest {
        Sodium.ready()
        val (old, new) = phone() to phone()
        old.core.diary.logFood(Fixtures.BANANA_SR, 120.0, Meal.BREAKFAST)
        val saved = assertNotNull(old.core.templates.saveDay(today, "Day", null))
        val applied = assertNotNull(old.core.templates.apply(saved.id, Dates(LocalDate(2026, 12, 20)), replace = false))
        val rowsOld = OwnRows(old.db, clock)
        val rowsNew = OwnRows(new.db, clock)
        rowsOld.changes("old-phone", 0, everything = true, historyFrom = null).parts.forEach { rowsNew.apply("new-phone", it) }
        val there = new.core.diary.day(LocalDate(2026, 12, 20)).single()
        assertEquals(applied.application.batchUid, there.batchUid)

        // The older app changes the entry and sends the row back without the field it does not know.
        clock.advance(5.minutes)
        assertNotNull(new.core.diary.edit(there.id, EntryEdit(amount = Amount(200.0))))
        val back = rowsNew.changes("new-phone", 0, everything = false, historyFrom = null)
        val stripped = back.parts.map { part ->
            part.copy(rows = part.rows.map { row ->
                val data = row.data ?: return@map row
                val inner = data["row"] as? kotlinx.serialization.json.JsonObject ?: return@map row
                row.copy(data = kotlinx.serialization.json.JsonObject(data + ("row" to kotlinx.serialization.json.JsonObject(inner - "batch_uid"))))
            })
        }
        stripped.forEach { rowsOld.apply("old-phone", it) }
        val here = old.core.diary.day(LocalDate(2026, 12, 20)).single()
        assertEquals(200.0, here.grams)
        assertEquals(applied.application.batchUid, here.batchUid, "still one of the entries the template wrote")
        assertEquals(1, old.core.templates.removeApplied(applied.application.id).size)
    }
}
