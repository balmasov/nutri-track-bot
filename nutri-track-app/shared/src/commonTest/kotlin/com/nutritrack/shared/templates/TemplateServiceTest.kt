package com.nutritrack.shared.templates

import com.nutritrack.shared.diary.DiaryService.EntryEdit
import com.nutritrack.shared.diary.DiaryService.EntryEdit.Amount
import com.nutritrack.shared.diary.input.ParsedInput
import com.nutritrack.shared.diary.model.DiaryEntry
import com.nutritrack.shared.diary.model.Meal
import com.nutritrack.shared.diary.model.NewEntry
import com.nutritrack.shared.diary.model.Totals
import com.nutritrack.shared.food.model.Nutrients
import com.nutritrack.shared.food.model.PrepState
import com.nutritrack.shared.food.product.ProductRef
import com.nutritrack.shared.food.rawcooked.WeighedAs
import com.nutritrack.shared.support.Fixtures
import com.nutritrack.shared.support.MutableClock
import com.nutritrack.shared.support.assertClose
import com.nutritrack.shared.support.testCore
import com.nutritrack.shared.templates.TemplateSchedule.Dates
import com.nutritrack.shared.templates.TemplateSchedule.Weekdays
import com.nutritrack.shared.templates.TemplateSchedule.Weeks
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.DayOfWeek.MONDAY
import kotlinx.datetime.DayOfWeek.SUNDAY
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

/** S5-03 part 2: a day saved as a template, edited like a day, and written into the diary on one date or many. */
class TemplateServiceTest {
    // 12:00 in New York on Wed, Dec 2 2026
    private val clock = MutableClock(Instant.parse("2026-12-02T17:00:00Z"))
    private val core = testCore(clock).also(Fixtures::seed)
    private val diary = core.diary
    private val templates = core.templates
    private val today = LocalDate(2026, 12, 2)
    private val everyDay = DayOfWeek.entries.toSet()
    private val uuid = Regex("[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}")

    /** What was eaten, without what belongs to one entry (its name, who made it, the saved meal it came from). */
    private fun DiaryEntry.eaten(): NewEntry = asNew().copy(uid = null, author = null, savedMealId = null)

    private fun eaten(entries: List<DiaryEntry>) = entries.map { it.eaten() }

    /** A day as people have them: a food, a weighed one, a quick add, and an entry with values typed by hand. */
    private fun aDay(date: LocalDate = today): List<DiaryEntry> {
        diary.logFood(Fixtures.BANANA_SR, 120.0, Meal.BREAKFAST, date)
        diary.logWeighed(assertNotNull(diary.weighed(Fixtures.RICE_RAW, 100.0, WeighedAs.RAW)), Meal.LUNCH, date)
        val chicken = diary.logFood(Fixtures.CHICKEN_ROASTED, 150.0, Meal.LUNCH, date).entries.single()
        assertNotNull(diary.edit(chicken.id, EntryEdit(values = Nutrients(260.0, 45.0, 6.0, 1.0))))
        diary.logQuickAdd(ParsedInput.QuickAdd(350.0, 20.0, null, null), Meal.SNACK, date)
        return diary.day(date)
    }

    private fun template(name: String = "Training day", description: String? = "High carbs"): DayTemplate {
        aDay()
        return assertNotNull(templates.saveDay(today, name, description))
    }

    // --- saving -------------------------------------------------------------------------------------------------

