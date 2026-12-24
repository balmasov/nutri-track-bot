package com.nutritrack.shared.p2

import com.nutritrack.shared.NutriCore
import com.nutritrack.shared.app.FoodMode
import com.nutritrack.shared.data.createDatabase
import com.nutritrack.shared.diary.DiaryService
import com.nutritrack.shared.diary.DiaryService.EntryEdit
import com.nutritrack.shared.diary.model.Meal
import com.nutritrack.shared.diary.model.NewEntry
import com.nutritrack.shared.food.model.FoodSource
import com.nutritrack.shared.food.product.ProductRef
import com.nutritrack.shared.support.Fixtures
import com.nutritrack.shared.food.model.Nutrients
import com.nutritrack.shared.p2.envelope.AccessLevel
import com.nutritrack.shared.p2.envelope.DiaryEditBody
import com.nutritrack.shared.p2.envelope.EditOp
import com.nutritrack.shared.p2.envelope.EditOutcome
import com.nutritrack.shared.p2.envelope.MessageType
import com.nutritrack.shared.p2.identity.MemorySeedVault
import com.nutritrack.shared.support.FakeRelay
import com.nutritrack.shared.support.MutableClock
import com.nutritrack.shared.support.inMemoryDriver
import com.nutritrack.shared.util.newUuid
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

/**
 * A coach changes a student's diary (S5-03 part 4, P2-DESIGN.md §4.4): the permission the student gives, every
 * operation and every reason one is skipped, what the coach sees while a change is on its way, and the student's
 * banner with its Undo.
 */
class P2EditsTest {
    private val relay = FakeRelay()
    private val clock = MutableClock(Instant.parse("2026-12-16T17:00:00Z"))
    private val today = LocalDate(2026, 12, 16)
    private val tomorrow = LocalDate(2026, 12, 17)

    private fun phone(): NutriCore =
        NutriCore(createDatabase(inMemoryDriver()), relay.access(), clock, { TimeZone.of("America/New_York") }, seedVault = MemorySeedVault())

    private class Two(val coach: NutriCore, val student: NutriCore) {
        val coachId: String = coach.p2.identity.state()!!.deviceId
        val studentId: String = student.p2.identity.state()!!.deviceId
    }

    private suspend fun coach(): NutriCore = phone().also {
        it.p2.identity.create("Maria", coachMode = false)
        it.p2.identity.markPhraseConfirmed()
        it.p2.identity.setCoachMode(true)
    }

    private suspend fun student(coach: NutriCore, name: String, level: AccessLevel, edit: Boolean): NutriCore {
        val invite = assertIs<P2Invites.Created.Done>(coach.p2.invites.create()).invite
        val student = phone()
        val read = assertIs<P2Invites.Read.Ok>(student.p2.invites.read(invite.token.link))
        assertEquals(P2Invites.Accepted.Done, student.p2.invites.accept(read, name, level, recipes = false, edit = edit))
        coach.p2.sync.poll()
        return student
    }

    private suspend fun connected(edit: Boolean = true, level: AccessLevel = AccessLevel.FULL): Two {
        val coach = coach()
        return Two(coach, student(coach, "Anna", level, edit))
    }

    private fun NutriCore.food(name: String, meal: Meal, grams: Double, kcal: Double, date: LocalDate) =
        diary.logEntries(listOf(NewEntry(meal, null, null, null, name, grams, Nutrients(kcal, 10.0, 5.0, 20.0), FoodSource.USER.dbValue)), date)
            .entries.single().also { this@P2EditsTest.clock.advance(1.minutes) }

    private fun food(name: String, meal: Meal, grams: Double, kcal: Double) =
        NewEntry(meal, null, null, null, name, grams, Nutrients(kcal, 10.0, 5.0, 20.0), FoodSource.USER.dbValue)

    /** The student's phone sends its days, the coach's gets them and what it answers comes back. */
    private suspend fun exchange(t: Two) {
        t.student.p2.sync.poll()
        t.coach.p2.sync.poll()
        t.student.p2.sync.poll()
        t.coach.p2.sync.poll()
    }

    private fun NutriCore.names(date: LocalDate) = diary.day(date).map { it.description }

    private fun Two.line(date: LocalDate, name: String): P2Edits.Line =
        assertNotNull(coach.p2.edits.day(studentId, date)).lines.single { it.entry.description == name }

    private fun NutriCore.sentRows() = database.p2Queries.editsSentOf(p2.sync.contacts().first { it.role == ContactRole.STUDENT }.deviceId).executeAsList()

    /** A `diary_edit` as a coach's app that does not ask first would send it. */
    private suspend fun Two.rawEdit(vararg ops: EditOp, batch: String = newUuid()) {
        val student = coach.p2.sync.contact(studentId, ContactRole.STUDENT)!!
        assertNotNull(coach.p2.sync.enqueue(student, MessageType.DIARY_EDIT, DiaryEditBody.serializer(), DiaryEditBody(batch, ops = ops.toList())))
        coach.p2.sync.poll()
    }

    // the permission ------------------------------------------------------------------------------------------------

