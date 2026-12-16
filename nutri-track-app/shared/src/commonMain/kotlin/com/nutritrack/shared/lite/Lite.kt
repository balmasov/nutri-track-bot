package com.nutritrack.shared.lite

import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.minus
import kotlinx.datetime.plus

/**
 * The energy-dense threshold rule (the bot applies the same rule in SQL and in its importers). "Energy-dense" only
 * says how many calories 100 g carry; it is never a judgment of the food.
 */
object EnergyDensity {
    /**
     * The bot's default `LITE_ENERGY_DENSE_KCAL` (`application.yml`): a configuration value, not a nutrition number.
     * The app takes its own from the build (`LITE_ENERGY_DENSE_KCAL`, `androidApp/build.gradle.kts`).
     */
    const val DEFAULT_KCAL = 250.0

    /** `kcalPer100 >= threshold`; a missing value is not energy-dense. */
    fun energyDense(kcalPer100: Double?, threshold: Double): Boolean = kcalPer100 != null && kcalPer100 >= threshold
}

/**
 * When the one-time "Want a lighter way to log?" offer is due (pure): the user tracks in full mode, was never
 * offered lite mode, logged for the first time at least [minDaysOfUse] days ago, and of the [windowDays] days before
 * today at least [minMissedDays] have no entries. Today is not counted: it is not over yet.
 */
data class LiteOfferRule(val minDaysOfUse: Int, val windowDays: Int, val minMissedDays: Int) {
    init {
        require(minDaysOfUse >= 0 && windowDays >= 1 && minMissedDays >= 1 && minMissedDays <= windowDays) {
            "Invalid lite offer rule: $minDaysOfUse/$windowDays/$minMissedDays"
        }
    }

    companion object {
        /** The bot's defaults (`LITE_OFFER_MIN_DAYS_OF_USE`, `_WINDOW_DAYS`, `_MIN_MISSED_DAYS`): configuration. */
        val DEFAULT = LiteOfferRule(minDaysOfUse = 7, windowDays = 7, minMissedDays = 3)
    }

    /** First day of the window; the window ends yesterday. */
    fun windowStart(today: LocalDate): LocalDate = today.minus(DatePeriod(days = windowDays))

    /**
     * @param firstLoggedDay     the user's first day with entries (null: never logged)
     * @param loggedDaysInWindow days with entries in [windowStart], today − 1
     */
    fun due(today: LocalDate, firstLoggedDay: LocalDate?, loggedDaysInWindow: Int, lite: Boolean, alreadyOffered: Boolean): Boolean {
        if (lite || alreadyOffered || firstLoggedDay == null) return false
        if (firstLoggedDay.plus(DatePeriod(days = minDaysOfUse)) > today) return false
        return windowDays - loggedDaysInWindow >= minMissedDays
    }
}
