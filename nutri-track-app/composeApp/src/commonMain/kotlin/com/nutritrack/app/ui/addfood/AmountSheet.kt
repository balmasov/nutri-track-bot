package com.nutritrack.app.ui.addfood

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Button
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.runtime.rememberCoroutineScope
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
import com.nutritrack.app.resources.amount_implausible_note
import com.nutritrack.app.resources.amount_implausible_note_label
import com.nutritrack.app.resources.amount_log
import com.nutritrack.app.resources.amount_needs_weight
import com.nutritrack.app.resources.amount_off_copy_note
import com.nutritrack.app.resources.amount_one_package
import com.nutritrack.app.resources.amount_one_portion
import com.nutritrack.app.resources.amount_one_serving
import com.nutritrack.app.resources.amount_portion_suffix
import com.nutritrack.app.resources.amount_type_serving_weight
import com.nutritrack.app.resources.amount_unit
import com.nutritrack.app.resources.amount_unit_package
import com.nutritrack.app.resources.amount_unit_serving
import com.nutritrack.app.resources.entry_meal
import com.nutritrack.app.resources.implausible_values_ml
import com.nutritrack.app.resources.logged_servings
import com.nutritrack.app.resources.logged_servings_fraction
import com.nutritrack.app.resources.scanner_enter_from_label
import com.nutritrack.app.resources.scanner_implausible
import com.nutritrack.app.resources.scanner_implausible_values
import com.nutritrack.app.resources.source_off_copy
import com.nutritrack.app.resources.source_off_direct
import com.nutritrack.app.resources.source_recipe
import com.nutritrack.app.resources.unit_ml
import com.nutritrack.app.ui.components.AmountField
import com.nutritrack.app.ui.components.NutriSheet
import com.nutritrack.app.ui.components.UnitAmountState
import com.nutritrack.app.ui.components.dateTitle
import com.nutritrack.app.ui.diary.DiaryTexts
import com.nutritrack.app.ui.diary.epochDay
import com.nutritrack.app.ui.diary.epochDayToDate
import com.nutritrack.app.ui.diary.nutrientsLine
import com.nutritrack.app.ui.format.Formatters
import com.nutritrack.app.ui.format.LocalFormatters
import com.nutritrack.app.ui.format.portionName
import com.nutritrack.app.ui.text.pluralStringResource
import com.nutritrack.app.ui.text.stringResource
import com.nutritrack.app.ui.theme.tabular
import com.nutritrack.shared.NutriCore
import com.nutritrack.shared.diary.DiaryService
import com.nutritrack.shared.diary.model.DisplayUnit
import com.nutritrack.shared.diary.model.LastAmount
import com.nutritrack.shared.diary.model.Meal
import com.nutritrack.shared.diary.model.Units
import com.nutritrack.shared.food.model.Nutrients
import com.nutritrack.shared.food.product.ImplausibleValues
import com.nutritrack.shared.food.product.Product
import com.nutritrack.shared.food.product.ProductRef
import com.nutritrack.shared.food.rawcooked.WeighedAs
import com.nutritrack.shared.recipe.RecipeVersion
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.datetime.LocalDate

/** What the amount sheet logs: a food or product, or a portion of a recipe's latest cooking. */
sealed interface AmountTarget {
    val name: String

    data class Food(val ref: ProductRef, override val name: String) : AmountTarget

    data class Recipe(val recipeId: Long, override val name: String) : AmountTarget
}

/**
 * The loaded target: exactly one of [product] and [recipe] is set. [last]: the amount of [product] logged last
 * (the sheet opens on it when the product has no label serving).
 */
internal data class LoadedTarget(val product: Product?, val recipe: RecipeVersion?, val last: LastAmount? = null) {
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
    is AmountTarget.Food -> LoadedTarget(catalog.find(target.ref), null, diary.lastAmount(target.ref))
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
 * A unit of the amount sheet: grams or ounces, millilitres, or a label serving or the package, whose typed number
 * counts them ("1.5" servings). The field's amount is always in the product's basis unit (g, or ml for a product
 * measured by volume): [Serving.grams] and [Package.grams] are sizes in that unit, and a [Weight] of an ml product
 * converts with the weight of its label serving ([Weight.gramsPerBasis], known from the label or typed by the user;
 * never a guessed density).
 */
sealed interface AmountUnit {
    data class Weight(val unit: DisplayUnit, val gramsPerBasis: Double = 1.0) : AmountUnit

    /** Millilitres, for a product measured by volume. */
    data object Volume : AmountUnit