    @Test
    fun savingADayKeepsItsEntriesMealByMealWithTheirStateAndHandEdits() {
        val day = aDay()
        val saved = assertNotNull(templates.saveDay(today, "  Training day ", "  High carbs\n"))
        assertEquals("Training day", saved.name)
        assertEquals("High carbs", saved.description)
        assertTrue(uuid.matches(saved.uid))
        assertEquals(clock.now(), saved.createdAt)

        assertEquals(4, saved.items.size)
        assertEquals(eaten(day), eaten(saved.items))
        assertEquals(listOf(Meal.BREAKFAST, Meal.LUNCH, Meal.LUNCH, Meal.SNACK), saved.items.map { it.meal })
        val (banana, rice, chicken, quick) = saved.items
        assertEquals(Fixtures.BANANA_SR, banana.foodId)
        assertEquals(120.0, banana.grams)
        // Weighed raw, eaten cooked: the state and the other weight are in the template.
        assertEquals(PrepState.RAW, rice.weighed?.state)
        assertEquals(day[1].weighed, rice.weighed)
        assertTrue(chicken.edited, "values typed by hand stay typed by hand")
        assertEquals(260.0, chicken.kcal)
        assertTrue(quick.quickAdd)
        assertEquals(350.0, quick.kcal)
        assertNull(quick.grams)

        assertEquals(Totals.of(day), saved.totals)
        assertEquals(listOf(saved), templates.list())
        assertEquals(saved, templates.get(saved.id))
        // The day itself is as it was.
        assertEquals(day, diary.day(today))
    }

    @Test
    fun aBlankNameOrADayWithoutEntriesIsNotSaved() {
        assertNull(templates.saveDay(today, "Empty", null))
        aDay()
        assertNull(templates.saveDay(today, "   ", "something"))
        assertEquals(emptyList(), templates.list())
        // A long name and a long description are cut, not refused.
        val saved = assertNotNull(templates.saveDay(today, "n".repeat(200), "d".repeat(900)))
        assertEquals(DayTemplate.MAX_NAME, saved.name.length)
        assertEquals(DayTemplate.MAX_DESCRIPTION, saved.description?.length)
        assertNull(assertNotNull(templates.saveDay(today, "No words", "  ")).description)
    }

    @Test
    fun savingSomeEntriesOfADayKeepsOnlyThose() {
        val day = aDay()
        val chosen = day.filter { it.meal == Meal.LUNCH }
        assertEquals(2, chosen.size)
        val saved = assertNotNull(templates.saveEntries(today, chosen.map { it.id }, "Lunch as I like it", null))
        assertEquals("Lunch as I like it", saved.name)
        // As a whole day is kept: the weighed state and the values typed by hand included.
        assertEquals(eaten(chosen), eaten(saved.items))
        assertEquals(listOf(saved), templates.list())
        // The diary is as it was.
        assertEquals(day, diary.day(today))

        // An entry of another day, or one that was deleted meanwhile, is not part of it; with none left, nothing is saved.
        val other = aDay(LocalDate(2026, 12, 1)).first()
        val banana = day.first { it.meal == Meal.BREAKFAST }
        val mixed = assertNotNull(templates.saveEntries(today, listOf(banana.id, other.id), "Mixed", null))
        assertEquals(eaten(listOf(banana)), eaten(mixed.items))
        diary.delete(banana.id)
        assertNull(templates.saveEntries(today, listOf(banana.id, other.id), "Gone", null))
        assertNull(templates.saveEntries(today, emptyList(), "Nothing", null))
        assertNull(templates.saveEntries(today, chosen.map { it.id }, "  ", null))
        assertEquals(2, templates.list().size)
    }

    @Test
    fun aTemplateIsASnapshotOfTheDay() {
        val saved = template()
        val day = diary.day(today)
        // The day changes afterwards: the template does not.
        assertNotNull(diary.edit(day[0].id, EntryEdit(amount = Amount(300.0))))
        diary.delete(listOf(day[3].id))
        diary.logFood(Fixtures.OIL, 10.0, Meal.DINNER)
        assertEquals(saved, templates.get(saved.id))
        // And the other way round.
        val before = diary.day(today)
        assertNotNull(templates.editItem(saved.items[0].id, EntryEdit(amount = Amount(50.0))))
        templates.deleteItems(listOf(saved.items[1].id))
        assertEquals(before, diary.day(today))
    }

    @Test
    fun templatesAreListedByName() {
        aDay()
        for (name in listOf("rest day", "Bulk", "cut")) assertNotNull(templates.saveDay(today, name, null))
        assertEquals(listOf("Bulk", "cut", "rest day"), templates.list().map { it.name })
        // Two with one name are two templates.
        assertNotNull(templates.saveDay(today, "Bulk", null))
        assertEquals(4, templates.list().map { it.uid }.toSet().size)
    }

