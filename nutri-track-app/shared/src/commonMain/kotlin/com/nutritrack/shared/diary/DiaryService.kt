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
import com.nutritrack.shared.util.newUuid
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
        // Values the user typed by hand are what they want of this food: "again" means with them.
        if (entry.edited) return copyEntries(listOf(entry), meal, date)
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

    /** "Clear this meal": deletes every entry of [meal] on [date]; returns them as they were, for [revert]. */
    fun clearMeal(date: LocalDate, meal: Meal): List<DiaryEntry> =
        delete(repository.day(date).filter { it.meal == meal }.map { it.id })

    /** Undoes a [move] or a [delete] of several entries. */
    fun revert(previous: Collection<DiaryEntry>) {
        repository.transaction { previous.forEach { revert(it) } }
    }

    /** What [writeDays] did, for one Undo of all of it. */
    data class Written(val batchUid: String, val dates: List<LocalDate>, val entries: Int, val replaced: List<DiaryEntry>)

    /**
     * Writes [entries] on every one of [dates] at once (S5-03: a template applied, a copy to several days): ordinary
     * entries, each with a name of its own, all carrying [batchUid] so that they can be taken back together.
     * [replace]: what those days had goes first (kept in the result, for Undo); otherwise the entries are added to
     * it. One transaction. Null when there is nothing to write, or more than [MAX_DAYS] days.
     */
    fun writeDays(entries: List<NewEntry>, dates: List<LocalDate>, replace: Boolean, batchUid: String = newUuid()): Written? =
        writeByDay(dates.associateWith { entries }, replace, batchUid)

    /**
     * [writeDays] with entries of its own for each day (S5-03 part 3: a week copied onto other weeks). A day
     * without entries is left alone, also with [replace]. Null when no day gets anything, or more than [MAX_DAYS] do.
     */
    fun writeByDay(byDay: Map<LocalDate, List<NewEntry>>, replace: Boolean, batchUid: String = newUuid()): Written? {
        val days = byDay.filterValues { it.isNotEmpty() }.keys.sorted()
        if (days.isEmpty() || days.size > MAX_DAYS) return null
        return repository.transaction {
            val replaced = if (replace) days.flatMap { delete(repository.day(it).map(DiaryEntry::id)) } else emptyList()
            val batch = repository.nextBatchId()
            var written = 0
            for (date in days) {
                for (entry in byDay.getValue(date)) {
                    // Its own entry here, whoever made the one it is a copy of.
                    repository.insert(date, batch, entry.copy(uid = null, author = null, addedBy = null), batchUid)
                    written++
                }
            }
            Written(batchUid, days, written, replaced)
        }
    }

    /** Undoes a [writeDays]: its entries go, and what it replaced is back. */
    fun undoWrite(written: Written) {
        repository.transaction {
            removeBatch(written.batchUid)
            revert(written.replaced)
        }
    }

    /** Deletes the entries one action wrote ([DiaryEntry.batchUid]) that are still there; returns them, for [revert]. */
    fun removeBatch(batchUid: String): List<DiaryEntry> = delete(repository.batchByUid(batchUid).map(DiaryEntry::id))

    /** Which of [dates] have entries already. */
    fun daysWithEntries(dates: Collection<LocalDate>): Set<LocalDate> = repository.daysWithEntries(dates)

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
     * Undoes an edit or a delete: [previous] is the entry as it was before (what [edit], [changeGrams], [changeMeal]
     * or [delete] was called on). Its food, amount, values, day and meal come back, and a deleted entry is visible
     * again.
     */
    fun revert(previous: DiaryEntry): DiaryEntry? = repository.transaction {
        repository.undelete(previous.id)
        repository.rewrite(previous.id, previous.localDate, previous.asNew())
        repository.find(previous.id)
    }

    /**
     * What the edit sheet changes about an entry, all at once (S5-03). What is left null stays as it is.
     *
     * @param meal the meal it moves to
     * @param amount the new amount; null: the amount was not touched
     * @param food another food or product in its place
     * @param recipeId a recipe in its place (its latest cooking)
     * @param weighedAs the state it was weighed in, for a food with a dry/raw and a cooked weight; null: as logged
     * @param values kcal and macros typed by hand: they replace the food's values and mark the entry "edited"
     * @param reset "Reset to the food's values": the values of its food for its amount, and the mark goes
     */
    data class EntryEdit(
        val meal: Meal? = null,
        val amount: Amount? = null,
        val food: ProductRef? = null,
        val recipeId: Long? = null,
        val weighedAs: WeighedAs? = null,
        val values: Nutrients? = null,
        val reset: Boolean = false,
    ) {
        /** [grams] in the food's basis unit (g or ml); [servings] when it was typed as that many label servings. */
        data class Amount(val grams: Double, val servings: Double? = null)

        val newFood: Boolean get() = food != null || recipeId != null
    }

    /**
     * The entry [edit] makes of [e], or null when that cannot be saved: no amount, a food that is not on the phone,
     * a state there is no factor for. The edit sheet shows it while the user types, and [edit] writes exactly it.
     *
     * - **The same food, another amount:** the snapshot is scaled, as ever: a later change of the food never rewrites
     *   the diary. An entry logged by dry/raw or cooked weight, and one whose state the user switches, is converted
     *   with the factor in use now (the one it was logged with when the user has none any more).
     * - **Another food, or "Reset to the food's values":** the values of that food for the amount; for a recipe that
     *   was logged, of the cooking it was logged from.
     * - **Values typed by hand** replace all of that and mark the entry. An entry that carries the mark keeps its own
     *   values when only the amount changes (they are scaled); switching between the dry/raw and the cooked weight
     *   is another amount of food, so it takes the food's values again. A quick add has no food to differ from: it
     *   is never marked.
     *
     * When, on which day and in which batch it was logged and its uid do not change. [author] is who makes the
     * change (null: the user); the entry is theirs from then on, unless only the meal changed.
     */
    fun planEdit(e: DiaryEntry, edit: EntryEdit, author: String? = null): NewEntry? {
        val meal = edit.meal ?: e.meal
        val fromFood = edit.newFood || edit.reset || switchesState(e, edit)
        val grams = (edit.amount?.grams ?: e.grams)?.let(::round1)
        val base = when {
            // A quick add is its values: there is no amount to change.
            e.grams == null && !fromFood -> e.asNew()
            grams == null || grams <= 0.0 -> return null
            fromFood -> ofFood(e, edit, grams, meal) ?: return null
            else -> ofSameFood(e, edit, grams) ?: return null
        }
        val typed = edit.values
        val quickAdd = base.foodId == null && base.recipeVersionId == null && base.offCode == null
        val values = when {
            typed != null -> base.copy(nutrients = typed, edited = !quickAdd)
            // Its own values, typed earlier: they follow the amount.
            e.edited && !fromFood -> base.copy(nutrients = scaled(e, grams), edited = true)
            else -> base.copy(edited = false)
        }
        val planned = values.copy(meal = meal, savedMealId = e.savedMealId, uid = e.uid, author = e.author, addedBy = e.addedBy)
        val same = planned.copy(meal = e.meal) == e.asNew()
        return if (same) planned else planned.copy(author = author)
    }

    /**
     * Saves what the edit sheet changed, in one step. Returns the entry as it was, for [revert] (one Undo); null
     * when the entry is gone or the change cannot be saved ([planEdit]).
     */
    fun edit(entryId: Long, edit: EntryEdit, author: String? = null): DiaryEntry? = repository.transaction {
        val e = repository.find(entryId) ?: return@transaction null
        val planned = planEdit(e, edit, author) ?: return@transaction null
        if (planned != e.asNew()) repository.rewrite(e.id, e.localDate, planned)
        e
    }

    /**
     * Writes [entry] over the entry [entryId] exactly as it is given, with its author (S5-03 part 4: a coach's change
     * that arrived from the coach's phone). The day, when it was logged, its batch and its uid stay. Returns the
     * entry as it was, for [revert]; null when it is gone.
     */
    fun replace(entryId: Long, entry: NewEntry): DiaryEntry? = repository.transaction {
        val e = repository.find(entryId) ?: return@transaction null
        repository.rewrite(e.id, e.localDate, entry)
        e
    }

    /** The edit weighs the same food in the other state: 200 g cooked become 200 g dry. */
    private fun switchesState(e: DiaryEntry, edit: EntryEdit): Boolean {
        val foodId = e.foodId ?: return false
        val to = edit.weighedAs ?: return false
        return !edit.newFood && to != (e.weighed?.weighedAs ?: ownState(foodId))
    }

    /** The entry's own values for [grams]; a quick add (no amount) as they are. */
    private fun scaled(e: DiaryEntry, grams: Double?): Nutrients {
        val old = e.grams
        if (grams == null || old == null || old <= 0.0) return e.nutrients
        val f = grams / old
        return Nutrients(e.kcal?.times(f), e.protein?.times(f), e.fat?.times(f), e.carbs?.times(f))
    }

    /** The state a food is logged in by its own values: cooked for a cooked food, else raw. */
    private fun ownState(foodId: Long): WeighedAs =
        if (foods.findById(foodId)?.state == PrepState.COOKED) WeighedAs.COOKED else WeighedAs.RAW

    private fun ofSameFood(e: DiaryEntry, edit: EntryEdit, grams: Double): NewEntry? {
        val w = e.weighed
        val foodId = e.foodId
        val weighedAs = edit.weighedAs ?: w?.weighedAs
        val switched = switchesState(e, edit)
        if (foodId != null && weighedAs != null && (w != null || switched)) {
            // Nothing about the weight changed: it keeps the factor it was logged with.
            if (w != null && !switched && grams == e.grams) return e.asNew()
            val target = yields.target(foodId) ?: return if (switched) null else rescaled(e, edit, grams)
            val factor = yields.factor(target) ?: w?.let { YieldFactor(it.factor, it.source, null, 0, null) } ?: return null
            return weighedEntry(YieldConversionService.convert(target, factor, grams, weighedAs.prepState), e.meal, e.savedMealId)
        }
        return rescaled(e, edit, grams)
    }

    private fun rescaled(e: DiaryEntry, edit: EntryEdit, grams: Double): NewEntry {
        val old = e.grams ?: return e.asNew()
        val f = if (old > 0.0) grams / old else 1.0
        val servings = if (edit.amount != null) edit.amount.servings else e.servings
        return e.asNew().copy(
            grams = grams, servings = servings, nutrients = scaled(e, grams),
            weighed = e.weighed?.let { it.copy(otherGrams = round1(it.otherGrams * f)) },
        )
    }

    private fun ofFood(e: DiaryEntry, edit: EntryEdit, grams: Double, meal: Meal): NewEntry? {
        if (edit.recipeId != null) {
            val version = recipes.latestReady(edit.recipeId)?.takeIf { it.loggable } ?: return null
            return recipeEntry(version, grams, meal, e.savedMealId)
        }
        if (edit.food == null && e.recipeVersionId != null) {
            val version = recipes.version(e.recipeVersionId)?.takeIf { it.loggable } ?: return null
            return recipeEntry(version, grams, meal, e.savedMealId)
        }
        val same = edit.food == null
        val ref = edit.food ?: e.foodId?.let(ProductRef::food) ?: e.offCode?.let(ProductRef::off) ?: return null
        val product = catalog.find(ref) ?: return null
        val foodId = product.foodId
        val logged = e.weighed?.takeIf { same }
        // An entry that was logged as the food is, and stays in the food's own state, stays that: only its values
        // are read again. Otherwise the amount is converted, as when it is logged from the amount sheet.
        val weighedAs = (edit.weighedAs ?: logged?.weighedAs)
            ?.takeUnless { same && logged == null && foodId != null && it == ownState(foodId) }
        if (foodId != null && weighedAs != null) {
            val target = yields.target(foodId)
            val factor = target?.let { yields.factor(it) } ?: logged?.let { YieldFactor(it.factor, it.source, null, 0, null) }
            if (target != null && factor != null) {
                return weighedEntry(YieldConversionService.convert(target, factor, grams, weighedAs.prepState), meal, e.savedMealId)
            }
            // Without a factor a food is logged by its own values, and only in its own state.
            if (weighedAs != ownState(foodId)) return null
        }
        val servings = if (edit.amount != null) edit.amount.servings else e.servings.takeIf { same }
        return productEntry(product, grams, servings, meal, e.savedMealId)
    }

    fun entry(entryId: Long): DiaryEntry? = repository.find(entryId)

    /** The entry with this name ([DiaryEntry.uid]) and whether it is deleted; null when this phone never had it. */
    fun byUid(uid: String): Pair<DiaryEntry, Boolean>? = repository.findByUid(uid)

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


    /** The latest amount logged of [ref] (not by dry/raw or cooked weight); null when it was never logged. */
    fun lastAmount(ref: ProductRef): LastAmount? = when (ref) {
        is ProductRef.Food -> repository.lastAmount(ref.foodId, null)
        is ProductRef.Off -> repository.lastAmount(null, ref.code)
    }

    companion object {
        const val UNDO_MINUTES = 5

        /** The most days one action writes to (a template, a copy). */
        const val MAX_DAYS = 366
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
