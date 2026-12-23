package com.nutritrack.shared.packs

import app.cash.sqldelight.db.SqlDriver
import com.nutritrack.shared.NutriCore
import com.nutritrack.shared.app.FoodMode
import com.nutritrack.shared.barcode.BarcodeLookupService
import com.nutritrack.shared.barcode.UserProductService
import com.nutritrack.shared.data.DriverFactory
import com.nutritrack.shared.data.ServerFoodStore
import com.nutritrack.shared.db.NutriDatabase
import com.nutritrack.shared.db.Off_product
import com.nutritrack.shared.diary.model.Meal
import com.nutritrack.shared.food.model.FoodSource
import com.nutritrack.shared.diary.model.NewEntry
import com.nutritrack.shared.food.model.Nutrients
import com.nutritrack.shared.food.model.PrepState
import com.nutritrack.shared.food.product.ProductRef
import com.nutritrack.shared.food.rawcooked.WeighedAs
import com.nutritrack.shared.food.source.FoodSearchState
import com.nutritrack.shared.label.LabelInput
import com.nutritrack.shared.label.ServingInput
import com.nutritrack.shared.support.FakeServer
import com.nutritrack.shared.support.MutableClock
import com.nutritrack.shared.support.OLDEST_SQLITE_MAX_PARAMETERS
import com.nutritrack.shared.support.TestFoods
import com.nutritrack.shared.support.testCore
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import java.io.File
import java.nio.file.Files
import java.util.zip.GZIPInputStream
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.days
import kotlin.time.Instant

/**
 * Offline packs end to end on the JVM: a fixture pack built with the app's own schema ([PackFixture]), served by
 * the fake server, downloaded into a real folder and imported into the app's database.
 */
class PackManagerTest {
    private val folder: File = Files.createTempDirectory("nutritrack-packs").toFile()
    private val work: File = Files.createTempDirectory("nutritrack-fixtures").toFile()
    private val clock = MutableClock()
    private val server = FakeServer()
    private val core = testCore(clock, access())

    /** The app's access to the fake server; its pack lists are signed with the key of the tests. */
    private fun access(openPack: (String) -> SqlDriver = DriverFactory()::openPack) =
        server.access(folder.absolutePath, openPack, packKeys = listOf(TestPackKeys.server.public))

    /** The name a download of [pack] has in the phone's folder: version and the start of the file's checksum. */
    private fun archiveName(pack: PackFixture) = "${pack.kind.id}-${pack.entry.version}-${pack.entry.sha256.take(12)}.sqlite.gz"
    private val packs = core.packs
    private val q get() = core.database.foodQueries

    @AfterTest
    fun cleanUp() {
        folder.deleteRecursively()
        work.deleteRecursively()
    }

    private fun food(
        id: Long, name: String, kcal: Double?, source: FoodSource = FoodSource.FDC_SR_LEGACY,
        state: PrepState = PrepState.UNKNOWN, brand: String? = null,
    ) = TestFoods.food(id, name, source, state, Nutrients(kcal, null, null, null), brand)

    /** The basic pack, first version: six foods with portions, aliases, a raw/cooked pair and a brand word. */
    private fun genericV1() = PackFixture(PackKind.GENERIC, "2026-12-13.1").build(work) {
        foods.transaction {
            food(food(1, "Rice, white, raw", 365.0, state = PrepState.RAW))
            food(food(2, "Rice, white, cooked", 130.0, state = PrepState.COOKED))
            food(food(3, "Buckwheat groats, roasted, dry", 346.0, state = PrepState.DRY))
            food(food(4, "Oil, olive", 884.0))
            food(food(5, "Banana, raw (2019)", 89.0, FoodSource.FDC_FOUNDATION), active = false)
            food(food(6, "Banana, raw", 90.0, FoodSource.FDC_FOUNDATION))
            portion(1, "1 cup", 185.0, isDefault = true, seq = 1)
            portion(2, "1 cup", 158.0, isDefault = true, seq = 1)
            portion(6, "1 medium", 118.0, isDefault = true, seq = 1)
            alias(1, "ru", "рис")
            alias(2, "ru", "рис")
            alias(3, "ru", "гречка")
            rawCookedPair(1, 2, "cooked", 2.8, "fdc_sr_legacy:water_balance")
            brandWord("nature valley")
        }
        db.foodQueries.setSupersededBy(supersededBy = 6, id = 5)
    }

    /** The next version: food 1 changed, 2 and 4 are gone, 7 is new, the child rows differ. */
    private fun genericV2() = PackFixture(PackKind.GENERIC, "2026-12-20.1").build(work) {
        foods.transaction {
            food(food(1, "Rice, white, long-grain, raw", 366.0, state = PrepState.RAW))
            food(food(3, "Buckwheat groats, roasted, dry", 346.0, state = PrepState.DRY))
            food(food(5, "Banana, raw (2019)", 89.0, FoodSource.FDC_FOUNDATION), active = false)
            food(food(6, "Banana, raw", 90.0, FoodSource.FDC_FOUNDATION))
            food(food(7, "Lentils, raw", 352.0, state = PrepState.RAW))
            portion(1, "1 cup", 190.0, isDefault = true, seq = 1)
            portion(1, "1 tbsp", 12.0, seq = 2)
            portion(7, "1 cup", 192.0, isDefault = true, seq = 1)
            alias(1, "ru", "рис длиннозерный")
            alias(3, "ru", "гречка")
            brandWord("coca cola")
        }
    }

