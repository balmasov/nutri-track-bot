package com.nutritrack.app.ui.templates

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import com.nutritrack.app.core.LocalAppCore
import com.nutritrack.app.core.rememberDataVersion
import com.nutritrack.app.resources.Res
import com.nutritrack.app.resources.action_delete
import com.nutritrack.app.resources.ic_add
import com.nutritrack.app.resources.ic_more_vert
import com.nutritrack.app.resources.saved_meal_actions
import com.nutritrack.app.resources.saved_meal_items
import com.nutritrack.app.resources.template_apply_of
import com.nutritrack.app.resources.template_apply_to_days
import com.nutritrack.app.resources.template_edit
import com.nutritrack.app.resources.template_name_and_description
import com.nutritrack.app.resources.templates_empty
import com.nutritrack.app.ui.components.NutriListRow
import com.nutritrack.app.ui.components.RowActionButton
import com.nutritrack.app.ui.components.rememberUndoSnackbar
import com.nutritrack.app.ui.format.LocalFormatters
import com.nutritrack.app.ui.recipes.RecipesEmptyStateText
import com.nutritrack.app.ui.text.stringResource
import com.nutritrack.shared.templates.DayTemplate
import org.jetbrains.compose.resources.painterResource

/**
 * The Templates tab of Recipes, next to Saved meals (S5-03 part 2): the day templates by name. A tap opens the
 * template to edit it; "+" goes to the days it is applied to; the menu has the name and description, and Delete with
 * Undo. Templates are made in the Diary ("Save day as template" in the day's menu), which the empty tab says.
 */
@Composable
internal fun TemplatesList(contentPadding: PaddingValues, onOpen: (Long) -> Unit, onApply: (Long) -> Unit) {
    val app = LocalAppCore.current
    val format = LocalFormatters.current
    val version by rememberDataVersion()
    val templates by produceState<List<DayTemplate>?>(null, version) { value = app.io { templates.list() } }
    val undo = rememberUndoSnackbar()
    val actions = remember(app, undo, format) { TemplateActions(app, undo, format) }
    var naming by remember { mutableStateOf<DayTemplate?>(null) }
    val list = templates ?: return

    if (list.isEmpty()) {
        RecipesEmptyStateText(stringResource(Res.string.templates_empty))
    } else {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = contentPadding) {
            items(list, key = { it.id }) { template ->
                TemplateListRow(
                    template = template,
                    kcal = format.kcalWithUnit(template.totals.kcal),
                    onOpen = { onOpen(template.id) },
                    onApply = { onApply(template.id) },
                    onName = { naming = template },
                    onDelete = { actions.delete(template) },
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            }
        }
    }

    naming?.let { template ->
        TemplateNameDialog(
            title = stringResource(Res.string.template_name_and_description),
            initialName = template.name,
            initialDescription = template.description.orEmpty(),
            onSave = { name, description ->
                naming = null
                if (name != template.name || description != template.description) actions.update(template, name, description)
            },
            onDismiss = { naming = null },
        )
    }
}

/** A template in the list: its name, description and size, its calories, "+" to apply it and its menu. */
@Composable
internal fun TemplateListRow(
    template: DayTemplate,
    kcal: String,
    onOpen: () -> Unit,
    onApply: () -> Unit,
    onName: () -> Unit,
    onDelete: () -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    val applyLabel = stringResource(Res.string.template_apply_of, template.name)
    val applyItem = stringResource(Res.string.template_apply_to_days)
    val editLabel = stringResource(Res.string.template_edit)
    val nameLabel = stringResource(Res.string.template_name_and_description)
    val deleteLabel = stringResource(Res.string.action_delete)
    val canApply = template.items.isNotEmpty()
    val count = stringResource(Res.string.saved_meal_items, template.items.size)
    NutriListRow(
        headline = template.name,
        supporting = listOfNotNull(template.description, count).joinToString(" · "),
        value = if (canApply) kcal else null,
        onClick = onOpen,
        modifier = Modifier.semantics {
            customActions = listOfNotNull(
                if (canApply) CustomAccessibilityAction(applyLabel) { onApply(); true } else null,
                CustomAccessibilityAction(nameLabel) { onName(); true },
                CustomAccessibilityAction(deleteLabel) { onDelete(); true },
            )
        },
        trailingAction = {
            Row {
                if (canApply) RowActionButton(painterResource(Res.drawable.ic_add), applyLabel, onClick = onApply)
                Box {
                    RowActionButton(
                        painterResource(Res.drawable.ic_more_vert),
                        stringResource(Res.string.saved_meal_actions, template.name),
                        onClick = { menu = true },
                    )
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(text = { Text(applyItem) }, onClick = { menu = false; onApply() }, enabled = canApply)
                        DropdownMenuItem(text = { Text(editLabel) }, onClick = { menu = false; onOpen() })
                        DropdownMenuItem(text = { Text(nameLabel) }, onClick = { menu = false; onName() })
                        DropdownMenuItem(text = { Text(deleteLabel) }, onClick = { menu = false; onDelete() })
                    }
                }
            }
        },
    )
}
