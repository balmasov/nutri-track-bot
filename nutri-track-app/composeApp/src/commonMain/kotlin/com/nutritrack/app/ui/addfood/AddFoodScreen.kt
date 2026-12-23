package com.nutritrack.app.ui.addfood

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.backhandler.BackHandler
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.nutritrack.app.core.AppCore
import com.nutritrack.app.core.LocalAppCore
import com.nutritrack.app.core.rememberDataVersion
import com.nutritrack.app.resources.Res
import com.nutritrack.app.resources.action_back
import com.nutritrack.app.resources.add_food_clear_search
import com.nutritrack.app.resources.add_food_done
import com.nutritrack.app.resources.add_food_done_count
import com.nutritrack.app.resources.add_food_frequent_empty
import com.nutritrack.app.resources.add_food_from_server
import com.nutritrack.app.resources.add_food_group_branded
import com.nutritrack.app.resources.add_food_group_foods
import com.nutritrack.app.resources.add_food_group_own
import com.nutritrack.app.resources.add_food_lite_note
import com.nutritrack.app.resources.add_food_log_last
import com.nutritrack.app.resources.add_food_meal_chip
import com.nutritrack.app.resources.add_food_no_results
import com.nutritrack.app.resources.add_food_no_results_hint
import com.nutritrack.app.resources.add_food_offline_line
import com.nutritrack.app.resources.update_search_line
import com.nutritrack.app.resources.direct_failed_line
import com.nutritrack.app.resources.direct_failed_search
import com.nutritrack.app.resources.direct_failed_search_choose
import com.nutritrack.app.resources.direct_failed_search_ingredient
import com.nutritrack.app.resources.direct_group
import com.nutritrack.app.resources.direct_notice
import com.nutritrack.app.resources.direct_searching
import com.nutritrack.app.resources.direct_too_often
import com.nutritrack.app.resources.direct_try_again
import com.nutritrack.app.resources.add_food_per_100
import com.nutritrack.app.resources.add_food_quick_add
import com.nutritrack.app.resources.add_food_recent_empty
import com.nutritrack.app.resources.add_food_recipes_empty
import com.nutritrack.app.resources.add_food_search_hint
import com.nutritrack.app.resources.add_food_searching_server
import com.nutritrack.app.resources.add_food_server_hint
import com.nutritrack.app.resources.add_food_shortcut_amount
import com.nutritrack.app.resources.add_food_tab_frequent
import com.nutritrack.app.resources.add_food_tab_meals
import com.nutritrack.app.resources.add_food_tab_recent
import com.nutritrack.app.resources.add_food_tab_recipes
import com.nutritrack.app.resources.diary_scan_barcode
import com.nutritrack.app.resources.ic_add
import com.nutritrack.app.resources.ic_arrow_back
import com.nutritrack.app.resources.ic_close
import com.nutritrack.app.resources.ic_scan
import com.nutritrack.app.resources.ic_search
import com.nutritrack.app.resources.locale_tag
import com.nutritrack.app.resources.recipe_add_ingredient
import com.nutritrack.app.resources.recipe_ingredient_added
import com.nutritrack.app.resources.entry_change_food
import com.nutritrack.app.resources.recipe_picker_add_last
import com.nutritrack.app.resources.recipe_picker_no_results_hint
import com.nutritrack.app.resources.saved_meal_items
import com.nutritrack.app.resources.saved_meal_log
import com.nutritrack.app.resources.saved_meal_nothing_left
import com.nutritrack.app.resources.saved_meals_empty
import com.nutritrack.app.resources.snackbar_logged
import com.nutritrack.app.resources.unit_g
import com.nutritrack.app.resources.unit_ml
import com.nutritrack.app.ui.components.NutriListRow
import com.nutritrack.app.ui.components.NutriSnackbarHost
import com.nutritrack.app.ui.components.RowActionButton
import com.nutritrack.app.ui.components.ScanBarcodeAction
import com.nutritrack.app.ui.components.UndoSnackbar
import com.nutritrack.app.ui.components.rememberUndoSnackbar
import com.nutritrack.app.ui.diary.CopyActions
import com.nutritrack.app.ui.diary.DiaryTexts
import com.nutritrack.app.ui.diary.SavedMealRow
import com.nutritrack.app.ui.diary.nutrientsLine
import com.nutritrack.app.ui.diary.savedMealRows
import com.nutritrack.app.ui.format.LocalFormatters
import com.nutritrack.app.ui.recipes.Loaded
import com.nutritrack.app.ui.recipes.PortionTarget
import com.nutritrack.app.ui.recipes.RecipePortionSheet
import com.nutritrack.app.ui.recipes.RecipeRow
import com.nutritrack.app.ui.recipes.cookedOnText
import com.nutritrack.app.ui.recipes.kcalPer100Text
import com.nutritrack.app.ui.recipes.loadPortionTarget
import com.nutritrack.app.ui.recipes.logPortion
import com.nutritrack.app.ui.scanner.AddFromLabelScreen
import com.nutritrack.app.ui.text.getString
import com.nutritrack.app.ui.text.stringResource
import com.nutritrack.shared.NutriCore
import com.nutritrack.shared.barcode.BarcodeText
import com.nutritrack.shared.diary.DiaryService
import com.nutritrack.shared.diary.input.ParsedInput
import com.nutritrack.shared.diary.model.DisplayUnit
import com.nutritrack.shared.diary.model.Meal
import com.nutritrack.shared.diary.model.RepeatCandidate
import com.nutritrack.shared.direct.DirectLookup
import com.nutritrack.shared.direct.LookupFallback
import com.nutritrack.shared.food.model.Gtin
import com.nutritrack.shared.food.model.OffProduct
import com.nutritrack.shared.food.model.Nutrients
import com.nutritrack.shared.food.product.Product
import com.nutritrack.shared.food.product.ProductCatalog
import com.nutritrack.shared.food.product.ProductRef
import com.nutritrack.shared.food.rawcooked.WeighedAs
import com.nutritrack.shared.food.search.FoodSearchResult
import com.nutritrack.shared.food.source.FoodSearchState
import com.nutritrack.app.ui.fooddb.PackOfferLine
import com.nutritrack.app.ui.fooddb.PackOfferReason
import com.nutritrack.app.ui.fooddb.PackOfferSheet
import com.nutritrack.shared.packs.PackKind
import com.nutritrack.shared.packs.PackOfferEnd
import com.nutritrack.shared.packs.PackOfferFor
import com.nutritrack.shared.packs.PackOfferKind
import com.nutritrack.shared.recipe.ListedRecipe
import com.nutritrack.shared.recipe.RecipeService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.painterResource