    private fun branded() = PackFixture(PackKind.BRANDED, "2026-12-13.1").build(work) {
        foods.transaction {
            food(food(100, "Crunchy Granola, Oats & Honey", 471.0, FoodSource.FDC_BRANDED, PrepState.AS_SOLD, "Nature Valley"))
            food(food(101, "Cola", 42.0, FoodSource.FDC_BRANDED, PrepState.AS_SOLD, "Coca-Cola"))
            brandedServing(100, 51.0, "g", "2 BARS", Nutrients(230.0, 4.0, 8.0, 37.0), packageSize = 253.0)
            barcode("0041143051603", 100)
            portion(100, "2 bars", 51.0, isDefault = true, seq = 1)
        }
    }

    private fun offUs() = PackFixture(PackKind.OFF_US, "2026-12-13.1").build(work) {
        db.offQueries.upsertOffProduct(
            Off_product("70000000031", "Test oat bites", "Acme", 400.0, 10.0, 15.0, 60.0, null, null, null,
                "1 pouch (30 g)", 30.0, "en:united-states", 1733000000, "dump", null, 1765500000000),
        )
        db.offQueries.upsertOffProduct(
            Off_product("70000000048", "Test granola", "Acme", 450.0, null, null, null, null, null, null,
                null, null, "en:united-states", 1733000000, "dump", 300.0, 1765500000000),
        )
    }

    private fun publish(vararg fixtures: PackFixture) {
        server.manifest = PackFixture.manifest(*fixtures.map { it.entry }.toTypedArray())
        fixtures.forEach { server.files[it.entry.path] = it.bytes }
    }

    private fun unpacked(fixture: PackFixture): File = File(work, "unpacked-${fixture.kind.id}.sqlite").also { out ->
        GZIPInputStream(fixture.bytes.inputStream()).use { input -> out.outputStream().use { input.copyTo(it) } }
    }

    private fun name(id: Long) = q.foodById(id).executeAsOneOrNull()?.name_en
    private fun active(id: Long) = q.foodById(id).executeAsOneOrNull()?.active == 1L
    private fun state(kind: PackKind = PackKind.GENERIC) = packs.state.value.of(kind)
    private fun filesLeft() = folder.list()!!.toList()

    private val trailMix = UserProductService.LabelProduct(
        gtin = "0012345678905", name = "Trail mix", serving = ServingInput.Serving(40.0, "g", "1/4 cup (40g)"),
        basis = UserProductService.Basis.PER_SERVING, values = LabelInput.Values(200.0, 12.0, 18.0, 6.0),
    )

    @Test
    fun aPackIsDownloadedCheckedAndImported() = runTest {
        val pack = genericV1()
        publish(pack)
        assertEquals(PacksState.EMPTY.packs, packs.refresh().packs) // nothing known yet
        assertTrue(packs.checkForUpdates())
        assertEquals(pack.entry, state().available)
        assertNull(state().installed)
        assertEquals(clock.instant, packs.state.value.checkedAt)

        assertEquals(PackOutcome.INSTALLED, packs.install(PackKind.GENERIC))

        // the foods, as the pack has them
        assertEquals("Rice, white, raw", name(1))
        assertEquals("fdc_sr_legacy", q.foodById(1).executeAsOne().source)
        assertEquals("1", q.foodById(1).executeAsOne().source_ref)
        assertEquals(365.0, core.foods.findById(1)?.per100?.kcal)
        assertNull(core.foods.findById(1)?.per100?.protein) // unknown in the pack: unknown on the phone, not 0
        assertEquals(185.0, core.foods.defaultPortion(1)?.gramWeight)
        assertEquals(2.8, core.foods.pairsOfFood(1).single().yieldFactor)
        assertTrue(core.foods.containsAnyBrandWord(listOf("nature valley")))
        assertFalse(active(5)) // a food its source dropped comes switched off
        assertEquals(6, q.foodById(5).executeAsOne().superseded_by)
        assertEquals(ServerFoodStore.Local.COMPLETE, core.serverFoods.local(3))

        // what is recorded about the pack
        val installed = assertNotNull(state().installed)
        assertEquals("2026-12-13.1", installed.version)
        assertEquals(Instant.fromEpochMilliseconds(PackFixture.BUILT_AT), installed.builtAt)
        assertEquals(clock.instant, installed.installedAt)
        assertEquals(pack.bytes.size.toLong(), installed.size)
        assertEquals(
            mapOf("food" to 6L, "food_portion" to 3L, "food_alias" to 3L, "raw_cooked_pair" to 1L, "brand_word" to 1L),
            installed.rowCounts,
        )
        assertEquals("CC0-1.0", installed.licence)
        assertEquals("USDA FoodData Central", installed.attribution)
        assertFalse(state().updateAvailable)
        assertEquals(PackActivity.Idle, state().activity)
        assertEquals(1, packs.state.value.installedCount)
        assertTrue(packs.installed(PackKind.GENERIC))

        // the downloaded files are gone; the server saw the manifest twice and one download
        assertEquals(emptyList(), filesLeft())
        assertEquals(listOf("/api/app/v1/packs/manifest", "/api/app/v1/packs/manifest", pack.entry.path), server.paths)
    }

