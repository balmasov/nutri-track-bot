package com.nutritrack.app.ui.export

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.minus

/** The days of Export CSV, both included. A start after the end moves the other end along, so the range stays valid. */
data class ExportRange(val from: LocalDate, val to: LocalDate) {
    init {
        require(from <= to) { "$from > $to" }
    }

    fun withFrom(day: LocalDate): ExportRange = if (day > to) ExportRange(day, day) else copy(from = day)

    fun withTo(day: LocalDate): ExportRange = if (day < from) ExportRange(day, day) else copy(to = day)

    /** The quick choices above the dates. */
    enum class Preset { LAST_7_DAYS, LAST_30_DAYS, EVERYTHING }

    companion object {
        /** @param firstDay the first day with entries; null with an empty diary */
        fun of(preset: Preset, today: LocalDate, firstDay: LocalDate?): ExportRange = when (preset) {
            Preset.LAST_7_DAYS -> ExportRange(today.minus(6, DateTimeUnit.DAY), today)
            Preset.LAST_30_DAYS -> ExportRange(today.minus(29, DateTimeUnit.DAY), today)
            Preset.EVERYTHING -> ExportRange(minOf(firstDay ?: today, today), maxOf(firstDay ?: today, today))
        }

        /** The preset that gives exactly [range], so its chip shows as selected; null for a range picked by hand. */
        fun presetOf(range: ExportRange, today: LocalDate, firstDay: LocalDate?): Preset? =
            Preset.entries.firstOrNull { of(it, today, firstDay) == range }
    }
}
