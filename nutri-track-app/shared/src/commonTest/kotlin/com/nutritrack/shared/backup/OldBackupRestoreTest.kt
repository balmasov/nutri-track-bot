package com.nutritrack.shared.backup

import com.nutritrack.shared.app.FoodMode
import com.nutritrack.shared.app.ThemeSetting
import com.nutritrack.shared.data.ServerFoodStore
import com.nutritrack.shared.diary.DiaryService
import com.nutritrack.shared.diary.input.ParsedInput
import com.nutritrack.shared.diary.model.Meal
import com.nutritrack.shared.diary.model.Units
import com.nutritrack.shared.food.model.Nutrients
import com.nutritrack.shared.food.product.ProductRef
import com.nutritrack.shared.recipe.VersionStatus
import com.nutritrack.shared.support.Fixtures
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes

/**
 * Backups written before stage 2 (format 1) have `off_lookup_enabled` in `app_states` and no `food_mode`. They must
 * still restore, and the switch becomes the mode.
 */
class OldBackupRestoreTest {
    /** Rewrites a backup of today into what the stage 1 app wrote: format 1, the old column, no mode. */
    private fun asFormat1(json: String, offLookupEnabled: Long?): String {
        val root = Json.parseToJsonElement(json).jsonObject
        assertEquals(BackupFormat.VERSION, root.getValue("format_version").jsonPrimitive.content.toInt())
        val data = root.getValue("data").jsonObject
        val states = data.getValue("app_states").jsonArray.map { state ->
            val fields = state.jsonObject.toMutableMap()
            assertNotNull(fields.remove("food_mode"))
            if (offLookupEnabled != null) fields["off_lookup_enabled"] = JsonPrimitive(offLookupEnabled)
            JsonObject(fields)
        }
        val oldData = JsonObject(data + ("app_states" to kotlinx.serialization.json.JsonArray(states)))
        return JsonObject(root + ("format_version" to JsonPrimitive(1)) + ("data" to oldData)).toString()
    }

    private fun usedPhone() = Phone().also {
        it.core.appState.markOnboarded()
        it.core.appState.setTheme(ThemeSetting.DARK)
        it.core.diary.logFood(Fixtures.RICE_COOKED, 180.0, Meal.LUNCH)
    }

    @Test
    fun aFormat1BackupWithTheLookupOnRestoresAsOnline() {
        val old = asFormat1(usedPhone().backup.exportJson(), offLookupEnabled = 1)
        val phone = Phone()
        phone.core.appState.setFoodMode(FoodMode.OFFLINE_ONLY) // whatever the phone was set to before
        val preview = phone.backup.restore(phone.backup.read(old))
        assertEquals(1, preview.entries)
        val state = phone.core.appState.get()
        assertEquals(FoodMode.ONLINE, state.foodMode)
        assertEquals(ThemeSetting.DARK, state.theme)
        assertTrue(state.onboarded)
        assertEquals(1, phone.core.diary.day(phone.core.diary.today()).size)
    }

    @Test
    fun aFormat1BackupWithTheLookupOffRestoresAsOfflineOnly() {
        // The old switch meant "barcodes do not leave this phone": such a user gets the mode with no network at all.
        val old = asFormat1(usedPhone().backup.exportJson(), offLookupEnabled = 0)
        val phone = Phone()
        phone.backup.restore(phone.backup.read(old))
        assertEquals(FoodMode.OFFLINE_ONLY, phone.core.appState.get().foodMode)
        assertTrue(phone.core.appState.get().offlineOnly)
    }

    @Test
    fun aBackupOfTodayKeepsTheMode() {
        val source = usedPhone()
        source.core.appState.setFoodMode(FoodMode.OFFLINE_ONLY)
        val json = source.backup.exportJson()
        assertTrue(json.contains("\"food_mode\":\"offline_only\""))
        assertFalse(json.contains("off_lookup_enabled")) // the old column is not written any more
        val phone = Phone()
        phone.backup.restore(phone.backup.read(json))
        assertEquals(FoodMode.OFFLINE_ONLY, phone.core.appState.get().foodMode)

        source.core.appState.setFoodMode(FoodMode.ONLINE)
        phone.backup.restore(phone.backup.read(source.backup.exportJson()))
        assertEquals(FoodMode.ONLINE, phone.core.appState.get().foodMode)
    }

