package com.nutritrack.app.ui.diary

import androidx.compose.runtime.Composable
import com.nutritrack.app.resources.Res
import com.nutritrack.app.resources.diary_add_to_breakfast
import com.nutritrack.app.resources.diary_add_to_dinner
import com.nutritrack.app.resources.diary_add_to_lunch
import com.nutritrack.app.resources.diary_add_to_snack
import com.nutritrack.app.resources.diary_quick_add_name
import com.nutritrack.app.resources.meal_breakfast
import com.nutritrack.app.resources.meal_dinner
import com.nutritrack.app.resources.meal_lunch
import com.nutritrack.app.resources.meal_snack
import com.nutritrack.app.resources.nutrients_line
import com.nutritrack.app.resources.source_fdc_branded
import com.nutritrack.app.resources.source_fdc_foundation
import com.nutritrack.app.resources.source_fdc_fndds
import com.nutritrack.app.resources.source_fdc_sr_legacy
import com.nutritrack.app.resources.source_off
import com.nutritrack.app.resources.source_user
import com.nutritrack.app.resources.state_cooked
import com.nutritrack.app.resources.state_dry
import com.nutritrack.app.resources.state_raw
import com.nutritrack.app.ui.format.Formatters
import com.nutritrack.shared.diary.DiaryService
import com.nutritrack.shared.diary.model.DiaryEntry
import com.nutritrack.shared.diary.model.Meal
import com.nutritrack.shared.food.model.FoodSource
import com.nutritrack.shared.food.model.Nutrients
import com.nutritrack.shared.food.model.PrepState
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

/** Display texts for diary values that are shared by the diary, add food and the sheets. */
internal object DiaryTexts {
    fun mealName(meal: Meal): StringResource = when (meal) {
        Meal.BREAKFAST -> Res.string.meal_breakfast
        Meal.LUNCH -> Res.string.meal_lunch
        Meal.DINNER -> Res.string.meal_dinner
        Meal.SNACK -> Res.string.meal_snack
    }

    fun addToMeal(meal: Meal): StringResource = when (meal) {
        Meal.BREAKFAST -> Res.string.diary_add_to_breakfast
        Meal.LUNCH -> Res.string.diary_add_to_lunch
        Meal.DINNER -> Res.string.diary_add_to_dinner
        Meal.SNACK -> Res.string.diary_add_to_snack
    }

    /** The chip on a search result; null for foods without a raw or cooked state (UX 3.2). */
    fun stateChip(state: PrepState): StringResource? = when (state) {
        PrepState.RAW -> Res.string.state_raw
        PrepState.DRY -> Res.string.state_dry
        PrepState.COOKED -> Res.string.state_cooked
        else -> null
    }

    fun source(source: FoodSource): StringResource = when (source) {
        FoodSource.FDC_FOUNDATION -> Res.string.source_fdc_foundation
        FoodSource.FDC_SR_LEGACY -> Res.string.source_fdc_sr_legacy
        FoodSource.FDC_FNDDS -> Res.string.source_fdc_fndds
        FoodSource.FDC_BRANDED -> Res.string.source_fdc_branded
        FoodSource.OFF -> Res.string.source_off
        else -> Res.string.source_user
    }
}

/** The name of an entry as the diary shows it: the stored description, translated for a quick add. */
@Composable
internal fun entryName(entry: DiaryEntry): String =
    if (entry.quickAdd && entry.description == DiaryService.QUICK_ADD_DESCRIPTION) {
        stringResource(Res.string.diary_quick_add_name)
    } else {
        entry.description
    }

/** "256 kcal · P 5 g · F 0.5 g · C 56 g"; unknown values are "–". */
@Composable
internal fun nutrientsLine(format: Formatters, n: Nutrients): String = stringResource(
    Res.string.nutrients_line,
    format.kcalWithUnit(n.kcal),
    format.macroWithUnit(n.protein),
    format.macroWithUnit(n.fat),
    format.macroWithUnit(n.carbs),
)