    data class Serving(val grams: Double) : AmountUnit

    data class Package(val grams: Double) : AmountUnit

    /** A household portion from the food data ("1 cup", [grams] each); the typed number counts them. Stored as grams. */
    data class Portion(val grams: Double, val description: String) : AmountUnit

    /** A typed number in this unit as an amount in the basis unit. */
    fun toGrams(amount: Double): Double = when (this) {
        is Weight -> Units.toGrams(amount, unit) / gramsPerBasis
        Volume -> amount
        is Serving -> amount * grams
        is Package -> amount * grams
        is Portion -> amount * grams
    }

    fun encode(): String = when (this) {
        is Weight -> if (gramsPerBasis == 1.0) unit.name else "${unit.name}@$gramsPerBasis"
        Volume -> "ml"
        is Serving -> "s:$grams"
        is Package -> "p:$grams"
        is Portion -> "h:$grams:$description"
    }

    companion object {
        fun decode(text: String): AmountUnit = when {
            text == "ml" -> Volume
            text.startsWith("s:") -> Serving(text.substring(2).toDouble())
            text.startsWith("p:") -> Package(text.substring(2).toDouble())
            text.startsWith("h:") -> text.substring(2).let { Portion(it.substringBefore(":").toDouble(), it.substringAfter(":")) }
            "@" in text -> Weight(DisplayUnit.valueOf(text.substringBefore("@")), text.substringAfter("@").toDouble())
            else -> Weight(DisplayUnit.valueOf(text))
        }

        /**
         * The units offered for [product] (UX foundation 3.3): g and oz; for a product measured by volume ml instead,
         * and g and oz only when the weight of its serving is known; then the label serving and the package when the
         * label gives them; then the household portions of the food data ("1 cup", [Product.portions]).
         */
        fun of(product: Product?): List<AmountUnit> = buildList {
            if (product?.volume == true) {
                add(Volume)
                product.gramsPerBasisUnit?.let {
                    add(Weight(DisplayUnit.G, it))
                    add(Weight(DisplayUnit.OZ, it))
                }
            } else {
                add(Weight(DisplayUnit.G))
                add(Weight(DisplayUnit.OZ))
            }
            product?.serving?.size?.takeIf { it > 0 }?.let { add(Serving(it)) }
            product?.packageSize?.takeIf { it > 0 }?.let { add(Package(it)) }
            product?.portions?.forEach { add(Portion(it.grams, it.description)) }
        }

        /**
         * The unit and amount to open with, the same from every way in (issue #32):
         * - [Opening.Logged] (a Recent entry, a repeat): what was logged, servings as servings;
         * - [Opening.Typed] (an amount typed in the search): that weight, when the product can be weighed;
         * - otherwise a product with a label serving opens on 1 serving; one without, on the amount logged last
         *   ([last]); else on 100 g (shown in oz in oz mode) or 100 ml.
         */
        fun initial(product: Product?, opening: Opening, last: LastAmount?, unit: DisplayUnit): Pair<AmountUnit, Double> {
            val offered = of(product)
            val plain = if (product?.volume == true) Volume else Weight(unit)
            val serving = product?.serving?.size?.takeIf { it > 0 }
            fun logged(grams: Double, servings: Double?): Pair<AmountUnit, Double> =
                if (servings != null && serving != null) Serving(serving) to servings * serving else plain to grams
            fun usual(): Pair<AmountUnit, Double> = when {
                serving != null -> Serving(serving) to serving
                last != null -> logged(last.grams, last.servings)
                else -> plain to DEFAULT_GRAMS
            }
            return when (opening) {
                is Opening.Logged -> logged(opening.grams, opening.servings)
                is Opening.Typed -> offered.filterIsInstance<Weight>().firstOrNull { it.unit == opening.unit }
                    ?.let { it to opening.grams / it.gramsPerBasis } ?: usual()
                Opening.Usual -> usual()
            }
        }
    }
}

/** How the amount sheet was opened, for its first amount ([AmountUnit.initial]). */
sealed interface Opening {
    /** A weight typed in the search ("oatmeal 60g", "chicken 5 oz"): [grams] shown in [unit]. */
    data class Typed(val grams: Double, val unit: DisplayUnit) : Opening

    /** What was logged before (a Recent entry, a repeat): [grams] in the basis unit, [servings] if counted so. */
    data class Logged(val grams: Double, val servings: Double?) : Opening

