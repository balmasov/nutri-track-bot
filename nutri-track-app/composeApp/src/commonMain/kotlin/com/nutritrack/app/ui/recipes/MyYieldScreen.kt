package com.nutritrack.app.ui.recipes

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.nutritrack.app.core.AppCore
import com.nutritrack.app.core.LocalAppCore
import com.nutritrack.app.core.rememberDataVersion
import com.nutritrack.app.resources.Res
import com.nutritrack.app.resources.my_yield_edit_title
import com.nutritrack.app.resources.my_yield_forget
import com.nutritrack.app.resources.my_yield_in_use
import com.nutritrack.app.resources.my_yield_measured
import com.nutritrack.app.resources.my_yield_typed_unused
import com.nutritrack.app.resources.recipe_yield_factor
import com.nutritrack.app.resources.snackbar_deleted
import com.nutritrack.app.resources.snackbar_yield_saved
import com.nutritrack.app.resources.weigh_enter_both
import com.nutritrack.app.resources.weigh_no_factor
import com.nutritrack.app.resources.weigh_type_factor
import com.nutritrack.app.ui.addfood.BothWeightsDialog
import com.nutritrack.app.ui.addfood.factorLine
import com.nutritrack.app.ui.components.NutriTopAppBar
import com.nutritrack.app.ui.components.UndoSnackbar
import com.nutritrack.app.ui.components.rememberUndoSnackbar
import com.nutritrack.app.ui.format.LocalFormatters
import com.nutritrack.shared.diary.model.DisplayUnit
import com.nutritrack.shared.food.model.PrepState
import com.nutritrack.shared.food.rawcooked.MyYieldsService
import com.nutritrack.shared.food.rawcooked.YieldFactor
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDate
import kotlinx.datetime.toLocalDateTime
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.stringResource

/**
 * What My yields knows of one food, for the amount sheet's Change (UX foundation 8.2 E): the factor in use with its
 * source (the user's, else the reference yield), how many cooks were measured, and a typed factor that measured cooks
 * outrank.
 */
internal data class OneYield(
    val foodId: Long,
    val name: String,
    val uncooked: PrepState,
    val factor: YieldFactor?,
    val day: LocalDate?,
    val mine: MyYieldsService.MyYield?,
    val unit: DisplayUnit,
)

/**
 * My yields for one food (opened from the amount sheet's Change): the factor in use and where it comes from; enter
 * both weights (a measured factor), type a factor, or forget the user's factors. Every change can be undone.
 *
 * @param foodId the uncooked food the factors belong to
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MyYieldScreen(foodId: Long, onBack: () -> Unit) {
    val app = LocalAppCore.current
    val format = LocalFormatters.current
    val version by rememberDataVersion()
    val state by produceState<OneYield?>(null, foodId, version) {
        value = app.io {
            val food = foods.findById(foodId) ?: return@io null
            val target = yields.target(foodId)
            val factor = target?.let { yields.factor(it) }
            val profile = profiles.get()
            OneYield(
                foodId = foodId,
                name = food.name,
                uncooked = if (food.state == PrepState.DRY) PrepState.DRY else PrepState.RAW,
                factor = factor,
                day = factor?.at?.toLocalDateTime(profile.zone)?.date,
                mine = myYields.get(foodId),
                unit = profile.displayUnit,
            )
        }
    }
    val undo = rememberUndoSnackbar()
    var dialog by rememberSaveable { mutableStateOf<String?>(null) }
    val y = state

    Scaffold(topBar = { NutriTopAppBar(title = stringResource(Res.string.my_yield_edit_title, y?.name ?: ""), onBack = onBack) }) { padding ->
        if (y == null) return@Scaffold
        Column(
            Modifier.fillMaxSize().padding(padding).padding(horizontal = 24.dp, vertical = 16.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            val factor = y.factor
            if (factor != null) {
                Text(stringResource(Res.string.my_yield_in_use, factorLine(factor, y.day)), style = MaterialTheme.typography.bodyLarge)
            } else {
                Text(stringResource(Res.string.weigh_no_factor), style = MaterialTheme.typography.bodyLarge)
            }
            val mine = y.mine
            if (mine != null && mine.measuredCount > 0) {
                Text(
                    stringResource(Res.string.my_yield_measured, y.day?.let { format.dates.shortDate(it) } ?: "–", mine.measuredCount),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            val typed = mine?.typed
            if (mine != null && typed != null && !mine.typedInUse) {
                Text(
                    stringResource(Res.string.my_yield_typed_unused, stringResource(Res.string.recipe_yield_factor, format.numbers.decimal(typed, 2))),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { dialog = BOTH }) { Text(stringResource(Res.string.weigh_enter_both)) }
                OutlinedButton(onClick = { dialog = FACTOR }) { Text(stringResource(Res.string.weigh_type_factor)) }
            }
            if (mine != null) {
                TextButton(onClick = { app.forgetFactors(undo, y) }) { Text(stringResource(Res.string.my_yield_forget)) }
            }
        }
    }

    if (y != null) {
        when (dialog) {
            BOTH -> BothWeightsDialog(
                name = y.name,
                uncooked = y.uncooked,
                unit = y.unit,
                onSave = { raw, cooked ->
                    dialog = null
                    app.saveFactor(undo, y.name, format.numbers.decimal(cooked / raw, 2)) { myYields.addMeasured(y.foodId, raw, cooked) }
                },
                onDismiss = { dialog = null },
            )
            FACTOR -> YieldFactorDialog(
                name = y.name,
                initial = y.mine?.typed ?: y.factor?.factor,
                measuredFirst = (y.mine?.measuredCount ?: 0) > 0,
                onSave = { f ->
                    dialog = null
                    app.saveFactor(undo, y.name, format.numbers.decimal(f, 2)) { myYields.setTyped(y.foodId, f) }
                },
                onDismiss = { dialog = null },
            )
        }
    }
}

private const val BOTH = "both"
private const val FACTOR = "factor"

private fun AppCore.saveFactor(
    undo: UndoSnackbar,
    name: String,
    number: String,
    save: com.nutritrack.shared.NutriCore.() -> MyYieldsService.Snapshot?,
) {
    scope.launch {
        val snapshot = io(save) ?: return@launch
        changed()
        if (undo.show(getString(Res.string.snackbar_yield_saved, name, getString(Res.string.recipe_yield_factor, number)))) {
            io { myYields.restore(snapshot) }
            changed()
        }
    }
}

private fun AppCore.forgetFactors(undo: UndoSnackbar, y: OneYield) {
    scope.launch {
        val snapshot = io { myYields.delete(y.foodId) } ?: return@launch
        changed()
        if (undo.show(getString(Res.string.snackbar_deleted, y.name))) {
            io { myYields.restore(snapshot) }
            changed()
        }
    }
}