/**
 * Recent and Frequent (filtered in lite mode), the user's unit, and [serverHint]: with no food database on the
 * phone, where every food comes from our server, the search says so once and points to the offline databases. [liteKcal]: the lists
 * show only foods with at least that many kcal per 100 g (lite mode), null when they are not filtered.
 */
internal data class AddFoodData(
    val recent: List<RepeatCandidate>,
    val frequent: List<RepeatCandidate>,
    val unit: DisplayUnit,
    val serverHint: Boolean = false,
    val savedMeals: List<SavedMealRow> = emptyList(),
    val liteKcal: Double? = null,
    val recipes: List<RecipeRow> = emptyList(),
)

/**
 * The Recipes tab of Add food (UX foundation 3.2, U12 "eat a portion from the pot"): the user's recipes that can be
 * logged, in the order of the Recipes list. A weight-only recipe has no calories to log, so it stays on the Recipes
 * screen; a recipe that is still cooking is not listed until it has its cooked weight.
 */
internal fun addFoodRecipeRows(listed: List<ListedRecipe>, zone: TimeZone): List<RecipeRow> =
    listed.map { RecipeRow.of(it, zone) }.filter { it.loggable }

/** [forPicker]: a recipe's ingredients are not filtered by lite mode (it is about logging, not about cooking). */
internal fun NutriCore.loadAddFood(forPicker: Boolean = false): AddFoodData {
    val profile = profiles.get()
    val lite = profile.lite && !forPicker
    val recent = diary.recent(lite)
    return AddFoodData(recent, diary.frequent(lite), profile.displayUnit, showServerHint(recent.isEmpty()), savedMealRows(),
        liteKcal = energyDenseKcal.takeIf { lite },
        // A recipe is not an ingredient: no Recipes tab while picking one.
        recipes = if (forPicker) emptyList() else addFoodRecipeRows(recipes.recipes(), profile.zone))
}

/**
 * Online search, nothing logged yet and no database on the phone: a build without the pack inside the app, or its
 * pack was deleted. (A new install has the basic pack, [com.nutritrack.app.core.BundledPacks], and no hint.)
 */
internal fun NutriCore.showServerHint(nothingLogged: Boolean): Boolean =
    nothingLogged && hasServer && !appState.get().offlineOnly && !appStatus.updateRequired() && PackKind.entries.none { packs.installed(it) }

/** Search results in the groups of UX foundation 3.2: the user's own, then foods, then packaged products. */
internal data class ResultGroups(
    val own: List<FoodSearchResult>,
    val foods: List<FoodSearchResult>,
    val branded: List<FoodSearchResult>,
) {
    val isEmpty: Boolean get() = own.isEmpty() && foods.isEmpty() && branded.isEmpty()

    companion object {
        fun of(results: List<FoodSearchResult>): ResultGroups = ResultGroups(
            own = results.filter { it.type != FoodSearchResult.Type.REFERENCE_FOOD },
            foods = results.filter { it.type == FoodSearchResult.Type.REFERENCE_FOOD && it.source.generic },
            branded = results.filter { it.type == FoodSearchResult.Type.REFERENCE_FOOD && !it.source.generic },
        )
    }
}

/** The amount sheet's target for a search result. */
internal fun FoodSearchResult.target(): AmountTarget =
    if (type == FoodSearchResult.Type.USER_RECIPE) AmountTarget.Recipe(id, name) else AmountTarget.Food(ProductRef.food(id), name)

/** The amount sheet's target for a Recent/Frequent row. */
internal fun RepeatCandidate.target(): AmountTarget? {
    val food = foodId
    val off = offCode
    val recipe = recipeId
    return when {
        food != null -> AmountTarget.Food(ProductRef.food(food), description)
        off != null -> AmountTarget.Food(ProductRef.off(off), description)
        recipe != null -> AmountTarget.Recipe(recipe, description)
        else -> null
    }
}

private const val SEARCH_LIMIT = 40

/**
 * How long the search must have rested on "the server is not there" before the offer sheet comes up by itself, or
 * Open Food Facts is asked. Not shorter than `DirectLookup.TYPING_PAUSE_MS`: Open Food Facts is asked when the
 * typing has stopped, never on each key.
 */
private val OFFER_PAUSE = 700.milliseconds

/**
 * What Open Food Facts, asked by the phone itself, added to a search (S5-02): the step after our server, taken only
 * while the server is not there.
 *
 * @param text the search text it belongs to
 */
internal data class DirectSearch(val text: String, val state: State, val products: List<OffProduct> = emptyList(), val tooOften: Boolean = false) {
    enum class State { LOADING, DONE, FAILED }

    companion object {
        /** The screen's state for an answer; null when nothing was asked. */
        fun of(text: String, answer: DirectLookup.Search): DirectSearch? = when (answer) {
            is DirectLookup.Search.Results -> DirectSearch(text, State.DONE, answer.products)
            is DirectLookup.Search.Failed -> DirectSearch(text, State.FAILED, tooOften = answer.tooOften)
            DirectLookup.Search.NotAllowed -> null
        }
    }
}

/** The second line of a result row: the state ("Raw"), and "Online" for a food that is not on the phone yet. */
internal fun resultSupporting(state: String?, fromServer: String?): String? =
    listOfNotNull(state, fromServer).joinToString(" · ").ifEmpty { null }

/**
 * What the search shows around the result groups: the quiet line when our server cannot be reached or needs a newer
 * version of the app, the line
 * while its answer is on the way, and "Nothing found" only when nobody can add anything any more.
 */
internal data class SearchNotes(
    val offline: Boolean,
    val searchingServer: Boolean,
    val nothingFound: Boolean,
    val updateRequired: Boolean = false,
    /** Open Food Facts is being asked directly. */
    val searchingDirect: Boolean = false,
    /** Neither our server nor Open Food Facts answered: with [nothingFound] the end of the road, else a quiet line. */
    val directFailed: Boolean = false,
) {
    companion object {
        /** @param direct what Open Food Facts added for this search text, if it was asked */
        fun of(state: FoodSearchState, direct: DirectSearch? = null): SearchNotes {
            val waiting = state.server == FoodSearchState.Server.LOADING
            val mine = direct?.takeIf { it.text == state.query && state.serverDown }
            val waitingDirect = mine?.state == DirectSearch.State.LOADING
            return SearchNotes(
                offline = state.server == FoodSearchState.Server.UNREACHABLE,
                searchingServer = waiting,
                nothingFound = state.results.isEmpty() && !waiting && !waitingDirect && mine?.products.isNullOrEmpty(),
                updateRequired = state.server == FoodSearchState.Server.UPDATE_REQUIRED,
                searchingDirect = waitingDirect,
                directFailed = mine?.state == DirectSearch.State.FAILED,
            )
        }
    }
}

