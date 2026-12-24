package com.nutritrack.shared.diary

import com.nutritrack.shared.db.Diary_entry
import com.nutritrack.shared.db.NutriDatabase
import com.nutritrack.shared.diary.model.DayTotal
import com.nutritrack.shared.diary.model.DeletedSavedMeal
import com.nutritrack.shared.diary.model.DiaryEntry
import com.nutritrack.shared.diary.model.Meal
import com.nutritrack.shared.diary.model.NewEntry
import com.nutritrack.shared.diary.model.RepeatCandidate
import com.nutritrack.shared.diary.model.SavedMeal
import com.nutritrack.shared.diary.model.SavedMealItem
import com.nutritrack.shared.diary.model.LastAmount
import com.nutritrack.shared.diary.model.Units
import com.nutritrack.shared.diary.model.Weighed
import com.nutritrack.shared.food.model.PrepState
import com.nutritrack.shared.lite.EnergyDensity
import com.nutritrack.shared.util.newUuid
import kotlinx.datetime.LocalDate
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Instant

/** Diary entries (with soft delete), saved meals and the Recent/Frequent lists. */
class DiaryRepository(
    private val db: NutriDatabase,
    private val clock: Clock,
    private val energyDenseKcal: Double = EnergyDensity.DEFAULT_KCAL,
) {
    private val q get() = db.diaryQueries
    private fun now(): Long = clock.now().toEpochMilliseconds()

    fun <T> transaction(body: () -> T): T = db.transactionWithResult { body() }

    fun nextBatchId(): Long = q.nextBatchId().executeAsOne()

    fun insert(date: LocalDate, batchId: Long, entry: NewEntry, batchUid: String? = null): Long = db.transactionWithResult {
        val n = entry.nutrients
        val w = entry.weighed
        q.insertEntry(
            date.toString(), entry.meal.dbValue, entry.foodId, entry.recipeVersionId, entry.savedMealId, entry.offCode,
            entry.description, entry.grams, entry.servings, n.kcal, n.protein, n.fat, n.carbs, entry.source, batchId,
            now(), w?.state?.dbValue, w?.otherGrams, w?.factor, w?.source?.let(Weighed::sourceDbValue),
            entry.grams?.let { entry.amountUnit }, entry.uid ?: newUuid(), entry.author, if (entry.edited) 1 else 0,
            batchUid, entry.addedBy,
        )
        q.lastInsertId().executeAsOne()
    }

    /**
     * Copies entries (their snapshots) to [toDate], into [toMeal] or their own meal when null. A copy is a new entry
     * of the user's: its own uid, no author; values typed by hand stay typed by hand.
     */
    fun copy(entries: List<DiaryEntry>, toDate: LocalDate, toMeal: Meal?, batchId: Long) {
        db.transaction {
            for (e in entries.sortedBy { it.id }) {
                q.insertEntry(
                    toDate.toString(), (toMeal ?: e.meal).dbValue, e.foodId, e.recipeVersionId, e.savedMealId,
                    e.offCode, e.description, e.grams, e.servings, e.kcal, e.protein, e.fat, e.carbs, e.source,
                    batchId, now(), e.weighed?.state?.dbValue, e.weighed?.otherGrams, e.weighed?.factor,
                    e.weighed?.source?.let(Weighed::sourceDbValue), e.grams?.let { e.amountUnit }, newUuid(), null,
                    if (e.edited) 1 else 0, null, null,
                )
            }
        }
    }

    fun find(entryId: Long): DiaryEntry? = q.entryById(entryId).executeAsOneOrNull()?.toEntry()

    /** The entry with this [uid], with whether it is deleted; null when this phone never had it. */
    fun findByUid(uid: String): Pair<DiaryEntry, Boolean>? =
        q.entryByUid(uid).executeAsOneOrNull()?.let { it.toEntry() to (it.deleted_at != null) }

    /**
     * Writes everything an edit can change: the food, the amount, the values, the meal and the day, the "edited"
     * mark and the author. When it was logged, its batch and its uid stay. Also for a deleted entry (Undo puts one
     * back as it was).
     */
    fun rewrite(entryId: Long, date: LocalDate, entry: NewEntry) {
        val n = entry.nutrients
        val w = entry.weighed
        q.rewriteEntry(
            date.toString(), entry.meal.dbValue, entry.foodId, entry.recipeVersionId, entry.offCode, entry.description,
            entry.grams, entry.servings, n.kcal, n.protein, n.fat, n.carbs, entry.source, w?.state?.dbValue, w?.otherGrams,
            w?.factor, w?.source?.let(Weighed::sourceDbValue), entry.grams?.let { entry.amountUnit },
            if (entry.edited) 1 else 0, entry.author, entryId,
        )
    }

    fun day(date: LocalDate): List<DiaryEntry> = q.day(date.toString()).executeAsList().map { it.toEntry() }

    fun batch(batchId: Long): List<DiaryEntry> = q.batch(batchId).executeAsList().map { it.toEntry() }

    /** The entries one action wrote in one go ([DiaryEntry.batchUid]) that are still there. */
    fun batchByUid(batchUid: String): List<DiaryEntry> = q.batchByUid(batchUid).executeAsList().map { it.toEntry() }

    /** Which of [dates] have entries. */
    fun daysWithEntries(dates: Collection<LocalDate>): Set<LocalDate> =
        dates.map { it.toString() }.chunked(CHUNK).flatMap { q.daysWithEntries(it).executeAsList() }.map(LocalDate::parse).toSet()

    /** Soft-deletes a batch if it was logged less than [window] ago; returns the number of entries undone. */
    fun undoBatch(batchId: Long, window: Duration): Long {
        val now = clock.now()
        return q.undoBatch(now.toEpochMilliseconds(), batchId, (now - window).toEpochMilliseconds()).value
    }

    fun softDelete(entryId: Long): Boolean = q.softDelete(now(), entryId).value > 0

    fun undelete(entryId: Long) {
        q.undelete(entryId)
    }

    fun updateMeal(entryId: Long, meal: Meal) {
        q.updateMeal(meal.dbValue, entryId)
    }

    /** Moves an entry to another day and meal. */
    fun updatePlace(entryId: Long, date: LocalDate, meal: Meal) {
        q.updatePlace(date.toString(), meal.dbValue, entryId)
    }

    fun updateAmount(entryId: Long, grams: Double, kcal: Double?, protein: Double?, fat: Double?, carbs: Double?) {
        q.updateAmount(grams, kcal, protein, fat, carbs, entryId)
    }

    /** Rewrites a weighed entry (or an entry put back as it was): its food, name, amount, snapshot and factor. */
    fun updateWeighed(entryId: Long, entry: NewEntry) {
        val n = entry.nutrients
        val w = entry.weighed
        q.updateWeighed(entry.foodId, entry.description, entry.grams, n.kcal, n.protein, n.fat, n.carbs, entry.source,
            w?.state?.dbValue, w?.otherGrams, w?.factor, w?.source?.let(Weighed::sourceDbValue), entryId)
    }

    /** Daily totals of a date range; days without entries are absent. */
    fun dayTotals(from: LocalDate, to: LocalDate): List<DayTotal> =
        q.dayTotals(from.toString(), to.toString()).executeAsList().map {
            DayTotal(LocalDate.parse(it.local_date), it.entries.toInt(), it.kcal, it.protein, it.fat, it.carbs, it.incomplete)
        }

    // --- recent / frequent --------------------------------------------------------------------------------

    private data class Item(val candidate: RepeatCandidate, val date: LocalDate)

    /** Repeatable items, newest entry first. */
    private fun items(): List<Item> = q.repeatItems().executeAsList().map {
        val dense = EnergyDensity.energyDense(it.kcal_100g, energyDenseKcal)
        val weighed = it.weighed_as?.let(PrepState::fromDb)?.takeIf { s -> s == PrepState.RAW || s == PrepState.DRY || s == PrepState.COOKED }
        Item(RepeatCandidate(it.id, it.food_id, it.recipe_id, it.description, it.grams, 1, it.off_code, dense,
            it.servings, weighed, it.amount_unit ?: Units.G), LocalDate.parse(it.local_date))
    }

    /** Last [limit] distinct foods and recipes, most recent first, with the last-used amount. */
    fun recentFoods(limit: Int): List<RepeatCandidate> =
        items().map { it.candidate }.distinctBy { it.key }.take(limit)

    /** Foods and recipes logged most often since [since], with the latest entry and amount of each. */
    fun frequentFoods(since: LocalDate, limit: Int): List<RepeatCandidate> {
        val all = items()
        val last = all.map { it.candidate }.distinctBy { it.key }.associateBy { it.key }
        val counts = all.filter { it.date >= since }.groupingBy { it.candidate.key }.eachCount()
        return counts.mapNotNull { (key, n) -> last[key]?.copy(count = n) }
            .sortedWith(compareByDescending<RepeatCandidate> { it.count }.thenByDescending { it.entryId })
            .take(limit)
    }

    // --- saved meals --------------------------------------------------------------------------------------

    fun createSavedMeal(name: String, items: List<SavedMealItem>): Long = db.transactionWithResult {
        q.insertSavedMeal(name, now())
        val mealId = q.lastInsertId().executeAsOne()
        for (item in items) {
            q.insertSavedMealItem(mealId, item.foodId, item.recipeVersionId, item.offCode, item.grams, item.servings)
        }
        mealId
    }

    fun savedMeals(): List<SavedMeal> = q.savedMeals().executeAsList().map { SavedMeal(it.id, it.name, it.items.toInt()) }

    fun savedMealItems(savedMealId: Long): List<SavedMealItem> = q.savedMealItems(savedMealId).executeAsList()
        .map { SavedMealItem(it.food_id, it.recipe_version_id, it.grams, it.off_code, it.servings) }

    fun savedMeal(savedMealId: Long): SavedMeal? = q.savedMeal(savedMealId).executeAsOneOrNull()?.let {
        SavedMeal(it.id, it.name, q.savedMealItems(it.id).executeAsList().size)
    }

    fun renameSavedMeal(savedMealId: Long, name: String) {
        q.renameSavedMeal(name, savedMealId)
    }

    /** Deletes a saved meal and returns what it was (its items, the entries logged from it) for [restoreSavedMeal]. */
    fun removeSavedMeal(savedMealId: Long): DeletedSavedMeal? = db.transactionWithResult {
        val row = q.savedMeal(savedMealId).executeAsOneOrNull() ?: return@transactionWithResult null
        val items = savedMealItems(savedMealId)
        val entries = q.entriesOfSavedMeal(savedMealId).executeAsList()
        q.deleteSavedMeal(savedMealId)
        DeletedSavedMeal(SavedMeal(row.id, row.name, items.size), row.created_at, items, entries)
    }

    fun restoreSavedMeal(deleted: DeletedSavedMeal) {
        db.transaction {
            val id = deleted.meal.id
            q.restoreSavedMeal(id, deleted.meal.name, deleted.createdAt)
            for (item in deleted.items) {
                q.insertSavedMealItem(id, item.foodId, item.recipeVersionId, item.offCode, item.grams, item.servings)
            }
            for (entryId in deleted.entryIds) q.linkSavedMeal(id, entryId)
        }
    }

    fun deleteSavedMeal(savedMealId: Long) {
        q.deleteSavedMeal(savedMealId)
    }

    /** The latest amount logged of a food (not by dry/raw or cooked weight) or an Open Food Facts product. */
    fun lastAmount(foodId: Long?, offCode: String?): LastAmount? = when {
        foodId != null -> q.lastAmountOfFood(foodId).executeAsOneOrNull()?.let { LastAmount(it.grams!!, it.servings, it.amount_unit ?: Units.G) }
        offCode != null -> q.lastAmountOfOff(offCode).executeAsOneOrNull()?.let { LastAmount(it.grams!!, it.servings, it.amount_unit ?: Units.G) }
        else -> null
    }

    private fun Diary_entry.toEntry() = DiaryEntry(
        id, LocalDate.parse(local_date), Meal.fromDb(meal), food_id, recipe_version_id, saved_meal_id, description,
        grams, kcal, protein, fat, carbs, source, batch_id, Instant.fromEpochMilliseconds(created_at), off_code, servings,
        Weighed.fromDb(weighed_as, other_grams, yield_factor, yield_source), amount_unit ?: Units.G,
        uid.orEmpty(), author, edited != 0L, batch_uid, added_by,
    )

    private companion object {
        /** Values in one IN (...): well below SQLite's limit of bound parameters. */
        const val CHUNK = 500
    }
}