    @Test
    fun energyDenseIsRecomputedWithTheAppsThresholdOnImport() = runTest {
        val pack = genericV1()
        publish(pack)
        // In the file the flags are the server's (from 250 kcal): rice 365, buckwheat 346 and oil 884 are marked.
        val inFile = DriverFactory().openPack(unpacked(pack).absolutePath)
        val flags = NutriDatabase(inFile).packQueries.packFoods(0, 100).executeAsList().associate { it.id to it.energy_dense }
        inFile.close()
        assertEquals(mapOf(1L to 1L, 2L to 0L, 3L to 1L, 4L to 1L, 5L to 0L, 6L to 0L), flags)

        val strict = NutriCore(core.database, access(), clock, energyDenseKcal = 400.0)
        assertEquals(PackOutcome.INSTALLED, strict.packs.install(PackKind.GENERIC))
        // On the phone only oil (884 kcal) is above this app's 400.
        assertEquals(listOf(4L), (1L..6L).filter { core.foods.findById(it)!!.energyDense })

        // An update of foods that are already here recomputes the flag too, and with the configured threshold.
        val lenient = NutriCore(core.database, access(), clock, energyDenseKcal = 350.0)
        publish(genericV2())
        assertEquals(PackOutcome.INSTALLED, lenient.packs.install(PackKind.GENERIC))
        assertTrue(lenient.foods.findById(1)!!.energyDense) // 366 kcal, updated in place
        assertTrue(lenient.foods.findById(7)!!.energyDense) // 352 kcal, new
        assertFalse(lenient.foods.findById(3)!!.energyDense) // 346 kcal
    }

    @Test
    fun afterInstallingTheBasicPackSearchWorksWithNoNetworkAtAll() = runTest {
        publish(genericV1())
        assertEquals(PackOutcome.INSTALLED, packs.install(PackKind.GENERIC))
        core.appState.setFoodMode(FoodMode.OFFLINE_ONLY)
        val before = server.seen.size

        val russian = core.foodSearch.search("гречка", "ru", 40).toList().single()
        assertEquals(FoodSearchState.Server.NOT_ASKED, russian.server)
        assertEquals(listOf(3L), russian.results.map { it.id })
        val english = core.foodSearch.search("rice", "en", 40).toList().single()
        assertEquals(setOf(1L, 2L), english.results.map { it.id }.toSet())
        assertTrue(core.cacheFood(1))
        core.diary.logProduct(assertNotNull(core.catalog.find(ProductRef.food(1))), 80.0, null, Meal.LUNCH)
        assertFalse(packs.checkForUpdates())
        assertEquals(PackOutcome.OFFLINE_ONLY, packs.install(PackKind.GENERIC))

        assertEquals(before, server.seen.size) // zero requests
    }

    @Test
    fun anUpdateChangesFoodsInPlaceSwitchesMissingOnesOffAndKeepsWhatTheUserRefersTo() = runTest {
        publish(genericV1())
        packs.install(PackKind.GENERIC)
        // The user's own data around the pack's foods.
        val entry = core.diary.logFood(2, 150.0, Meal.DINNER).entries.single() // food 2 will leave the pack
        core.recipes.start("Fried rice")
        core.recipes.addIngredient(1, 200.0)
        core.recipes.addIngredient(4, 15.0) // food 4 will leave the pack too
        val own = assertIs<UserProductService.Saved>(core.userProducts.submit(trailMix))
        // A food of the same source that came from the server on use and is in no version of the pack.
        core.serverFoods.storeStub(FakeServer.food(50, "Quinoa, cooked", 120.0))

        publish(genericV2())
        clock.advance(7.days)
        assertTrue(packs.checkForUpdates())
        assertTrue(state().updateAvailable)
        assertEquals("2026-12-13.1", state().installed?.version)
        assertEquals("2026-12-20.1", state().available?.version)

        assertEquals(PackOutcome.INSTALLED, packs.install(PackKind.GENERIC))

        // upsert by id
        assertEquals("Rice, white, long-grain, raw", name(1))
        assertEquals(366.0, core.foods.findById(1)?.per100?.kcal)
        assertEquals("Lentils, raw", name(7))
        assertTrue(active(1) && active(3) && active(6) && active(7))
        // missing from the pack: switched off, never deleted
        assertEquals("Rice, white, cooked", name(2))
        assertEquals("Oil, olive", name(4))
        assertEquals("Quinoa, cooked", name(50))
        assertFalse(active(2) || active(4) || active(50))
        // what refers to them still does, with the values of the day it was logged
        val kept = assertNotNull(core.diary.entry(entry.id))
        assertEquals(2, kept.foodId)
        assertEquals(195.0, kept.kcal)
        assertEquals(listOf(1L, 4L), core.recipes.ingredients(core.recipes.current()!!.id).map { it.foodId })
        // child rows are the new pack's, without leftovers or duplicates
        assertEquals(listOf("1 cup" to 190.0, "1 tbsp" to 12.0), core.foods.portions(1).map { it.description to it.gramWeight })
        assertEquals(emptyList(), core.foods.portions(2))
        assertEquals(emptyList(), core.foods.portions(6)) // the new version has no portion for it
        assertEquals(listOf(1L to "рис длиннозерный"), core.foods.aliasCandidates("%рис%"))
        assertEquals(emptyList(), core.foods.pairsOfFood(1))
        assertFalse(core.foods.containsAnyBrandWord(listOf("nature valley")))
        assertTrue(core.foods.containsAnyBrandWord(listOf("coca cola")))
        assertNull(q.foodById(5).executeAsOne().superseded_by) // the new version does not say it any more
        // the user's own product is not the pack's business
        assertEquals("Trail mix", name(own.foodId))
        assertTrue(active(own.foodId))
        assertEquals(40.0, core.foods.defaultPortion(own.foodId)?.gramWeight)

        val installed = assertNotNull(state().installed)
        assertEquals("2026-12-20.1", installed.version)
        assertEquals(clock.instant, installed.installedAt)
        assertFalse(state().updateAvailable)
        assertEquals(emptyList(), filesLeft())
    }

