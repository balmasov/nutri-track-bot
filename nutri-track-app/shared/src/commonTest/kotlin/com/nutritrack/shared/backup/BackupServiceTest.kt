package com.nutritrack.shared.backup

import com.nutritrack.shared.NutriCore
import com.nutritrack.shared.app.KcalDisplay
import com.nutritrack.shared.app.ThemeSetting
import com.nutritrack.shared.barcode.BarcodeLookupService.FoundUserProduct
import com.nutritrack.shared.barcode.UserProductService
import com.nutritrack.shared.diary.input.ParsedInput
import com.nutritrack.shared.diary.model.DisplayUnit
import com.nutritrack.shared.diary.model.Meal
import com.nutritrack.shared.food.model.FoodSource
import com.nutritrack.shared.food.model.Nutrients
import com.nutritrack.shared.food.model.OffProduct
import com.nutritrack.shared.food.model.PrepState
import com.nutritrack.shared.food.product.ProductRef
import com.nutritrack.shared.food.rawcooked.WeighedAs
import com.nutritrack.shared.goals.DailyGoals
import com.nutritrack.shared.label.LabelInput
import com.nutritrack.shared.label.ServingInput
import com.nutritrack.shared.recipe.RecipeService
import com.nutritrack.shared.recipe.VersionStatus
import com.nutritrack.shared.support.Fixtures
import com.nutritrack.shared.support.MutableClock
import com.nutritrack.shared.support.TestFoods
import com.nutritrack.shared.support.assertClose
import com.nutritrack.shared.support.testCore
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Instant

class BackupServiceTest {
    private val clock = MutableClock(Instant.parse("2026-12-02T17:00:00Z"))
    private val today = LocalDate(2026, 12, 2)
    private val yesterday = LocalDate(2026, 12, 1)

    /** A phone that has been used: every kind of user data, including a deleted entry and an unfinished recipe. */
    private fun usedPhone(): NutriCore {
        val core = testCore(clock).also(Fixtures::seed)
        core.profiles.setLanguage("ru")
        core.profiles.setDisplayUnit(DisplayUnit.OZ)
        core.profiles.setZone("Europe/Berlin")
        core.goals.save(DailyGoals.grams(2000.0, 140.0, 70.0, 200.0))
        core.appState.markOnboarded()
        core.appState.markGoalPrompted()
        core.appState.setTheme(ThemeSetting.DARK)
        core.appState.setDynamicColor(true)
        core.appState.setKcalDisplay(KcalDisplay.LEFT)
        core.weighPreferences.remember(Fixtures.RICE_RAW, WeighedAs.COOKED)

        val diary = core.diary
        diary.logFood(Fixtures.RICE_COOKED, 180.0, Meal.LUNCH, yesterday)
        // Logged by its dry weight: the state, the cooked grams and the factor come back too (schema 6).
        diary.logWeighed(assertNotNull(diary.weighed(Fixtures.BUCKWHEAT_DRY, 70.0, WeighedAs.RAW)), Meal.DINNER, yesterday)
        diary.logQuickAdd(ParsedInput.QuickAdd(350.0, 20.0, null, null), Meal.SNACK, yesterday)
        core.offProducts.upsert(listOf(OffProduct("3017620422003", "Nutella", "Ferrero", Nutrients(539.0, 6.3, 30.9, 57.5),
            "15 g", 15.0, "en:france", null, "api", 400.0)))
        diary.logProduct(assertNotNull(core.catalog.find(ProductRef.off("3017620422003"))), null, 1.0, Meal.BREAKFAST)
        val trailMix = assertIs<UserProductService.Saved>(core.userProducts.submit(UserProductService.LabelProduct(
            gtin = "0012345678905", name = "Trail mix", serving = ServingInput.Serving(40.0, "g", "1/4 cup (40g)"),
            basis = UserProductService.Basis.PER_SERVING, values = LabelInput.Values(200.0, 12.0, 18.0, 6.0),
        )))
        diary.logProduct(assertNotNull(core.catalog.find(ProductRef.food(trailMix.foodId))), 40.0, null, Meal.SNACK)
        val deleted = diary.logFood(Fixtures.BANANA_SR, 120.0, Meal.SNACK).entries.single()
        diary.delete(deleted.id)
        diary.saveMeal(yesterday, Meal.LUNCH, "Rice lunch")

        val recipes = core.recipes
        recipes.start("Buckwheat with chicken")
        recipes.addIngredient(Fixtures.BUCKWHEAT_DRY, 200.0)
        recipes.addIngredient(Fixtures.CHICKEN_RAW, 400.0)
        recipes.finishIngredients()
        recipes.chooseCookware(recipes.addCookware("Big pot", 1250.0))
        val pot = assertNotNull(recipes.finishCooking(2850.0))
        recipes.log(RecipeService.cooked(pot, 300.0), Meal.DINNER)
        recipes.addCookware("Old pan", 800.0).also(recipes::deleteCookware)
        recipes.start("Rice")
        recipes.addIngredient(Fixtures.RICE_RAW, 100.0)
        recipes.finishIngredients()
        recipes.finishCooking(290.0) // a measured yield
        recipes.start("Soup") // unfinished
        recipes.addIngredient(Fixtures.SALMON_RAW, 300.0)
        core.yields.target(Fixtures.BUCKWHEAT_DRY)?.let { core.yields.saveManual(it, 2.5) }
        return core
    }