    @Test
    fun renamingAndDescribing() {
        val saved = template()
        clock.advance(1.hours)
        assertTrue(templates.update(saved.id, " Rest day ", null))
        val renamed = assertNotNull(templates.get(saved.id))
        assertEquals("Rest day", renamed.name)
        assertNull(renamed.description)
        assertEquals(saved.createdAt, renamed.createdAt)
        assertEquals(clock.now(), renamed.updatedAt)
        assertEquals(saved.items, renamed.items)
        assertFalse(templates.update(saved.id, "  ", "x"), "a template keeps a name")
        assertEquals("Rest day", templates.get(saved.id)?.name)
        assertFalse(templates.update(999, "Nothing", null))
    }

    @Test
    fun deletingATemplateHasUndoAndLeavesTheDiary() {
        val saved = template()
        val applied = assertNotNull(templates.apply(saved.id, Dates(LocalDate(2026, 12, 5)), replace = false))
        val written = diary.day(LocalDate(2026, 12, 5))
        val history = templates.history(saved.id)

        val deleted = assertNotNull(templates.delete(saved.id))
        assertEquals("Training day", deleted.name)
        assertEquals(emptyList(), templates.list())
        assertNull(templates.get(saved.id))
        assertEquals(emptyList(), templates.history(saved.id))
        assertEquals(written, diary.day(LocalDate(2026, 12, 5)), "what it wrote stays in the diary")
        assertNull(templates.delete(saved.id))

        templates.restore(deleted)
        assertEquals(saved, templates.get(saved.id))
        assertEquals(history, templates.history(saved.id))
        assertEquals(applied.application, history.single())
    }

    // --- the editor ---------------------------------------------------------------------------------------------

    @Test
    fun anItemIsEditedLikeAnEntryOfADay() {
        val saved = template()
        val banana = saved.items[0]
        clock.advance(1.hours)

        // Amount: the values scale.
        assertEquals(banana, templates.editItem(banana.id, EntryEdit(amount = Amount(240.0))))
        var now = assertNotNull(templates.get(saved.id)).items[0]
        assertEquals(240.0, now.grams)
        assertClose(2 * banana.kcal!!, now.kcal)
        assertEquals(clock.now(), templates.get(saved.id)?.updatedAt)

        // Another food and another meal in one step: the amount stays.
        assertNotNull(templates.editItem(banana.id, EntryEdit(food = ProductRef.food(Fixtures.APRICOTS_RAW), meal = Meal.SNACK)))
        now = assertNotNull(templates.get(saved.id)).items.single { it.id == banana.id }
        assertEquals(Fixtures.APRICOTS_RAW, now.foodId)
        assertEquals(240.0, now.grams)
        assertClose(2.4 * 48.0, now.kcal)
        assertEquals(Meal.SNACK, now.meal)

        // Values typed by hand, and back to the food's.
        assertNotNull(templates.editItem(banana.id, EntryEdit(values = Nutrients(100.0, 1.0, 1.0, 20.0))))
        now = assertNotNull(templates.get(saved.id)).items.single { it.id == banana.id }
        assertTrue(now.edited)
        assertEquals(100.0, now.kcal)
        assertNotNull(templates.editItem(banana.id, EntryEdit(reset = true)))
        now = assertNotNull(templates.get(saved.id)).items.single { it.id == banana.id }
        assertFalse(now.edited)
        assertClose(2.4 * 48.0, now.kcal)

        // The same plan the day's sheet shows while typing.
        assertEquals(now.asNew().copy(grams = 100.0).grams, templates.planItem(now, EntryEdit(amount = Amount(100.0)))?.grams)
        // Nothing changed: nothing to undo.
        assertNull(templates.editItem(banana.id, EntryEdit(amount = Amount(240.0))))
        assertNull(templates.editItem(999, EntryEdit(amount = Amount(240.0))))

        // Undo of an edit.
        templates.revertItem(banana)
        assertEquals(banana, assertNotNull(templates.get(saved.id)).items[0])
        assertEquals(saved.items, templates.get(saved.id)?.items)
    }

