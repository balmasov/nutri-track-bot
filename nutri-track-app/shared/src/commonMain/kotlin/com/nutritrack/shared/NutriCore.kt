package com.nutritrack.shared

import com.nutritrack.shared.app.AppStateRepository
import com.nutritrack.shared.backup.BackupService
import com.nutritrack.shared.barcode.BarcodeLookupService
import com.nutritrack.shared.barcode.UserProductService
import com.nutritrack.shared.data.FoodRepository
import com.nutritrack.shared.data.OffProductRepository
import com.nutritrack.shared.data.ReferenceDataWriter
import com.nutritrack.shared.db.NutriDatabase
import com.nutritrack.shared.diary.DiaryRepository
import com.nutritrack.shared.diary.DiaryService
import com.nutritrack.shared.diary.profile.ProfileRepository
import com.nutritrack.shared.food.off.OffApiClient
import com.nutritrack.shared.food.product.ProductCatalog
import com.nutritrack.shared.food.rawcooked.RawCookedService
import com.nutritrack.shared.food.rawcooked.WeighPreferences
import com.nutritrack.shared.food.rawcooked.YieldConversionService
import com.nutritrack.shared.food.rawcooked.YieldRepository
import com.nutritrack.shared.food.search.FoodSearchRepository
import com.nutritrack.shared.food.search.FoodSearchService
import com.nutritrack.shared.goals.GoalService
import com.nutritrack.shared.lite.EnergyDensity
import com.nutritrack.shared.recipe.RecipeRepository
import com.nutritrack.shared.recipe.RecipeSearchProvider
import com.nutritrack.shared.recipe.RecipeService
import kotlinx.datetime.TimeZone
import kotlin.time.Clock

/**
 * The app's domain logic wired together over one local database: the entry point for the Android (and later
 * iOS) UI. Calls are synchronous database work except the barcode lookup, which may ask Open Food Facts; run them
 * off the main thread.
 *
 * @param offApi null: barcodes are looked up only on the device
 */
class NutriCore(
    val database: NutriDatabase,
    offApi: OffApiClient? = null,
    val clock: Clock = Clock.System,
    deviceZone: () -> TimeZone = { TimeZone.currentSystemDefault() },
    energyDenseKcal: Double = EnergyDensity.DEFAULT_KCAL,
) {
    val foods = FoodRepository(database)
    val offProducts = OffProductRepository(database, clock)
    val profiles = ProfileRepository(database, deviceZone)
    val catalog = ProductCatalog(foods, offProducts)
    val recipeRepository = RecipeRepository(database, clock)
    val yieldRepository = YieldRepository(database)
    val rawCooked = RawCookedService(foods)
    val yields = YieldConversionService(rawCooked, yieldRepository, foods, clock)
    val diary = DiaryService(DiaryRepository(database, clock, energyDenseKcal), foods, recipeRepository, catalog, profiles, clock)
    val recipes = RecipeService(recipeRepository, diary, rawCooked, yieldRepository, clock)
    val search = FoodSearchService(FoodSearchRepository(foods), listOf(RecipeSearchProvider(recipeRepository)))
    val appState = AppStateRepository(database, clock)
    val goals = GoalService(database, diary, profiles, clock)
    val weighPreferences = WeighPreferences(database, clock)
    val backup = BackupService(database, clock)
    val barcodes = BarcodeLookupService(foods, offProducts, offApi, clock) { appState.get().offLookupEnabled }
    val userProducts = UserProductService(database, clock, energyDenseKcal)
    val referenceData = ReferenceDataWriter(database, energyDenseKcal)
}
