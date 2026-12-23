package com.nutritrack.app.ui.plans

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.nutritrack.app.core.LocalAppCore
import com.nutritrack.app.core.rememberDataVersion
import com.nutritrack.app.resources.Res
import com.nutritrack.app.resources.coach_cancel
import com.nutritrack.app.resources.diary_day_menu
import com.nutritrack.app.resources.diary_meal_menu
import com.nutritrack.app.resources.goals_save
import com.nutritrack.app.resources.ic_add
import com.nutritrack.app.resources.ic_more_vert
import com.nutritrack.app.resources.plan_add_food
import com.nutritrack.app.resources.plan_clear
import com.nutritrack.app.resources.plan_clear_meal
import com.nutritrack.app.resources.plan_copy
import com.nutritrack.app.resources.plan_copy_day
import com.nutritrack.app.resources.plan_copy_day_note
import com.nutritrack.app.resources.plan_copy_day_title
import com.nutritrack.app.resources.plan_day_no_target
import com.nutritrack.app.resources.plan_day_tab
import com.nutritrack.app.resources.plan_day_target
import com.nutritrack.app.resources.plan_delete_draft
import com.nutritrack.app.resources.plan_delete_text
import com.nutritrack.app.resources.plan_delete_title
import com.nutritrack.app.resources.plan_discard
import com.nutritrack.app.resources.plan_discard_text
import com.nutritrack.app.resources.plan_discard_title
import com.nutritrack.app.resources.plan_field_carbs
import com.nutritrack.app.resources.plan_field_fat
import com.nutritrack.app.resources.plan_field_grams
import com.nutritrack.app.resources.plan_field_kcal
import com.nutritrack.app.resources.plan_field_protein
import com.nutritrack.app.resources.plan_for_student
import com.nutritrack.app.resources.plan_meal_targets
import com.nutritrack.app.resources.plan_menu
import com.nutritrack.app.resources.plan_name
import com.nutritrack.app.resources.plan_not_connected
import com.nutritrack.app.resources.plan_nothing_planned
import com.nutritrack.app.resources.plan_planned
import com.nutritrack.app.resources.plan_remove_dish
import com.nutritrack.app.resources.plan_save_template
import com.nutritrack.app.resources.plan_send
import com.nutritrack.app.resources.plan_send_again
import com.nutritrack.app.resources.plan_sent
import com.nutritrack.app.resources.plan_set_day_target
import com.nutritrack.app.resources.plan_set_targets
import com.nutritrack.app.resources.plan_settings
import com.nutritrack.app.resources.plan_start
import com.nutritrack.app.resources.plan_status_changes
import com.nutritrack.app.resources.plan_targets_title
import com.nutritrack.app.resources.plan_template_saved
import com.nutritrack.app.resources.plan_too_big
import com.nutritrack.app.resources.plan_withdraw
import com.nutritrack.app.resources.plan_withdrawn
import com.nutritrack.app.ui.addfood.IngredientPicker
import com.nutritrack.app.ui.addfood.IngredientPickerScreen
import com.nutritrack.app.ui.components.LocalSnackbarHostState
import com.nutritrack.app.ui.components.NutriListRow
import com.nutritrack.app.ui.components.NutriSnackbarHost
import com.nutritrack.app.ui.components.NutriTopAppBar
import com.nutritrack.app.ui.components.TopBarAction
import com.nutritrack.app.ui.diary.DayPickerDialog
import com.nutritrack.app.ui.diary.DiaryTexts
import com.nutritrack.app.ui.diary.MealNameDialog
import com.nutritrack.app.ui.format.AmountParser
import com.nutritrack.app.ui.format.LocalFormatters
import com.nutritrack.app.ui.text.getString
import com.nutritrack.app.ui.text.stringResource
import com.nutritrack.shared.diary.model.Meal
import com.nutritrack.shared.food.product.Product
import com.nutritrack.shared.p2.P2Plans
import com.nutritrack.shared.p2.PlanEdits
import com.nutritrack.shared.p2.PlanEdits.addDish
import com.nutritrack.shared.p2.PlanEdits.clearMeal
import com.nutritrack.shared.p2.PlanEdits.copyDay
import com.nutritrack.shared.p2.PlanEdits.dateOf
import com.nutritrack.shared.p2.PlanEdits.day
import com.nutritrack.shared.p2.PlanEdits.macros
import com.nutritrack.shared.p2.PlanEdits.meal
import com.nutritrack.shared.p2.PlanEdits.planned
import com.nutritrack.shared.p2.PlanEdits.removeDish
import com.nutritrack.shared.p2.PlanEdits.setGrams
import com.nutritrack.shared.p2.PlanEdits.setMealTargets
import com.nutritrack.shared.p2.PlanEdits.withDayTargets
import com.nutritrack.shared.p2.PlanEdits.withDays
import com.nutritrack.shared.p2.PlanEdits.withName
import com.nutritrack.shared.p2.PlanEdits.withStart
import com.nutritrack.shared.p2.envelope.Macros
import com.nutritrack.shared.p2.envelope.PlanBody
import com.nutritrack.shared.p2.envelope.PlanDish
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDate
import kotlinx.serialization.Serializable
import org.jetbrains.compose.resources.painterResource

