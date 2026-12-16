package com.nutritrack.app.ui.recipes

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import com.nutritrack.app.core.AppCore
import com.nutritrack.app.core.LocalAppCore
import com.nutritrack.app.core.rememberDataVersion
import com.nutritrack.app.resources.Res
import com.nutritrack.app.resources.action_delete
import com.nutritrack.app.resources.action_edit
import com.nutritrack.app.resources.action_save
import com.nutritrack.app.resources.add_food_per_100
import com.nutritrack.app.resources.ic_more_vert
import com.nutritrack.app.resources.label_barcode
import com.nutritrack.app.resources.locale_tag
import com.nutritrack.app.resources.my_product_edit_note
import com.nutritrack.app.resources.my_product_edit_title
import com.nutritrack.app.resources.my_product_serving
import com.nutritrack.app.resources.my_products_empty
import com.nutritrack.app.resources.saved_meal_actions
import com.nutritrack.app.resources.source_off_copy
import com.nutritrack.app.resources.snackbar_deleted
import com.nutritrack.app.resources.snackbar_updated
import com.nutritrack.app.resources.unit_g
import com.nutritrack.app.resources.unit_ml
import com.nutritrack.app.ui.components.NutriListRow
import com.nutritrack.app.ui.components.RowActionButton
import com.nutritrack.app.ui.components.UndoSnackbar
import com.nutritrack.app.ui.components.rememberUndoSnackbar
import com.nutritrack.app.ui.format.LocalFormatters
import com.nutritrack.app.ui.scanner.LabelForm
import com.nutritrack.app.ui.scanner.LabelFormState
import com.nutritrack.shared.barcode.BarcodeText
import com.nutritrack.shared.barcode.MyProductsService
import com.nutritrack.shared.barcode.MyProductsService.MyProduct
import com.nutritrack.shared.food.product.Product
import com.nutritrack.shared.food.product.ProductRef
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

/**
 * The My products tab of Recipes (UX foundation 8.3): the products added from a label, newest first. Tap or Edit
 * opens the label form with the product's values; Delete hides the product from search and scans, while the diary
 * keeps its entries. Both can be undone.
 */
@Composable
internal fun MyProductsList(contentPadding: PaddingValues, onEdit: (Long) -> Unit) {
    val app = LocalAppCore.current
    val version by rememberDataVersion()
    val products by produceState<List<MyProduct>?>(null, version) { value = app.io { myProducts.list() } }
    val undo = rememberUndoSnackbar()
    val list = products ?: return

    if (list.isEmpty()) {
        RecipesEmptyStateText(stringResource(Res.string.my_products_empty))
        return
    }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = contentPadding) {
        items(list, key = { it.foodId }) { product ->
            MyProductRow(product, onEdit = { onEdit(product.foodId) }, onDelete = { app.deleteProduct(undo, product) })
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        }
    }
}

private fun AppCore.deleteProduct(undo: UndoSnackbar, product: MyProduct) {
    scope.launch {
        if (!io { myProducts.delete(product.foodId) }) return@launch
        changed()
        if (undo.show(getString(Res.string.snackbar_deleted, product.name))) {
            io { myProducts.undelete(product.foodId) }
            changed()
        }
    }
}

@Composable
private fun MyProductRow(product: MyProduct, onEdit: () -> Unit, onDelete: () -> Unit) {
    val format = LocalFormatters.current
    var menu by remember { mutableStateOf(false) }
    val editLabel = stringResource(Res.string.action_edit)
    val deleteLabel = stringResource(Res.string.action_delete)
    val per100 = stringResource(
        Res.string.add_food_per_100,
        format.kcalWithUnit(product.per100.kcal),
        stringResource(if (product.basisUnit == "ml") Res.string.unit_ml else Res.string.unit_g),
    )
    val values = product.servingText?.takeIf { it.isNotBlank() }
        ?.let { stringResource(Res.string.my_product_serving, per100, it) } ?: per100
    // No-break spaces: at a large font size the code wraps as a whole, never in the middle.
    val barcode = product.gtin?.let { stringResource(Res.string.label_barcode, BarcodeText.printed(it).replace(' ', '\u00A0')) }
    val source = if (product.fromOpenFoodFacts) stringResource(Res.string.source_off_copy) else null
    NutriListRow(
        headline = product.name,
        supporting = listOfNotNull(values, barcode, source).joinToString("\n"),
        onClick = onEdit,
        modifier = Modifier.semantics {
            customActions = listOf(
                CustomAccessibilityAction(editLabel) { onEdit(); true },
                CustomAccessibilityAction(deleteLabel) { onDelete(); true },
            )
        },
        trailingAction = {
            Box {
                RowActionButton(
                    painterResource(Res.drawable.ic_more_vert),
                    stringResource(Res.string.saved_meal_actions, product.name),
                    onClick = { menu = true },
                )
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(text = { Text(editLabel) }, onClick = { menu = false; onEdit() })
                    DropdownMenuItem(text = { Text(deleteLabel) }, onClick = { menu = false; onDelete() })
                }
            }
        },
    )
}

/** What the edit form starts from: the product as the catalog shows it, and its barcode. */
private class ProductToEdit(val product: Product, val gtin: String?)

/**
 * Edits a product of the user's in the label form, starting from the values as typed. Saving changes the product
 * in place (see [MyProductsService]); the Undo snackbar shows on the list. The values check warns, as when the
 * product was added, and never blocks: saving after the warning is the confirmation.
 */
@Composable
internal fun EditProductRoute(foodId: Long, onDone: () -> Unit, onBack: () -> Unit) {
    val app = LocalAppCore.current
    val format = LocalFormatters.current
    val undo = rememberUndoSnackbar()
    val language = stringResource(Res.string.locale_tag)
    val loaded by produceState<Loaded<ProductToEdit>?>(null, foodId) {
        value = Loaded(
            app.io {
                val product = catalog.find(ProductRef.food(foodId)) ?: return@io null
                myProducts.get(foodId)?.let { ProductToEdit(product, it.gtin) }
            },
        )
    }
    val current = loaded ?: return
    val toEdit = current.value
    if (toEdit == null) {
        // Deleted meanwhile (another screen, a restore): nothing to edit.
        LaunchedEffect(Unit) { onBack() }
        return
    }
    val form = remember(foodId, language) {
        LabelFormState(toEdit.gtin.orEmpty(), language, toEdit.product, asTyped = true) {
            format.numbers.decimal(it, 2, grouping = false)
        }
    }
    var saving by remember { mutableStateOf(false) }

    fun save() {
        val edited = form.product() ?: return
        saving = true
        app.scope.launch {
            val outcome = app.io { myProducts.edit(foodId, edited, userConfirmed = true) }
            app.changed()
            onDone()
            if (outcome is MyProductsService.Edited &&
                undo.show(getString(Res.string.snackbar_updated, edited.name.trim()))
            ) {
                app.io { myProducts.restore(outcome.previous) }
                app.changed()
            }
        }
    }

    LabelForm(
        form = form,
        shownCode = toEdit.gtin?.let(BarcodeText::printed).orEmpty(),
        title = stringResource(Res.string.my_product_edit_title),
        saveLabel = stringResource(Res.string.action_save),
        saving = saving,
        onSave = ::save,
        onBack = onBack,
        note = stringResource(Res.string.my_product_edit_note),
    )
}