    @Test
    fun thePermissionIsOffUntilTheStudentGivesItAndNeedsTheFullDiary() = runTest {
        val t = connected(edit = false)
        assertFalse(t.coach.p2.sync.contact(t.studentId, ContactRole.STUDENT)!!.mayEdit)
        assertFalse(t.student.p2.sharing.coach()!!.mayEdit)
        t.student.food("Porridge", Meal.BREAKFAST, 250.0, 300.0, today)
        exchange(t)
        // Without it the entries have no names on the coach's phone, and the coach's app makes no change.
        val line = t.line(today, "Porridge")
        assertEquals("", line.entry.uid)
        assertNull(t.coach.p2.edits.save(t.studentId, t.coach.p2.edits.newEntry(today, Meal.LUNCH), EntryEdit(values = Nutrients(100.0, null, null, null))))
        assertNull(t.coach.p2.edits.write(listOf(t.studentId), mapOf(today to listOf(food("Soup", Meal.LUNCH, 300.0, 200.0))), replace = false))

        // The student turns it on: the coach's phone knows, and the entries come with their names.
        assertTrue(t.student.p2.sharing.changeAccess(AccessLevel.FULL, recipes = false, edit = true))
        exchange(t)
        assertTrue(t.coach.p2.sync.contact(t.studentId, ContactRole.STUDENT)!!.mayEdit)
        assertTrue(P2Edits.isUuid(t.line(today, "Porridge").entry.uid))

        // With the totals only it cannot be on, whatever is asked.
        assertTrue(t.student.p2.sharing.changeAccess(AccessLevel.TOTALS, recipes = false, edit = true))
        exchange(t)
        assertFalse(t.student.p2.sharing.coach()!!.canEdit)
        assertFalse(t.coach.p2.sync.contact(t.studentId, ContactRole.STUDENT)!!.canEdit)
    }

    @Test
    fun theStudentsPhoneRefusesEditsItDidNotAllow() = runTest {
        val t = connected(edit = false)
        val porridge = t.student.food("Porridge", Meal.BREAKFAST, 250.0, 300.0, today)
        exchange(t)
        // A coach's app that sends edits all the same: nothing is applied, every operation is answered.
        t.rawEdit(
            EditOp(EditOp.ADD, newUuid(), date = today.toString(), meal = "lunch", name = "Cake", grams = 100.0, kcal = 400.0),
            EditOp(EditOp.CHANGE, porridge.uid, grams = 500.0, set = listOf(EditOp.SET_GRAMS)),
            EditOp(EditOp.DELETE, porridge.uid),
        )
        val report = t.student.p2.sync.poll()
        assertEquals(1, report.received)
        val entry = t.student.diary.day(today).single()
        assertEquals("Porridge", entry.description)
        assertEquals(250.0, entry.grams)
        assertNull(entry.author)
        assertTrue(t.student.p2.edits.banners(today).isEmpty())
        // The answer: three times "permission_off".
        val answer = relay.mailbox.single { it.to == t.coachId }
        assertEquals(t.studentId, answer.from)
        t.coach.p2.sync.poll()
    }

    @Test
    fun revokingCountsAtOnceForWhatIsOnItsWay() = runTest {
        val t = connected()
        t.student.food("Porridge", Meal.BREAKFAST, 250.0, 300.0, today)
        exchange(t)
        val edits = t.coach.p2.edits
        val staged = assertNotNull(edits.delete(t.studentId, listOf(t.line(today, "Porridge").entry)))
        edits.send(staged)
        // The change waits on the relay; the student turns editing off before its phone fetches it.
        assertTrue(t.student.p2.sharing.changeAccess(AccessLevel.FULL, recipes = false, edit = false))
        assertEquals(listOf("Porridge"), t.student.names(today))
        exchange(t)
        assertEquals(listOf("Porridge"), t.student.names(today))
        val day = assertNotNull(edits.day(t.studentId, today))
        assertEquals(EditOutcome.PERMISSION_OFF, day.notApplied.single().reason)
        assertEquals("Porridge", day.notApplied.single().name)
        assertEquals(listOf("Porridge"), day.lines.map { it.entry.description })
        // The coach's day is read-only now. What it shows instead: every line that was not applied, with its day.
        assertFalse(t.coach.p2.sync.contact(t.studentId, ContactRole.STUDENT)!!.mayEdit)
        val refused = edits.notApplied(t.studentId).single()
        assertEquals(listOf(day.notApplied.single().id, "Porridge", EditOutcome.PERMISSION_OFF, today), listOf(refused.id, refused.name, refused.reason, refused.date))
        // Closing the line is all that is left of it.
        edits.dismiss(day.notApplied.single())
        assertTrue(assertNotNull(edits.day(t.studentId, today)).notApplied.isEmpty())
        assertTrue(edits.notApplied(t.studentId).isEmpty())
        // And the coach's app now knows: nothing more is staged.
        assertNull(edits.delete(t.studentId, listOf(t.line(today, "Porridge").entry)))
    }

    // every operation -----------------------------------------------------------------------------------------------

