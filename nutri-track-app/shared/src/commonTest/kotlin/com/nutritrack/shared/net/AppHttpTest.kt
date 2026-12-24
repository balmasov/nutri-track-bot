package com.nutritrack.shared.net

import com.nutritrack.shared.support.FakeServer
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The one HTTP client of the app: offline-only mode and "no host but ours" are enforced in it. */
class AppHttpTest {
    private val server = FakeServer()
    private var offlineOnly = false
    private val http = AppHttp(ServerConfig(FakeServer.BASE_URL + "/", "1.2"), server.engine) { offlineOnly }

    @Test
    fun inOfflineOnlyModeEveryRequestFailsBeforeItIsSent() = runTest {
        offlineOnly = true
        assertFailsWith<OfflineOnlyException> { http.client.get(http.url("/api/app/v1/packs/manifest")) }
        assertFailsWith<OfflineOnlyException> { http.client.get(http.url("/api/app/v1/foods/search?q=rice")) }
        assertEquals(emptyList(), server.seen) // the engine, which would open the connection, was never reached

        offlineOnly = false // the mode is read for every request
        assertEquals(HttpStatusCode.OK, http.client.get(http.url("/api/app/v1/packs/manifest")).status)
        assertEquals(1, server.seen.size)
    }

    @Test
    fun noHostButOurServerIsEverContacted() = runTest {
        for (url in listOf(
            "https://world.openfoodfacts.org/api/v2/product/3017620422003.json",
            "https://api.nal.usda.gov/fdc/v1/foods/search?query=rice",
            "http://server.test/api/app/v1/packs/manifest", // our host, but not the address of the build (http)
            "https://server.test:8443/api/app/v1/packs/manifest",
            "https://evil.server.test/api/app/v1/packs/manifest",
        )) {
            assertFailsWith<ForeignHostException>(url) { http.client.get(url) }
        }
        assertEquals(emptyList(), server.seen)
    }

    @Test
    fun redirectsToAnotherHostAreNotFollowed() = runTest {
        val seen = mutableListOf<String>()
        val redirecting = MockEngine { request ->
            seen.add(request.url.toString())
            respond("", HttpStatusCode.Found, headersOf(HttpHeaders.Location, "https://elsewhere.test/packs"))
        }
        val client = AppHttp(ServerConfig(FakeServer.BASE_URL, "1.2"), redirecting) { false }.client
        assertEquals(HttpStatusCode.Found, client.get(FakeServer.BASE_URL + "/api/app/v1/packs/manifest").status)
        assertEquals(listOf(FakeServer.BASE_URL + "/api/app/v1/packs/manifest"), seen)
    }

    private val mirror = PackMirror(FakeServer.MIRROR_URL, setOf(FakeServer.MIRROR_FILE_HOST))

    private suspend fun AppHttp.marked(url: String) = client.get(url) { attributes.put(AppHttp.PACK_MIRROR, Unit) }

    @Test
    fun aRequestMarkedAsAPackDownloadGoesToTheMirrorAndNowhereElse() = runTest {
        val http = AppHttp(ServerConfig(FakeServer.BASE_URL, "1.2", "build-key", packMirror = mirror), server.engine) { offlineOnly }
        server.mirror.manifest = "{}"

        // The folder of the mirror, and any HTTPS address of the host it hands a download to.
        assertEquals(HttpStatusCode.Found, http.marked(FakeServer.MIRROR_URL + "/manifest.signed.json").status)
        assertEquals(HttpStatusCode.OK, http.marked("https://files.mirror.test/store/manifest.signed.json?token=t").status)
        assertEquals(listOf(FakeServer.MIRROR_HOST, FakeServer.MIRROR_FILE_HOST), server.mirror.hosts)
        // The other host learns which app asks, and not the key of our server.
        for (seen in server.mirror.seen) {
            assertEquals("NutriTrack/1.2", seen.headers[HttpHeaders.UserAgent])
            assertNull(seen.headers[AppHttp.APP_KEY_HEADER])
            assertNull(seen.headers[HttpHeaders.Cookie])
            assertNull(seen.headers[HttpHeaders.Authorization])
        }

        for (url in listOf(
            "https://mirror.test/owner/other/releases/download/packs-latest/manifest.signed.json", // another folder of the host
            "https://mirror.test/owner/app/releases/download/packs-latest-2/x",
            "https://mirror.test/owner/app/releases/download/packs-latest/../../../other/x",
            "https://mirror.test/owner/app/releases/download/packs-latest/%2e%2e/x",
            "https://mirror.test/",
            "http://mirror.test/owner/app/releases/download/packs-latest/x", // not the address of the build (http)
            "https://mirror.test:8443/owner/app/releases/download/packs-latest/x",
            "http://files.mirror.test/store/x",
            "https://files.mirror.test:8443/store/x",
            "https://evil.files.mirror.test/store/x",
            "https://elsewhere.test/store/x",
            "https://world.openfoodfacts.org/api/v2/product/3017620422003",
            // Our own server is not the mirror either: the mark does not widen what a pack download may reach.
            "https://server.test/api/app/v1/foods/search?q=rice",
        )) {
            assertFailsWith<ForeignHostException>(url) { http.marked(url) }
        }
        assertEquals(2, server.mirror.seen.size)
        assertEquals(emptyList(), server.seen)
    }

