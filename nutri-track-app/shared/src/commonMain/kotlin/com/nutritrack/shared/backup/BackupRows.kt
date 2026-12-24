// Serializable mirrors of the user tables for the backup file: one field per column, named like the column, so
// the JSON matches the schema. Written with the schema; when a column is added, add it here with a default and
// keep old backups readable (BackupFormat.VERSION documents each change).
@file:Suppress("PropertyName")

package com.nutritrack.shared.backup

import com.nutritrack.shared.app.FoodMode
import com.nutritrack.shared.app.KcalDisplay
import com.nutritrack.shared.db.App_state
import com.nutritrack.shared.db.Branded_serving
import com.nutritrack.shared.db.Cookware
import com.nutritrack.shared.db.Serving_weight
import com.nutritrack.shared.db.Template_apply
import com.nutritrack.shared.db.Daily_goal
import com.nutritrack.shared.db.Day_template
import com.nutritrack.shared.db.Day_template_item
import com.nutritrack.shared.db.Diary_entry
import com.nutritrack.shared.util.newUuid
import com.nutritrack.shared.db.Food
import com.nutritrack.shared.db.Food_barcode_user
import com.nutritrack.shared.db.Food_portion
import com.nutritrack.shared.db.Food_weigh_pref
import com.nutritrack.shared.db.Off_product
import com.nutritrack.shared.db.Recipe
import com.nutritrack.shared.db.Recipe_ingredient
import com.nutritrack.shared.db.Recipe_pending
import com.nutritrack.shared.db.Recipe_version
import com.nutritrack.shared.db.Saved_meal
import com.nutritrack.shared.db.Saved_meal_item
import com.nutritrack.shared.db.User_profile
import com.nutritrack.shared.db.User_yield
import kotlinx.serialization.Serializable

@Serializable
internal data class UserProfileRow(
    val id: Long,
    val lang: String? = null,
    val tz: String? = null,
    val display_unit: String,
    val tracking_mode: String,
    val lite_offered_at: Long? = null,
)

internal fun User_profile.toRow() = UserProfileRow(id, lang, tz, display_unit, tracking_mode, lite_offered_at)

internal fun UserProfileRow.toDb() = User_profile(id, lang, tz, display_unit, tracking_mode, lite_offered_at)

@Serializable
internal data class DailyGoalRow(
    val id: Long,
    val kcal: Double? = null,
    val macro_unit: String,
    val protein_g: Double? = null,
    val fat_g: Double? = null,
    val carbs_g: Double? = null,
    val protein_pct: Double? = null,
    val fat_pct: Double? = null,
    val carbs_pct: Double? = null,
    val set_by: String,
    val updated_at: Long,
)

internal fun Daily_goal.toRow(
    ) = DailyGoalRow(id, kcal, macro_unit, protein_g, fat_g, carbs_g, protein_pct, fat_pct, carbs_pct, set_by,
    updated_at,
)

internal fun DailyGoalRow.toDb(
    ) = Daily_goal(id, kcal, macro_unit, protein_g, fat_g, carbs_g, protein_pct, fat_pct, carbs_pct, set_by,
    updated_at,
)

/**
 * @param off_lookup_enabled format 1 only (the Open Food Facts lookup switch): read to derive the mode, never written
 * @param food_mode since format 2
 * @param dynamic_color, kcal_display optional (Settings, stage 3): absent in older files, which restore the defaults
 * @param reminder_skip_logged optional (reminders, stage 3); the reminders themselves are settings of this phone and
 *                             are not in the backup
 * @param direct_lookup, direct_notice_shown_at optional (S5-02): the Privacy switch for lookups in Open Food Facts
 *                             while our server is down, and its one-time notice; a file without them restores the
 *                             switch as on, its default
 */
