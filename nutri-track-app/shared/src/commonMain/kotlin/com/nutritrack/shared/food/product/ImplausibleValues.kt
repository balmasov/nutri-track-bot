package com.nutritrack.shared.food.product

import com.nutritrack.shared.food.model.FoodSource
import com.nutritrack.shared.food.model.Plausibility
import com.nutritrack.shared.label.AtwaterCheck

/**
 * "These values look wrong" (UX foundation 3.4, 8.3): product data that fails the plausibility check. Two checks,
 * both already used elsewhere, no new numbers:
 * - [Plausibility]: physical limits (more than 900 kcal or more than 105 g of macros per 100 g), for any product
 *   that isn't the user's own;
 * - [AtwaterCheck], as the label form uses it, for Open Food Facts data with all four values: the stated kcal and
 *   4P + 4C + 9F must agree within max(15 %, 20 kcal). Community data has typos (kJ typed as kcal, a value per
 *   serving next to values per 100 g) that the limits miss. FDC Branded label data is not held to it: alcohol,
 *   sugar alcohols and fibre legitimately break the general factors, and USDA has checked those labels.
 * The user's own products never look wrong: they were typed (and confirmed) by the user, an Open Food Facts copy too.
 */
object ImplausibleValues {
    fun of(product: Product): Boolean {
        if (product.source == FoodSource.USER) return false
        if (!Plausibility.plausible(product.per100)) return true
        if (product.source != FoodSource.OFF) return false
        val v = product.per100
        val kcal = v.kcal ?: return false
        val protein = v.protein ?: return false
        val fat = v.fat ?: return false
        val carbs = v.carbs ?: return false
        return !AtwaterCheck.check(kcal, protein, fat, carbs).passed
    }
}
