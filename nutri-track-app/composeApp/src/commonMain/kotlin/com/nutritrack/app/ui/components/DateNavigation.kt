package com.nutritrack.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.nutritrack.app.resources.Res
import com.nutritrack.app.resources.date_has_entries
import com.nutritrack.app.resources.date_next_day
import com.nutritrack.app.resources.date_open_calendar
import com.nutritrack.app.resources.date_previous_day
import com.nutritrack.app.resources.date_today
import com.nutritrack.app.resources.date_tomorrow
import com.nutritrack.app.resources.date_yesterday
import com.nutritrack.app.resources.ic_chevron_left
import com.nutritrack.app.resources.ic_chevron_right
import com.nutritrack.app.ui.format.LocalFormatters
import com.nutritrack.app.ui.text.stringResource
import com.nutritrack.app.ui.theme.tabular
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import org.jetbrains.compose.resources.painterResource

/** Today, yesterday and tomorrow get a word instead of a date. */
enum class RelativeDay { YESTERDAY, TODAY, TOMORROW }

/** The word for [date] seen from [today], or null when it is further away. Pure. */
fun relativeDay(date: LocalDate, today: LocalDate): RelativeDay? = when (date) {
    today -> RelativeDay.TODAY
    today.minus(1, DateTimeUnit.DAY) -> RelativeDay.YESTERDAY
    today.plus(1, DateTimeUnit.DAY) -> RelativeDay.TOMORROW
    else -> null
}

/** "Today", "Yesterday", "Tomorrow", otherwise "Sat, Dec 5" / "сб, 5 дек.". */
@Composable
fun dateTitle(date: LocalDate, today: LocalDate): String = when (relativeDay(date, today)) {
    RelativeDay.TODAY -> stringResource(Res.string.date_today)
    RelativeDay.YESTERDAY -> stringResource(Res.string.date_yesterday)
    RelativeDay.TOMORROW -> stringResource(Res.string.date_tomorrow)
    null -> LocalFormatters.current.dates.dayTitle(date)
}

/**
 * "‹  Sat, Dec 5  ›" for a top bar's title slot (UX foundation 3.1). The arrows move one day and are labelled
 * with the day they lead to ("Previous day, Friday, December 4"); tapping the date opens the calendar. The date
 * is a polite live region, so a screen reader announces the new day after an arrow or a swipe.
 *
 * The caller owns the swipe on the day content and the calendar dialog; this only reports [onDateChange] and
 * [onOpenCalendar].
 */
@Composable
fun DateNavigationTitle(
    date: LocalDate,
    today: LocalDate,
    onDateChange: (LocalDate) -> Unit,
    onOpenCalendar: () -> Unit,
    modifier: Modifier = Modifier,
    /** The last day one can move to (a student's days end today); null: no limit. */
    lastDate: LocalDate? = null,
) {
    val dates = LocalFormatters.current.dates
    val previous = date.minus(1, DateTimeUnit.DAY)
    val next = date.plus(1, DateTimeUnit.DAY)
    val title = dateTitle(date, today)
    // "Today, Saturday, December 5": the word alone would not say which day it is.
    val spokenDate = dates.spokenDate(date)
    val spokenTitle = if (relativeDay(date, today) == null) spokenDate else "$title, $spokenDate"
    val openCalendarLabel = stringResource(Res.string.date_open_calendar)

    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = { onDateChange(previous) }) {
            Icon(
                painterResource(Res.drawable.ic_chevron_left),
                contentDescription = stringResource(Res.string.date_previous_day, dates.spokenDate(previous)),
            )
        }
        Text(
            text = title,
            modifier = Modifier
                .clip(MaterialTheme.shapes.small)
                .clickable(onClickLabel = openCalendarLabel, onClick = onOpenCalendar)
                .minimumInteractiveComponentSize()
                .padding(horizontal = 8.dp)
                .semantics {
                    contentDescription = spokenTitle
                    heading()
                    liveRegion = LiveRegionMode.Polite
                },
        )
        IconButton(onClick = { onDateChange(next) }, enabled = lastDate == null || next <= lastDate) {
            Icon(
                painterResource(Res.drawable.ic_chevron_right),
                contentDescription = stringResource(Res.string.date_next_day, dates.spokenDate(next)),
            )
        }
    }
}

/**
 * The week strip under the Diary's top bar: the week that contains [selected], starting on the language's first
 * day (Sunday in English, Monday in Russian). A dot marks the days in [daysWithEntries]; the dot is never the only
 * signal, the screen-reader text says "has entries". Tapping a day calls [onSelect].
 */
@Composable
fun WeekStrip(
    selected: LocalDate,
    today: LocalDate,
    daysWithEntries: Set<LocalDate>,
    onSelect: (LocalDate) -> Unit,
    modifier: Modifier = Modifier,
) {
    val dates = LocalFormatters.current.dates
    Row(
        modifier.fillMaxWidth().selectableGroup().padding(horizontal = 8.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        dates.weekContaining(selected).forEach { day ->
            val isSelected = day == selected
            val hasEntries = day in daysWithEntries
            val spoken = if (hasEntries) {
                stringResource(Res.string.date_has_entries, dates.spokenDate(day))
            } else {
                dates.spokenDate(day)
            }
            Column(
                Modifier
                    .weight(1f)
                    .clip(MaterialTheme.shapes.medium)
                    .selectable(selected = isSelected, role = Role.Tab, onClick = { onSelect(day) })
                    .clearAndSetSemantics {
                        contentDescription = spoken
                        this.selected = isSelected
                        role = Role.Tab
                        onClick { onSelect(day); true }
                    }
                    .padding(vertical = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    dates.weekdayShort(day),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
                Box(
                    Modifier
                        .padding(top = 2.dp)
                        .defaultMinSize(minWidth = 36.dp, minHeight = 36.dp)
                        .background(
                            if (isSelected) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent,
                            CircleShape,
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        day.day.toString(),
                        style = MaterialTheme.typography.bodyMedium.tabular,
                        fontWeight = if (day == today) FontWeight.SemiBold else null,
                        color = if (isSelected) {
                            MaterialTheme.colorScheme.onSecondaryContainer
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                    )
                }
                Box(
                    Modifier
                        .padding(top = 2.dp)
                        .size(4.dp)
                        .background(
                            if (hasEntries) MaterialTheme.colorScheme.onSurfaceVariant else Color.Transparent,
                            CircleShape,
                        ),
                )
            }
        }
    }
}

@FoundationPreviews
@Composable
private fun DateNavigationPreview() = PreviewSurface {
    val today = LocalDate(2026, 12, 5)
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        DateNavigationTitle(date = today, today = today, onDateChange = {}, onOpenCalendar = {})
        DateNavigationTitle(date = LocalDate(2026, 12, 1), today = today, onDateChange = {}, onOpenCalendar = {})
        WeekStrip(
            selected = today,
            today = today,
            daysWithEntries = setOf(LocalDate(2026, 12, 3), LocalDate(2026, 12, 4), today),
            onSelect = {},
        )
    }
}
