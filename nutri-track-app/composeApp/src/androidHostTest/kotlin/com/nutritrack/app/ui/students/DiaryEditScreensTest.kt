package com.nutritrack.app.ui.students

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertTouchHeightIsEqualTo
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertTouchWidthIsEqualTo
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.unit.dp
import com.nutritrack.app.ui.coach.AcceptInviteScreen
import com.nutritrack.app.ui.coach.AcceptUi
import com.nutritrack.app.ui.coach.StudentPart
import com.nutritrack.app.ui.coach.StudentPartState
import com.nutritrack.app.ui.diary.CoachChangesBanner
import com.nutritrack.app.ui.diary.coachMark
import com.nutritrack.app.ui.theme.NutriTheme
import com.nutritrack.shared.diary.model.DiaryEntry
import com.nutritrack.shared.diary.model.Meal
import com.nutritrack.shared.p2.P2Copy
import com.nutritrack.shared.p2.P2Edits
import com.nutritrack.shared.p2.envelope.AccessLevel
import com.nutritrack.shared.p2.envelope.EditOp
import com.nutritrack.shared.p2.envelope.EditOutcome
import com.nutritrack.shared.p2.envelope.SyncedDay
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.plus
import org.junit.Rule
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant

/**
 * S5-03 part 4 on screen: the permission "Can edit my diary" where the student gives it, the student's day as a
 * coach who may edit sees it, "Which students?", what became of a copy, and on the student's phone who changed
 * what, with its Undo.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class DiaryEditScreensTest {
    @get:Rule
    val compose = createComposeRule()

    /** A Wednesday. */
    private val today = LocalDate(2026, 12, 23)

    private fun entry(
        id: Long, name: String, meal: Meal, grams: Double?, kcal: Double, uid: String = "uid-$id", author: String? = null, addedBy: String? = null,
    ) = DiaryEntry(
        id = id, localDate = today, meal = meal, foodId = null, recipeVersionId = null, savedMealId = null, description = name,
        grams = grams, kcal = kcal, protein = null, fat = null, carbs = null, source = "user", batchId = 0,
        createdAt = Instant.fromEpochMilliseconds(0), uid = uid, author = author, addedBy = addedBy,
    )

    private val oatmeal = entry(1, "Oatmeal", Meal.BREAKFAST, 250.0, 180.0)
    private val banana = entry(2, "Banana", Meal.BREAKFAST, 120.0, 200.0)
    private val soup = entry(3, "Chicken soup", Meal.LUNCH, 400.0, 240.0)
    private val notApplied = P2Edits.NotApplied(7, EditOp.DELETE, "Pie", EditOutcome.ENTRY_GONE)

    private fun editedDay() = P2Edits.EditedDay(
        day = SyncedDay(today.toString(), kcal = 620.0, protein = 31.0, fat = 12.0, carbs = 80.0, entries = 3),
        lines = listOf(P2Edits.Line(oatmeal, 0, sending = false), P2Edits.Line(banana, null, sending = true), P2Edits.Line(soup, 1, sending = false)),
        notApplied = listOf(notApplied),
        received = true,
    )

    private fun student(day: DayTab) = StudentDetailState(
        name = "Anna", status = StudentStatus.Active(AccessLevel.FULL), level = AccessLevel.FULL, since = "Dec 1", lastUpdate = "Dec 23, 9:10 AM",
        date = today, today = today, day = day, offlineOnly = false, canSend = true,
    )

    private class Taps {
        val opened = mutableListOf<DiaryEntry>()
        val deleted = mutableListOf<DiaryEntry>()
        val cleared = mutableListOf<Pair<Meal, List<DiaryEntry>>>()
        val addFood = mutableListOf<Meal>()
        val quickAdd = mutableListOf<Meal>()
        val dismissed = mutableListOf<P2Edits.NotApplied>()
        val dismissedAll = mutableListOf<List<P2Edits.NotApplied>>()
        val copied = mutableListOf<P2Copy.What>()
        var ownDay = 0
        var template = 0
        val edit = DayEditActions(
            onOpen = { opened += it }, onDelete = { deleted += it }, onClear = { meal, entries -> cleared += meal to entries },
            onAddFood = { addFood += it }, onQuickAdd = { quickAdd += it }, onDismiss = { dismissed += it }, onDismissAll = { dismissedAll += it },
            onCopyOwnDay = { ownDay++ }, onApplyTemplate = { template++ },
        )
    }

    private fun show(state: StudentDetailState): Taps {
        val taps = Taps()
        compose.setContent {
            NutriTheme {
                StudentDetailScreen(
                    state, onBack = {}, onDateChange = {}, onRemove = {}, onInviteAgain = {}, onFoodDatabases = {},
                    onCopy = { taps.copied += it }, edit = taps.edit,
                )
            }
        }
        return taps
    }

    @Test
    fun aCoachWhoMayEditChangesDeletesAndAddsOnTheStudentsDay() {
        val taps = show(student(DayTab.Editable(editedDay())))
        compose.onNodeWithText("Anna lets you edit this diary. Tap an entry to change it, or the trash icon beside it to delete it. Anna sees every change and can undo it.")
            .assertExists()
        compose.onNodeWithText("620\u00a0kcal · P\u00a031\u00a0g · F\u00a012\u00a0g · C\u00a080\u00a0g").assertExists()
        // What is on its way says so; what arrived does not.
        compose.onNodeWithText("Sending…").assertExists()

        compose.onNodeWithText("Oatmeal").performScrollTo().performClick()
        assertEquals(listOf(oatmeal), taps.opened)
        // A row has no swipe: it deletes nothing. Its bin button deletes, at one tap (the Undo is the screen's).
        compose.onNodeWithText("Chicken soup").performScrollTo().performTouchInput { swipeLeft(startX = right - 10f, endX = left + 10f, durationMillis = 300) }
        compose.waitForIdle()
        assertEquals(emptyList<DiaryEntry>(), taps.deleted)
        compose.onNodeWithContentDescription("Delete Chicken soup").performScrollTo()
            .assertTouchWidthIsEqualTo(48.dp).assertTouchHeightIsEqualTo(48.dp)
            .performClick()
        assertEquals(listOf(soup), taps.deleted)
        // Also what is still on its way can be deleted again.
        compose.onNodeWithContentDescription("Delete Banana").assertHasClickAction()

        // Nobody needs the gestures: a row has its own actions, and "Copy to my diary" only for what has arrived.
        fun actions(name: String) = compose.onNodeWithText(name).fetchSemanticsNode().config.getOrNull(SemanticsActions.CustomActions).orEmpty()
        assertEquals(listOf("Edit", "Delete", "Copy Oatmeal to my diary"), actions("Oatmeal").map { it.label })
        assertEquals(listOf("Edit", "Delete"), actions("Banana").map { it.label })
        actions("Oatmeal").last().action()
        assertEquals(listOf<P2Copy.What>(P2Copy.What.Entry(today, 0)), taps.copied)

        compose.onNodeWithText("Add to breakfast").performScrollTo().performClick()
        assertEquals(listOf(Meal.BREAKFAST), taps.addFood)
        compose.onNodeWithContentDescription("Breakfast menu").performScrollTo().performClick()
        compose.onNodeWithText("Quick add").performClick()
        assertEquals(listOf(Meal.BREAKFAST), taps.quickAdd)
        compose.onNodeWithContentDescription("Breakfast menu").performClick()
        compose.onNodeWithText("Clear this meal").performClick()
        assertEquals(listOf(Meal.BREAKFAST to listOf(oatmeal, banana)), taps.cleared)
        compose.onNodeWithContentDescription("Lunch menu").performScrollTo().performClick()
        compose.onNodeWithText("Copy Lunch to my diary").performClick()
        assertEquals(P2Copy.What.MealOf(today, Meal.LUNCH), taps.copied.last())
        // An empty meal can be added to, and has nothing to clear or to copy.
        compose.onNodeWithContentDescription("Dinner menu").performScrollTo().performClick()
        compose.onNodeWithText("Clear this meal").assertIsNotEnabled()
        compose.onNodeWithText("Copy Dinner to my diary").assertIsNotEnabled()
    }

    @Test
    fun whatTheStudentsPhoneDidNotApplyIsSaidWithItsReasonUntilItIsClosed() {
        val taps = show(student(DayTab.Editable(editedDay())))
        compose.onNodeWithText("Not applied on the phone of Anna").assertExists()
        compose.onNodeWithText("Not deleted: Pie (the entry is no longer there)").assertExists()
        compose.onNodeWithContentDescription("Close this note: Not deleted: Pie (the entry is no longer there)").performClick()
        assertEquals(listOf(notApplied), taps.dismissed)
    }

    @Test
    fun afterThePermissionIsGoneTheReadOnlyDaySaysWhatWasNotAppliedOnEveryDay() {
        // A template for seven Mondays was on its way when the student turned editing off. The coach cannot open
        // those days any more, so the day that is shown lists them all: each line with its day, five at most.
        val refused = (0 until 7).map { P2Edits.NotApplied(10L + it, EditOp.ADD, "Oats $it", EditOutcome.PERMISSION_OFF, LocalDate(2026, 12, 28).plus(DatePeriod(days = 7 * it))) }
        val taps = show(student(DayTab.Shown(SyncedDay(today.toString(), kcal = 620.0, entries = 3, items = emptyList()), totalsOnly = false, notApplied = refused)))
        compose.onNodeWithText("Not applied on the phone of Anna").assertExists()
        compose.onNodeWithText("Dec\u00a028 · Not added: Oats 0 (editing is turned off)").assertExists()
        compose.onNodeWithText("Jan\u00a025 · Not added: Oats 4 (editing is turned off)").assertExists()
        compose.onNodeWithText("Feb\u00a01 · Not added: Oats 5 (editing is turned off)").assertDoesNotExist()
        compose.onNodeWithText("And 2 more").assertExists()
        // The day cannot be edited: nothing to add to, nothing to tap.
        compose.onNodeWithText("Add to breakfast").assertDoesNotExist()
        compose.onNodeWithContentDescription("Close this note: Dec\u00a028 · Not added: Oats 0 (editing is turned off)").performClick()
        assertEquals(listOf(refused[0]), taps.dismissed)
        compose.onNodeWithText("Close all").performScrollTo().performClick()
        assertEquals(listOf(refused), taps.dismissedAll)
    }

    @Test
    fun aDaysOwnLinesHaveNoDateAndOneLineHasNoCloseAll() {
        show(student(DayTab.Editable(editedDay())))
        compose.onNodeWithText("Not deleted: Pie (the entry is no longer there)").assertExists()
        compose.onNodeWithText("Close all").assertDoesNotExist()
        compose.onNodeWithText("And", substring = true).assertDoesNotExist()
    }

    @Test
    fun everyReasonHasItsOwnWords() {
        val lines = listOf(
            P2Edits.NotApplied(1, EditOp.ADD, "Cake", EditOutcome.PERMISSION_OFF) to "Not added: Cake (editing is turned off)",
            P2Edits.NotApplied(2, EditOp.CHANGE, "Soup", EditOutcome.DATE_TOO_FAR) to "Not changed: Soup (the day is too far away)",
            P2Edits.NotApplied(3, EditOp.DELETE, null, EditOutcome.INVALID) to "Not deleted: an entry (that phone could not apply it)",
            P2Edits.NotApplied(4, EditOp.ADD, "Quick add", "a reason of a newer app") to "Not added: Quick add (that phone could not apply it)",
        )
        val shown = mutableListOf<String>()
        compose.setContent { NutriTheme { lines.forEach { shown += notAppliedText(it.first) } } }
        compose.waitForIdle()
        assertEquals(lines.map { it.second }, shown.take(lines.size))
    }

    @Test
    fun theCoachsOwnDayAndTemplatesGoInAndTheDaysAheadAreOpen() {
        val taps = show(student(DayTab.Editable(null)))
        // Nothing on the day yet: it can still be added to.
        compose.onNodeWithText("Add to breakfast").assertExists()
        compose.onNodeWithText("Copy a day from my diary").performScrollTo().performClick()
        compose.onNodeWithText("Apply a template").performScrollTo().performClick()
        assertEquals(1 to 1, taps.ownDay to taps.template)
        // Nothing has arrived, so there is nothing to copy into the coach's own diary.
        compose.onNodeWithText("Copy day to my diary").assertDoesNotExist()
        // Planning ahead: tomorrow can be opened. Without the permission the days end today.
        compose.onNodeWithContentDescription("Next day", substring = true).assertIsEnabled()
    }

    @Test
    fun withoutThePermissionTheDayIsReadOnlyAndTheAccessTabSaysWhoDecides() {
        var state by mutableStateOf(student(DayTab.Shown(SyncedDay(today.toString(), kcal = 620.0, entries = 3, items = emptyList()), totalsOnly = false)))
        compose.setContent {
            NutriTheme { StudentDetailScreen(state, onBack = {}, onDateChange = {}, onRemove = {}, onInviteAgain = {}, onFoodDatabases = {}) }
        }
        compose.onNodeWithText("Copy a day from my diary").assertDoesNotExist()
        compose.onNodeWithText("Add to breakfast").assertDoesNotExist()
        compose.onNodeWithContentDescription("Next day", substring = true).assertIsNotEnabled()
        compose.onNodeWithText("Access").performClick()
        compose.onNodeWithText("Editing the diary").assertExists()
        compose.onNodeWithText("Not allowed. Anna can turn it on in Coach and sharing.").assertExists()

        state = student(DayTab.Editable(editedDay()))
        compose.onNodeWithText("Allowed: you can add, change and delete entries").assertExists()
    }

    @Test
    fun theAcceptScreenOffersEditingUntickedAndOnlyWithTheFullDiary() {
        val asked = mutableListOf<Boolean>()
        var state by mutableStateOf(AcceptUi.Consent("Maria", "Anna", AccessLevel.TOTALS, recipes = false))
        compose.setContent {
            NutriTheme {
                AcceptInviteScreen(
                    state = state, onBack = {}, onName = {}, onLevel = {}, onRecipes = {}, onPreview = {}, onServerDetails = {},
                    onStart = {}, onRetry = {}, onFoodDatabases = {}, onEdit = { asked += it },
                )
            }
        }
        // Below the full diary it says what it needs, and cannot be ticked.
        compose.onNodeWithText("Can edit my diary").performScrollTo().assertIsOff().assertIsNotEnabled()
        compose.onNodeWithText("Needs “Full diary”.").assertExists()

        state = state.copy(level = AccessLevel.FULL)
        compose.onNodeWithText(
            "Maria can add, change and delete entries in your diary, on any day. Every change is marked with the name Maria. " +
                "You can undo it, and you can turn this off at any time.",
        ).assertExists()
        // Never ticked for the user.
        compose.onNodeWithText("Can edit my diary").assertIsOff().assertIsEnabled().performClick()
        assertEquals(listOf(true), asked)
        state = state.copy(edit = true)
        compose.onNodeWithText("Can edit my diary").assertIsOn()
    }

    @Test
    fun coachAndSharingAsksBeforeTurningEditingOnAndTurnsItOffAtOnce() {
        val asked = mutableListOf<Boolean>()
        var state by mutableStateOf(
            StudentPartState(
                coachName = "Maria", since = "Dec 1", level = AccessLevel.FULL, recipes = false, stoppedOn = null, goneOn = null,
                lastSent = "Dec 23", offlineOnly = false,
            ),
        )
        compose.setContent {
            NutriTheme {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    StudentPart(state, onChange = {}, onStop = {}, onLeave = {}, onFoodDatabases = {}, onEdit = { asked += it })
                }
            }
        }
        compose.onNodeWithText("Can edit my diary").performScrollTo().assertIsOff().performClick()
        // Nothing is given before the question is answered.
        assertTrue(asked.isEmpty())
        compose.onNodeWithText("Let Maria edit your diary?").assertExists()
        compose.onNodeWithText("Allow").performClick()
        assertEquals(listOf(true), asked)

        state = state.copy(canEdit = true)
        compose.onNodeWithText("Can edit my diary").assertIsOn().performClick()
        assertEquals(listOf(true, false), asked)
        compose.onNodeWithText("Let Maria edit your diary?").assertDoesNotExist()

        // With less than the full diary it cannot be on, whatever was stored.
        state = state.copy(level = AccessLevel.TOTALS)
        compose.onNodeWithText("Can edit my diary").assertIsOff().assertIsNotEnabled()
        compose.onNodeWithText("Needs “Full diary”.").assertExists()
    }

    @Test
    fun whichStudentsTicksOnlyThoseWhoAllowEditingAndSearchesByName() {
        val toggled = mutableListOf<String>()
        var next = 0
        var chosen by mutableStateOf(emptySet<String>())
        val rows = listOf(PickRow("a", "Anna", true), PickRow("b", "Boris", true), PickRow("v", "Vera", false))
        compose.setContent {
            NutriTheme { StudentsPickScreen(rows, chosen, onToggle = { toggled += it }, onNext = { next++ }, onBack = {}) }
        }
        compose.onNodeWithText("Which students?").assertExists()
        compose.onNodeWithText("Chosen: 0\u00a0students").assertExists()
        compose.onNodeWithText("Next").assertIsNotEnabled()
        // Shown, and cannot be chosen.
        compose.onNodeWithText("Vera hasn’t allowed editing").assertExists()
        compose.onNodeWithText("Vera").assertIsNotEnabled()
        compose.onNodeWithText("Anna").assertIsOff().performClick()
        assertEquals(listOf("a"), toggled)

        chosen = setOf("a")
        compose.onNodeWithText("Anna").assertIsOn()
        compose.onNodeWithText("Chosen: 1\u00a0student").assertExists()
        compose.onNodeWithText("Next").assertIsEnabled().performClick()
        assertEquals(1, next)

        compose.onNodeWithText("Search students").performTextInput("bo")
        compose.onNodeWithText("Boris").assertExists()
        compose.onNodeWithText("Anna").assertDoesNotExist()
        compose.onNodeWithText("bo").performTextClearance()
        compose.onNodeWithText("Search students").performTextInput("zz")
        compose.onNodeWithText("No student matches.").assertExists()
    }

    @Test
    fun whatBecameOfACopySaysWhoIsStillWaitedFor() {
        val closed = mutableListOf<String>()
        val sent = listOf(
            P2Edits.Sent("g1", 2, days = 1, done = 2, waiting = listOf("Anna"), refused = emptyList()),
            P2Edits.Sent("g2", 1, days = 4, done = 1, waiting = listOf("Anna", "Boris"), refused = listOf("Vera")),
            P2Edits.Sent("g3", 0, days = 1, done = 1, waiting = emptyList(), refused = emptyList()),
        )
        compose.setContent { NutriTheme { SentCards(sent, onClose = { closed += it.groupId }) } }
        compose.onNodeWithText("Copied to 3\u00a0students · waiting for the phone of Anna").assertExists()
        compose.onNodeWithText("Copied to 4\u00a0students · 2 waiting for their phones · not applied for Vera").assertExists()
        compose.onNodeWithText("Copied to 1\u00a0student").assertExists()
        compose.onNodeWithContentDescription("Close this note: Copied to 1\u00a0student").performClick()
        assertEquals(listOf("g3"), closed)
    }

    @Test
    fun theStudentsDaySaysWhoChangedItAndUndoAsksWhenOtherDaysGoToo() {
        var undone = 0
        var closed = 0
        var banner by mutableStateOf(P2Edits.Banner("c", "Maria", entries = 3, allEntries = 3, allDays = 1))
        var isToday by mutableStateOf(true)
        compose.setContent {
            NutriTheme { CoachChangesBanner(banner, isToday, onUndo = { undone++ }, onClose = { closed++ }) }
        }
        compose.onNodeWithText("Maria changed 3\u00a0entries today").assertExists()
        compose.onNodeWithText("Undo changes by Maria").performClick()
        assertEquals(1, undone)
        compose.onNodeWithContentDescription("Keep the changes and close this note").performClick()
        assertEquals(1, closed)

        // A template over 26 days: the changes of all those days go together, so Undo says so first.
        banner = P2Edits.Banner("c", "Maria", entries = 5, allEntries = 130, allDays = 26)
        isToday = false
        compose.onNodeWithText("Maria changed 5\u00a0entries on this day").assertExists()
        compose.onNodeWithText("Undo changes by Maria").performClick()
        assertEquals(1, undone)
        compose.onNodeWithText("Undo changes by Maria?").assertExists()
        compose.onNodeWithText("130\u00a0entries on 26\u00a0days", substring = true).assertExists()
        compose.onNodeWithText("Undo all").performClick()
        assertEquals(2, undone)

        // A coach who is no longer a contact has no name here.
        banner = P2Edits.Banner("x", null, entries = 1, allEntries = 1, allDays = 1)
        compose.onNodeWithText("Your coach changed 1\u00a0entry on this day").assertExists()
        compose.onNodeWithText("Undo changes by your coach").assertExists()
    }

    @Test
    fun anEntrySaysWhoAddedOrChangedItUntilTheUserChangesIt() {
        val authors = mapOf("c" to "Maria")
        val marks = mutableListOf<String?>()
        compose.setContent {
            NutriTheme {
                marks += coachMark(entry(1, "Cake", Meal.SNACK, 100.0, 400.0, author = "c", addedBy = "c"), authors)
                marks += coachMark(entry(2, "Soup", Meal.LUNCH, 300.0, 200.0, author = "c"), authors)
                // Added by the coach, changed by the user since: the user's own.
                marks += coachMark(entry(3, "Pie", Meal.DINNER, 200.0, 500.0, addedBy = "c"), authors)
                marks += coachMark(entry(4, "Tea", Meal.SNACK, 200.0, 2.0), authors)
                marks += coachMark(entry(5, "Rice", Meal.LUNCH, 150.0, 195.0, author = "gone", addedBy = "gone"), authors)
            }
        }
        compose.waitForIdle()
        assertEquals(listOf("Added by Maria", "Changed by Maria", null, null, "Added by your coach"), marks.take(5))
    }

    @Test
    fun whatGoesToStudentsSurvivesTheRouteAndAStrangeRouteCopiesNothing() {
        for (what in listOf(
            P2Edits.Own.Entries(today, setOf(4L, 9L)), P2Edits.Own.MealOf(today, Meal.DINNER), P2Edits.Own.Day(today),
            P2Edits.Own.Week(LocalDate(2026, 12, 20)),
        )) {
            assertEquals(ToStudentsSource.Own(what), ToStudentsSource.of(ToStudentsSource.route(what)))
        }
        assertNull(ToStudentsSource.of(DiaryToStudents("meal", today.toString(), "brunch")))
        assertNull(ToStudentsSource.of(DiaryToStudents("month", today.toString())))
        assertNull(ToStudentsSource.of(DiaryToStudents("day", "yesterday")))
    }
}
