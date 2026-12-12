package com.nutritrack.shared.goals

import com.nutritrack.shared.label.AtwaterCheck
import kotlin.time.Instant

/** What the user typed the macro goals in; the other form is derived. */
enum class MacroUnit {
    GRAMS, PERCENT;

    val dbValue: String get() = name.lowercase()

    companion object {
        fun fromDb(value: String): MacroUnit = valueOf(value.uppercase())
    }
}

/** Who set the goal. Coach-set goals are read-only in the Goals screen (P2; only [USER] is written in P0). */
enum class GoalSetter {
    USER, COACH;

    val dbValue: String get() = name.lowercase()

    companion object {
        fun fromDb(value: String): GoalSetter = valueOf(value.uppercase())
    }
}

/** One macro goal in both forms: [grams] per day and [percent] of the kcal goal. Either can be null. */
data class MacroGoal(val grams: Double?, val percent: Double?)

/**
 * The one daily goal. Every value is optional: a kcal-only goal is valid, and macros need not add up to [kcal]
 * (the "adds up to" line is information, not an error). The values the user typed are kept as typed:
 * [macroUnit] GRAMS stores grams, PERCENT stores percentages of [kcal]; the other form is computed with the general
 * Atwater factors (4/9/4 kcal per g). Without a kcal goal, gram goals show their share of the macro energy.
 */
data class DailyGoals(
    val kcal: Double?,
    val macroUnit: MacroUnit = MacroUnit.GRAMS,
    private val typedProtein: Double? = null,
    private val typedFat: Double? = null,
    private val typedCarbs: Double? = null,
    val setBy: GoalSetter = GoalSetter.USER,
    val updatedAt: Instant? = null,
) {
    /** Grams if [macroUnit] is GRAMS, else percent: exactly what the Goals screen fields show. */
    val typed: Triple<Double?, Double?, Double?> get() = Triple(typedProtein, typedFat, typedCarbs)

    val protein: MacroGoal get() = macro(typedProtein, AtwaterCheck.PROTEIN_KCAL_PER_G)
    val fat: MacroGoal get() = macro(typedFat, AtwaterCheck.FAT_KCAL_PER_G)
    val carbs: MacroGoal get() = macro(typedCarbs, AtwaterCheck.CARBS_KCAL_PER_G)

    /** True when no value is set at all (same as having no goal). */
    val isEmpty: Boolean get() = kcal == null && typedProtein == null && typedFat == null && typedCarbs == null

    val hasMacros: Boolean get() = typedProtein != null || typedFat != null || typedCarbs != null

    /**
     * "Macros add up to N kcal": the energy of the macro gram goals, null when no macro has grams. In percent mode
     * the grams come from [kcal], so this equals [kcal] when the percentages sum to 100.
     */
    val macrosKcal: Double?
        get() {
            val parts = listOf(
                protein.grams?.times(AtwaterCheck.PROTEIN_KCAL_PER_G),
                fat.grams?.times(AtwaterCheck.FAT_KCAL_PER_G),
                carbs.grams?.times(AtwaterCheck.CARBS_KCAL_PER_G),
            ).filterNotNull()
            return if (parts.isEmpty()) null else parts.sum()
        }

    /** Sum of the percentages (information for the Goals screen; may differ from 100). */
    val percentTotal: Double?
        get() = listOfNotNull(protein.percent, fat.percent, carbs.percent).takeIf { it.isNotEmpty() }?.sum()

    private fun macro(typed: Double?, kcalPerGram: Double): MacroGoal = when (macroUnit) {
        MacroUnit.GRAMS -> {
            // Percent of the kcal goal, so grams → percent → grams round-trips; without one, of the macro energy.
            val base = kcal ?: gramsEnergy()
            MacroGoal(typed, if (typed != null && base != null && base > 0) typed * kcalPerGram * 100.0 / base else null)
        }
        MacroUnit.PERCENT -> MacroGoal(if (typed != null && kcal != null) kcal * typed / 100.0 / kcalPerGram else null, typed)
    }

    /** Energy of the typed gram goals (grams mode only). */
    private fun gramsEnergy(): Double? {
        val parts = listOf(
            typedProtein?.times(AtwaterCheck.PROTEIN_KCAL_PER_G),
            typedFat?.times(AtwaterCheck.FAT_KCAL_PER_G),
            typedCarbs?.times(AtwaterCheck.CARBS_KCAL_PER_G),
        ).filterNotNull()
        return if (parts.isEmpty()) null else parts.sum()
    }

    companion object {
        /** Bounds that only catch typos (no minimum-calorie warning by design, see UX 3.6). */
        const val KCAL_MAX = 20_000.0
        const val GRAMS_MAX = 2_000.0
        const val PERCENT_MAX = 100.0

        fun kcalOnly(kcal: Double): DailyGoals = DailyGoals(kcal)

        fun grams(kcal: Double?, protein: Double?, fat: Double?, carbs: Double?): DailyGoals =
            DailyGoals(kcal, MacroUnit.GRAMS, protein, fat, carbs)

        fun percent(kcal: Double?, protein: Double?, fat: Double?, carbs: Double?): DailyGoals =
            DailyGoals(kcal, MacroUnit.PERCENT, protein, fat, carbs)
    }

    /** Throws [IllegalArgumentException] for values outside the typo bounds. */
    fun validate() {
        kcal?.let { require(it > 0 && it <= KCAL_MAX) { "kcal goal must be in (0, $KCAL_MAX]: $it" } }
        val max = if (macroUnit == MacroUnit.GRAMS) GRAMS_MAX else PERCENT_MAX
        for (v in listOfNotNull(typedProtein, typedFat, typedCarbs)) {
            require(v >= 0 && v <= max) { "macro goal must be in [0, $max] ${macroUnit.dbValue}: $v" }
        }
    }
}