    @Test
    fun itemsAreAddedDeletedAndRestored() {
        val saved = template()
        val oil = diary.logFood(Fixtures.OIL, 10.0, Meal.DINNER, LocalDate(2026, 11, 1)).entries.single()
        val added = assertNotNull(templates.addItem(saved.id, oil.asNew()))
        assertEquals(oil.eaten(), added.eaten())
        // Meal by meal, as a day is: the dinner comes before the snack.
        val all = listOf(saved.items[0], saved.items[1], saved.items[2], added, saved.items[3])
        assertEquals(all, templates.get(saved.id)?.items)
        assertNull(templates.addItem(999, oil.asNew()))

        // Delete one (the bin button of its row), and Undo.
        val one = templates.deleteItems(listOf(saved.items[1].id))
        assertEquals(1, one.size)
        assertEquals(4, templates.get(saved.id)?.items?.size)
        templates.restoreItems(one)
        assertEquals(all, templates.get(saved.id)?.items, "back in its place in the meal")

        // "Clear this meal", and Undo.
        val lunch = templates.clearMeal(saved.id, Meal.LUNCH)
        assertEquals(2, lunch.size)
        assertEquals(listOf(Meal.BREAKFAST, Meal.DINNER, Meal.SNACK), templates.get(saved.id)?.items?.map { it.meal })
        templates.restoreItems(lunch)
        assertEquals(all, templates.get(saved.id)?.items)

        // Undo after the template itself is gone does nothing.
        val gone = templates.deleteItems(listOf(added.id))
        templates.delete(saved.id)
        templates.restoreItems(gone)
        assertEquals(emptyList(), templates.list())
    }

    @Test
    fun anEmptyTemplateCanBeMadeAndFilledButNotApplied() {
        assertNull(templates.create("Empty", null, emptyList()))
        val empty = assertNotNull(templates.create("Empty", null, emptyList(), allowEmpty = true))
        assertEquals(emptyList(), empty.items)
        assertFalse(assertNotNull(templates.preview(empty.id, Dates(today))).canApply)
        assertNull(templates.apply(empty.id, Dates(today), replace = false))
        assertEquals(emptyList(), templates.history(empty.id))
        assertEquals(emptyList(), diary.day(today))
    }

    // --- applying -----------------------------------------------------------------------------------------------

    @Test
    fun thePreviewSaysHowManyDaysAndHowMuchADay() {
        val saved = template()
        // Every weekday but Sunday from Dec 3 to Jan 1: 26 days.
        val schedule = Weekdays(everyDay - SUNDAY, LocalDate(2026, 12, 3), LocalDate(2027, 1, 1))
        diary.logFood(Fixtures.OIL, 10.0, Meal.DINNER, LocalDate(2026, 12, 4))
        diary.logFood(Fixtures.OIL, 10.0, Meal.DINNER, LocalDate(2026, 12, 6)) // a Sunday: not one of the days
        val preview = assertNotNull(templates.preview(saved.id, schedule))
        assertEquals(26, preview.days)
        assertEquals(saved.totals, preview.perDay)
        assertClose(saved.items.sumOf { it.kcal!! }, preview.perDay.kcal)
        assertEquals(4, preview.items)
        assertEquals(1, preview.daysWithEntries)
        assertEquals(LocalDate(2026, 12, 3), preview.first)
        assertEquals(LocalDate(2027, 1, 1), preview.last)
        assertFalse(preview.tooMany)
        assertTrue(preview.canApply)
        // Looking changes nothing.
        assertEquals(1, diary.day(LocalDate(2026, 12, 4)).size)

        assertFalse(assertNotNull(templates.preview(saved.id, Dates(emptyList()))).canApply)
        assertNull(templates.preview(999, schedule))
    }

