package com.nutritrack.shared.templates

import com.nutritrack.shared.backup.BackupException
import com.nutritrack.shared.backup.BackupFormat
import com.nutritrack.shared.backup.Phone
import com.nutritrack.shared.diary.DiaryService.EntryEdit
import com.nutritrack.shared.diary.model.Meal
import com.nutritrack.shared.food.model.Nutrients
import com.nutritrack.shared.food.rawcooked.WeighedAs
import com.nutritrack.shared.support.Fixtures
import com.nutritrack.shared.templates.TemplateSchedule.Dates
import com.nutritrack.shared.templates.TemplateSchedule.Weeks
import kotlinx.datetime.DayOfWeek.MONDAY
import kotlinx.datetime.LocalDate
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.hours

/** S5-03 part 2 in the backup (format 4): templates, their history, and the batch name on the entries they wrote. */
class TemplateBackupTest {
    private val today = LocalDate(2026, 12, 2)

    private fun phoneWithTemplates() = Phone().also { phone ->
        val diary = phone.core.diary
        diary.logFood(Fixtures.BANANA_SR, 120.0, Meal.BREAKFAST)
        diary.logWeighed(assertNotNull(diary.weighed(Fixtures.RICE_RAW, 100.0, WeighedAs.RAW)), Meal.LUNCH)
        val chicken = diary.logFood(Fixtures.CHICKEN_ROASTED, 150.0, Meal.LUNCH).entries.single()
        assertNotNull(diary.edit(chicken.id, EntryEdit(values = Nutrients(260.0, 45.0, 6.0, 1.0))))
        val saved = assertNotNull(phone.core.templates.saveDay(today, "Training day", "High carbs"))
        // A food that only a template points at: nothing in the diary or a recipe has it.
        val oil = diary.logFood(Fixtures.OIL, 10.0, Meal.DINNER).entries.single()
        assertNotNull(phone.core.templates.addItem(saved.id, oil.asNew()))
        diary.delete(oil.id)
        phone.clock.advance(1.hours)
        assertNotNull(phone.core.templates.apply(saved.id, Weeks(setOf(MONDAY), today, 2), replace = false))
        phone.clock.advance(1.hours)
        val second = assertNotNull(phone.core.templates.apply(saved.id, Dates(LocalDate(2026, 12, 9)), replace = true))
        phone.core.templates.removeApplied(second.application.id)
        assertNotNull(phone.core.templates.create("Empty for now", null, emptyList(), allowEmpty = true))
    }

    @Test
    fun templatesTheirHistoryAndTheBatchNamesComeBack() {
        val source = phoneWithTemplates()
        val json = source.backup.exportJson()
        val root = Json.parseToJsonElement(json).jsonObject
        assertEquals(BackupFormat.VERSION.toString(), root.getValue("format_version").toString())
        assertTrue(BackupFormat.VERSION >= 4, "templates are in the file since format 4")
        val data = root.getValue("data").jsonObject
        assertEquals(2, data.getValue("day_templates").jsonArray.size)
        assertEquals(4, data.getValue("day_template_items").jsonArray.size)
        assertEquals(2, data.getValue("template_applies").jsonArray.size)

        val phone = Phone()
        // Whatever the phone had before goes.
        phone.core.diary.logFood(Fixtures.WATER, 200.0, Meal.SNACK)
        assertNotNull(phone.core.templates.saveDay(today, "Old", null))
        phone.backup.restore(phone.backup.read(json))

        val expected = source.core.templates.list()
        val restored = phone.core.templates.list()
        assertEquals(listOf("Empty for now", "Training day"), restored.map { it.name })
        assertEquals(expected, restored)
        val template = restored.last()
        assertEquals(Fixtures.OIL, template.items.single { it.meal == Meal.DINNER }.foodId)
        assertTrue(template.items.single { it.foodId == Fixtures.CHICKEN_ROASTED }.edited)
        assertNotNull(template.items.single { it.foodId == Fixtures.RICE_RAW || it.weighed != null }.weighed)

        // The history, with how many of the entries are still there.
        assertEquals(source.core.templates.history(template.id), phone.core.templates.history(template.id))
        val (removed, mondays) = phone.core.templates.history(template.id)
        assertNotNull(removed.removedAt)
        assertEquals(0, removed.liveEntries)
        assertEquals(2, mondays.days)
        assertEquals(8, mondays.liveEntries)

        // The entries know which application wrote them: "Remove these entries" still works after the restore.
        val monday = LocalDate(2026, 12, 7)
        assertEquals(source.core.diary.day(monday), phone.core.diary.day(monday))
        assertTrue(phone.core.diary.day(monday).all { it.batchUid == mondays.batchUid })
        assertEquals(8, phone.core.templates.removeApplied(mondays.id).size)
        assertEquals(emptyList(), phone.core.diary.day(monday))
        assertEquals(emptyList(), phone.core.diary.day(LocalDate(2026, 12, 14)))
        // And the template can be applied again.
        assertNotNull(phone.core.templates.apply(template.id, Dates(monday), replace = false))
        assertEquals(4, phone.core.diary.day(monday).size)
    }

