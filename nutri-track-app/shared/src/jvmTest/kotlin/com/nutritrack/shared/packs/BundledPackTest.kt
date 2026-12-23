package com.nutritrack.shared.packs

import com.nutritrack.shared.NutriCore
import com.nutritrack.shared.app.FoodMode
import com.nutritrack.shared.data.DriverFactory
import com.nutritrack.shared.data.createDatabase
import com.nutritrack.shared.diary.model.Meal
import com.nutritrack.shared.food.model.FoodSource
import com.nutritrack.shared.food.model.Nutrients
import com.nutritrack.shared.food.model.PrepState
import com.nutritrack.shared.food.product.ProductRef
import com.nutritrack.shared.support.FakeServer
import com.nutritrack.shared.support.MutableClock
import com.nutritrack.shared.support.TestFoods
import com.nutritrack.shared.support.inMemoryDriver
import com.nutritrack.shared.support.testCore
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.TimeZone
import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.days
import kotlin.time.Instant

/**
 * The basic pack that comes inside the app (S5-02, part 1): installed from the app's own file with no network at
 * all, never over a pack that is as new, and replaced by the server's next version like a downloaded one.
 */
class BundledPackTest {
    private val folder: File = Files.createTempDirectory("nutritrack-packs").toFile()
    private val work: File = Files.createTempDirectory("nutritrack-fixtures").toFile()
    private val clock = MutableClock()
    private val server = FakeServer()
    private val storage = PackStorage(PackFiles(folder.absolutePath), DriverFactory()::openPack)

    /** An app with a server. */
    private val core = testCore(clock, access())

    private fun access() = server.access(folder.absolutePath, DriverFactory()::openPack, packKeys = listOf(TestPackKeys.server.public))
    private val packs = core.packs

    @AfterTest
    fun cleanUp() {
        folder.deleteRecursively()
        work.deleteRecursively()
    }

    private fun food(id: Long, name: String, kcal: Double?, state: PrepState = PrepState.UNKNOWN) =
        TestFoods.food(id, name, FoodSource.FDC_SR_LEGACY, state, Nutrients(kcal, null, null, null), null)

    private fun generic(version: String, builtAt: Long, rice: String = "Rice, white, raw") =
        PackFixture(PackKind.GENERIC, version, builtAt = builtAt).build(work) {
            foods.transaction {
                food(food(1, rice, 365.0, PrepState.RAW))
                food(food(3, "Buckwheat groats, roasted, dry", 346.0, PrepState.DRY))
                portion(1, "1 cup", 185.0, isDefault = true, seq = 1)
                alias(1, "ru", "рис")
                alias(3, "ru", "гречка")
            }
        }

    private fun name(of: NutriCore, id: Long) = of.database.foodQueries.foodById(id).executeAsOneOrNull()?.name_en
    private fun state(of: NutriCore = core) = of.packs.state.value.of(PackKind.GENERIC)

    @Test
    fun aBuildWithoutAServerInstallsThePackThatCameWithTheApp() = runTest {
        val noServer = NutriCore(createDatabase(inMemoryDriver()), null, clock, { TimeZone.UTC }, packStorage = storage)
        val pack = generic("2026-12-13.1", MONDAY)

        assertTrue(noServer.packs.installBundled(pack.bundled()))

        assertEquals("Rice, white, raw", name(noServer, 1))
        val installed = assertNotNull(state(noServer).installed)
        assertEquals("2026-12-13.1", installed.version)
        assertEquals(Instant.fromEpochMilliseconds(MONDAY), installed.builtAt)
        assertEquals(pack.bytes.size.toLong(), installed.size)
        assertEquals("CC0-1.0", installed.licence)
        assertEquals(PackActivity.Idle, state(noServer).activity)
        assertEquals(listOf(3L), noServer.foodSearch.search("гречка", "ru", 40).toList().single().results.map { it.id })
        assertEquals(emptyList(), folder.list()!!.toList()) // the copy made for the import is gone
    }

