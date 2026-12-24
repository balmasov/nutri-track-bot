package com.nutritrack.shared.packs

import com.nutritrack.shared.NutriCore
import com.nutritrack.shared.app.FoodMode
import com.nutritrack.shared.data.DriverFactory
import com.nutritrack.shared.food.model.FoodSource
import com.nutritrack.shared.food.model.Nutrients
import com.nutritrack.shared.food.model.PrepState
import com.nutritrack.shared.net.AppHttp
import com.nutritrack.shared.net.PackMirrorApi
import com.nutritrack.shared.net.RequestLog
import com.nutritrack.shared.net.SignedPackManifest
import com.nutritrack.shared.support.FakeServer
import com.nutritrack.shared.support.MutableClock
import com.nutritrack.shared.support.TestFoods
import com.nutritrack.shared.support.testCore
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import java.io.File
import java.nio.file.Files
import java.util.Base64
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The second place for packs, end to end: our server cannot be reached, and a download the user started takes the
 * signed list and the file from the mirror (GitHub's release in the app; here a host that redirects to a file host
 * the same way). From either place a pack is installed only when the list is signed with an accepted key and the
 * file has the SHA-256 of that list.
 */
class PackMirrorTest {
    private val folder: File = Files.createTempDirectory("nutritrack-packs").toFile()
    private val work: File = Files.createTempDirectory("nutritrack-fixtures").toFile()
    private val otherWork: File = Files.createTempDirectory("nutritrack-fixtures").toFile()
    private val clock = MutableClock()
    private val server = FakeServer()
    private val mirror = server.mirror
    private val core = core()
    private val packs = core.packs

    private fun core(withMirror: Boolean = true, appKey: String? = "build-key"): NutriCore = testCore(
        clock,
        server.access(
            folder.absolutePath, DriverFactory()::openPack, appKey = appKey, withMirror = withMirror,
            packKeys = listOf(TestPackKeys.server.public),
        ),
    )

    @AfterTest
    fun cleanUp() {
        folder.deleteRecursively()
        work.deleteRecursively()
        otherWork.deleteRecursively()
    }

    private fun food(id: Long, name: String, kcal: Double) =
        TestFoods.food(id, name, FoodSource.FDC_SR_LEGACY, PrepState.RAW, Nutrients(kcal, null, null, null), null)

    private fun generic(version: String = "2026-12-13.1", rice: String = "Rice, white, raw", directory: File = work) =
        PackFixture(PackKind.GENERIC, version).build(directory) {
            foods.transaction {
                food(food(1, rice, 365.0))
                food(food(2, "Oil, olive", 884.0))
            }
        }

    private fun assetName(pack: PackFixture) = PackMirrorApi.fileName(pack.kind.id, pack.entry.version)

    private fun onServer(vararg fixtures: PackFixture) {
        server.manifest = PackFixture.manifest(*fixtures.map { it.entry }.toTypedArray())
        fixtures.forEach { server.files[it.entry.path] = it.bytes }
    }

    private fun onMirror(vararg fixtures: PackFixture, keys: TestPackKeys = TestPackKeys.server) {
        mirror.manifest = PackFixture.mirrorManifest(*fixtures.map { it.entry }.toTypedArray(), keys = keys)
        fixtures.forEach { mirror.files[assetName(it)] = it.bytes }
    }

    private fun name(id: Long) = core.database.foodQueries.foodById(id).executeAsOneOrNull()?.name_en
    private fun state() = packs.state.value.of(PackKind.GENERIC)
    private fun filesLeft() = folder.list()!!.toList()
    private fun mirrorTargets() = mirror.seen.map { "${it.host}${it.path}" }
    private fun logged() = core.requestLog.requests.value.reversed().map { Triple(it.kind, it.detail, it.outcome) }

