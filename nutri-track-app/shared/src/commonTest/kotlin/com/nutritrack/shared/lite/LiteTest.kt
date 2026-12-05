package com.nutritrack.shared.lite

import com.nutritrack.shared.diary.DiaryService
import com.nutritrack.shared.diary.model.RepeatCandidate
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.minus
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class LiteTest {
    private val today = LocalDate(2026, 12, 2)
    private val rule = LiteOfferRule(7, 7, 3)
    private fun daysAgo(n: Int) = today.minus(DatePeriod(days = n))

    @Test
    fun thresholdIsInclusiveAndMissingIsNotEnergyDense() {
        assertTrue(EnergyDensity.energyDense(250.0, 250.0))
        assertTrue(EnergyDensity.energyDense(884.0, 250.0))
        assertFalse(EnergyDensity.energyDense(249.9, 250.0))
        assertFalse(EnergyDensity.energyDense(null, 250.0))
        assertTrue(EnergyDensity.energyDense(130.0, 120.0))
    }

    @Test
    fun liteListsKeepOnlyEnergyDenseItemsUpToTheLimit() {
        val candidates = listOf(
            RepeatCandidate(1, 10L, null, "Cucumber", 100.0, 1, null, false),
            RepeatCandidate(2, 11L, null, "Olive oil", 15.0, 1, null, true),
            RepeatCandidate(3, null, 5L, "Plov", 300.0, 1, null, true),
            RepeatCandidate(4, 12L, null, "Walnuts", 30.0, 1, null, true),
        )
        assertEquals(listOf("Olive oil", "Plov"), DiaryService.energyDense(candidates, 2).map { it.description })
    }

    @Test
    fun offerDueAfterAWeekOfUseWithThreeMissedDaysOfTheLastSeven() {
        assertTrue(rule.due(today, daysAgo(10), 4, false, false))
        assertTrue(rule.due(today, daysAgo(10), 0, false, false))
        assertFalse(rule.due(today, daysAgo(10), 5, false, false))
        assertFalse(rule.due(today, daysAgo(10), 7, false, false))
    }

    @Test
    fun offerNotBeforeSevenDaysOfUse() {
        assertTrue(rule.due(today, daysAgo(7), 2, false, false))
        assertFalse(rule.due(today, daysAgo(6), 2, false, false))
        assertFalse(rule.due(today, null, 0, false, false))
    }

    @Test
    fun offerOnlyOnceAndNotInLiteMode() {
        assertFalse(rule.due(today, daysAgo(30), 1, false, true))
        assertFalse(rule.due(today, daysAgo(30), 1, true, false))
    }

    @Test
    fun windowIsTheSevenDaysBeforeToday() = assertEquals(LocalDate(2026, 11, 25), rule.windowStart(today))

    @Test
    fun invalidConfigurationIsRejected() {
        assertFailsWith<IllegalArgumentException> { LiteOfferRule(7, 7, 8) }
        assertFailsWith<IllegalArgumentException> { LiteOfferRule(7, 0, 1) }
    }
}
