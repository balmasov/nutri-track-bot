package com.nutritrack.shared.goals

import com.nutritrack.shared.diary.model.DiaryEntry
import com.nutritrack.shared.diary.model.Totals
import kotlinx.datetime.LocalDate

/**
 * One bar of the diary summary (UX 4.3): [consumed] against [goal]. Neutral by design: over goal is a state, not a
 * warning. [atLeast]: some entries of the day lack this value, so [consumed] is a lower bound ("at least").
 *
 * Bar geometry, all fractions of the bar's full width: the scale is max(goal, consumed), so when over goal the
 * goal mark moves left and the part past it is [overFraction].
 */
data class GoalProgress(val consumed: Double?, val goal: Double?, val atLeast: Boolean) {
    val hasGoal: Boolean get() = goal != null

    /**
     * What the bar counts as eaten: unknown is 0, and so is a total below 0 (USDA "carbohydrate by difference" can be
     * slightly negative). [consumed] itself stays as stored; the number on screen is clamped by the formatter.
     */
    private val eaten: Double get() = maxOf(0.0, consumed ?: 0.0)

    /** Left to the goal (0 when reached or over); null without a goal. */
    val remaining: Double? get() = goal?.let { maxOf(0.0, it - eaten) }

    /** Past the goal (0 when under); null without a goal. */
    val over: Double? get() = goal?.let { maxOf(0.0, eaten - it) }

    val isOver: Boolean get() = (over ?: 0.0) > 0.0

    /** consumed / goal (may exceed 1); null without a goal. */
    val ratio: Double? get() = goal?.let { if (it > 0) eaten / it else null }

    private val scale: Double? get() = goal?.let { maxOf(it, eaten).takeIf { s -> s > 0 } }

    /** Where the goal mark sits (1.0 under goal, less than 1 when over). */
    val goalMarkFraction: Double? get() = scale?.let { s -> (goal ?: 0.0) / s }

    /** The solid part, up to the goal mark. */
    val filledFraction: Double? get() = scale?.let { s -> minOf(eaten, goal ?: 0.0) / s }

    /** The striped part past the goal mark. */
    val overFraction: Double? get() = scale?.let { s -> maxOf(0.0, eaten - (goal ?: 0.0)) / s }
}

/**
 * The diary summary of one day with its goals. In lite mode only kcal and protein are shown, so [fat] and [carbs]
 * are null. [goals] null: no goal is set ("Set a goal" line).
 */
data class DaySummary(
    val date: LocalDate,
    val entries: Int,
    val goals: DailyGoals?,
    val kcal: GoalProgress,
    val protein: GoalProgress,
    val fat: GoalProgress?,
    val carbs: GoalProgress?,
    val lite: Boolean,
) {
    /** The goal of this day comes from the coach's plan: read-only here, and nothing asks the student for one. */
    val goalFromPlan: Boolean get() = goals?.setBy == GoalSetter.COACH

    /** Some entries lack a value: totals are "at least". */
    val incomplete: Boolean get() = listOfNotNull(kcal, protein, fat, carbs).any { it.atLeast }

    companion object {
        fun of(date: LocalDate, dayEntries: List<DiaryEntry>, goals: DailyGoals?, lite: Boolean): DaySummary {
            val t = Totals.of(dayEntries)
            val g = goals?.takeUnless { it.isEmpty }
            fun missing(value: (DiaryEntry) -> Double?) = dayEntries.any { value(it) == null }
            return DaySummary(
                date = date,
                entries = dayEntries.size,
                goals = g,
                kcal = GoalProgress(t.kcal, g?.kcal, missing { it.kcal }),
                protein = GoalProgress(t.protein, g?.protein?.grams, missing { it.protein }),
                fat = if (lite) null else GoalProgress(t.fat, g?.fat?.grams, missing { it.fat }),
                carbs = if (lite) null else GoalProgress(t.carbs, g?.carbs?.grams, missing { it.carbs }),
                lite = lite,
            )
        }
    }
}