@Serializable
internal data class AppStateRow(
    val id: Long,
    val onboarded_at: Long? = null,
    val goal_prompted_at: Long? = null,
    val off_notice_shown_at: Long? = null,
    val off_lookup_enabled: Long? = null,
    val food_mode: String? = null,
    val theme: String,
    val offsite_offered_at: Long? = null,
    val dynamic_color: Long? = null,
    val kcal_display: String? = null,
    val reminder_skip_logged: Long? = null,
    val direct_lookup: Long? = null,
    val direct_notice_shown_at: Long? = null,
)

internal fun App_state.toRow(
    ) = AppStateRow(id, onboarded_at, goal_prompted_at, off_notice_shown_at, null, food_mode, theme,
    offsite_offered_at, dynamic_color, kcal_display, reminder_skip_logged, direct_lookup, direct_notice_shown_at,
)

/**
 * A format 1 backup has no mode. Its lookup switch off meant "barcodes do not leave this phone", so it restores as
 * offline-only (the same rule as the database migration 1.sqm); everything else restores as online.
 */
internal fun AppStateRow.toDb(
    ) = App_state(
    id, onboarded_at, goal_prompted_at, off_notice_shown_at,
    food_mode?.let { FoodMode.fromDb(it).dbValue }
        ?: (if (off_lookup_enabled == 0L) FoodMode.OFFLINE_ONLY else FoodMode.ONLINE).dbValue,
    theme, offsite_offered_at, dynamic_color ?: 0L, kcal_display?.let { KcalDisplay.fromDb(it).dbValue } ?: KcalDisplay.EATEN.dbValue,
    reminder_skip_logged ?: 1L, if (direct_lookup == 0L) 0L else 1L, direct_notice_shown_at,
)

@Serializable
internal data class FoodWeighPrefRow(
    val food_id: Long,
    val weighed_as: String,
    val updated_at: Long,
)

internal fun Food_weigh_pref.toRow() = FoodWeighPrefRow(food_id, weighed_as, updated_at)

internal fun FoodWeighPrefRow.toDb() = Food_weigh_pref(food_id, weighed_as, updated_at)

@Serializable
internal data class DiaryEntryRow(
    val id: Long,
    val local_date: String,
    val meal: String,
    val food_id: Long? = null,
    val recipe_version_id: Long? = null,
    val saved_meal_id: Long? = null,
    val off_code: String? = null,
    val description: String,
    val grams: Double? = null,
    val servings: Double? = null,
    val kcal: Double? = null,
    val protein: Double? = null,
    val fat: Double? = null,
    val carbs: Double? = null,
    val source: String,
    val batch_id: Long,
    val created_at: Long,
    val deleted_at: Long? = null,
    // Schema 6 (S3-01): logged by dry/raw or cooked weight. Absent in older files (an ordinary entry); an older app
    // reading a newer file ignores them and keeps the entry with its snapshot.
    val weighed_as: String? = null,
    val other_grams: Double? = null,
    val yield_factor: Double? = null,
    val yield_source: String? = null,
    // Schema 7 (S3-01 part 2): 'g' or 'ml'. Absent in older files: filled from the food's basis unit on restore.
    val amount_unit: String? = null,
    // Schema 18 (S5-03): the entry's name on every phone, who changed it last (null: the user), and 1 when its values
    // were typed by hand. Absent in older files: such an entry gets a new uid when it is restored.
    val uid: String? = null,
    val author: String? = null,
    val edited: Long? = null,
    // Schema 19 (S5-03 part 2): the name shared by the entries one action wrote (a template applied, a copy).
    val batch_uid: String? = null,
    // Schema 21 (S5-03 part 4): the coach who made the entry in this diary; absent: the user.
    val added_by: String? = null,
)

internal fun Diary_entry.toRow(
    ) = DiaryEntryRow(id, local_date, meal, food_id, recipe_version_id, saved_meal_id, off_code, description, grams,
    servings, kcal, protein, fat, carbs, source, batch_id, created_at, deleted_at, weighed_as, other_grams,
    yield_factor, yield_source, amount_unit, uid, author, edited.takeIf { it != 0L }, batch_uid, added_by,
)

