package com.nutritrack.app.ui.diary

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.nutritrack.app.core.AppCore
import com.nutritrack.app.core.LocalAppCore
import com.nutritrack.app.resources.Res
import com.nutritrack.app.resources.action_delete
import com.nutritrack.app.resources.action_repeat
import com.nutritrack.app.resources.action_add
import com.nutritrack.app.resources.action_save
import com.nutritrack.app.resources.add_food_not_loaded
import com.nutritrack.app.resources.amount_unit
import com.nutritrack.app.resources.entry_change_food
import com.nutritrack.app.resources.entry_meal
import com.nutritrack.app.resources.entry_undo_hint
import com.nutritrack.app.resources.entry_undo_log
import com.nutritrack.app.resources.entry_values_edit
import com.nutritrack.app.resources.entry_values_hint
import com.nutritrack.app.resources.entry_values_no_food
import com.nutritrack.app.resources.entry_values_reset
import com.nutritrack.app.resources.entry_values_title
import com.nutritrack.app.resources.entry_values_typed
import com.nutritrack.app.resources.ic_swap
import com.nutritrack.app.resources.macro_carbs
import com.nutritrack.app.resources.macro_fat
import com.nutritrack.app.resources.macro_protein
import com.nutritrack.app.resources.nutrient_calories
import com.nutritrack.app.resources.snackbar_added
import com.nutritrack.app.resources.snackbar_updated
import com.nutritrack.app.ui.addfood.AmountTarget
import com.nutritrack.app.ui.addfood.AmountUnit
import com.nutritrack.app.ui.addfood.LoadedTarget
import com.nutritrack.app.ui.addfood.Opening
import com.nutritrack.app.ui.addfood.WeighDialog
import com.nutritrack.app.ui.addfood.WeighDialogs
import com.nutritrack.app.ui.addfood.WeighInfo
import com.nutritrack.app.ui.addfood.WeighSection
import com.nutritrack.app.ui.addfood.choice
import com.nutritrack.app.ui.addfood.loadForSheet
import com.nutritrack.app.ui.addfood.unitLabel
import com.nutritrack.app.ui.addfood.unitSuffix
import com.nutritrack.app.ui.addfood.weighInfo
import com.nutritrack.app.ui.components.AmountField
import com.nutritrack.app.ui.components.AmountFieldState
import com.nutritrack.app.ui.components.NutriSheet
import com.nutritrack.app.ui.components.UnitAmountState
import com.nutritrack.app.ui.format.LocalFormatters
import com.nutritrack.app.ui.text.stringResource
import com.nutritrack.app.ui.theme.tabular
import com.nutritrack.shared.NutriCore
import com.nutritrack.shared.diary.DiaryService
import com.nutritrack.shared.diary.DiaryService.EntryEdit
import com.nutritrack.shared.diary.model.DiaryEntry
import com.nutritrack.shared.diary.model.DisplayUnit
import com.nutritrack.shared.diary.model.Meal
import com.nutritrack.shared.diary.model.NewEntry
import com.nutritrack.shared.food.model.Nutrients
import com.nutritrack.shared.food.product.ProductRef
import com.nutritrack.shared.food.rawcooked.WeighedAs
import kotlin.time.Duration.Companion.minutes
import org.jetbrains.compose.resources.painterResource

/**
 * What the edit sheet has changed about [entry] so far (S5-03). The day screen keeps it, so it is all still there
 * when the user comes back from choosing another food.
 *
 * @param amountText how the amount field writes an amount in a unit (`Formatters.amountText`)
 * @param valueText how a field writes calories or a macro, in the user's number format (`Formatters.valueForInput`)
 */
