package com.nutritrack.app.ui.recipes

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.compose.composable
import androidx.navigation.compose.navigation
import androidx.navigation.toRoute
import com.nutritrack.app.core.AppCore
import com.nutritrack.app.core.LocalAppCore
import com.nutritrack.app.core.rememberDataVersion
import com.nutritrack.app.resources.Res
import com.nutritrack.app.resources.snackbar_deleted
import com.nutritrack.app.ui.addfood.IngredientPicker
import com.nutritrack.app.ui.addfood.IngredientPickerScreen
import com.nutritrack.app.ui.scanner.ScannerScreen
import com.nutritrack.shared.diary.model.Meal
import com.nutritrack.app.ui.components.UndoSnackbar
import com.nutritrack.app.ui.components.rememberUndoSnackbar
import com.nutritrack.app.ui.navigation.RecipesGraph
import com.nutritrack.shared.NutriCore
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import org.jetbrains.compose.resources.getString

/** The first screen of the Recipes tab: the recipes, and the Cookware tab. */
@Serializable
data object RecipesHome

/**
 * Builder step 1: the ingredients of the unfinished version.
 * [fromWeight]: opened from step 3 to change the amounts, so its button goes back there.
 */
@Serializable
data class RecipeBuilder(val fromWeight: Boolean = false)

/** Add food as the picker of an ingredient for the unfinished version. */
@Serializable
data object RecipeIngredientPicker

/** The barcode scanner as the picker of an ingredient for the unfinished version. */
@Serializable
data object RecipeIngredientScanner

/** The raw weight of a weight-only recipe (no ingredients). */
@Serializable
data object RecipeRawWeight

/** Builder step 2: the pot. [changing]: opened from step 3 for another pot, so it goes back there. */
@Serializable
data class RecipePot(val changing: Boolean = false)

/** Builder step 3: the cooked weight. Also opened by the Diary's "cooking" banner (see `NutriAppShell`). */
@Serializable
data object RecipeCookedWeight

/** The result of a cooking: the ready version [versionId]. */
@Serializable
data class RecipeResult(val versionId: Long)

/** A recipe with its versions. */
@Serializable
data class RecipeDetail(val recipeId: Long)

/** Editing a product of the user's (My products tab). */
@Serializable
data class MyProductEdit(val foodId: Long)

/** A finished load: [value] is null when what was asked for is not there (any more). */
internal class Loaded<T>(val value: T?)

/** Every screen of the Recipes tab. */
fun NavGraphBuilder.recipesGraph(navController: NavHostController) {
    navigation<RecipesGraph>(startDestination = RecipesHome) {
        composable<RecipesHome> { RecipesHomeRoute(navController) }
        composable<RecipeBuilder> { entry -> RecipeBuilderRoute(navController, entry, entry.toRoute<RecipeBuilder>().fromWeight) }
        composable<RecipeIngredientPicker> { entry ->
            IngredientPickerRoute(onDone = { navController.leave(entry) }, onScan = { navController.navigate(RecipeIngredientScanner) })
        }
        composable<RecipeIngredientScanner> { entry ->
            val app = LocalAppCore.current
            val picker = remember(app) { ingredientPicker(app) }
            ScannerScreen(date = null, initialMeal = Meal.BREAKFAST, onClose = { navController.leave(entry) }, picker = picker)
        }
        composable<RecipeRawWeight> { entry -> RawWeightRoute(navController, entry) }
        composable<RecipePot> { entry -> PotRoute(navController, entry, entry.toRoute<RecipePot>().changing) }
        composable<RecipeCookedWeight> { entry -> CookedWeightRoute(navController, entry) }
        composable<RecipeResult> { entry -> ResultRoute(navController, entry, entry.toRoute<RecipeResult>().versionId) }
        composable<RecipeDetail> { entry -> DetailRoute(navController, entry, entry.toRoute<RecipeDetail>().recipeId) }
        composable<MyProductEdit> { entry ->
            EditProductRoute(
                foodId = entry.toRoute<MyProductEdit>().foodId,
                onDone = { navController.leave(entry) },
                onBack = { navController.leave(entry) },
            )
        }
    }
}

private fun BuilderStep.route(): Any = when (this) {
    BuilderStep.INGREDIENTS -> RecipeBuilder()
    BuilderStep.RAW_WEIGHT -> RecipeRawWeight
    BuilderStep.POT -> RecipePot()
    BuilderStep.COOKED_WEIGHT -> RecipeCookedWeight
}

/**
 * Leaves [entry]'s screen once. A second call does nothing: a double tap, or a reload that finds nothing after the
 * screen has been left already, must not take the screen under it along.
 */
private fun NavHostController.leave(entry: NavBackStackEntry) {
    if (currentBackStackEntry?.id == entry.id) popBackStack()
}

/** Goes on to [route] in place of [entry]'s screen, so that Back does not return into a step that is done. */
private fun NavHostController.replaceWith(entry: NavBackStackEntry, route: Any) {
    if (currentBackStackEntry?.id != entry.id) return
    navigate(route) { popUpTo(entry.destination.id) { inclusive = true } }
}