    @Test
    fun withoutTheMarkTheMirrorIsAForeignHost() = runTest {
        val http = AppHttp(ServerConfig(FakeServer.BASE_URL, "1.2", packMirror = mirror), server.engine) { offlineOnly }
        assertFailsWith<ForeignHostException> { http.client.get(FakeServer.MIRROR_URL + "/manifest.signed.json") }
        assertFailsWith<ForeignHostException> { http.client.get("https://files.mirror.test/store/x") }
        // A build without a mirror has no exception at all.
        val plain = AppHttp(ServerConfig(FakeServer.BASE_URL, "1.2"), server.engine) { offlineOnly }
        assertFailsWith<ForeignHostException> { plain.marked(FakeServer.MIRROR_URL + "/manifest.signed.json") }
        assertEquals(emptyList(), server.mirror.seen)
    }

    @Test
    fun offlineOnlyModeAndARequiredUpdateStopAMirrorRequestToo() = runTest {
        var updateRequired = false
        val http = AppHttp(ServerConfig(FakeServer.BASE_URL, "1.2", packMirror = mirror), server.engine, updateRequired = { updateRequired }) { offlineOnly }
        offlineOnly = true
        assertFailsWith<OfflineOnlyException> { http.marked(FakeServer.MIRROR_URL + "/manifest.signed.json") }
        offlineOnly = false
        updateRequired = true
        assertFailsWith<UpdateRequiredException> { http.marked(FakeServer.MIRROR_URL + "/manifest.signed.json") }
        assertEquals(emptyList(), server.mirror.seen)
    }

    @Test
    fun theMirrorOfTheBuildSetting() {
        assertNull(PackMirror.of(""))
        assertNull(PackMirror.of("  "))
        val github = assertNotNull(PackMirror.of("https://github.com/balmasov/nutri-track-bot/releases/download/packs-latest/"))
        assertEquals("https://github.com/balmasov/nutri-track-bot/releases/download/packs-latest", github.root)
        assertEquals(setOf("release-assets.githubusercontent.com", "objects.githubusercontent.com"), github.assetHosts)
        // Another host (a test server) serves its files itself: GitHub's file hosts are not allowed for it.
        assertEquals(emptySet(), assertNotNull(PackMirror.of("http://10.0.2.2:8090/packs-latest")).assetHosts)
        // A whole host is not a folder: every address of it would be allowed.
        assertFailsWith<IllegalArgumentException> { PackMirror.of("https://github.com") }
        assertFailsWith<IllegalArgumentException> { PackMirror.of("https://github.com/") }
    }

    @Test
    fun requestsSayWhichAppAsksAndNothingAboutTheUser() = runTest {
        http.client.get(http.url("/api/app/v1/foods/search?q=rice")).bodyAsText()
        val headers = server.seen.single().headers
        assertEquals("NutriTrack/1.2", headers[HttpHeaders.UserAgent])
        assertNull(headers[AppHttp.APP_KEY_HEADER]) // no key in this build
        assertNull(headers[HttpHeaders.Cookie])
        assertNull(headers[HttpHeaders.Authorization])
        // Nothing but the request itself and what HTTP needs: no id of the user, the phone or the installation.
        val known = setOf(HttpHeaders.UserAgent, HttpHeaders.Accept, HttpHeaders.AcceptCharset, HttpHeaders.AcceptEncoding)
        assertTrue(headers.keys.all { it in known }, headers.keys.toString())
    }

    @Test
    fun theAppKeyOfTheBuildIsSentWhenThereIsOne() = runTest {
        val withKey = AppHttp(ServerConfig(FakeServer.BASE_URL, "1.2", "build-key"), server.engine) { false }
        withKey.client.get(withKey.url("/api/app/v1/packs/manifest"))
        assertEquals("build-key", server.seen.single().headers[AppHttp.APP_KEY_HEADER])
        assertFalse(AppHttp(ServerConfig(FakeServer.BASE_URL, "1.2", " "), server.engine) { false }
            .also { it.client.get(it.url("/api/app/v1/packs/manifest")) }
            .let { server.seen.last().headers.containsKey(AppHttp.APP_KEY_HEADER) })
    }
}
