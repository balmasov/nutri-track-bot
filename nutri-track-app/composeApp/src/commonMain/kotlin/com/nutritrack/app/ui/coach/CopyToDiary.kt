package com.nutritrack.app.ui.coach

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import com.nutritrack.app.core.AppCore
import com.nutritrack.app.core.LocalAppCore
import com.nutritrack.app.core.rememberDataVersion
import com.nutritrack.app.resources.Res
import com.nutritrack.app.resources.copy_confirm
import com.nutritrack.app.resources.copy_failed
import com.nutritrack.app.resources.copy_meal_of_day
import com.nutritrack.app.resources.copy_mine_title
import com.nutritrack.app.resources.days_count
import com.nutritrack.app.resources.diary_quick_add_name
import com.nutritrack.app.resources.plan_dates
import com.nutritrack.app.resources.preview_entries
import com.nutritrack.app.resources.snackbar_copied_days
import com.nutritrack.app.ui.components.UndoSnackbar
import com.nutritrack.app.ui.components.rememberUndoSnackbar
import com.nutritrack.app.ui.diary.DiaryTexts
import com.nutritrack.app.ui.format.Formatters
import com.nutritrack.app.ui.format.LocalFormatters
import com.nutritrack.app.ui.templates.ApplyDaysScreen
import com.nutritrack.app.ui.templates.DaysChoice
import com.nutritrack.app.ui.templates.DaysPreview
import com.nutritrack.app.ui.text.getPluralString
import com.nutritrack.app.ui.text.getString
import com.nutritrack.app.ui.text.stringResource
import com.nutritrack.app.ui.theme.tabular
import com.nutritrack.shared.diary.DiaryService
import com.nutritrack.shared.diary.model.Meal
import com.nutritrack.shared.p2.ContactRole
import com.nutritrack.shared.p2.P2Copy
import kotlinx.coroutines.launch
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.plus
import kotlinx.serialization.Serializable

/**
 * "Copy to my diary" from a student's day, on the coach's phone (S5-03 part 3). What is copied is named by its
 * place in the shared day, so the screen reads it again from what the phone holds.
 */
@Serializable
data class CopyFromStudent(val deviceId: String, val kind: String, val date: String, val meal: String? = null, val index: Int = 0)

/** "Copy to my diary" from the coach's own day, on a student's phone. */
@Serializable
data class CopyFromCoach(val deviceId: String, val kind: String, val date: String, val meal: String? = null, val index: Int = 0)

/** [P2Copy.What] as route arguments and back. */
internal object CopyArgs {
    private const val ENTRY = "entry"
    private const val MEAL = "meal"
    private const val DAY = "day"
    private const val WEEK = "week"

    fun kind(what: P2Copy.What): String = when (what) {
        is P2Copy.What.Entry -> ENTRY
        is P2Copy.What.MealOf -> MEAL
        is P2Copy.What.Day -> DAY
        is P2Copy.What.Week -> WEEK
    }

    fun date(what: P2Copy.What): LocalDate = when (what) {
        is P2Copy.What.Entry -> what.date
        is P2Copy.What.MealOf -> what.date
        is P2Copy.What.Day -> what.date
        is P2Copy.What.Week -> what.first
    }

    fun fromStudent(deviceId: String, what: P2Copy.What) =
        CopyFromStudent(deviceId, kind(what), date(what).toString(), (what as? P2Copy.What.MealOf)?.meal?.dbValue, (what as? P2Copy.What.Entry)?.index ?: 0)

    fun fromCoach(deviceId: String, what: P2Copy.What) =
        CopyFromCoach(deviceId, kind(what), date(what).toString(), (what as? P2Copy.What.MealOf)?.meal?.dbValue, (what as? P2Copy.What.Entry)?.index ?: 0)

    /** Null: not something this app can copy (a route written by hand, a meal it does not know). */
    fun what(kind: String, date: String, meal: String?, index: Int): P2Copy.What? {
        val day = runCatching { LocalDate.parse(date) }.getOrNull() ?: return null
        return when (kind) {
            ENTRY -> P2Copy.What.Entry(day, index)
            MEAL -> Meal.entries.firstOrNull { it.dbValue == meal }?.let { P2Copy.What.MealOf(day, it) }
            DAY -> P2Copy.What.Day(day)
            WEEK -> P2Copy.What.Week(day)
            else -> null
        }
    }
}

