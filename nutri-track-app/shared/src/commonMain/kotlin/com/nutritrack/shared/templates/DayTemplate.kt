package com.nutritrack.shared.templates

import com.nutritrack.shared.db.Day_template
import com.nutritrack.shared.db.Day_template_item
import com.nutritrack.shared.db.Template_apply
import com.nutritrack.shared.diary.model.DiaryEntry
import com.nutritrack.shared.diary.model.Totals
import kotlinx.datetime.LocalDate
import kotlin.time.Instant

/**
 * A day kept under a name (S5-03 part 2). [items] are its entries to be, in the shape of diary entries so that the
 * day's own editing works on them: [DiaryEntry.id] is the item's id, and the date ([ITEM_DATE]) means nothing.
 */
data class DayTemplate(
    val id: Long,
    val uid: String,
    val name: String,
    val description: String?,
    val createdAt: Instant,
    val updatedAt: Instant,
    val items: List<DiaryEntry>,
) {
    val totals: Totals get() = Totals.of(items)

    companion object {
        /** The date the items carry. No diary day: a template belongs to none. */
        val ITEM_DATE = LocalDate(2000, 1, 1)
        const val MAX_NAME = 60
        const val MAX_DESCRIPTION = 200
    }
}

/** One time a template was applied: the line "Applied to 26 days on Dec 23" of its history. */
data class TemplateApplication(
    val id: Long,
    val templateId: Long,
    val batchUid: String,
    val appliedAt: Instant,
    val days: Int,
    val firstDate: LocalDate,
    val lastDate: LocalDate,
    val replaced: Boolean,
    /** "Remove these entries" was used. */
    val removedAt: Instant?,
    /** How many of the entries it wrote are still in the diary. */
    val liveEntries: Int,
)

/** A template with everything that went with it (items, history), for Undo. */
class DeletedTemplate internal constructor(
    internal val row: Day_template,
    internal val items: List<Day_template_item>,
    internal val applies: List<Template_apply>,
) {
    val name: String get() = row.name
}

/** Items taken out of a template, for Undo. */
class DeletedItems internal constructor(internal val rows: List<Day_template_item>) {
    val size: Int get() = rows.size
}
