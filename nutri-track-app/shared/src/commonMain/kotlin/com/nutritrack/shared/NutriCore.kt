package com.nutritrack.shared

import com.nutritrack.shared.barcode.MyProductsService
import com.nutritrack.shared.food.rawcooked.MyYieldsService
import com.nutritrack.shared.report.WeeklyReportService
import com.nutritrack.shared.templates.TemplateService
import com.nutritrack.shared.app.AppStateRepository
import com.nutritrack.shared.app.FoodMode
import com.nutritrack.shared.backup.BackupService
import com.nutritrack.shared.barcode.BarcodeLookupService
import com.nutritrack.shared.barcode.ScanLookup
import com.nutritrack.shared.barcode.UserProductSearchProvider
import com.nutritrack.shared.barcode.UserProductService
import com.nutritrack.shared.data.Diagnostics
import com.nutritrack.shared.data.FoodRepository
import com.nutritrack.shared.data.OffProductRepository
import com.nutritrack.shared.data.ReferenceDataWriter
import com.nutritrack.shared.data.ServerFoodStore
import com.nutritrack.shared.db.NutriDatabase
import com.nutritrack.shared.diary.DiaryRepository
import com.nutritrack.shared.diary.DiaryService
import com.nutritrack.shared.diary.profile.ProfileRepository
import com.nutritrack.shared.food.product.ProductCatalog
import com.nutritrack.shared.food.product.ServingWeights
import com.nutritrack.shared.food.rawcooked.RawCookedService
import com.nutritrack.shared.food.rawcooked.WeighPreferences
import com.nutritrack.shared.food.rawcooked.YieldConversionService
import com.nutritrack.shared.food.rawcooked.YieldRepository
import com.nutritrack.shared.food.search.FoodSearchRepository
import com.nutritrack.shared.food.search.FoodSearchService
import com.nutritrack.shared.food.search.UsedBrandedSearchProvider
import com.nutritrack.shared.food.source.FoodSearchCoordinator
import com.nutritrack.shared.food.source.LocalFoodSource
import com.nutritrack.shared.food.source.RemoteFoodSource
import com.nutritrack.shared.goals.GoalService
import com.nutritrack.shared.lite.EnergyDensity
import com.nutritrack.shared.lite.LiteOffer
import com.nutritrack.shared.lite.LiteOfferRule
import com.nutritrack.shared.net.AppHttp
import com.nutritrack.shared.net.AppStatusCheck
import com.nutritrack.shared.net.AppStatusStore
import com.nutritrack.shared.export.DiaryCsvExport
import com.nutritrack.shared.net.FoodApi
import com.nutritrack.shared.net.PackMirrorApi
import com.nutritrack.shared.net.RequestLog
import com.nutritrack.shared.reminder.ReminderService
import com.nutritrack.shared.net.ServerAccess
import com.nutritrack.shared.p2.P2Service
import com.nutritrack.shared.p2.identity.MemorySeedVault
import com.nutritrack.shared.p2.identity.SeedVault
import com.nutritrack.shared.packs.PackFiles
import com.nutritrack.shared.packs.PackManager
import com.nutritrack.shared.packs.PackOffers
import com.nutritrack.shared.direct.DirectLookup
import com.nutritrack.shared.direct.LookupFallback
import com.nutritrack.shared.net.OpenFoodFactsApi
import com.nutritrack.shared.packs.PackRemote
import com.nutritrack.shared.packs.PackSignature
import com.nutritrack.shared.packs.PackStorage
import com.nutritrack.shared.recipe.RecipeRepository
import com.nutritrack.shared.recipe.RecipeSearchProvider
import com.nutritrack.shared.recipe.RecipeService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.datetime.TimeZone
import kotlin.time.Clock

