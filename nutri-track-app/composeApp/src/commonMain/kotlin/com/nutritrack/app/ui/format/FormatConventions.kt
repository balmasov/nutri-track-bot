package com.nutritrack.app.ui.format

import kotlinx.datetime.DayOfWeek

/** No-break space: between a number and its unit, and as the Russian thousands separator. */
const val NBSP: Char = ' '

/** Shown for an unknown value. An unknown nutrient is never shown as 0. */
const val UNKNOWN_VALUE: String = "–"

/**
 * How numbers, dates and times are written in one UI language (values from CLDR). The app ships two: [EN] and [RU].
 * Formats follow the language of the texts, not the device region, so a screen never mixes the two.
 */
data class FormatConventions(
    val decimalSeparator: Char,
    val groupingSeparator: Char,
    /** Twelve names for "Dec 5" / "5 дек.". */
    val monthsShort: List<String>,
    /** Twelve names as used inside a date: "December 5" / "5 декабря" (genitive in Russian). */
    val monthsInDate: List<String>,
    /** Twelve names as used alone in a header: "December 2026" / "Декабрь 2026" (nominative). */
    val monthsStandalone: List<String>,
    /** Seven short names, Monday first. */
    val weekdaysShort: List<String>,
    /** Seven full names, Monday first, as used inside a date: "Friday, December 4" / "пятница, 4 декабря". */
    val weekdaysLong: List<String>,
    val firstDayOfWeek: DayOfWeek,
    /** true: "5 дек."; false: "Dec 5". */
    val dayBeforeMonth: Boolean,
    val uses24Hour: Boolean,
    val am: String,
    val pm: String,
    /** The measure words of household portion names to translate ([portionName]); none: shown as USDA writes them. */
    val measureWords: List<MeasureWord> = emptyList(),
) {
    companion object {
        val EN = FormatConventions(
            decimalSeparator = '.',
            groupingSeparator = ',',
            monthsShort = listOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec"),
            monthsInDate = listOf(
                "January", "February", "March", "April", "May", "June",
                "July", "August", "September", "October", "November", "December",
            ),
            monthsStandalone = listOf(
                "January", "February", "March", "April", "May", "June",
                "July", "August", "September", "October", "November", "December",
            ),
            weekdaysShort = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun"),
            weekdaysLong = listOf("Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday", "Sunday"),
            firstDayOfWeek = DayOfWeek.SUNDAY,
            dayBeforeMonth = false,
            uses24Hour = false,
            am = "AM",
            pm = "PM",
        )

        val RU = FormatConventions(
            decimalSeparator = ',',
            groupingSeparator = NBSP,
            monthsShort = listOf(
                "янв.", "февр.", "мар.", "апр.", "мая", "июн.", "июл.", "авг.", "сент.", "окт.", "нояб.", "дек.",
            ),
            monthsInDate = listOf(
                "января", "февраля", "марта", "апреля", "мая", "июня",
                "июля", "августа", "сентября", "октября", "ноября", "декабря",
            ),
            monthsStandalone = listOf(
                "Январь", "Февраль", "Март", "Апрель", "Май", "Июнь",
                "Июль", "Август", "Сентябрь", "Октябрь", "Ноябрь", "Декабрь",
            ),
            weekdaysShort = listOf("пн", "вт", "ср", "чт", "пт", "сб", "вс"),
            weekdaysLong = listOf("понедельник", "вторник", "среда", "четверг", "пятница", "суббота", "воскресенье"),
            firstDayOfWeek = DayOfWeek.MONDAY,
            dayBeforeMonth = true,
            uses24Hour = true,
            am = "AM",
            pm = "PM",
            measureWords = listOf(
                MeasureWord(listOf("cup", "cups"), one = "чашка", few = "чашки", many = "чашек"),
                MeasureWord(listOf("tbsp", "tablespoon", "tablespoons"), one = "ст.${NBSP}л."),
                MeasureWord(listOf("tsp", "teaspoon", "teaspoons"), one = "ч.${NBSP}л."),
            ),
        )

        /** [tag] is the `locale_tag` string resource of the current UI language; anything unknown is English. */
        fun forLocaleTag(tag: String): FormatConventions = if (tag == "ru") RU else EN
    }
}