    @Test
    fun aRestoreBringsBackEverything() = runTest {
        val old = usedPhone()
        val json = old.backup.exportJson()
        clock.advance(3.days)
        val phone = testCore(clock).also(Fixtures::seed)
        val file = phone.backup.read(json)
        val restored = phone.backup.restore(file)

        assertEquals(old.backup.currentPreview().copy(createdAt = restored.createdAt), restored)
        assertEquals(old.profiles.get(), phone.profiles.get())
        assertEquals(old.goals.get(), phone.goals.get())
        assertEquals(old.appState.get(), phone.appState.get())
        assertTrue(phone.appState.get().onboarded) // the welcome screen is skipped
        for (date in listOf(yesterday, today)) assertEquals(old.diary.day(date), phone.diary.day(date))
        assertEquals(old.diary.recent(), phone.diary.recent())
        assertEquals(old.diary.savedMeals(), phone.diary.savedMeals())
        assertEquals(old.recipes.recipes(), phone.recipes.recipes())
        assertEquals(old.recipes.cookware(), phone.recipes.cookware())
        assertEquals("Soup", phone.recipes.current()?.recipeName)
        val soup = assertNotNull(phone.recipes.current())
        assertEquals(VersionStatus.DRAFT, soup.status)
        assertEquals(old.recipes.ingredients(soup.id), phone.recipes.ingredients(soup.id))
        for (f in listOf(Fixtures.RICE_RAW, Fixtures.BUCKWHEAT_DRY)) {
            val t = assertNotNull(phone.yields.target(f))
            assertEquals(old.yields.factor(assertNotNull(old.yields.target(f))), phone.yields.factor(t))
        }
        assertEquals(WeighedAs.COOKED, phone.weighPreferences.get(Fixtures.RICE_RAW))
        assertIs<FoundUserProduct>(phone.barcodes.lookup("012345678905"))
        assertEquals(old.backup.fingerprint(), phone.backup.fingerprint())

        // The restored data keeps working: the unfinished recipe can be finished, a ready one cooked again.
        phone.recipes.finishIngredients()
        assertNotNull(phone.recipes.finishCooking(900.0))
        assertNotNull(phone.recipes.cookAgain(phone.recipes.recipes().last().recipe.id))
    }

    @Test
    fun aRestoreWorksOnAPhoneWithoutTheFoodDatabase() {
        val old = usedPhone()
        val phone = testCore(clock) // no reference foods at all
        phone.backup.restore(phone.backup.read(old.backup.exportJson()))
        assertEquals(old.diary.day(yesterday), phone.diary.day(yesterday))
        val rice = assertNotNull(phone.foods.findById(Fixtures.RICE_COOKED))
        assertEquals(old.foods.findById(Fixtures.RICE_COOKED), rice)
        assertEquals(old.recipes.recipes(), phone.recipes.recipes())
        // Logging a food that came with the backup works.
        assertClose(old.diary.day(yesterday).first().kcal ?: 0.0,
            phone.diary.logFood(Fixtures.RICE_COOKED, 180.0, Meal.LUNCH).entries.single().kcal)
    }