    @Test
    fun aFailedImportLeavesEverythingAsItWas() = runTest {
        publish(genericV1())
        packs.install(PackKind.GENERIC)
        core.diary.logFood(2, 150.0, Meal.DINNER)

        // A pack whose last food does not belong in it: the rows before it are written, then the import fails.
        val bad = PackFixture(PackKind.GENERIC, "2026-12-20.1").build(work) {
            foods.transaction {
                food(food(1, "CHANGED", 1.0))
                food(food(8, "NEW", 1.0))
                portion(8, "1 cup", 100.0)
                food(food(900, "A branded food in the basic pack", 100.0, FoodSource.FDC_BRANDED))
            }
        }
        publish(bad)
        assertEquals(PackOutcome.FAILED, packs.install(PackKind.GENERIC))
        assertEquals(PackActivity.Failed(PackFailure.DAMAGED), state().activity)

        assertEquals("Rice, white, raw", name(1))
        assertNull(name(8))
        assertNull(name(900))
        assertTrue(active(2) && active(3) && active(4))
        assertEquals(185.0, core.foods.defaultPortion(1)?.gramWeight) // the child rows were deleted first: they are back
        assertEquals(1, core.foods.pairsOfFood(1).size)
        assertEquals(listOf(3L to "гречка"), core.foods.aliasCandidates("%греч%"))
        assertTrue(core.foods.containsAnyBrandWord(listOf("nature valley")))
        assertEquals(6, q.foodById(5).executeAsOne().superseded_by)
        assertEquals("2026-12-13.1", state().installed?.version)
        assertEquals(emptyList(), filesLeft()) // the unpacked file is removed, and so is the archive that cannot be installed

        packs.clearActivity(PackKind.GENERIC)
        assertEquals(PackActivity.Idle, state().activity)
    }

    @Test
    fun anImportThatIsInterruptedHalfWayRollsBack() {
        core.serverFoods.storeStub(FakeServer.food(50, "Quinoa, cooked", 120.0))
        val importer = PackImporter(core.database, clock, 400.0, NutriDatabase.Schema.version)
        val pack = DriverFactory().openPack(unpacked(genericV1()).absolutePath)
        var pages = 0
        val progress = mutableListOf<Pair<Long, Long>>()
        // The app is closed (its job is cancelled) when the foods and the portions are written.
        assertFailsWith<CancellationException> {
            importer.import(PackKind.GENERIC, pack, 1, null, onProgress = { rows, total -> progress.add(rows to total) }, cancelled = { ++pages > 2 })
        }
        pack.close()
        assertEquals(listOf(6L to 14L, 9L to 14L), progress)

        assertNull(name(1))
        assertEquals(1, q.countFoodsOfSources(PackKind.GENERIC.sources).executeAsOne()) // only the food that was here
        assertTrue(active(50))
        assertEquals(ServerFoodStore.Local.STUB, core.serverFoods.local(50))
        assertEquals(emptyList(), core.foods.portions(1))
        assertFalse(packs.installed(PackKind.GENERIC))
    }

    @Test
    fun anInstallThatIsStoppedWhileImportingKeepsTheDownloadedFile() = runTest {
        val pack = genericV1()
        publish(pack)
        // The system ends the background work (or the user cancels) when the import is about to begin.
        var stop: (() -> Unit)? = null
        val openPack = { path: String ->
            stop?.invoke()
            DriverFactory().openPack(path)
        }
        val stoppable = testCore(clock, access(openPack))
        val job = launch { stoppable.packs.install(PackKind.GENERIC) }
        stop = { job.cancel() }
        job.join()

        assertTrue(job.isCancelled)
        assertEquals(listOf(archiveName(pack)), filesLeft()) // the archive stays, the unpacked file is gone
        assertEquals(0, stoppable.database.foodQueries.countFoodsOfSources(PackKind.GENERIC.sources).executeAsOne())
        assertEquals(PackActivity.Idle, stoppable.packs.state.value.of(PackKind.GENERIC).activity)

        // The next run imports the file that is here: only the manifest is read from the server.
        stop = null
        val requests = server.seen.size
        assertEquals(PackOutcome.INSTALLED, stoppable.packs.install(PackKind.GENERIC))
        assertEquals(listOf("/api/app/v1/packs/manifest"), server.paths.drop(requests))
        assertEquals("Rice, white, raw", stoppable.database.foodQueries.foodById(1).executeAsOne().name_en)
        assertEquals(emptyList(), filesLeft())
    }

