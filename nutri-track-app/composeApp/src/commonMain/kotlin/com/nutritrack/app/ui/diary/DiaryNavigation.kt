package com.nutritrack.app.ui.diary

import com.nutritrack.app.ui.more.UpdateRequiredBanner
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.VerticalDivider
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.compose.composable
import androidx.navigation.compose.navigation
import androidx.navigation.toRoute
import com.nutritrack.app.core.LocalAppCore
import com.nutritrack.app.ui.addfood.AddFoodScreen
import com.nutritrack.app.ui.addfood.loggedAmount
import com.nutritrack.app.ui.navigation.DiaryGraph
import com.nutritrack.app.ui.navigation.leave
import com.nutritrack.app.ui.onboarding.FirstRun
import com.nutritrack.app.ui.onboarding.FirstRunCard
import com.nutritrack.app.ui.onboarding.LiteOfferCard
import com.nutritrack.app.ui.recipes.CookingBanner
import com.nutritrack.app.ui.scanner.ScannerScreen
import com.nutritrack.app.ui.format.LocalFormatters
import com.nutritrack.shared.diary.model.DiaryEntry
import com.nutritrack.shared.diary.model.DisplayUnit
import com.nutritrack.shared.diary.model.Meal
import kotlinx.datetime.LocalDate
import com.nutritrack.app.ui.recipes.MyYieldScreen
import kotlinx.serialization.Serializable
import com.nutritrack.app.ui.students.DiaryToStudents
import com.nutritrack.app.ui.students.ToStudentsRoute
import com.nutritrack.app.ui.students.ToStudentsSource

/** The first screen of the Diary tab. */
@Serializable
data object DiaryHome

/**
 * Add food for a diary day and meal. [epochDay]: days since 1970-01-01; [meal]: `Meal.name`.
 * [quickAdd]: open the quick-add sheet at once (the first-log card's "Just the calories").
 */
@Serializable
data class AddFood(val epochDay: Long, val meal: String, val quickAdd: Boolean = false)

/** My yields for one food (the amount sheet's Change): [foodId] is the uncooked food the factors belong to. */
@Serializable
data class MyYieldOf(val foodId: Long)

/** The barcode scanner, logging to a diary day and meal. [epochDay]: days since 1970-01-01; [meal]: `Meal.name`. */
@Serializable
data class Scanner(val epochDay: Long, val meal: String)

/**
 * Every screen of the Diary tab. [onSetGoal] opens the Goals screen (null while there is none: the "Set a goal"
 * line is then hidden). [onEnterCookedWeight] opens the cooked weight of the recipe that is cooking, from the
 * "cooking" banner (null: no banner).
 */