    @Test
    fun whenOurServerIsDownAPackComesFromTheMirror() = runTest {
        val pack = generic()
        onMirror(pack)
        server.down = true

        assertEquals(PackOutcome.INSTALLED, packs.install(PackKind.GENERIC))

        assertEquals("Rice, white, raw", name(1))
        assertEquals("2026-12-13.1", state().installed?.version)
        assertEquals(PackActivity.Idle, state().activity)
        assertEquals(emptyList(), filesLeft())
        // Our server was asked first, once. Then the list and the file, each from the mirror and, after its
        // redirect, from the file host.
        assertEquals(listOf("/api/app/v1/packs/manifest"), server.paths)
        assertEquals(
            listOf(
                "mirror.test/owner/app/releases/download/packs-latest/manifest.signed.json",
                "files.mirror.test/store/manifest.signed.json",
                "mirror.test/owner/app/releases/download/packs-latest/generic-2026-12-13.1.sqlite.gz",
                "files.mirror.test/store/generic-2026-12-13.1.sqlite.gz",
            ),
            mirrorTargets(),
        )
        // The address the mirror handed out is used as it is (its token included), once.
        assertEquals(listOf("", "token=${FakeServer.MIRROR_TOKEN}", "", "token=${FakeServer.MIRROR_TOKEN}"), mirror.seen.map { it.query })
    }

    @Test
    fun theOtherHostsLearnWhichAppAsksAndNothingElse() = runTest {
        onMirror(generic())
        server.down = true
        assertEquals(PackOutcome.INSTALLED, packs.install(PackKind.GENERIC))

        assertEquals("build-key", server.seen.single().headers[AppHttp.APP_KEY_HEADER]) // our server gets the key of the build
        assertEquals(4, mirror.seen.size)
        val known = setOf(HttpHeaders.UserAgent, HttpHeaders.Accept, HttpHeaders.AcceptCharset, HttpHeaders.AcceptEncoding)
        for (seen in mirror.seen) {
            assertEquals("GET", seen.method)
            assertEquals("NutriTrack/0.1-test", seen.headers[HttpHeaders.UserAgent])
            assertNull(seen.headers[AppHttp.APP_KEY_HEADER])
            assertNull(seen.headers[HttpHeaders.Cookie])
            assertNull(seen.headers[HttpHeaders.Authorization])
            assertNull(seen.headers[HttpHeaders.Referrer])
            assertTrue(seen.headers.keys.all { it in known }, seen.headers.keys.toString())
        }
    }

    @Test
    fun theActivityLogShowsWhatWentToTheMirror() = runTest {
        onMirror(generic())
        server.down = true
        assertEquals(PackOutcome.INSTALLED, packs.install(PackKind.GENERIC))
        assertEquals(
            listOf(
                Triple(RequestLog.Kind.PACK_LIST, "manifest", RequestLog.Outcome.FAILED),
                Triple(RequestLog.Kind.MIRROR_PACK_LIST, "manifest.signed.json", RequestLog.Outcome.ANSWERED),
                Triple(RequestLog.Kind.MIRROR_PACK_FILE, "generic-2026-12-13.1.sqlite.gz", RequestLog.Outcome.ANSWERED),
            ),
            logged(),
        )
        // The log shows what the user can understand; the one-time address of the file store is not in it.
        assertFalse(core.requestLog.requests.value.any { FakeServer.MIRROR_TOKEN in it.detail })
    }

    @Test
    fun aServerThatAnswersThatItIsBrokenCountsAsDown() = runTest {
        onMirror(generic())
        for (status in listOf(HttpStatusCode.InternalServerError, HttpStatusCode.BadGateway, HttpStatusCode.ServiceUnavailable, HttpStatusCode.GatewayTimeout)) {
            server.failWith = status
            mirror.seen.clear()
            assertEquals(PackOutcome.INSTALLED, packs.install(PackKind.GENERIC), status.toString())
            assertEquals(4, mirror.seen.size, status.toString())
        }
        assertEquals("Rice, white, raw", name(1))
    }