    @Test
    fun theCoachAddsAnEntry() = runTest {
        val t = connected()
        t.student.food("Porridge", Meal.BREAKFAST, 250.0, 300.0, today)
        exchange(t)
        val edits = t.coach.p2.edits
        // A quick add: calories typed by hand.
        val staged = assertNotNull(edits.save(t.studentId, edits.newEntry(today, Meal.LUNCH), EntryEdit(values = Nutrients(450.0, 30.0, null, null))))
        // At once on the coach's view, as "sending"; the totals follow.
        val before = assertNotNull(edits.day(t.studentId, today))
        assertEquals(listOf(false, true), before.lines.map { it.sending })
        assertEquals(750.0, before.day.kcal)
        assertEquals(2, before.day.entries)
        assertNull(before.lines.last().index, "not in the student's day yet: nothing to copy from")
        assertTrue(relay.mailbox.none { it.to == t.studentId }, "staged: nothing has left the phone")

        edits.send(staged)
        t.student.p2.sync.poll()
        val added = t.student.diary.day(today).single { it.meal == Meal.LUNCH }
        assertEquals(DiaryService.QUICK_ADD_DESCRIPTION, added.description)
        assertEquals(listOf(450.0, 30.0, null, null), listOf(added.kcal, added.protein, added.fat, added.carbs))
        assertNull(added.grams)
        assertEquals(t.coachId, added.author)
        assertEquals(t.coachId, added.addedBy)
        assertNull(added.foodId)

        // The answer and the day come back: nothing is "sending" any more, and the entry has its place in the day.
        t.coach.p2.sync.poll()
        assertTrue(t.coach.sentRows().isEmpty())
        val after = assertNotNull(edits.day(t.studentId, today))
        assertEquals(listOf(false, false), after.lines.map { it.sending })
        assertEquals(listOf(0, 1), after.lines.map { it.index })
        assertEquals(750.0, after.day.kcal)
        assertEquals(added.uid, after.lines.last().entry.uid)
    }

    @Test
    fun theCoachChangesGramsValuesAndTheFood() = runTest {
        val t = connected()
        val porridge = t.student.food("Porridge", Meal.BREAKFAST, 250.0, 300.0, today)
        val soup = t.student.food("Soup", Meal.LUNCH, 400.0, 350.0, today)
        val tea = t.student.food("Tea", Meal.SNACK, 200.0, 2.0, today)
        exchange(t)
        val edits = t.coach.p2.edits

        // Grams: the student's phone scales the entry's own values.
        val grams = assertNotNull(edits.save(t.studentId, t.line(today, "Porridge").entry, EntryEdit(amount = EntryEdit.Amount(125.0))))
        assertEquals(150.0, t.line(today, "Porridge").entry.kcal, "the coach sees its own estimate while it is on its way")
        edits.send(grams)
        // Calories and macros typed by hand, and the meal.
        val values = assertNotNull(
            edits.save(t.studentId, t.line(today, "Soup").entry, EntryEdit(meal = Meal.DINNER, values = Nutrients(500.0, 20.0, 10.0, 60.0))),
        )
        edits.send(values)
        // Another food in its place, from the coach's own foods: the student gets its name and its numbers.
        Fixtures.seed(t.coach)
        val rice = EntryEdit(food = ProductRef.food(Fixtures.RICE_COOKED), amount = EntryEdit.Amount(150.0))
        val food = assertNotNull(edits.save(t.studentId, t.line(today, "Tea").entry, rice))
        assertEquals(195.0, t.line(today, "Rice, white, long-grain, regular, enriched, cooked").entry.kcal)
        edits.send(food)
        // And a new entry made from a food.
        val added = assertNotNull(edits.save(t.studentId, edits.newEntry(today, Meal.DINNER), rice.copy(amount = EntryEdit.Amount(200.0))))
        edits.send(added)
        exchange(t)

        val day = t.student.diary.day(today).associateBy { it.uid }
        val p = day.getValue(porridge.uid)
        assertEquals(125.0, p.grams)
        assertEquals(listOf(150.0, 5.0, 2.5, 10.0), listOf(p.kcal, p.protein, p.fat, p.carbs))
        assertEquals(t.coachId, p.author)
        assertNull(p.addedBy, "the student made it; the coach changed it")
        val s = day.getValue(soup.uid)
        assertEquals(Meal.DINNER, s.meal)
        assertEquals(listOf(500.0, 20.0, 10.0, 60.0), listOf(s.kcal, s.protein, s.fat, s.carbs))
        assertEquals(400.0, s.grams)
        assertEquals(t.coachId, s.author)
        val c = day.getValue(tea.uid)
        assertEquals("Rice, white, long-grain, regular, enriched, cooked", c.description)
        assertEquals(listOf(150.0, 195.0), listOf(c.grams, c.kcal))
        assertNull(c.foodId, "a snapshot: the student's phone knows nothing of the coach's foods")
        assertEquals(t.coachId, c.author)
        assertEquals(tea.createdAt, c.createdAt, "the same entry: when it was logged stays")
        val new = t.student.diary.day(today).single { it.uid !in setOf(porridge.uid, soup.uid, tea.uid) }
        assertEquals(listOf(200.0, 260.0), listOf(new.grams, new.kcal))
        assertEquals(Meal.DINNER, new.meal)
        assertEquals(t.coachId, new.addedBy)

        // The coach's view is the student's day again.
        assertTrue(t.coach.sentRows().isEmpty())
        assertEquals(4, assertNotNull(edits.day(t.studentId, today)).lines.size)
        // Four changes of the coach's, on four entries.
        assertEquals(4, t.student.p2.edits.banners(today).single().entries)
    }

