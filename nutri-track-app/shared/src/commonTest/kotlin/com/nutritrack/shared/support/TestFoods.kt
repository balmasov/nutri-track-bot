package com.nutritrack.shared.support

import com.nutritrack.shared.food.model.FoodItem
import com.nutritrack.shared.food.model.FoodSource
import com.nutritrack.shared.food.model.Nutrients
import com.nutritrack.shared.food.model.PrepState
import com.nutritrack.shared.food.search.FoodHit

object TestFoods {
    fun food(
        id: Long, name: String, source: FoodSource = FoodSource.FDC_SR_LEGACY, state: PrepState = PrepState.UNKNOWN,
        per100: Nutrients = Nutrients.EMPTY, brand: String? = null, basisUnit: String = "g",
    ) = FoodItem(id, source, id.toString(), name, brand, state, null, basisUnit, per100, 1008, source.confidence, source.generic)

    fun hit(id: Long, name: String, source: FoodSource, state: PrepState, kcal: Double?, match: Int = FoodHit.NAME) =
        FoodHit(food(id, name, source, state, Nutrients(kcal, null, null, null)), match)
}
