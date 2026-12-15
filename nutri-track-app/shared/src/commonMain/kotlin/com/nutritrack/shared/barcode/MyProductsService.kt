package com.nutritrack.shared.barcode

import com.nutritrack.shared.data.toLong
import com.nutritrack.shared.db.Branded_serving
import com.nutritrack.shared.db.Food
import com.nutritrack.shared.db.Food_portion
import com.nutritrack.shared.db.NutriDatabase
import com.nutritrack.shared.db.Serving_weight
import com.nutritrack.shared.food.model.Nutrients
import com.nutritrack.shared.food.search.SearchQuery
import com.nutritrack.shared.label.AtwaterCheck
import com.nutritrack.shared.lite.EnergyDensity
import kotlin.time.Clock

/**
 * My products (UX foundation 8.3 "Recipes and my data"): the products the user added from a label.
 *
 * **Edit updates the product in place.** A diary entry keeps its own nutrient snapshot and a ready recipe version
 * keeps its own totals, so no logged day and no cooked pot changes; what changes is the next log, the next repeat,
 * a saved meal and a recipe still being built, which is what an edit is for. A new version per edit would leave
 * old rows that search must hide and Recent must skip, for no visible gain.
 *
 * **Delete is soft** (`active = 0`): the product leaves search, barcode lookup and this list, while diary entries,
 * saved meals and recipes that point at it stay intact. Undo turns it on again.
 */
class MyProductsService(
    private val db: NutriDatabase,
    private val energyDenseKcal: Double = EnergyDensity.DEFAULT_KCAL,
    private val clock: Clock = Clock.System,
) {
    private val q get() = db.foodQueries
    private val weights get() = db.diaryQueries

    /** A product of the user's: values per 100 g (or ml), the label serving if there is one, the barcode ([gtin] normalized). */
    data class MyProduct(
        val foodId: Long,
        val name: String,
        val gtin: String?,
        val basisUnit: String,
        val per100: Nutrients,
        val servingSize: Double?,
        val servingText: String?,
        /** Copied from Open Food Facts to be a recipe ingredient, not typed from the label. */
        val fromOpenFoodFacts: Boolean = false,
    )

    /** What a product was before an edit, so Undo puts back exactly that (rows as stored). */
    class Snapshot internal constructor(
        internal val food: Food,
        internal val serving: Branded_serving?,
        internal val portions: List<Food_portion>,
        internal val servingWeight: Serving_weight? = null,
    ) {
        val foodId: Long get() = food.id
    }

    sealed interface EditOutcome

    /** Saved; [previous] brings the old values back with [restore]. */
    data class Edited(val previous: Snapshot) : EditOutcome

    /** The values failed the Atwater check and the user has not confirmed them yet. */
    data class NeedsCheck(val check: AtwaterCheck.Result) : EditOutcome

    data object NotFound : EditOutcome

    /** Newest first. */
    fun list(): List<MyProduct> = q.userFoods().executeAsList().map { it.toMyProduct() }

    fun get(foodId: Long): MyProduct? =
        q.foodById(foodId).executeAsOneOrNull()?.takeIf { it.source == USER && it.active == 1L }?.toMyProduct()

    /**
     * Changes name, serving and values ([product].gtin is ignored: the barcode stays). The Atwater check warns as
     * when the product was added; [userConfirmed] saves anyway.
     */
    fun edit(foodId: Long, product: UserProductService.LabelProduct, userConfirmed: Boolean = false): EditOutcome {
        val v = product.values
        val check = AtwaterCheck.check(v.kcal, v.protein, v.fat, v.carbs)
        if (!check.passed && !userConfirmed) return NeedsCheck(check)
        return db.transactionWithResult {
            val previous = snapshot(foodId) ?: return@transactionWithResult NotFound
            val (size, per100, perServing) = UserProductService.storedValues(product)
            val name = product.name.trim()
            val serving = product.serving
            q.updateUserFood(
                name, SearchQuery.normalize(name), serving?.unit ?: previous.food.basis_unit, per100.kcal, per100.protein,
                per100.fat, per100.carbs, EnergyDensity.energyDense(per100.kcal, energyDenseKcal).toLong(), foodId,
            )
            q.deleteBrandedServingOf(foodId)
            q.deletePortionsOf(foodId)
            if (serving != null) {
                q.insertBrandedServing(foodId, size, serving.unit, serving.text, perServing.kcal, perServing.protein,
                    perServing.fat, perServing.carbs, previous.serving?.package_size)
                if (serving.unit == "g") q.insertPortion(foodId, "1 serving (${serving.text})", size, 1, 0)
            }
            // The weight of an ml serving: the label's when it prints one; a weight the user typed stays only while the
            // serving is the same; any other change drops it (it belonged to another serving).
            val old = previous.serving
            val sameServing = serving != null && old != null && old.serving_unit == serving.unit && old.serving_size == size
            when {
                serving?.unit == "ml" && serving.grams != null ->
                    weights.saveServingWeight(foodId, serving.grams, "label", clock.now().toEpochMilliseconds())
                sameServing && previous.servingWeight?.source == "user" -> Unit
                else -> weights.deleteServingWeight(foodId)
            }
            Edited(previous)
        }
    }

    /** Undo of an edit: the product as it was. */
    fun restore(previous: Snapshot) {
        db.transaction {
            val f = previous.food
            q.updateUserFood(f.name_en, f.search_name, f.basis_unit, f.kcal_100g, f.protein_100g, f.fat_100g, f.carbs_100g,
                f.energy_dense, f.id)
            q.deleteBrandedServingOf(f.id)
            q.deletePortionsOf(f.id)
            previous.serving?.let {
                q.insertBrandedServing(it.food_id, it.serving_size, it.serving_unit, it.household_text, it.kcal, it.protein,
                    it.fat, it.carbs, it.package_size)
            }
            for (p in previous.portions) q.insertPortion(p.food_id, p.description, p.gram_weight, p.is_default, p.seq)
            weights.deleteServingWeight(f.id)
            previous.servingWeight?.let { weights.saveServingWeight(it.food_id, it.grams, it.source, it.created_at) }
        }
    }

    /** Deletes a product (soft); false when it is not one of the user's. */
    fun delete(foodId: Long): Boolean {
        if (get(foodId) == null) return false
        q.setUserFoodActive(0, foodId)
        return true
    }

    /** Undo of [delete]. */
    fun undelete(foodId: Long) {
        q.setUserFoodActive(1, foodId)
    }

    private fun snapshot(foodId: Long): Snapshot? {
        val food = q.foodById(foodId).executeAsOneOrNull()?.takeIf { it.source == USER } ?: return null
        return Snapshot(food, q.brandedServing(foodId).executeAsOneOrNull(), q.portions(foodId).executeAsList(),
            weights.servingWeight(foodId).executeAsOneOrNull())
    }

    private fun Food.toMyProduct(): MyProduct {
        val serving = q.brandedServing(id).executeAsOneOrNull()
        return MyProduct(
            foodId = id,
            name = name_en,
            gtin = q.userBarcodeOf(id).executeAsOneOrNull(),
            basisUnit = basis_unit,
            per100 = Nutrients(kcal_100g, protein_100g, fat_100g, carbs_100g),
            servingSize = serving?.serving_size,
            servingText = serving?.household_text,
            fromOpenFoodFacts = q.userBarcodeOriginOf(id).executeAsOneOrNull()?.origin == UserProductService.ORIGIN_OFF,
        )
    }

    private companion object {
        const val USER = "user"
    }
}