internal fun DiaryEntryRow.toDb(
    ) = Diary_entry(id, local_date, meal, food_id, recipe_version_id, saved_meal_id, off_code, description, grams,
    servings, kcal, protein, fat, carbs, source, batch_id, created_at, deleted_at, weighed_as, other_grams,
    yield_factor, yield_source, amount_unit, uid ?: newUuid(), author, edited ?: 0L, batch_uid, added_by,
)

/** The weight of one ml serving (schema 7), from the label or typed by the user. */
@Serializable
internal data class ServingWeightRow(
    val food_id: Long,
    val grams: Double,
    val source: String,
    val created_at: Long,
)

internal fun Serving_weight.toRow() = ServingWeightRow(food_id, grams, source, created_at)

internal fun ServingWeightRow.toDb() = Serving_weight(food_id, grams, source, created_at)

@Serializable
internal data class SavedMealRow(
    val id: Long,
    val name: String,
    val created_at: Long,
)

internal fun Saved_meal.toRow() = SavedMealRow(id, name, created_at)

internal fun SavedMealRow.toDb() = Saved_meal(id, name, created_at)

@Serializable
internal data class SavedMealItemRow(
    val id: Long,
    val saved_meal_id: Long,
    val food_id: Long? = null,
    val recipe_version_id: Long? = null,
    val off_code: String? = null,
    val grams: Double,
    val servings: Double? = null,
)

internal fun Saved_meal_item.toRow(
    ) = SavedMealItemRow(id, saved_meal_id, food_id, recipe_version_id, off_code, grams, servings,
)

internal fun SavedMealItemRow.toDb(
    ) = Saved_meal_item(id, saved_meal_id, food_id, recipe_version_id, off_code, grams, servings,
)

// Day templates (schema 19, backup format 4).
@Serializable
internal data class DayTemplateRow(
    val id: Long,
    val uid: String,
    val name: String,
    val description: String? = null,
    val created_at: Long,
    val updated_at: Long,
)

internal fun Day_template.toRow() = DayTemplateRow(id, uid, name, description, created_at, updated_at)

internal fun DayTemplateRow.toDb() = Day_template(id, uid, name, description, created_at, updated_at)

@Serializable
internal data class DayTemplateItemRow(
    val id: Long,
    val template_id: Long,
    val meal: String,
    val food_id: Long? = null,
    val recipe_version_id: Long? = null,
    val off_code: String? = null,
    val description: String,
    val grams: Double? = null,
    val servings: Double? = null,
    val kcal: Double? = null,
    val protein: Double? = null,
    val fat: Double? = null,
    val carbs: Double? = null,
    val source: String,
    val weighed_as: String? = null,
    val other_grams: Double? = null,
    val yield_factor: Double? = null,
    val yield_source: String? = null,
    val amount_unit: String? = null,
    val edited: Long = 0,
    val position: Long = 0,
)

internal fun Day_template_item.toRow() = DayTemplateItemRow(
    id, template_id, meal, food_id, recipe_version_id, off_code, description, grams, servings, kcal, protein, fat, carbs,
    source, weighed_as, other_grams, yield_factor, yield_source, amount_unit, edited, position,
)

internal fun DayTemplateItemRow.toDb() = Day_template_item(
    id, template_id, meal, food_id, recipe_version_id, off_code, description, grams, servings, kcal, protein, fat, carbs,
    source, weighed_as, other_grams, yield_factor, yield_source, amount_unit, edited, position,
)

@Serializable
internal data class TemplateApplyRow(
    val id: Long,
    val template_id: Long,
    val batch_uid: String,
    val applied_at: Long,
    val days: Long,
    val first_date: String,
    val last_date: String,
    val replaced: Long = 0,
    val removed_at: Long? = null,
)

internal fun Template_apply.toRow() =
    TemplateApplyRow(id, template_id, batch_uid, applied_at, days, first_date, last_date, replaced, removed_at)

internal fun TemplateApplyRow.toDb() =
    Template_apply(id, template_id, batch_uid, applied_at, days, first_date, last_date, replaced, removed_at)

@Serializable
internal data class CookwareRow(
    val id: Long,
    val name: String,
    val tare_g: Double,
    val created_at: Long,
    val deleted_at: Long? = null,
)

