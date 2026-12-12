package com.nutritrack.app.ui.goals

import com.nutritrack.shared.goals.DailyGoals
import com.nutritrack.shared.goals.MacroUnit
import kotlin.math.roundToLong

/**
 * The Goals screen's values as typed, without Compose: what the fields hold, which ones are out of range, what the
 * information lines say and what gets saved. Every field is optional (UX 3.6); a blank field is null.
 *
 * A field holding text that is not a number is the field's own error ([com.nutritrack.app.ui.components.AmountFieldState.isError]);
 * pass [typedError] so Save stays disabled.
 */
data class GoalsForm(
    val kcal: Double?,
    val unit: MacroUnit,
    val protein: Double?,
    val fat: Double?,
    val carbs: Double?,
    val typedError: Boolean = false,
) {
    enum class Field { KCAL, PROTEIN, FAT, CARBS }

    /** The goals this form saves; all blank means "no goal". */
    val goals: DailyGoals
        get() = if (unit == MacroUnit.GRAMS) DailyGoals.grams(kcal, protein, fat, carbs) else DailyGoals.percent(kcal, protein, fat, carbs)

    /** Fields whose number is outside the typo bounds (no minimum-calorie warning by design). */
    val outOfRange: Set<Field>
        get() = buildSet {
            if (kcal != null && (kcal <= 0 || kcal > DailyGoals.KCAL_MAX)) add(Field.KCAL)
            val max = macroMax(unit)
            if (protein != null && protein > max) add(Field.PROTEIN)
            if (fat != null && fat > max) add(Field.FAT)
            if (carbs != null && carbs > max) add(Field.CARBS)
        }

    val canSave: Boolean get() = !typedError && outOfRange.isEmpty()

    /** "Macros add up to N kcal"; null when no macro has grams (or in percent mode without kcal). */
    val addsUpToKcal: Double? get() = if (outOfRange.isEmpty()) goals.macrosKcal else null

    /** Sum of the percentages in percent mode, shown as information (it need not be 100). */
    val percentTotal: Double? get() = if (unit == MacroUnit.PERCENT) goals.percentTotal else null

    /** The other form of a macro, shown next to its field: percent in grams mode, grams in percent mode. */
    fun derived(field: Field): Double? {
        if (outOfRange.isNotEmpty()) return null
        val g = goals
        val macro = when (field) {
            Field.KCAL -> return null
            Field.PROTEIN -> g.protein
            Field.FAT -> g.fat
            Field.CARBS -> g.carbs
        }
        return if (unit == MacroUnit.GRAMS) macro.percent else macro.grams
    }

    /**
     * The form after the grams/percent toggle: each macro converted to the other form, rounded to a whole number.
     * A macro that has no other form (percent without a kcal goal) becomes blank rather than changing its meaning;
     * [losesValuesOn] tells the screen beforehand.
     */
    fun switchTo(newUnit: MacroUnit): GoalsForm {
        if (newUnit == unit) return this
        if (!canSave) return copy(unit = newUnit, protein = null, fat = null, carbs = null)
        fun convert(field: Field): Double? = derived(field)?.roundToLong()?.toDouble()
        return GoalsForm(kcal, newUnit, convert(Field.PROTEIN), convert(Field.FAT), convert(Field.CARBS), typedError)
    }

    /** Whether [switchTo] would blank a macro the user typed. */
    fun losesValuesOn(newUnit: MacroUnit): Boolean {
        if (newUnit == unit) return false
        return listOf(Field.PROTEIN to protein, Field.FAT to fat, Field.CARBS to carbs)
            .any { (f, v) -> v != null && (!canSave || derived(f) == null) }
    }

    companion object {
        fun macroMax(unit: MacroUnit): Double = if (unit == MacroUnit.GRAMS) DailyGoals.GRAMS_MAX else DailyGoals.PERCENT_MAX

        /** The form for a stored goal (or an empty one). */
        fun of(goals: DailyGoals?): GoalsForm {
            if (goals == null) return GoalsForm(null, MacroUnit.GRAMS, null, null, null)
            val (p, f, c) = goals.typed
            return GoalsForm(goals.kcal, goals.macroUnit, p, f, c)
        }
    }
}
