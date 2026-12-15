package com.nutritrack.app.ui.scanner

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import com.nutritrack.app.core.LocalAppCore
import com.nutritrack.app.resources.Res
import com.nutritrack.app.resources.action_back
import com.nutritrack.app.resources.ic_arrow_back
import com.nutritrack.app.resources.label_barcode
import com.nutritrack.app.resources.label_carbs
import com.nutritrack.app.resources.label_fat
import com.nutritrack.app.resources.label_kcal
import com.nutritrack.app.resources.label_mismatch
import com.nutritrack.app.resources.label_name
import com.nutritrack.app.resources.label_on_phone
import com.nutritrack.app.resources.label_per
import com.nutritrack.app.resources.label_per_100
import com.nutritrack.app.resources.label_per_serving
import com.nutritrack.app.resources.label_protein
import com.nutritrack.app.resources.label_save_add
import com.nutritrack.app.resources.label_save_log
import com.nutritrack.app.resources.label_serving
import com.nutritrack.app.resources.label_serving_error
import com.nutritrack.app.resources.label_serving_hint
import com.nutritrack.app.resources.locale_tag
import com.nutritrack.app.resources.scanner_add_from_label
import com.nutritrack.app.resources.unit_g
import com.nutritrack.app.ui.components.AmountField
import com.nutritrack.app.ui.components.FoundationPreviews
import com.nutritrack.app.ui.theme.NutriTheme
import com.nutritrack.app.ui.format.LocalFormatters
import com.nutritrack.shared.barcode.UserProductService
import com.nutritrack.shared.barcode.UserProductService.Basis
import com.nutritrack.shared.food.product.Product
import com.nutritrack.shared.food.product.ProductRef
import com.nutritrack.shared.label.LabelField
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

/**
 * "Add from label" (UX foundation 3.4): what the package says, typed once. Saved on the phone only, under the
 * barcode, so the next scan finds it without the network; then the amount sheet opens for it.
 *
 * @param gtin the barcode to save the product under
 * @param shownCode the barcode as printed, for the line under the title
 * @param prefill a product to start from (its values looked wrong, or it can't be an ingredient)
 * @param onSaved the saved product, loaded for the amount sheet
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun AddFromLabelScreen(
    gtin: String,
    shownCode: String,
    prefill: Product?,
    forIngredient: Boolean,
    onSaved: (Product) -> Unit,
    onBack: () -> Unit,
) {
    val app = LocalAppCore.current
    val format = LocalFormatters.current
    val language = stringResource(Res.string.locale_tag)
    val form = remember(gtin) {
        LabelFormState(gtin, language, prefill) { format.numbers.decimal(it, 2, grouping = false) }
    }
    val scope = rememberCoroutineScope()
    var saving by remember { mutableStateOf(false) }

    fun save() {
        val product = form.product() ?: return
        saving = true
        scope.launch {
            // The warning was on screen: saving anyway is the user's confirmation (UserProductService keeps it).
            val saved = app.io {
                val outcome = userProducts.submit(product, userConfirmed = true) as UserProductService.Saved
                catalog.find(ProductRef.food(outcome.foodId))
            }
            app.changed()
            saving = false
            if (saved != null) onSaved(saved)
        }
    }

    LabelForm(
        form = form,
        shownCode = shownCode,
        title = stringResource(Res.string.scanner_add_from_label),
        saveLabel = stringResource(if (forIngredient) Res.string.label_save_add else Res.string.label_save_log),
        saving = saving,
        onSave = ::save,
        onBack = onBack,
    )
}

/** The form itself, without the saving: for [AddFromLabelScreen], editing a product of the user's, and previews. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun LabelForm(
    form: LabelFormState,
    shownCode: String,
    title: String,
    saveLabel: String,
    saving: Boolean,
    onSave: () -> Unit,
    onBack: () -> Unit,
    note: String? = null,
) {
    val format = LocalFormatters.current
    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(painterResource(Res.drawable.ic_arrow_back), stringResource(Res.string.action_back)) }
                },
                title = { Text(title) },
            )
        },
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).imePadding().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                stringResource(Res.string.label_barcode, shownCode),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            OutlinedTextField(
                value = form.name,
                onValueChange = { form.name = it },
                label = { Text(stringResource(Res.string.label_name)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Next),
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = form.servingText,
                onValueChange = { form.servingText = it },
                label = { Text(stringResource(Res.string.label_serving)) },
                supportingText = {
                    Text(stringResource(if (form.servingError) Res.string.label_serving_error else Res.string.label_serving_hint))
                },
                isError = form.servingError,
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                modifier = Modifier.fillMaxWidth(),
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), itemVerticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(Res.string.label_per), style = MaterialTheme.typography.labelLarge)
                FilterChip(
                    selected = form.basis == Basis.PER_SERVING,
                    onClick = { form.basis = Basis.PER_SERVING },
                    label = { Text(stringResource(Res.string.label_per_serving)) },
                )
                FilterChip(
                    selected = form.basis == Basis.PER_100,
                    onClick = { form.basis = Basis.PER_100 },
                    label = { Text(stringResource(Res.string.label_per_100)) },
                )
            }
            // In the order the label in the user's hand prints them.
            form.order.forEach { field ->
                AmountField(
                    state = form.field(field),
                    unitSymbol = if (field == LabelField.KCAL) format.units.kcal else stringResource(Res.string.unit_g),
                    label = stringResource(fieldLabel(field)),
                    imeAction = if (field == form.order.last()) ImeAction.Done else ImeAction.Next,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            form.mismatch?.let { check ->
                // A warning in place, never a block (UX foundation 5.3).
                Text(
                    stringResource(Res.string.label_mismatch, format.kcal(check.computedKcal), format.kcal(check.statedKcal)),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                )
            }
            Text(
                note ?: stringResource(Res.string.label_on_phone),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Button(
                onClick = onSave,
                enabled = !saving && form.product() != null,
                modifier = Modifier.fillMaxWidth(),
            ) { Text(saveLabel) }
        }
    }
}

private fun fieldLabel(field: LabelField): StringResource = when (field) {
    LabelField.KCAL -> Res.string.label_kcal
    LabelField.FAT -> Res.string.label_fat
    LabelField.CARBS -> Res.string.label_carbs
    LabelField.PROTEIN -> Res.string.label_protein
}

@FoundationPreviews
@Composable
private fun LabelFormPreview() = NutriTheme {
    val language = stringResource(Res.string.locale_tag)
    val form = remember(language) {
        LabelFormState("12345678905", language).apply {
            name = "Trail mix"
            servingText = "1/4 cup (40g)"
            field(LabelField.KCAL).updateText("120")
            field(LabelField.FAT).updateText("4")
            field(LabelField.CARBS).updateText("11")
            field(LabelField.PROTEIN).updateText("6")
        }
    }
    LabelForm(
        form, "0 12345 67890 5", stringResource(Res.string.scanner_add_from_label), stringResource(Res.string.label_save_log),
        saving = false, onSave = {}, onBack = {},
    )
}
