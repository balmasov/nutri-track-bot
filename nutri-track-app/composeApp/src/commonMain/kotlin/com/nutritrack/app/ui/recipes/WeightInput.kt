package com.nutritrack.app.ui.recipes

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.unit.dp
import com.nutritrack.app.resources.Res
import com.nutritrack.app.resources.amount_unit
import com.nutritrack.app.ui.components.AmountField
import com.nutritrack.app.ui.components.AmountFieldState
import com.nutritrack.app.ui.format.LocalFormatters
import com.nutritrack.shared.diary.model.DisplayUnit
import org.jetbrains.compose.resources.stringResource

/**
 * A weight being typed in grams or ounces: the field's text and its unit. Changing the unit shows the same weight
 * in the other unit, and the weight itself stays what it was until the number is edited: 300 g shown as
 * "10.58 oz" and switched back is 300 g, not the 299.9 g that the rounded ounces stand for.
 *
 * @param initialGrams the weight the field starts with (null: empty); it is exact until the text is edited too
 * @param shown writes grams as the text of a field in a unit: `Formatters.amountForInput`
 */
@Stable
internal class WeightFieldState(
    initialGrams: Double?,
    initialUnit: DisplayUnit,
    private val shown: (grams: Double?, unit: DisplayUnit) -> String,
) {
    val amount = AmountFieldState(shown(initialGrams, initialUnit))

    var unit by mutableStateOf(initialUnit)
        private set

    /** The weight behind a text that was not typed (the first value, or what a unit change wrote), with that text. */
    private var kept: Pair<String, Double>? = initialGrams?.let { amount.text to it }

    /** The weight in grams, the unit the domain stores; null while the field is empty or not a number. */
    val grams: Double? get() = kept?.takeIf { it.first == amount.text }?.second ?: amount.grams(unit)

    /** Shows the weight in [to]. */
    fun changeUnit(to: DisplayUnit) {
        if (to == unit) return
        val weight = grams
        unit = to
        amount.updateText(shown(weight, to))
        kept = weight?.let { amount.text to it }
    }

    companion object {
        fun saver(shown: (Double?, DisplayUnit) -> String): Saver<WeightFieldState, Any> = listSaver(
            save = { listOf(it.amount.text, it.unit.name, it.kept?.first, it.kept?.second) },
            restore = { saved ->
                WeightFieldState(null, DisplayUnit.valueOf(saved[1] as String), shown).apply {
                    amount.updateText(saved[0] as String)
                    val text = saved[2] as String?
                    val weight = saved[3] as Double?
                    kept = if (text != null && weight != null) text to weight else null
                }
            },
        )
    }
}

/** A weight field that starts with [initialGrams] shown in [unit] (null: empty); survives rotation. */
@Composable
internal fun rememberWeightFieldState(initialGrams: Double?, unit: DisplayUnit): WeightFieldState {
    val format = LocalFormatters.current
    return rememberSaveable(saver = WeightFieldState.saver(format::amountForInput)) {
        WeightFieldState(initialGrams, unit, format::amountForInput)
    }
}

/**
 * A weight typed in grams or ounces: the amount field and the two unit chips under it. Changing the unit keeps the
 * weight (1,240 g becomes 43.74 oz, not 1,240 oz); the caller reads `state.grams`, which is what is stored.
 *
 * @param errorText an error under the field; null shows the field's own "Enter a number" when needed
 * @param focusRequester gives the field the focus when the screen or sheet opens
 * @param onUnitChange told the new unit after the field changed to it, for a second field that shares the chips
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun WeightInput(
    state: WeightFieldState,
    label: String,
    modifier: Modifier = Modifier,
    errorText: String? = null,
    focusRequester: FocusRequester? = null,
    onDone: (() -> Unit)? = null,
    onUnitChange: ((DisplayUnit) -> Unit)? = null,
) {
    val format = LocalFormatters.current
    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        AmountField(
            state = state.amount,
            unitSymbol = format.units.of(state.unit),
            modifier = Modifier.fillMaxWidth().then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier),
            label = label,
            errorText = errorText,
            onDone = onDone,
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), itemVerticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(Res.string.amount_unit), style = MaterialTheme.typography.labelLarge)
            DisplayUnit.entries.forEach { u ->
                FilterChip(
                    selected = u == state.unit,
                    onClick = {
                        if (u != state.unit) {
                            state.changeUnit(u)
                            onUnitChange?.invoke(u)
                        }
                    },
                    label = { Text(format.units.of(u)) },
                )
            }
        }
    }
}
