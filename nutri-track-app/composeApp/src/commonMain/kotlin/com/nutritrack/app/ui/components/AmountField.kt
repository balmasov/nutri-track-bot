package com.nutritrack.app.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import com.nutritrack.app.resources.Res
import com.nutritrack.app.resources.amount_error
import com.nutritrack.app.resources.amount_label
import com.nutritrack.app.ui.format.AmountParser
import com.nutritrack.app.ui.format.LocalFormatters
import com.nutritrack.app.ui.theme.tabular
import com.nutritrack.shared.diary.model.DisplayUnit
import com.nutritrack.shared.diary.model.Units
import org.jetbrains.compose.resources.stringResource

/** The text of an [AmountField] and the number it stands for. Create it with [rememberAmountFieldState]. */
@Stable
class AmountFieldState(initialText: String = "") {
    var text by mutableStateOf(AmountParser.sanitize(initialText))
        private set

    /** The typed number in the field's unit, or `null` while the field is empty or not a number. */
    val amount: Double? get() = AmountParser.parse(text)

    /** Something is typed and it is not a number. An empty field is not an error; disable "Save" instead. */
    val isError: Boolean get() = text.isNotEmpty() && amount == null

    /** The typed amount in grams, the unit the domain stores. */
    fun grams(unit: DisplayUnit): Double? = amount?.let { Units.toGrams(it, unit) }

    /** Replaces the text, keeping only what the field accepts (digits and one "," or "."). */
    fun updateText(value: String) {
        text = AmountParser.sanitize(value)
    }

    companion object {
        val Saver: Saver<AmountFieldState, String> = Saver(save = { it.text }, restore = { AmountFieldState(it) })
    }
}

/** State prefilled with [initialGrams] shown in [unit] (e.g. the last-used amount); survives rotation. */
@Composable
fun rememberAmountFieldState(initialGrams: Double? = null, unit: DisplayUnit = DisplayUnit.G): AmountFieldState {
    val format = LocalFormatters.current
    return rememberSaveable(saver = AmountFieldState.Saver) {
        AmountFieldState(format.amountForInput(initialGrams, unit))
    }
}

/**
 * A numeric field for an amount of food. It opens the decimal keyboard, accepts "," and "." in any language,
 * drops everything else, and shows the unit symbol after the number.
 *
 * @param unitSymbol the symbol after the number: `formatters.units.of(displayUnit)`, or another unit's symbol
 * @param errorText shown under the field instead of the default "Enter a number", e.g. a range message;
 * a non-null value also puts the field into the error state
 * @param onDone called for the keyboard's action key; `null` keeps the default (hide the keyboard or move on)
 */
@Composable
fun AmountField(
    state: AmountFieldState,
    unitSymbol: String,
    modifier: Modifier = Modifier,
    label: String = stringResource(Res.string.amount_label),
    errorText: String? = null,
    enabled: Boolean = true,
    imeAction: ImeAction = ImeAction.Done,
    onDone: (() -> Unit)? = null,
) {
    val isError = state.isError || errorText != null
    // The field keeps its own selection: a prefilled amount is selected when the field gets the focus, so the
    // first digit typed replaces it (UX 3.3 "preselected amount").
    var value by remember { mutableStateOf(TextFieldValue(state.text, TextRange(state.text.length))) }
    if (value.text != state.text) value = TextFieldValue(state.text, TextRange(state.text.length))
    OutlinedTextField(
        value = value,
        onValueChange = { typed ->
            state.updateText(typed.text)
            val clean = state.text
            value = if (clean == typed.text) typed else TextFieldValue(clean, TextRange(minOf(typed.selection.end, clean.length)))
        },
        modifier = modifier.onFocusChanged { focus ->
            if (focus.isFocused) value = value.copy(selection = TextRange(0, value.text.length))
        },
        enabled = enabled,
        label = { Text(label) },
        suffix = { Text(unitSymbol) },
        supportingText = if (isError) {
            { Text(errorText ?: stringResource(Res.string.amount_error)) }
        } else {
            null
        },
        isError = isError,
        textStyle = LocalTextStyle.current.tabular,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = imeAction),
        keyboardActions = if (onDone != null) KeyboardActions(onAny = { onDone() }) else KeyboardActions.Default,
        singleLine = true,
    )
}

@FoundationPreviews
@Composable
private fun AmountFieldPreview() = PreviewSurface {
    val format = LocalFormatters.current
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        AmountField(
            state = rememberAmountFieldState(initialGrams = 62.5),
            unitSymbol = format.units.of(DisplayUnit.G),
            modifier = Modifier.fillMaxWidth(),
        )
        AmountField(
            state = rememberAmountFieldState(initialGrams = 150.0, unit = DisplayUnit.OZ),
            unitSymbol = format.units.of(DisplayUnit.OZ),
            modifier = Modifier.fillMaxWidth(),
        )
        AmountField(
            state = AmountFieldState(","),
            unitSymbol = format.units.of(DisplayUnit.G),
            modifier = Modifier.fillMaxWidth(),
        )
    }
}