/**
 * @param grams an amount typed in the search, or the amount of a Recent entry ([logged]); null: none
 * @param unit the unit to open on when the user typed one ("chicken 5 oz"); null: the usual unit
 * @param weighed the "I weighed it" position to open on: the one of a Recent entry, or a state typed in the search
 * @param servings the label servings of a Recent entry
 * @param logged opened from what was logged (Recent): it opens on that amount, servings as servings
 */
internal data class SheetRequest(
    val target: AmountTarget,
    val grams: Double?,
    val fromSearch: Boolean,
    val unit: DisplayUnit? = null,
    val weighed: WeighedAs? = null,
    val servings: Double? = null,
    val logged: Boolean = false,
) {
    /** How the amount sheet opens (one rule for every way in, [AmountUnit.initial]). */
    fun opening(displayUnit: DisplayUnit): Opening = when {
        grams == null -> Opening.Usual
        logged -> Opening.Logged(grams, servings)
        else -> Opening.Typed(grams, unit ?: displayUnit)
    }

    companion object {
        /** Keeps the open sheet across a trip to My yields (Change) and back, and across rotation. */
        val saver: Saver<SheetRequest?, Any> = listSaver(
            save = { r ->
                if (r == null) emptyList() else listOf(
                    when (val t = r.target) {
                        is AmountTarget.Food -> "f:" + t.ref.encode()
                        is AmountTarget.Recipe -> "r:" + t.recipeId
                    },
                    r.target.name, r.grams?.toString().orEmpty(), r.fromSearch.toString(), r.unit?.name.orEmpty(),
                    r.weighed?.name.orEmpty(), r.servings?.toString().orEmpty(), r.logged.toString(),
                )
            },
            restore = { saved ->
                val kind = saved.getOrNull(0) as String?
                val name = saved.getOrNull(1) as String?
                val target = when {
                    kind == null || name == null -> null
                    kind.startsWith("r:") -> kind.substring(2).toLongOrNull()?.let { AmountTarget.Recipe(it, name) }
                    else -> ProductRef.decode(kind.substring(2))?.let { AmountTarget.Food(it, name) }
                }
                target?.let {
                    SheetRequest(
                        it,
                        (saved[2] as String).toDoubleOrNull(),
                        (saved[3] as String).toBoolean(),
                        (saved[4] as String).takeIf(String::isNotEmpty)?.let(DisplayUnit::valueOf),
                        (saved[5] as String).takeIf(String::isNotEmpty)?.let(WeighedAs::valueOf),
                        (saved[6] as String).toDoubleOrNull(),
                        (saved[7] as String).toBoolean(),
                    )
                }
            },
        )
    }
}

/**
 * Makes Add food the picker of a recipe's ingredients: the same search, online and offline, and a food from our
 * server is stored on the phone when it is opened. What is chosen goes to [add] instead of the diary.
 *
 * @param title the screen's title; null: "Add ingredient"
 * @param add stores the food with its amount in grams; returns how to take it back (the snackbar's Undo), or null
 * when nothing was stored
 */
class IngredientPicker(
    val title: StringResource? = null,
    val add: suspend (foodId: Long, grams: Double) -> (suspend () -> Unit)?,
)

/** What can be an ingredient among the search results: foods, the user's own included, but not other recipes. */
internal fun pickableResults(results: List<FoodSearchResult>): List<FoodSearchResult> =
    results.filter { it.type != FoodSearchResult.Type.USER_RECIPE }

/**
 * What can be an ingredient among Recent and Frequent: rows of a food or of an Open Food Facts product (copied into
 * the user's products when picked), not recipes.
 */
internal fun pickableCandidates(rows: List<RepeatCandidate>): List<RepeatCandidate> =
    rows.filter { it.foodId != null || it.offCode != null }

/**
 * Add food (UX foundation 3.2). Opens on Recent with the keyboard closed, unless Recent is empty; stays open after
 * each add with "Done (n)". Row "+" logs the last amount; tapping a row opens the amount sheet.
 *
 * @param date the diary day to log to
 * @param initialMeal the meal from the FAB (time of day) or a meal's "+ Add"
 * @param openQuickAdd open the quick-add sheet at once (the first-log card's "Just the calories")
 */
@Composable
fun AddFoodScreen(
    date: LocalDate,
    initialMeal: Meal,
    onDone: () -> Unit,
    openQuickAdd: Boolean = false,
    onScan: ((Meal) -> Unit)? = null,
    onOpenYield: ((foodId: Long) -> Unit)? = null,
    showBack: Boolean = true,
) {
    FoodSearchScreen(date, initialMeal, onDone, openQuickAdd, picker = null, onScan = onScan, onOpenYield = onOpenYield, showBack = showBack)
}

/**
 * Add food as the picker of ingredients for a recipe (UX foundation 3.5 "Ingredient search reuses Add food"): the
 * same Recent, Frequent and search, with the amount sheet saying "Add". Recipes, scanned products and quick add
 * are not offered: an ingredient is a food with its weight.
 */
@Composable
fun IngredientPickerScreen(picker: IngredientPicker, onDone: () -> Unit, onScan: (() -> Unit)? = null) {
    FoodSearchScreen(
        date = null, initialMeal = Meal.BREAKFAST, onDone = onDone, openQuickAdd = false, picker = picker,
        onScan = onScan?.let { scan -> { _: Meal -> scan() } },
    )
}

/**
 * Add food as the chooser of another food for a diary entry (S5-03 "change the food"): the same Recent, Frequent,
 * Recipes and search, online and offline. Nothing is logged here and no amount is asked: what is tapped goes to
 * [onChosen], with the state it was last weighed in when the row knows one, and the entry's sheet goes on with it.
 * A saved meal is several foods, a quick add is none, and a scan has its own way to the diary: they are not offered.
 *
 * @param title what the food is chosen for: "Change food", or "Add food" for a new item of a day template
 */
