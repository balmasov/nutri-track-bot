package com.nutritrack.shared.recipe

import com.nutritrack.shared.diary.DiaryService
import com.nutritrack.shared.diary.model.Meal
import com.nutritrack.shared.food.rawcooked.RawCookedService
import com.nutritrack.shared.food.rawcooked.YieldRepository
import kotlinx.datetime.LocalDate
import kotlin.time.Clock

/**
 * Batch recipes: a recipe is cooked in versions. A new recipe, "Edit" and "Cook again" each build one new version
 * (draft → cooking → ready); a ready version is never changed, so diary entries that point at it keep their
 * meaning. There is at most one unfinished version at a time. Starting another while one exists throws
 * [UnfinishedRecipeException] unless the caller passes `discardUnfinished = true` after the user confirmed
 * (UX 8.2 F: no silent data loss); [current] tells the UI beforehand.
 */
class RecipeService(
    private val repository: RecipeRepository,
    private val diary: DiaryService,
    private val rawCooked: RawCookedService,
    private val yields: YieldRepository,
    private val clock: Clock,
) {
    /** What comes after the ingredients are done. */
    enum class Next {
        /** No ingredients: a weight-only recipe needs the raw weight first. */
        RAW_WEIGHT,

        /** Choose the cookware (or none), then the cooked weight. */
        COOKWARE,
    }

    /** A portion about to be logged: cooked grams of a version (and the raw-equivalent grams if given so). */
    data class Portion(val version: RecipeVersion, val cookedGrams: Double, val rawGrams: Double?)

    // --- building a version -------------------------------------------------------------------------------

    /** New recipe: a draft version 1 that the user adds ingredients to. */
    fun start(name: String, discardUnfinished: Boolean = false): RecipeVersion {
        require(name.isNotBlank() && name.length <= NAME_MAX) { "Recipe name must be 1..$NAME_MAX characters" }
        return repository.transaction {
            dropUnfinished(discardUnfinished)
            val recipeId = repository.createRecipe(name.trim())
            val versionId = repository.createVersion(recipeId, VersionStatus.DRAFT)
            repository.setPending(versionId, null)
            repository.version(versionId) ?: throw IllegalStateException("Version $versionId was not created")
        }
    }

    /** Edit: a new draft version with the latest version's ingredients (the cooked weight is entered again). */
    fun edit(recipeId: Long, discardUnfinished: Boolean = false): RecipeVersion? =
        newVersionFrom(recipeId, VersionStatus.DRAFT, discardUnfinished)

    /**
     * Cook again: a new version with the latest version's ingredients, waiting for the cooked weight (in the same
     * cookware as last time). A weight-only recipe asks for the raw weight first.
     */
    fun cookAgain(recipeId: Long, discardUnfinished: Boolean = false): RecipeVersion? =
        newVersionFrom(recipeId, VersionStatus.COOKING, discardUnfinished)

    private fun newVersionFrom(recipeId: Long, status: VersionStatus, discard: Boolean): RecipeVersion? = repository.transaction {
        val from = repository.latestReady(recipeId) ?: return@transaction null
        dropUnfinished(discard)
        val versionId = repository.createVersion(recipeId, if (from.weightOnly) VersionStatus.DRAFT else status)
        repository.copyIngredients(from.id, versionId)
        val cookware = from.cookwareId?.takeIf { repository.cookware(it) != null }
        repository.setPending(versionId, cookware)
        repository.version(versionId)
    }

    /** The unfinished version in progress. */
    fun current(): RecipeVersion? =
        repository.pending()?.versionId?.let(repository::version)?.takeIf { !it.ready }

    fun currentCookware(): Long? = repository.pending()?.cookwareId

    fun ingredients(versionId: Long): List<RecipeIngredient> = repository.ingredients(versionId)

    fun addIngredient(foodId: Long, grams: Double): RecipeIngredient? {
        val v = current() ?: return null
        val id = repository.addIngredient(v.id, foodId, grams)
        return repository.ingredient(v.id, id)
    }

    /** Changes an ingredient's amount by [deltaGrams] (at least 1 g remains). */
    fun adjustIngredient(ingredientId: Long, deltaGrams: Double): RecipeIngredient? {
        val v = current() ?: return null
        val i = repository.ingredient(v.id, ingredientId) ?: return null
        repository.updateIngredient(v.id, i.id, i.foodId, maxOf(1.0, i.grams + deltaGrams))
        return repository.ingredient(v.id, i.id)
    }

    /** Sets the amount of an ingredient of the unfinished version (at least 1 g). */
    fun setIngredientGrams(ingredientId: Long, grams: Double): RecipeIngredient? {
        val v = current() ?: return null
        val i = repository.ingredient(v.id, ingredientId) ?: return null
        repository.updateIngredient(v.id, i.id, i.foodId, maxOf(1.0, grams))
        return repository.ingredient(v.id, i.id)
    }

    /** Switches an ingredient between the raw (dry) and the cooked variant of its food, same amount. */
    fun switchState(ingredientId: Long): RecipeIngredient? {
        val v = current() ?: return null
        val i = repository.ingredient(v.id, ingredientId) ?: return null
        val variants = rawCooked.variants(i.foodId) ?: return null
        val other = if (variants.rawFoodId == i.foodId) variants.cookedFoodId else variants.rawFoodId
        repository.updateIngredient(v.id, i.id, other, i.grams)
        return repository.ingredient(v.id, i.id)
    }

    /** Whether the ingredient's food has a raw/cooked counterpart to switch to. */
    fun canSwitchState(foodId: Long): Boolean = rawCooked.variants(foodId) != null

    fun removeIngredient(ingredientId: Long) {
        current()?.let { repository.deleteIngredient(it.id, ingredientId) }
    }

    /** "Done" with the ingredients. */
    fun finishIngredients(): Next? {
        val v = current() ?: return null
        if (repository.ingredients(v.id).isEmpty()) return Next.RAW_WEIGHT
        repository.setStatus(v.id, VersionStatus.COOKING)
        return Next.COOKWARE
    }

    /** Raw weight of a weight-only version (no ingredients). */
    fun setRawWeight(rawGrams: Double): RecipeVersion? {
        val v = current() ?: return null
        repository.setRawTotal(v.id, rawGrams)
        repository.setStatus(v.id, VersionStatus.COOKING)
        return repository.version(v.id)
    }

    /** The cookware the cooked dish is weighed in; null: the user enters the net weight. */
    fun chooseCookware(cookwareId: Long?) {
        val v = current() ?: return
        repository.setPending(v.id, cookwareId?.let(repository::cookware)?.id)
    }

    /**
     * The weight on the scale: gross (dish in the chosen cookware, tare subtracted) or net when no cookware is
     * chosen. Computes the version's totals and values per 100 g cooked and marks it ready; a single-ingredient
     * recipe also records the measured yield of that food.
     *
     * @throws IllegalArgumentException when the weight is not more than the cookware's tare
     */
    fun finishCooking(scaleGrams: Double, ignoreCookware: Boolean = false): RecipeVersion? {
        val v = current() ?: return null
        val cookware = if (ignoreCookware) null else currentCookware()?.let(repository::cookware)
        val tare = cookware?.tareGrams
        val cooked = RecipeMath.cookedWeight(scaleGrams, tare)
        val ingredients = repository.ingredients(v.id).map(RecipeIngredient::weighed)
        val gross = if (cookware != null) scaleGrams else null
        return repository.transaction {
            if (ingredients.isEmpty()) {
                val rawTotal = v.rawTotalGrams ?: throw IllegalStateException("Weight-only version ${v.id} has no raw weight")
                repository.markReady(v.id, rawTotal, cooked, cookware?.id, gross, tare, null, null, true)
            } else {
                val totals = RecipeMath.totals(ingredients)
                val rawTotal = RecipeMath.rawTotal(ingredients)
                repository.markReady(v.id, rawTotal ?: cooked, cooked, cookware?.id, gross, tare, totals,
                    RecipeMath.per100Cooked(totals, cooked), false)
                RecipeMath.singleFood(ingredients)?.let { single ->
                    yields.saveMeasured(single.foodId, RecipeMath.yield(cooked, single.grams), clock.now(), v.id)
                }
            }
            repository.setPending(null, null)
            repository.version(v.id)
        }
    }

    /** Cancel: drops the unfinished version (and a new recipe that has no other version). */
    fun cancel() {
        repository.transaction {
            dropUnfinished(discard = true)
            repository.setPending(null, null)
        }
    }

    private fun dropUnfinished(discard: Boolean) {
        val unfinished = repository.unfinished()
        if (unfinished.isNotEmpty() && !discard) {
            throw UnfinishedRecipeException(current() ?: unfinished.first())
        }
        for (v in unfinished) {
            repository.deleteVersion(v.id)
            if (!repository.hasVersions(v.recipeId)) repository.deleteRecipe(v.recipeId)
        }
    }

    // --- recipes ------------------------------------------------------------------------------------------

    fun recipes(): List<ListedRecipe> = repository.activeRecipes()

    fun recipe(recipeId: Long): Recipe? = repository.recipe(recipeId)

    fun latest(recipeId: Long): RecipeVersion? = repository.latestReady(recipeId)

    /** Every version of a recipe (ready ones and the unfinished one), newest first. */
    fun versions(recipeId: Long): List<RecipeVersion> = repository.versions(recipeId)

    fun version(versionId: Long): RecipeVersion? = repository.version(versionId)

    fun archive(recipeId: Long) = repository.archive(recipeId)

    /**
     * The yield factor a ready single-ingredient version saved for its food ("Saved your factor" after cooking),
     * or null when the version saved none.
     */
    fun savedYield(versionId: Long): SavedYield? = repository.savedYield(versionId)

    // --- logging portions ---------------------------------------------------------------------------------

    /** Logs a portion of a version that has calories to [date] (today when not given). */
    fun log(portion: Portion, meal: Meal, date: LocalDate = diary.today()): DiaryService.Logged =
        diary.logRecipe(portion.version, portion.cookedGrams, meal, date)

    // --- cookware -----------------------------------------------------------------------------------------

    fun cookware(): List<Cookware> = repository.cookware()

    fun cookware(cookwareId: Long): Cookware? = repository.cookware(cookwareId)

    fun addCookware(name: String, tareGrams: Double): Long {
        require(name.isNotBlank()) { "Cookware needs a name" }
        require(tareGrams >= 0) { "Tare must not be negative: $tareGrams" }
        return repository.addCookware(name.trim(), tareGrams)
    }

    /** Removes a pot from the list; ready versions weighed in it keep their tare. */
    fun deleteCookware(cookwareId: Long) = repository.deleteCookware(cookwareId)

    /** Renames a pot or corrects its tare; ready versions keep the tare they were weighed with. */
    fun updateCookware(cookwareId: Long, name: String, tareGrams: Double): Cookware? {
        require(name.isNotBlank()) { "Cookware needs a name" }
        require(tareGrams >= 0) { "Tare must not be negative: $tareGrams" }
        repository.updateCookware(cookwareId, name.trim(), tareGrams)
        return repository.cookware(cookwareId)
    }

    companion object {
        const val NAME_MAX = 64

        fun cooked(v: RecipeVersion, cookedGrams: Double) = Portion(v, cookedGrams, null)

        /** [rawGrams] "as raw": the same share of the pot as the original bot's raw → cooked answer. */
        fun raw(v: RecipeVersion, rawGrams: Double): Portion {
            val rawTotal = v.rawTotalGrams ?: throw IllegalArgumentException("Version ${v.id} has no raw weight")
            val cookedWeight = v.cookedWeightGrams ?: throw IllegalArgumentException("Version ${v.id} has no cooked weight")
            return Portion(v, RecipeMath.cookedGramsForRaw(rawGrams, rawTotal, cookedWeight), rawGrams)
        }

        fun fraction(v: RecipeVersion, fraction: Double): Portion {
            val cookedWeight = v.cookedWeightGrams ?: throw IllegalArgumentException("Version ${v.id} has no cooked weight")
            return Portion(v, RecipeMath.fractionGrams(fraction, cookedWeight), null)
        }
    }
}

/** An unfinished version exists; ask the user, then retry with `discardUnfinished = true`. */
class UnfinishedRecipeException(val unfinished: RecipeVersion) :
    IllegalStateException("Recipe '${unfinished.recipeName}' v${unfinished.versionNo} is not finished")