    @Test
    fun itIsInstalledInOfflineOnlyModeWithoutOneRequest() = runTest {
        core.appState.setFoodMode(FoodMode.OFFLINE_ONLY)

        assertTrue(packs.installBundled(generic("2026-12-13.1", MONDAY).bundled()))

        assertEquals(listOf(1L), core.foodSearch.search("rice", "en", 40).toList().single().results.map { it.id })
        core.diary.logProduct(assertNotNull(core.catalog.find(ProductRef.food(1))), 80.0, null, Meal.LUNCH)
        assertEquals(emptyList(), server.seen)
    }

    @Test
    fun theSecondStartOfTheAppInstallsNothing() = runTest {
        val pack = generic("2026-12-13.1", MONDAY)
        assertTrue(packs.installBundled(pack.bundled()))
        val installedAt = state().installed?.installedAt
        clock.advance(1.days)

        assertFalse(packs.installBundled(pack.bundled { error("The file must not even be read") }))

        assertEquals(installedAt, state().installed?.installedAt)
    }

    @Test
    fun aPackTheUserDeletedIsNotPutBack() = runTest {
        val pack = generic("2026-12-13.1", MONDAY)
        assertTrue(packs.installBundled(pack.bundled()))
        packs.remove(PackKind.GENERIC)
        assertNull(name(core, 1))

        // not at the next start,
        assertFalse(packs.installBundled(pack.bundled()))
        // and not by an app update that brings a newer pack.
        assertFalse(packs.installBundled(generic("2026-12-20.1", MONDAY + WEEK).bundled()))
        assertFalse(packs.installBundled(generic("2026-12-20.1", MONDAY + WEEK).bundled()))

        assertNull(state().installed)
        assertNull(name(core, 1))
    }

    @Test
    fun aFailedInstallIsTriedAgainAtTheNextStart() = runTest {
        val pack = generic("2026-12-13.1", MONDAY)
        assertFalse(packs.installBundled(pack.bundled { pack.bytes.copyOf(100) }))
        assertEquals(PackActivity.Failed(PackFailure.DAMAGED), state().activity)

        assertTrue(packs.installBundled(pack.bundled()))
        assertEquals(PackActivity.Idle, state().activity)
        assertEquals("Rice, white, raw", name(core, 1))
    }

    @Test
    fun aNewerPackFromTheServerIsNotReplacedByTheOneInTheApp() = runTest {
        val downloaded = generic("2026-12-20.1", MONDAY + WEEK, rice = "Rice, white, long-grain, raw")
        server.manifest = PackFixture.manifest(downloaded.entry)
        server.files[downloaded.entry.path] = downloaded.bytes
        assertEquals(PackOutcome.INSTALLED, packs.install(PackKind.GENERIC))

        assertFalse(packs.installBundled(generic("2026-12-13.1", MONDAY).bundled()))

        assertEquals("2026-12-20.1", state().installed?.version)
        assertEquals("Rice, white, long-grain, raw", name(core, 1))
    }

    @Test
    fun anAppUpdateWithANewerPackReplacesTheOlderOneOnThePhone() = runTest {
        assertTrue(packs.installBundled(generic("2026-12-13.1", MONDAY).bundled()))

        assertTrue(packs.installBundled(generic("2026-12-20.1", MONDAY + WEEK, rice = "Rice, white, long-grain, raw").bundled()))

        assertEquals("2026-12-20.1", state().installed?.version)
        assertEquals("Rice, white, long-grain, raw", name(core, 1))
    }