@Composable
internal fun FoodChooserScreen(
    onChosen: (AmountTarget, WeighedAs?) -> Unit,
    onBack: () -> Unit,
    title: StringResource = Res.string.entry_change_food,
) {
    FoodSearchScreen(
        date = null, initialMeal = Meal.BREAKFAST, onDone = onBack, openQuickAdd = false, picker = null, onScan = null,
        chooser = onChosen, chooserTitle = title,
    )
}

/**
 * @param date the diary day to log to; null with a [picker] or a [chooser], which log nothing
 * @param onScan opens the scanner for the meal chosen here (UX foundation 3.4); null: no scan action
 * @param showBack false in the diary's second pane on a tablet, which stays open: there Done starts afresh
 * @param chooser takes what is tapped instead of the amount sheet ([FoodChooserScreen])
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalComposeUiApi::class)
@Composable
private fun FoodSearchScreen(
    date: LocalDate?,
    initialMeal: Meal,
    onDone: () -> Unit,
    openQuickAdd: Boolean,
    picker: IngredientPicker?,
    onScan: ((Meal) -> Unit)?,
    onOpenYield: ((foodId: Long) -> Unit)? = null,
    showBack: Boolean = true,
    chooser: ((AmountTarget, WeighedAs?) -> Unit)? = null,
    chooserTitle: StringResource = Res.string.entry_change_food,
) {
    val app = LocalAppCore.current
    val format = LocalFormatters.current
    val version by rememberDataVersion()
    val data by produceState<AddFoodData?>(null, version) { value = app.io { loadAddFood(forPicker = picker != null) } }
    var meal by rememberSaveable { mutableStateOf(initialMeal) }
    var query by rememberSaveable { mutableStateOf("") }
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var added by rememberSaveable { mutableIntStateOf(0) }
    var mealMenu by remember { mutableStateOf(false) }
    var sheet by rememberSaveable(stateSaver = SheetRequest.saver) { mutableStateOf<SheetRequest?>(null) }
    // A tapped row: its amount sheet, or, when a food is only being chosen, the choice.
    val open: (SheetRequest) -> Unit = { request -> if (chooser != null) chooser(request.target, request.weighed) else sheet = request }
    // Nothing is logged from here: an ingredient is picked, or another food is chosen for an entry.
    val logging = picker == null && chooser == null
    // "These values look wrong" → Enter from label: the label form for the product's barcode, over the screen.
    var labelFor by remember { mutableStateOf<Product?>(null) }
    var quickAdd by rememberSaveable { mutableStateOf(openQuickAdd) }
    var quickAddValues by remember { mutableStateOf<ParsedInput.QuickAdd?>(null) }
    val searchFocus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    val undo = rememberUndoSnackbar()
    val logger = remember(app, undo) { Logger(app, undo, onUndone = { if (added > 0) added-- }) }
    val today by produceState<LocalDate?>(null) { value = app.io { diary.today() } }
    val copy = remember(app, undo, format) { CopyActions(app, undo, format) { today ?: date ?: LocalDate(1970, 1, 1) } }
    val unit = data?.unit ?: DisplayUnit.G

    val trimmed = query.trim()
    // "oatmeal 60g" searches "oatmeal" and opens the sheet on 60 g; "+350 p20" offers a quick add (not for an ingredient).
    val shortcut = remember(trimmed, logging) {
        TypedShortcut.of(trimmed).let { if (!logging && it is TypedShortcut.QuickAdd) TypedShortcut.Search(trimmed) else it }
    }
    val searchText = shortcut.searchText.orEmpty()
    val typedGrams = (shortcut as? TypedShortcut.WithAmount)?.grams
    val typedUnit = (shortcut as? TypedShortcut.WithAmount)?.let { if (it.ounces) DisplayUnit.OZ else DisplayUnit.G }
    val typedWeighed = (shortcut as? TypedShortcut.WithAmount)?.weighed
    val language = stringResource(Res.string.locale_tag)
    // The phone's foods come first; in online mode our server's are added when they arrive. NutriCore.foodSearch
    // waits for a pause in typing before either, and a newer text drops the older one (this producer restarts).
    val scope = rememberCoroutineScope()
    var again by remember { mutableIntStateOf(0) } // "Try again": the whole search once more, the phone first
    val search by produceState<FoodSearchState?>(null, searchText, version, again) {
        if (searchText.isEmpty()) {
            value = null
        } else {
            app.core.foodSearch.search(searchText, language, SEARCH_LIMIT).collect { value = it }
        }
    }

    // Our server is not there (S5-02): the databases that could have answered are offered, as a line under the
    // result and, when the phone found nothing at all, in a sheet that comes up by itself once the typing has stopped.
    // Without the sheet, and after "Not now" in it, the search goes on to Open Food Facts (`LookupFallback`).
    var offer by remember { mutableStateOf<PackOfferReason?>(null) }
    var offerLine by remember { mutableStateOf(false) }
    var offerStalled by remember { mutableStateOf(false) } // "Download" was tapped in the sheet, but nothing runs
    var afterOffer by remember { mutableIntStateOf(0) }
    var direct by remember { mutableStateOf<DirectSearch?>(null) }
    var directNotice by remember { mutableStateOf(false) }
    var submitted by remember { mutableStateOf<String?>(null) } // the text the keyboard's Search key was pressed on
    val serverDown = search?.serverDown == true
    // What the screen shows of the results: an ingredient picker leaves some out.
    val deadEnd = serverDown && search?.results?.let { if (picker != null) pickableResults(it) else it }.isNullOrEmpty()
    LaunchedEffect(searchText, serverDown, deadEnd, version, afterOffer, submitted, again) {
        offerLine = serverDown && app.io { packOffers.canOffer(PackOfferFor.SEARCH) }
        if (!serverDown) return@LaunchedEffect
        // Asked for this text already (the keys also change when a database arrives or a sheet closes).
        if (direct?.let { it.text == searchText && it.state != DirectSearch.State.LOADING } == true) return@LaunchedEffect
        if (submitted != searchText) delay(OFFER_PAUSE)
        val step = when {
            // The sheet is up: what follows is decided when it ends, unless its download cannot start.
            offer != null && !offerStalled -> return@LaunchedEffect
            offer != null -> app.io { lookupFallback.afterOffer(PackOfferEnd.CANNOT_START, serverDown = true) }
            else -> app.io { lookupFallback.afterSearch(deadEnd) }
        }
        when (step) {
            LookupFallback.Step.OFFER -> {
                keyboard?.hide()
                offer = PackOfferReason.SERVER_DOWN
            }
            LookupFallback.Step.DIRECT -> {
                direct = DirectSearch(searchText, DirectSearch.State.LOADING)
                // Cancelled with this effect when the text changes: the request is taken off the wire.
                val answer = withContext(Dispatchers.Default) {
                    app.core.directLookup.search(searchText) { first -> if (first) directNotice = true }
                }
                direct = DirectSearch.of(searchText, answer)
            }
            else -> Unit
        }
    }

    // The keyboard opens by itself only when there is nothing to repeat yet (first days).
    val recentEmpty = data?.recent?.isEmpty()
    LaunchedEffect(recentEmpty) {
        if (recentEmpty == true) runCatching { searchFocus.requestFocus() }
    }

    fun logged(fromSearch: Boolean) {
        added++
        if (fromSearch) {
            query = ""
            runCatching { searchFocus.requestFocus() }
        }
    }

    val wrong = labelFor
    val gtin = wrong?.offCode?.let(Gtin::normalize)
    if (wrong != null && gtin != null) {
        BackHandler { labelFor = null }
        AddFromLabelScreen(
            gtin = gtin,
            shownCode = BarcodeText.printed(gtin),
            prefill = wrong,
            forIngredient = picker != null,
            // The saved product (found first from now on) opens in the amount sheet, as after a scan.
            onSaved = { saved ->
                labelFor = null
                sheet = SheetRequest(AmountTarget.Food(saved.ref, saved.diaryName()), null, fromSearch = true)
            },
            onBack = { labelFor = null },
        )
        return
    }

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = {
                    if (showBack) {
                        IconButton(onClick = onDone) {
                            Icon(painterResource(Res.drawable.ic_arrow_back), stringResource(Res.string.action_back))
                        }
                    }
                },
                title = {
                    if (chooser != null) {
                        Text(stringResource(chooserTitle))
                    } else if (picker != null) {
                        Text(stringResource(picker.title ?: Res.string.recipe_add_ingredient))
                    } else {
                        Box {
                            TextButton(onClick = { mealMenu = true }) {
                                Text(stringResource(Res.string.add_food_meal_chip, stringResource(DiaryTexts.mealName(meal))))
                            }
                            DropdownMenu(expanded = mealMenu, onDismissRequest = { mealMenu = false }) {
                                Meal.entries.forEach { m ->
                                    DropdownMenuItem(
                                        text = { Text(stringResource(DiaryTexts.mealName(m))) },
                                        onClick = { meal = m; mealMenu = false },
                                    )
                                }
                            }
                        }
                    }
                },
                actions = {
                    if (onScan != null) ScanBarcodeAction { onScan(meal) }
                    // Choosing a food ends with the choice; the way out without one is Back.
                    if (chooser == null) TextButton(onClick = onDone) {
                        Text(
                            if (added > 0) stringResource(Res.string.add_food_done_count, added)
                            else stringResource(Res.string.add_food_done),
                        )
                    }
                },
            )
        },
        snackbarHost = { NutriSnackbarHost() },
    ) { innerPadding ->
        Column(Modifier.fillMaxSize().padding(top = innerPadding.calculateTopPadding())) {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).focusRequester(searchFocus),
                placeholder = { Text(stringResource(Res.string.add_food_search_hint)) },
                leadingIcon = { Icon(painterResource(Res.drawable.ic_search), contentDescription = null) },
                trailingIcon = if (query.isNotEmpty()) {
                    {
                        IconButton(onClick = { query = "" }) {
                            Icon(painterResource(Res.drawable.ic_close), stringResource(Res.string.add_food_clear_search))
                        }
                    }
                } else {
                    null
                },
                singleLine = true,
                keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = androidx.compose.foundation.text.KeyboardActions(onSearch = { keyboard?.hide(); submitted = searchText }),
            )
            if (data?.serverHint == true) {
                Text(
                    stringResource(Res.string.add_food_server_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                )
            }
            val listPadding = PaddingValues(bottom = innerPadding.calculateBottomPadding() + 16.dp)
            if (trimmed.isEmpty()) {
                // Scrollable: at 200 % font size a fixed row broke "Frequent" in the middle of the word.
                PrimaryScrollableTabRow(selectedTabIndex = tab, edgePadding = 16.dp) {
                    Tab(selected = tab == 0, onClick = { tab = 0 }, text = { Text(stringResource(Res.string.add_food_tab_recent)) })
                    Tab(selected = tab == 1, onClick = { tab = 1 }, text = { Text(stringResource(Res.string.add_food_tab_frequent)) })
                    // A recipe or a saved meal is logged, not an ingredient: no Recipes or Meals tab while picking one.
                    if (picker == null) {
                        Tab(selected = tab == 2, onClick = { tab = 2 }, text = { Text(stringResource(Res.string.add_food_tab_recipes)) })
                        // A saved meal is several foods: not something one entry can become.
                        if (chooser == null) {
                            Tab(selected = tab == 3, onClick = { tab = 3 }, text = { Text(stringResource(Res.string.add_food_tab_meals)) })
                        }
                    }
                }
                if (tab == 2 && picker == null) {
                    RecipesTab(
                        rows = data?.recipes,
                        contentPadding = listPadding,
                        // The portion sheet of the recipe's latest cooking: cooked grams, part of the pot or "as raw".
                        onOpen = { row -> open(SheetRequest(AmountTarget.Recipe(row.recipeId, row.name), null, fromSearch = false)) },
                    )
                    return@Column
                }
                if (tab == 3 && picker == null && date != null) {
                    SavedMealsTab(
                        rows = data?.savedMeals,
                        contentPadding = listPadding,
                        onLog = { row ->
                            copy.logSavedMeal(row.meal, meal, date, onLogged = { added++ }, onUndone = { if (added > 0) added-- })
                        },
                    )
                    return@Column
                }
                val rows = (if (tab == 0) data?.recent else data?.frequent)?.let { if (picker != null) pickableCandidates(it) else it }
                LazyColumn(Modifier.fillMaxSize(), contentPadding = listPadding) {
                    data?.liteKcal?.let { kcal ->
                        item(key = "lite") {
                            Text(
                                stringResource(Res.string.add_food_lite_note, format.kcalWithUnit(kcal)),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                            )
                        }
                    }
                    if (rows != null && rows.isEmpty()) {
                        item {
                            Text(
                                stringResource(if (tab == 0) Res.string.add_food_recent_empty else Res.string.add_food_frequent_empty),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(16.dp),
                            )
                        }
                    }
                    items(rows.orEmpty(), key = { it.key }) { candidate ->
                        val amount = candidate.weighedState?.let { weighedAmount(candidate.grams, it, unit) }
                            ?: loggedAmount(candidate.grams, candidate.servings, candidate.amountUnit, unit)
                        NutriListRow(
                            headline = candidate.description,
                            valueSupporting = amount,
                            onClick = {
                                candidate.target()?.let {
                                    open(SheetRequest(it, candidate.grams, fromSearch = false, weighed = candidate.weighedAs,
                                        servings = candidate.servings, logged = true))
                                }
                            },
                            // "+" logs the last amount at once: there is nothing to log while a food is only chosen.
                            trailingAction = if (chooser != null) null else {
                              {
                                RowActionButton(
                                    painterResource(Res.drawable.ic_add),
                                    stringResource(if (picker != null) Res.string.recipe_picker_add_last else Res.string.add_food_log_last, amount),
                                    onClick = {
                                        val ref = candidate.foodId?.let(ProductRef::food) ?: candidate.offCode?.let(ProductRef::off)
                                        when {
                                            picker == null -> if (date != null) logger.repeat(candidate, meal, date)
                                            // A volume is not a weight: the sheet asks for the serving's weight first.
                                            candidate.volume -> candidate.target()?.let {
                                                sheet = SheetRequest(it, candidate.grams, fromSearch = false, servings = candidate.servings, logged = true)
                                            }
                                            ref != null -> logger.pick(picker, ref, candidate.description, candidate.grams)
                                        }
                                        logged(fromSearch = false)
                                    },
                                )
                              }
                            },
                        )
                    }
                    if (logging) item { QuickAddRow { quickAdd = true } }
                }
            } else {
                val found = search?.let { if (picker != null) it.copy(results = pickableResults(it.results)) else it }
                LazyColumn(Modifier.fillMaxSize(), contentPadding = listPadding) {
                    when (shortcut) {
                        is TypedShortcut.QuickAdd -> item(key = "quick-shortcut") {
                            QuickAddShortcutRow(shortcut.values) { quickAddValues = shortcut.values; quickAdd = true }
                        }
                        is TypedShortcut.WithAmount -> item(key = "amount-shortcut") {
                            val typed = if (shortcut.ounces) format.amountWithUnit(shortcut.grams, DisplayUnit.OZ)
                            else format.amountWithUnit(shortcut.grams, DisplayUnit.G)
                            SearchNote(stringResource(Res.string.add_food_shortcut_amount, typed))
                        }
                        is TypedShortcut.Search -> Unit
                    }
                    if (found != null) {
                        val fromDirect = direct?.takeIf { it.text == found.query && found.serverDown }
                        val notes = SearchNotes.of(found, fromDirect)
                        val groups = ResultGroups.of(found.results)
                        val retry: () -> Unit = { direct = null; again++ }
                        val openDirect: (OffProduct) -> Unit = { product ->
                            // Stored on the phone when it is opened, like a food of our server (cache-on-use).
                            scope.launch {
                                val kept = app.io { directLookup.keep(product) }
                                val target = AmountTarget.Food(ProductRef.off(kept.code), ProductCatalog.of(kept).diaryName())
                                open(SheetRequest(target, typedGrams, fromSearch = true, unit = typedUnit, weighed = typedWeighed))
                            }
                        }
                        // Never a dialog: without the server the phone's own foods are still here.
                        if (notes.offline) item(key = "offline") { SearchNote(stringResource(Res.string.add_food_offline_line)) }
                        if (notes.offline && offerLine) {
                            item(key = "pack-offer") {
                                PackOfferLine(onClick = { keyboard?.hide(); offer = PackOfferReason.ASKED }, modifier = Modifier.padding(horizontal = 4.dp))
                            }
                        }
                        if (notes.updateRequired) item(key = "update") { SearchNote(stringResource(Res.string.update_search_line)) }
                        // Said once, where the first such lookup happened; it stays until the screen is left.
                        if (directNotice) item(key = "direct-notice") { SearchNote(stringResource(Res.string.direct_notice)) }
                        if (notes.nothingFound) {
                            item {
                                Column(Modifier.padding(16.dp)) {
                                    Text(stringResource(Res.string.add_food_no_results, searchText), style = MaterialTheme.typography.titleMedium)
                                    Text(
                                        stringResource(
                                            when {
                                                // The end of the road: neither our server nor Open Food Facts answered.
                                                notes.directFailed && fromDirect?.tooOften == true -> Res.string.direct_too_often
                                                notes.directFailed && picker != null -> Res.string.direct_failed_search_ingredient
                                                // Another food for an entry: nothing is scanned or quick-added there.
                                                notes.directFailed && chooser != null -> Res.string.direct_failed_search_choose
                                                notes.directFailed -> Res.string.direct_failed_search
                                                !logging -> Res.string.recipe_picker_no_results_hint
                                                else -> Res.string.add_food_no_results_hint
                                            },
                                        ),
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                            // A packaged product is quicker by its barcode: scan it, or add it from its label there.
                            if (onScan != null) item { ScanRow { onScan(meal) } }
                            if (logging) item { QuickAddRow { quickAdd = true } }
                            if (notes.directFailed) item(key = "direct-retry") { RetryRow(retry) }
                        } else {
                            resultGroup("own", Res.string.add_food_group_own, groups.own) { open(SheetRequest(it.target(), typedGrams, fromSearch = true, unit = typedUnit, weighed = typedWeighed)) }
                            resultGroup("foods", Res.string.add_food_group_foods, groups.foods) { open(SheetRequest(it.target(), typedGrams, fromSearch = true, unit = typedUnit, weighed = typedWeighed)) }
                            resultGroup("branded", Res.string.add_food_group_branded, groups.branded) { open(SheetRequest(it.target(), typedGrams, fromSearch = true, unit = typedUnit, weighed = typedWeighed)) }
                            directGroup(fromDirect?.products.orEmpty(), openDirect)
                            if (notes.directFailed) {
                                item(key = "direct-failed") {
                                    SearchNote(stringResource(if (fromDirect?.tooOften == true) Res.string.direct_too_often else Res.string.direct_failed_line))
                                }
                                item(key = "direct-retry") { RetryRow(retry) }
                            }
                        }
                        if (notes.searchingServer) item(key = "searching") { SearchNote(stringResource(Res.string.add_food_searching_server)) }
                        if (notes.searchingDirect) item(key = "searching-direct") { SearchNote(stringResource(Res.string.direct_searching)) }
                    }
                }
            }
        }
    }

    sheet?.let { request ->
        val target = request.target
        if (target is AmountTarget.Recipe && picker == null && date != null) {
            // The user's recipe: its own sheet, with a portion as cooked grams, a part of the pot or "as raw".
            RecipeSheet(
                target = target,
                grams = request.grams,
                meal = meal,
                date = date,
                unit = request.unit ?: unit,
                onLog = { portion, m, day ->
                    logger.portion(portion, m, day)
                    sheet = null
                    logged(request.fromSearch)
                },
                onDismiss = { sheet = null },
            )
        } else {
            AmountSheet(
                target = target,
                opening = request.opening(unit),
                initialMeal = meal,
                initialDate = date,
                unit = request.unit ?: unit,
                onLog = { loaded, choice, m, day ->
                    if (picker != null) {
                        val ref = loaded.product?.ref
                        val name = loaded.name
                        val grams = choice.weightGrams
                        if (ref != null && name != null && grams != null) logger.pick(picker, ref, name, grams)
                    } else if (day != null) {
                        logger.log(loaded, choice, m, day)
                    }
                    sheet = null
                    logged(request.fromSearch)
                },
                onDismiss = { sheet = null },
                forIngredient = picker != null,
                initialWeighed = request.weighed,
                onChangeFactor = onOpenYield,
                onEnterFromLabel = { product ->
                    sheet = null
                    labelFor = product
                },
            )
        }
    }
    offer?.let { reason ->
        // A database that arrives changes the data version, so the search above runs again by itself.
        PackOfferSheet(
            reason = reason,
            lookedUp = searchText.ifEmpty { null },
            // A download that cannot start leaves the sheet up; the search goes on to Open Food Facts under it.
            onEnd = { end ->
                if (end == PackOfferEnd.CANNOT_START) {
                    offerStalled = true
                    afterOffer++
                }
            },
            // "Not now", or closed: what follows the offer is decided again, now without the sheet.
            onClose = {
                offer = null
                offerStalled = false
                afterOffer++
            },
        )
    }
    if (quickAdd && date != null) {
        QuickAddSheet(
            initialMeal = meal,
            onLog = { values, m ->
                logger.quickAdd(values, m, date)
                quickAdd = false
                quickAddValues = null
                logged(fromSearch = trimmed.isNotEmpty())
            },
            onDismiss = { quickAdd = false; quickAddValues = null },
            initial = quickAddValues,
        )
    }
}

/**
 * The sheet of the user's recipe: the portion sheet of its latest cooking. A recipe that cannot be logged (weight
 * only, no calories) gets the plain sheet, whose Log button stays off.
 */