    @Test
    fun theCoachDeletesAndCancelSendsNothing() = runTest {
        val t = connected()
        t.student.food("Porridge", Meal.BREAKFAST, 250.0, 300.0, today)
        t.student.food("Soup", Meal.LUNCH, 400.0, 350.0, today)
        exchange(t)
        val edits = t.coach.p2.edits
        // The Undo on the coach's phone: the change was only staged, so nothing goes anywhere.
        val undone = assertNotNull(edits.delete(t.studentId, listOf(t.line(today, "Soup").entry)))
        assertEquals(listOf("Porridge"), assertNotNull(edits.day(t.studentId, today)).lines.map { it.entry.description })
        edits.cancel(undone)
        edits.send(undone)
        assertEquals(2, assertNotNull(edits.day(t.studentId, today)).lines.size)
        assertTrue(relay.mailbox.isEmpty())
        assertTrue(t.coach.sentRows().isEmpty())

        val staged = assertNotNull(edits.delete(t.studentId, listOf(t.line(today, "Soup").entry)))
        edits.send(staged)
        exchange(t)
        assertEquals(listOf("Porridge"), t.student.names(today))
        assertEquals(listOf("Porridge"), assertNotNull(edits.day(t.studentId, today)).lines.map { it.entry.description })
        assertEquals(300.0, assertNotNull(edits.day(t.studentId, today)).day.kcal)
    }

    @Test
    fun aStagedChangeNobodySentGoesByItself() = runTest {
        val t = connected()
        t.student.food("Porridge", Meal.BREAKFAST, 250.0, 300.0, today)
        exchange(t)
        // The app closed while the Undo was on screen.
        assertNotNull(t.coach.p2.edits.delete(t.studentId, listOf(t.line(today, "Porridge").entry)))
        t.coach.p2.sync.poll()
        assertTrue(relay.mailbox.none { it.to == t.studentId }, "the Undo may still come")
        clock.advance(2.minutes)
        t.coach.p2.sync.poll()
        exchange(t)
        assertTrue(t.student.names(today).isEmpty())
        // The emptied day arrives as an empty day: nothing left of it on the coach's phone.
        assertNull(t.coach.p2.edits.day(t.studentId, today))
    }

    // every reason an operation is skipped ----------------------------------------------------------------------

    @Test
    fun anEntryThatIsGoneIsSkipped() = runTest {
        val t = connected()
        val porridge = t.student.food("Porridge", Meal.BREAKFAST, 250.0, 300.0, today)
        val soup = t.student.food("Soup", Meal.LUNCH, 400.0, 350.0, today)
        exchange(t)
        val edits = t.coach.p2.edits
        val change = assertNotNull(edits.save(t.studentId, t.line(today, "Porridge").entry, EntryEdit(amount = EntryEdit.Amount(100.0))))
        val delete = assertNotNull(edits.delete(t.studentId, listOf(t.line(today, "Soup").entry)))
        // Meanwhile the student deleted both.
        t.student.diary.delete(porridge.id)
        t.student.diary.delete(soup.id)
        edits.send(change)
        edits.send(delete)
        exchange(t)
        assertTrue(t.student.names(today).isEmpty())
        assertTrue(t.student.p2.edits.banners(today).isEmpty(), "nothing was applied: nothing to say")
        // The student's day says they are gone, and each skipped operation says why. An entry never there counts the same.
        t.rawEdit(EditOp(EditOp.DELETE, newUuid()))
        exchange(t)
        val rows = t.coach.sentRows()
        assertEquals(listOf("skipped", "skipped"), rows.map { it.state })
        assertEquals(setOf(EditOutcome.ENTRY_GONE), rows.map { it.reason }.toSet())
    }