internal fun Cookware.toRow() = CookwareRow(id, name, tare_g, created_at, deleted_at)

internal fun CookwareRow.toDb() = Cookware(id, name, tare_g, created_at, deleted_at)

@Serializable
internal data class RecipeRow(
    val id: Long,
    val name: String,
    val created_at: Long,
    val archived_at: Long? = null,
)

internal fun Recipe.toRow() = RecipeRow(id, name, created_at, archived_at)

internal fun RecipeRow.toDb() = Recipe(id, name, created_at, archived_at)

@Serializable
internal data class RecipeVersionRow(
    val id: Long,
    val recipe_id: Long,
    val version_no: Long,
    val raw_total_g: Double? = null,
    val cooked_weight_g: Double? = null,
    val cookware_id: Long? = null,
    val gross_weight_g: Double? = null,
    val tare_g: Double? = null,
    val kcal_total: Double? = null,
    val protein_total: Double? = null,
    val fat_total: Double? = null,
    val carbs_total: Double? = null,
    val kcal_100g_cooked: Double? = null,
    val protein_100g_cooked: Double? = null,
    val fat_100g_cooked: Double? = null,
    val carbs_100g_cooked: Double? = null,
    val weight_only: Long,
    val status: String,
    val created_at: Long,
    val ready_at: Long? = null,
    /** Schema version 3. A nullable column: older backups simply do not have it, older apps ignore it. */
    val cooking_at: Long? = null,
)

internal fun Recipe_version.toRow(
    ) = RecipeVersionRow(id, recipe_id, version_no, raw_total_g, cooked_weight_g, cookware_id, gross_weight_g, tare_g,
    kcal_total, protein_total, fat_total, carbs_total, kcal_100g_cooked, protein_100g_cooked, fat_100g_cooked,
    carbs_100g_cooked, weight_only, status, created_at, ready_at, cooking_at,
)

internal fun RecipeVersionRow.toDb(
    ) = Recipe_version(id, recipe_id, version_no, raw_total_g, cooked_weight_g, cookware_id, gross_weight_g, tare_g,
    kcal_total, protein_total, fat_total, carbs_total, kcal_100g_cooked, protein_100g_cooked, fat_100g_cooked,
    carbs_100g_cooked, weight_only, status, created_at, ready_at, cooking_at,
)

@Serializable
internal data class RecipeIngredientRow(
    val id: Long,
    val recipe_version_id: Long,
    val food_id: Long,
    val raw_grams: Double,
)

internal fun Recipe_ingredient.toRow() = RecipeIngredientRow(id, recipe_version_id, food_id, raw_grams)

internal fun RecipeIngredientRow.toDb() = Recipe_ingredient(id, recipe_version_id, food_id, raw_grams)

@Serializable
internal data class UserYieldRow(
    val id: Long,
    val food_id: Long,
    val factor: Double,
    val source: String,
    val measured_at: Long,
    val recipe_version_id: Long? = null,
)

internal fun User_yield.toRow() = UserYieldRow(id, food_id, factor, source, measured_at, recipe_version_id)

internal fun UserYieldRow.toDb() = User_yield(id, food_id, factor, source, measured_at, recipe_version_id)

@Serializable
internal data class RecipePendingRow(
    val id: Long,
    val recipe_version_id: Long? = null,
    val cookware_id: Long? = null,
)

internal fun Recipe_pending.toRow() = RecipePendingRow(id, recipe_version_id, cookware_id)

internal fun RecipePendingRow.toDb() = Recipe_pending(id, recipe_version_id, cookware_id)

@Serializable
internal data class FoodBarcodeUserRow(
    val gtin: String,
    val food_id: Long,
    val user_confirmed: Long,
    val created_at: Long,
    val origin: String? = null,
)

internal fun Food_barcode_user.toRow() = FoodBarcodeUserRow(gtin, food_id, user_confirmed, created_at, origin)

internal fun FoodBarcodeUserRow.toDb() = Food_barcode_user(gtin, food_id, user_confirmed, created_at, origin)

