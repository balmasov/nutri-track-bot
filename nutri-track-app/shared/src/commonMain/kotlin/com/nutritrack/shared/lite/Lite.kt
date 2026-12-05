package com.nutritrack.shared.lite

import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.minus
import kotlinx.datetime.plus

/** The energy-dense threshold rule (the bot applies the same rule in SQL and in its importers). */
object EnergyDensity {
    /** The bot's default `LITE_ENERGY_DENSE_KCAL`: a configuration value, not a nutrition number. */
    const val DEFAULT_KCAL = 400.0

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