    @Test
    fun aDayTooFarAwayAndNonsenseAreSkipped() = runTest {
        val t = connected()
        val porridge = t.student.food("Porridge", Meal.BREAKFAST, 250.0, 300.0, today)
        val old = t.student.food("Old soup", Meal.LUNCH, 400.0, 350.0, today.minus(40, DateTimeUnit.DAY))
        exchange(t)
        val batch = newUuid()
        fun add(date: LocalDate, id: String = newUuid(), name: String? = "Cake", grams: Double? = 100.0, kcal: Double? = 400.0, meal: String = "lunch") =
            EditOp(EditOp.ADD, id, date = date.toString(), meal = meal, name = name, grams = grams, kcal = kcal)
        val ops = listOf(
            add(today.plus(DiaryService.MAX_DAYS + 1, DateTimeUnit.DAY)) to EditOutcome.DATE_TOO_FAR,
            add(today.minus(SharedDays.DAYS_BACK + 1, DateTimeUnit.DAY)) to EditOutcome.DATE_TOO_FAR,
            EditOp(EditOp.DELETE, old.uid) to EditOutcome.DATE_TOO_FAR,
            EditOp(EditOp.CHANGE, old.uid, grams = 10.0, set = listOf(EditOp.SET_GRAMS)) to EditOutcome.DATE_TOO_FAR,
            add(today, id = "not-a-uuid") to EditOutcome.INVALID,
            add(today, id = porridge.uid) to EditOutcome.INVALID,
            add(today, name = "  ") to EditOutcome.INVALID,
            add(today, grams = -5.0) to EditOutcome.INVALID,
            add(today, kcal = Double.MAX_VALUE) to EditOutcome.INVALID,
            add(today, meal = "brunch") to EditOutcome.INVALID,
            EditOp(EditOp.ADD, newUuid(), date = "tomorrow", meal = "lunch", name = "Cake") to EditOutcome.INVALID,
            EditOp(EditOp.CHANGE, porridge.uid, set = listOf("colour")) to EditOutcome.INVALID,
            EditOp(EditOp.CHANGE, porridge.uid, grams = 0.0, set = listOf(EditOp.SET_GRAMS)) to EditOutcome.INVALID,
            EditOp("rename", porridge.uid) to EditOutcome.INVALID,
            // The edges of what is allowed are allowed.
            add(today.plus(DiaryService.MAX_DAYS, DateTimeUnit.DAY), name = "Far cake") to null,
            add(today.minus(SharedDays.DAYS_BACK, DateTimeUnit.DAY), name = "Past cake") to null,
        )
        // Sent through the coach's own table, so that the answers land on rows.
        val q = t.coach.database.p2Queries
        val now = clock.now().toEpochMilliseconds()
        ops.forEachIndexed { i, (op, _) ->
            q.insertEditSent(t.studentId, batch, i.toLong(), op.op.takeIf { it in setOf("add", "change", "delete") } ?: "change", op.id, today.toString(), "{}", null, op.name, null, null, null, null, null, now, now, null)
        }
        q.editsSentOfBatch(batch).executeAsList().forEachIndexed { i, row -> q.setEditSentPlace(1, i.toLong(), now, row.id) }
        t.rawEdit(*ops.map { it.first }.toTypedArray(), batch = batch)
        t.student.p2.sync.poll()
        t.coach.p2.sync.poll()

        // The skipped ones stay, each with its reason; the two that were applied are in the days that came back.
        val rows = q.editsSentOfBatch(batch).executeAsList()
        assertEquals(ops.mapNotNull { it.second }, rows.map { it.reason })
        assertTrue(rows.all { it.state == "skipped" })
        assertEquals(listOf("Porridge"), t.student.names(today))
        assertEquals(250.0, t.student.diary.day(today).single().grams)
        assertEquals(listOf("Far cake"), t.student.names(today.plus(DiaryService.MAX_DAYS, DateTimeUnit.DAY)))
        assertEquals(listOf("Past cake"), t.student.names(today.minus(SharedDays.DAYS_BACK, DateTimeUnit.DAY)))
    }

    @Test
    fun aMessageThatIsNotABatchIsDropped() = runTest {
        val t = connected()
        t.student.food("Porridge", Meal.BREAKFAST, 250.0, 300.0, today)
        exchange(t)
        val many = (0..DiaryEditBody.MAX_OPS).map { EditOp(EditOp.ADD, newUuid(), date = today.toString(), meal = "lunch", name = "Cake $it", kcal = 1.0) }
        t.rawEdit(*many.toTypedArray())
        t.rawEdit(EditOp(EditOp.DELETE, newUuid()), batch = "x")
        val report = t.student.p2.sync.poll()
        assertEquals(2, report.dropped)
        assertEquals(listOf("Porridge"), t.student.names(today))
        assertTrue(relay.mailbox.none { it.to == t.coachId }, "no answer to a message that is not one")
    }

    // days ahead, big batches, several students -----------------------------------------------------------------