    @Test
    fun aPackWithMoreFoodsInAPageThanOneStatementTakesIsInstalledAndUpdated() = runTest {
        // Android 8 to 11: a statement takes at most 999 parameters. The test database has the same limit.
        assertFailsWith<Exception> { q.existingFoodIds((1L..OLDEST_SQLITE_MAX_PARAMETERS + 1L).toList()).executeAsList() }
        val many = 1100L
        fun big(version: String, kcal: Double) = PackFixture(PackKind.GENERIC, version).build(work) {
            foods.transaction { for (id in 1..many) food(food(id, "Food $id", kcal)) }
        }

        publish(big("2026-12-13.1", 100.0))
        assertEquals(PackOutcome.INSTALLED, packs.install(PackKind.GENERIC)) // none is on the phone: 1000 new ids in the first page
        assertEquals(many, q.countFoodsOfSources(PackKind.GENERIC.sources).executeAsOne())

        publish(big("2026-12-20.1", 101.0))
        assertEquals(PackOutcome.INSTALLED, packs.install(PackKind.GENERIC)) // all are on the phone: 1000 known ids
        assertEquals(101.0, q.foodById(many).executeAsOne().kcal_100g)
        assertEquals("2026-12-20.1", state().installed?.version)
    }

    @Test
    fun aFileThatIsNotWhatTheManifestPromisedIsRejected() = runTest {
        val pack = genericV1()
        publish(pack)
        // another file under the same name: the size is right, the checksum is not
        server.files[pack.entry.path] = pack.bytes.copyOf().also { it[it.size / 2] = (it[it.size / 2] + 1).toByte() }
        assertEquals(PackOutcome.FAILED, packs.install(PackKind.GENERIC))
        assertEquals(PackActivity.Failed(PackFailure.DAMAGED), state().activity)
        assertNull(name(1))
        assertNull(state().installed)
        assertEquals(emptyList(), filesLeft()) // the damaged download is deleted, not continued

        // a file that is shorter than the manifest says: first it looks like a download that stopped…
        server.files[pack.entry.path] = pack.bytes.copyOf(pack.bytes.size - 10)
        assertEquals(PackOutcome.UNREACHABLE, packs.install(PackKind.GENERIC))
        // …and when the server has nothing more to send and the whole file is still too short, it is damaged.
        assertEquals(PackOutcome.FAILED, packs.install(PackKind.GENERIC))
        assertEquals(PackActivity.Failed(PackFailure.DAMAGED), state().activity)
        assertEquals(emptyList(), filesLeft())
        assertNull(name(1))

        // the manifest's checksum may be in capital letters
        server.files[pack.entry.path] = pack.bytes
        server.manifest = PackFixture.manifest(pack.entry.copy(sha256 = pack.entry.sha256.uppercase()))
        assertEquals(PackOutcome.INSTALLED, packs.install(PackKind.GENERIC))
        assertEquals("Rice, white, raw", name(1))
    }

    @Test
    fun aPackThatNeedsANewerAppIsNotInstalled() = runTest {
        val tooNew = PackFixture(PackKind.GENERIC, "2027-01-03.1", minAppSchemaVersion = 99).build(work) {
            foods.transaction { food(food(1, "Rice", 365.0)) }
        }
        publish(tooNew)
        assertEquals(PackOutcome.FAILED, packs.install(PackKind.GENERIC))
        assertEquals(PackActivity.Failed(PackFailure.NEEDS_NEWER_APP), state().activity)
        assertEquals(listOf("/api/app/v1/packs/manifest"), server.paths) // not even downloaded
        assertNull(name(1))

        // The file says it itself too, should a manifest disagree with it.
        server.manifest = PackFixture.manifest(tooNew.entry.copy(minAppSchemaVersion = 1))
        assertEquals(PackOutcome.FAILED, packs.install(PackKind.GENERIC))
        assertEquals(PackActivity.Failed(PackFailure.NEEDS_NEWER_APP), state().activity)
        assertNull(name(1))
        assertEquals(emptyList(), filesLeft().filter { it.endsWith(".sqlite") })

        // The app's schema version is what counts: the app reads packs that need its own version or an older one.
        val appVersion = NutriDatabase.Schema.version.toInt()
        val current = PackFixture(PackKind.GENERIC, "2027-01-10.1", minAppSchemaVersion = appVersion).build(work) {
            foods.transaction { food(food(1, "Rice", 365.0)) }
        }
        publish(current)
        assertTrue(appVersion >= 2)
        assertEquals(PackOutcome.INSTALLED, packs.install(PackKind.GENERIC))
        assertEquals("Rice", name(1))
    }

    @Test
    fun aFileOfAnotherPackOrVersionIsRejected() = runTest {
        val wrongName = PackFixture(PackKind.GENERIC, "2026-12-13.1", nameInFile = "branded").build(work) {
            foods.transaction { food(food(1, "Rice", 365.0)) }
        }
        publish(wrongName)
        assertEquals(PackOutcome.FAILED, packs.install(PackKind.GENERIC))
        assertEquals(PackActivity.Failed(PackFailure.DAMAGED), state().activity)

        val wrongVersion = PackFixture(PackKind.GENERIC, "2026-12-13.1", versionInFile = "2026-11-01.1").build(work) {
            foods.transaction { food(food(1, "Rice", 365.0)) }
        }
        publish(wrongVersion)
        assertEquals(PackOutcome.FAILED, packs.install(PackKind.GENERIC))
        assertEquals(PackActivity.Failed(PackFailure.DAMAGED), state().activity)
        assertNull(name(1))

        // a file that is not a pack at all
        val notAPack = wrongName.entry.copy(version = "2026-12-14.1", path = "/api/app/v1/packs/generic/2026-12-14.1.sqlite.gz")
        server.files[notAPack.path] = wrongName.bytes.copyOf(40)
        server.manifest = PackFixture.manifest(notAPack.copy(size = 40, uncompressedSize = 0,
            sha256 = java.security.MessageDigest.getInstance("SHA-256").digest(wrongName.bytes.copyOf(40)).joinToString("") { "%02x".format(it) }))
        assertEquals(PackOutcome.FAILED, packs.install(PackKind.GENERIC))
        assertEquals(emptyList(), filesLeft().filter { it.endsWith(".sqlite") })

        server.manifest = PackFixture.manifest()
        assertEquals(PackOutcome.FAILED, packs.install(PackKind.GENERIC))
        assertEquals(PackActivity.Failed(PackFailure.NOT_PUBLISHED), state().activity)
    }

