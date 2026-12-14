package com.nutritrack.shared.diary

import com.nutritrack.shared.data.FoodRepository
import com.nutritrack.shared.diary.input.ParsedInput
import com.nutritrack.shared.diary.model.DayTotal
import com.nutritrack.shared.diary.model.DiaryEntry
import com.nutritrack.shared.diary.model.Meal
import com.nutritrack.shared.diary.model.NewEntry
import com.nutritrack.shared.diary.model.RepeatCandidate
import com.nutritrack.shared.diary.model.SavedMeal
import com.nutritrack.shared.diary.model.SavedMealItem
import com.nutritrack.shared.diary.profile.ProfileRepository
import com.nutritrack.shared.food.model.FoodItem
import com.nutritrack.shared.food.model.FoodSource
import com.nutritrack.shared.food.model.Nutrients
import com.nutritrack.shared.food.product.Product
import com.nutritrack.shared.food.product.ProductCatalog
import com.nutritrack.shared.food.product.ProductRef
import com.nutritrack.shared.recipe.RecipeMath
import com.nutritrack.shared.recipe.RecipeRepository
import com.nutritrack.shared.recipe.RecipeVersion
import com.nutritrack.shared.util.round1
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes

/**
 * Diary operations. Every entry snapshots kcal/macros when it is logged (from the food's current values); copies
 * keep the snapshot of the copied entry; edits of the amount scale the snapshot, so later changes of a food never
 * rewrite history.
 */
