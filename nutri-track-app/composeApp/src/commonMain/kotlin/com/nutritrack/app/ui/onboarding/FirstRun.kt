package com.nutritrack.app.ui.onboarding

import com.nutritrack.app.ui.format.AmountParser
import kotlin.math.roundToInt

/** Where a new user is in the first run (UX foundation 5.1): one screen, then the first log, then an optional goal. */
enum class FirstRunStage {
    /** Welcome: what the app is, language, units, Start, "Restore from a backup". */
    WELCOME,

    /** The diary shows the first-log card ("What did you eat last?") in place of the summary. */
    FIRST_LOG,

    /** The first entry is saved: the diary shows the goal card (one kcal field, Skip, Save goal). */
    GOAL_OFFER,

    /** Nothing extra: the normal diary. */
    DONE,
}

/**
 * The first-run rules, over the app state in the user database (`AppState`: `onboardedAt`, `goalPromptedAt`), so
 * they come back with a restore and a restored phone skips Welcome.
 *
 * - Welcome shows until Start, unless the diary already has entries (it was restored).
 * - The first-log card shows after Start while there is no entry and the goal card was never answered: undoing the
 *   very first entry brings it back, emptying the diary weeks later does not.
 * - The goal card follows the first entry while no goal is set and it was never answered (Skip or Save).
 */
object FirstRun {
    fun stage(onboarded: Boolean, goalPrompted: Boolean, hasGoal: Boolean, hasAnyEntry: Boolean): FirstRunStage = when {
        !onboarded && !hasAnyEntry -> FirstRunStage.WELCOME
        !onboarded -> FirstRunStage.DONE
        !hasAnyEntry -> if (goalPrompted || hasGoal) FirstRunStage.DONE else FirstRunStage.FIRST_LOG
        !goalPrompted && !hasGoal -> FirstRunStage.GOAL_OFFER
        else -> FirstRunStage.DONE
    }

    /**
     * The card the diary shows on a day, or null for none. Where a coach's plan sets the goal of the day
     * ([goalFromPlan]) nothing asks for one; the goal card waits for a day without plan targets.
     */
    fun card(stage: FirstRunStage, goalFromPlan: Boolean): FirstRunStage? = when (stage) {
        FirstRunStage.FIRST_LOG -> stage
        FirstRunStage.GOAL_OFFER -> stage.takeUnless { goalFromPlan }
        FirstRunStage.WELCOME, FirstRunStage.DONE -> null
    }
}

/** The kcal field of the goal card. */
object GoalInput {
    /** A daily goal has to be a positive whole number of kcal; this only catches typos such as an extra zero. */
    const val MAX_KCAL = 20_000

    /** The goal in [text], rounded to whole kcal, or null when it is empty, zero or not a number. */
    fun parseKcal(text: String): Int? {
        val value = AmountParser.parse(text) ?: return null
        val kcal = value.roundToInt()
        return kcal.takeIf { it in 1..MAX_KCAL }
    }

    /** What the field keeps while the person types: digits only, at most five. */
    fun sanitize(input: String): String = input.filter { it in '0'..'9' }.take(MAX_DIGITS)

    private const val MAX_DIGITS = 5
}