    @Test
    fun aBrokenDownloadGoesOnFromWhereItStopped() = runTest {
        val pack = genericV1()
        publish(pack)
        assertTrue(pack.bytes.size > 2000, "the fixture is ${pack.bytes.size} bytes")
        val archive = File(folder, archiveName(pack))

        server.cutDownloadsAfter = 1000
        assertEquals(PackOutcome.UNREACHABLE, packs.install(PackKind.GENERIC))
        assertEquals(PackActivity.Failed(PackFailure.UNREACHABLE), state().activity)
        assertEquals(1000, archive.length()) // what arrived is kept
        assertNull(name(1))
        assertNull(server.seen.last().headers[HttpHeaders.Range])

        server.cutDownloadsAfter = 500
        assertEquals(PackOutcome.UNREACHABLE, packs.install(PackKind.GENERIC))
        assertEquals("bytes=1000-", server.seen.last().headers[HttpHeaders.Range])
        assertEquals(1500, archive.length())

        server.cutDownloadsAfter = null
        assertEquals(PackOutcome.INSTALLED, packs.install(PackKind.GENERIC))
        assertEquals("bytes=1500-", server.seen.last().headers[HttpHeaders.Range])
        assertEquals("Rice, white, raw", name(1))
        assertFalse(archive.exists())
    }

    @Test
    fun aServerThatIgnoresRangeSendsTheWholeFileAndThatWorksToo() = runTest {
        publish(genericV1())
        server.cutDownloadsAfter = 700
        assertEquals(PackOutcome.UNREACHABLE, packs.install(PackKind.GENERIC))
        server.cutDownloadsAfter = null
        server.ignoreRange = true
        assertEquals(PackOutcome.INSTALLED, packs.install(PackKind.GENERIC)) // 200 with the whole file: the 700 bytes are dropped
        assertEquals("bytes=700-", server.seen.last().headers[HttpHeaders.Range])
        assertEquals("Rice, white, raw", name(1))
    }

    @Test
    fun leftOversOfAnotherVersionAreNotContinued() = runTest {
        val first = genericV1()
        val second = genericV2()
        publish(first)
        server.cutDownloadsAfter = 800
        packs.install(PackKind.GENERIC)
        assertTrue(File(folder, archiveName(first)).exists())
        // A file that is longer than the manifest's is not a part of it either.
        File(folder, archiveName(second)).writeBytes(ByteArray(500_000))

        server.cutDownloadsAfter = null
        publish(second)
        assertEquals(PackOutcome.INSTALLED, packs.install(PackKind.GENERIC))
        assertNull(server.seen.last().headers[HttpHeaders.Range]) // from the first byte
        assertEquals("2026-12-20.1", state().installed?.version)
        assertEquals(emptyList(), filesLeft())
    }

    @Test
    fun whenTheServerIsAwayNothingChanges() = runTest {
        publish(genericV1())
        server.down = true
        assertFalse(packs.checkForUpdates())
        assertTrue(packs.state.value.checkFailed)
        assertNull(packs.state.value.checkedAt)
        assertEquals(PackOutcome.UNREACHABLE, packs.install(PackKind.GENERIC))
        assertEquals(PackActivity.Failed(PackFailure.UNREACHABLE), state().activity)

        server.down = false
        assertTrue(packs.checkForUpdates())
        assertFalse(packs.state.value.checkFailed)
        server.failWith = HttpStatusCode.TooManyRequests
        assertEquals(PackOutcome.UNREACHABLE, packs.install(PackKind.GENERIC))
        assertNull(name(1))
    }

    @Test
    fun switchingToOfflineOnlyStopsADownload() = runTest {
        val pack = genericV1()
        publish(pack)
        server.cutDownloadsAfter = 600
        packs.install(PackKind.GENERIC)
        core.appState.setFoodMode(FoodMode.OFFLINE_ONLY)
        server.cutDownloadsAfter = null
        val before = server.seen.size
        assertEquals(PackOutcome.OFFLINE_ONLY, packs.install(PackKind.GENERIC))
        assertEquals(before, server.seen.size)
        assertNull(name(1))
        // The part that is here is used when the user goes online again.
        core.appState.setFoodMode(FoodMode.ONLINE)
        assertEquals(PackOutcome.INSTALLED, packs.install(PackKind.GENERIC))
        assertEquals("bytes=600-", server.seen.last().headers[HttpHeaders.Range])
    }

