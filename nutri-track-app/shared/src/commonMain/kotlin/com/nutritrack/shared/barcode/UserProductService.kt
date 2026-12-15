package com.nutritrack.shared.barcode

import com.nutritrack.shared.data.OffProductRepository
import com.nutritrack.shared.data.toLong
import com.nutritrack.shared.db.Food
import com.nutritrack.shared.db.NutriDatabase
import com.nutritrack.shared.food.product.ProductCatalog
import com.nutritrack.shared.food.product.ProductRef
import com.nutritrack.shared.food.product.ServingWeights
import com.nutritrack.shared.food.model.FoodSource
import com.nutritrack.shared.food.model.Gtin
import com.nutritrack.shared.food.model.Nutrients
import com.nutritrack.shared.food.model.OffProduct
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
            val id = insertFood(p.name.trim(), brand = null, basisUnit = serving?.unit ?: "g", per100Stored)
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

    /**
     * The food a product is as a recipe ingredient (S3-01 part 3): a food is itself; an Open Food Facts product is
     * copied into the user's products (the tables of Add from label) with its barcode and the origin "off", and
     * picked again it reuses that copy. A product of the user's with the same barcode is reused as it is: the
     * barcode lookup finds it first anyway. Null when the Open Food Facts product is not on the phone.
     */
    fun ingredientFood(ref: ProductRef): Long? = when (ref) {
        is ProductRef.Food -> ref.foodId
        is ProductRef.Off -> db.transactionWithResult {
            val gtin = Gtin.normalize(ref.code) ?: ref.code
            db.foodQueries.userProductByBarcode(gtin).executeAsOneOrNull()?.id
                ?: OffProductRepository(db, clock).find(ref.code)?.let { copy(it, gtin) }
        }
    }

    /** Copies [off] (values per 100 g, its label serving and package) into the user's products under [gtin]. */
    private fun copy(off: OffProduct, gtin: String): Long {
        val q = db.foodQueries
        val name = off.productName?.trim()?.takeIf { it.isNotEmpty() } ?: Gtin.toEan13(off.code)
        val unit = ProductCatalog.basisUnit(off)
        val id = insertFood(name, off.brands?.trim()?.takeIf { it.isNotEmpty() }, unit, off.per100)
        val quantity = off.servingQuantity
        val packageSize = off.packageQuantity?.takeIf { it > 0 }
        if (quantity != null && quantity > 0) {
            val perServing = off.per100.forGrams(quantity)
            q.insertBrandedServing(id, quantity, unit, off.servingSize, perServing.kcal, perServing.protein,
                perServing.fat, perServing.carbs, packageSize)
            // A portion is a weight: a volume serving gets none, only its printed weight if there is one (part 2).
            if (unit == "g") q.insertPortion(id, "1 serving${off.servingSize?.let { " ($it)" } ?: ""}", quantity, 1, 0)
            ProductCatalog.servingGrams(off)?.let {
                db.diaryQueries.saveServingWeight(id, it, ServingWeights.Source.LABEL.dbValue, clock.now().toEpochMilliseconds())
            }
        } else if (packageSize != null) {
            q.insertBrandedServing(id, null, null, null, null, null, null, null, packageSize)
        }
        q.insertCopiedBarcode(gtin, id, clock.now().toEpochMilliseconds(), ORIGIN_OFF)
        return id
    }

    private fun insertFood(name: String, brand: String?, basisUnit: String, per100: Nutrients): Long {
        val q = db.foodQueries
        val id = q.nextFoodId().executeAsOne().coerceAtLeast(USER_ID_BASE)
        q.insertFood(
            Food(
                id = id, source = FoodSource.USER.dbValue, source_ref = "user:$id", name_en = name, brand = brand,
                search_name = SearchQuery.normalize(name), state = PrepState.AS_SOLD.dbValue, cooking_method = null,
                basis_unit = basisUnit, kcal_100g = per100.kcal, protein_100g = per100.protein,
                fat_100g = per100.fat, carbs_100g = per100.carbs, fiber_100g = per100.fiber, sugars_100g = per100.sugars,
                sodium_mg_100g = per100.sodiumMg, water_100g = null, energy_nutrient_id = null,
                confidence = FoodSource.USER.confidence.toLong(), is_generic = 0,
                energy_dense = EnergyDensity.energyDense(per100.kcal, energyDenseKcal).toLong(),
                superseded_by = null, active = 1,
            ),
        )
        return id
    }

    companion object {
        /**
         * User products get ids from here on, so they never collide with reference foods of a later bundled
         * database (FDC ids are far below).
         */
        const val USER_ID_BASE = 1_000_000_000_000L

        /** `food_barcode_user.origin` of a product copied from Open Food Facts. */
        const val ORIGIN_OFF = "off"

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
