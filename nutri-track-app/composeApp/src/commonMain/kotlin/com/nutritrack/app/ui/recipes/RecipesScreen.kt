package com.nutritrack.app.ui.recipes

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SecondaryScrollableTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.nutritrack.app.resources.Res
import com.nutritrack.app.resources.action_cancel
import com.nutritrack.app.resources.ic_add
import com.nutritrack.app.resources.nav_recipes
import com.nutritrack.app.resources.recipe_cook_again
import com.nutritrack.app.resources.recipe_cook_again_of
import com.nutritrack.app.resources.recipe_log_portion
import com.nutritrack.app.resources.recipe_log_portion_of
import com.nutritrack.app.resources.recipe_name_label
import com.nutritrack.app.resources.recipe_name_next
import com.nutritrack.app.resources.recipe_pot_add
import com.nutritrack.app.resources.recipe_weight_only
import com.nutritrack.app.resources.recipes_empty_text
import com.nutritrack.app.resources.recipes_new
import com.nutritrack.app.resources.recipes_tab_cookware
import com.nutritrack.app.resources.recipes_tab_products
import com.nutritrack.app.resources.recipes_tab_recipes
import com.nutritrack.app.resources.recipes_tab_saved_meals
import com.nutritrack.app.resources.recipes_tab_templates
import com.nutritrack.app.resources.recipes_tab_yields
import com.nutritrack.app.ui.components.FoundationPreviews
import com.nutritrack.app.ui.components.NutriListRow
import com.nutritrack.app.ui.components.NutriSnackbarHost
import com.nutritrack.app.ui.components.NutriTopAppBar
import com.nutritrack.app.ui.components.PrimaryActionFab
import com.nutritrack.app.ui.templates.TemplatesList
import com.nutritrack.app.ui.text.stringResource
import com.nutritrack.app.ui.theme.NutriTheme
import com.nutritrack.shared.diary.model.DisplayUnit
import com.nutritrack.shared.food.model.Nutrients
import com.nutritrack.shared.recipe.Cookware
import com.nutritrack.shared.recipe.RecipeService
import com.nutritrack.shared.recipe.RecipeVersion
import com.nutritrack.shared.recipe.VersionStatus
import kotlin.time.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import org.jetbrains.compose.resources.StringResource

/** The secondary tabs of the Recipes destination (UX foundation 3.5). */
enum class RecipesTab(val title: StringResource) {
    RECIPES(Res.string.recipes_tab_recipes),
    SAVED_MEALS(Res.string.recipes_tab_saved_meals),
    TEMPLATES(Res.string.recipes_tab_templates),
    PRODUCTS(Res.string.recipes_tab_products),
    COOKWARE(Res.string.recipes_tab_cookware),
    YIELDS(Res.string.recipes_tab_yields),
}

/**
 * The Recipes destination: the recipes with the unfinished one pinned on top, and the saved pots on the Cookware
 * tab. The screen shows its state and reports taps; it owns only its dialogs (the name of a new recipe, a pot).
 *
 * @param state the Recipes tab, null while it loads
 * @param cookware the Cookware tab, null while it loads
 * @param onCreate a new recipe with this name (the caller asks first if another one is unfinished)
 * @param onResume opens the unfinished version at the given step
 * @param onSavePot adds a pot (no id) or changes one
 */