/** A copy written into the diary, with its Undo. Runs in the app scope: leaving the screen keeps both. */
internal class CopyActions(private val app: AppCore, private val undo: UndoSnackbar, private val format: Formatters) {
    fun copy(source: P2Copy.Source, targets: List<LocalDate>, replace: Boolean) = app.scope.launch {
        val written = app.io { p2.copies.copy(source, targets, replace) }
        if (written == null) {
            undo.inform(getString(Res.string.copy_failed))
            return@launch
        }
        app.changed()
        val days = getPluralString(Res.plurals.days_count, written.dates.size, format.numbers.whole(written.dates.size.toDouble()))
        if (undo.show(getString(Res.string.snackbar_copied_days, days))) {
            app.io { p2.copies.undo(written) }
            app.changed()
        }
    }

    fun nothing() = app.scope.launch { undo.inform(getString(Res.string.copy_failed)) }
}

private class CopyLoaded(val source: P2Copy.Source?, val today: LocalDate)

/**
 * Where a copy goes: the days picker of the day templates, with what is copied named above it. An entry, a meal or
 * a day goes to any days; a week goes onto whole weeks, each of its days on the same weekday.
 *
 * @param role the role here of the phone the days came from
 * @param onDone leaves the screen: after the copy, on Back, and when what was to be copied is no longer there
 */
@Composable
internal fun CopyToDiaryRoute(deviceId: String, role: ContactRole, what: P2Copy.What?, onDone: () -> Unit) {
    val app = LocalAppCore.current
    val format = LocalFormatters.current
    val undo = rememberUndoSnackbar()
    val version by rememberDataVersion()
    val actions = remember(app, undo, format) { CopyActions(app, undo, format) }
    val loaded by produceState<CopyLoaded?>(null, deviceId, role, what, version) {
        value = app.io { CopyLoaded(what?.let { p2.copies.source(deviceId, role, it) }, diary.today()) }
    }
    LaunchedEffect(loaded) {
        if (loaded != null && loaded?.source == null) {
            actions.nothing()
            onDone()
        }
    }
    val source = loaded?.source ?: return
    val today = loaded?.today ?: return
    what ?: return
    val choice = remember(deviceId, role, what) { DaysChoice(today, weeksOnly = source.isWeek) }
    val targets = choice.targets
    val preview by produceState<DaysPreview?>(null, targets, source, version) {
        value = targets?.let { days ->
            val p = app.io { p2.copies.preview(source, days) }
            DaysPreview(p.days, p.kcalPerDay, p.daysWithEntries, p.tooMany, entries = p.entries.takeIf { source.isWeek })
        }
    }
    ApplyDaysScreen(
        title = stringResource(Res.string.copy_mine_title),
        confirm = stringResource(Res.string.copy_confirm),
        choice = choice,
        today = today,
        // The preview of other days, still on its way out, says nothing about these.
        preview = preview.takeIf { targets != null },
        onConfirm = {
            if (targets != null) {
                actions.copy(source, targets, choice.replace)
                // The result and its Undo are said where the user came from.
                onDone()
            }
        },
        onBack = onDone,
        header = { CopyHeader(what, source) },
    )
}

/** What is being copied: its name, and how much it is. */
@Composable
internal fun CopyHeader(what: P2Copy.What, source: P2Copy.Source, modifier: Modifier = Modifier) {
    val format = LocalFormatters.current
    val dates = format.dates
    val title = when (what) {
        is P2Copy.What.Entry -> source.onlyName
            ?.let { if (it == DiaryService.QUICK_ADD_DESCRIPTION) stringResource(Res.string.diary_quick_add_name) else it }
            .orEmpty()
        is P2Copy.What.MealOf -> stringResource(Res.string.copy_meal_of_day, stringResource(DiaryTexts.mealName(what.meal)), dates.shortDate(what.date))
        is P2Copy.What.Day -> dates.dayTitle(what.date)
        is P2Copy.What.Week ->
            stringResource(Res.string.plan_dates, dates.shortDate(what.first), dates.shortDate(what.first.plus(P2Copy.DAYS_IN_WEEK - 1, DateTimeUnit.DAY)))
    }
    Column(modifier.semantics(mergeDescendants = true) {}) {
        Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
        Text(
            listOf(stringResource(Res.string.preview_entries, source.entries), format.kcalWithUnit(source.kcal)).joinToString(" · "),
            style = MaterialTheme.typography.bodyMedium.tabular,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
