package com.nutritrack.shared.contract

import com.nutritrack.shared.NutriCore
import com.nutritrack.shared.app.FoodMode
import com.nutritrack.shared.data.DriverFactory
import com.nutritrack.shared.data.createDatabase
import com.nutritrack.shared.packs.BundledPack
import com.nutritrack.shared.packs.PackActivity
import com.nutritrack.shared.packs.PackFiles
import com.nutritrack.shared.packs.PackKind
import com.nutritrack.shared.packs.PackStorage
import com.nutritrack.shared.support.MutableClock
import com.nutritrack.shared.support.inMemoryDriver
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.TimeZone
import java.io.File
import java.nio.file.Files
import java.security.MessageDigest
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * The basic pack that is committed inside the app (`composeResources/files/packs`), the real file: its description
 * fits it, and this version of the app installs it and finds everyday foods in it with no network, in English and
 * in Russian. A pack that was replaced by hand, cut by a bad merge or built for a newer schema fails here, not on a
 * phone at its first start.
 */
class BundledPackFileTest {
    private val folder: File = Files.createTempDirectory("nutritrack-bundled").toFile()
    private val packs = File(System.getProperty("nutritrack.app.root"), "composeApp/src/commonMain/composeResources/files/packs")
    private val file = File(packs, "generic.pack")
    private val info = File(packs, "generic.json")

    @AfterTest
    fun cleanUp() {
        folder.deleteRecursively()
    }

    private fun bundled() = BundledPack.of(info.readText()) { file.readBytes() }

    @Test
    fun theDescriptionFitsTheFile() {
        assertTrue(file.isFile && info.isFile, "The pack inside the app is missing: $packs")
        val pack = bundled()
        assertEquals(PackKind.GENERIC, pack.kind)
        assertEquals(file.length(), pack.size)
        assertEquals(MessageDigest.getInstance("SHA-256").digest(file.readBytes()).joinToString("") { "%02x".format(it) }, pack.sha256)
        // The APK grows by the file: it must stay the small pack.
        assertTrue(file.length() in 200_000..MAX_BYTES, "The basic pack is ${file.length()} bytes")
    }

    @Test
    fun theAndroidBuildWillNotUnpackIt() {
        // An asset whose name ends in .gz is unpacked by the Android build and loses the ending: the app would look
        // for a file that is not in the APK, and its checksum would be of other bytes.
        val names = packs.list()!!.sorted()
        assertEquals(listOf("generic.json", "generic.pack"), names)
        // And it is the gzip file all the same.
        val head = file.inputStream().use { it.readNBytes(2) }
        assertEquals(listOf(0x1f, 0x8b), head.map { it.toInt() and 0xff })
    }

    @Test
    fun thisAppInstallsItAndFindsEverydayFoodsWithNoNetwork() = runTest {
        val core = NutriCore(
            createDatabase(inMemoryDriver()), null, MutableClock(), { TimeZone.UTC },
            packStorage = PackStorage(PackFiles(folder.absolutePath), DriverFactory()::openPack),
        )
        core.appState.setFoodMode(FoodMode.OFFLINE_ONLY)
        val pack = bundled()

        assertTrue(core.packs.installBundled(pack), "Not installed: ${core.packs.state.value.of(PackKind.GENERIC).activity}")

        val installed = assertNotNull(core.packs.state.value.of(PackKind.GENERIC).installed)
        assertEquals(pack.version, installed.version)
        // The file says about itself what the description says (to the millisecond, which is what the file keeps).
        assertEquals(pack.builtAt.toEpochMilliseconds(), installed.builtAt.toEpochMilliseconds())
        assertEquals("CC0-1.0", installed.licence)
        assertEquals(PackActivity.Idle, core.packs.state.value.of(PackKind.GENERIC).activity)
        assertTrue((installed.rowCounts["food"] ?: 0) > 5_000, "Only ${installed.rowCounts["food"]} foods")

        suspend fun found(query: String, language: String) =
            core.foodSearch.search(query, language, 40).toList().last().results.map { it.name }
        for (query in listOf("rice", "chicken breast", "banana", "olive oil", "egg", "oats")) {
            assertTrue(found(query, "en").isNotEmpty(), "Nothing found for \"$query\"")
        }
        for (query in listOf("гречка", "рис", "курица", "яйцо", "молоко")) {
            assertTrue(found(query, "ru").isNotEmpty(), "Nothing found for \"$query\"")
        }
        assertEquals(emptyList(), folder.list()!!.toList())
        // The second start changes nothing.
        assertEquals(false, core.packs.installBundled(pack))
    }

    private companion object {
        /**
         * Today's pack is 2.2 MB. One that grew past this is a decision about the APK's size, not an update of a file;
         * `tools/update_bundled_pack.py` has the same limit.
         */
        const val MAX_BYTES = 4_000_000L
    }
}