    @Test
    fun aTemplateOverManyDaysGoesInPartsAndReplaces() = runTest {
        val t = connected()
        val mondays = (0 until 26).map { LocalDate(2026, 12, 21).plus(it * 7, DateTimeUnit.DAY) }
        t.student.food("Old plan", Meal.BREAKFAST, 100.0, 100.0, mondays[0])
        exchange(t)
        val edits = t.coach.p2.edits
        // The coach sees the student's day ahead, so "replace" knows what to remove.
        assertEquals("Old plan", t.line(mondays[0], "Old plan").entry.description)
        val template = (1..5).map { food("Dish $it", Meal.entries[it % 4], 100.0 * it, 150.0) }
        val byDay = mondays.associateWith { template }
        assertEquals(P2Edits.Preview(days = 26, entries = 130, tooMany = false, busyDays = 1), edits.preview(listOf(t.studentId), byDay))

        val staged = assertNotNull(edits.write(listOf(t.studentId), byDay, replace = true))
        assertEquals(131, staged.operations)
        assertEquals(26, staged.days)
        edits.send(staged)
        // 131 operations: two messages, each answered on its own.
        assertEquals(2, relay.mailbox.count { it.to == t.studentId })
        assertEquals(1, edits.sent().single().waiting.size)
        exchange(t)

        for (monday in mondays) assertEquals(template.map { it.description }.toSet(), t.student.names(monday).toSet())
        assertTrue(t.student.diary.day(mondays[25]).all { it.author == t.coachId && it.addedBy == t.coachId })
        // The student: one banner on each of the days, and its Undo is for the whole of it.
        val banner = t.student.p2.edits.banners(mondays[3]).single()
        assertEquals(P2Edits.Banner(t.coachId, "Maria", entries = 5, allEntries = 131, allDays = 26), banner)
        assertEquals(6, t.student.p2.edits.banners(mondays[0]).single().entries, "five added and the one that was replaced")
        // The coach: everything arrived and shows as the student's days.
        val sent = edits.sent().single()
        assertEquals(1, sent.done)
        assertTrue(sent.waiting.isEmpty() && sent.refused.isEmpty())
        assertEquals(26, sent.days)
        assertTrue(t.coach.sentRows().isEmpty())
        assertEquals(5, assertNotNull(edits.day(t.studentId, mondays[25])).lines.size)
        edits.dismiss(sent)
        assertTrue(edits.sent().isEmpty())

        // More than a year of days at once is refused.
        val tooMany = (0..DiaryService.MAX_DAYS).associate { today.plus(it, DateTimeUnit.DAY) to template }
        assertTrue(edits.preview(listOf(t.studentId), tooMany).tooMany)
        assertNull(edits.write(listOf(t.studentId), tooMany, replace = false))
    }

    @Test
    fun aCopyGoesToEveryStudentWhoAllowsIt() = runTest {
        val coach = coach()
        val anna = student(coach, "Anna", AccessLevel.FULL, edit = true)
        val boris = student(coach, "Boris", AccessLevel.FULL, edit = true)
        val vera = student(coach, "Vera", AccessLevel.FULL, edit = false)
        val ids = listOf(anna, boris, vera).map { it.p2.identity.state()!!.deviceId }
        listOf(anna, boris, vera).forEach { it.p2.sync.poll() }
        coach.p2.sync.poll()

        val day = listOf(food("Porridge", Meal.BREAKFAST, 250.0, 300.0), food("Soup", Meal.LUNCH, 400.0, 350.0))
        // Nobody has anything on that day yet. Then Boris logs something there: the preview says a day is taken, for
        // one student and for several, so "replace" is never chosen blind.
        assertEquals(P2Edits.Preview(days = 1, entries = 2, tooMany = false, busyDays = 0), coach.p2.edits.preview(ids, mapOf(tomorrow to day)))
        boris.food("Tea", Meal.SNACK, 200.0, 2.0, tomorrow)
        boris.p2.sync.poll()
        coach.p2.sync.poll()
        assertEquals(1, coach.p2.edits.preview(ids, mapOf(tomorrow to day)).busyDays)
        assertEquals(0, coach.p2.edits.preview(ids.take(1), mapOf(tomorrow to day)).busyDays)
        assertEquals(1, coach.p2.edits.preview(ids.subList(1, 2), mapOf(tomorrow to day)).busyDays)
        val staged = assertNotNull(coach.p2.edits.write(ids, mapOf(tomorrow to day), replace = false))
        assertEquals(2, staged.students)
        assertEquals(listOf("Vera"), staged.refused)
        coach.p2.edits.send(staged)
        // One message for each student; only Anna's phone has fetched its one.
        anna.p2.sync.poll()
        coach.p2.sync.poll()
        val sent = coach.p2.edits.sent().single()
        assertEquals(1, sent.done)
        assertEquals(listOf("Boris"), sent.waiting)
        assertEquals(listOf("Porridge", "Soup"), anna.names(tomorrow))
        assertEquals(listOf("Tea"), boris.names(tomorrow))

        boris.p2.sync.poll()
        coach.p2.sync.poll()
        assertEquals(2, coach.p2.edits.sent().single().done)
        // Added to what Boris had: nothing was replaced.
        assertEquals(setOf("Porridge", "Soup", "Tea"), boris.names(tomorrow).toSet())
        assertTrue(vera.names(tomorrow).isEmpty())
    }