    @Test
    fun theServersNextVersionReplacesItLikeAnyDownloadedPack() = runTest {
        assertTrue(packs.installBundled(generic("2026-12-13.1", MONDAY).bundled()))
        val next = generic("2026-12-20.1", MONDAY + WEEK, rice = "Rice, white, long-grain, raw")
        server.manifest = PackFixture.manifest(next.entry)
        server.files[next.entry.path] = next.bytes

        assertTrue(packs.checkForUpdates())
        assertTrue(state().updateAvailable)
        assertEquals(PackOutcome.INSTALLED, packs.install(PackKind.GENERIC))

        assertEquals("2026-12-20.1", state().installed?.version)
        assertEquals("Rice, white, long-grain, raw", name(core, 1))
        assertFalse(state().updateAvailable)
    }

    @Test
    fun aFileThatIsNotTheOneTheAppWasBuiltWithIsNotInstalled() = runTest {
        val pack = generic("2026-12-13.1", MONDAY)
        val changed = pack.bytes.copyOf().also { it[it.size / 2] = (it[it.size / 2] + 1).toByte() }

        assertFalse(packs.installBundled(pack.bundled { changed }))
        assertEquals(PackActivity.Failed(PackFailure.DAMAGED), state().activity)
        assertNull(state().installed)
        assertNull(name(core, 1))
        assertEquals(emptyList(), folder.list()!!.toList())

        // A cut file fails on its size, before anything is hashed.
        assertFalse(packs.installBundled(pack.bundled { pack.bytes.copyOf(100) }))
        assertNull(state().installed)
    }

    @Test
    fun aPackTheAppCannotReadFailsAndLeavesTheFoodsAsTheyWere() = runTest {
        assertTrue(packs.installBundled(generic("2026-12-13.1", MONDAY).bundled()))
        val tooNew = PackFixture(PackKind.GENERIC, "2026-12-20.1", minAppSchemaVersion = 99, builtAt = MONDAY + WEEK)
            .build(work) { foods.transaction { food(food(1, "Something else", 1.0)) } }

        assertFalse(packs.installBundled(tooNew.bundled()))

        assertEquals(PackActivity.Failed(PackFailure.NEEDS_NEWER_APP), state().activity)
        assertEquals("2026-12-13.1", state().installed?.version)
        assertEquals("Rice, white, raw", name(core, 1))
    }

    @Test
    fun withoutAFolderForPackFilesNothingIsInstalled() = runTest {
        val bare = NutriCore(createDatabase(inMemoryDriver()), null, clock, { TimeZone.UTC })
        assertFalse(bare.packs.installBundled(generic("2026-12-13.1", MONDAY).bundled()))
        assertNull(state(bare).installed)
    }

    @Test
    fun theDescriptionIsThePacksEntryOfTheManifest() {
        val pack = BundledPack.of(
            """{"name":"generic","version":"2026-12-13.1","path":"/api/app/v1/packs/generic/2026-12-13.1.sqlite.gz",
               "builtAt":"2026-12-13T03:11:40Z","size":1384231,"uncompressedSize":5210112,
               "sha256":"9f2c1d7e4b6a8053c1e2f3a4b5c6d7e8f9a0b1c2d3e4f5a6b7c8d9e0f1a2b3c4","rowCounts":{"food":13391},
               "somethingNew":true}""",
        ) { ByteArray(0) }
        assertEquals(PackKind.GENERIC, pack.kind)
        assertEquals("2026-12-13.1", pack.version)
        assertEquals(Instant.parse("2026-12-13T03:11:40Z"), pack.builtAt)
        assertEquals(1384231, pack.size)

        assertFailsWith<IllegalArgumentException> { BundledPack.of("""{"name":"generic"}""") { ByteArray(0) } }
        assertFailsWith<IllegalArgumentException> { BundledPack.of("not json") { ByteArray(0) } }
        assertFailsWith<IllegalArgumentException> {
            BundledPack.of("""{"name":"another","version":"1","builtAt":"2026-12-13T03:11:40Z","size":1,"sha256":"00"}""") { ByteArray(0) }
        }
    }

    private companion object {
        const val MONDAY = 1_797_131_500_000L
        const val WEEK = 7L * 24 * 60 * 60 * 1000
    }
}