@Composable
private fun RecipeSheet(
    target: AmountTarget.Recipe,
    grams: Double?,
    meal: Meal,
    date: LocalDate,
    unit: DisplayUnit,
    onLog: (RecipeService.Portion, Meal, LocalDate) -> Unit,
    onDismiss: () -> Unit,
) {
    val app = LocalAppCore.current
    val loaded by produceState<Loaded<PortionTarget>?>(null, target.recipeId) {
        value = Loaded(app.io { loadPortionTarget(target.recipeId) })
    }
    val finished = loaded ?: return
    val portionTarget = finished.value
    if (portionTarget != null) {
        RecipePortionSheet(
            target = portionTarget,
            initialMeal = meal,
            initialDate = date,
            onLog = onLog,
            onDismiss = onDismiss,
            initialGrams = grams ?: portionTarget.lastGrams,
        )
    } else {
        AmountSheet(target, grams?.let { Opening.Typed(it, unit) } ?: Opening.Usual, meal, date, unit, onLog = { _, _, _, _ -> }, onDismiss = onDismiss)
    }
}

private fun LazyListScope.resultGroup(
    id: String,
    title: org.jetbrains.compose.resources.StringResource,
    results: List<FoodSearchResult>,
    onOpen: (FoodSearchResult) -> Unit,
) {
    if (results.isEmpty()) return
    item(key = "group-$id") {
        Text(
            stringResource(title).uppercase(),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 4.dp).semantics { heading() },
        )
    }
    items(results, key = { "${it.type}-${it.id}" }) { result ->
        val format = LocalFormatters.current
        val state = DiaryTexts.stateChip(result.state)?.let { stringResource(it) }
        val per100 = stringResource(
            Res.string.add_food_per_100,
            format.kcalWithUnit(result.kcalPer100),
            stringResource(if (result.basisUnit == "ml") Res.string.unit_ml else Res.string.unit_g),
        )
        NutriListRow(
            headline = result.brand?.let { "${result.name} · $it" } ?: result.name,
            // "Online": the food came from our server and is stored on the phone when it is opened.
            supporting = resultSupporting(state, if (result.onDevice) null else stringResource(Res.string.add_food_from_server)),
            value = per100,
            onClick = { onOpen(result) },
        )
    }
}

