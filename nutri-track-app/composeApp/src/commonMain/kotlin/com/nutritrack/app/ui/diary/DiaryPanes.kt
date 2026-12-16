package com.nutritrack.app.ui.diary

import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.nutritrack.app.core.LocalAppCore
import com.nutritrack.app.ui.addfood.AddFoodScreen
import com.nutritrack.app.ui.components.LocalSnackbarHostState
import com.nutritrack.shared.diary.model.Meal
import kotlinx.datetime.LocalDate

/**
 * The Diary on a tablet (UX foundation 2.1 and 2.2: "The Diary puts add-food in the second pane at expanded width"):
 * the day on the left and Add food on the right, both at once, from 840 dp. Narrower, Add food is a screen of its
 * own as on a phone. The panes' state is kept when the window changes size.
 */
object DiaryPanes {
    /** Material's expanded width class starts here. */
    val TWO_PANE_MIN_WIDTH: Dp = 840.dp

    fun twoPane(width: Dp): Boolean = width >= TWO_PANE_MIN_WIDTH
}

/**
 * What the second pane's Add food shows: the meal the user picked in the diary (null: the meal for the time of day),
 * whether it opens with quick add, and [run], which starts it afresh (Done, another meal's "+").
 */
class AddFoodPaneState(meal: String?, quick: Boolean, run: Int) {
    var meal: String? by mutableStateOf(meal)
        private set
    var quick: Boolean by mutableStateOf(quick)
        private set
    var run: Int by mutableIntStateOf(run)
        private set

    /** A meal's "+", the FAB or the first-log card: Add food for that meal, started afresh. */
    fun open(meal: Meal, quick: Boolean) {
        this.meal = meal.name
        this.quick = quick
        run++
    }

    /** Done: the pane starts afresh at the meal for the time of day. */
    fun done() {
        meal = null
        quick = false
        run++
    }
}

/** Kept in the saved state, so a rotation, or a resize back to two panes, finds the same pane. */
internal val AddFoodPaneSaver: Saver<AddFoodPaneState, List<Any?>> = Saver(
    save = { listOf(it.meal, it.quick, it.run) },
    restore = { AddFoodPaneState(it[0] as String?, it[1] as Boolean, it[2] as Int) },
)

@Composable
internal fun rememberAddFoodPane(): AddFoodPaneState =
    rememberSaveable(saver = AddFoodPaneSaver) { AddFoodPaneState(meal = null, quick = false, run = 0) }

/**
 * Add food in the diary's second pane: logs to the day shown on the left. Its snackbars ("Logged · Undo") show in
 * this pane, under the list that was tapped, and the day's own ones on the left: one shared host showed each twice.
 */
@Composable
internal fun AddFoodPane(
    pane: AddFoodPaneState,
    date: LocalDate,
    onScan: (Meal) -> Unit,
    onOpenYield: (foodId: Long) -> Unit,
) {
    val app = LocalAppCore.current
    val mealNow by produceState<Meal?>(null, pane.run) { value = app.io { diary.defaultMeal() } }
    val meal = pane.meal?.let(Meal::valueOf) ?: mealNow ?: return
    val snackbars = remember { SnackbarHostState() }
    CompositionLocalProvider(LocalSnackbarHostState provides snackbars) {
        key(date, pane.run) {
            AddFoodScreen(
                date = date,
                initialMeal = meal,
                onDone = pane::done,
                openQuickAdd = pane.quick,
                onScan = onScan,
                onOpenYield = onOpenYield,
                showBack = false,
            )
        }
    }
}
