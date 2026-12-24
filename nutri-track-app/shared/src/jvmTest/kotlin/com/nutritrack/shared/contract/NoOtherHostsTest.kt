package com.nutritrack.shared.contract

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The app talks to one host, the `APP_API_BASE_URL` of its build, and through one HTTP client
 * (`shared/net/AppHttp`, which also refuses every request in offline-only mode). The one exception is a pack
 * download while that host cannot be reached: it may go to the release folder on GitHub (`PACK_MIRROR_URL`) and
 * to the file hosts GitHub redirects to, and nothing but a pack download may ([thePackMirrorIsOnlyForPackDownloads]).
 * The other exception is a lookup in Open Food Facts while that host cannot be reached (`OFF_DIRECT_URL`): one
 * product by its barcode or a search by name, and nothing else ([openFoodFactsIsOnlyForLookupsOfTheDirectStep]).
 * This test reads the app's own sources and fails when
 * - a URL is written into the code that is not on the short list below (each entry says why it is harmless),
 * - a second HTTP client is built, or another way to open a connection is used,
 * - a library that phones home (analytics, crash reports, remote images, Google's ML Kit) is added to the build,
 * - something is written to the system log.
 *
 * New link for the user to open in their browser? Add it to [ALLOWED] with its reason. New request? It goes to our
 * server through `AppHttp`; there is nothing to add here.
 */
class NoOtherHostsTest {
    private class Allowed(val file: Regex, val url: Regex, val why: String)

    private class Found(val file: String, val line: Int, val text: String) {
        override fun toString() = "$file:$line  $text"
    }

    private val root = ServerFiles.appRoot

    /** Main sources and resources of every module (no tests, no build output) and the build scripts. */
    private val files: List<File> by lazy {
        val modules = listOf("shared", "composeApp", "androidApp").map { File(root, it) }
        val sources = modules.flatMap { module ->
            File(module, "src").listFiles().orEmpty()
                .filter { it.isDirectory && !it.name.endsWith("Test") && it.name != "test" }
                .flatMap { set -> set.walkTopDown().filter { it.isFile && it.extension.lowercase() !in BINARY }.toList() }
        }
        val scripts = modules.map { File(it, "build.gradle.kts") } +
            listOf("build.gradle.kts", "settings.gradle.kts", "gradle.properties", "gradle/libs.versions.toml").map { File(root, it) }
        sources + scripts.filter { it.isFile }
    }

    private fun path(file: File) = file.relativeTo(root).invariantSeparatorsPath

    private fun find(pattern: Regex, among: List<File> = files): List<Found> = among.flatMap { file ->
        file.readLines().flatMapIndexed { index, line -> pattern.findAll(line).map { Found(path(file), index + 1, it.value) } }
    }

    @Test
    fun theSourcesAreReallyRead() {
        // A wrong folder would make every check below pass on nothing.
        assertTrue(files.size > 150, "only ${files.size} files found under $root")
        for (expected in listOf("shared/src/commonMain/kotlin/com/nutritrack/shared/net/AppHttp.kt", "androidApp/build.gradle.kts",
            "androidApp/src/main/AndroidManifest.xml", "gradle/libs.versions.toml")) {
            assertTrue(files.any { path(it) == expected }, "$expected is not among the files that are checked")
        }
        assertTrue(files.none { path(it).contains("Test/") || path(it).contains("/build/") })
        assertEquals(listOf("http://a.example/x", "https://b.example"), URL.findAll("""see "http://a.example/x" and (https://b.example)""").map { it.value }.toList())
    }

    @Test
    fun theReservedNamesLetNoRealHostThrough() {
        for (real in listOf("https://api.example.org", "https://myexample.com", "https://example.com.evil.com", "https://test.com",
            "https://a.test.com/x.test", "https://11.0.0.1", "https://8.8.8.8", "https://localhost@evil.com", "https://world.openfoodfacts.org")) {
            assertTrue(!RESERVED.matches(real), real)
        }
    }

    @Test
    fun noUrlIsHardCodedExceptTheListedOnes() {
        val urls = find(URL)
        val strangers = urls.filter { found -> ALLOWED.none { it.file.containsMatchIn(found.file) && it.url.matches(found.text) } }
        assertEquals(emptyList(), strangers.map { it.toString() }, "URLs written into the app that are not on the list of this test")
        // The debug default of the server address is the one and only address in the build.
        assertEquals(listOf("androidApp/build.gradle.kts"), urls.filter { it.text.startsWith("http://10.0.2.2") }.map { it.file }.distinct())
    }

    @Test
    fun thereIsOneHttpClientAndNoOtherWayOut() {
        val kotlin = files.filter { it.extension == "kt" }
        assertEquals(
            listOf("shared/src/commonMain/kotlin/com/nutritrack/shared/net/AppHttp.kt"),
            find(Regex("""\bHttpClient\s*[({]"""), kotlin).map { it.file },
            "HttpClient is built in one place, where offline-only mode and the host are enforced",
        )
        // The platform engines are handed to that one client and to nothing else.
        assertEquals(
            listOf("HttpEngine.android.kt", "HttpEngine.ios.kt", "HttpEngine.jvm.kt"),
            find(Regex("""\b(OkHttp|Darwin|CIO|Android|Java|Curl|WinHttp)\.create\b|\bOkHttpClient\b"""), kotlin).map { it.file.substringAfterLast('/') }.distinct().sorted(),
        )
        val otherWays = Regex(
            """\bHttpURLConnection\b|\bHttpsURLConnection\b|\bjava\.net\.(URL|Socket|URI)\b|\bopenConnection\s*\(|\bopenStream\s*\(|""" +
                """\bNSURLSession\b|\bNSURLConnection\b|\bWebView\b|\bDownloadManager\b|\bDatagramSocket\b|\bWebSocket""",
        )
        assertEquals(emptyList(), find(otherWays, kotlin).map { it.toString() }, "connections that do not go through AppHttp")
    }

    /**
     * Other hosts than our server are reachable for one thing, a pack download from the mirror, and only by a
     * request that carries the mark `AppHttp.PACK_MIRROR`. The mark is set in one class, the one that fetches the
     * signed pack list and a pack file; that class is built in one place and used by the pack manager alone. The
     * host names GitHub redirects to are written down once, next to the rule that allows them.
     */
    @Test
    fun thePackMirrorIsOnlyForPackDownloads() {
        val kotlin = files.filter { it.extension == "kt" }
        fun where(pattern: String) = find(Regex(pattern), kotlin).map { it.file.substringAfterLast('/') }.distinct().sorted()
        assertEquals(listOf("AppHttp.kt", "PackMirrorApi.kt"), where("""\bPACK_MIRROR\b"""))
        assertEquals(listOf("OpenFoodFactsApi.kt", "PackMirrorApi.kt"), where("""attributes\.put\("""), "a request is marked in two classes")
        assertEquals(listOf("PackMirrorApi.kt"), where("""attributes\.put\(AppHttp\.PACK_MIRROR\b"""), "and this mark in one")
        assertEquals(listOf("NutriCore.kt", "PackMirrorApi.kt"), where("""\bPackMirrorApi\s*\("""))
        assertEquals(listOf("AppHttp.kt", "NutriCore.kt", "PackManager.kt", "PackMirrorApi.kt"), where("""\bPackMirrorApi\b"""))
        assertEquals(listOf("AppHttp.kt"), where("""githubusercontent"""))
        // The mirror's address is a setting of the build, in one place; no other file names GitHub's download folder.
        assertEquals(
            listOf("androidApp/build.gradle.kts"),
            find(Regex("""releases/download/packs-latest""")).map { it.file }.distinct(),
        )
        // The class has two requests, the list and a file, and both go through the one function that marks them.
        val api = File(root, "shared/src/commonMain/kotlin/com/nutritrack/shared/net/PackMirrorApi.kt").readText()
        assertEquals(1, Regex("""http\.client\.""").findAll(api).count())
    }

    /**
     * Open Food Facts is reachable for one thing, a lookup while our server is not there, and only by a request that
     * carries the mark `AppHttp.OPEN_FOOD_FACTS`. The mark is set in one class, the one with the two requests (a
     * product by its barcode, a search by name); that class is built in one place and used by `DirectLookup` alone,
     * which refuses in offline-only mode and with Privacy's switch off (`DirectLookupTest`). The host is a setting of
     * the build, written down once.
     */
    @Test
    fun openFoodFactsIsOnlyForLookupsOfTheDirectStep() {
        val kotlin = files.filter { it.extension == "kt" }
        fun where(pattern: String) = find(Regex(pattern), kotlin).map { it.file.substringAfterLast('/') }.distinct().sorted()
        assertEquals(listOf("AppHttp.kt", "OpenFoodFactsApi.kt"), where("""\bOPEN_FOOD_FACTS\b"""))
        assertEquals(listOf("OpenFoodFactsApi.kt"), where("""attributes\.put\(AppHttp\.OPEN_FOOD_FACTS\b"""))
        assertEquals(listOf("NutriCore.kt", "OpenFoodFactsApi.kt"), where("""\bOpenFoodFactsApi\s*\("""))
        assertEquals(listOf("AppHttp.kt", "DirectLookup.kt", "NutriCore.kt", "OpenFoodFactsApi.kt"), where("""\bOpenFoodFactsApi\b"""))
        // The class has two requests, and each is marked.
        val api = File(root, "shared/src/commonMain/kotlin/com/nutritrack/shared/net/OpenFoodFactsApi.kt").readText()
        assertEquals(2, Regex("""http\.client\.""").findAll(api).count())
        assertEquals(2, Regex("""attributes\.put\(AppHttp\.OPEN_FOOD_FACTS, Unit\)""").findAll(api).count())
        // Its host is a setting of the build; elsewhere the name appears only in the licence line the app shows.
        assertEquals(
            listOf(
                "androidApp/build.gradle.kts",
                "composeApp/src/commonMain/composeResources/values-ru/strings.xml",
                "composeApp/src/commonMain/composeResources/values/strings.xml",
            ),
            find(Regex("""openfoodfacts\.(org|net)""")).map { it.file }.distinct().sorted(),
        )
        assertEquals(
            listOf("licences_data_off"),
            find(Regex("""<string name="(\w+)">.*openfoodfacts\.org""")).map { it.text.substringAfter("name=\"").substringBefore('"') }.distinct(),
        )
    }

    /**
     * Coach features (P2) talk to the relay endpoints of our server. The relay client is built in one place,
     * `P2Service`, and every call goes through `P2Sync`, which refuses to make one while coach mode is off and no
     * coach is connected (`P2SyncTest.withCoachModeOffAndNoCoachTheRelayIsNeverCalled`); offline-only mode is
     * enforced by `AppHttp` like for every request (`P2SyncTest.offlineOnlyModeBlocksTheRelayToo`).
     */
    @Test
    fun nothingIsWrittenToTheLog() {
        // The system log can be read by whoever has the phone on a cable, and it ends up in bug reports.
        val log = Regex("""\b(println|printStackTrace|android\.util\.Log|Log\.[vdiwe]|System\.(out|err)|NSLog)\b""")
        assertEquals(1, log.findAll("import android.util.Log").count())
        assertEquals(emptyList(), find(log, files.filter { it.extension == "kt" }).map { it.toString() })
    }

    @Test
    fun theRelayIsReachedOnlyThroughP2() {
        val kotlin = files.filter { it.extension == "kt" }
        assertEquals(
            listOf("P2Service.kt", "RelayApi.kt"),
            find(Regex("""::RelayApi\b|\bRelayApi\s*\("""), kotlin).map { it.file.substringAfterLast('/') }.distinct().sorted(),
        )
        assertEquals(
            listOf("shared/src/commonMain/kotlin/com/nutritrack/shared/p2/relay/RelayApi.kt"),
            find(Regex("""/api/app/v1/relay"""), kotlin).map { it.file }.distinct(),
        )
        // The relay client is used by the P2 package only.
        assertEquals(
            emptyList(),
            find(Regex("""\bRelayApi\b"""), kotlin).filterNot { it.file.contains("/shared/p2/") }.map { it.toString() },
        )
    }

    @Test
    fun theBuildHasNoLibraryThatPhonesHome() {
        val scripts = files.filter { it.name.endsWith(".kts") || it.name.endsWith(".toml") }
        val phoningHome = Regex(
            // mlkit: Google's on-device models upload usage logs (the scanner decodes with zxing-cpp instead).
            "firebase|crashlytics|sentry|bugsnag|appcenter|analytics|play-services|\\bgms\\b|mlkit|amplitude|mixpanel|datadog|" +
                "retrofit|volley|\\bcoil\\b|glide|picasso|admob|facebook",
            RegexOption.IGNORE_CASE,
        )
        assertEquals(emptyList(), find(phoningHome, scripts).map { it.toString() })
        // The only network libraries are Ktor's client and its engines.
        val catalog = File(root, "gradle/libs.versions.toml").readLines().filter { it.contains("module =") }
        assertEquals(
            listOf("ktor-client-core", "ktor-client-darwin", "ktor-client-mock", "ktor-client-okhttp"),
            catalog.filter { it.contains("ktor") || it.contains("okhttp") || it.contains("http") }.map { it.substringBefore(" =").trim() }.sorted(),
        )
    }

    @Test
    fun theManifestAsksForTheNetworkAndNothingElseOfThatKind() {
        val manifest = File(root, "androidApp/src/main/AndroidManifest.xml").readText()
        val permissions = Regex("""<uses-permission[^>]*android:name="([^"]+)"""").findAll(manifest).map { it.groupValues[1] }.toList()
        // INTERNET for our server; ACCESS_NETWORK_STATE is what WorkManager needs for "Wi-Fi only".
        assertTrue("android.permission.INTERNET" in permissions)
        assertEquals(
            emptyList(),
            permissions.filter { it.contains("LOCATION") || it.contains("CONTACTS") || it.contains("PHONE_STATE") || it.contains("AD_ID") },
        )
        // Clear-text HTTP is for the debug build only (the emulator talks to the developer's machine).
        assertTrue(!manifest.contains("usesCleartextTraffic"), "clear-text traffic must not be allowed in the release manifest")
    }

    private companion object {
        val BINARY = setOf("png", "jpg", "jpeg", "webp", "gif", "ico", "db", "ttf", "otf", "jar", "keystore", "jks", "pack")

        val URL = Regex("""https?://[^\s"'<>)\\`]+""")

        /** example.com, *.localhost, *.test and *.local (reserved names) and private addresses; no real host. */
        val RESERVED = Regex(
            """https?://(\w+@)?((\w+\.)*(example\.com|localhost|test|local)|10(\.\d+){3}|192\.168(\.\d+){2}|\[::1])(:\d+)?(/\S*)?""",
        )

        val ALLOWED = listOf(
            Allowed(
                Regex("""^androidApp/build\.gradle\.kts$"""), Regex("""http://10\.0\.2\.2:8080"""),
                "debug default of APP_API_BASE_URL: the developer's machine as the emulator sees it, i.e. our server",
            ),
            Allowed(
                Regex("""^androidApp/build\.gradle\.kts$"""), RESERVED,
                "examples of checkReleaseAddressRule: names and addresses that are nobody's on the internet",
            ),
            Allowed(
                Regex("""^androidApp/build\.gradle\.kts$"""),
                Regex("""https://github\.com/balmasov/nutri-track-bot/releases/download/packs-latest"""),
                "default of PACK_MIRROR_URL: the release folder packs are downloaded from when our server cannot be reached, " +
                    "every one checked against the signed pack list (AppHttp lets only a marked pack download go there)",
            ),
            Allowed(
                Regex("""^androidApp/build\.gradle\.kts$"""), Regex("""https?://(user@)?github\.com(:8443)?(/|/owner[\w./-]*)?"""),
                "examples of checkReleaseAddressRule for the pack mirror and the form its message names: never requested",
            ),
            Allowed(
                Regex("""^androidApp/build\.gradle\.kts$"""), Regex("""https://world\.openfoodfacts\.org"""),
                "default of OFF_DIRECT_URL: where a lookup goes while our server cannot be reached, unless the user switched " +
                    "that off in Privacy or the app is offline-only (AppHttp lets only a marked lookup go there)",
            ),
            Allowed(
                Regex("""^androidApp/build\.gradle\.kts$"""), Regex("""https?://world\.openfoodfacts\.(org|net)/?"""),
                "examples of checkReleaseAddressRule for the direct lookup: never requested",
            ),
            Allowed(Regex("""\.xml$"""), Regex("""http://schemas\.android\.com/\S+"""), "XML namespace, a name that is never requested"),
            Allowed(
                Regex("""ui/more/AboutScreen\.kt$"""), Regex("""https://github\.com/\S+"""),
                "the source code link of the About screen: handed to the browser when the user taps it",
            ),
            Allowed(
                Regex("""ui/goals/GoalsScreen\.kt$"""), Regex("""https://www\.nal\.usda\.gov/\S+"""),
                "the USDA calculator link of the goal screen: handed to the browser when the user taps it",
            ),
            Allowed(
                Regex("""ui/more/AppStatusCards\.kt$"""), Regex("""https://play\.google\.com/store/apps/details\?id=com\.nutritrack\.app"""),
                "the app's store page, for a required or new version: handed to the system when the user taps it",
            ),
            Allowed(
                Regex("""composeResources/files/licences/\S+\.txt$"""), Regex("""https?://\S+"""),
                "addresses inside licence texts, which the app shows as plain text",
            ),
            Allowed(
                Regex("""^composeApp/src/commonMain/composeResources/files/packs/generic\.json$"""),
                Regex("""https://(creativecommons\.org/publicdomain/zero/1\.0/|fdc\.nal\.usda\.gov)"""),
                "licence and attribution of the basic pack inside the app, as its manifest entry has them: the app does not " +
                    "read them from there (it shows the ones in the pack file, as plain text)",
            ),
        )
    }
}
