package com.nutritrack.app.ui.format

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlinx.datetime.plus
import kotlin.test.Test
import kotlin.test.assertEquals

class DateFormatterTest {
    private val en = DateFormatter(FormatConventions.EN)
    private val ru = DateFormatter(FormatConventions.RU)
    private val dec5 = LocalDate(2026, 12, 5) // a Saturday
    private val may9 = LocalDate(2027, 5, 9)

    @Test
    fun shortDate() {
        assertEquals("Dec 5", en.shortDate(dec5))
        assertEquals("5 дек.", ru.shortDate(dec5))
        assertEquals("May 9", en.shortDate(may9))
        assertEquals("9 мая", ru.shortDate(may9))
    }

    @Test
    fun longDateUsesTheGenitiveInRussian() {
        assertEquals("December 5", en.longDate(dec5))
        assertEquals("5 декабря", ru.longDate(dec5))
        assertEquals("December 5, 2026", en.longDateWithYear(dec5))
        assertEquals("5 декабря 2026 г.", ru.longDateWithYear(dec5))
    }

    @Test
    fun monthHeaderUsesTheNominativeInRussian() {
        assertEquals("December 2026", en.monthHeader(dec5))
        assertEquals("Декабрь 2026", ru.monthHeader(dec5))
        assertEquals("Май 2027", ru.monthHeader(may9))
    }

    @Test
    fun weekdays() {
        assertEquals("Sat", en.weekdayShort(dec5))
        assertEquals("сб", ru.weekdayShort(dec5))
        assertEquals("Sun", en.weekdayShort(DayOfWeek.SUNDAY))
        assertEquals("вс", ru.weekdayShort(DayOfWeek.SUNDAY))
    }

    @Test
    fun weekStartsOnSundayInEnglishAndMondayInRussian() {
        assertEquals(listOf("Sun", "Mon", "Tue", "Wed", "Thu", "Fri", "Sat"), en.weekDays().map(en::weekdayShort))
        assertEquals(listOf("пн", "вт", "ср", "чт", "пт", "сб", "вс"), ru.weekDays().map(ru::weekdayShort))
    }

    @Test
    fun time() {
        assertEquals("1:05 PM", en.time(LocalTime(13, 5)))
        assertEquals("13:05", ru.time(LocalTime(13, 5)))
        assertEquals("12:00 AM", en.time(LocalTime(0, 0)))
        assertEquals("12:30 PM", en.time(LocalTime(12, 30)))
        assertEquals("9:07 AM", en.time(LocalTime(9, 7)))
        assertEquals("00:00", ru.time(LocalTime(0, 0)))
        assertEquals("09:07", ru.time(LocalTime(9, 7)))
    }

    @Test
    fun the24HourSettingCanBeOverridden() {
        val en24 = DateFormatter(FormatConventions.EN.copy(uses24Hour = true))
        assertEquals("13:05", en24.time(LocalTime(13, 5)))
    }

    @Test
    fun dayTitleAndSpokenDate() {
        assertEquals("Sat, Dec\u00A05", en.dayTitle(dec5))
        assertEquals("сб, 5\u00A0дек.", ru.dayTitle(dec5))
        assertEquals("Saturday, December\u00A05", en.spokenDate(dec5))
        assertEquals("суббота, 5\u00A0декабря", ru.spokenDate(dec5))
    }

    @Test
    fun weekContainingStartsOnTheLanguagesFirstDay() {
        // Saturday, 5 December 2026: the English week is Sun 29 Nov to Sat 5 Dec,
        // the Russian one Mon 30 Nov to Sun 6 Dec.
        assertEquals((0..6).map { LocalDate(2026, 11, 29).plus(it, DateTimeUnit.DAY) }, en.weekContaining(dec5))
        assertEquals((0..6).map { LocalDate(2026, 11, 30).plus(it, DateTimeUnit.DAY) }, ru.weekContaining(dec5))
        // The first day of the week is its own week's start.
        assertEquals(LocalDate(2026, 11, 29), en.weekContaining(LocalDate(2026, 11, 29)).first())
        assertEquals(LocalDate(2026, 11, 30), ru.weekContaining(LocalDate(2026, 11, 30)).first())
        assertEquals(LocalDate(2026, 11, 30), ru.weekContaining(LocalDate(2026, 12, 6)).first())
    }
}
