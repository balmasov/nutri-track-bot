package com.nutritrack.shared.diary.model

import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Clock
import kotlin.time.Instant

/**
 * The app user's preferences (single user, stored on the device).
 *
 * @param lang manual language override ("en"/"ru") or null to follow the device language
 * @param zone time zone of diary days; the device zone by default
 */
data class UserProfile(
    val lang: String?,
    val zone: TimeZone,
    val displayUnit: DisplayUnit,
    val trackingMode: String,
    val liteOfferedAt: Instant? = null,
) {
    /** The language to answer in: the override, else Russian for a Russian device, else English. */
    fun language(deviceLanguage: String?): String = lang ?: if (deviceLanguage?.lowercase()?.startsWith("ru") == true) "ru" else "en"

    /** Lite mode: log only energy-dense foods; the day shows kcal and protein only. */
    val lite: Boolean get() = trackingMode == LITE

    fun now(clock: Clock): LocalDateTime = clock.now().toLocalDateTime(zone)

    fun today(clock: Clock): LocalDate = now(clock).date

    fun defaultMeal(clock: Clock): Meal = Meal.forLocalTime(now(clock).time)

    companion object {
        const val FULL = "full"
        const val LITE = "lite"

        fun defaults(zone: TimeZone = TimeZone.currentSystemDefault()): UserProfile =
            UserProfile(null, zone, DisplayUnit.G, FULL)
    }
}
