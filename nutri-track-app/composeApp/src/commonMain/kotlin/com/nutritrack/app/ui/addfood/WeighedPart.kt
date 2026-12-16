package com.nutritrack.app.ui.addfood

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.nutritrack.app.core.LocalAppCore
import com.nutritrack.app.resources.Res
import com.nutritrack.app.resources.action_cancel
import com.nutritrack.app.resources.action_save
import com.nutritrack.app.resources.recipe_weighed_as
import com.nutritrack.app.resources.recipe_yield_factor
import com.nutritrack.app.resources.state_cooked
import com.nutritrack.app.resources.state_dry
import com.nutritrack.app.resources.state_raw
import com.nutritrack.app.resources.weigh_amount_cooked
import com.nutritrack.app.resources.weigh_amount_dry
import com.nutritrack.app.resources.weigh_amount_raw
import com.nutritrack.app.resources.weigh_both_hint
import com.nutritrack.app.resources.weigh_both_out_of_range
import com.nutritrack.app.resources.weigh_both_title
import com.nutritrack.app.resources.weigh_change
import com.nutritrack.app.resources.weigh_change_description
import com.nutritrack.app.resources.weigh_conversion
import com.nutritrack.app.resources.weigh_cooked_weight
import com.nutritrack.app.resources.weigh_dry_weight
import com.nutritrack.app.resources.weigh_enter_both
import com.nutritrack.app.resources.weigh_needs_factor
import com.nutritrack.app.resources.weigh_no_factor
import com.nutritrack.app.resources.weigh_raw_weight
import com.nutritrack.app.resources.weigh_source_manual
import com.nutritrack.app.resources.weigh_source_measured
import com.nutritrack.app.resources.weigh_source_reference
import com.nutritrack.app.resources.weigh_type_factor
import com.nutritrack.app.ui.components.AmountField
import com.nutritrack.app.ui.components.AmountFieldState
import com.nutritrack.app.ui.format.Formatters
import com.nutritrack.app.ui.format.LocalFormatters
import com.nutritrack.app.ui.recipes.YieldFactorDialog
import com.nutritrack.shared.NutriCore
import com.nutritrack.shared.diary.model.DisplayUnit
import com.nutritrack.shared.food.model.PrepState
import com.nutritrack.shared.food.rawcooked.WeighedAs
import com.nutritrack.shared.food.rawcooked.YieldConversionService
import com.nutritrack.shared.food.rawcooked.YieldFactor
import com.nutritrack.shared.food.rawcooked.YieldFactors
import com.nutritrack.shared.food.rawcooked.YieldMath
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDate
import kotlinx.datetime.toLocalDateTime
import org.jetbrains.compose.resources.stringResource

/**
 * The "I weighed it: dry / cooked" part of the amount sheet for one food (UX foundation 3.3): what the food converts
 * between, the factor in use (null: none known yet) with the day of its latest measurement or change, and the
 * position the switch opens on.
 *
 * @param openedState the state of the food the sheet was opened on: without a factor, that food can still be logged
 *                    by its own values in its own state, and only in that state
 */
internal data class WeighInfo(
    val target: YieldConversionService.Target,
    val factor: YieldFactor?,
    val factorDay: LocalDate?,
    val opening: WeighedAs,
    val openedState: WeighedAs,
) {
    val rawFoodId: Long get() = target.rawFoodId

    /** The uncooked side's word: "dry" for grains, pasta and legumes (the food data says DRY), else "raw". */
    val uncooked: PrepState get() = if (target.raw.state == PrepState.DRY) PrepState.DRY else PrepState.RAW

    fun state(weighedAs: WeighedAs): PrepState = if (weighedAs == WeighedAs.COOKED) PrepState.COOKED else uncooked

    /** [grams] weighed [weighedAs], converted with the factor; null without a factor or an amount. */
    fun convert(grams: Double?, weighedAs: WeighedAs): YieldConversionService.Conversion? {
        val f = factor ?: return null
        if (grams == null || grams <= 0) return null
        return YieldConversionService.convert(target, f, grams, weighedAs.prepState)
    }

    /** Without a factor, the food the sheet was opened on is logged by its own values, in its own state only. */
    fun plainAllowed(weighedAs: WeighedAs): Boolean = factor == null && weighedAs == openedState
}

/** What the switch chose when the amount was logged: the conversion to log, or null to log the food as it is. */
internal data class WeighChoice(
    val rawFoodId: Long,
    val weighedAs: WeighedAs,
    val conversion: YieldConversionService.Conversion?,
)

/**
 * The weigh part for the food [foodId]; null when the switch is not shown: the food has neither a raw/cooked pair
 * nor a factor of the user's (UX 3.3 "only when the food has a pair"). Where it opens: [openingWeighed].
 *
 * @param fromLogged opened from what was logged (Recent, Frequent)
 */