class DiaryService(
    private val repository: DiaryRepository,
    private val foods: FoodRepository,
    private val recipes: RecipeRepository,
    private val catalog: ProductCatalog,
    private val profiles: ProfileRepository,
    val clock: Clock,
) {
    /** What one logging action produced (one confirmation, one Undo). */
    data class Logged(val batchId: Long, val date: LocalDate, val entries: List<DiaryEntry>)

    fun today(): LocalDate = profiles.get().today(clock)

    /**
     * Time left until the user's next day starts: the next local midnight in the profile's zone (or the first moment
     * of that day, where a daylight saving change skips midnight).
     */
    fun untilNextDay(): Duration {
        val zone = profiles.get().zone
        val now = clock.now()
        val tomorrow = now.toLocalDateTime(zone).date.plus(1, DateTimeUnit.DAY)
        return tomorrow.atStartOfDayIn(zone) - now
    }

    /**
     * [today], and the new one each time a day starts while this is collected, so a screen left open over midnight
     * moves on. Database work: collect it off the main thread. A change of the zone shows at the next midnight or
     * when the collection starts again (the app comes back to the foreground).
     */
    fun todays(): Flow<LocalDate> = flow {
        while (true) {
            emit(today())
            delay(untilNextDay())
        }
    }.distinctUntilChanged()

    fun defaultMeal(): Meal = profiles.get().defaultMeal(clock)

    fun logFood(foodId: Long, grams: Double, meal: Meal, date: LocalDate = today()): Logged {
        val food = foods.findById(foodId) ?: throw IllegalArgumentException("No food $foodId")
        return log(date, listOf(foodEntry(food, grams, meal, null)))
    }

    /**
     * Logs a product (a food, a user product or an Open Food Facts product): [servings] label servings with the
     * stored per-serving values, or [grams] with the per-100 values when [servings] is null.
     */
    fun logProduct(product: Product, grams: Double?, servings: Double?, meal: Meal, date: LocalDate = today()): Logged =
        log(date, listOf(productEntry(product, grams, servings, meal, null)))

    /** Logs [cookedGrams] of a ready recipe version; the snapshot is that version's share of the pot. */
    fun logRecipe(version: RecipeVersion, cookedGrams: Double, meal: Meal, date: LocalDate = today()): Logged =
        log(date, listOf(recipeEntry(version, cookedGrams, meal, null)))

    /** Logs an entry whose snapshot was computed by the caller (e.g. a cooked food logged by its raw weight). */
    fun logEntry(entry: NewEntry, date: LocalDate = today()): Logged = log(date, listOf(entry))

    fun logQuickAdd(quickAdd: ParsedInput.QuickAdd, meal: Meal, date: LocalDate = today()): Logged {
        val nutrients = Nutrients(quickAdd.kcal, quickAdd.protein, quickAdd.fat, quickAdd.carbs)
        return log(date, listOf(NewEntry(meal, null, null, null, QUICK_ADD_DESCRIPTION, null, nutrients, FoodSource.USER.dbValue)))
    }

    /** Logs the food and amount of an earlier entry again on [date] (a quick add: its snapshot). */
    fun repeat(entryId: Long, meal: Meal, date: LocalDate = today()): Logged? {
        val entry = repository.find(entryId) ?: return null
        val grams = entry.grams
        if (entry.recipeVersionId != null && grams != null) {
            latestOf(entry.recipeVersionId)?.let { return log(date, listOf(recipeEntry(it, grams, meal, null))) }
        }
        val product = productOf(entry.foodId, entry.offCode)
        if (product != null && grams != null) {
            return log(date, listOf(productEntry(product, grams, entry.servings, meal, null)))
        }
        return copyEntries(listOf(entry), meal, date)
    }

    /** Copies a meal (or the whole day when [meal] is null) of [from] to today. */
    fun copyToToday(from: LocalDate, meal: Meal?, toMeal: Meal?): Logged? {
        val entries = repository.day(from).filter { meal == null || it.meal == meal }
        return if (entries.isEmpty()) null else copyEntries(entries, toMeal)
    }

    private fun copyEntries(entries: List<DiaryEntry>, toMeal: Meal?, date: LocalDate = today()): Logged {
        return repository.transaction {
            val batch = repository.nextBatchId()
            repository.copy(entries, date, toMeal, batch)
            Logged(batch, date, repository.batch(batch))
        }
    }

    fun logSavedMeal(savedMealId: Long, meal: Meal): Logged? {
        val entries = ArrayList<NewEntry>()
        for (item in repository.savedMealItems(savedMealId)) {
            if (item.foodId != null || item.offCode != null) {
                productOf(item.foodId, item.offCode)?.let { entries.add(productEntry(it, item.grams, item.servings, meal, savedMealId)) }
            } else if (item.recipeVersionId != null) {
                latestOf(item.recipeVersionId)?.let { entries.add(recipeEntry(it, item.grams, meal, savedMealId)) }
            }
        }
        return if (entries.isEmpty()) null else log(today(), entries)
    }

    /** Saves the food entries of a day's meal under a name; returns the number of items (0: nothing saved). */
    fun saveMeal(date: LocalDate, meal: Meal, name: String): Int {
        val items = repository.day(date).filter { it.meal == meal && it.repeatable }
            .mapNotNull { e -> e.grams?.let { SavedMealItem(e.foodId, e.recipeVersionId, it, e.offCode, e.servings) } }
        if (items.isEmpty()) return 0
        repository.createSavedMeal(name, items)
        return items.size
    }

    fun savedMeals(): List<SavedMeal> = repository.savedMeals()

    fun deleteSavedMeal(savedMealId: Long) = repository.deleteSavedMeal(savedMealId)

    /** Undoes a logging action if it is less than [UNDO_MINUTES] minutes old. */
    fun undo(batchId: Long): List<DiaryEntry> {
        val entries = repository.batch(batchId)
        if (entries.isEmpty() || repository.undoBatch(batchId, UNDO_MINUTES.minutes) == 0L) return emptyList()
        return entries
    }

    /** Changes the amount of an entry by [deltaGrams] (at least 1 g remains), scaling its snapshot. */
    fun adjustGrams(entryId: Long, deltaGrams: Double): DiaryEntry? {
        val e = repository.find(entryId) ?: return null
        val old = e.grams ?: return e
        return setGrams(e, maxOf(1.0, round1(old + deltaGrams)))
    }

    /** Sets the amount of an entry (at least 1 g), scaling its snapshot. */
    fun changeGrams(entryId: Long, grams: Double): DiaryEntry? {
        val e = repository.find(entryId) ?: return null
        if (e.grams == null) return e
        return setGrams(e, maxOf(1.0, round1(grams)))
    }

    private fun setGrams(e: DiaryEntry, grams: Double): DiaryEntry? {
        val old = e.grams ?: return e
        val factor = grams / old
        repository.updateAmount(e.id, grams, e.kcal?.times(factor), e.protein?.times(factor), e.fat?.times(factor),
            e.carbs?.times(factor))
        return repository.find(e.id)
    }

    fun changeMeal(entryId: Long, meal: Meal): DiaryEntry? {
        repository.updateMeal(entryId, meal)
        return repository.find(entryId)
    }

    fun delete(entryId: Long): DiaryEntry? {
        val entry = repository.find(entryId) ?: return null
        repository.softDelete(entryId)
        return entry
    }

    /**
     * Undoes an edit or a delete: [previous] is the entry as it was before (what [changeGrams], [changeMeal] or
     * [delete] was called on). Its amount, snapshot and meal come back, and a deleted entry is visible again.
     */
    fun revert(previous: DiaryEntry): DiaryEntry? = repository.transaction {
        repository.undelete(previous.id)
        val grams = previous.grams
        if (grams != null) {
            repository.updateAmount(previous.id, grams, previous.kcal, previous.protein, previous.fat, previous.carbs)
        }
        repository.updateMeal(previous.id, previous.meal)
        repository.find(previous.id)
    }

    fun entry(entryId: Long): DiaryEntry? = repository.find(entryId)

    fun day(date: LocalDate): List<DiaryEntry> = repository.day(date)

    /** Daily totals of a date range (calendar); days without entries are absent. */
    fun dayTotals(from: LocalDate, to: LocalDate): List<DayTotal> = repository.dayTotals(from, to)

    fun recent(lite: Boolean = false): List<RepeatCandidate> =
        if (lite) energyDense(repository.recentFoods(RECENT_LIMIT * LITE_SCAN_FACTOR), RECENT_LIMIT)
        else repository.recentFoods(RECENT_LIMIT)

    fun frequent(lite: Boolean = false): List<RepeatCandidate> {
        val since = today().minus(DatePeriod(days = FREQUENT_DAYS))
        return if (lite) energyDense(repository.frequentFoods(since, FREQUENT_LIMIT * LITE_SCAN_FACTOR), FREQUENT_LIMIT)
        else repository.frequentFoods(since, FREQUENT_LIMIT)
    }

    private fun log(date: LocalDate, entries: List<NewEntry>): Logged = repository.transaction {
        val batch = repository.nextBatchId()
        for (entry in entries) repository.insert(date, batch, entry)
        Logged(batch, date, repository.batch(batch))
    }

    /**
     * The latest ready version of the recipe that [versionId] belongs to (a repeat logs this week's pot, not the
     * one cooked when the entry was made); null for weight-only or unknown recipes.
     */
    private fun latestOf(versionId: Long): RecipeVersion? =
        recipes.version(versionId)?.let { recipes.latestReady(it.recipeId) }?.takeIf { it.loggable }

    private fun productOf(foodId: Long?, offCode: String?): Product? = when {
        foodId != null -> catalog.find(ProductRef.food(foodId))
        offCode != null -> catalog.find(ProductRef.off(offCode))
        else -> null
    }

    companion object {
        const val UNDO_MINUTES = 5
        const val RECENT_LIMIT = 10
        const val FREQUENT_LIMIT = 5
        const val FREQUENT_DAYS = 30

        /** Lite mode lists only energy-dense items (more items are scanned to fill the list). */
        const val LITE_SCAN_FACTOR = 5

        /** Stored description of a quick add (shown translated). */
        const val QUICK_ADD_DESCRIPTION = "Quick add"

        /** Nutrients of [grams] of a food (per 100 ml foods: grams = ml). */
        fun snapshot(food: FoodItem, grams: Double): Nutrients = food.per100.forGrams(grams)

        fun energyDense(candidates: List<RepeatCandidate>, limit: Int): List<RepeatCandidate> =
            candidates.filter { it.energyDense }.take(limit)

        /** Diary entry for [cookedGrams] of a recipe version (no rounding of the amount). */
        fun recipeEntry(version: RecipeVersion, cookedGrams: Double, meal: Meal, savedMealId: Long?): NewEntry {
            val totals = version.totals
            val cookedWeight = version.cookedWeightGrams
            require(version.loggable && totals != null && cookedWeight != null) {
                "Recipe version ${version.id} has no calories to log"
            }
            val n = RecipeMath.portion(totals, cookedGrams, cookedWeight)
            return NewEntry(meal, null, version.id, savedMealId, version.recipeName, cookedGrams, n, FoodSource.USER.dbValue)
        }

        /**
         * Diary entry for a product: with [servings] (and a label serving) the snapshot is the stored per-serving
         * values × servings and grams = servings × serving size; otherwise per 100 g × grams.
         */
        fun productEntry(product: Product, grams: Double?, servings: Double?, meal: Meal, savedMealId: Long?): NewEntry {
            val serving = product.serving
            val n: Nutrients
            val amount: Double
            var loggedServings: Double? = null
            if (servings != null && servings > 0 && serving != null) {
                loggedServings = servings
                n = product.forServings(servings)
                amount = round1(servings * serving.size)
            } else {
                require(grams != null && grams > 0) { "No amount for ${product.ref.encode()}" }
                amount = round1(grams)
                n = product.forGrams(amount)
            }
            return NewEntry(meal, product.foodId, null, savedMealId, product.diaryName(), amount, n,
                product.source.dbValue, product.offCode, loggedServings)
        }

        private fun foodEntry(food: FoodItem, grams: Double, meal: Meal, savedMealId: Long?): NewEntry {
            val amount = round1(grams)
            return NewEntry(meal, food.id, null, savedMealId, Product.diaryName(food.name, food.brand), amount,
                snapshot(food, amount), food.source.dbValue)
        }
    }
}