    @Test
    fun anAnswerOfAServerThatWorksIsAnAnswerAndTheMirrorIsNotAsked() = runTest {
        onMirror(generic())
        // Too many requests, a refused app key, a request the server does not take, "not found": the server is there.
        for (status in listOf(
            HttpStatusCode.TooManyRequests, HttpStatusCode.Unauthorized, HttpStatusCode.Forbidden,
            HttpStatusCode.BadRequest, HttpStatusCode.NotFound,
        )) {
            server.failWith = status
            assertEquals(PackOutcome.UNREACHABLE, packs.install(PackKind.GENERIC), status.toString())
            assertEquals(PackActivity.Failed(PackFailure.UNREACHABLE), state().activity)
        }
        // A server that has built no packs yet is there too: its empty list has nothing to sign.
        server.failWith = null
        server.manifest = null
        assertEquals(PackOutcome.FAILED, packs.install(PackKind.GENERIC))
        assertEquals(PackActivity.Failed(PackFailure.NOT_PUBLISHED), state().activity)
        assertTrue(packs.checkForUpdates())
        server.manifest = PackFixture.manifest()
        assertEquals(PackOutcome.FAILED, packs.install(PackKind.GENERIC))
        assertEquals(PackActivity.Failed(PackFailure.NOT_PUBLISHED), state().activity)

        assertEquals(emptyList(), mirror.seen)
        assertNull(name(1))
    }

    @Test
    fun whenOurServerAnswersItIsTheOnlySource() = runTest {
        val ours = generic(rice = "Rice from our server")
        val theirs = generic(rice = "Rice from the mirror", directory = otherWork)
        onServer(ours)
        onMirror(theirs)
        assertEquals(PackOutcome.INSTALLED, packs.install(PackKind.GENERIC))
        assertEquals("Rice from our server", name(1))
        assertEquals(emptyList(), mirror.seen)
    }

    @Test
    fun lookingForUpdatesNeverAsksTheMirror() = runTest {
        onMirror(generic())
        server.down = true
        assertFalse(packs.checkForUpdates())
        assertTrue(packs.state.value.checkFailed)
        assertNull(state().available)
        assertEquals(emptyList(), mirror.seen) // only a download the user started goes to another host
    }

    @Test
    fun inOfflineOnlyModeNothingIsAskedAnywhere() = runTest {
        onMirror(generic())
        server.down = true
        core.appState.setFoodMode(FoodMode.OFFLINE_ONLY)
        assertEquals(PackOutcome.OFFLINE_ONLY, packs.install(PackKind.GENERIC))
        assertFalse(packs.checkForUpdates())
        assertEquals(emptyList(), server.seen)
        assertEquals(emptyList(), mirror.seen)
        assertNull(name(1))
    }

    @Test
    fun switchingToOfflineOnlyStopsAMirrorDownloadToo() = runTest {
        onMirror(generic())
        server.down = true
        mirror.cutDownloadsAfter = 600
        assertEquals(PackOutcome.UNREACHABLE, packs.install(PackKind.GENERIC))
        core.appState.setFoodMode(FoodMode.OFFLINE_ONLY)
        mirror.cutDownloadsAfter = null
        val before = mirror.seen.size
        assertEquals(PackOutcome.OFFLINE_ONLY, packs.install(PackKind.GENERIC))
        assertEquals(before, mirror.seen.size)
        assertNull(name(1))
    }

    @Test
    fun aBuildWithoutAMirrorHasNoSecondPlace() = runTest {
        onMirror(generic())
        server.down = true
        val plain = core(withMirror = false).packs
        assertEquals(PackOutcome.UNREACHABLE, plain.install(PackKind.GENERIC))
        assertEquals(PackActivity.Failed(PackFailure.UNREACHABLE), plain.state.value.of(PackKind.GENERIC).activity)
        assertEquals(emptyList(), mirror.seen)
    }

    @Test
    fun whenTheMirrorIsAwayTooNothingChangesAndTheNextTryWorks() = runTest {
        val pack = generic()
        onMirror(pack)
        server.down = true
        mirror.down = true
        assertEquals(PackOutcome.UNREACHABLE, packs.install(PackKind.GENERIC))
        assertEquals(PackActivity.Failed(PackFailure.UNREACHABLE), state().activity)
        assertNull(name(1))

        // The release does not exist (yet), or GitHub is in trouble: the same for the user.
        mirror.down = false
        for (status in listOf(HttpStatusCode.NotFound, HttpStatusCode.ServiceUnavailable, HttpStatusCode.TooManyRequests)) {
            mirror.failWith = status
            assertEquals(PackOutcome.UNREACHABLE, packs.install(PackKind.GENERIC), status.toString())
        }
        mirror.failWith = null
        mirror.manifest = null
        assertEquals(PackOutcome.UNREACHABLE, packs.install(PackKind.GENERIC))
        assertNull(name(1))
        assertEquals(emptyList(), filesLeft())

        mirror.manifest = PackFixture.mirrorManifest(pack.entry)
        assertEquals(PackOutcome.INSTALLED, packs.install(PackKind.GENERIC))
        assertEquals("Rice, white, raw", name(1))
    }

