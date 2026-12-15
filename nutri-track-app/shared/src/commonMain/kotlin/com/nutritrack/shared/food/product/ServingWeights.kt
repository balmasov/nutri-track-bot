package com.nutritrack.shared.food.product

import com.nutritrack.shared.db.NutriDatabase
import kotlin.time.Clock

/**
 * The weight of one label serving of a product measured by volume (`serving_weight`): from the label when it gives
 * both ("1 cup (240 ml / 258 g)"), or typed by the user (to use the product in a recipe, which adds up grams). The
 * app never guesses a density; without this weight an ml product has no weight.
 */
class ServingWeights(private val db: NutriDatabase, private val clock: Clock) {
    private val q get() = db.diaryQueries

    enum class Source { LABEL, USER;
        val dbValue: String get() = name.lowercase()
    }

    data class Weight(val grams: Double, val source: Source)

    fun of(foodId: Long): Weight? = q.servingWeight(foodId).executeAsOneOrNull()?.let { row ->
        Weight(row.grams, Source.entries.firstOrNull { it.dbValue == row.source } ?: Source.USER)
    }

    /** Stores the weight of one serving of [foodId]; [grams] must be positive. */
    fun save(foodId: Long, grams: Double, source: Source = Source.USER) {
        require(grams > 0) { "A serving weighs something" }
        q.saveServingWeight(foodId, grams, source.dbValue, clock.now().toEpochMilliseconds())
    }

    fun remove(foodId: Long) {
        q.deleteServingWeight(foodId)
    }
}
