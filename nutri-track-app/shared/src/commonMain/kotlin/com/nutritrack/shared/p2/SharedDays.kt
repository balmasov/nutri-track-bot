package com.nutritrack.shared.p2

import com.nutritrack.shared.diary.DiaryService
import com.nutritrack.shared.p2.envelope.AccessLevel
import com.nutritrack.shared.p2.envelope.SyncedDay
import com.nutritrack.shared.p2.envelope.SyncedItem
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.minus

/**
 * What a coach gets of the student's diary at an access level (§4.1): the same days for the consent preview
 * ("See exactly what Maria will get", UX 3.11) and for `day_sync`. Values are the diary's snapshots; null stays null.
 */
object SharedDays {
    /** How far back a full re-send goes. */
    const val DAYS_BACK = 30

    /**
     * Days with entries from [from] to [to], newest first; empty for [AccessLevel.PLANS_ONLY]. [ids]: every entry
     * with its name in this diary, for a coach who may edit it (S5-03 part 4).
     */
    fun build(diary: DiaryService, level: AccessLevel, from: LocalDate, to: LocalDate, ids: Boolean = false): List<SyncedDay> {
        if (level == AccessLevel.PLANS_ONLY) return emptyList()
        return diary.dayTotals(from, to)
            .filter { it.entries > 0 }
            .sortedByDescending { it.date }
            .map { day ->
                SyncedDay(
                    date = day.date.toString(),
                    kcal = day.kcal,
                    protein = day.protein,
                    fat = day.fat,
                    carbs = day.carbs,
                    incomplete = day.incomplete,
                    entries = day.entries,
                    items = if (level == AccessLevel.FULL) items(diary, day.date, ids) else null,
                )
            }
    }

    /** The last [count] days with entries within [DAYS_BACK] days before [today] (the consent preview). */
    fun preview(diary: DiaryService, level: AccessLevel, today: LocalDate, count: Int = 3): List<SyncedDay> =
        build(diary, level, today.minus(DatePeriod(days = DAYS_BACK - 1)), today).take(count)

    private fun items(diary: DiaryService, date: LocalDate, ids: Boolean): List<SyncedItem> =
        diary.day(date).sortedWith(compareBy({ it.meal.ordinal }, { it.createdAt })).map {
            SyncedItem(
                meal = it.meal.dbValue,
                name = it.description,
                grams = it.grams,
                kcal = it.kcal,
                protein = it.protein,
                fat = it.fat,
                carbs = it.carbs,
                loggedAt = it.createdAt.toEpochMilliseconds(),
                id = it.uid.takeIf { uid -> ids && uid.isNotEmpty() },
            )
        }
}
