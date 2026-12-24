package com.nutritrack.shared.packs

import app.cash.sqldelight.db.SqlDriver
import com.nutritrack.shared.NutriCore
import com.nutritrack.shared.data.Diagnostics
import com.nutritrack.shared.data.DriverFactory
import com.nutritrack.shared.data.createDatabase
import com.nutritrack.shared.diary.model.Meal
import com.nutritrack.shared.food.model.FoodSource
import com.nutritrack.shared.support.FakeServer
import com.nutritrack.shared.support.MutableClock
import com.nutritrack.shared.support.TestFoods
import com.nutritrack.shared.support.inMemoryDriver
import com.nutritrack.shared.support.testCore
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.TimeZone
import java.io.File
import java.nio.file.Files
import java.security.MessageDigest
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant

/**
 * What the app says when a pack could not be installed on this phone. "Not enough free space" is said only when
 * that is so: the system called the storage full, or there really was less room than the failed step needed.
 * Everything else gets its own reason, and the error itself goes to the diagnostics notes.
 */
class PackFailureReasonTest {
    private val folder: File = Files.createTempDirectory("nutritrack-packs").toFile()
    private val work: File = Files.createTempDirectory("nutritrack-fixtures").toFile()
    private val clock = MutableClock()
    private val notes = mutableListOf<String>()

    /** The files in the pack folder at the moment each note was written. */
    private val filesAtNote = mutableListOf<List<String>>()

    @AfterTest
    fun cleanUp() {
        folder.deleteRecursively()
        work.deleteRecursively()
    }

    /** An app without a server whose pack folder has [free] bytes left and opens an unpacked pack with [openPack]. */
    private fun app(free: Long?, openPack: (String) -> SqlDriver = DriverFactory()::openPack) = NutriCore(
        createDatabase(inMemoryDriver()), null, clock, { TimeZone.UTC },
        packStorage = PackStorage(PackFiles(folder.absolutePath, free = { free }), openPack),
        diagnostics = Diagnostics {
            notes += it
            filesAtNote += folder.list()!!.toList()
        },
    )

    private fun pack() = PackFixture(PackKind.GENERIC, "2026-12-24.1").build(work) {
        foods.transaction { food(TestFoods.food(1, "Rice, white, raw", FoodSource.FDC_SR_LEGACY)) }
    }

    /** A "pack" of [size] bytes that are not a gzip file, with the size and checksum it claims: unpacking it fails. */
    private fun notGzip(size: Int): BundledPack {
        val bytes = ByteArray(size) { 'x'.code.toByte() }
        val sha256 = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
        return BundledPack(PackKind.GENERIC, "2026-12-24.1", Instant.fromEpochMilliseconds(PackFixture.BUILT_AT), size.toLong(), sha256) { bytes }
    }

    private fun failure(core: NutriCore) = (core.packs.state.value.of(PackKind.GENERIC).activity as? PackActivity.Failed)?.reason

    @Test
    fun anImportThatFailsOnAPhoneWithRoomIsNotPutDownToTheSpace() = runTest {
        val core = app(free = 50 * GIB, openPack = { error("file is not a database") })

        assertFalse(core.packs.installBundled(pack().bundled()))

        assertEquals(PackFailure.NOT_SAVED, failure(core))
        assertFalse(core.packs.installed(PackKind.GENERIC))
        assertEquals(emptyList(), folder.list()!!.toList())
        val note = notes.single()
        assertTrue(note.startsWith("Pack generic was not installed (NOT_SAVED; free bytes: ${50 * GIB}): "), note)
        assertTrue("IllegalStateException: file is not a database" in note, note) // the real reason is kept
    }

    @Test
    fun theSameFailureOnAPhoneThatIsNearlyFullIsTheSpace() = runTest {
        val core = app(free = 3 * MIB, openPack = { error("file is not a database") })

        assertFalse(core.packs.installBundled(pack().bundled()))

        assertEquals(PackFailure.NO_SPACE, failure(core))
        assertTrue(notes.single().startsWith("Pack generic was not installed (NO_SPACE; free bytes: ${3 * MIB}): "), notes.single())
        // The note is written when the files of the failed install are gone: on a full phone it needs their room.
        assertEquals(listOf(emptyList()), filesAtNote)
    }

    /**
     * "Try again" on the screen: the pack that came inside the app is tried again, with no network. Only when
     * that is not what there is to do does the caller go on to download.
     */
    @Test
    fun tryingAgainTriesThePackThatCameInsideTheAppFirst() = runTest {
        var room = 3 * MIB
        var opened = 0
        val core = NutriCore(
            createDatabase(inMemoryDriver()), null, clock, { TimeZone.UTC },
            packStorage = PackStorage(PackFiles(folder.absolutePath, free = { room })) {
                opened++
                if (room < 16 * MIB) error("database or disk is full") else DriverFactory().openPack(it)
            },
            diagnostics = Diagnostics { notes += it },
        )
        val pack = pack().bundled()
        assertFalse(core.packs.installBundled(pack))
        assertEquals(PackFailure.NO_SPACE, failure(core))

        // Still no room: it fails again, the reason stays on the screen, and nothing is to be downloaded.
        assertTrue(core.packs.retryBundled(pack))
        assertEquals(PackFailure.NO_SPACE, failure(core))
        assertFalse(core.packs.installed(PackKind.GENERIC))

        // The user freed some space and tries again.
        room = 50 * GIB
        assertTrue(core.packs.retryBundled(pack))
        assertEquals(PackActivity.Idle, core.packs.state.value.of(PackKind.GENERIC).activity)
        assertTrue(core.packs.installed(PackKind.GENERIC))
        assertEquals(3, opened)

        // Installed: "Update" is a download. And so is "Download" after the user deleted the pack.
        assertFalse(core.packs.retryBundled(pack))
        core.packs.remove(PackKind.GENERIC)
        assertFalse(core.packs.retryBundled(pack))
        assertFalse(core.packs.installed(PackKind.GENERIC))
        assertEquals(3, opened)
    }