    @Test
    fun aBackupWithNeitherFieldOrAnUnknownModeNeverGoesOnlineByMistake() {
        val neither = asFormat1(usedPhone().backup.exportJson(), offLookupEnabled = null)
        val phone = Phone()
        phone.backup.restore(phone.backup.read(neither))
        assertEquals(FoodMode.ONLINE, phone.core.appState.get().foodMode) // the old default: the lookup was on

        val unknown = usedPhone().backup.exportJson().replace("\"food_mode\":\"online\"", "\"food_mode\":\"mesh\"")
        phone.backup.restore(phone.backup.read(unknown))
        assertEquals(FoodMode.OFFLINE_ONLY, phone.core.appState.get().foodMode)
    }

    @Test
    fun theSwitchForDirectLookupsComesBackWithABackupAndIsOnForAFileWithoutIt() {
        // Off on the phone that wrote the backup: a restore must not turn a privacy setting back on.
        val source = usedPhone()
        source.core.appState.setDirectLookup(false)
        source.core.appState.markDirectNoticeShown()
        val json = source.backup.exportJson()
        assertTrue(json.contains("\"direct_lookup\":0"))
        val phone = Phone()
        assertTrue(phone.core.appState.get().directLookup)
        phone.backup.restore(phone.backup.read(json))
        assertFalse(phone.core.appState.get().directLookup)
        assertNotNull(phone.core.appState.get().directNoticeShownAt)

        // A backup written before the switch existed: its default, on, and the notice not shown yet.
        val root = Json.parseToJsonElement(json).jsonObject
        val data = root.getValue("data").jsonObject
        val states = data.getValue("app_states").jsonArray.map { state ->
            val fields = state.jsonObject.toMutableMap()
            assertNotNull(fields.remove("direct_lookup"))
            assertNotNull(fields.remove("direct_notice_shown_at"))
            JsonObject(fields)
        }
        val before = JsonObject(root + ("data" to JsonObject(data + ("app_states" to kotlinx.serialization.json.JsonArray(states))))).toString()
        phone.backup.restore(phone.backup.read(before))
        assertTrue(phone.core.appState.get().directLookup)
        assertNull(phone.core.appState.get().directNoticeShownAt)

        // On stays on.
        source.core.appState.setDirectLookup(true)
        phone.core.appState.setDirectLookup(false)
        phone.backup.restore(phone.backup.read(source.backup.exportJson()))
        assertTrue(phone.core.appState.get().directLookup)
    }

    @Test
    fun aBackupFromANewerAppIsStillRefused() {
        val newer = usedPhone().backup.exportJson().replace("\"format_version\":${BackupFormat.VERSION}", "\"format_version\":${BackupFormat.VERSION + 1}")
        val error = assertFailsWith<BackupException> { Phone().backup.read(newer) }
        assertEquals(BackupException.Reason.TOO_NEW, error.reason)
    }

    /** A phone with a pot on the stove: the draft was begun, and 20 minutes later cooking started. */
    private fun cookingPhone() = Phone().also {
        it.core.recipes.start("Borscht")
        it.core.recipes.addIngredient(Fixtures.CHICKEN_RAW, 500.0)
        it.clock.advance(20.minutes)
        it.core.recipes.finishIngredients()
    }

    @Test
    fun aBackupKeepsSinceWhenAPotIsCooking() {
        val source = cookingPhone()
        val cooking = assertNotNull(source.core.recipes.current())
        assertEquals(cooking.createdAt + 20.minutes, cooking.cookingSince)
        val phone = Phone()
        phone.backup.restore(phone.backup.read(source.backup.exportJson()))
        assertEquals(cooking, phone.core.recipes.current())
    }