internal class EntryDraft(
    val entry: DiaryEntry,
    private val displayUnit: DisplayUnit,
    amountText: (grams: Double?, unit: AmountUnit) -> String,
    private val valueText: (Double?) -> String,
) {
    /** Another food or recipe in the entry's place; null: its own. */
    var target by mutableStateOf<AmountTarget?>(null)
        private set

    var meal by mutableStateOf(entry.meal)

    /** The amount in the basis unit of the food (g or ml), whatever unit it is typed in. */
    val amount: UnitAmountState<AmountUnit> = UnitAmountState(
        entry.grams, if (entry.volume) AmountUnit.Volume else AmountUnit.Weight(displayUnit), amountText,
    ) { typed, unit -> unit.toGrams(typed) }

    /** "I weighed it": null until the food says whether it has a dry/raw and a cooked weight. */
    var weighedAs by mutableStateOf(entry.weighed?.weighedAs)

    /** "Reset to the food's values" was tapped. */
    var reset by mutableStateOf(false)

    /** The four fields for calories and macros are open. A quick add has nothing else to edit. */
    var typing by mutableStateOf(entry.grams == null)

    val kcal = AmountFieldState()
    val protein = AmountFieldState()
    val fat = AmountFieldState()
    val carbs = AmountFieldState()

    /**
     * What the four fields were last filled with: while they still say that, nothing was typed. Both this and [shown]
     * are state on purpose: the sheet must compute its edit again when they change, also when it has not read the
     * fields yet (it did not, and the totals did not follow typed calories).
     */
    private var filled by mutableStateOf<List<String>?>(null)

    /** The amount as it was last set by the sheet itself: while the field still says that, it was not typed. */
    private var shown by mutableStateOf(amount.amount.text to amount.unit)

    /** The loaded food the units were set for, and what was chosen then. */
    private var unitsFor: LoadedTarget? = null
    private var unitsTarget: AmountTarget? = null

    val newFood: Boolean get() = target != null

    val amountTyped: Boolean get() = (amount.amount.text to amount.unit) != shown

    /** Calories and macros were typed by hand. */
    val valuesTyped: Boolean
        get() = typing && filled != null && listOf(kcal.text, protein.text, fat.text, carbs.text) != filled

    val values: Nutrients? get() = if (valuesTyped) Nutrients(kcal.amount, protein.amount, fat.amount, carbs.amount) else null

    val valuesValid: Boolean
        get() = !valuesTyped || (kcal.amount != null && !protein.isError && !fat.isError && !carbs.isError)

    /** Another food in the entry's place: the grams, the meal and the time stay. */
    fun choose(target: AmountTarget, weighed: WeighedAs?) {
        this.target = target
        weighedAs = weighed
        // Numbers typed for the old food say nothing about the new one.
        reset = false
        filled = null
        typing = false
    }

    /**
     * The units of the food, once it is loaded. The entry's own food opens on what was logged (servings as servings);
     * another food keeps the grams ("150 g of rice" becomes "150 g of buckwheat"), and a quick add, which has none,
     * opens as the amount sheet does.
     */
    fun unitsOf(loaded: LoadedTarget) {
        if (unitsFor === loaded) return
        // The same food loaded again (a factor was saved here): what is typed stays.
        val again = unitsFor != null && unitsTarget == target
        unitsFor = loaded
        unitsTarget = target
        if (again) return
        val (unit, grams) = if (newFood) {
            val kept = amount.grams ?: entry.grams
            AmountUnit.initial(loaded.product, kept?.let { Opening.Logged(it, null) } ?: Opening.Usual, loaded.last, displayUnit)
        } else {
            // A quick add has no amount; and what the user typed before the food arrived stays.
            val logged = entry.grams ?: return
            if (amountTyped) return
            AmountUnit.initial(loaded.product, Opening.Logged(logged, entry.servings), null, displayUnit)
        }
        amount.reset(grams, unit)
        // Another food's amount is a change even when nobody types: [edit] sends it for a new food.
        shown = amount.amount.text to amount.unit
    }

    /** Shows [values] in the four fields, unless the user has typed there. */
    fun fill(values: Nutrients) {
        if (valuesTyped) return
        val texts = listOf(values.kcal, values.protein, values.fat, values.carbs).map(valueText)
        kcal.updateText(texts[0])
        protein.updateText(texts[1])
        fat.updateText(texts[2])
        carbs.updateText(texts[3])
        filled = listOf(kcal.text, protein.text, fat.text, carbs.text)
    }

    /** "Reset to the food's values": what was typed goes, and so does the mark. */
    fun resetValues() {
        reset = true
        filled = null
    }

    /** What Save would do. [weighShown]: the "I weighed it" part is on the sheet. Null: the amount is not a number. */
    fun edit(loaded: LoadedTarget?, weighShown: Boolean): EntryEdit? {
        val choice = amount.choice(loaded?.product)
        if (choice == null && (entry.grams != null || newFood)) return null
        val food = target
        return EntryEdit(
            meal = meal.takeIf { it != entry.meal },
            amount = choice?.takeIf { newFood || amountTyped }?.let { EntryEdit.Amount(it.grams, it.servings) },
            // An Open Food Facts product may have been copied into the user's products on the way: the loaded one counts.
            food = (food as? AmountTarget.Food)?.let { loaded?.product?.ref ?: it.ref },
            recipeId = (food as? AmountTarget.Recipe)?.recipeId,
            weighedAs = weighedAs.takeIf { weighShown },
            values = values,
            reset = reset,
        )
    }
}

