package com.nutritrack.shared.food.rawcooked

import com.nutritrack.shared.db.NutriDatabase
import kotlin.time.Instant

/**
 * The user's factors in `user_yield` (measured: from single-ingredient recipes; manual: typed by the user) and
 * the reference yield of a raw/cooked pair.
 */
class YieldRepository(private val db: NutriDatabase) {
    private val q get() = db.recipeQueries

    /** The latest [YieldFactors.MEASURED_COUNT] measured factors of a food, latest first. */
    fun measured(foodId: Long): List<YieldFactors.Stored> =
        q.measuredYields(foodId, YieldFactors.MEASURED_COUNT.toLong()).executeAsList()
            .map { YieldFactors.Stored(it.factor, Instant.fromEpochMilliseconds(it.measured_at)) }

    /** The latest manual factor of a food. */
    fun manual(foodId: Long): YieldFactors.Stored? = q.manualYield(foodId).executeAsOneOrNull()
        ?.let { YieldFactors.Stored(it.factor, Instant.fromEpochMilliseconds(it.measured_at)) }

    /** Whether the user has any factor (measured or manual) for the food. */
    fun hasAny(foodId: Long): Boolean = q.countYields(foodId).executeAsOne() > 0

    fun saveManual(foodId: Long, factor: Double, at: Instant) {
        q.insertYield(foodId, factor, MANUAL, at.toEpochMilliseconds(), null)
    }

    /** A measured factor: of a one-ingredient recipe, or weighed once dry and once cooked ([recipeVersionId] null). */
    fun saveMeasured(foodId: Long, factor: Double, at: Instant, recipeVersionId: Long?) {
        q.insertYield(foodId, factor, MEASURED, at.toEpochMilliseconds(), recipeVersionId)
    }

    /** Reference yield of the pair [rawFoodId] → [cookedFoodId]. */
    fun reference(rawFoodId: Long, cookedFoodId: Long): YieldFactors.Reference? =
        db.foodQueries.referenceYield(rawFoodId, cookedFoodId).executeAsOneOrNull()
            ?.let { YieldFactors.Reference(it.yield_factor, it.source) }

    private companion object {
        const val MEASURED = "measured"
        const val MANUAL = "manual"
    }
}
