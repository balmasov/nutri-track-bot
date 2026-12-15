package com.nutritrack.shared.diary.profile

import com.nutritrack.shared.db.NutriDatabase
import com.nutritrack.shared.diary.model.DisplayUnit
import com.nutritrack.shared.diary.model.UserProfile
import kotlinx.datetime.IllegalTimeZoneException
import kotlinx.datetime.TimeZone
import kotlin.time.Instant

/**
 * The user's preferences. Until the user picks a zone, diary days follow the device zone ([deviceZone]); the bot's
 * default was America/New_York because Telegram does not tell a bot the user's zone, a phone does.
 */
class ProfileRepository(private val db: NutriDatabase, private val deviceZone: () -> TimeZone = { TimeZone.currentSystemDefault() }) {
    private val q get() = db.diaryQueries

    fun get(): UserProfile {
        val row = q.profile().executeAsOneOrNull() ?: return UserProfile.defaults(deviceZone())
        return UserProfile(
            lang = row.lang,
            zone = row.tz?.let(::zoneOrNull) ?: deviceZone(),
            displayUnit = DisplayUnit.fromDb(row.display_unit),
            trackingMode = row.tracking_mode,
            liteOfferedAt = row.lite_offered_at?.let(Instant::fromEpochMilliseconds),
        )
    }

    /** Saves the profile; the zone is stored only when [explicitZone] (else it keeps following the device). */
    fun save(profile: UserProfile, explicitZone: Boolean) {
        val storedZone = if (explicitZone) profile.zone.id else q.profile().executeAsOneOrNull()?.tz
        q.saveProfile(profile.lang, storedZone, profile.displayUnit.dbValue, profile.trackingMode,
            profile.liteOfferedAt?.toEpochMilliseconds())
    }

    fun setLanguage(lang: String?) {
        require(lang == null || lang == "en" || lang == "ru") { "Unsupported language $lang" }
        save(get().copy(lang = lang), explicitZone = false)
    }

    fun setDisplayUnit(unit: DisplayUnit) = save(get().copy(displayUnit = unit), explicitZone = false)

    fun setTrackingMode(mode: String) {
        require(mode == UserProfile.FULL || mode == UserProfile.LITE) { "Unknown tracking mode $mode" }
        save(get().copy(trackingMode = mode), explicitZone = false)
    }

    /** Whether diary days follow the device's zone (no zone was chosen). */
    fun followsDeviceZone(): Boolean = q.profile().executeAsOneOrNull()?.tz == null

    /** Sets the zone of diary days; null goes back to following the device. */
    fun setZone(zoneId: String?) {
        if (zoneId == null) {
            q.saveProfile(get().lang, null, get().displayUnit.dbValue, get().trackingMode,
                get().liteOfferedAt?.toEpochMilliseconds())
            return
        }
        val zone = zoneOrNull(zoneId) ?: throw IllegalArgumentException("Unknown time zone $zoneId")
        save(get().copy(zone = zone), explicitZone = true)
    }

    fun markLiteOffered(at: Instant) = save(get().copy(liteOfferedAt = at), explicitZone = false)

    private fun zoneOrNull(id: String): TimeZone? = try {
        TimeZone.of(id)
    } catch (e: IllegalTimeZoneException) {
        null
    }
}