    @Test
    fun applyingToOneDateWritesOrdinaryEntriesAtOnce() {
        val saved = template()
        val date = LocalDate(2026, 12, 5)
        clock.advance(2.hours)
        val applied = assertNotNull(templates.apply(saved.id, Dates(date), replace = false))
        assertEquals(1, applied.days)
        assertEquals(4, applied.entries)

        val written = diary.day(date)
        assertEquals(eaten(saved.items), eaten(written))
        assertEquals(saved.totals, Totals.of(written))
        for (e in written) {
            assertTrue(uuid.matches(e.uid), "an entry of its own: ${e.uid}")
            assertNull(e.author, "the user's own entry")
            assertEquals(applied.application.batchUid, e.batchUid)
            assertEquals(clock.now(), e.createdAt)
        }
        assertEquals(4, written.map { it.uid }.toSet().size)
        assertTrue(written[2].edited)
        assertEquals(1, written.map { it.batchId }.toSet().size, "one logging action")
        // They are entries like any other: edited and deleted one by one.
        assertNotNull(diary.edit(written[0].id, EntryEdit(amount = Amount(60.0))))
        assertNotNull(diary.delete(written[1].id))
        assertEquals(3, diary.day(date).size)
        // The template has not changed, and the day it came from neither.
        assertEquals(saved, templates.get(saved.id))
        assertEquals(4, diary.day(today).size)
    }

    @Test
    fun addingIsTheGentleWayAndReplacingTakesWhatTheDayHad() {
        val saved = template()
        val date = LocalDate(2026, 12, 5)
        val oil = diary.logFood(Fixtures.OIL, 10.0, Meal.DINNER, date).entries.single()

        val added = assertNotNull(templates.apply(saved.id, Dates(date), replace = false))
        assertEquals(5, diary.day(date).size)
        assertTrue(oil in diary.day(date))
        assertFalse(added.application.replaced)

        // Replace: everything the day had goes, the earlier application's entries too.
        val replaced = assertNotNull(templates.apply(saved.id, Dates(date), replace = true))
        val now = diary.day(date)
        assertEquals(4, now.size)
        assertTrue(now.all { it.batchUid == replaced.application.batchUid })
        assertTrue(replaced.application.replaced)
        assertNull(diary.entry(oil.id), "deleted")

        // One Undo for the whole of it: the day is as it was before, and the line is gone from the history.
        templates.undo(replaced)
        assertEquals(5, diary.day(date).size)
        assertEquals(oil, diary.entry(oil.id))
        assertEquals(listOf(added.application.id), templates.history(saved.id).map { it.id })
        templates.undo(added)
        assertEquals(listOf(oil), diary.day(date))
        assertEquals(emptyList(), templates.history(saved.id))
    }

    @Test
    fun everyMondayForFourWeeks() {
        val saved = template()
        // From Wed, Dec 2: the next four Mondays.
        val applied = assertNotNull(templates.apply(saved.id, Weeks(setOf(MONDAY), today, 4), replace = false))
        val mondays = listOf(LocalDate(2026, 12, 7), LocalDate(2026, 12, 14), LocalDate(2026, 12, 21), LocalDate(2026, 12, 28))
        assertEquals(4, applied.days)
        assertEquals(16, applied.entries)
        for (monday in mondays) assertEquals(eaten(saved.items), eaten(diary.day(monday)), "$monday")
        assertEquals(emptyList(), diary.day(LocalDate(2026, 12, 8)))
        assertEquals(emptyList(), diary.day(LocalDate(2027, 1, 4)))
        val line = templates.history(saved.id).single()
        assertEquals(4, line.days)
        assertEquals(mondays.first(), line.firstDate)
        assertEquals(mondays.last(), line.lastDate)
        assertEquals(16, line.liveEntries)
        assertEquals(clock.now(), line.appliedAt)
        assertNull(line.removedAt)
    }

    @Test
    fun twentySixDaysAtOnceWithOneUndo() {
        val saved = template()
        val schedule = Weekdays(everyDay - SUNDAY, LocalDate(2026, 12, 3), LocalDate(2027, 1, 1))
        val kept = diary.logFood(Fixtures.OIL, 10.0, Meal.DINNER, LocalDate(2026, 12, 4)).entries.single()
        val applied = assertNotNull(templates.apply(saved.id, schedule, replace = true))
        assertEquals(26, applied.days)
        assertEquals(104, applied.entries)
        assertEquals(26, templates.history(saved.id).single().days)
        assertEquals(4, diary.day(LocalDate(2026, 12, 4)).size)
        assertEquals(emptyList(), diary.day(LocalDate(2026, 12, 6)), "Sunday")
        assertEquals(104, schedule.dates().sumOf { diary.day(it).size })

        templates.undo(applied)
        assertEquals(listOf(kept), schedule.dates().flatMap { diary.day(it) })
        assertEquals(emptyList(), templates.history(saved.id))
    }

