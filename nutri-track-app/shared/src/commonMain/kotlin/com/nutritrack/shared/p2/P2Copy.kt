package com.nutritrack.shared.p2

import com.nutritrack.shared.diary.DiaryService
import com.nutritrack.shared.food.model.FoodSource
import com.nutritrack.shared.diary.model.Meal
import com.nutritrack.shared.diary.model.NewEntry
import com.nutritrack.shared.food.model.Nutrients
import com.nutritrack.shared.p2.envelope.SyncedItem
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.plus

/**
 * "Copy to my diary" (S5-03 part 3): what another phone shared of its days, written into this phone's own diary.
 * On the coach's phone the source is a student's day (with the full diary), on a student's phone the coach's own
 * day (when the coach shares its full diary).
 *
 * A copy is a snapshot: the name, the amount and the values as they were shared, with no link to a food, to the
 * other phone's entry or to the other person. A later change there changes nothing here. What is written are
 * ordinary entries of this phone: the user's own, editable, in the backup and on linked phones. Nothing is sent
 * to the other phone, and it is not told.
 *
 * Like a day template, a copy goes to any number of days at once (at most [DiaryService.MAX_DAYS]), is added to
 * what those days have or replaces it, and is taken back by one Undo ([DiaryService.undoWrite]).
 */
class P2Copy internal constructor(private val days: P2Days, private val diary: DiaryService) {

    /** What is copied, of the days one contact shared. */
    sealed interface What {
        /** One entry: the [index]-th of the day as it was shared. */
        data class Entry(val date: LocalDate, val index: Int) : What

        /** A meal of a day. */
        data class MealOf(val date: LocalDate, val meal: Meal) : What

        /** A whole day. */
        data class Day(val date: LocalDate) : What

        /** The seven days from [first]. */
        data class Week(val first: LocalDate) : What
    }

    /**
     * What a copy writes for each day it is given: one list for an entry, a meal or a day, seven for a week (an
     * empty one where nothing was shared for that day).
     */
    class Source internal constructor(val days: List<List<NewEntry>>) {
        val isWeek: Boolean get() = days.size > 1
        val entries: Int get() = days.sumOf { it.size }

        /** The energy of all of it; null when no entry has one. */
        val kcal: Double? get() = days.flatten().mapNotNull { it.nutrients.kcal }.takeIf { it.isNotEmpty() }?.sum()

        /** The name of the entry, when there is just one. */
        val onlyName: String? get() = days.flatten().singleOrNull()?.description
    }

    /**
     * Reads [what] from the days [deviceId] shared ([role]: the contact's, as in [P2Days.day]). Null when there is
     * nothing to copy: the day is not there, it came with its totals only, or the entry or meal is no longer in it.
     */
    fun source(deviceId: String, role: ContactRole, what: What): Source? {
        fun items(date: LocalDate): List<SyncedItem> = days.day(deviceId, date, role)?.items.orEmpty()
        val byDay = when (what) {
            is What.Entry -> listOf(listOfNotNull(items(what.date).getOrNull(what.index)))
            is What.MealOf -> listOf(items(what.date).filter { it.meal == what.meal.dbValue })
            is What.Day -> listOf(items(what.date))
            is What.Week -> (0 until DAYS_IN_WEEK).map { items(what.first.plus(it, DateTimeUnit.DAY)) }
        }
        return Source(byDay.map { day -> day.mapNotNull(::entry) }).takeIf { it.entries > 0 }
    }

    /** What [copy] would do, said before it is done. */
    data class Preview(
        /** Days that get entries. */
        val days: Int,
        val entries: Int,
        /** The energy written on one day, when every day gets the same; null for a week or without energy. */
        val kcalPerDay: Double?,
        /** How many of those days have entries already. */
        val daysWithEntries: Int,
        val tooMany: Boolean,
    )

    /**
     * [targets]: for an entry, a meal or a day the dates it goes to; for a week the first day of each week it goes
     * to (its second day lands on the day after, and so on).
     */
    fun preview(source: Source, targets: Collection<LocalDate>): Preview {
        val byDay = plan(source, targets)
        val tooMany = byDay.size > DiaryService.MAX_DAYS
        val busy = if (tooMany) 0 else diary.daysWithEntries(byDay.keys).size
        return Preview(byDay.size, byDay.values.sumOf { it.size }, source.kcal.takeIf { !source.isWeek }, busy, tooMany)
    }

    /**
     * Writes the copy, at once and in one transaction. [replace]: the entries of the days that get something are
     * deleted first; otherwise the copy is added to them. Null when nothing would be written or it is too many days.
     */
    fun copy(source: Source, targets: Collection<LocalDate>, replace: Boolean): DiaryService.Written? =
        diary.writeByDay(plan(source, targets), replace)

    /** One Undo for the whole of a [copy]: its entries go, what it replaced is back. */
    fun undo(written: DiaryService.Written) = diary.undoWrite(written)

    companion object {
        const val DAYS_IN_WEEK = 7
        private const val MAX_NAME = 200

        /** The entries each day gets. Two targets that land on the same day write that day once (the later one). */
        internal fun plan(source: Source, targets: Collection<LocalDate>): Map<LocalDate, List<NewEntry>> {
            val byDay = LinkedHashMap<LocalDate, List<NewEntry>>()
            for (target in targets.distinct().sorted()) {
                source.days.forEachIndexed { offset, entries ->
                    if (entries.isNotEmpty()) byDay[target.plus(offset, DateTimeUnit.DAY)] = entries
                }
            }
            return byDay
        }

        /**
         * A shared item as a new entry here. The meal is one of the four, or it is not copied; an amount that is
         * not a positive number is left out (the entry is then like a quick add: a name and its values).
         */
        internal fun entry(item: SyncedItem): NewEntry? {
            val meal = Meal.entries.firstOrNull { it.dbValue == item.meal } ?: return null
            val name = item.name.trim().take(MAX_NAME).ifEmpty { return null }
            fun value(v: Double?): Double? = v?.takeIf { it.isFinite() && it >= 0 }
            return NewEntry(
                meal = meal,
                foodId = null,
                recipeVersionId = null,
                savedMealId = null,
                description = name,
                grams = item.grams?.takeIf { it.isFinite() && it > 0 },
                nutrients = Nutrients(value(item.kcal), value(item.protein), value(item.fat), value(item.carbs)),
                source = FoodSource.USER.dbValue,
            )
        }
    }
}
