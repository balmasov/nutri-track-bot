package com.nutritrack.shared.barcode

import com.nutritrack.shared.data.toLong
import com.nutritrack.shared.db.Food
import com.nutritrack.shared.db.NutriDatabase
import com.nutritrack.shared.food.model.FoodSource
import com.nutritrack.shared.food.model.Gtin
import com.nutritrack.shared.food.model.Nutrients
import com.nutritrack.shared.food.model.PrepState
import com.nutritrack.shared.food.search.SearchQuery
import com.nutritrack.shared.label.AtwaterCheck
import com.nutritrack.shared.label.LabelInput
import com.nutritrack.shared.label.ServingInput
import com.nutritrack.shared.lite.EnergyDensity
import com.nutritrack.shared.util.roundTo
import kotlin.time.Clock

/**
 * "Add it from the label": checks the four label values with [AtwaterCheck] and saves a
 * `food(source = user, confidence = 1)` with its label serving and a barcode link (`food_barcode_user`).
 */
class UserProductService(
    private val db: NutriDatabase,
    private val clock: Clock,
    private val energyDenseKcal: Double = EnergyDensity.DEFAULT_KCAL,
) {
    /** Whether the typed values are per label serving or per 100 g/ml. */
    enum class Basis { PER_SERVING, PER_100 }

    /**
     * What the user typed from the label. [serving] is null when the label prints none (common on Russian labels):
     * then the values must be per 100 g, and the product gets no label serving and no "1 serving" portion.
     */
    data class LabelProduct(
        val gtin: String,
        val name: String,
        val serving: ServingInput.Serving?,
        val basis: Basis,
        val values: LabelInput.Values,
    ) {
        init {
            require(serving != null || basis == Basis.PER_100) { "Values per serving need the serving size" }
        }
    }

    sealed interface Outcome

    data class Saved(val foodId: Long, val gtin: String) : Outcome

    /** The values failed the Atwater check: ask the user to double-check (or save anyway). */
    data class NeedsCheck(val check: AtwaterCheck.Result, val values: LabelInput.Values) : Outcome

    /** Saves the product if the values pass the Atwater check, or anyway when [userConfirmed]. */
    fun submit(product: LabelProduct, userConfirmed: Boolean = false): Outcome {
        val v = product.values
        val check = AtwaterCheck.check(v.kcal, v.protein, v.fat, v.carbs)
        if (!check.passed && !userConfirmed) return NeedsCheck(check, v)
        return save(product, userConfirmed && !check.passed)
    }

    private fun save(p: LabelProduct, userConfirmed: Boolean): Saved {
        val gtin = Gtin.normalize(p.gtin) ?: throw IllegalArgumentException("Not a barcode: ${p.gtin}")
        require(p.name.isNotBlank()) { "A product needs a name" }
        val serving = p.serving
        val (size, per100Stored, perServingStored) = storedValues(p)
        val q = db.foodQueries
        val foodId = db.transactionWithResult {
            val id = q.nextFoodId().executeAsOne().coerceAtLeast(USER_ID_BASE)
            val name = p.name.trim()
            q.insertFood(
                Food(
                    id = id, source = FoodSource.USER.dbValue, source_ref = "user:$id", name_en = name, brand = null,
                    search_name = SearchQuery.normalize(name), state = PrepState.AS_SOLD.dbValue, cooking_method = null,
                    basis_unit = serving?.unit ?: "g", kcal_100g = per100Stored.kcal, protein_100g = per100Stored.protein,
                    fat_100g = per100Stored.fat, carbs_100g = per100Stored.carbs, fiber_100g = null, sugars_100g = null,
                    sodium_mg_100g = null, water_100g = null, energy_nutrient_id = null,
                    confidence = FoodSource.USER.confidence.toLong(), is_generic = 0,
                    energy_dense = EnergyDensity.energyDense(per100Stored.kcal, energyDenseKcal).toLong(),
                    superseded_by = null, active = 1,
                ),
            )
            if (serving != null) {
                q.insertBrandedServing(id, size, serving.unit, serving.text, perServingStored.kcal,
                    perServingStored.protein, perServingStored.fat, perServingStored.carbs, null)
                // A "1 serving" portion is a weight: an ml serving gets none (its weight is the label's, if printed).
                if (serving.unit == "g") q.insertPortion(id, "1 serving (${serving.text})", size, 1, 0)
                serving.grams?.let { db.diaryQueries.saveServingWeight(id, it, "label", clock.now().toEpochMilliseconds()) }
            }
            q.insertUserBarcode(gtin, id, userConfirmed.toLong(), clock.now().toEpochMilliseconds())
            id
        }
        return Saved(foodId, gtin)
    }

    companion object {
        /**
         * User products get ids from here on, so they never collide with reference foods of a later bundled
         * database (FDC ids are far below).
         */
        const val USER_ID_BASE = 1_000_000_000_000L

        /** What is stored for a label: the serving size (100 without one), per-100 values and per-serving values. */
        internal fun storedValues(p: LabelProduct): Triple<Double, Nutrients, Nutrients> {
            val size = p.serving?.size ?: 100.0
            val typed = Nutrients(p.values.kcal, p.values.protein, p.values.fat, p.values.carbs)
            val perServing = if (p.basis == Basis.PER_100) typed.forGrams(size) else typed
            val per100 = if (p.basis == Basis.PER_100) typed else typed.scale(100.0 / size)
            return Triple(size, round(per100, 10_000.0), round(perServing, 100.0))
        }

        /** Per-serving values to 0.01 (as typed); derived per-100 values to 0.0001 (no double rounding on display). */
        private fun round(n: Nutrients, scale: Double) =
            Nutrients(roundTo(n.kcal, scale), roundTo(n.protein, scale), roundTo(n.fat, scale), roundTo(n.carbs, scale))
    }
}
