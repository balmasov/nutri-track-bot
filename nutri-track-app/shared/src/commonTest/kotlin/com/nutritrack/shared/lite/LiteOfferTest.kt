package com.nutritrack.shared.lite

import com.nutritrack.shared.NutriCore
import com.nutritrack.shared.data.createDatabase
import com.nutritrack.shared.diary.model.Meal
import com.nutritrack.shared.support.Fixtures
import com.nutritrack.shared.support.MutableClock
import com.nutritrack.shared.support.inMemoryDriver
import com.nutritrack.shared.support.testCore
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.minus
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * S3-01 part 4: the one-time lite offer as the diary asks for it ([LiteOffer]: the bot's rule 7/7/3, claimed once,
 * kept in the backup), and the energy-dense threshold of Recent and Frequent taken from the configuration.
 */
class LiteOfferTest {
    private val clock = MutableClock() // 2026-12-02 in New York
    private val core = testCore(clock).also(Fixtures::seed)
    private val today = LocalDate(2026, 12, 2)

    private fun logOn(vararg daysAgo: Int) = daysAgo.forEach {
        core.diary.logFood(Fixtures.RICE_COOKED, 150.0, Meal.LUNCH, today.minus(DatePeriod(days = it)))
    }

    @Test
    fun theOfferIsDueAfterAWeekOfUseWithThreeMissedDaysAndIsClaimedOnce() {
        logOn(10, 1, 2, 3, 4) // the 7 days before today: 4 with entries, 3 without
        assertTrue(core.liteOffer.due())
        assertTrue(core.liteOffer.claim())
        assertNotNull(core.profiles.get().liteOfferedAt)
        assertFalse(core.liteOffer.claim()) // once ever, whatever the answer
        assertFalse(core.profiles.get().lite)
    }

    @Test
    fun notBeforeAWeekOfUseNorWhenTheDaysAreLogged() {
        logOn(5) // used for 5 days only
        assertFalse(core.liteOffer.claim())
        logOn(10, 1, 2, 3, 4, 6, 7) // a week of use, 6 of the 7 days logged
        assertFalse(core.liteOffer.claim())
        assertEquals(null, core.profiles.get().liteOfferedAt)
    }

    @Test
    fun tryLiteSwitchesTheModeAndTheBackupKeepsItAndTheOffer() {
        logOn(10, 1, 2, 3, 4)
        assertTrue(core.liteOffer.claim())
        core.liteOffer.accept()
        assertTrue(core.profiles.get().lite)

        val phone = testCore(clock)
        phone.backup.restore(phone.backup.read(core.backup.exportJson()))
        assertTrue(phone.profiles.get().lite)
        assertNotNull(phone.profiles.get().liteOfferedAt)
        assertFalse(phone.liteOffer.claim())
    }

    @Test
    fun theRuleComesFromTheConfiguration() {
        val strict = NutriCore(core.database, null, clock, { TimeZone.of("America/New_York") }, liteOfferRule = LiteOfferRule(3, 3, 3))
        logOn(10) // nothing in the last 3 days
        assertTrue(strict.liteOffer.due())
        logOn(1)
        assertFalse(strict.liteOffer.due())
    }

    @Test
    fun theEnergyDenseThresholdIsTheConfiguredOneAtOnce() {
        // The foods were stored by a core with one threshold; a core with another reads Recent with its own.
        val database = createDatabase(inMemoryDriver())
        val stored = NutriCore(database, null, clock, { TimeZone.of("America/New_York") }, energyDenseKcal = 400.0).also(Fixtures::seed)
        stored.diary.logFood(Fixtures.RICE_RAW, 70.0, Meal.LUNCH) // 365 kcal per 100 g
        stored.diary.logFood(Fixtures.RICE_COOKED, 150.0, Meal.LUNCH) // 130 kcal per 100 g
        assertEquals(emptyList(), stored.diary.recent(lite = true).map { it.foodId })

        val configured = NutriCore(database, null, clock, { TimeZone.of("America/New_York") }, energyDenseKcal = 250.0)
        assertEquals(listOf(Fixtures.RICE_RAW), configured.diary.recent(lite = true).map { it.foodId })
        assertEquals(listOf(Fixtures.RICE_RAW), configured.diary.frequent(lite = true).map { it.foodId })
        assertEquals(2, configured.diary.recent(lite = false).size)
    }

    @Test
    fun theDefaultThresholdIsTheBots() = assertEquals(250.0, EnergyDensity.DEFAULT_KCAL)
}
