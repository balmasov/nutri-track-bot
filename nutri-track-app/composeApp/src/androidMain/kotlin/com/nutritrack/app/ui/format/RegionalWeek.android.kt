package com.nutritrack.app.ui.format

import android.app.LocaleManager
import android.content.Context
import android.content.res.Resources
import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import java.util.Locale
import android.icu.util.Calendar
import android.icu.util.ULocale
import kotlinx.datetime.DayOfWeek

@Composable
actual fun regionalFirstDayOfWeek(): DayOfWeek? {
    val context = LocalContext.current
    return remember(context) { runCatching { firstDayOf(systemLocale(context)) }.getOrNull() }
}

/**
 * The phone's own locale, not the app's: a per-app language (Android 13+) changes the app's configuration and
 * Locale.getDefault(), not the region the user lives in.
 */
private fun systemLocale(context: Context): Locale =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        context.getSystemService(LocaleManager::class.java).systemLocales[0]
    } else {
        Resources.getSystem().configuration.locales[0]
    }

private fun firstDayOf(locale: Locale): DayOfWeek? =
    // Android 14+ keeps the "First day of week" regional preference as the Unicode extension "fw".
    fromFw(locale.getUnicodeLocaleType("fw"))
        ?: fromCalendar(Calendar.getInstance(ULocale.forLocale(locale)).firstDayOfWeek)

private fun fromFw(value: String?): DayOfWeek? = when (value) {
    "mon" -> DayOfWeek.MONDAY
    "tue" -> DayOfWeek.TUESDAY
    "wed" -> DayOfWeek.WEDNESDAY
    "thu" -> DayOfWeek.THURSDAY
    "fri" -> DayOfWeek.FRIDAY
    "sat" -> DayOfWeek.SATURDAY
    "sun" -> DayOfWeek.SUNDAY
    else -> null
}

private fun fromCalendar(day: Int): DayOfWeek? = when (day) {
    Calendar.MONDAY -> DayOfWeek.MONDAY
    Calendar.TUESDAY -> DayOfWeek.TUESDAY
    Calendar.WEDNESDAY -> DayOfWeek.WEDNESDAY
    Calendar.THURSDAY -> DayOfWeek.THURSDAY
    Calendar.FRIDAY -> DayOfWeek.FRIDAY
    Calendar.SATURDAY -> DayOfWeek.SATURDAY
    Calendar.SUNDAY -> DayOfWeek.SUNDAY
    else -> null
}