    @Test
    fun deletingAPackRemovesWhatNothingRefersToAndSwitchesTheRestOff() = runTest {
        publish(genericV1(), branded())
        packs.install(PackKind.GENERIC)
        packs.install(PackKind.BRANDED)
        val entry = core.diary.logFood(2, 150.0, Meal.DINNER).entries.single()
        core.recipes.start("Stir fry")
        core.recipes.addIngredient(4, 15.0)
        core.diary.logFood(3, 60.0, Meal.BREAKFAST)
        core.diary.saveMeal(core.diary.today(), Meal.BREAKFAST, "Porridge")
        core.weighPreferences.remember(1, WeighedAs.COOKED)
        // A food that only a day template has (S5-03 part 2).
        val template = assertNotNull(core.templates.create("Chicken day", null, listOf(
            NewEntry(Meal.LUNCH, 6, null, null, "Chicken", 120.0, Nutrients(198.0, null, null, null), FoodSource.FDC_SR_LEGACY.dbValue),
        )))

        packs.remove(PackKind.GENERIC)

        // foods that nothing refers to are gone, with their child rows
        assertNull(name(5))
        // the others stay, switched off: diary entry, recipe ingredient, saved meal, weighing preference, template
        assertEquals(listOf(1L, 2L, 3L, 4L, 6L), q.foodIdsOfSources(PackKind.GENERIC.sources).executeAsList())
        assertFalse(active(1) || active(2) || active(3) || active(4) || active(6))
        assertEquals(6, core.templates.get(template.id)?.items?.single()?.foodId)
        assertEquals(2, core.diary.entry(entry.id)?.foodId)
        assertEquals(158.0, core.foods.defaultPortion(2)?.gramWeight) // with their portions, to log them again
        assertEquals(1, core.diary.savedMeals().size)
        assertEquals(WeighedAs.COOKED, core.weighPreferences.get(1))
        assertFalse(core.foods.containsAnyBrandWord(listOf("nature valley")))
        // search does not offer them any more
        assertEquals(emptyList(), core.search.search("rice", 20))
        assertEquals(emptyList(), core.search.search("гречка", 20))
        // the other pack is untouched
        assertTrue(active(100) && active(101))
        assertEquals(100, core.foods.findByBarcode("41143051603")?.id)
        assertNull(state(PackKind.GENERIC).installed)
        assertNotNull(state(PackKind.BRANDED).installed)
        assertEquals(1, packs.state.value.installedCount)
        assertEquals(PackActivity.Idle, state().activity)

        // Installing again brings everything back and switches the kept foods on.
        assertEquals(PackOutcome.INSTALLED, packs.install(PackKind.GENERIC))
        assertTrue(active(1) && active(2) && active(3) && active(4) && active(6))
        assertEquals(2, core.diary.entry(entry.id)?.foodId)
        assertEquals(2, packs.state.value.installedCount)
    }

    @Test
    fun theBrandedPackBringsLabelServingsAndBarcodesAndLeavesTheBasicFoodsAlone() = runTest {
        publish(genericV1(), branded())
        packs.install(PackKind.GENERIC)
        assertEquals(PackOutcome.INSTALLED, packs.install(PackKind.BRANDED))

        val granola = assertNotNull(core.foods.findByBarcode("41143051603"))
        assertEquals(100, granola.id)
        assertTrue(granola.energyDense) // 471 kcal: above the app's 400
        assertFalse(core.foods.findById(101)!!.energyDense)
        assertEquals(230.0, core.catalog.of(granola).serving?.perServing?.kcal)
        assertEquals(253.0, core.foods.brandedServing(100)?.packageSize)
        assertIs<BarcodeLookupService.FoundFood>(core.barcodes.lookup("041143051603"))
        assertEquals(0, server.seen.count { it.path.startsWith("/api/app/v1/barcodes/") }) // found on the phone
        // the basic pack's rows are as they were
        assertEquals(185.0, core.foods.defaultPortion(1)?.gramWeight)
        assertTrue(core.foods.containsAnyBrandWord(listOf("nature valley")))
        assertEquals(1, core.foods.pairsOfFood(1).size)
        assertEquals(2, packs.state.value.installedCount)

        packs.remove(PackKind.BRANDED)
        assertNull(name(100))
        assertNull(core.foods.findByBarcode("41143051603"))
        assertNull(core.foods.brandedServing(100))
        assertEquals("Rice, white, raw", name(1))
        assertTrue(active(1))
        assertTrue(core.foods.containsAnyBrandWord(listOf("nature valley"))) // brand words belong to the basic pack
    }

    @Test
    fun theOpenFoodFactsPackKeepsItsLicenceAndItsOwnTable() = runTest {
        publish(offUs())
        assertEquals(PackOutcome.INSTALLED, packs.install(PackKind.OFF_US))
        val installed = assertNotNull(state(PackKind.OFF_US).installed)
        assertEquals("ODbL-1.0", installed.licence)
        assertEquals("Open Database License notice", installed.licenceNotice)
        assertEquals("© Open Food Facts contributors", installed.attribution)
        assertEquals(mapOf("off_product" to 2L), installed.rowCounts)

        val found = assertIs<BarcodeLookupService.FoundOff>(core.barcodes.lookup("0070000000031"))
        assertEquals("Test oat bites", found.product.productName)
        assertNull(core.offProducts.find("70000000048")?.per100?.protein) // unknown stays unknown
        assertEquals(0, q.countFoodsOfSources(listOf("off", "fdc_branded")).executeAsOne()) // apart from the FDC foods
        assertEquals(0, server.seen.count { it.path.startsWith("/api/app/v1/barcodes/") })

        core.diary.logProduct(assertNotNull(core.catalog.find(ProductRef.off("70000000031"))), null, 1.0, Meal.DINNER)
        packs.remove(PackKind.OFF_US)
        assertNotNull(core.offProducts.find("70000000031")) // the diary refers to it
        assertNull(core.offProducts.find("70000000048"))
        assertNull(state(PackKind.OFF_US).installed)
    }

