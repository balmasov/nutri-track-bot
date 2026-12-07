package com.nutritrack.shared.app

import com.nutritrack.shared.data.toLong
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

/**
 * First-run and one-time states plus settings that live in the user database, so that they come back with a
 * restore (after a restore the welcome screen is skipped because [onboardedAt] is set).
 *
 * @param offLookupEnabled the Open Food Facts barcode lookup (the app's only default network call) is on
 * @param offsiteOfferedAt the "Copy off this phone" offer was shown (it is offered once, after the third day with entries)
 */
data class AppState(
    val onboardedAt: Instant?,
    val goalPromptedAt: Instant?,
    val offNoticeShownAt: Instant?,
    val offLookupEnabled: Boolean,
    val theme: ThemeSetting,
    val offsiteOfferedAt: Instant?,
) {
    val onboarded: Boolean get() = onboardedAt != null

    companion object {
        val DEFAULT = AppState(null, null, null, true, ThemeSetting.SYSTEM, null)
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
            offLookupEnabled = it.off_lookup_enabled != 0L,
            theme = ThemeSetting.fromDb(it.theme),
            offsiteOfferedAt = it.offsite_offered_at?.let(Instant::fromEpochMilliseconds),
        )
    } ?: AppState.DEFAULT

    /** Welcome finished ("Start"). */
    fun markOnboarded() = mark(get().onboardedAt) { q.setOnboardedAt(it) }

    /** The goal card after the first entry was answered (Save or Skip): it is not shown again. */
    fun markGoalPrompted() = mark(get().goalPromptedAt) { q.setGoalPromptedAt(it) }

    /** The first-scan notice about Open Food Facts was shown. */
    fun markOffNoticeShown() = mark(get().offNoticeShownAt) { q.setOffNoticeShownAt(it) }

    /** The "Copy off this phone" offer was shown. */
    fun markOffsiteOffered() = mark(get().offsiteOfferedAt) { q.setOffsiteOfferedAt(it) }

    fun setOffLookupEnabled(enabled: Boolean) = db.transaction {
        q.ensureAppState()
        q.setOffLookupEnabled(enabled.toLong())
    }

    fun setTheme(theme: ThemeSetting) = db.transaction {
        q.ensureAppState()
        q.setTheme(theme.dbValue)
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