fun NavGraphBuilder.diaryGraph(
    navController: NavHostController,
    onSetGoal: (() -> Unit)? = null,
    onEnterCookedWeight: (() -> Unit)? = null,
) {
    navigation<DiaryGraph>(startDestination = DiaryHome) {
        composable<DiaryHome> { entry ->
            val app = LocalAppCore.current
            var selection by rememberSaveable { mutableIntStateOf(DiaryDay.FOLLOW_TODAY) }
            val today by rememberToday()
            var knownToday by remember { mutableStateOf<LocalDate?>(null) }
            LaunchedEffect(today) {
                selection = DiaryDay.afterTodayChanged(selection, knownToday, today)
                knownToday = today
            }
            // A day the Report tab asked for: show it, then forget the request.
            val requested by app.openDayRequest.collectAsState()
            LaunchedEffect(requested, today) {
                val day = requested
                if (day != null && today != null) {
                    selection = DiaryDay.select(day, today)
                    app.dayOpened()
                }
            }
            val date = DiaryDay.shown(selection, today)
            val currentToday = today
            val p2 by app.p2.collectAsState()
            if (date != null && currentToday != null) BoxWithConstraints {
                // A tablet (840 dp and wider, UX foundation 2.1 "expanded"): Add food stays open beside the day.
                val twoPane = DiaryPanes.twoPane(maxWidth)
                val pane = rememberAddFoodPane()
                val openAddFood = { meal: Meal, quick: Boolean ->
                    if (twoPane) pane.open(meal, quick) else navController.navigate(AddFood(date.epochDay().toLong(), meal.name, quick))
                }
                val openScanner = { meal: Meal -> navController.navigate(Scanner(date.epochDay().toLong(), meal.name)) }
                Row(Modifier.fillMaxSize()) {
                    Box(Modifier.weight(1f)) {
                        DayScreen(
                            date = date,
                            today = currentToday,
                            onDateChange = { selection = DiaryDay.select(it, currentToday) },
                            onAddFood = { openAddFood(it, false) },
                            onSetGoal = onSetGoal,
                            onScan = openScanner,
                            // A coach with a student who can be written to at all: the copies for students.
                            onToStudents = if (p2.coachActive && p2.students.isNotEmpty()) {
                                { what -> navController.navigate(ToStudentsSource.route(what)) }
                            } else {
                                null
                            },
                            header = { mealNow, goalFromPlan ->
                                UpdateRequiredBanner(PaddingValues(horizontal = 16.dp, vertical = 4.dp))
                                // A recipe that waits for its cooked weight: the way back to it, hours later.
                                if (onEnterCookedWeight != null) {
                                    CookingBanner(onEnterCookedWeight, Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
                                }
                                // The lite offer: claimed (shown once ever) when it is due; it stays until answered.
                                var liteOffer by rememberSaveable { mutableStateOf<Boolean?>(null) }
                                LaunchedEffect(currentToday) { if (liteOffer == null) liteOffer = app.io { this.liteOffer.claim() } }
                                if (liteOffer == true) {
                                    LiteOfferCard(
                                        onTry = { liteOffer = false; app.write({ this.liteOffer.accept() }) },
                                        onNoThanks = { liteOffer = false },
                                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                                    )
                                }
                                val stage = app.firstRun.stage?.let { FirstRun.card(it, goalFromPlan) }
                                if (stage != null) {
                                    val last by androidx.compose.runtime.produceState<Pair<DiaryEntry, DisplayUnit>?>(null, stage, currentToday) {
                                        value = app.io { diary.day(currentToday).lastOrNull()?.let { it to profiles.get().displayUnit } }
                                    }
                                    val format = LocalFormatters.current
                                    // "Oatmeal, dry · 60 g · 228 kcal"
                                    val lastLogged = last?.let { (e, unit) ->
                                        listOfNotNull(entryName(e), e.grams?.let { loggedAmount(it, e.servings, e.amountUnit, unit) }, format.kcalWithUnit(e.kcal))
                                            .joinToString(" · ")
                                    }
                                    FirstRunCard(
                                        stage = stage,
                                        lastLogged = lastLogged,
                                        onSearch = { openAddFood(mealNow, false) },
                                        onScan = { openScanner(mealNow) },
                                        onQuickAdd = { openAddFood(mealNow, true) },
                                        onSaveGoal = { kcal ->
                                            app.write({
                                                goals.setKcal(kcal.toDouble())
                                                appState.markGoalPrompted()
                                            })
                                        },
                                        onSkipGoal = { app.write({ appState.markGoalPrompted() }) },
                                        modifier = Modifier.padding(horizontal = 16.dp),
                                    )
                                }
                            },
                        )
                    }
                    if (twoPane) {
                        VerticalDivider()
                        Box(Modifier.weight(1f)) {
                            AddFoodPane(
                                pane = pane,
                                date = date,
                                onScan = openScanner,
                                onOpenYield = { foodId -> navController.navigate(MyYieldOf(foodId)) },
                            )
                        }
                    }
                }
            }
        }
        composable<AddFood> { entry ->
            val route = entry.toRoute<AddFood>()
            AddFoodScreen(
                date = epochDayToDate(route.epochDay),
                initialMeal = Meal.valueOf(route.meal),
                openQuickAdd = route.quickAdd,
                onDone = { navController.leave(entry) },
                onScan = { meal -> navController.navigate(Scanner(route.epochDay, meal.name)) },
                onOpenYield = { foodId -> navController.navigate(MyYieldOf(foodId)) },
            )
        }
        composable<DiaryToStudents> { entry ->
            ToStudentsRoute(ToStudentsSource.of(entry.toRoute<DiaryToStudents>()), onlyStudent = null, onDone = { navController.leave(entry) })
        }
        composable<MyYieldOf> { entry ->
            MyYieldScreen(
                foodId = entry.toRoute<MyYieldOf>().foodId,
                onBack = { navController.leave(entry) },
            )
        }
        composable<Scanner> { entry ->
            val route = entry.toRoute<Scanner>()
            ScannerScreen(
                date = epochDayToDate(route.epochDay),
                initialMeal = Meal.valueOf(route.meal),
                onClose = { navController.leave(entry) },
            )
        }
    }
}