    @Test
    fun aFoodOnlyATemplatePointsAtIsInTheBackup() {
        val source = phoneWithTemplates()
        val phone = Phone(seed = false) // a phone without the food database
        phone.backup.restore(phone.backup.read(source.backup.exportJson()))
        val template = phone.core.templates.list().last()
        val oil = template.items.single { it.meal == Meal.DINNER }
        assertEquals("Oil, olive, salad or cooking", phone.core.foods.findById(assertNotNull(oil.foodId))?.name)
        assertEquals(source.core.templates.list().last().items.map { it.description }, template.items.map { it.description })
    }

    @Test
    fun aBackupFromBeforeTemplatesRestoresWithoutThemAndKeepsNoBatchNames() {
        val source = phoneWithTemplates()
        val root = Json.parseToJsonElement(source.backup.exportJson()).jsonObject
        val data = root.getValue("data").jsonObject
        val entries = data.getValue("entries").jsonArray.map { JsonObject(it.jsonObject - "batch_uid") }
        val before = JsonObject(
            root + ("format_version" to JsonPrimitive(3)) + ("data" to JsonObject(
                data - "day_templates" - "day_template_items" - "template_applies" +
                    ("entries" to kotlinx.serialization.json.JsonArray(entries)),
            )),
        ).toString()

        val phone = Phone()
        phone.core.diary.logFood(Fixtures.WATER, 200.0, Meal.SNACK)
        assertNotNull(phone.core.templates.saveDay(today, "Was here", null))
        val preview = phone.backup.restore(phone.backup.read(before))
        assertEquals(3, preview.formatVersion)
        assertEquals(emptyList(), phone.core.templates.list(), "a restore replaces everything, also what the file does not know")
        val monday = phone.core.diary.day(LocalDate(2026, 12, 7))
        assertEquals(4, monday.size)
        assertTrue(monday.all { it.batchUid == null })
        // Templates work on such a phone.
        assertNotNull(phone.core.templates.saveDay(LocalDate(2026, 12, 7), "Monday", null))
    }

    @Test
    fun aFileOfThisFormatIsRefusedByAnAppThatOnlyKnowsTheFormatBefore() {
        // What an app from before S5-03 does with a file of today: its reader refuses a newer format (the rule every
        // version has had), so that it never restores a diary and silently drops the templates.
        val newer = phoneWithTemplates().backup.exportJson()
            .replace("\"format_version\":${BackupFormat.VERSION}", "\"format_version\":${BackupFormat.VERSION + 1}")
        assertEquals(BackupException.Reason.TOO_NEW, assertFailsWith<BackupException> { Phone().backup.read(newer) }.reason)
    }

    @Test
    fun aPhoneWithoutTemplatesWritesEmptyLists() {
        val phone = Phone()
        phone.core.diary.logFood(Fixtures.RICE_COOKED, 180.0, Meal.LUNCH)
        val data = Json.parseToJsonElement(phone.backup.exportJson()).jsonObject.getValue("data").jsonObject
        assertEquals(0, data.getValue("day_templates").jsonArray.size)
        assertNull(data.getValue("entries").jsonArray.single().jsonObject["batch_uid"])
    }
}
