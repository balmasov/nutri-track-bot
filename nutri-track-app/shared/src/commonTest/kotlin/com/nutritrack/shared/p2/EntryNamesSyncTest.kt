package com.nutritrack.shared.p2

import app.cash.sqldelight.db.SqlDriver
import com.nutritrack.shared.NutriCore
import com.nutritrack.shared.data.createDatabase
import com.nutritrack.shared.db.NutriDatabase
import com.nutritrack.shared.diary.DiaryService.EntryEdit
import com.nutritrack.shared.diary.DiaryService.EntryEdit.Amount
import com.nutritrack.shared.diary.model.Meal
import com.nutritrack.shared.food.model.Nutrients
import com.nutritrack.shared.food.product.ProductRef
import com.nutritrack.shared.p2.identity.MemorySeedVault
import com.nutritrack.shared.support.FakeRelay
import com.nutritrack.shared.support.Fixtures
import com.nutritrack.shared.support.MutableClock
import com.nutritrack.shared.support.inMemoryDriver
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

/**
 * S5-03 part 1 on several phones of one person (P2-DESIGN.md §7): an entry has one name ([uid]) on all of them, and
 * what the edit sheet changes arrives whole.
 */
class EntryNamesSyncTest {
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

    @Test
    fun anEntryHasOneNameOnAllPhonesAndAnEditArrivesWhole() = runTest {
        val (old, new) = phone() to phone()
        val rice = old.core.diary.logFood(Fixtures.RICE_COOKED, 150.0, Meal.LUNCH).entries.single()
        assertNotNull(old.core.diary.edit(rice.id, EntryEdit(values = Nutrients(210.0, 4.0, 0.5, 46.0))))
        link(old.core, new.core)
        syncAll(old, new)
        val there = new.core.diary.day(today).single()
        assertEquals(rice.uid, there.uid)
        assertTrue(there.edited)
        assertEquals(210.0, there.kcal)

        // Changed on the new phone: another food, another amount, another meal. One entry, the same name, on both.
        clock.advance(5.minutes)
        assertNotNull(new.core.diary.edit(there.id, EntryEdit(food = ProductRef.food(Fixtures.BANANA_SR), amount = Amount(120.0), meal = Meal.SNACK)))
        syncAll(new, old)
        val here = old.core.diary.day(today).single()
        val changed = new.core.diary.day(today).single()
        assertEquals(rice.id, here.id)
        assertEquals(rice.uid, here.uid)
        assertEquals(Fixtures.BANANA_SR, here.foodId)
        assertEquals(changed.copy(id = here.id, batchId = here.batchId), here)
        assertEquals(false, here.edited)

        // "Clear this meal" on one phone clears it on the other, and Undo brings it back there too.
        clock.advance(5.minutes)
        val cleared = old.core.diary.clearMeal(today, Meal.SNACK)
        syncAll(old, new)
        assertEquals(emptyList(), new.core.diary.day(today))
        clock.advance(5.minutes)
        old.core.diary.revert(cleared)
        syncAll(old, new)
        assertEquals(listOf(rice.uid), new.core.diary.day(today).map { it.uid })
    }

    @Test
    fun phonesThatGaveAnEntryTwoNamesAgreeOnOne() = runTest {
        // Two phones in sync are updated to the app with names: each gives its copy of an entry a name of its own.
        val (old, new) = phone() to phone()
        old.core.diary.logFood(Fixtures.RICE_COOKED, 150.0, Meal.LUNCH)
        old.core.diary.logFood(Fixtures.BANANA_SR, 100.0, Meal.SNACK)
        link(old.core, new.core)
        syncAll(old, new)
        old.driver.execute(null, "UPDATE diary_entry SET uid = 'aaaaaaaa-0000-4000-8000-00000000000' || id", 0)
        new.driver.execute(null, "UPDATE diary_entry SET uid = 'bbbbbbbb-0000-4000-8000-00000000000' || id", 0)
        assertNotEquals(old.core.diary.day(today).map { it.uid }, new.core.diary.day(today).map { it.uid })

        syncAll(old, new)
        syncAll(old, new)
        val names = old.core.diary.day(today).map { it.uid }
        assertEquals(names, new.core.diary.day(today).map { it.uid })
        assertEquals(2, names.toSet().size)
        assertEquals(2, new.core.diary.day(today).size, "nothing doubled")
        // And it stays so: nothing more is sent.
        relay.seen.clear()
        syncAll(old, new)
        assertEquals(0, relay.seen.count { it.method == "POST" && it.path.endsWith("/messages") })
    }

    @Test
    fun aRowFromAPhoneWithTheOlderAppKeepsTheNameItHasHere() = runTest {
        Sodium.ready()
        val (old, new) = phone() to phone()
        val rice = old.core.diary.logFood(Fixtures.RICE_COOKED, 150.0, Meal.LUNCH).entries.single()
        val rowsOld = OwnRows(old.db, clock)
        val rowsNew = OwnRows(new.db, clock)
        val first = rowsOld.changes("old-phone", 0, everything = true, historyFrom = null)
        first.parts.forEach { rowsNew.apply("new-phone", it) }
        val there = new.core.diary.day(today).single()
        assertEquals(rice.uid, there.uid)

        // The older app knows no names: its rows come without one.
        clock.advance(5.minutes)
        old.core.diary.changeGrams(rice.id, 200.0)
        val second = rowsOld.changes("old-phone", first.seq, everything = false, historyFrom = null)
        val withoutNames = second.parts.map { part ->
            part.copy(rows = part.rows.map { row ->
                val data = assertNotNull(row.data)
                val entry = data.getValue("row").jsonObject
                assertEquals(rice.uid, entry.getValue("uid").toString().trim('"'))
                row.copy(data = JsonObject(data + ("row" to JsonObject(entry - "uid"))))
            })
        }
        assertEquals(1, withoutNames.sumOf { it.rows.size })
        withoutNames.forEach { rowsNew.apply("new-phone", it) }
        val changed = new.core.diary.day(today).single()
        assertEquals(200.0, changed.grams)
        assertEquals(rice.uid, changed.uid, "the name it has here stays")
    }
}
