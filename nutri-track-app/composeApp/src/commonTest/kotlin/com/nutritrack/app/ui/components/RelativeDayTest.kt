package com.nutritrack.app.ui.components

import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class RelativeDayTest {
    private val today = LocalDate(2026, 12, 31)

    @Test
    fun todayYesterdayTomorrow() {
        assertEquals(RelativeDay.TODAY, relativeDay(today, today))
        assertEquals(RelativeDay.YESTERDAY, relativeDay(LocalDate(2026, 12, 30), today))
        assertEquals(RelativeDay.TOMORROW, relativeDay(LocalDate(2027, 1, 1), today))
    }

    @Test
    fun otherDaysHaveNoWord() {
        assertNull(relativeDay(LocalDate(2026, 12, 29), today))
        assertNull(relativeDay(LocalDate(2027, 1, 2), today))
    }
}