    @Test
    fun aListOfTheMirrorThatIsNotSignedWithAnAcceptedKeyIsRefusedBeforeAnyFileIsAsked() = runTest {
        val pack = generic()
        server.down = true

        // Signed with a key the app does not know: somebody else's release, or a host that was taken over.
        onMirror(pack, keys = TestPackKeys.stranger)
        assertEquals(PackOutcome.FAILED, packs.install(PackKind.GENERIC))
        assertEquals(PackActivity.Failed(PackFailure.NOT_VERIFIED), state().activity)

        // The right signature over a list that was changed afterwards: the file's checksum swapped for another.
        val good = TestPackKeys.server.sign(PackFixture.GENERATED_AT, listOf(pack.entry))
        val changed = String(Base64.getUrlDecoder().decode(good.manifest)).replace(pack.entry.sha256, "0".repeat(64))
        mirror.manifest = TestPackKeys.toJson(good.copy(manifest = Base64.getUrlEncoder().withoutPadding().encodeToString(changed.toByteArray())))
        assertEquals(PackOutcome.FAILED, packs.install(PackKind.GENERIC))
        assertEquals(PackActivity.Failed(PackFailure.NOT_VERIFIED), state().activity)

        // No signature at all, and a list in the form of our server's answer.
        mirror.manifest = """{"manifest":"${good.manifest}"}"""
        assertEquals(PackOutcome.UNREACHABLE, packs.install(PackKind.GENERIC)) // not an answer the app can read
        mirror.manifest = PackFixture.manifest(pack.entry)
        assertEquals(PackOutcome.UNREACHABLE, packs.install(PackKind.GENERIC))

        assertNull(name(1))
        assertNull(state().installed)
        assertEquals(emptyList(), filesLeft())
        assertFalse(mirrorTargets().any { it.endsWith(".sqlite.gz") }, mirrorTargets().toString()) // no file was fetched
        assertNull(state().available) // and nothing of such a list is shown
    }

    @Test
    fun aFileOfTheMirrorThatIsNotTheSignedOneIsRefused() = runTest {
        val pack = generic()
        onMirror(pack)
        server.down = true

        // Another file under the same name, same size: one byte differs.
        mirror.files[assetName(pack)] = pack.bytes.copyOf().also { it[it.size / 2] = (it[it.size / 2] + 1).toByte() }
        assertEquals(PackOutcome.FAILED, packs.install(PackKind.GENERIC))
        assertEquals(PackActivity.Failed(PackFailure.DAMAGED), state().activity)
        assertNull(name(1))
        assertEquals(emptyList(), filesLeft())

        // A whole other pack, valid in itself, under the name of this one.
        val other = generic(rice = "Rice that nobody signed", directory = otherWork)
        mirror.files[assetName(pack)] = other.bytes
        assertEquals(PackOutcome.FAILED, packs.install(PackKind.GENERIC))
        assertEquals(PackActivity.Failed(PackFailure.DAMAGED), state().activity)
        assertNull(name(1))
        assertEquals(emptyList(), filesLeft())

        // A longer file than the list says is cut off, not stored.
        mirror.files[assetName(pack)] = pack.bytes + ByteArray(500_000)
        assertEquals(PackOutcome.FAILED, packs.install(PackKind.GENERIC))
        assertEquals(PackActivity.Failed(PackFailure.DAMAGED), state().activity)
        assertEquals(emptyList(), filesLeft())

        mirror.files[assetName(pack)] = pack.bytes
        assertEquals(PackOutcome.INSTALLED, packs.install(PackKind.GENERIC))
        assertEquals("Rice, white, raw", name(1))
    }

