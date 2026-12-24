package com.nutritrack.app.ui.templates

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.nutritrack.app.resources.Res
import com.nutritrack.app.resources.calendar_next_month
import com.nutritrack.app.resources.calendar_previous_month
import com.nutritrack.app.resources.days_chosen
import com.nutritrack.app.resources.days_count
import com.nutritrack.app.resources.days_end_until
import com.nutritrack.app.resources.days_end_weeks
import com.nutritrack.app.resources.days_existing_add
import com.nutritrack.app.resources.days_existing_replace
import com.nutritrack.app.resources.days_existing_title
import com.nutritrack.app.resources.days_from
import com.nutritrack.app.resources.days_mode_label
import com.nutritrack.app.resources.days_mode_one
import com.nutritrack.app.resources.days_mode_several
import com.nutritrack.app.resources.days_mode_weekdays
import com.nutritrack.app.resources.days_tap_calendar
import com.nutritrack.app.resources.days_until
import com.nutritrack.app.resources.days_weekdays_label
import com.nutritrack.app.resources.days_weeks_label
import com.nutritrack.app.resources.days_weeks_tap
import com.nutritrack.app.resources.days_which_weeks
import com.nutritrack.app.resources.weeks_count
import com.nutritrack.app.resources.ic_chevron_left
import com.nutritrack.app.resources.ic_chevron_right
import com.nutritrack.app.ui.components.dateTitle
import com.nutritrack.app.ui.diary.DayPickerDialog
import com.nutritrack.app.ui.format.LocalFormatters
import com.nutritrack.app.ui.text.pluralStringResource
import com.nutritrack.app.ui.text.stringResource
import com.nutritrack.app.ui.theme.tabular
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.plus
import org.jetbrains.compose.resources.painterResource

/** "26 days": the count with the word in the right form. */
@Composable
internal fun daysText(days: Int): String =
    pluralStringResource(Res.plurals.days_count, days, LocalFormatters.current.numbers.whole(days.toDouble()))

/** "2 weeks". */
@Composable
internal fun weeksText(weeks: Int): String =
    pluralStringResource(Res.plurals.weeks_count, weeks, LocalFormatters.current.numbers.whole(weeks.toDouble()))

