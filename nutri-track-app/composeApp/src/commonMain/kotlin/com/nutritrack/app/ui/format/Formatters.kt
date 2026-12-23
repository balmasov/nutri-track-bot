package com.nutritrack.app.ui.format

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import com.nutritrack.app.resources.Res
import com.nutritrack.app.resources.locale_tag
import com.nutritrack.app.resources.unit_g
import com.nutritrack.app.resources.unit_kcal
import com.nutritrack.app.resources.unit_oz
import com.nutritrack.app.ui.text.stringResource
import com.nutritrack.shared.diary.model.DisplayUnit
import com.nutritrack.shared.diary.model.Units

/** Unit symbols of the current UI language ("g", "oz", "kcal" / "г", "унц.", "ккал"). */
data class UnitSymbols(val gram: String, val ounce: String, val kcal: String) {
    fun of(unit: DisplayUnit): String = if (unit == DisplayUnit.OZ) ounce else gram
}

/**
 * Everything a screen needs to turn a domain value into text. Get it with `LocalFormatters.current`; never build
 * number or date strings by hand, and never call `toString()` on a `Double` for display.
 *
 * Amounts are stored in grams; `amount…` functions convert to the unit the user chose. An unknown value
 * (`null`) is shown as "–", never as 0.
 */
class Formatters(
    val conventions: FormatConventions,
    val units: UnitSymbols,
) {
    val numbers = NumberFormatter(conventions)
    val dates = DateFormatter(conventions)

    /** "1,450". A value below 0 is shown as 0 (see [shownNutrient]). */
    fun kcal(value: Double?): String = numbers.whole(shownNutrient(value))

    /** "1,450 kcal" (no-break space) */
    fun kcalWithUnit(value: Double?): String = withUnit(kcal(value), units.kcal)

    /** Grams of protein, fat or carbs: "92.5". A value below 0 is shown as 0 (see [shownNutrient]). */
    fun macro(grams: Double?): String = numbers.decimal(shownNutrient(grams), MACRO_FRACTION_DIGITS)

    /** "92.5 g" */
    fun macroWithUnit(grams: Double?): String = withUnit(macro(grams), units.gram)

    /** An amount of food in the user's unit, number only: 150 g → "150" or "5.29". */
    fun amount(grams: Double?, unit: DisplayUnit): String =
        numbers.decimal(grams?.let { Units.fromGrams(it, unit) }, fractionDigits(unit))

    /** "150 g" / "5.29 oz" */
    fun amountWithUnit(grams: Double?, unit: DisplayUnit): String = withUnit(amount(grams, unit), units.of(unit))

    /** The same amount as text for an input field: no thousands grouping, an unknown amount is empty. */
    fun amountForInput(grams: Double?, unit: DisplayUnit): String =
        if (grams == null) "" else numbers.decimal(Units.fromGrams(grams, unit), fractionDigits(unit), grouping = false)

    /** Calories or a macro as text for an input field: one decimal, no thousands grouping, unknown is empty. */
    fun valueForInput(value: Double?): String =
        if (value == null) "" else numbers.decimal(value, MACRO_FRACTION_DIGITS, grouping = false)

    /** Joins a formatted number and a unit symbol with a no-break space, so they never split across lines. */
    fun withUnit(number: String, symbol: String): String = "$number$NBSP$symbol"

    private fun fractionDigits(unit: DisplayUnit): Int =
        if (unit == DisplayUnit.OZ) OUNCE_FRACTION_DIGITS else GRAM_FRACTION_DIGITS

    private companion object {
        const val MACRO_FRACTION_DIGITS = 1
        const val GRAM_FRACTION_DIGITS = 1
        const val OUNCE_FRACTION_DIGITS = 2
    }
}

/**
 * The nutrient value to show for a stored one: below 0 it is 0, anything else (including `null`, unknown) as is.
 *
 * USDA computes "carbohydrate by difference" as 100 g minus the other parts, which can come out slightly negative
 * (-0.43 g for raw chicken breast with skin). The stored value and the diary snapshots keep it unchanged; only what
 * the user sees is clamped, as in the Mini App. Every nutrient on screen goes through [Formatters.kcal] and
 * [Formatters.macro], which call this.
 */
fun shownNutrient(value: Double?): Double? = if (value != null && value < 0.0) 0.0 else value

/** Provided by `NutriTheme`. */
val LocalFormatters = staticCompositionLocalOf<Formatters> {
    error("No Formatters: wrap the content in NutriTheme")
}

/**
 * Formatters for the language the string resources resolve to. The week starts as the phone's region says
 * ([regionalFirstDayOfWeek]); without that, as the language does.
 */
@Composable
fun rememberFormatters(): Formatters {
    val tag = stringResource(Res.string.locale_tag)
    val symbols = UnitSymbols(
        gram = stringResource(Res.string.unit_g),
        ounce = stringResource(Res.string.unit_oz),
        kcal = stringResource(Res.string.unit_kcal),
    )
    val regionalFirstDay = regionalFirstDayOfWeek()
    return remember(tag, symbols, regionalFirstDay) {
        val conventions = FormatConventions.forLocaleTag(tag)
        val firstDay = regionalFirstDay ?: conventions.firstDayOfWeek
        Formatters(conventions.copy(firstDayOfWeek = firstDay), symbols)
    }
}