    @Test
    fun ourServersListMustBeSignedToo() = runTest {
        val pack = generic()
        server.files[pack.entry.path] = pack.bytes
        val json = Json { encodeDefaults = true }
        val plain = com.nutritrack.shared.net.PackManifest(PackFixture.GENERATED_AT, listOf(pack.entry))

        // A server without a signing key (or an old one) answers without the signed list: nothing is installed.
        server.manifest = json.encodeToString(com.nutritrack.shared.net.PackManifest.serializer(), plain)
        assertEquals(PackOutcome.FAILED, packs.install(PackKind.GENERIC))
        assertEquals(PackActivity.Failed(PackFailure.NOT_VERIFIED), state().activity)
        assertFalse(packs.checkForUpdates())
        assertTrue(packs.state.value.checkFailed)

        // Signed with another key.
        server.manifest = PackFixture.manifest(pack.entry, keys = TestPackKeys.stranger)
        assertEquals(PackOutcome.FAILED, packs.install(PackKind.GENERIC))
        assertEquals(PackActivity.Failed(PackFailure.NOT_VERIFIED), state().activity)

        assertNull(name(1))
        assertNull(state().available)
        assertEquals(listOf("/api/app/v1/packs/manifest"), server.paths.distinct()) // no file was fetched
        assertEquals(emptyList(), mirror.seen) // the server answered: the mirror is not a way around its answer
    }

    @Test
    fun anEmptyUnsignedListDoesNotWipeWhatThePhoneKnows() = runTest {
        val pack = generic()
        onServer(pack)
        assertTrue(packs.checkForUpdates())
        assertEquals("2026-12-13.1", state().available?.version)
        // The server lost its packs (a new machine before its first build): the sizes and versions shown stay.
        server.manifest = null
        assertTrue(packs.checkForUpdates())
        assertEquals("2026-12-13.1", state().available?.version)
        assertFalse(packs.state.value.checkFailed)
    }

    @Test
    fun onlyTheSignedPartOfOurServersAnswerCounts() = runTest {
        val real = generic()
        val forged = generic(version = "2026-12-14.1", rice = "Rice that nobody signed", directory = otherWork)
        server.files[real.entry.path] = real.bytes
        server.files[forged.entry.path] = forged.bytes
        // Somebody between the server and the phone rewrote the readable part of the answer and left the signed
        // part alone: another version, another file, its checksum.
        val signed: SignedPackManifest = TestPackKeys.server.sign(PackFixture.GENERATED_AT, listOf(real.entry))
        server.manifest = Json { encodeDefaults = true }.encodeToString(
            com.nutritrack.shared.net.PackManifest.serializer(),
            com.nutritrack.shared.net.PackManifest(PackFixture.GENERATED_AT, listOf(forged.entry), signed),
        )

        assertTrue(packs.checkForUpdates())
        assertEquals("2026-12-13.1", state().available?.version)
        assertEquals(PackOutcome.INSTALLED, packs.install(PackKind.GENERIC))
        assertEquals("Rice, white, raw", name(1))
        assertEquals("2026-12-13.1", state().installed?.version)
        assertFalse(forged.entry.path in server.paths)
    }

    @Test
    fun aRedirectIsFollowedOnceAndOnlyToAFileHostOfTheMirror() = runTest {
        val pack = generic()
        onMirror(pack)
        server.down = true

        for (elsewhere in listOf(
            "https://elsewhere.test/store/manifest.signed.json",
            "http://files.mirror.test/store/manifest.signed.json", // the file host, but not over HTTPS
            "https://files.mirror.test:8443/store/manifest.signed.json",
            "https://server.test/api/app/v1/packs/manifest", // not back to our own server either
        )) {
            mirror.seen.clear()
            mirror.redirectTo = elsewhere
            assertEquals(PackOutcome.UNREACHABLE, packs.install(PackKind.GENERIC), elsewhere)
            assertEquals(listOf(FakeServer.MIRROR_HOST), mirror.hosts, elsewhere) // the first request, and no second one
        }
        assertEquals(1, server.seen.map { it.path }.distinct().size) // only the manifest requests of the app itself

        // A file host that redirects again is not followed a second time.
        mirror.redirectTo = null
        mirror.redirectTwice = true
        mirror.seen.clear()
        assertEquals(PackOutcome.UNREACHABLE, packs.install(PackKind.GENERIC))
        assertEquals(listOf(FakeServer.MIRROR_HOST, FakeServer.MIRROR_FILE_HOST), mirror.hosts)
        assertNull(name(1))

        mirror.redirectTwice = false
        assertEquals(PackOutcome.INSTALLED, packs.install(PackKind.GENERIC))
        assertEquals("Rice, white, raw", name(1))
    }

