package com.nutritrack.shared.food.off

import com.nutritrack.shared.food.model.Gtin
import com.nutritrack.shared.food.model.Nutrients
import com.nutritrack.shared.food.model.OffProduct
import com.nutritrack.shared.food.model.Plausibility
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/**
 * Maps an OFF product (API `product` object or dump line) to [OffProduct]. Uses the documented
 * `nutriments.*_100g` fields; energy from `energy-kcal_100g`, else converted from `energy-kj_100g` (kJ / 4.184).
 * Products without a barcode or energy, and physically impossible ones (more than 900 kcal or more than 105 g of
 * macros per 100 g), are rejected. `sodium_100g` is in grams and stored in mg. `product_quantity` (g/ml) is the
 * package size.
 */
object OffProductParser {
    const val US_TAG = "en:united-states"
    private const val KJ_PER_KCAL = 4.184

    fun parse(product: JsonElement?, origin: String): OffProduct? {
        if (product !is JsonObject) return null
        val code = Gtin.normalize(text(product, "code"))
        val nutriments = product["nutriments"] as? JsonObject ?: JsonObject(emptyMap())
        val kcal = number(nutriments, "energy-kcal_100g") ?: number(nutriments, "energy-kj_100g")?.let { it / KJ_PER_KCAL }
        if (code == null || kcal == null) return null
        val sodiumG = number(nutriments, "sodium_100g")
        val per100 = Nutrients(
            kcal, number(nutriments, "proteins_100g"), number(nutriments, "fat_100g"),
            number(nutriments, "carbohydrates_100g"), number(nutriments, "fiber_100g"), number(nutriments, "sugars_100g"),
            sodiumG?.let { it * 1000.0 },
        )
        if (!Plausibility.plausible(per100)) return null // e.g. per-serving values typed in as per 100 g
        val name = text(product, "product_name_en") ?: text(product, "product_name")
        val countries = (product["countries_tags"] as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }.orEmpty()
        val modified = (product["last_modified_t"] as? JsonPrimitive)?.contentOrNull?.toLongOrNull()
        return OffProduct(
            code, name, text(product, "brands"), per100, text(product, "serving_size"),
            number(product, "serving_quantity"), countries.takeIf { it.isNotEmpty() }?.joinToString(","), modified,
            origin, packageQuantity(product),
        )
    }

    /** `product_quantity` when it is a weight or volume in g/ml (the unit defaults to g). */
    fun packageQuantity(product: JsonObject): Double? {
        val quantity = number(product, "product_quantity")
        val unit = text(product, "product_quantity_unit")
        if (quantity == null || quantity <= 0 || quantity > 100_000) return null
        return if (unit == null || unit.equals("g", ignoreCase = true) || unit.equals("ml", ignoreCase = true)) quantity else null
    }

    fun soldInUs(product: OffProduct): Boolean = product.countriesTags?.contains(US_TAG) == true

    private fun text(node: JsonObject, field: String): String? {
        val value = node[field]
        if (value == null || value is JsonNull || value !is JsonPrimitive) return null
        return value.content.trim().takeIf { it.isNotEmpty() }
    }

    private fun number(node: JsonObject, field: String): Double? {
        val value = node[field] as? JsonPrimitive ?: return null
        if (value is JsonNull) return null
        val result = value.content.trim().toDoubleOrNull() ?: return null
        return result.takeIf { it.isFinite() }
    }
}