    /** Anything else: a search result, a scanned product. */
    data object Usual : Opening
}

/** A bare weight or volume ("30 g", "100 мл"): it would only repeat the grams shown next to it. */
private val bareAmount = Regex("""^\s*[\d.,]+\s*(g|gr|grams?|ml|г|гр|грамм\p{L}*|мл)\.?\s*$""", RegexOption.IGNORE_CASE)

/** The label's serving description when it says more than the weight ("1/4 cup (40g)"); null for "30 g" or none. */
internal fun servingDescription(description: String?): String? =
    description?.trim()?.takeIf { it.isNotEmpty() && !bareAmount.matches(it) }

/**
 * What is logged: [grams] always, in the product's basis unit (ml for a product measured by volume); [servings]
 * when the amount was typed in label servings (their own values); [weigh] when the food was weighed dry/raw or cooked
 * (UX 3.3). [weightGrams]: the amount as a weight, null when unknown (an ml product without a serving weight): a
 * recipe ingredient needs it.
 */
internal data class AmountChoice(
    val grams: Double,
    val servings: Double?,
    val weigh: WeighChoice? = null,
    val weightGrams: Double? = grams,
)

/** The choice the field stands for: null while it is empty, not a number or zero. */
internal fun UnitAmountState<AmountUnit>.choice(product: Product? = null): AmountChoice? {
    val grams = grams?.takeIf { it > 0 } ?: return null
    val servings = (unit as? AmountUnit.Serving)?.let { grams / it.grams }
    val perBasis = if (product == null) 1.0 else product.gramsPerBasisUnit
    return AmountChoice(grams, servings, weightGrams = perBasis?.let { grams * it })
}

/** The text of the amount field for [grams] in [unit]: g and oz as everywhere, counts with up to 2 decimals. */
internal fun Formatters.amountText(grams: Double?, unit: AmountUnit): String = when (unit) {
    is AmountUnit.Weight -> amountForInput(grams?.times(unit.gramsPerBasis), unit.unit)
    AmountUnit.Volume -> amountForInput(grams, DisplayUnit.G)
    is AmountUnit.Serving -> if (grams == null) "" else numbers.decimal(grams / unit.grams, COUNT_FRACTION_DIGITS, grouping = false)
    is AmountUnit.Package -> if (grams == null) "" else numbers.decimal(grams / unit.grams, COUNT_FRACTION_DIGITS, grouping = false)
    is AmountUnit.Portion -> if (grams == null) "" else numbers.decimal(grams / unit.grams, COUNT_FRACTION_DIGITS, grouping = false)
}

internal fun amountFieldState(grams: Double?, unit: AmountUnit, format: Formatters): UnitAmountState<AmountUnit> =
    UnitAmountState(grams, unit, format::amountText) { amount, u -> u.toGrams(amount) }

/**
 * The amount sheet (UX foundation 3.3): the amount field is focused with the amount selected; g, oz, and the label
 * serving and package when the label gives them; live values; the meal and the date; Log. Storage is in grams
 * whatever the unit; servings are logged with the label's own per-serving values. Changing the unit keeps the
 * amount exactly (300 g → oz → g is 300 g, not 299.9 g).
 *
 * @param opening what the sheet was opened from, for its first amount ([AmountUnit.initial])
 * @param initialDate the diary day; null for a recipe ingredient (no date and no meal)
 * @param onLog logs the amount for the meal and day; the caller shows the Undo snackbar
 * @param forIngredient the amount of a recipe ingredient: there is no meal to choose and the button says "Add"
 * @param initialWeighed the "I weighed it" position to open on (a repeat, a state typed in the search); null: the
 * one last used for this food, or for what was logged ([Opening.Logged]) the state of the food as logged
 * @param onChangeFactor opens My yields for the food (its uncooked food's id); null: Change types a factor here
 * @param onEnterFromLabel for an Open Food Facts product whose values look wrong ([ImplausibleValues]): the label
 * form for its barcode, filled with it; null: the warning without the action (Log is "use anyway")
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun AmountSheet(
    target: AmountTarget,
    opening: Opening,
    initialMeal: Meal,
    initialDate: LocalDate?,
    unit: DisplayUnit,
    onLog: (LoadedTarget, AmountChoice, Meal, LocalDate?) -> Unit,
    onDismiss: () -> Unit,
    forIngredient: Boolean = false,
    initialWeighed: WeighedAs? = null,
    onChangeFactor: ((Long) -> Unit)? = null,
    onEnterFromLabel: ((Product) -> Unit)? = null,
    notice: String? = null,
) {
    val app = LocalAppCore.current
    val format = LocalFormatters.current
    // Loaded again when the user types the weight of a serving here (an ml product as a recipe ingredient); an Open
    // Food Facts product is copied into the user's products first, and the sheet goes on with the copy.
    var loadVersion by remember { mutableIntStateOf(0) }
    var copy by remember { mutableStateOf<ProductRef?>(null) }
    val shown = copy?.let { ref -> (target as? AmountTarget.Food)?.copy(ref = ref) } ?: target
    val loaded by produceState<LoadedTarget?>(null, shown, loadVersion) { value = app.loadForSheet(shown) }
    val today by produceState<LocalDate?>(null) { value = app.io { diary.today() } }
    var meal by rememberSaveable { mutableStateOf(initialMeal) }
    var epochDay by rememberSaveable { mutableIntStateOf(initialDate?.epochDay() ?: 0) }
    var pickingDate by rememberSaveable { mutableStateOf(false) }
    val (startUnit, startGrams) = AmountUnit.initial(null, opening, null, unit)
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
        value = if (foodId == null || forIngredient) null else app.io { weighInfo(foodId, initialWeighed, fromLogged = opening is Opening.Logged) }
    }
    var weighedAsName by rememberSaveable { mutableStateOf<String?>(null) }
    LaunchedEffect(weigh) {
        val info = weigh ?: return@LaunchedEffect
        if (weighedAsName == null) weighedAsName = info.opening.name
    }
    var weighDialog by rememberSaveable { mutableStateOf(WeighDialog.NONE) }

    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    // Once the product is here, the opening rule with what it knows: its serving, its unit, the amount logged last.
    // Not when the user has typed already.
    LaunchedEffect(loaded) {
        val product = loaded?.product ?: return@LaunchedEffect
        if (openedWithProduct) {
            // The serving weight was just typed: offer grams right away.
            if (forIngredient && amount.unit == AmountUnit.Volume) {
                AmountUnit.of(product).firstOrNull { it is AmountUnit.Weight }?.let { amount.changeUnit(it) }
            }
            return@LaunchedEffect
        }
        openedWithProduct = true
        val (u, grams) = AmountUnit.initial(product, opening, loaded?.last, unit)
        if ((u != amount.unit || grams != amount.grams) && amount.unit == startUnit && amount.grams == startGrams) {
            amount.reset(grams, u)
        }
    }
    var typingWeight by rememberSaveable { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    NutriSheet(onDismiss = onDismiss, sheetState = sheetState) {
        val item = loaded
        Text(item?.name ?: target.name, style = MaterialTheme.typography.titleLarge)
        val source = when {
            item?.product?.copiedFromOff == true -> stringResource(Res.string.source_off_copy)
            item?.product?.direct == true -> stringResource(Res.string.source_off_direct)
            item?.product != null -> stringResource(DiaryTexts.source(item.product.source))
            item?.recipe != null -> stringResource(Res.string.source_recipe)
            else -> null
        }
        if (source != null) {
            Text(source, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        // Something the user has to be told about how this product got here; the sheet covers the screen that says it.
        if (notice != null) Text(notice, style = MaterialTheme.typography.bodyMedium)
        if (forIngredient && item?.product?.openFoodFacts == true) {
            Text(stringResource(Res.string.amount_off_copy_note), style = MaterialTheme.typography.bodyMedium)
        }
        item?.product?.takeIf(ImplausibleValues::of)?.let { wrong ->
            ImplausibleWarning(wrong, onEnterFromLabel?.takeIf { wrong.offCode != null }?.let { enter -> { enter(wrong) } })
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
            unitSymbol = unitSuffix(amount.unit, format),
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
        // A recipe adds up grams: a product measured by volume needs the weight of its serving first.
        val needsWeight = forIngredient && product != null && product.volume && product.gramsPerBasisUnit == null
        if (needsWeight) {
            Text(stringResource(Res.string.amount_needs_weight), style = MaterialTheme.typography.bodyMedium)
            if (product?.serving?.unit == "ml") {
                OutlinedButton(onClick = { typingWeight = true }) { Text(stringResource(Res.string.amount_type_serving_weight)) }
            }
        }
        val sizeLine = when (val u = amount.unit) {
            is AmountUnit.Serving -> product?.serving?.let { s ->
                val size = format.withUnit(format.numbers.decimal(u.grams, 1), basisSymbol(product, format))
                stringResource(Res.string.amount_one_serving, servingDescription(s.description)?.let { "$it · $size" } ?: size)
            }
            is AmountUnit.Package -> product?.let {
                stringResource(Res.string.amount_one_package, format.withUnit(format.numbers.decimal(u.grams, 1), basisSymbol(it, format)))
            }
            is AmountUnit.Portion -> product?.let {
                stringResource(Res.string.amount_one_portion, format.conventions.portionName(u.description), format.withUnit(format.numbers.decimal(u.grams, 1), basisSymbol(it, format)))
            }
            is AmountUnit.Weight, AmountUnit.Volume -> null
        }
        if (sizeLine != null) {
            Text(sizeLine, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }

        val plain = amount.choice(product)?.takeUnless { forIngredient && it.weightGrams == null }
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

    val weighable = loaded?.product
    if (typingWeight && weighable != null) {
        ServingWeightDialog(
            product = weighable,
            onSave = { grams ->
                scope.launch {
                    val foodId = app.io { userProducts.ingredientFood(weighable.ref)?.also { servingWeights.save(it, grams) } }
                    if (foodId != null && weighable.foodId == null) copy = ProductRef.food(foodId)
                    loadVersion++
                }
                typingWeight = false
            },
            onDismiss = { typingWeight = false },
        )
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


/**
 * "These values look wrong" (UX 3.4, 8.3) on the sheet itself, wherever the product was found: the values per 100 g
 * (or ml) as they are, a line to check them on the package, and Enter from label when it can be offered. Log stays
 * on: logging is the "use anyway" of the scanner.
 */
@Composable
private fun ImplausibleWarning(product: Product, onEnterFromLabel: (() -> Unit)?) {
    val format = LocalFormatters.current
    Text(
        stringResource(Res.string.scanner_implausible),
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.error,
    )
    Text(
        stringResource(
            if (product.volume) Res.string.implausible_values_ml else Res.string.scanner_implausible_values,
            nutrientsLine(format, product.per100),
        ),
        style = MaterialTheme.typography.bodyMedium.tabular,
    )
    Text(
        stringResource(if (onEnterFromLabel != null) Res.string.amount_implausible_note_label else Res.string.amount_implausible_note),
        style = MaterialTheme.typography.bodyMedium,
    )
    if (onEnterFromLabel != null) {
        OutlinedButton(onClick = onEnterFromLabel) { Text(stringResource(Res.string.scanner_enter_from_label)) }
    }
}

/**
 * The chip of a unit: "g", "oz", "serving", "package", a portion as the food data names it ("1 cup"), its measure word
 * in the UI language ("1 чашка", [portionName]).
 */
@Composable
internal fun unitLabel(unit: AmountUnit, format: Formatters): String = when (unit) {
    is AmountUnit.Portion -> format.conventions.portionName(unit.description)
    is AmountUnit.Weight -> format.units.of(unit.unit)
    AmountUnit.Volume -> stringResource(Res.string.unit_ml)
    is AmountUnit.Serving -> stringResource(Res.string.amount_unit_serving)
    is AmountUnit.Package -> stringResource(Res.string.amount_unit_package)
}

/** The suffix of the amount field: as the chip, but a portion counts: "2 × 1 cup". */
@Composable
internal fun unitSuffix(unit: AmountUnit, format: Formatters): String =
    if (unit is AmountUnit.Portion) stringResource(Res.string.amount_portion_suffix, unitLabel(unit, format)) else unitLabel(unit, format)

@Composable
private fun basisSymbol(product: Product, format: Formatters): String =
    if (product.volume) stringResource(Res.string.unit_ml) else format.units.gram

private const val DEFAULT_GRAMS = 100.0
private const val COUNT_FRACTION_DIGITS = 2
private const val MILLIS_PER_DAY = 86_400_000L

/**
 * A logged amount as the diary, Recent and the entry sheet show it, in the unit it was logged in (issue #32):
 * "150 g" (or oz), "60 ml" for a product measured by volume (never shown as grams), "1 serving (60 ml)" for label
 * servings.
 */
@Composable
internal fun loggedAmount(grams: Double, servings: Double?, amountUnit: String, unit: DisplayUnit): String {
    val format = LocalFormatters.current
    val amount = if (amountUnit == Units.ML) {
        format.withUnit(format.numbers.decimal(grams, 1), stringResource(Res.string.unit_ml))
    } else {
        format.amountWithUnit(grams, unit)
    }
    if (servings == null) return amount
    val count = format.numbers.decimal(servings, COUNT_FRACTION_DIGITS, grouping = false)
    // Whole numbers use the plural, decimals the _fraction string (as the spoken units).
    return if (servings % 1.0 == 0.0) pluralStringResource(Res.plurals.logged_servings, servings.toInt(), count, amount)
    else stringResource(Res.string.logged_servings_fraction, count, amount)
}
