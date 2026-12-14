package com.nutritrack.shared.recipe

import com.nutritrack.shared.data.toLong
import com.nutritrack.shared.db.NutriDatabase
import com.nutritrack.shared.food.model.Nutrients
import com.nutritrack.shared.food.model.PrepState
import kotlin.time.Clock
import kotlin.time.Instant

/** Recipes, their versions and ingredients, the unfinished version in progress, and cookware. */
class RecipeRepository(private val db: NutriDatabase, private val clock: Clock) {
    private val q get() = db.recipeQueries
    private fun now(): Long = clock.now().toEpochMilliseconds()

    /** The version being built and the cookware chosen for it. */
    data class Pending(val versionId: Long?, val cookwareId: Long?)

    fun <T> transaction(body: () -> T): T = db.transactionWithResult { body() }

    // --- recipes ------------------------------------------------------------------------------------------

    fun createRecipe(name: String): Long = db.transactionWithResult {
        q.insertRecipe(name, now())
        lastId()
    }

    fun recipe(recipeId: Long): Recipe? = q.recipeById(recipeId).executeAsOneOrNull()
        ?.let { Recipe(it.id, it.name, it.archived_at != null) }

    fun activeRecipes(): List<ListedRecipe> = q.activeRecipes(::version).executeAsList()
        .map { ListedRecipe(Recipe(it.recipeId, it.recipeName, false), it) }

    fun archive(recipeId: Long) {
        q.archiveRecipe(now(), recipeId)
    }

    fun deleteRecipe(recipeId: Long) {
        q.deleteRecipe(recipeId)
    }

    fun hasVersions(recipeId: Long): Boolean = q.countVersions(recipeId).executeAsOne() > 0

    // --- versions -----------------------------------------------------------------------------------------

    /** A new version; one that starts as "cooking" (Cook again) is cooking from now. */
    fun createVersion(recipeId: Long, status: VersionStatus): Long = db.transactionWithResult {
        val now = now()
        q.insertVersion(recipeId, status.dbValue, now, now.takeIf { status == VersionStatus.COOKING })
        lastId()
    }

    fun version(versionId: Long): RecipeVersion? = q.versionById(versionId, ::version).executeAsOneOrNull()

    fun latestReady(recipeId: Long): RecipeVersion? = q.latestReady(recipeId, ::version).executeAsOneOrNull()

    fun versions(recipeId: Long): List<RecipeVersion> = q.versions(recipeId, ::version).executeAsList()

    fun savedYield(versionId: Long): SavedYield? = q.yieldOfVersion(versionId).executeAsOneOrNull()?.let {
        SavedYield(it.food_id, it.factor, Instant.fromEpochMilliseconds(it.measured_at))
    }

    fun unfinished(): List<RecipeVersion> = q.unfinishedVersions(::version).executeAsList()

    fun deleteVersion(versionId: Long) {
        q.deleteVersion(versionId)
    }

    /** Moves an unfinished version on; "cooking" also records since when it waits for its cooked weight. */
    fun setStatus(versionId: Long, status: VersionStatus) {
        if (status == VersionStatus.COOKING) q.startCooking(now(), versionId) else q.setStatus(status.dbValue, versionId)
    }

    fun setRawTotal(versionId: Long, rawGrams: Double) {
        q.setRawTotal(rawGrams, versionId)
    }

    fun markReady(
        versionId: Long, rawTotal: Double, cooked: Double, cookwareId: Long?, gross: Double?, tare: Double?,
        totals: Nutrients?, per100: Nutrients?, weightOnly: Boolean,
    ) {
        q.markReady(
            rawTotal, cooked, cookwareId, gross, tare, totals?.kcal, totals?.protein, totals?.fat, totals?.carbs,
            per100?.kcal, per100?.protein, per100?.fat, per100?.carbs, weightOnly.toLong(), now(), versionId,
        )
    }

    // --- ingredients --------------------------------------------------------------------------------------