/** What the diary makes of an [edit]; [entry] is null when that cannot be saved. */
private data class Plan(val edit: EntryEdit, val entry: NewEntry?)

/** It is a food, a product or a recipe: there are values it can be reset to. A quick add is only its numbers. */
private val NewEntry.hasFood: Boolean get() = foodId != null || recipeVersionId != null || offCode != null

/** The food of an entry as the sheet needs it: the product with its label serving and portions, or the cooking logged. */
private fun NutriCore.loadEntryTarget(entry: DiaryEntry): LoadedTarget {
    val ref = entry.foodId?.let(ProductRef::food) ?: entry.offCode?.let(ProductRef::off)
    return LoadedTarget(ref?.let(catalog::find), entry.recipeVersionId?.let(recipeRepository::version))
}

private suspend fun AppCore.loadForDraft(draft: EntryDraft): LoadedTarget =
    draft.target?.let { loadForSheet(it) } ?: io { loadEntryTarget(draft.entry) }

/**
 * The edit sheet of a diary entry (UX foundation 3.1, S5-03): everything about it in one place and with one Save.
 * The amount in grams, servings or "I weighed it: dry / cooked" with the totals following it; another food in its
 * place; calories and macros typed by hand, and back to the food's values; the meal; Repeat; Delete; and, within
 * 5 minutes of logging, undoing the log itself. Save and Delete each show one Undo.
 *
 * @param draft what was changed so far; kept by the caller
 * @param onChangeFood opens the search to choose another food; the caller puts it into [draft]
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun EntrySheet(
    draft: EntryDraft,
    unit: DisplayUnit,
    actions: EntrySheetActions,
    onChangeFood: () -> Unit,
    onDismiss: () -> Unit,
) {
    val app = LocalAppCore.current
    val format = LocalFormatters.current
    val entry = draft.entry
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val isNew = actions.isNew(entry)
    val canUndoLog = remember(entry.id) {
        actions.logged && !isNew && app.core.clock.now() - entry.createdAt < DiaryService.UNDO_MINUTES.minutes
    }
    var loadVersion by remember { mutableIntStateOf(0) }
    // With the food it was loaded for: for a moment after another one is chosen, the old one is still here.
    val loading by produceState<Pair<AmountTarget?, LoadedTarget>?>(null, draft.target, loadVersion) {
        val target = draft.target
        value = target to app.loadForDraft(draft)
    }
    val loaded = loading?.takeIf { it.first == draft.target }?.second
    LaunchedEffect(loaded) { loaded?.let(draft::unitsOf) }
    // "I weighed it" for a food with a dry/raw and a cooked weight; loaded again when a factor is saved here.
    var weighVersion by remember { mutableIntStateOf(0) }
    val weigh by produceState<WeighInfo?>(null, loaded, weighVersion) {
        val foodId = (loaded?.product?.ref as? ProductRef.Food)?.foodId
        value = if (foodId == null) null else {
            // The entry's own food opens on the state it was logged in; another food as the amount sheet would.
            app.io { weighInfo(foodId, draft.weighedAs, fromLogged = !draft.newFood) }
        }
    }
    LaunchedEffect(weigh) { weigh?.let { if (draft.weighedAs == null) draft.weighedAs = it.opening } }
    var weighDialog by remember { mutableStateOf(WeighDialog.NONE) }

    val item = loaded
    val info = weigh?.takeIf { draft.amount.unit is AmountUnit.Weight && item?.product != null }
    val edit = if (item == null) null else draft.edit(item, weighShown = info != null && draft.weighedAs != null)
    // Exactly what Save writes: the diary plans the edit, the sheet shows it.
    val plan by produceState<Plan?>(null, edit, item, weighVersion) {
        value = if (edit == null) null else Plan(edit, app.io { diary.planEdit(entry, edit) })
    }
    val current = plan?.takeIf { it.edit == edit }
    val planned = current?.entry
    // What cannot be saved: a state without a factor, a food that is not on the phone.
    val failed = current != null && planned == null
    var lastPlanned by remember { mutableStateOf<NewEntry?>(null) }
    LaunchedEffect(planned) { if (planned != null) lastPlanned = planned }
    LaunchedEffect(planned, draft.typing) { if (draft.typing && planned != null) draft.fill(planned.nutrients) }

    val shownEntry = planned ?: lastPlanned.takeUnless { failed }
    val name = shownEntry?.takeIf { it.hasFood }?.description ?: draft.target?.name ?: entryName(entry)
    val updatedMessage = stringResource(Res.string.snackbar_updated, name)
    val addedMessage = stringResource(Res.string.snackbar_added, name)

    NutriSheet(onDismiss = onDismiss, sheetState = sheetState, spacing = 16.dp) {
        Text(name, style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { heading() })
        if (item != null && draft.target is AmountTarget.Food && item.product == null) {
            // The food is not on the phone and the server gave no answer: a failed operation, said in place.
            Text(stringResource(Res.string.add_food_not_loaded), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
        }
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                nutrientsLine(format, if (failed) Nutrients.EMPTY else shownEntry?.nutrients ?: entry.nutrients.takeUnless { draft.newFood } ?: Nutrients.EMPTY),
                style = MaterialTheme.typography.bodyLarge.tabular,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
            if (shownEntry?.edited ?: (entry.edited && !draft.newFood)) {
                Text(
                    stringResource(Res.string.entry_values_typed),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        OutlinedButton(onClick = onChangeFood) {
            Icon(painterResource(Res.drawable.ic_swap), contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.size(8.dp))
            Text(stringResource(Res.string.entry_change_food))
        }

        val hasAmount = entry.grams != null || draft.newFood
        if (hasAmount) {
            AmountField(
                state = draft.amount.amount,
                unitSymbol = unitSuffix(draft.amount.unit, format),
                modifier = Modifier.fillMaxWidth(),
            )
            // The units the food has: g and oz, ml, its label serving and package, its household portions.
            val units = if (item?.product != null) AmountUnit.of(item.product) else listOf(AmountUnit.Weight(DisplayUnit.G), AmountUnit.Weight(DisplayUnit.OZ))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), itemVerticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(Res.string.amount_unit), style = MaterialTheme.typography.labelLarge)
                (if (draft.amount.unit in units) units else units + draft.amount.unit).forEach { u ->
                    FilterChip(
                        selected = u == draft.amount.unit,
                        // Keeps the amount: 100 g becomes 3.53 oz, not 100 oz.
                        onClick = { draft.amount.changeUnit(u) },
                        label = { Text(unitLabel(u, format)) },
                    )
                }
            }
        }
        val weighedAs = draft.weighedAs
        if (info != null && weighedAs != null && hasAmount) {
            WeighSection(
                info = info,
                name = name,
                weighedAs = weighedAs,
                grams = draft.amount.grams,
                unit = (draft.amount.unit as? AmountUnit.Weight)?.unit ?: unit,
                onSwitch = { draft.weighedAs = it },
                onEnterBoth = { weighDialog = WeighDialog.BOTH },
                onTypeFactor = { weighDialog = WeighDialog.FACTOR },
                onChange = null,
            )
        }

        // Calories and macros by hand. A quick add is nothing but these.
        val hasFood = shownEntry?.hasFood ?: !entry.quickAdd
        if (draft.typing) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(Res.string.entry_values_title), style = MaterialTheme.typography.labelLarge, modifier = Modifier.semantics { heading() })
                AmountField(
                    state = draft.kcal,
                    unitSymbol = format.units.kcal,
                    label = stringResource(Res.string.nutrient_calories),
                    imeAction = ImeAction.Next,
                    modifier = Modifier.fillMaxWidth(),
                )
                // Three in a row do not fit a phone at a large font: they wrap.
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    val field = Modifier.weight(1f)
                    AmountField(draft.protein, format.units.gram, field, label = stringResource(Res.string.macro_protein), imeAction = ImeAction.Next)
                    AmountField(draft.fat, format.units.gram, field, label = stringResource(Res.string.macro_fat), imeAction = ImeAction.Next)
                    AmountField(draft.carbs, format.units.gram, field, label = stringResource(Res.string.macro_carbs))
                }
                if (hasFood) {
                    Text(
                        stringResource(Res.string.entry_values_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        } else {
            TextButton(onClick = { draft.typing = true }) { Text(stringResource(Res.string.entry_values_edit)) }
        }
        if (hasFood && shownEntry?.edited == true) {
            TextButton(onClick = { draft.resetValues() }) { Text(stringResource(Res.string.entry_values_reset)) }
        }
        if (draft.reset && failed) {
            Text(stringResource(Res.string.entry_values_no_food), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
        }

        Text(stringResource(Res.string.entry_meal), style = MaterialTheme.typography.labelLarge)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Meal.entries.forEach { m ->
                FilterChip(
                    selected = m == draft.meal,
                    onClick = { draft.meal = m },
                    label = { Text(stringResource(DiaryTexts.mealName(m))) },
                )
            }
        }

        val changed = planned != null && planned != entry.asNew()
        val valid = !draft.amount.amount.isError && draft.valuesValid
        // At a large font Save wraps under the other two: the lines keep a gap.
        FlowRow(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (!isNew) {
                OutlinedButton(onClick = { actions.delete(entry); onDismiss() }) {
                    Text(stringResource(Res.string.action_delete))
                }
            }
            if (actions.logged && !isNew) {
                OutlinedButton(onClick = { actions.repeat(entry.copy(meal = draft.meal), entry.localDate); onDismiss() }) {
                    Text(stringResource(Res.string.action_repeat))
                }
            }
            Button(
                onClick = { if (edit != null) actions.edit(entry, edit, if (isNew) addedMessage else updatedMessage); onDismiss() },
                // Something new needs what makes it an entry: a food with an amount, or calories.
                enabled = changed && valid && edit != null && (!isNew || planned?.hasFood == true || planned?.nutrients?.kcal != null),
                modifier = Modifier.weight(1f),
            ) { Text(stringResource(if (isNew) Res.string.action_add else Res.string.action_save)) }
        }
        if (canUndoLog) {
            Column {
                TextButton(onClick = { actions.undoLog(entry); onDismiss() }) {
                    Text(stringResource(Res.string.entry_undo_log))
                }
                Text(
                    stringResource(Res.string.entry_undo_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 12.dp),
                )
            }
        }
    }
    weigh?.let {
        WeighDialogs(it, name, unit, weighDialog, onClose = { weighDialog = WeighDialog.NONE }, onSaved = { weighVersion++; loadVersion++ })
    }
}
