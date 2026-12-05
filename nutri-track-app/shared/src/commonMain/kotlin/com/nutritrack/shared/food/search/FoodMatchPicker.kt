package com.nutritrack.shared.food.search

import com.nutritrack.shared.food.model.PrepState

/**
 * Decides whether a typed food name has one confident match (draft right away) or is ambiguous (show results).
 * Deterministic, on the ranked reference hits of [FoodSearchService].
 */
object FoodMatchPicker {
    /**
     * Confident when there is only one hit, when the top hit is in a better match bucket than the second (e.g.
     * an exact alias), or when the query names a state and exactly one hit of the best bucket has that state.
     */
    fun pick(ranked: List<FoodHit>, desiredState: PrepState?): FoodHit? {
        val top = ranked.firstOrNull() ?: return null
        if (ranked.size == 1 || top.match > ranked[1].match) return top
        if (desiredState != null) {
            val sameState = ranked.filter { it.match == top.match && matches(it.food.state, desiredState) }
            if (sameState.size == 1 && sameState[0] === top) return top
        }
        return null
    }

    private fun matches(state: PrepState, desired: PrepState): Boolean =
        if (desired.uncooked) state.uncooked else state == desired
}
