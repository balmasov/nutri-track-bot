package com.nutritrack.shared.goals

import com.nutritrack.shared.db.NutriDatabase
import com.nutritrack.shared.diary.DiaryService
import com.nutritrack.shared.diary.profile.ProfileRepository
import kotlinx.datetime.LocalDate
import kotlin.time.Clock
import kotlin.time.Instant

/**
 * The daily kcal and macro goal (one goal for every day; UX 3.6) and the diary summary against it (UX 4.3).
 * The app has no body data, so it never computes or suggests a goal: the user types it.
 */
class GoalService(
    private val db: NutriDatabase,
    private val diary: DiaryService,
    private val profiles: ProfileRepository,
    private val clock: Clock,
) {
    private val q get() = db.appQueries

    /** The goal, or null when none is set. */
    fun get(): DailyGoals? = q.goal().executeAsOneOrNull()?.let {
        DailyGoals(
            kcal = it.kcal,
            macroUnit = MacroUnit.fromDb(it.macro_unit),
            typedProtein = if (it.macro_unit == MacroUnit.GRAMS.dbValue) it.protein_g else it.protein_pct,
            typedFat = if (it.macro_unit == MacroUnit.GRAMS.dbValue) it.fat_g else it.fat_pct,
            typedCarbs = if (it.macro_unit == MacroUnit.GRAMS.dbValue) it.carbs_g else it.carbs_pct,
            setBy = GoalSetter.fromDb(it.set_by),
            updatedAt = Instant.fromEpochMilliseconds(it.updated_at),
        )
    }.takeUnless { it?.isEmpty == true }

    /**
     * Saves the whole goal as the Goals screen shows it. An empty goal (no value at all) clears it.
     *
     * @throws IllegalArgumentException for a value outside the typo bounds of [DailyGoals]
     */
    fun save(goals: DailyGoals): DailyGoals? {
        goals.validate()
        if (goals.isEmpty) {
            clear()
            return null
        }
        val (p, f, c) = goals.typed
        val grams = goals.macroUnit == MacroUnit.GRAMS
        q.saveGoal(
            kcal = goals.kcal,
            macro_unit = goals.macroUnit.dbValue,
            protein_g = if (grams) p else null, fat_g = if (grams) f else null, carbs_g = if (grams) c else null,
            protein_pct = if (grams) null else p, fat_pct = if (grams) null else f, carbs_pct = if (grams) null else c,
            set_by = goals.setBy.dbValue,
            updated_at = clock.now().toEpochMilliseconds(),
        )
        return get()
    }

    /** The goal card after the first entry: sets only kcal and keeps any macro goals. */
    fun setKcal(kcal: Double): DailyGoals? = save((get() ?: DailyGoals(null)).copy(kcal = kcal))

    fun clear() {
        q.clearGoal()
    }

    /**
     * The goals a coach's plan sets for a date (a plan day's targets, UX 3.6: read-only for the student); null when
     * no plan sets them. Wired by the core to the coach-and-student feature.
     */
    var planGoals: ((LocalDate) -> DailyGoals?)? = null

    /** The goal that holds on [date]: the plan's targets for that day, else the user's own goal. */
    fun forDate(date: LocalDate): DailyGoals? = planGoals?.invoke(date) ?: get()

    /** The diary summary of [date] with the goal of that day (lite mode from the profile). */
    fun daySummary(date: LocalDate): DaySummary = DaySummary.of(date, diary.day(date), forDate(date), profiles.get().lite)
}