    @Test
    fun wifiOnlyAndTheLastManifestAreRememberedAcrossAppStarts() = runTest {
        publish(genericV1(), branded())
        packs.refresh()
        assertEquals(listOf(false, true, true), packs.state.value.packs.map { it.wifiOnly }) // the large packs wait for Wi-Fi
        packs.setWifiOnly(PackKind.BRANDED, false)
        packs.setWifiOnly(PackKind.GENERIC, true)
        assertEquals(listOf(true, false, true), packs.state.value.packs.map { it.wifiOnly })
        packs.checkForUpdates()
        packs.install(PackKind.GENERIC)

        // The app starts again: another manager over the same database, and the server is away.
        server.down = true
        val restarted = NutriCore(core.database, access(), clock).packs
        assertEquals(PacksState.EMPTY, restarted.state.value)
        val state = restarted.refresh()
        assertEquals(listOf(true, false, true), state.packs.map { it.wifiOnly })
        assertEquals("2026-12-13.1", state.of(PackKind.GENERIC).installed?.version)
        assertEquals("2026-12-13.1", state.of(PackKind.BRANDED).available?.version) // shown from the remembered manifest
        assertNull(state.of(PackKind.OFF_US).available)
        assertEquals(clock.instant, state.checkedAt)
    }

    @Test
    fun aQueuedInstallThatStartsInOfflineOnlyModeStopsShowingAsWaiting() = runTest {
        publish(genericV1())
        packs.markWaiting(PackKind.GENERIC, forWifi = true) // queued by the platform, waiting for Wi-Fi
        core.appState.setFoodMode(FoodMode.OFFLINE_ONLY) // a restored backup brought the mode
        assertEquals(PackOutcome.OFFLINE_ONLY, packs.install(PackKind.GENERIC)) // Wi-Fi is there and the work runs
        assertEquals(PackActivity.Idle, state().activity)
        assertEquals(emptyList(), server.seen)
    }

    @Test
    fun anInstallThatIsQueuedAgainWhileItRunsShowsAsWaitingWhenItHasStopped() = runTest {
        val pack = genericV1()
        publish(pack)
        // While the file is being fetched the user turns "Wi-Fi only" on: the platform queues the install again,
        // to wait for Wi-Fi, and stops the one that runs.
        var job: Job? = null
        val during = mutableListOf<PackActivity>()
        server.onRequest[pack.entry.path] = {
            during.add(state().activity)
            packs.markWaiting(PackKind.GENERIC, forWifi = true)
            during.add(state().activity)
            job?.cancel()
        }
        job = launch { packs.install(PackKind.GENERIC) }
        job.join()
        // The file's request is out and nothing has arrived: downloading, before and after the platform's call.
        assertEquals(listOf<PackActivity>(PackActivity.Downloading(0, 0), PackActivity.Downloading(0, 0)), during)
        assertEquals(PackActivity.Waiting(forWifi = true), state().activity) // not idle with a Download button

        // Wi-Fi is there: the queued install runs and ends as usual.
        server.onRequest.clear()
        assertEquals(PackOutcome.INSTALLED, packs.install(PackKind.GENERIC))
        assertEquals(PackActivity.Idle, state().activity)
        assertEquals("Rice, white, raw", name(1))
    }

    @Test
    fun theStateSaysThatTheFoodsAreChangingOnlyWhileThePackIsImported() = runTest {
        val pack = genericV1()
        publish(pack)
        val seen = mutableMapOf<String, Boolean>()
        var own: PackManager? = null
        val openPack = { path: String ->
            seen["import"] = own!!.state.value.changingFoods // the pack is opened: the import begins
            DriverFactory().openPack(path)
        }
        val manager = testCore(clock, access(openPack)).packs
        own = manager
        server.onRequest[pack.entry.path] = { seen["download"] = manager.state.value.changingFoods }

        assertFalse(manager.state.value.changingFoods)
        assertEquals(PackOutcome.INSTALLED, manager.install(PackKind.GENERIC))
        assertEquals(mapOf("download" to false, "import" to true), seen)
        assertFalse(manager.state.value.changingFoods) // done: the banner goes
    }

    @Test
    fun aQueuedInstallShowsAsWaitingUntilItStartsOrIsCancelled() = runTest {
        packs.markWaiting(PackKind.BRANDED, forWifi = true)
        assertEquals(PackActivity.Waiting(forWifi = true), state(PackKind.BRANDED).activity)
        assertTrue(state(PackKind.BRANDED).activity.busy)
        packs.clearActivity(PackKind.BRANDED)
        assertEquals(PackActivity.Idle, state(PackKind.BRANDED).activity)
        assertFalse(state(PackKind.BRANDED).activity.busy)
    }
}
