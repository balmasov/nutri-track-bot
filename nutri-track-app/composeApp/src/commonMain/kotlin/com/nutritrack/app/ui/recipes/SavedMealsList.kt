package com.nutritrack.app.ui.recipes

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
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import com.nutritrack.app.core.LocalAppCore
import com.nutritrack.app.core.rememberDataVersion
import com.nutritrack.app.resources.Res
import com.nutritrack.app.resources.action_delete
import com.nutritrack.app.resources.action_rename
import com.nutritrack.app.resources.amount_log
import com.nutritrack.app.resources.ic_add
import com.nutritrack.app.resources.ic_more_vert
import com.nutritrack.app.resources.rename_meal_title
import com.nutritrack.app.resources.saved_meal_actions
import com.nutritrack.app.resources.saved_meal_items
import com.nutritrack.app.resources.saved_meal_log
import com.nutritrack.app.resources.saved_meal_nothing_left
import com.nutritrack.app.resources.saved_meals_empty
import com.nutritrack.app.ui.components.NutriListRow
import com.nutritrack.app.ui.components.RowActionButton
import com.nutritrack.app.ui.components.rememberUndoSnackbar
import com.nutritrack.app.ui.diary.CopyActions
import com.nutritrack.app.ui.diary.CopyTargetDialog
import com.nutritrack.app.ui.diary.MealNameDialog
import com.nutritrack.app.ui.diary.SavedMealRow
import com.nutritrack.app.ui.diary.savedMealRows
import com.nutritrack.app.ui.format.LocalFormatters
import com.nutritrack.shared.diary.model.Meal
import kotlinx.datetime.LocalDate
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

private class SavedMealsData(val rows: List<SavedMealRow>, val today: LocalDate, val defaultMeal: Meal)

/**
 * The Saved meals tab of Recipes (UX foundation 8.3: log, rename, delete). "+" asks for the day and meal (today
 * and the meal for the time of day are preset); Add food's Meals tab logs in one tap to the meal chosen there.
 * Deleting a saved meal keeps the diary entries logged from it; Undo brings it back.
 */
@Composable
internal fun SavedMealsList(contentPadding: PaddingValues) {
    val app = LocalAppCore.current
    val format = LocalFormatters.current
    val version by rememberDataVersion()
    val data by produceState<SavedMealsData?>(null, version) {
        value = app.io { SavedMealsData(savedMealRows(), diary.today(), diary.defaultMeal()) }
    }
    val undo = rememberUndoSnackbar()
    val today by rememberUpdatedState(data?.today)
    val actions = remember(app, undo, format) { CopyActions(app, undo, format) { today ?: LocalDate(1970, 1, 1) } }
    var logging by remember { mutableStateOf<SavedMealRow?>(null) }
    var renaming by remember { mutableStateOf<SavedMealRow?>(null) }
    val d = data ?: return

    if (d.rows.isEmpty()) {
        RecipesEmptyStateText(stringResource(Res.string.saved_meals_empty))
    } else {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = contentPadding) {
            items(d.rows, key = { it.meal.id }) { row ->
                SavedMealListRow(
                    row = row,
                    kcal = format.kcalWithUnit(row.kcal),
                    onLog = { logging = row },
                    onRename = { renaming = row },
                    onDelete = { actions.deleteSavedMeal(row.meal) },
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            }
        }
    }

    logging?.let { row ->
        CopyTargetDialog(
            title = row.meal.name,
            confirm = stringResource(Res.string.amount_log),
            initialDate = d.today,
            initialMeal = d.defaultMeal,
            keepMeals = false,
            today = d.today,
            onConfirm = { date, meal -> logging = null; actions.logSavedMeal(row.meal, meal ?: d.defaultMeal, date) },
            onDismiss = { logging = null },
        )
    }
    renaming?.let { row ->
        MealNameDialog(
            title = stringResource(Res.string.rename_meal_title),
            initialName = row.meal.name,
            onSave = { name -> renaming = null; if (name != row.meal.name) actions.rename(row.meal, name) },
            onDismiss = { renaming = null },
        )
    }
}

@Composable
private fun SavedMealListRow(
    row: SavedMealRow,
    kcal: String,
    onLog: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    val logLabel = stringResource(Res.string.saved_meal_log, row.meal.name)
    val renameLabel = stringResource(Res.string.action_rename)
    val deleteLabel = stringResource(Res.string.action_delete)
    NutriListRow(
        headline = row.meal.name,
        supporting = if (row.loggable) {
            stringResource(Res.string.saved_meal_items, row.meal.items)
        } else {
            stringResource(Res.string.saved_meal_nothing_left)
        },
        value = if (row.loggable) kcal else null,
        modifier = Modifier.semantics {
            customActions = listOfNotNull(
                if (row.loggable) CustomAccessibilityAction(logLabel) { onLog(); true } else null,
                CustomAccessibilityAction(renameLabel) { onRename(); true },
                CustomAccessibilityAction(deleteLabel) { onDelete(); true },
            )
        },
        trailingAction = {
            Row {
                if (row.loggable) RowActionButton(painterResource(Res.drawable.ic_add), logLabel, onClick = onLog)
                Box {
                    RowActionButton(
                        painterResource(Res.drawable.ic_more_vert),
                        stringResource(Res.string.saved_meal_actions, row.meal.name),
                        onClick = { menu = true },
                    )
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(text = { Text(renameLabel) }, onClick = { menu = false; onRename() })
                        DropdownMenuItem(text = { Text(deleteLabel) }, onClick = { menu = false; onDelete() })
                    }
                }
            }
        },
    )
}