@Composable
internal fun RecipesScreen(
    state: RecipesState?,
    cookware: CookwareState?,
    tab: RecipesTab,
    onTab: (RecipesTab) -> Unit,
    onCreate: (String) -> Unit,
    onResume: (BuilderStep) -> Unit,
    onOpenRecipe: (Long) -> Unit,
    onLogPortion: (RecipeRow) -> Unit,
    onCookAgain: (RecipeRow) -> Unit,
    onSavePot: (CookwareForm) -> Unit,
    onDeletePot: (Long) -> Unit,
    modifier: Modifier = Modifier,
    onEditProduct: (Long) -> Unit = {},
    onOpenTemplate: (Long) -> Unit = {},
    onApplyTemplate: (Long) -> Unit = {},
) {
    var naming by rememberSaveable { mutableStateOf(false) }
    var addingPot by rememberSaveable { mutableStateOf(false) }
    var editingPot by rememberSaveable { mutableStateOf<Long?>(null) }

    Scaffold(
        modifier = modifier,
        topBar = { NutriTopAppBar(title = stringResource(Res.string.nav_recipes)) },
        snackbarHost = { NutriSnackbarHost() },
        floatingActionButton = {
            // An empty tab has its action in the middle of the screen instead.
            when {
                tab == RecipesTab.RECIPES && state?.empty == false ->
                    PrimaryActionFab(stringResource(Res.string.recipes_new), Res.drawable.ic_add, onClick = { naming = true })
                tab == RecipesTab.COOKWARE && cookware?.pots?.isNotEmpty() == true ->
                    PrimaryActionFab(stringResource(Res.string.recipe_pot_add), Res.drawable.ic_add, onClick = { addingPot = true })
            }
        },
    ) { innerPadding ->
        Column(Modifier.fillMaxSize().padding(top = innerPadding.calculateTopPadding())) {
            SecondaryScrollableTabRow(selectedTabIndex = tab.ordinal, edgePadding = 16.dp) {
                RecipesTab.entries.forEach { t ->
                    Tab(selected = t == tab, onClick = { onTab(t) }, text = { Text(stringResource(t.title)) })
                }
            }
            val listPadding = PaddingValues(bottom = innerPadding.calculateBottomPadding() + FAB_CLEARANCE)
            when (tab) {
                RecipesTab.RECIPES -> if (state != null) {
                    RecipesList(state, listPadding, onNew = { naming = true }, onResume, onOpenRecipe, onLogPortion, onCookAgain)
                }
                RecipesTab.COOKWARE -> if (cookware != null) {
                    CookwareList(cookware, listPadding, onAdd = { addingPot = true }, onEdit = { editingPot = it.id })
                }
                RecipesTab.SAVED_MEALS -> SavedMealsList(listPadding)
                RecipesTab.TEMPLATES -> TemplatesList(listPadding, onOpenTemplate, onApplyTemplate)
                RecipesTab.PRODUCTS -> MyProductsList(listPadding, onEditProduct)
                RecipesTab.YIELDS -> MyYieldsList(listPadding)
            }
        }
    }

    if (naming) {
        RecipeNameDialog(onCreate = { naming = false; onCreate(it) }, onDismiss = { naming = false })
    }
    val unit = cookware?.unit ?: DisplayUnit.G
    if (addingPot) {
        PotDialog(pot = null, unit = unit, onSave = { addingPot = false; onSavePot(it) }, onDismiss = { addingPot = false })
    }
    cookware?.pots?.firstOrNull { it.id == editingPot }?.let { pot ->
        PotDialog(
            pot = pot,
            unit = unit,
            onSave = { editingPot = null; onSavePot(it) },
            onDismiss = { editingPot = null },
            onDelete = { editingPot = null; onDeletePot(pot.id) },
        )
    }
}

@Composable
private fun RecipesList(
    state: RecipesState,
    contentPadding: PaddingValues,
    onNew: () -> Unit,
    onResume: (BuilderStep) -> Unit,
    onOpenRecipe: (Long) -> Unit,
    onLogPortion: (RecipeRow) -> Unit,
    onCookAgain: (RecipeRow) -> Unit,
) {
    if (state.empty) {
        RecipesEmptyState(
            text = stringResource(Res.string.recipes_empty_text),
            action = stringResource(Res.string.recipes_new),
            onAction = onNew,
        )
        return
    }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = contentPadding) {
        state.unfinished?.let { unfinished ->
            item(key = "unfinished") {
                UnfinishedCard(
                    unfinished = unfinished,
                    today = state.today,
                    onResume = onResume,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                    // While it cooks, the name leads to the amounts; the button to the weight.
                    onOpenAmounts = if (unfinished.amountsEditable) ({ onResume(BuilderStep.INGREDIENTS) }) else null,
                )
            }
        }
        items(state.rows, key = { it.recipeId }) { row ->
            RecipeListRow(row, onOpen = { onOpenRecipe(row.recipeId) }, onLog = { onLogPortion(row) }, onCookAgain = { onCookAgain(row) })
        }
    }
}

/** "Chicken soup · 62 kcal/100 g · cooked Dec 3" with its two actions; a weight-only recipe shows its yield. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RecipeListRow(row: RecipeRow, onOpen: () -> Unit, onLog: () -> Unit, onCookAgain: () -> Unit) {
    Column(Modifier.fillMaxWidth()) {
        // "62 kcal/100 g · cooked Dec 3" on one line under the name: it wraps between words at any font size.
        val cooked = row.cookedOn?.let { cookedOnText(it) }
        val facts = if (row.weightOnly) {
            listOfNotNull(stringResource(Res.string.recipe_weight_only), row.yieldFactor?.let { yieldFactorText(it) }, cooked)
        } else {
            listOfNotNull(kcalPer100Text(row.kcalPer100), cooked)
        }
        NutriListRow(headline = row.name, supporting = facts.joinToString(" · "), onClick = onOpen)
        FlowRow(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (row.loggable) {
                val label = stringResource(Res.string.recipe_log_portion_of, row.name)
                OutlinedButton(onClick = onLog, modifier = Modifier.semantics { contentDescription = label }) {
                    Text(stringResource(Res.string.recipe_log_portion))
                }
            }
            val label = stringResource(Res.string.recipe_cook_again_of, row.name)
            OutlinedButton(onClick = onCookAgain, modifier = Modifier.semantics { contentDescription = label }) {
                Text(stringResource(Res.string.recipe_cook_again))
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    }
}

/** What a tab is for while it has nothing in it, and the way to start (UX foundation 5.2). */
@Composable
internal fun RecipesEmptyState(text: String, action: String, onAction: () -> Unit, modifier: Modifier = Modifier) {
    Column(
        modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Button(onClick = onAction, modifier = Modifier.padding(top = 16.dp)) { Text(action) }
    }
}

