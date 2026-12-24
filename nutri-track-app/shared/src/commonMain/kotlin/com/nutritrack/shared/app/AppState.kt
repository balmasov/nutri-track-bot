package com.nutritrack.shared.app

import com.nutritrack.shared.db.NutriDatabase
import kotlinx.datetime.LocalDate
import kotlin.time.Clock
import kotlin.time.Instant

/** The app's theme setting. */
enum class ThemeSetting {
    SYSTEM, LIGHT, DARK;

    val dbValue: String get() = name.lowercase()

    companion object {
        fun fromDb(value: String): ThemeSetting = valueOf(value.uppercase())
    }
}

/** What the day's calories headline shows: what was eaten (the default) or what is left of the goal. */
enum class KcalDisplay(val dbValue: String) {
    EATEN("eaten"),
    LEFT("left");

    companion object {
        fun fromDb(value: String): KcalDisplay = entries.firstOrNull { it.dbValue == value } ?: EATEN
    }
}

/** Where foods are looked up (More → Food databases). */
enum class FoodMode(val dbValue: String) {
    /** Food search and barcode lookups ask our server too (the default). */
    ONLINE("online"),

    /** Only what is on this phone: the app opens no network connection at all. */
    OFFLINE_ONLY("offline_only");

    companion object {
        /** An unknown value means offline-only: the app must never go online by mistake. */
        fun fromDb(value: String): FoodMode = entries.firstOrNull { it.dbValue == value } ?: OFFLINE_ONLY
    }
}

/**
 * First-run and one-time states plus settings that live in the user database, so that they come back with a
 * restore (after a restore the welcome screen is skipped because [onboardedAt] is set).
 *
 * @param offNoticeShownAt the scanner's one-time notice about the online barcode lookup was shown
 * @param foodMode online search through our server, or offline-only (no network at all)
 * @param offsiteOfferedAt the "Copy off this phone" offer was shown (it is offered once, after the third day with entries)
 * @param dynamicColor wallpaper colours (Android 12 and later)
 * @param kcalDisplay calories eaten or left in the day's headline
 * @param directLookup Privacy's switch: when our server is down, a lookup may go to Open Food Facts directly
 * @param directNoticeShownAt the one-time line about the first such lookup was shown
 */
data class AppState(
    val onboardedAt: Instant?,
    val goalPromptedAt: Instant?,
    val offNoticeShownAt: Instant?,
    val foodMode: FoodMode,
    val theme: ThemeSetting,
    val offsiteOfferedAt: Instant?,
    val dynamicColor: Boolean = false,
    val kcalDisplay: KcalDisplay = KcalDisplay.EATEN,
    val directLookup: Boolean = true,
    val directNoticeShownAt: Instant? = null,
) {
    val onboarded: Boolean get() = onboardedAt != null

    val offlineOnly: Boolean get() = foodMode == FoodMode.OFFLINE_ONLY

    companion object {
        val DEFAULT = AppState(null, null, null, FoodMode.ONLINE, ThemeSetting.SYSTEM, null)
    }
}

/**
 * Reads and changes [AppState], and answers the diary questions the first-run cards need. Every setter is
 * idempotent; the "mark" functions keep the first time.
 */
class AppStateRepository(private val db: NutriDatabase, private val clock: Clock) {
    private val q get() = db.appQueries

    fun get(): AppState = q.appState().executeAsOneOrNull()?.let {
        AppState(
            onboardedAt = it.onboarded_at?.let(Instant::fromEpochMilliseconds),
            goalPromptedAt = it.goal_prompted_at?.let(Instant::fromEpochMilliseconds),
            offNoticeShownAt = it.off_notice_shown_at?.let(Instant::fromEpochMilliseconds),
            foodMode = FoodMode.fromDb(it.food_mode),
            theme = ThemeSetting.fromDb(it.theme),
            offsiteOfferedAt = it.offsite_offered_at?.let(Instant::fromEpochMilliseconds),
            dynamicColor = it.dynamic_color != 0L,
            kcalDisplay = KcalDisplay.fromDb(it.kcal_display),
            directLookup = it.direct_lookup != 0L,
            directNoticeShownAt = it.direct_notice_shown_at?.let(Instant::fromEpochMilliseconds),
        )
    } ?: AppState.DEFAULT

    /** Welcome finished ("Start"). */
    fun markOnboarded() = mark(get().onboardedAt) { q.setOnboardedAt(it) }

    /** The goal card after the first entry was answered (Save or Skip): it is not shown again. */
    fun markGoalPrompted() = mark(get().goalPromptedAt) { q.setGoalPromptedAt(it) }

    /** The first-scan notice about the online barcode lookup was shown. */
    fun markOffNoticeShown() = mark(get().offNoticeShownAt) { q.setOffNoticeShownAt(it) }

    /** The line about the first lookup that went to Open Food Facts directly was shown. */
    fun markDirectNoticeShown() = mark(get().directNoticeShownAt) { q.setDirectNoticeShownAt(it) }

    /** Privacy's switch "Look up Open Food Facts directly when our server is down". */
    fun setDirectLookup(on: Boolean) = db.transaction {
        q.ensureAppState()
        q.setDirectLookup(if (on) 1 else 0)
    }

    /** The "Copy off this phone" offer was shown. */
    fun markOffsiteOffered() = mark(get().offsiteOfferedAt) { q.setOffsiteOfferedAt(it) }

    /** Online search or offline-only. It takes effect at once: the next request is refused in offline-only mode. */
    fun setFoodMode(mode: FoodMode) = db.transaction {
        q.ensureAppState()
        q.setFoodMode(mode.dbValue)
    }

    fun setTheme(theme: ThemeSetting) = db.transaction {
        q.ensureAppState()
        q.setTheme(theme.dbValue)
    }

    fun setDynamicColor(on: Boolean) = db.transaction {
        q.ensureAppState()
        q.setDynamicColor(if (on) 1 else 0)
    }

    fun setKcalDisplay(display: KcalDisplay) = db.transaction {
        q.ensureAppState()
        q.setKcalDisplay(display.dbValue)
    }

    /** Whether any diary entry exists (the first-log card shows until one does). */
    fun hasAnyEntry(): Boolean = q.hasAnyEntry().executeAsOne()

    /** Number of distinct days with entries. */
    fun daysWithEntries(): Long = q.countDaysWithEntries().executeAsOne()

    /** Days in [from]..[to] that have entries (dots on the week strip). */
    fun datesWithEntries(from: LocalDate, to: LocalDate): List<LocalDate> =
        q.datesWithEntries(from.toString(), to.toString()).executeAsList().map(LocalDate::parse)

    /** Offer "Copy off this phone" once, after the third day with entries. */
    fun shouldOfferOffsiteCopy(): Boolean = get().offsiteOfferedAt == null && daysWithEntries() >= OFFSITE_OFFER_AFTER_DAYS

    /** Ask for a kcal goal: there is an entry, no goal yet, and the card was not answered before. */
    fun shouldPromptGoal(hasGoal: Boolean): Boolean = !hasGoal && get().goalPromptedAt == null && hasAnyEntry()

    private fun mark(current: Instant?, set: (Long) -> Unit) {
        if (current != null) return
        db.transaction {
            q.ensureAppState()
            set(clock.now().toEpochMilliseconds())
        }
    }

    companion object {
        const val OFFSITE_OFFER_AFTER_DAYS = 3L
    }
}
