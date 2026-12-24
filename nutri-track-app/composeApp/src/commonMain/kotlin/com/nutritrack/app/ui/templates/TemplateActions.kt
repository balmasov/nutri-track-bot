package com.nutritrack.app.ui.templates

import com.nutritrack.app.core.AppCore
import com.nutritrack.app.resources.Res
import com.nutritrack.app.resources.days_count
import com.nutritrack.app.resources.snackbar_added
import com.nutritrack.app.resources.snackbar_deleted
import com.nutritrack.app.resources.snackbar_deleted_many
import com.nutritrack.app.resources.snackbar_meal_cleared
import com.nutritrack.app.resources.snackbar_template_applied
import com.nutritrack.app.resources.snackbar_template_saved
import com.nutritrack.app.resources.snackbar_updated
import com.nutritrack.app.resources.template_apply_failed
import com.nutritrack.app.resources.template_save_nothing
import com.nutritrack.app.resources.template_save_selection_nothing
import com.nutritrack.app.ui.components.UndoSnackbar
import com.nutritrack.app.ui.diary.DiaryTexts
import com.nutritrack.app.ui.diary.EntrySheetActions
import com.nutritrack.app.ui.format.Formatters
import com.nutritrack.app.ui.text.getPluralString
import com.nutritrack.app.ui.text.getString
import com.nutritrack.shared.NutriCore
import com.nutritrack.shared.diary.DiaryService
import com.nutritrack.shared.diary.model.DiaryEntry
import com.nutritrack.shared.diary.model.Meal
import com.nutritrack.shared.food.model.FoodSource
import com.nutritrack.shared.templates.DayTemplate
import com.nutritrack.shared.templates.TemplateApplication
import com.nutritrack.shared.templates.TemplateSchedule
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDate
import org.jetbrains.compose.resources.StringResource
import kotlin.time.Instant

/**
 * What can be done with day templates (S5-03 part 2), each with its Undo snackbar: save a day, rename, delete,
 * apply to days, and take an application's entries out of the diary again. They run in the app scope, so leaving
 * the screen keeps the change and its Undo.
 */
internal class TemplateActions(
    private val app: AppCore,
    private val undo: UndoSnackbar,
    private val format: Formatters,
) {
    /** "Save day as template"; Undo deletes the template again. */
    fun saveDay(date: LocalDate, name: String, description: String?) =
        saved(Res.string.template_save_nothing) { templates.saveDay(date, name, description) }

    /** "Save as template" of a selection: these entries of [date] only. Undo deletes the template again. */
    fun saveEntries(date: LocalDate, ids: Collection<Long>, name: String, description: String?) =
        saved(Res.string.template_save_selection_nothing) { templates.saveEntries(date, ids, name, description) }

    private fun saved(nothing: StringResource, save: NutriCore.() -> DayTemplate?) = app.scope.launch {
        val saved = app.io(save)
        if (saved == null) {
            undo.inform(getString(nothing))
            return@launch
        }
        app.changed()
        if (undo.show(getString(Res.string.snackbar_template_saved, saved.name))) {
            app.io { templates.delete(saved.id) }
            app.changed()
        }
    }

    fun update(template: DayTemplate, name: String, description: String?) = app.scope.launch {
        if (!app.io { templates.update(template.id, name, description) }) return@launch
        app.changed()
        if (undo.show(getString(Res.string.snackbar_updated, name.trim()))) {
            app.io { templates.update(template.id, template.name, template.description) }
            app.changed()
        }
    }

    /** Deletes a template with its history; what it wrote into the diary stays. Undo brings all of it back. */
    fun delete(template: DayTemplate) = app.scope.launch {
        val deleted = app.io { templates.delete(template.id) } ?: return@launch
        app.changed()
        if (undo.show(getString(Res.string.snackbar_deleted, template.name))) {
            app.io { templates.restore(deleted) }
            app.changed()
        }
    }

    /** Writes the template into the diary on the days of [schedule], at once; one Undo takes all of it back. */
    fun apply(templateId: Long, schedule: TemplateSchedule, replace: Boolean) = app.scope.launch {
        val applied = app.io { templates.apply(templateId, schedule, replace) }
        if (applied == null) {
            undo.inform(getString(Res.string.template_apply_failed))
            return@launch
        }
        app.changed()
        if (undo.show(getString(Res.string.snackbar_template_applied, days(applied.days)))) {
            app.io { templates.undo(applied) }
            app.changed()
        }
    }

    /** "Remove these entries" of a line of the history; Undo puts them back. */
    fun removeApplied(application: TemplateApplication) = app.scope.launch {
        val removed = app.io { templates.removeApplied(application.id) }
        app.changed()
        if (removed.isEmpty()) return@launch
        if (undo.show(getString(Res.string.snackbar_deleted_many, removed.size))) {
            app.io { templates.restoreApplied(application.id, removed) }
            app.changed()
        }
    }

    private suspend fun days(count: Int): String = getPluralString(Res.plurals.days_count, count, format.numbers.whole(count.toDouble()))
}

/**
 * The edit sheet's actions for the items of a template: the same sheet as a diary entry has, writing into the
 * template. An item that is not saved yet ([newItem]) is added by Save.
 */
internal class TemplateItemActions(
    private val app: AppCore,
    private val undo: UndoSnackbar,
    private val templateId: Long,
) : EntrySheetActions {
    override val logged: Boolean get() = false

    override fun isNew(entry: DiaryEntry): Boolean = entry.id == NEW_ITEM

    override fun edit(entry: DiaryEntry, edit: DiaryService.EntryEdit, message: String) {
        app.scope.launch {
            if (isNew(entry)) {
                val added = app.io { templates.planItem(entry, edit)?.let { templates.addItem(templateId, it) } } ?: return@launch
                app.changed()
                if (undo.show(message)) {
                    app.io { templates.deleteItems(listOf(added.id)) }
                    app.changed()
                }
            } else {
                val before = app.io { templates.editItem(entry.id, edit) } ?: return@launch
                app.changed()
                if (undo.show(message)) {
                    app.io { templates.revertItem(before) }
                    app.changed()
                }
            }
        }
    }

    override fun delete(entry: DiaryEntry) {
        app.scope.launch {
            val deleted = app.io { templates.deleteItems(listOf(entry.id)) }
            if (deleted.size == 0) return@launch
            app.changed()
            if (undo.show(getString(Res.string.snackbar_deleted, entry.description))) {
                app.io { templates.restoreItems(deleted) }
                app.changed()
            }
        }
    }

    fun clearMeal(meal: Meal) {
        app.scope.launch {
            val cleared = app.io { templates.clearMeal(templateId, meal) }
            if (cleared.size == 0) return@launch
            app.changed()
            if (undo.show(getString(Res.string.snackbar_meal_cleared, getString(DiaryTexts.mealName(meal))))) {
                app.io { templates.restoreItems(cleared) }
                app.changed()
            }
        }
    }

    companion object {
        private const val NEW_ITEM = 0L

        /**
         * An item that is not in the template yet: nothing but its meal. The sheet makes a food with an amount of it
         * (the search chooses the food), or calories typed by hand.
         */
        fun newItem(meal: Meal) = DiaryEntry(
            id = NEW_ITEM, localDate = DayTemplate.ITEM_DATE, meal = meal, foodId = null, recipeVersionId = null,
            savedMealId = null, description = DiaryService.QUICK_ADD_DESCRIPTION, grams = null, kcal = null,
            protein = null, fat = null, carbs = null, source = FoodSource.USER.dbValue, batchId = 0,
            createdAt = Instant.fromEpochMilliseconds(0),
        )
    }
}
