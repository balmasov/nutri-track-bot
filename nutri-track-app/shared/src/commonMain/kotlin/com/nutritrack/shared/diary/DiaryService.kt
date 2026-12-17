package com.nutritrack.shared.diary

import com.nutritrack.shared.data.FoodRepository
import com.nutritrack.shared.diary.input.ParsedInput
import com.nutritrack.shared.diary.model.DayTotal
import com.nutritrack.shared.diary.model.DeletedSavedMeal
import com.nutritrack.shared.diary.model.DiaryEntry
import com.nutritrack.shared.diary.model.LastAmount
import com.nutritrack.shared.diary.model.Units
import com.nutritrack.shared.diary.model.Meal
import com.nutritrack.shared.diary.model.NewEntry
import com.nutritrack.shared.diary.model.RepeatCandidate
import com.nutritrack.shared.diary.model.SavedMeal
import com.nutritrack.shared.diary.model.SavedMealItem
import com.nutritrack.shared.diary.model.Weighed
import com.nutritrack.shared.diary.profile.ProfileRepository
import com.nutritrack.shared.food.model.FoodItem
import com.nutritrack.shared.food.model.FoodSource
import com.nutritrack.shared.food.model.Nutrients
import com.nutritrack.shared.food.model.PrepState
import com.nutritrack.shared.food.product.Product
import com.nutritrack.shared.food.product.ProductCatalog
import com.nutritrack.shared.food.product.ProductRef
import com.nutritrack.shared.food.rawcooked.WeighedAs
import com.nutritrack.shared.food.rawcooked.YieldConversionService
import com.nutritrack.shared.food.rawcooked.YieldFactor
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
    private val yields: YieldConversionService,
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

    /** Several entries as one logging action (one confirmation, one Undo), e.g. a planned meal eaten as planned. */
    fun logEntries(entries: List<NewEntry>, date: LocalDate): Logged = log(date, entries)

    /**
     * Logs a food by its dry/raw or cooked weight (UX foundation 3.3): the amount as typed in its state, the other
     * state's grams, the factor and its source; energy and macros are the raw food's values for the raw grams.
     */
    fun logWeighed(conversion: YieldConversionService.Conversion, meal: Meal, date: LocalDate = today()): Logged =
        log(date, listOf(weighedEntry(conversion, meal, null)))

    /**
     * [grams] of the food [foodId] (either side of a raw/cooked pair) weighed [weighedAs], converted with the factor
     * in use now; null when the food converts to nothing or no factor is known.
     */
    fun weighed(foodId: Long, grams: Double, weighedAs: WeighedAs): YieldConversionService.Conversion? {
        val target = yields.target(foodId) ?: return null
        return yields.convert(target, grams, weighedAs.prepState)
    }

    /**
     * Changes the amount and the state of an entry logged by weight (at least 1 g). It is converted with the factor
     * in use at the time of the edit (the user corrects today's entry with what the app knows today); when the user
     * has no factor any more, with the one the entry was logged with.
     */
    fun changeWeighed(entryId: Long, grams: Double, weighedAs: WeighedAs): DiaryEntry? {
        val e = repository.find(entryId) ?: return null
        val w = e.weighed ?: return e
        val foodId = e.foodId ?: return e
        val target = yields.target(foodId) ?: return e
        val factor = yields.factor(target) ?: YieldFactor(w.factor, w.source, null, 0, null)
        val conversion = YieldConversionService.convert(target, factor, maxOf(1.0, round1(grams)), weighedAs.prepState)
        repository.updateWeighed(e.id, weighedEntry(conversion, e.meal, e.savedMealId))
        return repository.find(e.id)
    }

    fun logQuickAdd(quickAdd: ParsedInput.QuickAdd, meal: Meal, date: LocalDate = today()): Logged {
        val nutrients = Nutrients(quickAdd.kcal, quickAdd.protein, quickAdd.fat, quickAdd.carbs)
        return log(date, listOf(NewEntry(meal, null, null, null, QUICK_ADD_DESCRIPTION, null, nutrients, FoodSource.USER.dbValue)))
    }

    /** Logs the food and amount of an earlier entry again on [date] (a quick add: its snapshot). */
    fun repeat(entryId: Long, meal: Meal, date: LocalDate = today()): Logged? {
        val entry = repository.find(entryId) ?: return null
        val grams = entry.grams
        val weighed = entry.weighed
        if (weighed != null && entry.foodId != null && grams != null) {
            // The same amount in the same state, with today's factor (the one it was logged with if there is none).
            val conversion = weighed(entry.foodId, grams, weighed.weighedAs) ?: yields.target(entry.foodId)?.let {
                YieldConversionService.convert(it, YieldFactor(weighed.factor, weighed.source, null, 0, null), grams, weighed.weighedAs.prepState)
            }
            if (conversion != null) return log(date, listOf(weighedEntry(conversion, meal, null)))
        }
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
    fun copyToToday(from: LocalDate, meal: Meal?, toMeal: Meal?): Logged? = copy(from, meal, today(), toMeal)

    /**
     * Copies a meal (or the whole day when [meal] is null) of [from] to [to], into [toMeal] or each entry's own meal.
     * The copies keep the snapshots of the entries they copy (as the bot's diary does): yesterday's 420 kcal stay
     * 420 kcal even if the food's values changed since. Null when there is nothing to copy. One Undo for all.
     */
    fun copy(from: LocalDate, meal: Meal?, to: LocalDate, toMeal: Meal? = null): Logged? {
        val entries = repository.day(from).filter { meal == null || it.meal == meal }
        return if (entries.isEmpty()) null else copyEntries(entries, toMeal, to)
    }

    /** Copies chosen entries (their snapshots) to [to], into [toMeal] or each entry's own meal. One Undo for all. */
    fun copyEntries(entryIds: Collection<Long>, to: LocalDate, toMeal: Meal? = null): Logged? {
        val entries = entryIds.mapNotNull(repository::find)
        return if (entries.isEmpty()) null else copyEntries(entries, toMeal, to)
    }

    private fun copyEntries(entries: List<DiaryEntry>, toMeal: Meal?, date: LocalDate = today()): Logged {
        return repository.transaction {
            val batch = repository.nextBatchId()
            repository.copy(entries, date, toMeal, batch)
            Logged(batch, date, repository.batch(batch))
        }
    }

    /**
     * Moves chosen entries to [to], into [toMeal] or each entry's own meal; their snapshots do not change. Returns the
     * entries as they were, for [revert].
     */
    fun move(entryIds: Collection<Long>, to: LocalDate, toMeal: Meal? = null): List<DiaryEntry> = repository.transaction {
        entryIds.mapNotNull(repository::find).onEach { repository.updatePlace(it.id, to, toMeal ?: it.meal) }
    }

    /** Deletes chosen entries (soft); returns them as they were, for [revert]. */
    fun delete(entryIds: Collection<Long>): List<DiaryEntry> = repository.transaction {
        entryIds.mapNotNull(repository::find).onEach { repository.softDelete(it.id) }
    }

    /** Undoes a [move] or a [delete] of several entries. */
    fun revert(previous: Collection<DiaryEntry>) {
        repository.transaction { previous.forEach { revert(it) } }
    }

    /** Logs a saved meal on [date] with the current values of its foods and the latest cooking of its recipes. */
    fun logSavedMeal(savedMealId: Long, meal: Meal, date: LocalDate = today()): Logged? {
        val entries = savedMealEntries(savedMealId, meal)
        return if (entries.isEmpty()) null else log(date, entries)
    }

    /** What logging a saved meal now would add up to (null when none of its foods is left). */
    fun savedMealTotals(savedMealId: Long): Nutrients? {
        val entries = savedMealEntries(savedMealId, Meal.SNACK)
        if (entries.isEmpty()) return null
        fun sum(value: (Nutrients) -> Double?): Double? = entries.mapNotNull { value(it.nutrients) }.takeIf { it.isNotEmpty() }?.sum()
        return Nutrients(sum { it.kcal }, sum { it.protein }, sum { it.fat }, sum { it.carbs })
    }

    private fun savedMealEntries(savedMealId: Long, meal: Meal): List<NewEntry> {
        val entries = ArrayList<NewEntry>()
        for (item in repository.savedMealItems(savedMealId)) {
            if (item.foodId != null || item.offCode != null) {
                productOf(item.foodId, item.offCode)?.let { entries.add(productEntry(it, item.grams, item.servings, meal, savedMealId)) }
            } else if (item.recipeVersionId != null) {
                latestOf(item.recipeVersionId)?.let { entries.add(recipeEntry(it, item.grams, meal, savedMealId)) }
            }
        }
        return entries
    }

    /** Saves the food entries of a day's meal under a name; returns the number of items (0: nothing saved). */
    fun saveMeal(date: LocalDate, meal: Meal, name: String): Int =
        saveAsMeal(repository.day(date).filter { it.meal == meal }.map { it.id }, name)?.items ?: 0

    /**
     * Saves chosen entries under a name. Only foods, products and recipes with an amount are kept (a quick add has
     * nothing to log again); null when none is left or the name is blank.
     */
    fun saveAsMeal(entryIds: Collection<Long>, name: String): SavedMeal? {
        val trimmed = name.trim().takeIf { it.isNotEmpty() } ?: return null
        val items = entryIds.mapNotNull(repository::find).filter { it.repeatable }.sortedBy { it.id }
            .mapNotNull { e -> e.grams?.let { savedItem(e, it) } }
        if (items.isEmpty()) return null
        val id = repository.createSavedMeal(trimmed, items)
        return SavedMeal(id, trimmed, items.size)
    }

    /**
     * The saved-meal item of an entry. One logged by dry/raw or cooked weight is kept as its raw food and raw grams:
     * that is what its values are (the raw food's for the raw grams), whichever variant and state it was typed in.
     */
    private fun savedItem(e: DiaryEntry, grams: Double): SavedMealItem {
        val w = e.weighed
        val raw = e.foodId?.let { id -> if (w != null) yields.target(id)?.rawFoodId else null }
        return if (w != null && raw != null) SavedMealItem(raw, null, round1(w.rawGrams(grams)))
        else SavedMealItem(e.foodId, e.recipeVersionId, grams, e.offCode, e.servings)
    }

    fun savedMeals(): List<SavedMeal> = repository.savedMeals()

    /** Renames a saved meal; false for a blank name. */
    fun renameSavedMeal(savedMealId: Long, name: String): Boolean {
        val trimmed = name.trim().takeIf { it.isNotEmpty() } ?: return false
        repository.renameSavedMeal(savedMealId, trimmed)
        return true
    }

    /** Deletes a saved meal; what it returns brings it back with [restoreSavedMeal] (Undo). */
    fun deleteSavedMeal(savedMealId: Long): DeletedSavedMeal? = repository.removeSavedMeal(savedMealId)

    fun restoreSavedMeal(deleted: DeletedSavedMeal) = repository.restoreSavedMeal(deleted)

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
     * [delete] was called on). Its amount, snapshot, day and meal come back, and a deleted entry is visible again.
     */
    fun revert(previous: DiaryEntry): DiaryEntry? = repository.transaction {
        repository.undelete(previous.id)
        val grams = previous.grams
        if (previous.weighed != null) {
            repository.updateWeighed(previous.id, previous.asNew())
        } else if (grams != null) {
            repository.updateAmount(previous.id, grams, previous.kcal, previous.protein, previous.fat, previous.carbs)
        }
        repository.updatePlace(previous.id, previous.localDate, previous.meal)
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

    private fun DiaryEntry.asNew() = NewEntry(meal, foodId, recipeVersionId, savedMealId, description, grams,
        Nutrients(kcal, protein, fat, carbs), source, offCode, servings, weighed, amountUnit)

    /** The latest amount logged of [ref] (not by dry/raw or cooked weight); null when it was never logged. */
    fun lastAmount(ref: ProductRef): LastAmount? = when (ref) {
        is ProductRef.Food -> repository.lastAmount(ref.foodId, null)
        is ProductRef.Off -> repository.lastAmount(null, ref.code)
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

        /**
         * Diary entry for a food logged by its dry/raw or cooked weight: the food of the state it was weighed in (the
         * cooked variant when there is one, else the uncooked food), the grams as typed, the other state's grams, the
         * factor with its source, and the raw food's values for the raw grams.
         */
        fun weighedEntry(conversion: YieldConversionService.Conversion, meal: Meal, savedMealId: Long?): NewEntry {
            val target = conversion.target
            val cooked = conversion.fromCooked
            val food = if (cooked) target.cooked ?: target.raw else target.raw
            val state = when {
                cooked -> PrepState.COOKED
                target.raw.state == PrepState.DRY -> PrepState.DRY
                else -> PrepState.RAW
            }
            val typed = round1(if (cooked) conversion.cookedGrams else conversion.rawGrams)
            val other = round1(if (cooked) conversion.rawGrams else conversion.cookedGrams)
            val weighed = Weighed(state, other, conversion.factor.factor, conversion.factor.source)
            return NewEntry(meal, food.id, null, savedMealId, Product.diaryName(food.name, food.brand), typed,
                conversion.total, food.source.dbValue, weighed = weighed)
        }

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
         * values × servings and grams = servings × serving size; otherwise per 100 g × grams. Amounts are in the
         * product's basis unit: millilitres for a product measured by volume (never turned into grams).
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
                product.source.dbValue, product.offCode, loggedServings, amountUnit = amountUnitOf(product.basisUnit))
        }

        private fun foodEntry(food: FoodItem, grams: Double, meal: Meal, savedMealId: Long?): NewEntry {
            val amount = round1(grams)
            return NewEntry(meal, food.id, null, savedMealId, Product.diaryName(food.name, food.brand), amount,
                snapshot(food, amount), food.source.dbValue, amountUnit = amountUnitOf(food.basisUnit))
        }

        /** The unit of an amount in [basisUnit]: `ml` for a product measured by volume, else `g`. */
        fun amountUnitOf(basisUnit: String): String = if (basisUnit == Units.ML) Units.ML else Units.G
    }
}