/** The screen's subject is gone (the version was saved or discarded, the recipe archived): leave it. */
@Composable
private fun LeaveWhenGone(loaded: Loaded<*>?, leave: () -> Unit) {
    LaunchedEffect(loaded) { if (loaded != null && loaded.value == null) leave() }
}

/** [RecipesScreen] with its state: the recipes and the pots, reloaded after every data change. */
@Composable
private fun RecipesHomeRoute(navController: NavHostController) {
    val app = LocalAppCore.current
    val version by rememberDataVersion()
    val state by produceState<RecipesState?>(null, version) { value = app.io { loadRecipes() } }
    val cookware by produceState<CookwareState?>(null, version) { value = app.io { loadCookware() } }
    var tab by rememberSaveable { mutableStateOf(RecipesTab.RECIPES) }
    var portionOf by rememberSaveable { mutableStateOf<Long?>(null) }
    val starter = rememberRecipeStarter { navController.navigate(it.route()) }

    RecipesScreen(
        state = state,
        cookware = cookware,
        tab = tab,
        onTab = { tab = it },
        onCreate = { starter.run(RecipeAction.New(it)) },
        onResume = { navController.navigate(it.route()) },
        onOpenRecipe = { navController.navigate(RecipeDetail(it)) },
        onLogPortion = { portionOf = it.recipeId },
        onCookAgain = { starter.run(RecipeAction.CookAgain(it.recipeId)) },
        onSavePot = { form -> app.write({ savePot(form) }) },
        onDeletePot = { id -> app.write({ recipes.deleteCookware(id) }) },
        onEditProduct = { navController.navigate(MyProductEdit(it)) },
    )
    UnfinishedQuestion(starter)
    portionOf?.let { LogPortionSheet(recipeId = it, onDismiss = { portionOf = null }) }
}

/** Step 1 wired to the domain: every change is stored at once, so the builder can be left at any moment. */
@Composable
private fun RecipeBuilderRoute(navController: NavHostController, entry: NavBackStackEntry, fromWeight: Boolean) {
    val app = LocalAppCore.current
    val undo = rememberUndoSnackbar()
    val version by rememberDataVersion()
    val loaded by produceState<Loaded<RecipeBuilderState>?>(null, version) { value = Loaded(app.io { loadBuilder() }) }
    LeaveWhenGone(loaded) { navController.leave(entry) }
    val state = loaded?.value ?: return

    RecipeBuilderScreen(
        state = state,
        onBack = { navController.leave(entry) },
        onAddIngredient = { navController.navigate(RecipeIngredientPicker) },
        onSetGrams = { line, grams -> app.write({ recipes.setIngredientGrams(line.id, grams) }) },
        onSwitch = { line -> app.write({ recipes.switchState(line.id) }) },
        onRemove = { line -> app.removeIngredient(undo, line) },
        onStartCooking = {
            app.scope.launch {
                val next = BuilderStep.afterIngredients(app.io { recipes.finishIngredients() })
                if (next != null) navController.replaceWith(entry, next.route())
                app.changed()
            }
        },
        onWeighOnly = { navController.navigate(RecipeRawWeight) },
        onEnterWeight = { if (fromWeight) navController.leave(entry) else navController.replaceWith(entry, RecipeCookedWeight) },
        onDiscard = { app.write({ recipes.cancel() }) },
    )
}

/** Removes an ingredient, with Undo: the same food and amount go back into the pot. */
private fun AppCore.removeIngredient(undo: UndoSnackbar, line: IngredientLine) {
    scope.launch {
        io { recipes.removeIngredient(line.id) }
        changed()
        if (undo.show(getString(Res.string.snackbar_deleted, line.name))) {
            io { recipes.addIngredient(line.foodId, line.grams) }
            changed()
        }
    }
}

/** Add food as the ingredient picker: what is chosen goes into the unfinished version, not into the diary. */
@Composable
private fun IngredientPickerRoute(onDone: () -> Unit, onScan: () -> Unit) {
    val app = LocalAppCore.current
    val picker = remember(app) { ingredientPicker(app) }
    IngredientPickerScreen(picker, onDone, onScan)
}

/** Adds the chosen food to the unfinished version; Undo takes it out again. */
private fun ingredientPicker(app: AppCore) = IngredientPicker { foodId, grams ->
    val added = app.io { recipes.addIngredient(foodId, grams) }
    if (added == null) null else suspend { app.io { recipes.removeIngredient(added.id) } }
}

@Composable
private fun RawWeightRoute(navController: NavHostController, entry: NavBackStackEntry) {
    val app = LocalAppCore.current
    val version by rememberDataVersion()
    val loaded by produceState<Loaded<RecipeBuilderState>?>(null, version) { value = Loaded(app.io { loadBuilder() }) }
    LeaveWhenGone(loaded) { navController.leave(entry) }
    val state = loaded?.value ?: return

    RawWeightScreen(
        recipeName = state.name,
        unit = state.unit,
        onBack = { navController.leave(entry) },
        onStart = { grams ->
            app.scope.launch {
                val started = app.io { recipes.setRawWeight(grams) }
                if (started != null && navController.currentBackStackEntry?.id == entry.id) {
                    // Step 1 under this screen (when the recipe began there) is done as well.
                    if (navController.popBackStack<RecipeBuilder>(inclusive = true)) {
                        navController.navigate(RecipePot())
                    } else {
                        navController.replaceWith(entry, RecipePot())
                    }
                }
                app.changed()
            }
        },
    )
}