    @Test
    fun aBackupFromBeforeCookingTimesWereStoredRestoresAndThePotIsCookingSinceItWasBegun() {
        // What the app wrote before schema version 3: recipe versions without `cooking_at` (same format version).
        val source = cookingPhone()
        val root = Json.parseToJsonElement(source.backup.exportJson()).jsonObject
        val data = root.getValue("data").jsonObject
        val versions = data.getValue("versions").jsonArray.map { version ->
            val fields = version.jsonObject.toMutableMap()
            assertNotNull(fields.remove("cooking_at"))
            JsonObject(fields)
        }
        val old = JsonObject(root + ("data" to JsonObject(data + ("versions" to kotlinx.serialization.json.JsonArray(versions))))).toString()

        val phone = Phone()
        phone.backup.restore(phone.backup.read(old))
        val cooking = assertNotNull(phone.core.recipes.current())
        assertEquals(VersionStatus.COOKING, cooking.status)
        assertNull(cooking.cookingAt)
        assertEquals(cooking.createdAt, cooking.cookingSince) // the best time known
        assertEquals(500.0, phone.core.recipes.ingredients(cooking.id).single().grams)
        // And it finishes as usual.
        assertEquals(1400.0, phone.core.recipes.finishCooking(1400.0)?.cookedWeightGrams)
    }

    @Test
    fun referenceFoodsThatComeBackWithABackupAreCompletedByTheServerLater() {
        val source = usedPhone()
        val phone = Phone(seed = false) // a new phone: no food database yet
        phone.backup.restore(phone.backup.read(source.backup.exportJson()))
        assertEquals("Rice, white, long-grain, regular, enriched, cooked", phone.core.foods.findById(Fixtures.RICE_COOKED)?.name)
        assertEquals(ServerFoodStore.Local.STUB, phone.core.serverFoods.local(Fixtures.RICE_COOKED))
        // A food that was on the phone before the restore is left as it is.
        val seeded = Phone()
        seeded.backup.restore(seeded.backup.read(source.backup.exportJson()))
        assertEquals(ServerFoodStore.Local.COMPLETE, seeded.core.serverFoods.local(Fixtures.RICE_COOKED))
    }

    @Test
    fun aBackupFromBeforeUnitsWereStoredGivesAVolumeItsMillilitres() {
        // What the app wrote before schema version 7: entries without `amount_unit`, no serving weights.
        val source = Phone()
        val cola = assertNotNull(source.core.catalog.find(ProductRef.food(Fixtures.COLA)))
        source.core.diary.logProduct(cola, 330.0, null, Meal.LUNCH)
        source.core.diary.logFood(Fixtures.RICE_COOKED, 180.0, Meal.LUNCH)
        source.core.diary.logQuickAdd(ParsedInput.QuickAdd(350.0, null, null, null), Meal.SNACK)
        val root = Json.parseToJsonElement(source.backup.exportJson()).jsonObject
        val data = root.getValue("data").jsonObject
        val entries = data.getValue("entries").jsonArray.map { entry ->
            val fields = entry.jsonObject.toMutableMap()
            fields.remove("amount_unit")
            JsonObject(fields)
        }
        val old = JsonObject(root + ("data" to JsonObject(data - "serving_weights" + ("entries" to kotlinx.serialization.json.JsonArray(entries))))).toString()

        val phone = Phone()
        phone.backup.restore(phone.backup.read(old))
        val day = phone.core.diary.day(phone.core.diary.today())
        assertEquals(listOf(Units.ML, Units.G, Units.G), day.map { it.amountUnit })
        assertEquals(330.0, day[0].grams)
        assertNull(day[2].grams)
    }

