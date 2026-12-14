package com.nutritrack.app.ui.export

import com.nutritrack.app.ui.export.ExportRange.Preset
import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ExportRangeTest {
    private val today = LocalDate(2026, 12, 13)

    @Test
    fun presetsEndToday() {
        assertEquals(ExportRange(LocalDate(2026, 12, 7), today), ExportRange.of(Preset.LAST_7_DAYS, today, null))
        assertEquals(ExportRange(LocalDate(2026, 11, 14), today), ExportRange.of(Preset.LAST_30_DAYS, today, null))
        assertEquals(ExportRange(LocalDate(2026, 3, 1), today), ExportRange.of(Preset.EVERYTHING, today, LocalDate(2026, 3, 1)))
        assertEquals(ExportRange(today, today), ExportRange.of(Preset.EVERYTHING, today, null))
        // An entry logged ahead of time (tomorrow) is still in "everything".
        val tomorrow = LocalDate(2026, 12, 14)
        assertEquals(ExportRange(today, tomorrow), ExportRange.of(Preset.EVERYTHING, today, tomorrow))
    }

    @Test
    fun aStartAfterTheEndMovesTheEnd() {
        val range = ExportRange(LocalDate(2026, 12, 1), LocalDate(2026, 12, 5))
        assertEquals(ExportRange(LocalDate(2026, 12, 9), LocalDate(2026, 12, 9)), range.withFrom(LocalDate(2026, 12, 9)))
        assertEquals(ExportRange(LocalDate(2026, 11, 20), LocalDate(2026, 11, 20)), range.withTo(LocalDate(2026, 11, 20)))
        assertEquals(ExportRange(LocalDate(2026, 12, 3), LocalDate(2026, 12, 5)), range.withFrom(LocalDate(2026, 12, 3)))
    }

    @Test
    fun theSelectedChipFollowsTheRange() {
        assertEquals(Preset.LAST_7_DAYS, ExportRange.presetOf(ExportRange.of(Preset.LAST_7_DAYS, today, null), today, null))
        assertNull(ExportRange.presetOf(ExportRange(LocalDate(2026, 12, 2), LocalDate(2026, 12, 4)), today, null))
    }
}