/**
 * The app's domain logic wired together over one local database: the entry point for the Android (and later
 * iOS) UI. Calls are synchronous database work except those that may ask our server (food search, opening a
 * food the server found, barcode lookup, packs); run them off the main thread.
 *
 * The network: our server is the host the app talks to, through the one HTTP client of [AppHttp]. While it cannot be
 * reached, two things may go elsewhere: a pack download (the mirror) and a lookup in Open Food Facts
 * ([directLookup]). In offline-only mode ([FoodMode.OFFLINE_ONLY]) that client refuses every request, so nothing
 * here opens a connection.
 *
 * @param server null: a build (or test) without a server; everything works on the phone's own data
 * @param packStorage the phone's folder for pack files, for the pack that comes inside the app; by default the
 *   server's ([ServerAccess.packDirectory]), so a build without a server has to give it
 * @param seedVault where the P2 seed is kept (Android: wrapped by the Keystore); never inside the database
 */
class NutriCore(
    val database: NutriDatabase,
    server: ServerAccess? = null,
    val clock: Clock = Clock.System,
    deviceZone: () -> TimeZone = { TimeZone.currentSystemDefault() },
    /** The energy-dense threshold of lite mode, kcal per 100 g: configuration (the build's `LITE_ENERGY_DENSE_KCAL`). */
    val energyDenseKcal: Double = EnergyDensity.DEFAULT_KCAL,
    liteOfferRule: LiteOfferRule = LiteOfferRule.DEFAULT,
    seedVault: SeedVault = MemorySeedVault(),
    /** Where the version check runs beside the food calls ([AppStatusCheck]). */
    backgroundScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
    packStorage: PackStorage? = server?.let { PackStorage(PackFiles(it.packDirectory), it.openPack) },
    /** Takes what the app handled by itself and did not show ([Diagnostics]); kept on the phone by the platform. */
    diagnostics: Diagnostics = Diagnostics.None,
) {
    val foods = FoodRepository(database)
    val offProducts = OffProductRepository(database, clock)
    val profiles = ProfileRepository(database, deviceZone)
    val servingWeights = ServingWeights(database, clock)
    val catalog = ProductCatalog(foods, offProducts, servingWeights)
    val recipeRepository = RecipeRepository(database, clock)
    val yieldRepository = YieldRepository(database)
    val rawCooked = RawCookedService(foods)
    val yields = YieldConversionService(rawCooked, yieldRepository, foods, clock)

    /** My yields: the user's raw → cooked factors, food by food. */
    val myYields = MyYieldsService(database, foods, clock)
    val diary = DiaryService(DiaryRepository(database, clock, energyDenseKcal), foods, recipeRepository, catalog, profiles, yields, clock)

    /** Meal reminders (UX 5.4): the settings, the skip rule and the next time; the platform schedules the alarms. */
    val reminders = ReminderService(database, diary, profiles, clock)

    /** Export CSV (U19): the diary of a date range as a spreadsheet file. */
    val csvExport = DiaryCsvExport(database, profiles)
    val recipes = RecipeService(recipeRepository, diary, rawCooked, yieldRepository, clock)
    val search = FoodSearchService(
        FoodSearchRepository(foods),
        listOf(RecipeSearchProvider(recipeRepository), UserProductSearchProvider(foods), UsedBrandedSearchProvider(foods)),
    )
    val appState = AppStateRepository(database, clock)
    val goals = GoalService(database, diary, profiles, clock)

    /** The week of the Report tab: aggregates over the days with entries. */
    val report = WeeklyReportService(diary, goals, profiles)
    val weighPreferences = WeighPreferences(database, clock)
    val backup = BackupService(database, clock)
    val templates = TemplateService(database, diary, clock)
    val liteOffer = LiteOffer(database, diary, profiles, clock, liteOfferRule)
    val userProducts = UserProductService(database, clock, energyDenseKcal)

    /** My products: the user's label products, edited in place, deleted softly. */
    val myProducts = MyProductsService(database, energyDenseKcal, clock)
    val referenceData = ReferenceDataWriter(database, energyDenseKcal)

    private val offlineOnly: () -> Boolean = { appState.get().offlineOnly }

    /** What the server said about this version of the app: update required, newer version, notice. */
    val appStatus = AppStatusStore(database, server?.config?.appVersionCode, clock)
    private val http = server?.let { AppHttp(it.config, it.engine, it.closeConnections, appStatus::updateRequired, offlineOnly) }

    /** Privacy's activity log: the requests sent to our server since the app started (memory only). */
    val requestLog = RequestLog(clock)
    private val api = http?.let {
        FoodApi(it, requestLog, AppStatusCheck(it, appStatus, requestLog, clock, offlineOnly, backgroundScope))
    }

    /**
     * Coach and student (P2): keys, the relay, contacts. Loads libsodium only when used; with coach mode off and no
     * coach connected, it never calls the relay.
     */
    val p2 = P2Service(database, http, seedVault, clock, diary)

    init {
        goals.planGoals = { p2.plans.goalsFor(it) }
    }

    /** True when this build has a server address: online search and packs exist. */
    val hasServer: Boolean = server != null

    /** True when this build downloads packs from the mirror (GitHub) while our server cannot be reached. */
    val hasPackMirror: Boolean = server?.config?.packMirror != null

    /** Our server's page with the privacy policy, for the browser; the app itself does not load it. */
    val privacyPolicyUrl: String? = server?.let { it.config.root + "/privacy" }

    /** Rows from the server stored on the phone (cache-on-use). */
    val serverFoods = ServerFoodStore(database, energyDenseKcal, diagnostics)
    val localFoods = LocalFoodSource(search, foods, offProducts)
    val remoteFoods: RemoteFoodSource? = api?.let { RemoteFoodSource(it, serverFoods, foods, offProducts) }

    /** Food search for the screens: the phone first, then our server unless the app is offline-only. */
    val foodSearch = FoodSearchCoordinator(localFoods, remoteFoods, offlineOnly, serverFoods::onDevice)
    val barcodes = BarcodeLookupService(localFoods, remoteFoods, offProducts, clock, offlineOnly)

    /**
     * Open Food Facts asked by the phone itself, the last step of a lookup while our server is not there. Never in
     * offline-only mode, never with Privacy's switch off.
     */
    val directLookup = DirectLookup(http?.let { OpenFoodFactsApi(it, requestLog, clock) }, appState, offProducts, offlineOnly)

    /** The scanner's lookup: [barcodes] with the scanner's states, the loaded product and the one-time notice. */
    val scanLookup = ScanLookup(barcodes, catalog, appState, directLookup)
    val packs = PackManager(
        database,
        if (server != null && api != null && http != null) {
            PackRemote(
                api, PackFiles(server.packDirectory), server.openPack,
                mirror = PackMirrorApi(http, requestLog).takeIf { it.available }, signature = PackSignature(server.packKeys),
            )
        } else {
            null
        },
        clock, offlineOnly, energyDenseKcal, local = packStorage, diagnostics = diagnostics,
    )

    /** The offer to download databases where a lookup fails because our server cannot be reached. */
    val packOffers = PackOffers(
        database, clock,
        canDownload = { hasServer && !offlineOnly() && !appStatus.updateRequired() },
        installed = packs::installed,
        published = packs::published,
    )

    /** What follows a lookup our server did not answer: the offer of the databases, then Open Food Facts directly. */
    val lookupFallback = LookupFallback(packOffers, directLookup)

    /**
     * Changes where foods are searched ([FoodMode]). Going offline-only also closes the connections to our server
     * that are still open from the online mode, so nothing is exchanged from then on.
     */
    fun setFoodMode(mode: FoodMode) {
        appState.setFoodMode(mode)
        applyFoodMode()
    }

    /** To call after the mode may have changed in another way (a restored backup): offline-only closes connections. */
    fun applyFoodMode() {
        if (offlineOnly()) http?.disconnect()
    }

    /**
     * Makes a food usable before it is opened or logged: a reference food our server found is stored on the phone
     * with its portions, label serving, aliases and raw/cooked pairs (cache-on-use), so the diary, Recent, recipes
     * and the offline mode work with it from then on. Foods that are on the phone completely cost nothing; in
     * offline-only mode nothing is asked.
     *
     * @return false when the food is not on the phone and could not be fetched
     */
    suspend fun cacheFood(foodId: Long): Boolean {
        if (foodId >= UserProductService.USER_ID_BASE) return foods.findById(foodId) != null
        val remote = remoteFoods
        if (remote == null || offlineOnly()) return serverFoods.local(foodId) != ServerFoodStore.Local.MISSING
        return remote.cache(foodId)
    }
}
