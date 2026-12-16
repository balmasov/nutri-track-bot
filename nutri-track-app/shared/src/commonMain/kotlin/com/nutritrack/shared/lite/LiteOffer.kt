package com.nutritrack.shared.lite

import com.nutritrack.shared.db.NutriDatabase
import com.nutritrack.shared.diary.DiaryService
import com.nutritrack.shared.diary.model.UserProfile
import com.nutritrack.shared.diary.profile.ProfileRepository
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.minus
import kotlin.time.Clock

/**
 * The one-time diary card "Want a lighter way to log?" (UX foundation 8.3, the bot's lite offer), by [rule].
 * [claim] marks the offer as made (`user_profile.lite_offered_at`, kept in the backup) when it is due, so the card is
 * shown once ever, whatever the answer.
 */
class LiteOffer(
    private val db: NutriDatabase,
    private val diary: DiaryService,
    private val profiles: ProfileRepository,
    private val clock: Clock,
    private val rule: LiteOfferRule = LiteOfferRule.DEFAULT,
) {
    /** Whether the card is due now, without claiming it. */
    fun due(): Boolean {
        val profile = profiles.get()
        val today = diary.today()
        val first = db.diaryQueries.firstEntryDay().executeAsOneOrNull()?.first?.let(LocalDate::parse)
        val logged = diary.dayTotals(rule.windowStart(today), today.minus(DatePeriod(days = 1))).size
        return rule.due(today, first, logged, profile.lite, profile.liteOfferedAt != null)
    }

    /** @return true when the card is due: it is shown now, and never again. */
    fun claim(): Boolean = db.transactionWithResult {
        due().also { if (it) profiles.markLiteOffered(clock.now()) }
    }

    /** "Try lite". */
    fun accept() = profiles.setTrackingMode(UserProfile.LITE)
}