    @Test
    fun whenTheSystemSaysFullItIsTheSpaceWhateverTheFreeSpaceCountSays() = runTest {
        for (words in listOf("database or disk is full (code 13 SQLITE_FULL)", "write failed: ENOSPC (No space left on device)")) {
            val core = app(free = 50 * GIB, openPack = { throw IllegalStateException("Could not import", RuntimeException(words)) })
            assertFalse(core.packs.installBundled(pack().bundled()))
            assertEquals(PackFailure.NO_SPACE, failure(core), words)
        }
        // And when the phone does not tell how much is free, only the system's words count.
        val unknown = app(free = null, openPack = { error("file is not a database") })
        assertFalse(unknown.packs.installBundled(pack().bundled()))
        assertEquals(PackFailure.NOT_SAVED, failure(unknown))
        assertTrue("free bytes: not known" in notes.last(), notes.last())
    }

    @Test
    fun aFileThatCannotBeUnpackedIsAFileProblemUnlessThereIsNoRoomToUnpackIt() = runTest {
        // 4 MiB that unpack to about 20 MiB by the app's estimate.
        val enough = app(free = 21 * MIB)
        assertFalse(enough.packs.installBundled(notGzip(4 * MIB.toInt())))
        assertEquals(PackFailure.STORAGE, failure(enough))
        assertTrue("(STORAGE; free bytes: ${21 * MIB}): StorageException: The pack file could not be written <- " in notes.last(), notes.last())

        val short = app(free = 19 * MIB) // more than the low-space mark, less than this file needs
        assertFalse(short.packs.installBundled(notGzip(4 * MIB.toInt())))
        assertEquals(PackFailure.NO_SPACE, failure(short))

        val small = app(free = 17 * MIB) // a small file needs little: the same free space is enough for it
        assertFalse(small.packs.installBundled(notGzip(1024)))
        assertEquals(PackFailure.STORAGE, failure(small))
        assertEquals(emptyList(), folder.list()!!.toList())
    }

    @Test
    fun aFailedInstallChangesNothingAndCanBeTriedAgain() = runTest {
        val phone = createDatabase(inMemoryDriver())
        var broken = true
        val core = NutriCore(
            phone, null, clock, { TimeZone.UTC },
            packStorage = PackStorage(PackFiles(folder.absolutePath, free = { 50 * GIB })) {
                if (broken) error("file is not a database") else DriverFactory().openPack(it)
            },
            diagnostics = Diagnostics { notes += it },
        )
        core.referenceData.transaction { food(TestFoods.food(7, "Lentils, raw", FoodSource.FDC_SR_LEGACY)) }
        core.diary.logFood(7, 60.0, Meal.DINNER)
        val day = core.diary.day(core.diary.today())

        assertFalse(core.packs.installBundled(pack().bundled()))
        assertEquals(PackFailure.NOT_SAVED, failure(core))
        assertEquals(day, core.diary.day(core.diary.today()))
        assertNull(phone.foodQueries.foodById(1).executeAsOneOrNull())

        broken = false
        assertTrue(core.packs.installBundled(pack().bundled()))
        assertEquals(PackActivity.Idle, core.packs.state.value.of(PackKind.GENERIC).activity)
        assertNotNull(phone.foodQueries.foodById(1).executeAsOneOrNull())
        assertEquals(day, core.diary.day(core.diary.today()))
    }

    /** A download: the folder for pack files cannot be made, on a disk with plenty of room (the real count). */
    @Test
    fun aDownloadThatCannotBeWrittenOnADiskWithRoomIsNotPutDownToTheSpace() = runTest {
        val notAFolder = File(work, "taken").apply { writeText("a file where the folder should be") }
        val server = FakeServer()
        val pack = pack()
        server.manifest = PackFixture.manifest(pack.entry)
        server.files[pack.entry.path] = pack.bytes
        val core = testCore(clock, server.access(File(notAFolder, "packs").absolutePath, DriverFactory()::openPack, packKeys = listOf(TestPackKeys.server.public)))

        assertEquals(PackOutcome.FAILED, core.packs.install(PackKind.GENERIC))

        assertEquals(PackFailure.STORAGE, failure(core))
        assertFalse(core.packs.installed(PackKind.GENERIC))
    }

    @Test
    fun theFreeSpaceIsTheDisksOwnCount() {
        val here = assertNotNull(PackFiles(folder.absolutePath).freeBytes())
        assertTrue(here > 0)
        // A folder that is not there yet is counted where it will be made.
        val later = assertNotNull(PackFiles(File(folder, "not/yet/made").absolutePath).freeBytes())
        assertTrue(later > 0)
        assertEquals(12345L, PackFiles(folder.absolutePath, free = { 12345L }).freeBytes())
    }

    private companion object {
        const val MIB = 1024L * 1024
        const val GIB = 1024L * MIB
    }
}
