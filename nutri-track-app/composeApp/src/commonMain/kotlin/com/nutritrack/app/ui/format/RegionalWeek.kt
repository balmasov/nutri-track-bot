package com.nutritrack.app.ui.format

import androidx.compose.runtime.Composable
import kotlinx.datetime.DayOfWeek

/**
 * The first day of the week from the phone's region (UX foundation 3.7): the user's own choice where the system
 * has one (Android 14+ "First day of week" in Regional preferences), otherwise the custom of the region (Sunday in
 * the US, Monday in Russia and most of Europe). Null when the platform can't tell; the app language then decides.
 */
@Composable
expect fun regionalFirstDayOfWeek(): DayOfWeek?
