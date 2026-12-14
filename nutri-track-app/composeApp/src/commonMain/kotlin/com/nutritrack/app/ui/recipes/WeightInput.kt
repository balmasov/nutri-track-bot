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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.unit.dp
import com.nutritrack.app.resources.Res
import com.nutritrack.app.resources.amount_unit
import com.nutritrack.app.ui.components.AmountField
import com.nutritrack.app.ui.components.UnitAmountState
import com.nutritrack.app.ui.format.LocalFormatters
import com.nutritrack.shared.diary.model.DisplayUnit
import com.nutritrack.shared.diary.model.Units
import org.jetbrains.compose.resources.stringResource

/**
 * A weight being typed in grams or ounces. Changing the unit keeps the weight exactly ([UnitAmountState]): 300 g
 * shown as "10.58 oz" and switched back is 300 g.
 */
internal typealias WeightFieldState = UnitAmountState<DisplayUnit>

/** @param shown writes grams as the text of a field in a unit: `Formatters.amountForInput` */
internal fun weightFieldState(
    initialGrams: Double?,
    unit: DisplayUnit,
    shown: (grams: Double?, unit: DisplayUnit) -> String,
): WeightFieldState = UnitAmountState(initialGrams, unit, shown, Units::toGrams)

/** A weight field that starts with [initialGrams] shown in [unit] (null: empty); survives rotation. */
@Composable
internal fun rememberWeightFieldState(initialGrams: Double?, unit: DisplayUnit): WeightFieldState {
    val format = LocalFormatters.current
    return rememberSaveable(saver = UnitAmountState.saver(format::amountForInput, Units::toGrams, { it.name }, DisplayUnit::valueOf)) {
        weightFieldState(initialGrams, unit, format::amountForInput)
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