    @Test
    fun referenceFoodsAreMatchedByTheirSourceIdNotByRowId() {
        val old = usedPhone()
        val phone = testCore(clock)
        // The same FDC food under another row id, and another food in the row id the backup uses.
        phone.referenceData.food(TestFoods.food(5000, "Rice, white, long-grain, regular, enriched, cooked",
            FoodSource.FDC_SR_LEGACY, PrepState.COOKED, Nutrients(130.0, 2.69, 0.28, 28.17)).copy(sourceRef = Fixtures.RICE_COOKED.toString()))
        phone.referenceData.food(TestFoods.food(Fixtures.RICE_COOKED, "Something else", FoodSource.FDC_FOUNDATION,
            PrepState.RAW, Nutrients(1.0, 1.0, 1.0, 1.0)).copy(sourceRef = "999999"))
        phone.backup.restore(phone.backup.read(old.backup.exportJson()))
        val rice = phone.diary.day(yesterday).first { it.description.startsWith("Rice") }
        assertEquals(5000L, rice.foodId)
        assertEquals("Something else", phone.foods.findById(Fixtures.RICE_COOKED)?.name)
    }

    @Test
    fun aRestoreReplacesWhatThePhoneHad() {
        val old = testCore(clock).also(Fixtures::seed)
        old.diary.logFood(Fixtures.BANANA_SR, 100.0, Meal.SNACK, yesterday)
        val json = old.backup.exportJson()
        val phone = usedPhone()
        phone.backup.restore(phone.backup.read(json))
        assertEquals(1, phone.diary.day(yesterday).size)
        assertTrue(phone.diary.day(today).isEmpty())
        assertTrue(phone.recipes.recipes().isEmpty())
        assertTrue(phone.recipes.cookware().isEmpty())
        assertEquals(null, phone.recipes.current())
        assertEquals(null, phone.goals.get())
        assertEquals(false, phone.appState.get().onboarded)
        assertEquals(null, phone.weighPreferences.get(Fixtures.RICE_RAW))
        assertTrue(phone.diary.savedMeals().isEmpty())
    }

    @Test
    fun thePreviewShowsDateAndCounts() {
        val core = usedPhone()
        val preview = core.backup.read(core.backup.exportJson()).preview
        assertEquals(clock.instant, preview.createdAt)
        assertEquals(BackupFormat.VERSION, preview.formatVersion)
        assertEquals(6, preview.entries) // the deleted banana does not count
        assertEquals(2, preview.daysWithEntries)
        assertEquals(yesterday, preview.firstDate)
        assertEquals(today, preview.lastDate)
        assertEquals(3, preview.recipes) // the unfinished soup counts too
        assertEquals(1, preview.cookware)
        assertTrue(preview.hasGoal)
        assertEquals("nutritrack-backup-2026-12-02.json", BackupFormat.fileName(clock.instant))
    }

    @Test
    fun badFilesAreRefusedAndChangeNothing() {
        val core = usedPhone()
        val before = core.backup.fingerprint()
        fun reason(json: String) = assertFailsWith<BackupException> { core.backup.read(json) }.reason
        assertEquals(BackupException.Reason.NOT_A_BACKUP, reason("not json"))
        assertEquals(BackupException.Reason.NOT_A_BACKUP, reason("""{"hello":1}"""))
        assertEquals(BackupException.Reason.NOT_A_BACKUP, reason("""{"format":"nutritrack-backup","format_version":1,"data":{"entries":[{"id":1}]}}"""))
        assertEquals(BackupException.Reason.TOO_NEW, reason("""{"format":"nutritrack-backup","format_version":99}"""))
        // A file that passes parsing but points at a food it does not contain: rolled back.
        val broken = """{"format":"nutritrack-backup","format_version":1,"created_at":0,"data":{
            "recipes":[{"id":1,"name":"X","created_at":0}],
            "versions":[{"id":1,"recipe_id":1,"version_no":1,"weight_only":0,"status":"draft","created_at":0}],
            "ingredients":[{"id":1,"recipe_version_id":1,"food_id":424242,"raw_grams":10.0}]}}"""
        val file = core.backup.read(broken)
        assertFailsWith<BackupException> { core.backup.restore(file) }
        assertEquals(before, core.backup.fingerprint())
        assertEquals(6, core.backup.currentPreview().entries)
    }

    @Test
    fun theFingerprintChangesWithDataNotWithTime() {
        val core = usedPhone()
        val first = core.backup.fingerprint()
        clock.advance(5.hours)
        assertEquals(first, core.backup.fingerprint())
        core.diary.logFood(Fixtures.APRICOTS_RAW, 50.0, Meal.SNACK)
        assertNotEquals(first, core.backup.fingerprint())
    }
}