internal fun NutriCore.weighInfo(foodId: Long, initial: WeighedAs?, fromLogged: Boolean = false): WeighInfo? {
    val food = foods.findById(foodId) ?: return null
    val target = yields.target(foodId) ?: return null
    if (target.cooked == null && !yieldRepository.hasAny(target.rawFoodId)) return null
    val factor = yields.factor(target)
    val day = factor?.at?.toLocalDateTime(profiles.get().zone)?.date
    val opened = if (food.state == PrepState.COOKED) WeighedAs.COOKED else WeighedAs.RAW
    val remembered = if (fromLogged) null else weighPreferences.get(target.rawFoodId)
    return WeighInfo(target, factor, day, openingWeighed(initial, fromLogged, remembered, opened), opened)
}

/**
 * The "I weighed it" position the sheet opens on: [initial] (the state of a logged entry, or one typed in the
 * search); else, for what was logged without a state (a saved meal logs the uncooked food by its own grams), the
 * state of the food as logged ([opened]), never the position remembered for the food: Recent opens on exactly what
 * was logged (S3-02: "65.8 g" of dry rice opened as "65.8 g cooked"); else the position last used for this food
 * ([remembered]); else [opened].
 */
internal fun openingWeighed(initial: WeighedAs?, fromLogged: Boolean, remembered: WeighedAs?, opened: WeighedAs): WeighedAs =
    initial ?: if (fromLogged) opened else remembered ?: opened

/** "70 g dry", "189 g cooked": an amount in the user's unit with its state. */
@Composable
internal fun weighedAmount(grams: Double?, state: PrepState, unit: DisplayUnit): String {
    val amount = LocalFormatters.current.amountWithUnit(grams, unit)
    return stringResource(
        when (state) {
            PrepState.COOKED -> Res.string.weigh_amount_cooked
            PrepState.DRY -> Res.string.weigh_amount_dry
            else -> Res.string.weigh_amount_raw
        },
        amount,
    )
}

/** "×2.7 · your measurement, Nov 12", "×2.8 · your factor", "×2.6 · USDA reference". */
@Composable
internal fun factorLine(factor: YieldFactor, day: LocalDate?): String {
    val format = LocalFormatters.current
    val number = stringResource(Res.string.recipe_yield_factor, format.numbers.decimal(factor.factor, 2))
    val source = when (factor.source) {
        YieldFactor.Source.MEASURED -> stringResource(Res.string.weigh_source_measured, day?.let { format.dates.shortDate(it) } ?: "–")
        YieldFactor.Source.MANUAL -> stringResource(Res.string.weigh_source_manual)
        YieldFactor.Source.REFERENCE -> stringResource(Res.string.weigh_source_reference)
    }
    return "$number · $source"
}

/**
 * The weigh part of the amount sheet and the entry sheet: the switch, then the conversion line that follows the
 * typed amount with the factor line and Change, or the no-factor state with its two actions. Switching changes the
 * state, never the typed number.
 *
 * @param grams the typed amount in grams (null: none yet)
 * @param onChange opens this food in My yields; null: Change types a factor here
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun WeighSection(
    info: WeighInfo,
    name: String,
    weighedAs: WeighedAs,
    grams: Double?,
    unit: DisplayUnit,
    onSwitch: (WeighedAs) -> Unit,
    onEnterBoth: () -> Unit,
    onTypeFactor: () -> Unit,
    onChange: (() -> Unit)?,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        val title = stringResource(Res.string.recipe_weighed_as)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), itemVerticalAlignment = Alignment.CenterVertically) {
            Text(title, style = MaterialTheme.typography.labelLarge, modifier = Modifier.semantics { heading() })
            // The uncooked side first.
            listOf(WeighedAs.RAW, WeighedAs.COOKED).forEach { w ->
                FilterChip(
                    selected = w == weighedAs,
                    onClick = { onSwitch(w) },
                    label = { Text(stateWord(info.state(w))) },
                )
            }
        }
        val conversion = info.convert(grams, weighedAs)
        val factor = info.factor
        if (factor != null) {
            if (conversion != null) {
                val from = weighedAmount(if (conversion.fromCooked) conversion.cookedGrams else conversion.rawGrams, info.state(weighedAs), unit)
                val other = if (weighedAs == WeighedAs.COOKED) WeighedAs.RAW else WeighedAs.COOKED
                val to = weighedAmount(if (conversion.fromCooked) conversion.rawGrams else conversion.cookedGrams, info.state(other), unit)
                Text(stringResource(Res.string.weigh_conversion, from, to), style = MaterialTheme.typography.bodyLarge)
            }
            val changeLabel = stringResource(Res.string.weigh_change_description, name)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), itemVerticalAlignment = Alignment.CenterVertically) {
                Text(
                    factorLine(factor, info.factorDay),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                TextButton(
                    onClick = { onChange?.invoke() ?: onTypeFactor() },
                    modifier = Modifier.semantics { contentDescription = changeLabel },
                ) { Text(stringResource(Res.string.weigh_change)) }
            }
        } else {
            Text(stringResource(Res.string.weigh_no_factor), style = MaterialTheme.typography.bodyMedium)
            if (!info.plainAllowed(weighedAs)) {
                Text(
                    stringResource(Res.string.weigh_needs_factor),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = onEnterBoth) { Text(stringResource(Res.string.weigh_enter_both)) }
                OutlinedButton(onClick = onTypeFactor) { Text(stringResource(Res.string.weigh_type_factor)) }
            }
        }
    }
}

@Composable
private fun stateWord(state: PrepState): String = stringResource(
    when (state) {
        PrepState.COOKED -> Res.string.state_cooked
        PrepState.DRY -> Res.string.state_dry
        else -> Res.string.state_raw
    },
)

/**
 * "Enter both weights": the food weighed once uncooked and once cooked, which saves a measured factor. A pair of
 * weights whose factor is outside the plausible range ([YieldMath.MIN_YIELD] to [YieldMath.MAX_YIELD]) is not saved,
 * and the range is shown.
 */
