package com.nutritrack.app.ui.addfood

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import com.nutritrack.app.resources.action_cancel
import com.nutritrack.app.resources.action_ok
import com.nutritrack.app.resources.add_food_not_loaded
import com.nutritrack.app.resources.amount_date
import com.nutritrack.app.resources.amount_log
import com.nutritrack.app.resources.amount_one_package
import com.nutritrack.app.resources.amount_one_serving
import com.nutritrack.app.resources.amount_unit
import com.nutritrack.app.resources.amount_unit_package
import com.nutritrack.app.resources.amount_unit_serving
import com.nutritrack.app.resources.entry_meal
import com.nutritrack.app.resources.source_recipe
import com.nutritrack.app.ui.components.AmountField
import com.nutritrack.app.ui.components.UnitAmountState
import com.nutritrack.app.ui.components.dateTitle
import com.nutritrack.app.ui.diary.DiaryTexts
import com.nutritrack.app.ui.diary.epochDay
import com.nutritrack.app.ui.diary.epochDayToDate
import com.nutritrack.app.ui.diary.nutrientsLine
import com.nutritrack.app.ui.format.Formatters
import com.nutritrack.app.ui.format.LocalFormatters
import com.nutritrack.app.ui.theme.tabular
import com.nutritrack.shared.NutriCore
import com.nutritrack.shared.diary.DiaryService
import com.nutritrack.shared.diary.model.DisplayUnit
import com.nutritrack.shared.diary.model.Meal
import com.nutritrack.shared.diary.model.Units
import com.nutritrack.shared.food.model.Nutrients
import com.nutritrack.shared.food.product.Product
import com.nutritrack.shared.food.product.ProductRef
import com.nutritrack.shared.food.rawcooked.WeighedAs
import com.nutritrack.shared.recipe.RecipeVersion
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.datetime.LocalDate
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
     * Values for [grams] (cooked grams for a recipe), or for [servings] label servings with the label's own
     * per-serving values; unknown values stay null. No amount yet (the field holds
     * "0" while "0.5" is being typed): no values, and nothing is asked of the diary, which refuses such an entry.
     */
    fun preview(grams: Double, meal: Meal, servings: Double? = null): Nutrients? = when {
        grams <= 0.0 -> null
        product != null -> DiaryService.productEntry(product, grams, servings, meal, null).nutrients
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
 * A unit of the amount sheet: grams or ounces, or a label serving or the package, whose typed number counts them
 * ("1.5" servings). [grams] of a serving or package is its size in the product's basis unit.
 */
sealed interface AmountUnit {
    data class Weight(val unit: DisplayUnit) : AmountUnit

    data class Serving(val grams: Double) : AmountUnit

    data class Package(val grams: Double) : AmountUnit

    /** A typed number in this unit as grams. */
    fun toGrams(amount: Double): Double = when (this) {
        is Weight -> Units.toGrams(amount, unit)
        is Serving -> amount * grams
        is Package -> amount * grams
    }

    fun encode(): String = when (this) {
        is Weight -> unit.name
        is Serving -> "s:$grams"
        is Package -> "p:$grams"
    }

    companion object {
        fun decode(text: String): AmountUnit = when {
            text.startsWith("s:") -> Serving(text.substring(2).toDouble())
            text.startsWith("p:") -> Package(text.substring(2).toDouble())
            else -> Weight(DisplayUnit.valueOf(text))
        }

        /**
         * The units offered for [product] (UX foundation 3.3): g and oz always, then the label serving and the
         * package when the label gives them.
         */
        fun of(product: Product?): List<AmountUnit> = buildList {
            add(Weight(DisplayUnit.G))
            add(Weight(DisplayUnit.OZ))
            product?.serving?.size?.takeIf { it > 0 }?.let { add(Serving(it)) }
            product?.packageSize?.takeIf { it > 0 }?.let { add(Package(it)) }
        }

        /**
         * The unit and grams to open with: a last-used amount in the user's unit; else one label serving, as the
         * label counts it; else 100 g.
         */
        fun initial(product: Product?, lastGrams: Double?, unit: DisplayUnit): Pair<AmountUnit, Double> {
            val serving = product?.serving?.size?.takeIf { it > 0 }
            return when {
                lastGrams != null -> Weight(unit) to lastGrams
                serving != null -> Serving(serving) to serving
                else -> Weight(unit) to DEFAULT_GRAMS
            }
        }
    }
}

/** A bare weight or volume ("30 g", "100 мл"): it would only repeat the grams shown next to it. */
private val bareAmount = Regex("""^\s*[\d.,]+\s*(g|gr|grams?|ml|г|гр|грамм\p{L}*|мл)\.?\s*$""", RegexOption.IGNORE_CASE)

/** The label's serving description when it says more than the weight ("1/4 cup (40g)"); null for "30 g" or none. */
internal fun servingDescription(description: String?): String? =
    description?.trim()?.takeIf { it.isNotEmpty() && !bareAmount.matches(it) }

/**
 * What is logged: [grams] always; [servings] when the amount was typed in label servings (their own values);
 * [weigh] when the food was weighed dry/raw or cooked (UX 3.3).
 */
internal data class AmountChoice(val grams: Double, val servings: Double?, val weigh: WeighChoice? = null)

/** The choice the field stands for: null while it is empty, not a number or zero. */
internal fun UnitAmountState<AmountUnit>.choice(): AmountChoice? {
    val grams = grams?.takeIf { it > 0 } ?: return null
    val servings = (unit as? AmountUnit.Serving)?.let { grams / it.grams }
    return AmountChoice(grams, servings)
}

/** The text of the amount field for [grams] in [unit]: g and oz as everywhere, counts with up to 2 decimals. */
internal fun Formatters.amountText(grams: Double?, unit: AmountUnit): String = when (unit) {
    is AmountUnit.Weight -> amountForInput(grams, unit.unit)
    is AmountUnit.Serving -> if (grams == null) "" else numbers.decimal(grams / unit.grams, COUNT_FRACTION_DIGITS, grouping = false)
    is AmountUnit.Package -> if (grams == null) "" else numbers.decimal(grams / unit.grams, COUNT_FRACTION_DIGITS, grouping = false)
}

internal fun amountFieldState(grams: Double?, unit: AmountUnit, format: Formatters): UnitAmountState<AmountUnit> =
    UnitAmountState(grams, unit, format::amountText) { amount, u -> u.toGrams(amount) }

/**
 * The amount sheet (UX foundation 3.3): the amount field is focused with the amount selected; g, oz, and the label
 * serving and package when the label gives them; live values; the meal and the date; Log. Storage is in grams
 * whatever the unit; servings are logged with the label's own per-serving values. Changing the unit keeps the
 * amount exactly (300 g → oz → g is 300 g, not 299.9 g).
 *
 * @param initialGrams the last-used amount; null: one label serving, else 100 g
 * @param initialDate the diary day; null for a recipe ingredient (no date and no meal)
 * @param onLog logs the amount for the meal and day; the caller shows the Undo snackbar
 * @param forIngredient the amount of a recipe ingredient: there is no meal to choose and the button says "Add"
 * @param initialWeighed the "I weighed it" position to open on (a repeat, a state typed in the search); null: the
 * one last used for this food
 * @param onChangeFactor opens My yields for the food (its uncooked food's id); null: Change types a factor here
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun AmountSheet(
    target: AmountTarget,
    initialGrams: Double?,
    initialMeal: Meal,
    initialDate: LocalDate?,
    unit: DisplayUnit,
    onLog: (LoadedTarget, AmountChoice, Meal, LocalDate?) -> Unit,
    onDismiss: () -> Unit,
    forIngredient: Boolean = false,
    initialWeighed: WeighedAs? = null,
    onChangeFactor: ((Long) -> Unit)? = null,
) {
    val app = LocalAppCore.current
    val format = LocalFormatters.current
    val loaded by produceState<LoadedTarget?>(null, target) { value = app.loadForSheet(target) }
    val today by produceState<LocalDate?>(null) { value = app.io { diary.today() } }
    var meal by rememberSaveable { mutableStateOf(initialMeal) }
    var epochDay by rememberSaveable { mutableIntStateOf(initialDate?.epochDay() ?: 0) }
    var pickingDate by rememberSaveable { mutableStateOf(false) }
    val (startUnit, startGrams) = AmountUnit.initial(null, initialGrams, unit)
    val amount = rememberSaveable(saver = UnitAmountState.saver(format::amountText, { a, u -> u.toGrams(a) }, AmountUnit::encode, AmountUnit::decode)) {
        amountFieldState(startGrams, startUnit, format)
    }
    var openedWithProduct by rememberSaveable { mutableStateOf(false) }
    val focus = remember { FocusRequester() }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    // "I weighed it" (UX 3.3): loaded again when the user saves a factor here.
    var weighVersion by remember { mutableIntStateOf(0) }
    val weigh by produceState<WeighInfo?>(null, loaded, weighVersion) {
        val foodId = (loaded?.product?.ref as? ProductRef.Food)?.foodId
        value = if (foodId == null || forIngredient) null else app.io { weighInfo(foodId, initialWeighed) }
    }
    var weighedAsName by rememberSaveable { mutableStateOf<String?>(null) }
    LaunchedEffect(weigh) {
        val info = weigh ?: return@LaunchedEffect
        if (weighedAsName == null) weighedAsName = info.opening.name
    }
    var weighDialog by rememberSaveable { mutableStateOf(WeighDialog.NONE) }

    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    // Once the product is here: with no last-used amount, a product with a label serving opens on 1 serving.
    LaunchedEffect(loaded) {
        val product = loaded?.product ?: return@LaunchedEffect
        if (openedWithProduct) return@LaunchedEffect
        openedWithProduct = true
        val (u, grams) = AmountUnit.initial(product, initialGrams, unit)
        if (u != amount.unit && amount.grams == startGrams) amount.reset(grams, u)
    }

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
                state = amount.amount,
                unitSymbol = unitLabel(amount.unit, format),
                modifier = Modifier.fillMaxWidth().focusRequester(focus),
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), itemVerticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(Res.string.amount_unit), style = MaterialTheme.typography.labelLarge)
                AmountUnit.of(item?.product).forEach { u ->
                    FilterChip(
                        selected = u == amount.unit,
                        // Keeps the amount: 100 g becomes 3.53 oz, not 100 oz, and back again exactly 100 g.
                        onClick = { amount.changeUnit(u) },
                        label = { Text(unitLabel(u, format)) },
                    )
                }
            }
            val product = item?.product
            val info = weigh?.takeIf { amount.unit is AmountUnit.Weight }
            val weighedAs = weighedAsName?.let(WeighedAs::valueOf) ?: info?.opening
            if (info != null && weighedAs != null && item != null) {
                WeighSection(
                    info = info,
                    name = item.name ?: target.name,
                    weighedAs = weighedAs,
                    grams = amount.grams,
                    unit = (amount.unit as? AmountUnit.Weight)?.unit ?: unit,
                    onSwitch = { weighedAsName = it.name },
                    onEnterBoth = { weighDialog = WeighDialog.BOTH },
                    onTypeFactor = { weighDialog = WeighDialog.FACTOR },
                    onChange = onChangeFactor?.let { open -> { open(info.rawFoodId) } },
                )
            }
            val sizeLine = when (val u = amount.unit) {
                is AmountUnit.Serving -> product?.serving?.let { s ->
                    val size = format.withUnit(format.numbers.decimal(u.grams, 1), basisSymbol(product, format))
                    stringResource(Res.string.amount_one_serving, servingDescription(s.description)?.let { "$it · $size" } ?: size)
                }
                is AmountUnit.Package -> product?.let {
                    stringResource(Res.string.amount_one_package, format.withUnit(format.numbers.decimal(u.grams, 1), basisSymbol(it, format)))
                }
                is AmountUnit.Weight -> null
            }
            if (sizeLine != null) {
                Text(sizeLine, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }

            val plain = amount.choice()
            val weighChoice = if (info != null && weighedAs != null) WeighChoice(info.rawFoodId, weighedAs, info.convert(plain?.grams, weighedAs)) else null
            // Weighed: the conversion's values (raw food × raw grams); without a factor only the food as opened, in its
            // own state; otherwise nothing can be logged yet.
            val choice = when {
                plain == null -> null
                weighChoice == null -> plain
                weighChoice.conversion != null || info?.plainAllowed(weighChoice.weighedAs) == true -> plain.copy(weigh = weighChoice)
                else -> null
            }
            val preview = when {
                item == null || choice == null -> null
                choice.weigh?.conversion != null -> choice.weigh.conversion.total
                else -> item.preview(choice.grams, meal, choice.servings)
            }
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
            val date = if (initialDate != null) epochDayToDate(epochDay.toLong()) else null
            val currentToday = today
            if (date != null && currentToday != null && !forIngredient) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), itemVerticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(Res.string.amount_date), style = MaterialTheme.typography.labelLarge)
                    TextButton(onClick = { pickingDate = true }) { Text(dateTitle(date, currentToday)) }
                }
            }
            Button(
                onClick = { if (item != null && choice != null) onLog(item, choice, meal, date) },
                enabled = item?.loggable == true && choice != null,
                modifier = Modifier.fillMaxWidth(),
            ) { Text(stringResource(if (forIngredient) Res.string.action_add else Res.string.amount_log)) }
        }
    }

    if (pickingDate) {
        val pickerState = rememberDatePickerState(initialSelectedDateMillis = epochDay * MILLIS_PER_DAY)
        DatePickerDialog(
            onDismissRequest = { pickingDate = false },
            confirmButton = {
                TextButton(onClick = {
                    pickerState.selectedDateMillis?.let { epochDay = (it / MILLIS_PER_DAY).toInt() }
                    pickingDate = false
                }) { Text(stringResource(Res.string.action_ok)) }
            },
            dismissButton = { TextButton(onClick = { pickingDate = false }) { Text(stringResource(Res.string.action_cancel)) } },
        ) { DatePicker(pickerState) }
    }

    weigh?.let { info ->
        WeighDialogs(
            info = info,
            name = loaded?.name ?: target.name,
            unit = (amount.unit as? AmountUnit.Weight)?.unit ?: unit,
            dialog = weighDialog,
            onClose = { weighDialog = WeighDialog.NONE },
            onSaved = { weighVersion++ },
        )
    }
}


/** The chip and suffix of a unit: "g", "oz", "serving", "package". */
@Composable
private fun unitLabel(unit: AmountUnit, format: Formatters): String = when (unit) {
    is AmountUnit.Weight -> format.units.of(unit.unit)
    is AmountUnit.Serving -> stringResource(Res.string.amount_unit_serving)
    is AmountUnit.Package -> stringResource(Res.string.amount_unit_package)
}

private fun basisSymbol(product: Product, format: Formatters): String = if (product.basisUnit == "ml") "ml" else format.units.gram

private const val DEFAULT_GRAMS = 100.0
private const val COUNT_FRACTION_DIGITS = 2
private const val MILLIS_PER_DAY = 86_400_000L