@Composable
private fun PotRoute(navController: NavHostController, entry: NavBackStackEntry, changing: Boolean) {
    val app = LocalAppCore.current
    val version by rememberDataVersion()
    val loaded by produceState<Loaded<PotChoice>?>(null, version) { value = Loaded(app.io { loadPotChoice() }) }
    LeaveWhenGone(loaded) { navController.leave(entry) }
    val state = loaded?.value ?: return

    PotScreen(
        state = state,
        changing = changing,
        onBack = { navController.leave(entry) },
        onChoose = { id -> app.write({ recipes.chooseCookware(id) }) },
        // A pot added here is the one the dish is in.
        onAddPot = { form -> app.write({ savePot(form)?.let(recipes::chooseCookware) }) },
        onEnterWeight = { navController.replaceWith(entry, RecipeCookedWeight) },
        onLater = { navController.leave(entry) },
    )
}

@Composable
private fun CookedWeightRoute(navController: NavHostController, entry: NavBackStackEntry) {
    val app = LocalAppCore.current
    val version by rememberDataVersion()
    val loaded by produceState<Loaded<CookedWeightForm>?>(null, version) { value = Loaded(app.io { loadCookedWeight() }) }
    LeaveWhenGone(loaded) { navController.leave(entry) }
    val form = loaded?.value ?: return

    CookedWeightScreen(
        form = form,
        onBack = { navController.leave(entry) },
        onChangePot = { navController.navigate(RecipePot(changing = true)) },
        onIngredients = { navController.navigate(RecipeBuilder(fromWeight = true)) },
        onSave = { scaleGrams ->
            app.scope.launch {
                // The form lets only a reading above the pot through; a pot changed in between is caught here.
                val saved = runCatching { app.io { recipes.finishCooking(scaleGrams) } }.getOrNull()
                if (saved != null) navController.replaceWith(entry, RecipeResult(saved.id))
                app.changed()
            }
        },
        onDiscard = { app.write({ recipes.cancel() }) },
    )
}

@Composable
private fun ResultRoute(navController: NavHostController, entry: NavBackStackEntry, versionId: Long) {
    val app = LocalAppCore.current
    val version by rememberDataVersion()
    val loaded by produceState<Loaded<RecipeResultState>?>(null, versionId, version) { value = Loaded(app.io { loadResult(versionId) }) }
    var logging by rememberSaveable { mutableStateOf(false) }
    LeaveWhenGone(loaded) { navController.leave(entry) }
    val result = loaded?.value ?: return

    RecipeResultScreen(
        result = result,
        onBack = { navController.leave(entry) },
        onLogPortion = { logging = true },
        onDone = { navController.leave(entry) },
    )
    if (logging) {
        // The pot that was just cooked, also when the recipe has a newer one by now.
        LogPortionSheet(recipeId = result.version.recipeId, versionId = result.version.id, onDismiss = { logging = false })
    }
}

@Composable
private fun DetailRoute(navController: NavHostController, entry: NavBackStackEntry, recipeId: Long) {
    val app = LocalAppCore.current
    val version by rememberDataVersion()
    val loaded by produceState<Loaded<RecipeDetailState>?>(null, recipeId, version) { value = Loaded(app.io { loadRecipeDetail(recipeId) }) }
    var logging by rememberSaveable { mutableStateOf(false) }
    val starter = rememberRecipeStarter { navController.navigate(it.route()) }
    LeaveWhenGone(loaded) { navController.leave(entry) }
    val state = loaded?.value ?: return

    RecipeDetailScreen(
        state = state,
        onBack = { navController.leave(entry) },
        onLogPortion = { logging = true },
        onCookAgain = { starter.run(RecipeAction.CookAgain(recipeId)) },
        onEdit = { starter.run(RecipeAction.Edit(recipeId)) },
        onArchive = { app.write({ archiveRecipe(recipeId) }) },
    )
    UnfinishedQuestion(starter)
    if (logging) LogPortionSheet(recipeId = recipeId, onDismiss = { logging = false })
}

/** Adds the pot of [form], or changes the one it names. Returns the pot's id, or null when the form cannot be saved. */
internal fun NutriCore.savePot(form: CookwareForm): Long? {
    val tare = form.tareGrams
    if (tare == null || !form.canSave) return null
    val id = form.id
    return if (id == null) recipes.addCookware(form.trimmedName, tare) else recipes.updateCookware(id, form.trimmedName, tare)?.id
}

/** Archives a recipe. Its unfinished version, if it has one, goes with it: there is nothing left to finish it for. */
internal fun NutriCore.archiveRecipe(recipeId: Long) {
    if (recipes.current()?.recipeId == recipeId) recipes.cancel()
    recipes.archive(recipeId)
}