/** The products Open Food Facts gave for the search, asked by the phone itself: a group of their own, named as such. */
private fun LazyListScope.directGroup(products: List<OffProduct>, onOpen: (OffProduct) -> Unit) {
    if (products.isEmpty()) return
    item(key = "group-direct") {
        Text(
            stringResource(Res.string.direct_group).uppercase(),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 4.dp).semantics { heading() },
        )
    }
    items(products, key = { "direct-${it.code}" }) { off ->
        val format = LocalFormatters.current
        val product = ProductCatalog.of(off)
        NutriListRow(
            headline = product.diaryName(),
            supporting = null,
            value = stringResource(
                Res.string.add_food_per_100,
                format.kcalWithUnit(product.per100.kcal ?: 0.0),
                stringResource(if (product.volume) Res.string.unit_ml else Res.string.unit_g),
            ),
            onClick = { onOpen(off) },
        )
    }
}

/** "Try again" under a search that neither our server nor Open Food Facts answered. */
@Composable
private fun RetryRow(onClick: () -> Unit) {
    TextButton(onClick = onClick, modifier = Modifier.padding(horizontal = 4.dp)) {
        Text(stringResource(Res.string.direct_try_again), style = MaterialTheme.typography.labelLarge)
    }
}

/** A quiet line among the results: the server cannot be reached, or its answer is on the way. */
@Composable
private fun SearchNote(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
    )
}