/** The plan editor (UX 3.10). */
@Serializable
data class PlanEditor(val planId: String)

/** Add food for a plan: the recipe ingredient picker, adding to one meal of one day. */
@Serializable
data class PlanAddFood(val planId: String, val day: Int, val meal: String)

/** Sends a plan and says how it went; polls so it goes at once. */
internal suspend fun com.nutritrack.app.core.AppCore.sendPlan(planId: String, host: androidx.compose.material3.SnackbarHostState) {
    val result = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { core.p2.plans.send(planId) }
    changed()
    when (result) {
        P2Plans.SendResult.SENT -> {
            pollRelay()
            host.showSnackbar(getString(Res.string.plan_sent))
        }
        P2Plans.SendResult.TOO_BIG -> host.showSnackbar(getString(Res.string.plan_too_big))
        P2Plans.SendResult.NOT_CONNECTED, P2Plans.SendResult.NOTHING_TO_SEND -> Unit
    }
}

/** Withdraws a sent plan (`plan_withdraw`) and says so; polls so it goes at once. */
internal suspend fun com.nutritrack.app.core.AppCore.withdrawPlan(planId: String, host: androidx.compose.material3.SnackbarHostState) {
    val result = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { core.p2.plans.withdraw(planId) }
    changed()
    if (result == P2Plans.WithdrawResult.WITHDRAWN) {
        pollRelay()
        host.showSnackbar(getString(Res.string.plan_withdrawn))
    }
}

@Composable
fun PlanEditorRoute(planId: String, onBack: () -> Unit, onAddFood: (day: Int, meal: Meal) -> Unit) {
    val app = LocalAppCore.current
    val host = LocalSnackbarHostState.current
    val version by rememberDataVersion()
    val status by app.p2.collectAsState()
    val loaded by produceState<Pair<P2Plans.CoachPlan?, Unit>?>(null, planId, version) {
        value = app.io { p2.plans.coachPlan(planId) } to Unit
    }
    val current = loaded ?: return
    val plan = current.first
    LaunchedEffect(plan == null) { if (plan == null) onBack() }
    plan ?: return
    val student = status.students.firstOrNull { it.deviceId == plan.studentId }
    var day by rememberSaveable { mutableIntStateOf(1) }
    if (day > plan.body.days.size) day = plan.body.days.size
    PlanEditorScreen(
        plan = plan,
        studentName = student?.name.orEmpty(),
        canSend = student?.reachable == true,
        day = day,
        onDay = { day = it },
        onEdit = { change -> app.write({ p2.plans.edit(planId, change) }) },
        onSend = { app.scope.launch { app.sendPlan(planId, host) } },
        onWithdraw = { app.scope.launch { app.withdrawPlan(planId, host) } },
        onDiscard = { app.write({ p2.plans.discardDraft(planId) }) },
        onSaveTemplate = { name ->
            app.scope.launch {
                app.io { p2.plans.saveTemplate(name, plan.body) }
                host.showSnackbar(getString(Res.string.plan_template_saved))
            }
        },
        onAddFood = { meal -> onAddFood(day, meal) },
        onBack = onBack,
    )
}