/** What an empty tab is for, when there is no action to start it from here. */
@Composable
internal fun RecipesEmptyStateText(text: String) {
    Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
        Text(
            text,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

/** "What are you cooking?": the name of a new recipe, the only thing asked before its ingredients. */
@Composable
private fun RecipeNameDialog(onCreate: (String) -> Unit, onDismiss: () -> Unit) {
    var name by rememberSaveable { mutableStateOf("") }
    val focus = remember { FocusRequester() }
    val usable = name.isNotBlank()
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(Res.string.recipes_new)) },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it.replace('\n', ' ').take(RecipeService.NAME_MAX) },
                modifier = Modifier.fillMaxWidth().focusRequester(focus),
                label = { Text(stringResource(Res.string.recipe_name_label)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { if (usable) onCreate(name.trim()) }),
            )
        },
        confirmButton = {
            TextButton(onClick = { onCreate(name.trim()) }, enabled = usable) { Text(stringResource(Res.string.recipe_name_next)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(Res.string.action_cancel)) } },
    )
}

/** Room for the floating button under the last row. */
private val FAB_CLEARANCE = 88.dp

internal fun sampleVersion(
    id: Long = 1,
    name: String = "Chicken soup",
    weightOnly: Boolean = false,
    status: VersionStatus = VersionStatus.READY,
): RecipeVersion {
    val totals = Nutrients(1450.8, 119.3, 74.9, 196.6)
    return RecipeVersion(
        id = id, recipeId = id, recipeName = name, versionNo = 1, rawTotalGrams = 1640.0, cookedWeightGrams = 2340.0,
        cookwareId = 1, grossWeightGrams = 3580.0, tareGrams = 1240.0,
        totals = totals.takeIf { !weightOnly },
        per100Cooked = totals.scale(100.0 / 2340.0).takeIf { !weightOnly },
        weightOnly = weightOnly, status = status,
        createdAt = Instant.parse("2026-12-03T09:00:00Z"), cookingAt = Instant.parse("2026-12-03T09:20:00Z"),
        readyAt = Instant.parse("2026-12-03T11:05:00Z").takeIf { status == VersionStatus.READY },
    )
}

private fun sampleState(): RecipesState {
    val soup = sampleVersion()
    val rice = sampleVersion(2, "Рис с овощами на большой сковороде")
    val buckwheat = sampleVersion(3, "Buckwheat", weightOnly = true)
    return RecipesState(
        unfinished = UnfinishedRecipe(9, 9, "Borscht", VersionStatus.COOKING, LocalDateTime(2026, 12, 5, 14, 20), 5),
        rows = listOf(
            RecipeRow(1, soup.recipeName, 62.0, LocalDate(2026, 12, 3), false, 1.43, soup),
            RecipeRow(2, rice.recipeName, 142.4, LocalDate(2026, 11, 28), false, 1.2, rice),
            RecipeRow(3, buckwheat.recipeName, null, LocalDate(2026, 11, 20), true, 2.7, buckwheat),
        ),
        today = LocalDate(2026, 12, 5),
        unit = DisplayUnit.G,
    )
}

@FoundationPreviews
@Composable
private fun RecipesScreenPreview() = NutriTheme {
    RecipesScreen(sampleState(), CookwareState(emptyList(), DisplayUnit.G), RecipesTab.RECIPES, onTab = {}, onCreate = {}, onResume = {},
        onOpenRecipe = {}, onLogPortion = {}, onCookAgain = {}, onSavePot = {}, onDeletePot = {})
}

@FoundationPreviews
@Composable
private fun RecipesScreenEmptyPreview() = NutriTheme {
    RecipesScreen(RecipesState(null, emptyList(), LocalDate(2026, 12, 5), DisplayUnit.G), null, RecipesTab.RECIPES, onTab = {},
        onCreate = {}, onResume = {}, onOpenRecipe = {}, onLogPortion = {}, onCookAgain = {}, onSavePot = {}, onDeletePot = {})
}

@FoundationPreviews
@Composable
private fun RecipesScreenCookwarePreview() = NutriTheme {
    val pots = listOf(Cookware(1, "Big red pot", 1240.0), Cookware(2, "Frying pan", 890.0))
    RecipesScreen(sampleState(), CookwareState(pots, DisplayUnit.G), RecipesTab.COOKWARE, onTab = {}, onCreate = {}, onResume = {},
        onOpenRecipe = {}, onLogPortion = {}, onCookAgain = {}, onSavePot = {}, onDeletePot = {})
}
