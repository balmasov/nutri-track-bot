package com.nutritrack.app.ui.format

import androidx.compose.runtime.Composable
import com.nutritrack.app.resources.Res
import com.nutritrack.app.resources.spoken_grams
import com.nutritrack.app.resources.spoken_grams_fraction
import com.nutritrack.app.resources.spoken_kcal
import com.nutritrack.app.resources.spoken_kcal_fraction
import com.nutritrack.app.resources.spoken_ounces
import com.nutritrack.app.resources.spoken_ounces_fraction
import com.nutritrack.shared.diary.model.DisplayUnit
import com.nutritrack.shared.diary.model.Units
import com.nutritrack.shared.util.roundHalfUp
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/** Units written as words, for screen-reader descriptions. On screen use the symbols from `Formatters`. */
enum class SpokenUnit { GRAMS, OUNCES, KCAL }

/**
 * "92 grams", "1 gram", "1.5 grams" / «92 грамма», «5 граммов», «1,5 грамма». A whole number picks its plural
 * form; any decimal takes the fraction string (CLDR category "other", the genitive singular in Russian).
 */
@Composable
fun spokenQuantity(value: Double, unit: SpokenUnit, maxFractionDigits: Int = 1): String {
    val number = LocalFormatters.current.numbers.decimal(value, maxFractionDigits)
    val whole = wholeQuantityOrNull(value, maxFractionDigits)
    return when (unit) {
        SpokenUnit.GRAMS ->
            if (whole != null) pluralStringResource(Res.plurals.spoken_grams, whole, number)
            else stringResource(Res.string.spoken_grams_fraction, number)
        SpokenUnit.OUNCES ->
            if (whole != null) pluralStringResource(Res.plurals.spoken_ounces, whole, number)
            else stringResource(Res.string.spoken_ounces_fraction, number)
        SpokenUnit.KCAL ->
            if (whole != null) pluralStringResource(Res.plurals.spoken_kcal, whole, number)
            else stringResource(Res.string.spoken_kcal_fraction, number)
    }
}

/** An amount stored in grams, spoken in the user's unit: "150 grams" / "5.29 ounces". */
@Composable
fun spokenAmount(grams: Double, unit: DisplayUnit): String =
    if (unit == DisplayUnit.OZ) spokenQuantity(Units.fromGrams(grams, unit), SpokenUnit.OUNCES, maxFractionDigits = 2)
    else spokenQuantity(grams, SpokenUnit.GRAMS)

/** The integer [value] is displayed as when rounded to [maxFractionDigits], or `null` if it shows a fraction. */
internal fun wholeQuantityOrNull(value: Double, maxFractionDigits: Int): Int? {
    var scale = 1.0
    repeat(maxFractionDigits) { scale *= 10 }
    val scaled = roundHalfUp(value * scale)
    if (scaled < 0 || scaled % scale != 0.0) return null
    val whole = scaled / scale
    return if (whole <= Int.MAX_VALUE) whole.toInt() else null
}