/** Add food as the plan's dish picker: what is chosen goes into the plan's meal, never into the diary. */
@Composable
fun PlanAddFoodRoute(route: PlanAddFood, onDone: () -> Unit) {
    val app = LocalAppCore.current
    val meal = Meal.entries.firstOrNull { it.dbValue == route.meal } ?: Meal.BREAKFAST
    val picker = remember(app, route) {
        IngredientPicker(Res.string.plan_add_food) { foodId, grams ->
            val food = app.io { foods.findById(foodId) } ?: return@IngredientPicker null
            val dish = PlanDish(
                Product.diaryName(food.name, food.brand),
                grams,
                Macros(food.per100.kcal, food.per100.protein, food.per100.fat, food.per100.carbs),
            )
            var index = -1
            app.io {
                p2.plans.edit(route.planId) {
                    index = it.day(route.day).meal(meal)?.dishes?.size ?: 0
                    it.addDish(route.day, meal, dish)
                }
            }
            app.changed()
            suspend {
                app.io { p2.plans.edit(route.planId) { it.removeDish(route.day, meal, index) } }
                app.changed()
            }
        }
    }
    IngredientPickerScreen(picker, onDone)
}

private sealed interface EditorDialog {
    data object DayTargets : EditorDialog
    data class MealTargets(val meal: Meal) : EditorDialog
    data class Grams(val meal: Meal, val index: Int) : EditorDialog
    data object CopyDay : EditorDialog
    data object Settings : EditorDialog
    data object SaveTemplate : EditorDialog
    data object Discard : EditorDialog
    data object Withdraw : EditorDialog
}

/**
 * The plan editor (UX 3.10, MVP): days as tabs, the day's target and planned totals always visible, four meals
 * that hold dishes or targets, copy a day to other days of the plan, and Send. Every change is saved at once into
 * the draft; Send puts the draft on its way.
 */
