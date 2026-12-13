package com.nutritrack.app.ui.recipes

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.text.KeyboardOptions
import com.nutritrack.app.resources.Res
import com.nutritrack.app.resources.action_cancel
import com.nutritrack.app.resources.action_delete
import com.nutritrack.app.resources.action_save
import com.nutritrack.app.resources.cookware_delete_question
import com.nutritrack.app.resources.cookware_empty_text
import com.nutritrack.app.resources.cookware_name
import com.nutritrack.app.resources.cookware_tare
import com.nutritrack.app.resources.recipe_pot_add
import com.nutritrack.app.ui.components.FoundationPreviews
import com.nutritrack.app.ui.components.NutriListRow
import com.nutritrack.app.ui.components.PreviewSurface
import com.nutritrack.app.ui.format.LocalFormatters
import com.nutritrack.shared.diary.model.DisplayUnit
import com.nutritrack.shared.recipe.Cookware
import org.jetbrains.compose.resources.stringResource

/**
 * The Cookware tab: the saved pots with their empty weights. Tapping a pot opens it for a new name, a corrected
 * weight or a delete; with no pots yet the tab says what they are for and offers the first one.
 */
@Composable
internal fun CookwareList(
    state: CookwareState,
    contentPadding: PaddingValues,
    onAdd: () -> Unit,
    onEdit: (Cookware) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (state.pots.isEmpty()) {
        RecipesEmptyState(
            text = stringResource(Res.string.cookware_empty_text),
            action = stringResource(Res.string.recipe_pot_add),
            onAction = onAdd,
            modifier = modifier,
        )
        return
    }
    val format = LocalFormatters.current
    LazyColumn(modifier.fillMaxSize(), contentPadding = contentPadding) {
        items(state.pots, key = { it.id }) { pot ->
            NutriListRow(
                headline = pot.name,
                value = format.amountWithUnit(pot.tareGrams, state.unit),
                onClick = { onEdit(pot) },
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        }
    }
}

/**
 * A pot's name and empty weight (in g or oz), for a new pot ([pot] null) or a saved one. A saved pot can also be
 * deleted from here, after a question: recipes cooked in it keep the weight they were weighed with.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PotDialog(
    pot: Cookware?,
    unit: DisplayUnit,
    onSave: (CookwareForm) -> Unit,
    onDismiss: () -> Unit,
    onDelete: (() -> Unit)? = null,
) {
    var name by rememberSaveable { mutableStateOf(pot?.name.orEmpty()) }
    val tare = rememberWeightFieldState(pot?.tareGrams, unit)
    var confirmDelete by rememberSaveable { mutableStateOf(false) }
    val form = CookwareForm(pot?.id, name, tare.grams)

    if (confirmDelete && pot != null && onDelete != null) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            text = { Text(stringResource(Res.string.cookware_delete_question, pot.name)) },
            confirmButton = { TextButton(onClick = onDelete) { Text(stringResource(Res.string.action_delete)) } },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text(stringResource(Res.string.action_cancel)) } },
        )
        return
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(pot?.name ?: stringResource(Res.string.recipe_pot_add)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = CookwareForm.cleanName(it) },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text(stringResource(Res.string.cookware_name)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Next),
                )
                WeightInput(
                    state = tare,
                    label = stringResource(Res.string.cookware_tare),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(form) }, enabled = form.canSave) { Text(stringResource(Res.string.action_save)) }
        },
        dismissButton = {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (pot != null && onDelete != null) {
                    TextButton(onClick = { confirmDelete = true }) { Text(stringResource(Res.string.action_delete)) }
                }
                TextButton(onClick = onDismiss) { Text(stringResource(Res.string.action_cancel)) }
            }
        },
    )
}

@FoundationPreviews
@Composable
private fun CookwareListPreview() = PreviewSurface {
    CookwareList(
        CookwareState(listOf(Cookware(1, "Big red pot", 1240.0), Cookware(2, "Сковорода чугунная, большая", 2890.0)), DisplayUnit.G),
        PaddingValues(),
        onAdd = {},
        onEdit = {},
    )
}

@FoundationPreviews
@Composable
private fun PotDialogPreview() = PreviewSurface {
    PotDialog(Cookware(1, "Big red pot", 1240.0), DisplayUnit.G, onSave = {}, onDismiss = {}, onDelete = {})
}
