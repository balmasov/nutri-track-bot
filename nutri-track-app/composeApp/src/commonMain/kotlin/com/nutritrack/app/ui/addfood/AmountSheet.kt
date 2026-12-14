package com.nutritrack.app.ui.addfood

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.unit.dp
import com.nutritrack.app.core.AppCore
import com.nutritrack.app.core.LocalAppCore
import com.nutritrack.app.resources.Res
import com.nutritrack.app.resources.action_add
import com.nutritrack.app.resources.add_food_not_loaded
import com.nutritrack.app.resources.amount_log
import com.nutritrack.app.resources.amount_unit
import com.nutritrack.app.resources.entry_meal
import com.nutritrack.app.resources.source_recipe
import com.nutritrack.app.ui.components.AmountField
import com.nutritrack.app.ui.components.rememberAmountFieldState
import com.nutritrack.app.ui.diary.DiaryTexts
import com.nutritrack.app.ui.diary.nutrientsLine
import com.nutritrack.app.ui.format.LocalFormatters
import com.nutritrack.app.ui.theme.tabular
import com.nutritrack.shared.NutriCore
import com.nutritrack.shared.diary.DiaryService
import com.nutritrack.shared.diary.model.DisplayUnit
import com.nutritrack.shared.diary.model.Meal
import com.nutritrack.shared.food.model.Nutrients
import com.nutritrack.shared.food.product.Product
import com.nutritrack.shared.food.product.ProductRef
import com.nutritrack.shared.recipe.RecipeVersion
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.stringResource

/** What the amount sheet logs: a food or product, or a portion of a recipe's latest cooking. */
sealed interface AmountTarget {
    val name: String

    data class Food(val ref: ProductRef, override val name: String) : AmountTarget

    data class Recipe(val recipeId: Long, override val name: String) : AmountTarget
}

/** The loaded target: exactly one of [product] and [recipe] is set. */
internal data class LoadedTarget(val product: Product?, val recipe: RecipeVersion?) {
    val name: String? get() = product?.diaryName() ?: recipe?.recipeName

    /**
     * Values for [grams] (cooked grams for a recipe); unknown values stay null. No amount yet (the field holds
     * "0" while "0.5" is being typed): no values, and nothing is asked of the diary, which refuses such an entry.
     */
    fun preview(grams: Double, meal: Meal): Nutrients? = when {
        grams <= 0.0 -> null
        product != null -> DiaryService.productEntry(product, grams, null, meal, null).nutrients
        recipe != null && recipe.loggable -> DiaryService.recipeEntry(recipe, grams, meal, null).nutrients
        else -> null
    }

    val loggable: Boolean get() = product != null || recipe?.loggable == true
}

internal fun NutriCore.loadTarget(target: AmountTarget): LoadedTarget = when (target) {
    is AmountTarget.Food -> LoadedTarget(catalog.find(target.ref), null)
    is AmountTarget.Recipe -> LoadedTarget(null, recipeRepository.latestReady(target.recipeId))
}

/**
 * Loads what the sheet logs. A food that our server found is first stored on the phone with its portions and label
 * serving (cache-on-use), so that it can be logged and is there afterwards without a connection: in Recent, in the
 * diary, in recipes. In offline-only mode, and for foods that are on the phone already, nothing is asked.
 */
internal suspend fun AppCore.loadForSheet(target: AmountTarget): LoadedTarget {
    val foodId = ((target as? AmountTarget.Food)?.ref as? ProductRef.Food)?.foodId
    if (foodId != null) withContext(Dispatchers.Default) { core.cacheFood(foodId) }
    return io { loadTarget(target) }
}

/**
 * The amount sheet (UX foundation 3.3): the amount field is focused with the last-used amount selected, g or oz,
 * live values, the meal, and Log. Storage is in grams whatever the unit.
 *
 * @param initialGrams the last-used amount, else the label serving, else 100 g
 * @param onLog logs the amount in grams for the meal; the caller shows the Undo snackbar
 * @param forIngredient the amount of a recipe ingredient: there is no meal to choose and the button says "Add"
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun AmountSheet(
    target: AmountTarget,
    initialGrams: Double?,
    initialMeal: Meal,
    unit: DisplayUnit,
    onLog: (LoadedTarget, grams: Double, meal: Meal) -> Unit,
    onDismiss: () -> Unit,
    forIngredient: Boolean = false,
) {
    val app = LocalAppCore.current
    val format = LocalFormatters.current
    val loaded by produceState<LoadedTarget?>(null, target) { value = app.loadForSheet(target) }
    var shownUnit by rememberSaveable { mutableStateOf(unit) }
    var meal by rememberSaveable { mutableStateOf(initialMeal) }
    val amount = rememberAmountFieldState(initialGrams ?: DEFAULT_GRAMS, shownUnit)
    val focus = remember { FocusRequester() }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 24.dp).padding(bottom = 16.dp).navigationBarsPadding().imePadding(),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            val item = loaded
            Text(item?.name ?: target.name, style = MaterialTheme.typography.titleLarge)
            val source = when {
                item?.product != null -> stringResource(DiaryTexts.source(item.product.source))
                item?.recipe != null -> stringResource(Res.string.source_recipe)
                else -> null
            }
            if (source != null) {
                Text(source, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (item != null && item.product == null && target is AmountTarget.Food) {
                // The food is not on the phone and the server gave no answer: a failed operation, said in place.
                Text(
                    stringResource(Res.string.add_food_not_loaded),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                )
            }

            AmountField(
                state = amount,
                unitSymbol = format.units.of(shownUnit),
                modifier = Modifier.fillMaxWidth().focusRequester(focus),
            )
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(Res.string.amount_unit), style = MaterialTheme.typography.labelLarge)
                DisplayUnit.entries.forEach { u ->
                    FilterChip(
                        selected = u == shownUnit,
                        onClick = {
                            if (u != shownUnit) {
                                // Keep the same weight: 100 g becomes 3.53 oz, not 100 oz.
                                val grams = amount.grams(shownUnit)
                                shownUnit = u
                                amount.updateText(format.amountForInput(grams, u))
                            }
                        },
                        label = { Text(format.units.of(u)) },
                    )
                }
            }

            val grams = amount.grams(shownUnit)
            val preview = if (item != null && grams != null) item.preview(grams, meal) else null
            Text(
                nutrientsLine(format, preview ?: Nutrients.EMPTY),
                style = MaterialTheme.typography.bodyLarge.tabular,
            )

            if (!forIngredient) {
                Text(stringResource(Res.string.entry_meal), style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Meal.entries.forEach { m ->
                        FilterChip(
                            selected = m == meal,
                            onClick = { meal = m },
                            label = { Text(stringResource(DiaryTexts.mealName(m))) },
                        )
                    }
                }
            }
            Button(
                onClick = { if (item != null && grams != null) onLog(item, grams, meal) },
                enabled = item?.loggable == true && grams != null && grams > 0,
                modifier = Modifier.fillMaxWidth(),
            ) { Text(stringResource(if (forIngredient) Res.string.action_add else Res.string.amount_log)) }
        }
    }
}

private const val DEFAULT_GRAMS = 100.0