/**
 * Chooses the days something is written to (S5-03): one day, several days tapped in a calendar, or some weekdays from
 * a date until a date or for a number of weeks; and whether the entries those days have stay ("Add to them", the
 * default) or go ("Replace them"). Used for a day template and, in part 3, for copies.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun DaysPicker(choice: DaysChoice, today: LocalDate, modifier: Modifier = Modifier) {
    val dates = LocalFormatters.current.dates
    // Which date button opened the calendar dialog.
    var picking by remember { mutableStateOf<DateField?>(null) }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(16.dp)) {
        // A week goes onto whole weeks: there is nothing else to choose between.
        if (!choice.weeksOnly) Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(stringResource(Res.string.days_mode_label), style = MaterialTheme.typography.labelLarge, modifier = Modifier.semantics { heading() })
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(
                    DaysMode.ONE to Res.string.days_mode_one,
                    DaysMode.SEVERAL to Res.string.days_mode_several,
                    DaysMode.WEEKDAYS to Res.string.days_mode_weekdays,
                ).forEach { (mode, label) ->
                    FilterChip(selected = choice.mode == mode, onClick = { choice.mode = mode }, label = { Text(stringResource(label)) })
                }
            }
        }
        when (choice.mode) {
            DaysMode.WEEKS -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(Res.string.days_which_weeks), style = MaterialTheme.typography.labelLarge, modifier = Modifier.semantics { heading() })
                MonthCalendar(
                    month = choice.month,
                    // Every day of a chosen week is marked, and any of them takes the week out again.
                    selected = choice.weekStarts.flatMapTo(HashSet()) { first -> (0 until DAYS_IN_WEEK).map { first.plus(it, DateTimeUnit.DAY) } },
                    today = today,
                    onToggle = { day -> choice.toggleWeek(dates.weekContaining(day).first()) },
                    onMonth = choice::showMonth,
                )
                Text(
                    if (choice.weekStarts.isEmpty()) stringResource(Res.string.days_weeks_tap)
                    else stringResource(Res.string.days_chosen, weeksText(choice.weekStarts.size)),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                )
            }
            DaysMode.ONE -> DateButton(choice.one, today) { picking = DateField.ONE }
            DaysMode.SEVERAL -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                MonthCalendar(
                    month = choice.month,
                    selected = choice.several,
                    today = today,
                    onToggle = choice::toggle,
                    onMonth = choice::showMonth,
                )
                Text(
                    if (choice.several.isEmpty()) stringResource(Res.string.days_tap_calendar)
                    else stringResource(Res.string.days_chosen, daysText(choice.several.size)),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                )
            }
            DaysMode.WEEKDAYS -> Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(Res.string.days_weekdays_label), style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    dates.weekDays().forEach { day ->
                        // Read as the whole word: "Monday", not "Mon".
                        val spoken = dates.weekdayLong(MONDAY_OF_A_WEEK.plus(day.ordinal, DateTimeUnit.DAY))
                        FilterChip(
                            selected = day in choice.weekdays,
                            onClick = { choice.toggle(day) },
                            label = { Text(dates.weekdayShort(day), Modifier.clearAndSetSemantics {}) },
                            modifier = Modifier.semantics { contentDescription = spoken },
                        )
                    }
                }
                Labeled(stringResource(Res.string.days_from)) { DateButton(choice.from, today) { picking = DateField.FROM } }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = !choice.untilDate,
                        onClick = { choice.untilDate = false },
                        label = { Text(stringResource(Res.string.days_end_weeks)) },
                    )
                    FilterChip(
                        selected = choice.untilDate,
                        onClick = { choice.untilDate = true },
                        label = { Text(stringResource(Res.string.days_end_until)) },
                    )
                }
                if (choice.untilDate) {
                    Labeled(stringResource(Res.string.days_until)) { DateButton(choice.until, today) { picking = DateField.UNTIL } }
                } else {
                    OutlinedTextField(
                        value = choice.weeksText,
                        onValueChange = choice::typeWeeks,
                        label = { Text(stringResource(Res.string.days_weeks_label)) },
                        singleLine = true,
                        isError = choice.weeks == null,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
                        textStyle = MaterialTheme.typography.bodyLarge.tabular,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }

        Column(Modifier.selectableGroup()) {
            Text(
                stringResource(Res.string.days_existing_title),
                style = MaterialTheme.typography.labelLarge,
                modifier = Modifier.padding(bottom = 4.dp).semantics { heading() },
            )
            ExistingOption(stringResource(Res.string.days_existing_add), selected = !choice.replace) { choice.replace = false }
            ExistingOption(stringResource(Res.string.days_existing_replace), selected = choice.replace) { choice.replace = true }
        }
    }

    picking?.let { field ->
        val initial = when (field) {
            DateField.ONE -> choice.one
            DateField.FROM -> choice.from
            DateField.UNTIL -> choice.until
        }
        DayPickerDialog(
            initial = initial,
            onPick = { date ->
                when (field) {
                    DateField.ONE -> choice.one = date
                    DateField.FROM -> choice.from = date
                    DateField.UNTIL -> choice.until = date
                }
                picking = null
            },
            onDismiss = { picking = null },
        )
    }
}

private enum class DateField { ONE, FROM, UNTIL }

/** Any Monday: the weekdays are counted from it to get their names. */
private val MONDAY_OF_A_WEEK = LocalDate(2024, 1, 1)

@Composable
private fun Labeled(label: String, content: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(label, style = MaterialTheme.typography.labelLarge)
        content()
    }
}