    @Test
    fun theCoachsOwnEntriesMealsDaysAndWeeksGoToAStudent() = runTest {
        val t = connected()
        exchange(t)
        val monday = LocalDate(2026, 12, 14)
        val porridge = t.coach.food("Porridge", Meal.BREAKFAST, 250.0, 300.0, monday)
        t.coach.food("Soup", Meal.LUNCH, 400.0, 350.0, monday)
        t.coach.food("Pie", Meal.DINNER, 200.0, 500.0, monday.plus(2, DateTimeUnit.DAY))
        val edits = t.coach.p2.edits
        assertNull(edits.own(P2Edits.Own.Day(monday.plus(1, DateTimeUnit.DAY))), "an empty day is nothing to copy")
        assertNull(edits.source(emptyList()))

        // One entry and one meal to tomorrow, the day to the day after, the week onto next week.
        val next = monday.plus(7, DateTimeUnit.DAY)
        val copies = listOf(
            assertNotNull(edits.own(P2Edits.Own.Entries(monday, setOf(porridge.id)))) to listOf(tomorrow),
            assertNotNull(edits.own(P2Edits.Own.MealOf(monday, Meal.LUNCH))) to listOf(tomorrow),
            assertNotNull(edits.own(P2Edits.Own.Day(monday))) to listOf(tomorrow.plus(1, DateTimeUnit.DAY)),
            assertNotNull(edits.own(P2Edits.Own.Week(monday))) to listOf(next),
        )
        for ((source, targets) in copies) {
            edits.send(assertNotNull(edits.write(listOf(t.studentId), edits.plan(source, targets), replace = false)))
        }
        exchange(t)
        assertEquals(listOf("Porridge", "Soup"), t.student.names(tomorrow))
        assertEquals(listOf("Porridge", "Soup"), t.student.names(tomorrow.plus(1, DateTimeUnit.DAY)))
        assertEquals(listOf("Porridge", "Soup"), t.student.names(next))
        assertEquals(listOf("Pie"), t.student.names(next.plus(2, DateTimeUnit.DAY)), "each day of the week on its weekday")
        assertTrue(t.student.names(next.plus(1, DateTimeUnit.DAY)).isEmpty())
        val copied = t.student.diary.day(tomorrow).first()
        assertEquals(listOf(250.0, 300.0), listOf(copied.grams, copied.kcal))
        assertNull(copied.foodId, "a snapshot: nothing of the coach's own foods")
        assertEquals(t.coachId, copied.addedBy)
        // The coach's own diary is as it was.
        assertEquals(listOf("Porridge", "Soup"), t.coach.names(monday))
        assertTrue(t.coach.names(tomorrow).isEmpty())
    }

    @Test
    fun daysAheadGoOnlyToACoachWhoMayEdit() = runTest {
        val t = connected(edit = false)
        t.student.food("Porridge", Meal.BREAKFAST, 250.0, 300.0, today)
        t.student.food("Planned", Meal.LUNCH, 100.0, 100.0, tomorrow)
        exchange(t)
        assertNull(t.coach.p2.days.day(t.studentId, tomorrow))
        assertNull(assertNotNull(t.coach.p2.days.day(t.studentId, today)).items!!.single().id)

        t.student.p2.sharing.changeAccess(AccessLevel.FULL, recipes = false, edit = true)
        exchange(t)
        assertEquals("Planned", assertNotNull(t.coach.p2.days.day(t.studentId, tomorrow)).items!!.single().name)
        assertEquals(today, t.coach.p2.days.lastDayWithEntries(t.studentId), "a day ahead is not the last day logged")
        // A day ahead that is emptied goes as an empty day.
        t.student.diary.delete(t.student.diary.day(tomorrow).single().id)
        t.student.food("Planned later", Meal.LUNCH, 100.0, 100.0, tomorrow.plus(5, DateTimeUnit.DAY))
        exchange(t)
        assertNull(t.coach.p2.days.day(t.studentId, tomorrow))
        assertNotNull(t.coach.p2.days.day(t.studentId, tomorrow.plus(5, DateTimeUnit.DAY)))

        // Without the permission the days ahead are gone from the coach's phone, and the names with them.
        t.student.p2.sharing.changeAccess(AccessLevel.FULL, recipes = false, edit = false)
        exchange(t)
        assertNull(t.coach.p2.days.day(t.studentId, tomorrow.plus(5, DateTimeUnit.DAY)))
        assertNull(assertNotNull(t.coach.p2.days.day(t.studentId, today)).items!!.single().id)
    }

    // the student's side --------------------------------------------------------------------------------------------

