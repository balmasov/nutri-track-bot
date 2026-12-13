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
