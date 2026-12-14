package com.nutritrack.app.ui.format

import androidx.compose.runtime.Composable
import kotlinx.datetime.DayOfWeek
import platform.Foundation.NSCalendar

/** NSCalendar follows the region and the user's choice in Settings; firstWeekday 1 is Sunday. */
@Composable
actual fun regionalFirstDayOfWeek(): DayOfWeek? = when (val day = NSCalendar.currentCalendar.firstWeekday.toInt()) {
    1 -> DayOfWeek.SUNDAY
    in 2..7 -> DayOfWeek.entries[day - 2]
    else -> null
}