/** A date as a button that opens the calendar: "Today", "Tomorrow", "Mon, Dec 28". */
@Composable
private fun DateButton(date: LocalDate, today: LocalDate, onClick: () -> Unit) {
    OutlinedButton(onClick = onClick, modifier = Modifier.fillMaxWidth()) { Text(dateTitle(date, today)) }
}

@Composable
private fun ExistingOption(text: String, selected: Boolean, onSelect: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).selectable(selected = selected, role = Role.RadioButton, onClick = onSelect),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        RadioButton(selected = selected, onClick = null)
        Text(text, style = MaterialTheme.typography.bodyLarge)
    }
}

/**
 * One month as a grid in which any number of days can be marked; the arrows show the month before and after.
 * Every day is a check box that says its whole date ("Monday, December 28").
 *
 * @param month the first day of the month shown
 */
@Composable
internal fun MonthCalendar(
    month: LocalDate,
    selected: Set<LocalDate>,
    today: LocalDate,
    onToggle: (LocalDate) -> Unit,
    onMonth: (offset: Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val dates = LocalFormatters.current.dates
    Column(modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { onMonth(-1) }) {
                Icon(painterResource(Res.drawable.ic_chevron_left), contentDescription = stringResource(Res.string.calendar_previous_month))
            }
            Text(
                dates.monthHeader(month),
                style = MaterialTheme.typography.titleMedium,
                textAlign = TextAlign.Center,
                modifier = Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite },
            )
            IconButton(onClick = { onMonth(1) }) {
                Icon(painterResource(Res.drawable.ic_chevron_right), contentDescription = stringResource(Res.string.calendar_next_month))
            }
        }
        // The names of the weekdays are for the eye: every day says its own.
        Row(Modifier.fillMaxWidth().clearAndSetSemantics {}) {
            dates.weekDays().forEach { day ->
                Text(
                    dates.weekdayShort(day),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    modifier = Modifier.weight(1f),
                )
            }
        }
        monthWeeks(month, dates.weekContaining(month)).forEach { week ->
            Row(Modifier.fillMaxWidth()) {
                week.forEach { day ->
                    if (day == null) {
                        Spacer(Modifier.weight(1f))
                    } else {
                        DayCell(day, day in selected, day == today, dates.spokenDate(day), Modifier.weight(1f)) { onToggle(day) }
                    }
                }
            }
        }
    }
}

/** The weeks of [month] as rows of seven; null where a day belongs to another month. [firstWeek]: the week of its first day. */
internal fun monthWeeks(month: LocalDate, firstWeek: List<LocalDate>): List<List<LocalDate?>> {
    val weeks = ArrayList<List<LocalDate?>>()
    var week = firstWeek
    while (week.any { it.year == month.year && it.month == month.month }) {
        weeks.add(week.map { day -> day.takeIf { it.year == month.year && it.month == month.month } })
        week = week.map { it.plus(DAYS_IN_WEEK, DateTimeUnit.DAY) }
    }
    return weeks
}

private const val DAYS_IN_WEEK = 7

@Composable
private fun DayCell(day: LocalDate, selected: Boolean, isToday: Boolean, spoken: String, modifier: Modifier, onToggle: () -> Unit) {
    Box(
        modifier
            .heightIn(min = 44.dp)
            .clip(MaterialTheme.shapes.medium)
            .toggleable(value = selected, role = Role.Checkbox, onValueChange = { onToggle() })
            .semantics { contentDescription = spoken },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .defaultMinSize(minWidth = 36.dp, minHeight = 36.dp)
                .background(if (selected) MaterialTheme.colorScheme.primary else Color.Transparent, CircleShape)
                .then(if (isToday && !selected) Modifier.border(1.dp, MaterialTheme.colorScheme.outline, CircleShape) else Modifier),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                day.day.toString(),
                style = MaterialTheme.typography.bodyMedium.tabular,
                fontWeight = if (isToday) FontWeight.SemiBold else null,
                color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.clearAndSetSemantics {},
            )
        }
    }
}
