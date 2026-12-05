package com.nutritrack.shared.food.search

import com.nutritrack.shared.food.model.PrepState

/**
 * When the query names no state, the first page should show both an uncooked (raw/dry) and a cooked variant if
 * the candidates have them: "chicken breast" must offer raw and cooked breast.
 */
object StateDiversifier {
    fun diversify(ranked: List<FoodHit>, limit: Int, desiredState: PrepState?): List<FoodHit> {
        if (desiredState != null || ranked.size <= limit) return ranked
        val page = ranked.subList(0, limit).toMutableList()
        val rest = ranked.subList(limit, ranked.size).toMutableList()
        var protectedSlots = 0
        val wantedStates: List<(FoodHit) -> Boolean> = listOf(
            { hit -> hit.food.state.uncooked },
            { hit -> hit.food.state == PrepState.COOKED },
        )
        for (wanted in wantedStates) {
            if (page.any(wanted)) continue
            val candidate = rest.firstOrNull(wanted) ?: continue
            val replaceAt = page.size - 1 - protectedSlots
            if (replaceAt < 0) break
            rest.add(0, page[replaceAt])
            rest.remove(candidate)
            page[replaceAt] = candidate
            protectedSlots++
        }
        return page + rest
    }
}