@Composable
fun PlanEditorScreen(
    plan: P2Plans.CoachPlan,
    studentName: String,
    canSend: Boolean,
    day: Int,
    onDay: (Int) -> Unit,
    onEdit: ((PlanBody) -> PlanBody) -> Unit,
    onSend: () -> Unit,
    onDiscard: () -> Unit,
    onSaveTemplate: (String) -> Unit,
    onAddFood: (Meal) -> Unit,
    onBack: () -> Unit,
    onWithdraw: () -> Unit = {},
) {
    val format = LocalFormatters.current
    val body = plan.body
    val unsent = plan.status.unsent
    val again = plan.status is P2Plans.Status.Withdrawn && !unsent
    var dialog by remember { mutableStateOf<EditorDialog?>(null) }
    var menu by remember { mutableStateOf(false) }
    val planDay = body.day(day)
    Scaffold(
        topBar = {
            NutriTopAppBar(body.name, onBack = onBack, actions = {
                TextButton(onClick = onSend, enabled = (unsent || again) && canSend) {
                    Text(stringResource(if (again) Res.string.plan_send_again else Res.string.plan_send))
                }
                Box {
                    TopBarAction(Res.drawable.ic_more_vert, stringResource(Res.string.plan_menu)) { menu = true }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(text = { Text(stringResource(Res.string.plan_settings)) }, onClick = { menu = false; dialog = EditorDialog.Settings })
                        DropdownMenuItem(text = { Text(stringResource(Res.string.plan_save_template)) }, onClick = { menu = false; dialog = EditorDialog.SaveTemplate })
                        if (unsent) {
                            val discard = if (plan.status == P2Plans.Status.Draft) Res.string.plan_delete_draft else Res.string.plan_discard
                            DropdownMenuItem(text = { Text(stringResource(discard)) }, onClick = { menu = false; dialog = EditorDialog.Discard })
                        }
                        if (plan.status is P2Plans.Status.Sent && canSend) {
                            DropdownMenuItem(text = { Text(stringResource(Res.string.plan_withdraw)) }, onClick = { menu = false; dialog = EditorDialog.Withdraw })
                        }
                    }
                }
            })
        },
        snackbarHost = { NutriSnackbarHost() },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            Text(
                listOfNotNull(
                    stringResource(Res.string.plan_for_student, studentName),
                    planStatusText(plan.status),
                    if (plan.status.hasChanges) stringResource(Res.string.plan_status_changes) else null,
                ).joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp),
            )
            if (!canSend) {
                Text(stringResource(Res.string.plan_not_connected, studentName), Modifier.padding(horizontal = 16.dp), style = MaterialTheme.typography.bodySmall)
            }
            PrimaryScrollableTabRow(selectedTabIndex = day - 1, edgePadding = 16.dp) {
                body.days.forEach { d ->
                    val date = body.dateOf(d.day)
                    val label = stringResource(Res.string.plan_day_tab, d.day, format.dates.longDate(date))
                    Tab(
                        selected = d.day == day,
                        onClick = { onDay(d.day) },
                        text = { Text("${format.dates.weekdayShort(date)} ${date.day}") },
                        modifier = Modifier.semantics { contentDescription = label },
                    )
                }
            }
            LazyColumn(
                contentPadding = PaddingValues(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                item(key = "totals") {
                    Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                        val target = planDay.targets
                        Text(
                            if (target != null) stringResource(Res.string.plan_day_target, macrosText(target)) else stringResource(Res.string.plan_day_no_target),
                            style = MaterialTheme.typography.bodyLarge,
                        )
                        val planned = planDay.planned()
                        Text(
                            if (planned.kcal == null && planned.protein == null) stringResource(Res.string.plan_nothing_planned)
                            else stringResource(Res.string.plan_planned, macrosText(planned)),
                            style = MaterialTheme.typography.bodyLarge,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            TextButton(onClick = { dialog = EditorDialog.DayTargets }) { Text(stringResource(Res.string.plan_set_day_target)) }
                            if (body.days.size > 1) {
                                TextButton(onClick = { dialog = EditorDialog.CopyDay }) { Text(stringResource(Res.string.plan_copy_day)) }
                            }
                        }
                    }
                }
                Meal.entries.forEach { meal ->
                    item(key = "meal-${meal.name}") {
                        PlanMealCard(
                            meal = meal,
                            planned = planDay.meal(meal),
                            onAddFood = { onAddFood(meal) },
                            onTargets = { dialog = EditorDialog.MealTargets(meal) },
                            onDish = { dialog = EditorDialog.Grams(meal, it) },
                            onClear = { onEdit { b -> b.clearMeal(day, meal) } },
                        )
                    }
                }
            }
        }
    }

    val close = { dialog = null }
    when (val d = dialog) {
        null -> Unit
        EditorDialog.DayTargets -> TargetsDialog(
            title = stringResource(Res.string.plan_set_day_target),
            initial = planDay.targets,
            onSave = { t -> close(); onEdit { it.withDayTargets(day, t) } },
            onDismiss = close,
        )
        is EditorDialog.MealTargets -> TargetsDialog(
            title = stringResource(Res.string.plan_targets_title, stringResource(DiaryTexts.mealName(d.meal))),
            initial = planDay.meal(d.meal)?.targets,
            onSave = { t -> close(); onEdit { it.setMealTargets(day, d.meal, t) } },
            onDismiss = close,
        )
        is EditorDialog.Grams -> {
            val dish = planDay.meal(d.meal)?.dishes?.getOrNull(d.index)
            if (dish == null) close() else GramsDialog(
                dish = dish,
                onSave = { g -> close(); onEdit { it.setGrams(day, d.meal, d.index, g) } },
                onRemove = { close(); onEdit { it.removeDish(day, d.meal, d.index) } },
                onDismiss = close,
            )
        }
        EditorDialog.CopyDay -> CopyDayDialog(
            body = body,
            from = day,
            onCopy = { to -> close(); onEdit { it.copyDay(day, to) } },
            onDismiss = close,
        )
        EditorDialog.Settings -> PlanSettingsDialog(
            body = body,
            onSave = { name, start, days -> close(); onEdit { it.withName(name).withStart(start).withDays(days) } },
            onDismiss = close,
        )
        EditorDialog.Discard -> {
            val never = plan.status == P2Plans.Status.Draft
            AlertDialog(
                onDismissRequest = close,
                title = { Text(stringResource(if (never) Res.string.plan_delete_title else Res.string.plan_discard_title)) },
                text = { Text(stringResource(if (never) Res.string.plan_delete_text else Res.string.plan_discard_text)) },
                confirmButton = {
                    TextButton(onClick = { close(); onDiscard() }) {
                        Text(stringResource(if (never) Res.string.plan_delete_draft else Res.string.plan_discard))
                    }
                },
                dismissButton = { TextButton(onClick = close) { Text(stringResource(Res.string.coach_cancel)) } },
            )
        }
        EditorDialog.Withdraw -> WithdrawPlanDialog(studentName, onWithdraw, onDismiss = close)
        EditorDialog.SaveTemplate -> MealNameDialog(
            title = stringResource(Res.string.plan_save_template),
            initialName = body.name,
            onSave = { name -> close(); onSaveTemplate(name) },
            onDismiss = close,
        )
    }
}