    fun ingredients(versionId: Long): List<RecipeIngredient> = q.ingredients(versionId, ::ingredient).executeAsList()

    fun ingredient(versionId: Long, ingredientId: Long): RecipeIngredient? =
        q.ingredient(versionId, ingredientId, ::ingredient).executeAsOneOrNull()

    fun addIngredient(versionId: Long, foodId: Long, grams: Double): Long = db.transactionWithResult {
        q.insertIngredient(versionId, foodId, grams)
        lastId()
    }

    fun copyIngredients(fromVersionId: Long, toVersionId: Long) {
        q.copyIngredients(toVersionId, fromVersionId)
    }

    fun updateIngredient(versionId: Long, ingredientId: Long, foodId: Long, grams: Double) {
        q.updateIngredient(foodId, grams, versionId, ingredientId)
    }

    fun deleteIngredient(versionId: Long, ingredientId: Long) {
        q.deleteIngredient(versionId, ingredientId)
    }

    // --- pending ------------------------------------------------------------------------------------------

    fun pending(): Pending? = q.pending().executeAsOneOrNull()?.let { Pending(it.recipe_version_id, it.cookware_id) }

    fun setPending(versionId: Long?, cookwareId: Long?) {
        q.setPending(versionId, cookwareId)
    }

    // --- cookware -----------------------------------------------------------------------------------------

    fun cookware(): List<Cookware> = q.cookwareList().executeAsList().map { Cookware(it.id, it.name, it.tare_g) }

    fun cookware(cookwareId: Long): Cookware? =
        q.cookwareById(cookwareId).executeAsOneOrNull()?.let { Cookware(it.id, it.name, it.tare_g) }

    fun addCookware(name: String, tareGrams: Double): Long = db.transactionWithResult {
        q.insertCookware(name, tareGrams, now())
        lastId()
    }

    fun deleteCookware(cookwareId: Long) {
        q.deleteCookware(now(), cookwareId)
    }

    fun updateCookware(cookwareId: Long, name: String, tareGrams: Double) {
        q.updateCookware(name, tareGrams, cookwareId)
    }

    private fun lastId(): Long = db.diaryQueries.lastInsertId().executeAsOne()

    private companion object {
        @Suppress("LongParameterList")
        fun version(
            id: Long, recipeId: Long, versionNo: Long, rawTotal: Double?, cooked: Double?, cookwareId: Long?,
            gross: Double?, tare: Double?, kcalTotal: Double?, proteinTotal: Double?, fatTotal: Double?,
            carbsTotal: Double?, kcal100: Double?, protein100: Double?, fat100: Double?, carbs100: Double?,
            weightOnly: Long, status: String, createdAt: Long, readyAt: Long?, cookingAt: Long?, recipeName: String,
        ): RecipeVersion {
            val weightOnlyVersion = weightOnly != 0L
            val ready = VersionStatus.fromDb(status) == VersionStatus.READY
            val totals = if (ready && !weightOnlyVersion) Nutrients(kcalTotal, proteinTotal, fatTotal, carbsTotal) else null
            val per100 = if (ready && !weightOnlyVersion) Nutrients(kcal100, protein100, fat100, carbs100) else null
            return RecipeVersion(id, recipeId, recipeName, versionNo.toInt(), rawTotal, cooked, cookwareId, gross, tare,
                totals, per100, weightOnlyVersion, VersionStatus.fromDb(status), Instant.fromEpochMilliseconds(createdAt),
                cookingAt?.let(Instant::fromEpochMilliseconds), readyAt?.let(Instant::fromEpochMilliseconds))
        }

        fun ingredient(
            id: Long, versionId: Long, foodId: Long, grams: Double, name: String, state: String, kcal: Double?,
            protein: Double?, fat: Double?, carbs: Double?,
        ) = RecipeIngredient(id, versionId, foodId, grams, name, PrepState.fromDb(state), Nutrients(kcal, protein, fat, carbs))
    }
}