@Serializable
internal data class FoodRow(
    val id: Long,
    val source: String,
    val source_ref: String,
    val name_en: String,
    val brand: String? = null,
    val search_name: String,
    val state: String,
    val cooking_method: String? = null,
    val basis_unit: String,
    val kcal_100g: Double? = null,
    val protein_100g: Double? = null,
    val fat_100g: Double? = null,
    val carbs_100g: Double? = null,
    val fiber_100g: Double? = null,
    val sugars_100g: Double? = null,
    val sodium_mg_100g: Double? = null,
    val water_100g: Double? = null,
    val energy_nutrient_id: Long? = null,
    val confidence: Long,
    val is_generic: Long,
    val energy_dense: Long,
    val superseded_by: Long? = null,
    val active: Long,
)

internal fun Food.toRow(
    ) = FoodRow(id, source, source_ref, name_en, brand, search_name, state, cooking_method, basis_unit, kcal_100g,
    protein_100g, fat_100g, carbs_100g, fiber_100g, sugars_100g, sodium_mg_100g, water_100g, energy_nutrient_id,
    confidence, is_generic, energy_dense, superseded_by, active,
)

internal fun FoodRow.toDb(
    ) = Food(id, source, source_ref, name_en, brand, search_name, state, cooking_method, basis_unit, kcal_100g,
    protein_100g, fat_100g, carbs_100g, fiber_100g, sugars_100g, sodium_mg_100g, water_100g, energy_nutrient_id,
    confidence, is_generic, energy_dense, superseded_by, active,
)

@Serializable
internal data class BrandedServingRow(
    val food_id: Long,
    val serving_size: Double? = null,
    val serving_unit: String? = null,
    val household_text: String? = null,
    val kcal: Double? = null,
    val protein: Double? = null,
    val fat: Double? = null,
    val carbs: Double? = null,
    val package_size: Double? = null,
)

internal fun Branded_serving.toRow(
    ) = BrandedServingRow(food_id, serving_size, serving_unit, household_text, kcal, protein, fat, carbs, package_size,
)

internal fun BrandedServingRow.toDb(
    ) = Branded_serving(food_id, serving_size, serving_unit, household_text, kcal, protein, fat, carbs, package_size,
)

@Serializable
internal data class FoodPortionRow(
    val id: Long,
    val food_id: Long,
    val description: String,
    val gram_weight: Double,
    val is_default: Long,
    val seq: Long? = null,
)

internal fun Food_portion.toRow() = FoodPortionRow(id, food_id, description, gram_weight, is_default, seq)

internal fun FoodPortionRow.toDb() = Food_portion(id, food_id, description, gram_weight, is_default, seq)

@Serializable
internal data class OffProductRow(
    val code: String,
    val product_name: String? = null,
    val brands: String? = null,
    val kcal_100g: Double,
    val protein_100g: Double? = null,
    val fat_100g: Double? = null,
    val carbs_100g: Double? = null,
    val fiber_100g: Double? = null,
    val sugars_100g: Double? = null,
    val sodium_mg_100g: Double? = null,
    val serving_size: String? = null,
    val serving_quantity: Double? = null,
    val countries_tags: String? = null,
    val last_modified_t: Long? = null,
    val origin: String,
    val package_quantity: Double? = null,
    val fetched_at: Long,
)

internal fun Off_product.toRow(
    ) = OffProductRow(code, product_name, brands, kcal_100g, protein_100g, fat_100g, carbs_100g, fiber_100g,
    sugars_100g, sodium_mg_100g, serving_size, serving_quantity, countries_tags, last_modified_t, origin,
    package_quantity, fetched_at,
)

internal fun OffProductRow.toDb(
    ) = Off_product(code, product_name, brands, kcal_100g, protein_100g, fat_100g, carbs_100g, fiber_100g, sugars_100g,
    sodium_mg_100g, serving_size, serving_quantity, countries_tags, last_modified_t, origin, package_quantity,
    fetched_at,
)