@Composable
private fun PlanMealCard(
    meal: Meal,
    planned: com.nutritrack.shared.p2.envelope.PlanMeal?,
    onAddFood: () -> Unit,
    onTargets: () -> Unit,
    onDish: (Int) -> Unit,
    onClear: () -> Unit,
) {
    val format = LocalFormatters.current
    val mealLabel = stringResource(DiaryTexts.mealName(meal))
    var menu by remember { mutableStateOf(false) }
    Card(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(start = 16.dp, end = 4.dp, top = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(mealLabel, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f).semantics { heading() })
            if (planned?.kind == PlanBody.DISHES) Text(format.kcalWithUnit(planned.planned().kcal), style = MaterialTheme.typography.bodyMedium)
            if (planned != null) Box {
                TopBarAction(Res.drawable.ic_more_vert, stringResource(Res.string.diary_meal_menu, mealLabel)) { menu = true }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(text = { Text(stringResource(Res.string.plan_set_targets)) }, onClick = { menu = false; onTargets() })
                    DropdownMenuItem(text = { Text(stringResource(Res.string.plan_clear_meal)) }, onClick = { menu = false; onClear() })
                }
            }
        }
        when (planned?.kind) {
            PlanBody.DISHES -> planned.dishes.forEachIndexed { i, dish ->
                NutriListRow(
                    headline = dish.name,
                    value = format.kcalWithUnit(dish.macros().kcal),
                    valueSupporting = format.withUnit(format.macro(dish.grams), format.units.gram),
                    onClick = { onDish(i) },
                )
            }
            PlanBody.TARGETS -> Text(
                stringResource(Res.string.plan_meal_targets, macrosText(planned.targets ?: Macros())),
                modifier = Modifier.fillMaxWidth().clickable(onClick = onTargets).padding(horizontal = 16.dp, vertical = 12.dp),
            )
            else -> Unit
        }
        Row(Modifier.padding(horizontal = 8.dp)) {
            if (planned?.kind != PlanBody.TARGETS) {
                TextButton(onClick = onAddFood) {
                    Icon(painterResource(Res.drawable.ic_add), contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.size(8.dp))
                    Text(stringResource(Res.string.plan_add_food))
                }
            }
            if (planned == null) TextButton(onClick = onTargets) { Text(stringResource(Res.string.plan_set_targets)) }
        }
        Spacer(Modifier.size(4.dp))
    }
}

/** Kcal and macro targets; every field optional, Clear empties them. */
@Composable
private fun TargetsDialog(title: String, initial: Macros?, onSave: (Macros?) -> Unit, onDismiss: () -> Unit) {
    val format = LocalFormatters.current
    fun text(v: Double?) = if (v == null) "" else format.numbers.decimal(v, 1, grouping = false)
    var kcal by rememberSaveable { mutableStateOf(text(initial?.kcal)) }
    var protein by rememberSaveable { mutableStateOf(text(initial?.protein)) }
    var fat by rememberSaveable { mutableStateOf(text(initial?.fat)) }
    var carbs by rememberSaveable { mutableStateOf(text(initial?.carbs)) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                NumberField(kcal, { kcal = it }, stringResource(Res.string.plan_field_kcal))
                NumberField(protein, { protein = it }, stringResource(Res.string.plan_field_protein))
                NumberField(fat, { fat = it }, stringResource(Res.string.plan_field_fat))
                NumberField(carbs, { carbs = it }, stringResource(Res.string.plan_field_carbs))
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val m = Macros(AmountParser.parse(kcal), AmountParser.parse(protein), AmountParser.parse(fat), AmountParser.parse(carbs))
                onSave(m.takeUnless { it.kcal == null && it.protein == null && it.fat == null && it.carbs == null })
            }) { Text(stringResource(Res.string.goals_save)) }
        },
        dismissButton = {
            Row {
                if (initial != null) TextButton(onClick = { onSave(null) }) { Text(stringResource(Res.string.plan_clear)) }
                TextButton(onClick = onDismiss) { Text(stringResource(Res.string.coach_cancel)) }
            }
        },
    )
}

