package com.nutritrack.app.ui.addfood

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.nutritrack.app.resources.Res
import com.nutritrack.app.resources.action_cancel
import com.nutritrack.app.resources.action_save
import com.nutritrack.app.resources.amount_serving_weight_hint
import com.nutritrack.app.resources.amount_serving_weight_label
import com.nutritrack.app.resources.amount_serving_weight_title
import com.nutritrack.app.resources.unit_ml
import com.nutritrack.app.ui.components.AmountField
import com.nutritrack.app.ui.components.AmountFieldState
import com.nutritrack.app.ui.format.LocalFormatters
import com.nutritrack.shared.diary.model.DisplayUnit
import com.nutritrack.shared.food.product.Product
import org.jetbrains.compose.resources.stringResource

/**
 * "Type the weight of one serving" (S3-01 part 2): a product measured by volume has no weight until the user weighs a
 * serving, and a recipe adds up grams. The weight is the user's own measurement; the app never guesses a density.
 */
@Composable
internal fun ServingWeightDialog(product: Product, onSave: (grams: Double) -> Unit, onDismiss: () -> Unit) {
    val format = LocalFormatters.current
    val field = remember(product.ref) { AmountFieldState() }
    val grams = field.grams(DisplayUnit.G)?.takeIf { it > 0 }
    val serving = product.serving
    val size = serving?.let { format.withUnit(format.numbers.decimal(it.size, 1), stringResource(Res.string.unit_ml)) }.orEmpty()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(Res.string.amount_serving_weight_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(Res.string.amount_serving_weight_hint, size), style = MaterialTheme.typography.bodyMedium)
                AmountField(
                    state = field,
                    unitSymbol = format.units.gram,
                    label = stringResource(Res.string.amount_serving_weight_label),
                    onDone = { grams?.let(onSave) },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { grams?.let(onSave) }, enabled = grams != null) { Text(stringResource(Res.string.action_save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(Res.string.action_cancel)) } },
    )
}
