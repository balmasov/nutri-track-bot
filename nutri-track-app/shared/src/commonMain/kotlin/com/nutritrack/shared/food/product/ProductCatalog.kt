package com.nutritrack.shared.food.product

import com.nutritrack.shared.barcode.UserProductService
import com.nutritrack.shared.data.FoodRepository
import com.nutritrack.shared.data.OffProductRepository
import com.nutritrack.shared.food.model.BrandedServing
import com.nutritrack.shared.food.model.FoodItem
import com.nutritrack.shared.food.model.FoodSource
import com.nutritrack.shared.food.model.Gtin
import com.nutritrack.shared.food.model.OffProduct
import com.nutritrack.shared.food.model.PrepState
import com.nutritrack.shared.label.ServingInput

/**
 * Resolves a [ProductRef] to a [Product]: foods of the `food` table with their label serving and package size
 * (`branded_serving`), or Open Food Facts products read from `off_product` (kept apart, ODbL).
 */
class ProductCatalog(
    private val foods: FoodRepository,
    private val offProducts: OffProductRepository,
    private val servingWeights: ServingWeights? = null,
) {

    fun find(ref: ProductRef): Product? = when (ref) {
        is ProductRef.Food -> foods.findById(ref.foodId)?.let(::of)
        is ProductRef.Off -> offProducts.find(ref.code)?.let(::of)
    }

    fun of(food: FoodItem): Product {
        val branded = foods.brandedServing(food.id)
        val serving = branded?.let(::labelServing)
        // The weight of an ml serving, when the label gave it or the user typed it (never a guessed density).
        val servingGrams = if (serving?.unit == "ml") servingWeights?.of(food.id)?.grams else null
        return Product(
            ProductRef.food(food.id), food.name, food.brand, food.source, food.confidence, food.state,
            food.basisUnit, food.per100, serving, branded?.packageSize, servingGrams,
            copiedFromOff = food.source == FoodSource.USER && foods.userProductOrigin(food.id) == UserProductService.ORIGIN_OFF,
            portions = HouseholdPortions.offered(food.source, food.basisUnit, foods.portions(food.id)),
        )
    }

    companion object {
        fun of(off: OffProduct): Product {
            val quantity = off.servingQuantity
            val unit = basisUnit(off)
            val serving = if (quantity != null && quantity > 0) {
                Product.LabelServing(quantity, unit, off.servingSize, off.per100.forGrams(quantity))
            } else {
                null
            }
            return Product(
                ProductRef.off(off.code), off.productName ?: Gtin.toEan13(off.code), off.brands, FoodSource.OFF,
                FoodSource.OFF.confidence, PrepState.AS_SOLD, unit, off.per100, serving, off.packageQuantity,
                servingGrams = servingGrams(off), direct = off.direct,
            )
        }

        /**
         * The unit of an Open Food Facts product: `ml` when its serving text is a volume ("1 portion (330 ml)",
         * "12 fl oz"; Open Food Facts gives a drink's values and serving quantity per 100 ml and in ml), else `g`.
         * Without a serving text nothing says it is a volume, so grams, as before. Never a guessed density.
         */
        fun basisUnit(off: OffProduct): String =
            if (off.servingQuantity?.let { it > 0 } == true && ServingInput.parse(off.servingSize)?.unit == "ml") "ml" else "g"

        /** The weight of a volume serving when the text also prints it ("1 tbsp (15 g / 14 ml)"). */
        fun servingGrams(off: OffProduct): Double? =
            if (basisUnit(off) == "ml") ServingInput.parse(off.servingSize)?.grams else null

        /** A label serving usable for "1 serving": a size in g/ml and a stored calorie value. */
        private fun labelServing(s: BrandedServing): Product.LabelServing? {
            val size = s.servingSize
            if (size == null || size <= 0 || s.perServing.kcal == null || (s.servingUnit != "g" && s.servingUnit != "ml")) {
                return null
            }
            val description = s.householdText?.takeUnless { it.equals("amount per serving", ignoreCase = true) }
            return Product.LabelServing(size, s.servingUnit, description, s.perServing)
        }
    }
}