/** "Scan a barcode" under "Nothing found". */
@Composable
private fun ScanRow(onClick: () -> Unit) {
    NutriListRow(
        headline = stringResource(Res.string.diary_scan_barcode),
        leading = { Icon(painterResource(Res.drawable.ic_scan), contentDescription = null) },
        onClick = onClick,
    )
}

/** "+350 p20" typed in the search: the values, one tap from the quick-add sheet filled with them. */
@Composable
private fun QuickAddShortcutRow(values: ParsedInput.QuickAdd, onClick: () -> Unit) {
    val format = LocalFormatters.current
    NutriListRow(
        headline = stringResource(Res.string.add_food_quick_add),
        supporting = nutrientsLine(format, Nutrients(values.kcal, values.protein, values.fat, values.carbs)),
        leading = { Icon(painterResource(Res.drawable.ic_add), contentDescription = null) },
        onClick = onClick,
    )
}

/** The Recipes tab: each recipe with its calories per 100 g cooked and when it was cooked; a tap opens its portion. */
@Composable
private fun RecipesTab(rows: List<RecipeRow>?, contentPadding: PaddingValues, onOpen: (RecipeRow) -> Unit) {
    val list = rows ?: return
    LazyColumn(Modifier.fillMaxSize(), contentPadding = contentPadding) {
        if (list.isEmpty()) {
            item {
                Text(
                    stringResource(Res.string.add_food_recipes_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(16.dp),
                )
            }
        }
        items(list, key = { it.recipeId }) { row ->
            val facts = listOfNotNull(kcalPer100Text(row.kcalPer100), row.cookedOn?.let { cookedOnText(it) })
            NutriListRow(headline = row.name, supporting = facts.joinToString(" · "), onClick = { onOpen(row) })
        }
    }
}

@Composable
private fun QuickAddRow(onClick: () -> Unit) {
    NutriListRow(
        headline = stringResource(Res.string.add_food_quick_add),
        leading = { Icon(painterResource(Res.drawable.ic_add), contentDescription = null) },
        onClick = onClick,
    )
}

/**
 * Logs from Add food and the scanner, each with its Undo snackbar, in the app scope (Done does not cancel the
 * Undo). [onUndone] is told after an Undo, for a "Done (n)" count.
 */
/** The Meals tab (U9): each saved meal with what it adds up to now, logged in one tap on "+". */
@Composable
private fun SavedMealsTab(rows: List<SavedMealRow>?, contentPadding: PaddingValues, onLog: (SavedMealRow) -> Unit) {
    val format = LocalFormatters.current
    LazyColumn(Modifier.fillMaxSize(), contentPadding = contentPadding) {
        if (rows != null && rows.isEmpty()) {
            item {
                Text(
                    stringResource(Res.string.saved_meals_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(16.dp),
                )
            }
        }
        items(rows.orEmpty(), key = { it.meal.id }) { row ->
            NutriListRow(
                headline = row.meal.name,
                supporting = if (row.loggable) {
                    stringResource(Res.string.saved_meal_items, row.meal.items)
                } else {
                    stringResource(Res.string.saved_meal_nothing_left)
                },
                value = if (row.loggable) format.kcalWithUnit(row.kcal) else null,
                trailingAction = if (row.loggable) {
                    {
                        RowActionButton(
                            painterResource(Res.drawable.ic_add),
                            stringResource(Res.string.saved_meal_log, row.meal.name),
                            onClick = { onLog(row) },
                        )
                    }
                } else {
                    null
                },
            )
        }
    }
}

internal class Logger(private val app: AppCore, private val undo: UndoSnackbar, private val onUndone: () -> Unit = {}) {
    fun repeat(candidate: RepeatCandidate, meal: Meal, date: LocalDate) =
        launchLog(candidate.description) { diary.repeat(candidate.entryId, meal, date) }

    fun log(target: LoadedTarget, choice: AmountChoice, meal: Meal, date: LocalDate) {
        val name = target.name ?: return
        launchLog(name) {
            val product = target.product
            val recipe = target.recipe
            val weigh = choice.weigh
            // The switch is remembered for the food (UX 8.2 E), so the next log of it opens on the same state.
            weigh?.let { weighPreferences.remember(it.rawFoodId, it.weighedAs) }
            when {
                weigh?.conversion != null -> diary.logWeighed(weigh.conversion, meal, date)
                product != null -> diary.logProduct(product, choice.grams, choice.servings, meal, date)
                recipe != null -> diary.logRecipe(recipe, choice.grams, meal, date)
                else -> null
            }
        }
    }

    /** A portion of a recipe, from its portion sheet. */
    fun portion(portion: RecipeService.Portion, meal: Meal, date: LocalDate) = app.logPortion(undo, portion, meal, date, onUndone)

    /**
     * An ingredient for the recipe that is being built; Undo takes it out again. An Open Food Facts product is
     * copied into the user's products first (or its copy reused); Undo leaves the copy.
     */
    fun pick(picker: IngredientPicker, ref: ProductRef, name: String, grams: Double) {
        app.scope.launch {
            val foodId = app.io { userProducts.ingredientFood(ref) } ?: return@launch
            val takeBack = picker.add(foodId, grams) ?: return@launch
            app.changed()
            if (undo.show(getString(Res.string.recipe_ingredient_added, name))) {
                takeBack()
                app.changed()
                onUndone()
            }
        }
    }

    fun quickAdd(values: ParsedInput.QuickAdd, meal: Meal, date: LocalDate) {
        app.scope.launch {
            val name = getString(Res.string.add_food_quick_add)
            runLogged(name) { diary.logQuickAdd(values, meal, date) }
        }
    }

    private fun launchLog(name: String, block: NutriCore.() -> DiaryService.Logged?) {
        app.scope.launch { runLogged(name, block) }
    }

    private suspend fun runLogged(name: String, block: NutriCore.() -> DiaryService.Logged?) {
        val logged = app.io(block) ?: return
        app.changed()
        if (undo.show(getString(Res.string.snackbar_logged, name))) {
            app.io { diary.undo(logged.batchId) }
            app.changed()
            onUndone() // "Done (n)" counts what is still in the diary
        }
    }
}