@Composable
private fun NumberField(value: String, onChange: (String) -> Unit, label: String) {
    OutlinedTextField(
        value = value,
        onValueChange = { onChange(AmountParser.sanitize(it)) },
        label = { Text(label) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun GramsDialog(dish: PlanDish, onSave: (Double) -> Unit, onRemove: () -> Unit, onDismiss: () -> Unit) {
    val format = LocalFormatters.current
    var grams by rememberSaveable { mutableStateOf(format.numbers.decimal(dish.grams, 1, grouping = false)) }
    val value = AmountParser.parse(grams)?.takeIf { it > 0 && it <= PlanEdits.MAX_GRAMS }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(dish.name) },
        text = { NumberField(grams, { grams = it }, stringResource(Res.string.plan_field_grams)) },
        confirmButton = { TextButton(onClick = { value?.let(onSave) }, enabled = value != null) { Text(stringResource(Res.string.goals_save)) } },
        dismissButton = {
            Row {
                TextButton(onClick = onRemove) { Text(stringResource(Res.string.plan_remove_dish)) }
                TextButton(onClick = onDismiss) { Text(stringResource(Res.string.coach_cancel)) }
            }
        },
    )
}

/** "Copy Tuesday to…" (UX 3.10, MVP: other days of this plan, added to what they have). */
@Composable
private fun CopyDayDialog(body: PlanBody, from: Int, onCopy: (Set<Int>) -> Unit, onDismiss: () -> Unit) {
    val format = LocalFormatters.current
    var chosen by remember { mutableStateOf(emptySet<Int>()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(Res.string.plan_copy_day_title, format.dates.longDate(body.dateOf(from)))) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(stringResource(Res.string.plan_copy_day_note), style = MaterialTheme.typography.bodyMedium)
                body.days.filter { it.day != from }.forEach { d ->
                    val on = d.day in chosen
                    Row(
                        Modifier.fillMaxWidth()
                            .toggleable(value = on, role = Role.Checkbox) { chosen = if (on) chosen - d.day else chosen + d.day }
                            .heightIn(min = 48.dp).padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(checked = on, onCheckedChange = null)
                        val date = body.dateOf(d.day)
                        Text("${format.dates.weekdayLong(date)}, ${format.dates.longDate(date)}", Modifier.padding(start = 8.dp))
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { onCopy(chosen) }, enabled = chosen.isNotEmpty()) { Text(stringResource(Res.string.plan_copy)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(Res.string.coach_cancel)) } },
    )
}

/** Name, start date and number of days of a plan. */
@Composable
private fun PlanSettingsDialog(body: PlanBody, onSave: (String, LocalDate, Int) -> Unit, onDismiss: () -> Unit) {
    val format = LocalFormatters.current
    var name by rememberSaveable { mutableStateOf(body.name) }
    var startText by rememberSaveable { mutableStateOf(body.startDate) }
    var days by rememberSaveable { mutableIntStateOf(body.days.size) }
    var calendar by remember { mutableStateOf(false) }
    val start = LocalDate.parse(startText)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(Res.string.plan_settings)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it.take(PlanEdits.MAX_NAME) },
                    label = { Text(stringResource(Res.string.plan_name)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                TextButton(onClick = { calendar = true }) { Text(stringResource(Res.string.plan_start, format.dates.longDate(start))) }
                DaysStepper(days, onChange = { days = it })
            }
        },
        confirmButton = { TextButton(onClick = { onSave(name.trim(), start, days) }, enabled = name.isNotBlank()) { Text(stringResource(Res.string.goals_save)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(Res.string.coach_cancel)) } },
    )
    if (calendar) DayPickerDialog(start, onPick = { startText = it.toString(); calendar = false }, onDismiss = { calendar = false })
}