    @Test
    fun theStudentSeesWhoChangedWhatAndTakesItBack() = runTest {
        val t = connected()
        val porridge = t.student.food("Porridge", Meal.BREAKFAST, 250.0, 300.0, today)
        val soup = t.student.food("Soup", Meal.LUNCH, 400.0, 350.0, today)
        val tea = t.student.food("Tea", Meal.SNACK, 200.0, 2.0, today)
        exchange(t)
        val cake = newUuid()
        val pie = newUuid()
        // One batch: two entries added, one changed, one deleted, one changed twice.
        t.rawEdit(
            EditOp(EditOp.ADD, cake, date = today.toString(), meal = "snack", name = "Cake", grams = 100.0, kcal = 400.0),
            EditOp(EditOp.ADD, pie, date = today.toString(), meal = "dinner", name = "Pie", grams = 200.0, kcal = 500.0),
            EditOp(EditOp.CHANGE, porridge.uid, grams = 100.0, set = listOf(EditOp.SET_GRAMS)),
            EditOp(EditOp.DELETE, soup.uid),
            EditOp(EditOp.CHANGE, tea.uid, grams = 400.0, set = listOf(EditOp.SET_GRAMS)),
            EditOp(EditOp.CHANGE, tea.uid, kcal = 9.0, set = listOf(EditOp.SET_VALUES)),
        )
        exchange(t)
        val edits = t.student.p2.edits
        assertEquals(mapOf(t.coachId to "Maria"), edits.authors())
        assertEquals(P2Edits.Banner(t.coachId, "Maria", entries = 5, allEntries = 5, allDays = 1), edits.banners(today).single())
        assertEquals(setOf("Porridge", "Tea", "Cake", "Pie"), t.student.names(today).toSet())
        val byUid = t.student.diary.day(today).associateBy { it.uid }
        assertEquals(t.coachId, byUid.getValue(cake).addedBy)
        assertNull(byUid.getValue(porridge.uid).addedBy)
        assertEquals(t.coachId, byUid.getValue(porridge.uid).author)

        // The student makes the pie its own (another amount): it is not the coach's any more.
        t.student.diary.edit(byUid.getValue(pie).id, EntryEdit(amount = EntryEdit.Amount(50.0)))
        assertNull(t.student.diary.byUid(pie)!!.first.author)
        assertEquals(t.coachId, t.student.diary.byUid(pie)!!.first.addedBy)

        val undone = edits.undo(t.coachId, today)
        assertEquals(P2Edits.Undone(entries = 4, days = 1), undone)
        val after = t.student.diary.day(today).associateBy { it.description }
        assertEquals(setOf("Porridge", "Soup", "Tea", "Pie"), after.keys)
        assertEquals(listOf(250.0, 300.0), listOf(after.getValue("Porridge").grams, after.getValue("Porridge").kcal))
        assertNull(after.getValue("Porridge").author)
        assertEquals(listOf(200.0, 2.0), listOf(after.getValue("Tea").grams, after.getValue("Tea").kcal))
        assertEquals(50.0, after.getValue("Pie").grams, "what the student changed since stays as it is")
        assertEquals(soup.uid, after.getValue("Soup").uid)
        assertTrue(edits.banners(today).isEmpty())
        // Undo twice is nothing.
        assertEquals(P2Edits.Undone(0, 0), edits.undo(t.coachId, today))

        // The coach's phone gets the day as it is now.
        exchange(t)
        assertEquals(setOf("Porridge", "Soup", "Tea", "Pie"), assertNotNull(t.coach.p2.edits.day(t.studentId, today)).lines.map { it.entry.description }.toSet())
    }

    @Test
    fun closingTheBannerKeepsTheChanges() = runTest {
        val t = connected()
        t.student.food("Porridge", Meal.BREAKFAST, 250.0, 300.0, today)
        exchange(t)
        val staged = assertNotNull(t.coach.p2.edits.save(t.studentId, t.line(today, "Porridge").entry, EntryEdit(amount = EntryEdit.Amount(100.0))))
        t.coach.p2.edits.send(staged)
        exchange(t)
        assertEquals(1, t.student.p2.edits.banners(today).single().entries)
        t.student.p2.edits.dismissBanner(t.coachId, today)
        assertTrue(t.student.p2.edits.banners(today).isEmpty())
        assertEquals(100.0, t.student.diary.day(today).single().grams)
        assertEquals(t.coachId, t.student.diary.day(today).single().author)
        // The student's own change of the amount makes the entry its own again.
        t.student.diary.changeGrams(t.student.diary.day(today).single().id, 120.0)
        assertNull(t.student.diary.day(today).single().author)
    }

    @Test
    fun offlineOnlyModeHoldsTheCoachsChangesUntilThePhoneIsOnlineAgain() = runTest {
        val t = connected()
        t.student.food("Porridge", Meal.BREAKFAST, 250.0, 300.0, today)
        exchange(t)
        t.student.setFoodMode(FoodMode.OFFLINE_ONLY)
        val staged = assertNotNull(t.coach.p2.edits.delete(t.studentId, listOf(t.line(today, "Porridge").entry)))
        t.coach.p2.edits.send(staged)
        assertEquals("OFFLINE_ONLY", t.student.p2.sync.poll().failure)
        assertEquals(listOf("Porridge"), t.student.names(today))
        assertTrue(assertNotNull(t.coach.p2.edits.day(t.studentId, today)).lines.isEmpty(), "the coach sees its change, still on its way")
        assertEquals(listOf("sending"), t.coach.sentRows().map { it.state })
        assertEquals(1, relay.mailbox.count { it.to == t.studentId }, "it waits on the relay")

        t.student.setFoodMode(FoodMode.ONLINE)
        exchange(t)
        assertTrue(t.student.names(today).isEmpty())
        assertEquals(1, t.student.p2.edits.banners(today).single().entries)
    }

    @Test
    fun whenSharingStopsThePermissionGoesToo() = runTest {
        val t = connected()
        t.student.food("Porridge", Meal.BREAKFAST, 250.0, 300.0, today)
        exchange(t)
        assertTrue(t.student.p2.sharing.stopSharing())
        exchange(t)
        assertFalse(t.student.p2.sharing.coach()!!.canEdit)
        assertFalse(t.coach.p2.sync.contact(t.studentId, ContactRole.STUDENT)!!.canEdit)
        // Sharing again does not bring it back by itself.
        assertTrue(t.student.p2.sharing.changeAccess(AccessLevel.FULL, recipes = false))
        exchange(t)
        assertFalse(t.coach.p2.sync.contact(t.studentId, ContactRole.STUDENT)!!.mayEdit)
    }
}