    @Test
    fun aBrokenMirrorDownloadGoesOnFromWhereItStopped() = runTest {
        val pack = generic()
        onMirror(pack)
        server.down = true
        assertTrue(pack.bytes.size > 1500, "the fixture is ${pack.bytes.size} bytes")

        mirror.cutDownloadsAfter = 1000
        assertEquals(PackOutcome.UNREACHABLE, packs.install(PackKind.GENERIC))
        val part = filesLeft().single()
        assertEquals(1000, File(folder, part).length())
        assertTrue(mirror.seen.none { HttpHeaders.Range in it.headers })

        mirror.cutDownloadsAfter = null
        assertEquals(PackOutcome.INSTALLED, packs.install(PackKind.GENERIC))
        // The range goes to both hosts of the second try: the one that redirects and the one that sends the bytes.
        val ranges = mirror.seen.filter { it.path.endsWith(".sqlite.gz") }.takeLast(2).map { it.headers[HttpHeaders.Range] }
        assertEquals(listOf<String?>("bytes=1000-", "bytes=1000-"), ranges)
        assertEquals("Rice, white, raw", name(1))
        assertEquals(emptyList(), filesLeft())
    }

    @Test
    fun aPartFromOurServerIsNotContinuedWithTheMirrorsFile() = runTest {
        // Our server and the mirror each build their own files: the same version can be two different files.
        val ours = generic(rice = "Rice from our server")
        val theirs = generic(rice = "Rice from the mirror", directory = otherWork)
        assertEquals(ours.entry.version, theirs.entry.version)
        assertTrue(ours.entry.sha256 != theirs.entry.sha256)
        onServer(ours)
        onMirror(theirs)

        server.cutDownloadsAfter = 1000
        assertEquals(PackOutcome.UNREACHABLE, packs.install(PackKind.GENERIC))
        assertEquals(1000, File(folder, filesLeft().single()).length())

        server.down = true
        assertEquals(PackOutcome.INSTALLED, packs.install(PackKind.GENERIC))
        assertTrue(mirror.seen.none { HttpHeaders.Range in it.headers }) // from the first byte
        assertEquals("Rice from the mirror", name(1))
        assertEquals(emptyList(), filesLeft())
    }

    @Test
    fun anOlderPackIsNeverInstalledOverANewerOne() = runTest {
        val old = generic(version = "2026-12-13.1", rice = "Rice of the old pack")
        val new = generic(version = "2026-12-20.1", rice = "Rice of the new pack", directory = otherWork)
        onServer(new)
        assertEquals(PackOutcome.INSTALLED, packs.install(PackKind.GENERIC))
        assertEquals("Rice of the new pack", name(1))

        // The mirror is a week behind, or hands out a list that was signed once: properly signed, and older.
        onMirror(old)
        server.down = true
        assertEquals(PackOutcome.INSTALLED, packs.install(PackKind.GENERIC))
        assertEquals("2026-12-20.1", state().installed?.version)
        assertEquals("Rice of the new pack", name(1))
        assertEquals(PackActivity.Idle, state().activity)
        assertFalse(mirrorTargets().any { it.endsWith(".sqlite.gz") }) // not even downloaded
        assertFalse(state().updateAvailable)

        // The same from our own server.
        server.down = false
        onServer(old)
        assertEquals(PackOutcome.INSTALLED, packs.install(PackKind.GENERIC))
        assertEquals("Rice of the new pack", name(1))
        assertFalse(old.entry.path in server.paths)
    }

    @Test
    fun aNewerPackOfTheMirrorUpdatesThePackOfOurServer() = runTest {
        val first = generic(version = "2026-12-13.1", rice = "Rice of the first pack")
        val second = generic(version = "2026-12-20.1", rice = "Rice of the second pack", directory = otherWork)
        onServer(first)
        assertEquals(PackOutcome.INSTALLED, packs.install(PackKind.GENERIC))
        onMirror(second)
        server.down = true
        assertEquals(PackOutcome.INSTALLED, packs.install(PackKind.GENERIC))
        assertEquals("2026-12-20.1", state().installed?.version)
        assertEquals("Rice of the second pack", name(1))
    }
}
