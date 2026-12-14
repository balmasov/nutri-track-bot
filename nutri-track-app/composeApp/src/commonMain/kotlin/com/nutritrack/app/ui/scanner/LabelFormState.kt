package com.nutritrack.app.ui.scanner

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.nutritrack.app.ui.components.AmountFieldState
import com.nutritrack.shared.barcode.UserProductService
import com.nutritrack.shared.barcode.UserProductService.Basis
import com.nutritrack.shared.food.product.Product
import com.nutritrack.shared.label.AtwaterCheck
import com.nutritrack.shared.label.LabelField
import com.nutritrack.shared.label.LabelInput
import com.nutritrack.shared.label.LabelLayout
import com.nutritrack.shared.label.ServingInput

/**
 * "Add from label" (UX foundation 3.4): the name, the serving size as printed ("1/4 cup (40g)", "8 fl oz", "30 g"),
 * whether the values are per serving or per 100 g, and the four values in the order of the label in the user's
 * language. A mismatch of the values with their calories (the Atwater check) is a warning only: saving is never
 * blocked by it.
 *
 * @param gtin the barcode the product is saved under
 * @param languageTag the app's language: the order of the values and whether they are per serving (EN) or per
 * 100 g (RU) at first
 * @param prefill a product whose values looked wrong or that can't be an ingredient: its name, serving and values
 * per 100 g to start from (each value only when it is known)
 * @param number writes a prefilled value as field text (`Formatters.numbers.decimal`, no grouping)
 * @param asTyped a product of the user's being edited: a product with a label serving starts per serving, with the
 * values as the user typed them, so they are not rounded through per-100 values
 */
@Stable
class LabelFormState(
    val gtin: String,
    languageTag: String,
    prefill: Product? = null,
    asTyped: Boolean = false,
    number: (Double) -> String = { it.toString() },
) {
    private val perServing = if (asTyped) prefill?.serving?.perServing else null

    /** The four values in label order. */
    val order: List<LabelField> = LabelLayout.order(languageTag)

    var name by mutableStateOf(prefill?.diaryName().orEmpty())

    var servingText by mutableStateOf(
        prefill?.serving?.let { s -> s.description?.takeIf { it.isNotBlank() } ?: "${number(s.size)} ${s.unit}" }.orEmpty(),
    )

    /** Values of a prefilled product are per 100 g (per serving when [asTyped]); otherwise the label's own basis for the language. */
    var basis by mutableStateOf(
        when {
            perServing != null -> Basis.PER_SERVING
            prefill != null -> Basis.PER_100
            else -> LabelLayout.defaultBasis(languageTag)
        },
    )

    private val fields: Map<LabelField, AmountFieldState> = LabelField.entries.associateWith { field ->
        val value = (perServing ?: prefill?.per100)?.let {
            when (field) {
                LabelField.KCAL -> it.kcal
                LabelField.FAT -> it.fat
                LabelField.CARBS -> it.carbs
                LabelField.PROTEIN -> it.protein
            }
        }
        AmountFieldState(value?.let(number).orEmpty())
    }

    fun field(field: LabelField): AmountFieldState = fields.getValue(field)

    private fun value(field: LabelField): Double? = field(field).amount

    /** The serving as parsed from what was typed; null when nothing is typed or no amount can be read from it. */
    val serving: ServingInput.Serving?
        get() = if (servingText.isBlank()) null else ServingInput.parse(servingText)

    /** Something is typed as the serving and no amount can be read from it ("1 cup" without grams). */
    val servingError: Boolean get() = servingText.isNotBlank() && serving == null

    /** The Atwater check once all four values are there; null before. */
    val check: AtwaterCheck.Result?
        get() {
            val kcal = value(LabelField.KCAL) ?: return null
            val fat = value(LabelField.FAT) ?: return null
            val carbs = value(LabelField.CARBS) ?: return null
            val protein = value(LabelField.PROTEIN) ?: return null
            return AtwaterCheck.check(kcal, protein, fat, carbs)
        }

    /** "These numbers add up to 104 kcal, the label says 120": the check failed. A warning, never a block. */
    val mismatch: AtwaterCheck.Result? get() = check?.takeIf { !it.passed }

    /** What is saved, or null while something is missing (the Save button is off). */
    fun product(): UserProductService.LabelProduct? {
        val trimmed = name.trim().takeIf { it.isNotEmpty() } ?: return null
        // No serving printed (common on Russian labels) is fine with values per 100 g; per serving needs one.
        if (servingError) return null
        val size = serving
        if (size == null && basis != Basis.PER_100) return null
        val values = LabelInput.Values(
            kcal = value(LabelField.KCAL) ?: return null,
            fat = value(LabelField.FAT) ?: return null,
            carbs = value(LabelField.CARBS) ?: return null,
            protein = value(LabelField.PROTEIN) ?: return null,
        )
        return UserProductService.LabelProduct(gtin, trimmed, size, basis, values)
    }
}
