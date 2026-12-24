package com.nutritrack.shared.templates

import com.nutritrack.shared.db.Day_template
import com.nutritrack.shared.db.Day_template_item
import com.nutritrack.shared.db.NutriDatabase
import com.nutritrack.shared.diary.DiaryService
import com.nutritrack.shared.diary.DiaryService.EntryEdit
import com.nutritrack.shared.diary.model.DiaryEntry
import com.nutritrack.shared.diary.model.Meal
import com.nutritrack.shared.diary.model.NewEntry
import com.nutritrack.shared.diary.model.Totals
import com.nutritrack.shared.diary.model.Units
import com.nutritrack.shared.diary.model.Weighed
import com.nutritrack.shared.util.newUuid
import kotlinx.datetime.LocalDate
import kotlin.time.Clock
import kotlin.time.Instant

/**
 * Day templates (S5-03 part 2): a day saved under a name, edited like a day, and written into the diary on one date
 * or many. Applying writes ordinary diary entries at once, through [DiaryService.writeDays]: there is no planned
 * state. A template is a snapshot, and so is what it writes: neither follows the other, the day it came from, the
 * foods or the recipes afterwards.
 */
class TemplateService(
    private val db: NutriDatabase,
    private val diary: DiaryService,
    private val clock: Clock,
) {
    private val q get() = db.templateQueries

    private fun now(): Long = clock.now().toEpochMilliseconds()

    /** All templates, by name. */
    fun list(): List<DayTemplate> {
        val items = q.allItems().executeAsList().groupBy { it.template_id }
        return q.allTemplates().executeAsList()
            .map { it.toTemplate(sorted(items[it.id].orEmpty())) }
            .sortedWith(compareBy({ it.name.lowercase() }, { it.id }))
    }

    fun get(templateId: Long): DayTemplate? =
        q.templateById(templateId).executeAsOneOrNull()?.let { it.toTemplate(q.itemsOf(templateId).executeAsList()) }

    /**
     * "Save day as template": the entries of [date] as they are (foods, amounts, the weighed state, the values,
     * hand edits included), meal by meal. Null when the name is blank or the day has no entries.
     */
    fun saveDay(date: LocalDate, name: String, description: String?): DayTemplate? =
        create(name, description, diary.day(date).map { it.asNew() })

    /**
     * "Save as template" of a selection: those of [date]'s entries that are in [ids], as [saveDay] keeps them. Null
     * when the name is blank or none of them is on that day (any more).
     */
    fun saveEntries(date: LocalDate, ids: Collection<Long>, name: String, description: String?): DayTemplate? {
        val wanted = ids.toSet()
        return create(name, description, diary.day(date).filter { it.id in wanted }.map { it.asNew() })
    }

    /** A template made of [items] (also an empty one, to be filled in the editor). Null when the name is blank. */
    fun create(name: String, description: String?, items: List<NewEntry>, allowEmpty: Boolean = false): DayTemplate? {
        val clean = cleanName(name) ?: return null
        if (items.isEmpty() && !allowEmpty) return null
        return db.transactionWithResult {
            val at = now()
            q.insertTemplate(newUuid(), clean, cleanDescription(description), at, at)
            val id = q.lastTemplateRowId().executeAsOne()
            items.forEach { insertItem(id, it) }
            get(id)
        }
    }

    /** Renames a template and changes its description. False when the name is blank or it is gone. */
    fun update(templateId: Long, name: String, description: String?): Boolean {
        val clean = cleanName(name) ?: return false
        if (q.templateById(templateId).executeAsOneOrNull() == null) return false
        q.updateTemplate(clean, cleanDescription(description), now(), templateId)
        return true
    }

    /** Deletes a template with its history; what it wrote into the diary stays. Returns it, for [restore]. */
    fun delete(templateId: Long): DeletedTemplate? = db.transactionWithResult {
        val row = q.templateById(templateId).executeAsOneOrNull() ?: return@transactionWithResult null
        val deleted = DeletedTemplate(row, q.itemsOf(templateId).executeAsList(), q.appliesRowsOf(templateId).executeAsList())
        q.deleteTemplate(templateId)
        deleted
    }

    /** Undoes a [delete]: the template is back with its items and its history. */
    fun restore(deleted: DeletedTemplate) {
        db.transaction {
            q.restoreTemplate(deleted.row)
            deleted.items.forEach(q::restoreItem)
            deleted.applies.forEach(q::restoreApply)
        }
    }

    // --- the editor: the same operations as a day has ---------------------------------------------------------

    /** Adds an item; returns it. */
    fun addItem(templateId: Long, entry: NewEntry): DiaryEntry? = db.transactionWithResult {
        if (q.templateById(templateId).executeAsOneOrNull() == null) return@transactionWithResult null
        val id = insertItem(templateId, entry)
        q.touchTemplate(now(), templateId)
        q.itemById(id).executeAsOneOrNull()?.toEntry()
    }

    /** What [edit] would make of an item: the day's own rules ([DiaryService.planEdit]). */
    fun planItem(item: DiaryEntry, edit: EntryEdit): NewEntry? = diary.planEdit(item, edit)

    /** Changes an item as the edit sheet says; returns it as it was (for [revertItem]), null when nothing changed. */
    fun editItem(itemId: Long, edit: EntryEdit): DiaryEntry? = db.transactionWithResult {
        val row = q.itemById(itemId).executeAsOneOrNull() ?: return@transactionWithResult null
        val before = row.toEntry()
        val planned = diary.planEdit(before, edit) ?: return@transactionWithResult null
        if (planned == before.asNew()) return@transactionWithResult null
        rewrite(itemId, planned)
        q.touchTemplate(now(), row.template_id)
        before
    }

    /** Undoes an [editItem]. */
    fun revertItem(previous: DiaryEntry) {
        if (q.itemById(previous.id).executeAsOneOrNull() != null) rewrite(previous.id, previous.asNew())
    }

    /** Takes items out; returns them for [restoreItems]. */
    fun deleteItems(itemIds: Collection<Long>): DeletedItems = db.transactionWithResult {
        val rows = itemIds.mapNotNull { q.itemById(it).executeAsOneOrNull() }
        rows.forEach { q.deleteItem(it.id) }
        rows.map { it.template_id }.distinct().forEach { q.touchTemplate(now(), it) }
        DeletedItems(rows)
    }

    /** "Clear this meal" of a template. */
    fun clearMeal(templateId: Long, meal: Meal): DeletedItems =
        deleteItems(q.itemsOf(templateId).executeAsList().filter { it.meal == meal.dbValue }.map { it.id })

    /** Undoes a [deleteItems], where their template still exists. */
    fun restoreItems(deleted: DeletedItems) {
        db.transaction {
            deleted.rows.filter { q.templateById(it.template_id).executeAsOneOrNull() != null }.forEach(q::restoreItem)
        }
    }

    // --- applying ---------------------------------------------------------------------------------------------

    /**
     * What applying would do, for the one line said before it happens ("26 days, 2,100 kcal a day").
     *
     * @property tooMany more than [TemplateSchedule.MAX_DAYS] days: refused
     * @property daysWithEntries how many of the days have entries already (what "Add" and "Replace" are about)
     */
    data class Preview(
        val days: Int,
        val perDay: Totals,
        val items: Int,
        val daysWithEntries: Int,
        val first: LocalDate?,
        val last: LocalDate?,
        val tooMany: Boolean,
    ) {
        val canApply: Boolean get() = days > 0 && items > 0 && !tooMany
    }

    fun preview(templateId: Long, schedule: TemplateSchedule): Preview? {
        val template = get(templateId) ?: return null
        val dates = schedule.dates()
        val tooMany = dates.size > TemplateSchedule.MAX_DAYS
        val busy = if (tooMany) 0 else diary.daysWithEntries(dates).size
        return Preview(dates.size.coerceAtMost(TemplateSchedule.MAX_DAYS + 1), template.totals, template.items.size, busy,
            dates.firstOrNull(), dates.lastOrNull(), tooMany)
    }

    /** An application just made, with what its Undo needs. */
    class Applied internal constructor(val application: TemplateApplication, internal val written: DiaryService.Written) {
        val days: Int get() = written.dates.size
        val entries: Int get() = written.entries
    }

    /**
     * Writes the template's items into the diary on every date of [schedule], at once and in one transaction.
     * [replace]: the entries those days have are deleted first; otherwise the items are added to them. Null when
     * the template is empty, no date is chosen, or there are more than [TemplateSchedule.MAX_DAYS] days.
     */
    fun apply(templateId: Long, schedule: TemplateSchedule, replace: Boolean): Applied? = db.transactionWithResult {
        val template = get(templateId) ?: return@transactionWithResult null
        val written = diary.writeDays(template.items.map { it.asNew() }, schedule.dates(), replace)
            ?: return@transactionWithResult null
        q.insertApply(templateId, written.batchUid, now(), written.dates.size.toLong(), written.dates.first().toString(),
            written.dates.last().toString(), if (replace) 1 else 0)
        val id = q.lastTemplateRowId().executeAsOne()
        Applied(history(templateId).first { it.id == id }, written)
    }

    /** One Undo for the whole of an [apply]: its entries go, what it replaced is back, its history line goes. */
    fun undo(applied: Applied) {
        db.transaction {
            diary.undoWrite(applied.written)
            q.deleteApply(applied.application.id)
        }
    }

    /** The history of a template, newest first. */
    fun history(templateId: Long): List<TemplateApplication> = q.appliesOf(templateId).executeAsList().map {
        TemplateApplication(it.id, it.template_id, it.batch_uid, Instant.fromEpochMilliseconds(it.applied_at), it.days.toInt(),
            LocalDate.parse(it.first_date), LocalDate.parse(it.last_date), it.replaced != 0L,
            it.removed_at?.let(Instant::fromEpochMilliseconds), it.live.toInt())
    }

    /**
     * "Remove these entries": deletes what an application wrote and is still in the diary (entries the user has
     * deleted since stay deleted; entries it replaced do not come back). Returns them, for [restoreApplied].
     */
    fun removeApplied(applicationId: Long): List<DiaryEntry> = db.transactionWithResult {
        val row = q.applyById(applicationId).executeAsOneOrNull() ?: return@transactionWithResult emptyList()
        val removed = diary.removeBatch(row.batch_uid)
        q.markApplyRemoved(now(), applicationId)
        removed
    }

    /** Undoes a [removeApplied]. */
    fun restoreApplied(applicationId: Long, removed: List<DiaryEntry>) {
        db.transaction {
            diary.revert(removed)
            q.markApplyRemoved(null, applicationId)
        }
    }

    // --- rows -------------------------------------------------------------------------------------------------

    private fun insertItem(templateId: Long, entry: NewEntry): Long {
        val n = entry.nutrients
        val w = entry.weighed
        q.insertItem(
            templateId, entry.meal.dbValue, entry.foodId, entry.recipeVersionId, entry.offCode, entry.description,
            entry.grams, entry.servings, n.kcal, n.protein, n.fat, n.carbs, entry.source, w?.state?.dbValue,
            w?.otherGrams, w?.factor, w?.source?.let(Weighed::sourceDbValue), entry.grams?.let { entry.amountUnit },
            if (entry.edited) 1 else 0, q.nextPosition(templateId).executeAsOne(),
        )
        return q.lastTemplateRowId().executeAsOne()
    }

    private fun rewrite(itemId: Long, entry: NewEntry) {
        val n = entry.nutrients
        val w = entry.weighed
        q.rewriteItem(
            entry.meal.dbValue, entry.foodId, entry.recipeVersionId, entry.offCode, entry.description, entry.grams,
            entry.servings, n.kcal, n.protein, n.fat, n.carbs, entry.source, w?.state?.dbValue, w?.otherGrams, w?.factor,
            w?.source?.let(Weighed::sourceDbValue), entry.grams?.let { entry.amountUnit }, if (entry.edited) 1 else 0, itemId,
        )
    }

    private fun sorted(items: List<Day_template_item>): List<Day_template_item> =
        items.sortedWith(compareBy({ Meal.fromDb(it.meal).ordinal }, { it.position }, { it.id }))

    private fun Day_template.toTemplate(items: List<Day_template_item>) = DayTemplate(
        id, uid, name, description, Instant.fromEpochMilliseconds(created_at), Instant.fromEpochMilliseconds(updated_at),
        items.map { it.toEntry() },
    )

    private fun Day_template_item.toEntry() = DiaryEntry(
        id, DayTemplate.ITEM_DATE, Meal.fromDb(meal), food_id, recipe_version_id, null, description, grams, kcal, protein,
        fat, carbs, source, 0, Instant.fromEpochMilliseconds(0), off_code, servings,
        Weighed.fromDb(weighed_as, other_grams, yield_factor, yield_source), amount_unit ?: Units.G, "", null, edited != 0L,
    )

    companion object {
        /** The name as it is stored: trimmed and at most [DayTemplate.MAX_NAME] long; null when nothing is left. */
        fun cleanName(name: String): String? = name.trim().take(DayTemplate.MAX_NAME).trim().takeIf { it.isNotEmpty() }

        fun cleanDescription(description: String?): String? =
            description?.trim()?.take(DayTemplate.MAX_DESCRIPTION)?.trim()?.takeIf { it.isNotEmpty() }
    }
}
