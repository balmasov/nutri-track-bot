package com.nutritrack.shared.food.rawcooked

import com.nutritrack.shared.data.FoodRepository
import com.nutritrack.shared.db.NutriDatabase
import com.nutritrack.shared.db.User_yield
import kotlin.time.Clock
import kotlin.time.Instant

/**
 * My yields (UX foundation 8.3 "Recipes and my data"): every food with a raw → cooked factor of the user's, the
 * factor in use and where it comes from.
 *
 * The priority stays as in [YieldFactors]: measured cooks (the median of the last three) come before a typed factor.
 * So editing stores a typed factor, which is used while the food has no measured cook; the screen says so. Deleting
 * forgets every factor of the user's for that food (the app then falls back to the reference yield, or asks to weigh
 * once); Undo puts the same rows back.
 */
class MyYieldsService(
    private val db: NutriDatabase,
    private val foods: FoodRepository,
    private val clock: Clock,
) {
    private val q get() = db.recipeQueries

    /**
     * One food: [factor] is the one in use (measured median, else the typed one); [measuredCount] measured cooks are
     * kept (the median uses up to three); [typed] is the user's typed factor, if any, and [typedInUse] whether it is
     * the one used.
     */
    data class MyYield(
        val foodId: Long,
        val name: String,
        val factor: YieldFactor,
        val measuredCount: Int,
        val typed: Double?,
    ) {
        val typedInUse: Boolean get() = factor.source == YieldFactor.Source.MANUAL
    }

    /** What a food's factors were before a delete or an edit, for Undo. */
    class Snapshot internal constructor(internal val foodId: Long, internal val rows: List<User_yield>)

    /** Latest change first. */
    fun list(): List<MyYield> = q.foodsWithUserYields().executeAsList().mapNotNull { get(it.food_id) }

    fun get(foodId: Long): MyYield? {
        val rows = q.userYieldsOf(foodId).executeAsList()
        if (rows.isEmpty()) return null
        val name = foods.findById(foodId)?.name ?: return null
        val measured = rows.filter { it.source == MEASURED }.map { it.stored() }
        val typed = rows.filter { it.source == MANUAL }.maxWithOrNull(compareBy<User_yield> { it.measured_at }.thenBy { it.id })
        val factor = YieldFactors.choose(measured, typed?.stored(), null) ?: return null
        return MyYield(foodId, name, factor, measured.size, typed?.factor)
    }

    /** Stores a typed factor for the food; null when it is not plausible. Undo: [restore] with the returned value. */
    fun setTyped(foodId: Long, factor: Double): Snapshot? {
        if (!YieldFactors.plausible(factor)) return null
        return db.transactionWithResult {
            val before = Snapshot(foodId, q.userYieldsOf(foodId).executeAsList())
            q.insertYield(foodId, factor, MANUAL, clock.now().toEpochMilliseconds(), null)
            before
        }
    }

    /**
     * Stores a measurement: the food weighed once uncooked ([rawGrams]) and once cooked ([cookedGrams]), as from the
     * amount sheet's "Enter both weights". It counts like the measured cook of a one-ingredient recipe. Null when the
     * factor they make is not plausible (the screen shows the range). Undo: [restore] with the returned value.
     */
    fun addMeasured(foodId: Long, rawGrams: Double, cookedGrams: Double): Snapshot? {
        if (rawGrams <= 0 || cookedGrams <= 0) return null
        val factor = cookedGrams / rawGrams
        if (!YieldFactors.plausible(factor)) return null
        return db.transactionWithResult {
            val before = Snapshot(foodId, q.userYieldsOf(foodId).executeAsList())
            q.insertYield(foodId, factor, MEASURED, clock.now().toEpochMilliseconds(), null)
            before
        }
    }

    /** Forgets every factor of the user's for the food; null when there was none. */
    fun delete(foodId: Long): Snapshot? = db.transactionWithResult {
        val rows = q.userYieldsOf(foodId).executeAsList()
        if (rows.isEmpty()) return@transactionWithResult null
        q.deleteUserYieldsOf(foodId)
        Snapshot(foodId, rows)
    }

    /** Puts a food's factors back as they were. */
    fun restore(snapshot: Snapshot) {
        db.transaction {
            q.deleteUserYieldsOf(snapshot.foodId)
            for (r in snapshot.rows) q.restoreUserYield(r.id, r.food_id, r.factor, r.source, r.measured_at, r.recipe_version_id)
        }
    }

    private fun User_yield.stored() = YieldFactors.Stored(factor, Instant.fromEpochMilliseconds(measured_at))

    private companion object {
        const val MEASURED = "measured"
        const val MANUAL = "manual"
    }
}