    @Test
    fun theNameOfAnEntryItsAuthorAndItsHandTypedValuesComeBackWithABackup() {
        val source = Phone()
        val diary = source.core.diary
        val plain = diary.logFood(Fixtures.RICE_COOKED, 180.0, Meal.LUNCH).entries.single()
        val typed = diary.logFood(Fixtures.BANANA_SR, 120.0, Meal.SNACK).entries.single()
        assertNotNull(diary.edit(typed.id, DiaryService.EntryEdit(values = Nutrients(111.0, 1.0, 2.0, 3.0))))
        val rice = assertNotNull(source.core.catalog.find(ProductRef.food(Fixtures.RICE_COOKED)))
        diary.logEntries(listOf(DiaryService.productEntry(rice, 90.0, null, Meal.DINNER, null).copy(author = "coach-device")), diary.today())
        val deleted = diary.logFood(Fixtures.RICE_COOKED, 50.0, Meal.DINNER).entries.single()
        diary.delete(deleted.id)

        val phone = Phone()
        phone.backup.restore(phone.backup.read(source.backup.exportJson()))
        val day = phone.core.diary.day(phone.core.diary.today())
        assertEquals(diary.day(diary.today()), day)
        // In the order of the day: lunch, dinner, snack.
        assertEquals(listOf(plain.uid, typed.uid), listOf(day[0].uid, day[2].uid))
        assertEquals(listOf(false, false, true), day.map { it.edited })
        assertEquals(listOf(null, "coach-device", null), day.map { it.author })
        assertEquals(111.0, day[2].kcal)
        assertEquals(true, phone.core.diary.byUid(deleted.uid)?.second, "a deleted entry keeps its name too")
        assertEquals(source.backup.fingerprint(), phone.backup.fingerprint())
    }

    @Test
    fun aBackupFromBeforeEntriesHadNamesGivesEachANewOne() {
        // What the app wrote before schema version 18: entries without `uid`, `author` and `edited`.
        val source = Phone()
        source.core.diary.logFood(Fixtures.RICE_COOKED, 180.0, Meal.LUNCH)
        source.core.diary.logFood(Fixtures.BANANA_SR, 120.0, Meal.SNACK)
        source.core.diary.logQuickAdd(ParsedInput.QuickAdd(350.0, null, null, null), Meal.SNACK)
        val root = Json.parseToJsonElement(source.backup.exportJson()).jsonObject
        val data = root.getValue("data").jsonObject
        val entries = data.getValue("entries").jsonArray.map { entry ->
            val fields = entry.jsonObject.toMutableMap()
            assertNotNull(fields.remove("uid"))
            assertNull(fields["author"], "the user's own entries have none")
            assertNull(fields["edited"], "only written when values were typed by hand")
            JsonObject(fields)
        }
        val old = JsonObject(root + ("data" to JsonObject(data + ("entries" to kotlinx.serialization.json.JsonArray(entries))))).toString()

        val uuid = Regex("[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}")
        val phone = Phone()
        phone.backup.restore(phone.backup.read(old))
        val day = phone.core.diary.day(phone.core.diary.today())
        val before = source.core.diary.day(source.core.diary.today())
        assertEquals(3, day.size)
        assertTrue(day.all { uuid.matches(it.uid) })
        assertEquals(3, day.map { it.uid }.toSet().size)
        assertTrue(day.none { it.uid in before.map { e -> e.uid } }, "new names, not the ones the file did not have")
        assertEquals(before.map { it.copy(uid = "") }, day.map { it.copy(uid = "") })
        assertTrue(day.none { it.edited || it.author != null })
        // And such a diary can be edited.
        assertNotNull(phone.core.diary.edit(day[0].id, DiaryService.EntryEdit(amount = DiaryService.EntryEdit.Amount(90.0))))
        assertEquals(90.0, phone.core.diary.entry(day[0].id)?.grams)
    }

    @Test
    fun theWeightOfAServingComesBackWithTheBackup() {
        val source = Phone()
        source.core.servingWeights.save(Fixtures.COLA, 340.0)
        val cola = assertNotNull(source.core.catalog.find(ProductRef.food(Fixtures.COLA)))
        source.core.diary.logProduct(cola, 330.0, null, Meal.LUNCH)

        val phone = Phone()
        phone.backup.restore(phone.backup.read(source.backup.exportJson()))
        assertEquals(340.0, phone.core.servingWeights.of(Fixtures.COLA)?.grams)
    }
}