@Composable
internal fun BothWeightsDialog(
    name: String,
    uncooked: PrepState,
    unit: DisplayUnit,
    onSave: (rawGrams: Double, cookedGrams: Double) -> Unit,
    onDismiss: () -> Unit,
) {
    val format = LocalFormatters.current
    val raw = remember(name) { AmountFieldState() }
    val cooked = remember(name) { AmountFieldState() }
    val rawGrams = raw.grams(unit)?.takeIf { it > 0 }
    val cookedGrams = cooked.grams(unit)?.takeIf { it > 0 }
    val factor = if (rawGrams != null && cookedGrams != null) cookedGrams / rawGrams else null
    val plausible = factor != null && YieldFactors.plausible(factor)
    val error = if (factor != null && !plausible) outOfRange(format, factor) else null
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(Res.string.weigh_both_title, name)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(Res.string.weigh_both_hint), style = MaterialTheme.typography.bodyMedium)
                AmountField(
                    state = raw,
                    unitSymbol = format.units.of(unit),
                    label = stringResource(if (uncooked == PrepState.DRY) Res.string.weigh_dry_weight else Res.string.weigh_raw_weight),
                    modifier = Modifier.fillMaxWidth(),
                )
                AmountField(
                    state = cooked,
                    unitSymbol = format.units.of(unit),
                    label = stringResource(Res.string.weigh_cooked_weight),
                    errorText = error,
                    onDone = { if (plausible && rawGrams != null && cookedGrams != null) onSave(rawGrams, cookedGrams) },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { if (rawGrams != null && cookedGrams != null) onSave(rawGrams, cookedGrams) },
                enabled = plausible,
            ) { Text(stringResource(Res.string.action_save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(Res.string.action_cancel)) } },
    )
}

@Composable
private fun outOfRange(format: Formatters, factor: Double): String = stringResource(
    Res.string.weigh_both_out_of_range,
    stringResource(Res.string.recipe_yield_factor, format.numbers.decimal(factor, 2)),
    format.numbers.decimal(YieldMath.MIN_YIELD, 2),
    format.numbers.decimal(YieldMath.MAX_YIELD, 2),
)

/** A dialog of the weigh part that is open. */
internal enum class WeighDialog { NONE, BOTH, FACTOR }

/**
 * The weigh part's dialogs: Enter both weights saves a measured factor, Type a factor a typed one, both for the
 * uncooked food; [onSaved] then loads the weigh part again.
 */
@Composable
internal fun WeighDialogs(
    info: WeighInfo,
    name: String,
    unit: DisplayUnit,
    dialog: WeighDialog,
    onClose: () -> Unit,
    onSaved: () -> Unit,
) {
    val app = LocalAppCore.current
    val scope = rememberCoroutineScope()
    fun save(block: NutriCore.() -> Any?) {
        onClose()
        scope.launch {
            app.io(block)
            app.changed()
            onSaved()
        }
    }
    when (dialog) {
        WeighDialog.NONE -> Unit
        WeighDialog.BOTH -> BothWeightsDialog(
            name = name,
            uncooked = info.uncooked,
            unit = unit,
            onSave = { raw, cooked -> save { myYields.addMeasured(info.rawFoodId, raw, cooked) } },
            onDismiss = onClose,
        )
        WeighDialog.FACTOR -> YieldFactorDialog(
            name = name,
            initial = info.factor?.factor,
            measuredFirst = info.factor?.source == YieldFactor.Source.MEASURED,
            onSave = { f -> save { myYields.setTyped(info.rawFoodId, f) } },
            onDismiss = onClose,
        )
    }
}