    @Test
    fun removeTheseEntriesTakesWhatOneApplicationWroteAndIsStillThere() {
        val saved = template()
        val date = LocalDate(2026, 12, 5)
        val other = LocalDate(2026, 12, 6)
        val own = diary.logFood(Fixtures.OIL, 10.0, Meal.DINNER, date).entries.single()
        val first = assertNotNull(templates.apply(saved.id, Dates(date, other), replace = false))
        clock.advance(1.days)
        val second = assertNotNull(templates.apply(saved.id, Dates(date), replace = false))
        assertEquals(listOf(second.application.id, first.application.id), templates.history(saved.id).map { it.id }, "newest first")

        // Since then the user deleted one of them and changed another.
        val written = diary.day(date).filter { it.batchUid == first.application.batchUid }
        diary.delete(written[0].id)
        assertNotNull(diary.edit(written[1].id, EntryEdit(amount = Amount(77.0))))
        assertEquals(7, templates.history(saved.id).last().liveEntries)

        clock.advance(1.hours)
        val removed = templates.removeApplied(first.application.id)
        assertEquals(7, removed.size)
        // The user's own entry and the other application's entries stay.
        assertEquals(5, diary.day(date).size)
        assertTrue(own in diary.day(date))
        assertEquals(4, diary.day(date).count { it.batchUid == second.application.batchUid })
        assertEquals(emptyList(), diary.day(other))
        val line = templates.history(saved.id).last()
        assertEquals(clock.now(), line.removedAt)
        assertEquals(0, line.liveEntries)
        assertNull(templates.history(saved.id).first().removedAt)

        // Its Undo: the seven are back as they were (the changed one changed), the one the user deleted stays deleted.
        templates.restoreApplied(first.application.id, removed)
        assertEquals(8, diary.day(date).size)
        assertEquals(77.0, diary.entry(written[1].id)?.grams)
        assertNull(diary.entry(written[0].id))
        assertEquals(4, diary.day(other).size)
        assertNull(templates.history(saved.id).last().removedAt)
        assertEquals(7, templates.history(saved.id).last().liveEntries)

        assertEquals(emptyList(), templates.removeApplied(999))
    }

    @Test
    fun moreThanAYearOfDaysAtOnceIsRefused() {
        val saved = template()
        val tooLong = Weekdays(everyDay, LocalDate(2027, 1, 1), LocalDate(2028, 1, 2))
        val preview = assertNotNull(templates.preview(saved.id, tooLong))
        assertTrue(preview.tooMany)
        assertFalse(preview.canApply)
        assertNull(templates.apply(saved.id, tooLong, replace = true))
        assertNull(templates.apply(saved.id, Weeks(everyDay, LocalDate(2027, 1, 1), 53), replace = false))
        assertEquals(emptyList(), templates.history(saved.id))
        assertEquals(emptyList(), diary.day(LocalDate(2027, 1, 1)))
        assertEquals(4, diary.day(today).size, "nothing was replaced either")

        // Exactly a year of days is the most.
        val year = Weekdays(everyDay, LocalDate(2027, 1, 1), LocalDate(2028, 1, 1))
        val applied = assertNotNull(templates.apply(saved.id, year, replace = false))
        assertEquals(366, applied.days)
        assertEquals(4, diary.day(LocalDate(2028, 1, 1)).size)
        assertEquals(4, diary.day(LocalDate(2027, 7, 15)).size)
        templates.undo(applied)
        assertEquals(emptyList(), diary.day(LocalDate(2027, 7, 15)))
    }

    @Test
    fun theDaysAreTheUsersOwnWhateverTheTimeZone() {
        // 05:00 UTC on Mon, Dec 28 2026: still Sunday evening in Los Angeles, Monday evening on Kiritimati.
        val at = Instant.parse("2026-12-28T05:00:00Z")
        for ((zone, expectedToday, sunday) in listOf(
            Triple("America/Los_Angeles", LocalDate(2026, 12, 27), LocalDate(2026, 12, 27)),
            Triple("Pacific/Kiritimati", LocalDate(2026, 12, 28), LocalDate(2027, 1, 3)),
            Triple("UTC", LocalDate(2026, 12, 28), LocalDate(2027, 1, 3)),
        )) {
            val phone = testCore(MutableClock(at), zone = TimeZone.of(zone)).also(Fixtures::seed)
            assertEquals(expectedToday, phone.diary.today(), zone)
            val banana = phone.diary.logFood(Fixtures.BANANA_SR, 120.0, Meal.BREAKFAST).entries.single()
            val saved = assertNotNull(phone.templates.saveDay(phone.diary.today(), "Day", null))
            // "Sunday, for 1 week" from today: today where it is Sunday, the coming Sunday where it is Monday.
            val onSunday = assertNotNull(phone.templates.apply(saved.id, Weeks(setOf(SUNDAY), phone.diary.today(), 1), replace = true))
            assertEquals(listOf(onSunday.application.batchUid), phone.diary.day(sunday).map { it.batchUid }, zone)
            assertEquals(sunday == expectedToday, phone.diary.entry(banana.id) == null, "replaced only where today is that Sunday: $zone")
            // "Monday, for 2 weeks" from today: the same two dates everywhere, today included where it is Monday.
            val onMondays = assertNotNull(phone.templates.apply(saved.id, Weeks(setOf(MONDAY), phone.diary.today(), 2), replace = false))
            for (monday in listOf(LocalDate(2026, 12, 28), LocalDate(2027, 1, 4))) {
                assertEquals(1, phone.diary.day(monday).count { it.batchUid == onMondays.application.batchUid }, "$zone $monday")
            }
            assertEquals(emptyList(), phone.diary.day(LocalDate(2027, 1, 11)), zone)
        }
    }

    @Test
    fun theWeeksInWhichTheClocksChangeGetEveryDayOnce() {
        val saved = template()
        // New York: Sun, Mar 14 2027 has 23 hours, Sun, Nov 7 2027 has 25.
        for ((monday, sunday) in listOf(LocalDate(2027, 3, 8) to LocalDate(2027, 3, 14), LocalDate(2027, 11, 1) to LocalDate(2027, 11, 7))) {
            val applied = assertNotNull(templates.apply(saved.id, Weeks(everyDay, monday, 1), replace = false))
            assertEquals(7, applied.days)
            assertEquals(28, applied.entries)
            val week = Weekdays(everyDay, monday, sunday).dates()
            for (date in week) assertEquals(saved.totals, Totals.of(diary.day(date)), "$date")
            assertEquals(sunday, templates.history(saved.id).first().lastDate)
        }
        // Applied late in the evening of the short day itself, "today" is that day.
        val late = testCore(MutableClock(Instant.parse("2027-03-15T03:30:00Z"))).also(Fixtures::seed) // 23:30 EDT on Mar 14
        assertEquals(LocalDate(2027, 3, 14), late.diary.today())
        late.diary.logFood(Fixtures.BANANA_SR, 120.0, Meal.BREAKFAST)
        val day = assertNotNull(late.templates.saveDay(late.diary.today(), "Day", null))
        assertNotNull(late.templates.apply(day.id, Weeks(setOf(SUNDAY, MONDAY), late.diary.today(), 1), replace = true))
        assertEquals(1, late.diary.day(LocalDate(2027, 3, 14)).size)
        assertEquals(1, late.diary.day(LocalDate(2027, 3, 15)).size)
        assertEquals(emptyList(), late.diary.day(LocalDate(2027, 3, 21)))
    }

    @Test
    fun undoOfAnApplicationLeavesLaterEntriesAlone() {
        val saved = template()
        val date = LocalDate(2026, 12, 5)
        val applied = assertNotNull(templates.apply(saved.id, Dates(date), replace = false))
        clock.advance(3.minutes)
        val later = diary.logFood(Fixtures.OIL, 10.0, Meal.DINNER, date).entries.single()
        templates.undo(applied)
        assertEquals(listOf(later), diary.day(date))
        assertNotEquals(applied.application.batchUid, later.batchUid)
        assertNull(later.batchUid)
    }
}
