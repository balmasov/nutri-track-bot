package com.nutritrack.shared.net

import app.cash.sqldelight.db.SqlDriver
import com.nutritrack.shared.packs.PackSigningKeys
import io.ktor.client.HttpClient
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.api.createClientPlugin
import io.ktor.client.plugins.defaultRequest
import io.ktor.client.request.header
import io.ktor.http.DEFAULT_PORT
import io.ktor.http.HttpHeaders
import io.ktor.http.URLBuilder
import io.ktor.http.URLProtocol
import io.ktor.http.Url
import io.ktor.http.encodedPath
import io.ktor.util.AttributeKey

/**
 * The second place the food packs can be downloaded from, for when our server cannot be reached: the assets of a
 * GitHub release, which the weekly workflow of the repository fills (`.github/workflows/packs.yml`). The files are
 * `<baseUrl>/manifest.signed.json` and `<baseUrl>/<name>-<version>.sqlite.gz`.
 *
 * GitHub answers a download with a redirect to a host of its file store, so that host is allowed too, for that one
 * step and over HTTPS only. Nothing but these downloads may go to either host ([AppHttp]).
 *
 * @param baseUrl    the folder of the files, no trailing slash needed
 * @param assetHosts the hosts [baseUrl] may redirect a download to
 */
data class PackMirror(val baseUrl: String, val assetHosts: Set<String> = GITHUB_ASSET_HOSTS) {
    /** The address without a trailing slash. */
    val root: String get() = baseUrl.trim().trimEnd('/')

    private val folder = Url(root)

    init {
        require(folder.host.isNotEmpty() && folder.encodedPath.trim('/').isNotEmpty()) { "The pack mirror is a folder of a host, not $baseUrl" }
    }

    /** True for an address inside the folder of the mirror, or any HTTPS address of a host it may redirect to. */
    internal fun allows(url: URLBuilder): Boolean {
        val port = if (url.port == DEFAULT_PORT) url.protocol.defaultPort else url.port
        val inFolder = url.host == folder.host && port == folder.port && url.protocol == folder.protocol &&
            url.encodedPath.startsWith(folder.encodedPath.trimEnd('/') + "/") && ".." !in url.encodedPath && '%' !in url.encodedPath
        val asset = url.host in assetHosts && url.protocol == URLProtocol.HTTPS && port == URLProtocol.HTTPS.defaultPort
        return inFolder || asset
    }

    companion object {
        const val GITHUB = "github.com"

        /**
         * Where `github.com/<owner>/<repo>/releases/download/...` redirects to: the first is what GitHub uses today
         * (seen 2026-12-23), the second is what it used before.
         */
        val GITHUB_ASSET_HOSTS = setOf("release-assets.githubusercontent.com", "objects.githubusercontent.com")

        /**
         * The mirror of a build setting (`PACK_MIRROR_URL`); null for an empty one. GitHub's file hosts are allowed
         * only for a folder on GitHub: a mirror on another host (a test) serves its files itself.
         */
        fun of(setting: String): PackMirror? {
            val address = setting.trim()
            if (address.isEmpty()) return null
            return PackMirror(address, if (Url(address).host == GITHUB) GITHUB_ASSET_HOSTS else emptySet())
        }
    }
}

/**
 * Open Food Facts as the phone itself may ask it while our server is not there ([OpenFoodFactsApi]): one product
 * by its barcode and a search by name, and nothing else of that host ([allows]).
 *
 * @param baseUrl    `OFF_DIRECT_URL` of the build: scheme, host and, if needed, port; no path
 * @param platform   "Android" or "iOS", for the `User-Agent`
 * @param projectUrl `PROJECT_URL` of the build: the project's page, so that Open Food Facts can tell who asks; empty
 *                   until the project has one. Never an email address, never anything about the user.
 */
data class OpenFoodFacts(val baseUrl: String, val platform: String, val projectUrl: String = "") {
    /** The address without a trailing slash. */
    val root: String get() = baseUrl.trim().trimEnd('/')

    private val host = Url(root)

    init {
        require(host.host.isNotEmpty() && host.encodedPath.trim('/').isEmpty()) { "Open Food Facts is a host, not $baseUrl" }
    }

    /** `NutriTrack/1.2 (Android; +<project page>)`: the app, its version and platform, and the project's page. */
    fun userAgent(appVersion: String): String {
        val about = listOfNotNull(platform.trim().ifEmpty { null }, projectUrl.trim().ifEmpty { null }?.let { "+$it" })
        return "${AppHttp.APP_NAME}/$appVersion" + if (about.isEmpty()) "" else about.joinToString("; ", " (", ")")
    }

    /** True for the address of a product by its barcode and for the search, on this host; false for everything else. */
    internal fun allows(url: URLBuilder): Boolean {
        val port = if (url.port == DEFAULT_PORT) url.protocol.defaultPort else url.port
        if (url.host != host.host || port != host.port || url.protocol != host.protocol) return false
        val path = url.encodedPath
        return path == SEARCH_PATH || (path.startsWith(PRODUCT_PATH) && path.removePrefix(PRODUCT_PATH).let { code -> code.length in 8..14 && code.all { it in '0'..'9' } })
    }

    companion object {
        /** `GET /api/v2/product/{barcode}`: one product. */
        const val PRODUCT_PATH = "/api/v2/product/"

        /** The search of the website with `json=1`: the one with full-text search (API v2 has none). */
        const val SEARCH_PATH = "/cgi/search.pl"

        /** The settings of a build; null for an empty address: the build never asks Open Food Facts. */
        fun of(setting: String, platform: String, projectUrl: String = ""): OpenFoodFacts? =
            setting.trim().takeIf { it.isNotEmpty() }?.let { OpenFoodFacts(it, platform, projectUrl) }
    }
}

/**
 * Build-time settings of the connection to our server, the host the app talks to.
 *
 * @param baseUrl    `APP_API_BASE_URL` of the build: scheme, host and, if needed, port of our server, no path
 * @param appVersion goes into `User-Agent: NutriTrack/<version>`; it identifies the app, never the user
 * @param appKey     `X-App-Key`, only when the server operator set one; not a secret and not authentication
 * @param appVersionCode the build's `versionCode`, compared on the phone with the versions the server supports
 *                   ([AppStatusStore]) and never sent; null: the build does not ask (tests)
 * @param packMirror `PACK_MIRROR_URL` of the build; null: packs come from our server only
 * @param openFoodFacts `OFF_DIRECT_URL` of the build; null: the app never asks Open Food Facts itself
 */
data class ServerConfig(
    val baseUrl: String,
    val appVersion: String,
    val appKey: String? = null,
    val appVersionCode: Int? = null,
    val packMirror: PackMirror? = null,
    val openFoodFacts: OpenFoodFacts? = null,
) {
    val userAgent: String get() = "${AppHttp.APP_NAME}/$appVersion"

    /** The address without a trailing slash; request paths start with `/`. */
    val root: String get() = baseUrl.trim().trimEnd('/')
}

/**
 * What the platform gives the domain for the server features.
 *
 * @param engine           the HTTP engine ([PlatformHttp.engine]; a mock in tests)
 * @param packDirectory    folder of the app's own storage for pack downloads
 * @param openPack         opens an unpacked pack, a SQLite file at an absolute path, for reading (`DriverFactory.openPack`)
 * @param closeConnections [PlatformHttp.closeConnections]
 * @param packKeys         the public keys a pack list must be signed with. The app never gives them: they are the
 *                         ones built into it. A test signs its packs with a key of its own.
 */
class ServerAccess(
    val config: ServerConfig,
    val engine: HttpClientEngine,
    val packDirectory: String,
    val openPack: (String) -> SqlDriver,
    val closeConnections: () -> Unit = {},
    val packKeys: List<String> = PackSigningKeys.PINNED,
)

/**
 * The platform's HTTP engine, and the one thing the domain needs from it beyond requests.
 *
 * @param closeConnections closes what the engine still holds open to the server: idle keep-alive connections and
 *                         calls that are running. The app calls it when it goes offline-only, so that nothing is
 *                         exchanged afterwards, not even the closing of an old connection. It does not block and
 *                         may be called from any thread, any number of times.
 */
class PlatformHttp(val engine: HttpClientEngine, val closeConnections: () -> Unit = {})

/** The platform's HTTP engine (OkHttp on Android and the JVM, Darwin on iOS). */
expect fun platformHttp(): PlatformHttp

/** Thrown instead of sending a request while the app is in offline-only mode. */
class OfflineOnlyException : IllegalStateException("Offline-only mode: the app opens no network connection")

/** Thrown instead of sending a request to a host the app may not ask, or not for this. */
class ForeignHostException(host: String) : IllegalStateException("Not our server: $host")

/**
 * The app's only way to the network. Every HTTP client of the app is [client]; nothing else may create one
 * (`NoOtherHostsTest` checks the sources).
 *
 * Three rules are enforced here, before a request reaches the engine, so no code path can get around them:
 * - **offline-only mode**: every request fails at once with [OfflineOnlyException]; no connection is opened, and
 *   connections that are still open from the online mode are closed ([disconnect]);
 * - **our server, and two exceptions**: a request to anything but [ServerConfig.baseUrl] fails with
 *   [ForeignHostException], and redirects are not followed. The first exception is a pack download from the mirror
 *   ([PackMirror]): a request that [PackMirrorApi] marks with [PACK_MIRROR] may go to the mirror's folder and to the
 *   hosts it redirects to, and nowhere else. The second is a lookup in Open Food Facts while our server is not
 *   there ([OpenFoodFacts]): a request that [OpenFoodFactsApi] marks with [OPEN_FOOD_FACTS] may go to the product
 *   and search addresses of that host, and nowhere else. No other code sets these marks (`NoOtherHostsTest`);
 * - **update required**: when the server no longer supports this version of the app, every request but the one for
 *   [STATUS_PATH] fails with [UpdateRequiredException].
 *
 * Requests carry no cookie, no user id and no device id: only `User-Agent: NutriTrack/<version>` and, when the
 * build has one, the static `X-App-Key`. The status request has neither the version nor the key, and a request to
 * the mirror or to Open Food Facts never has the key.
 *
 * @param closeConnections [PlatformHttp.closeConnections]
 * @param updateRequired   [AppStatusStore.updateRequired]
 */
class AppHttp(
    val config: ServerConfig,
    engine: HttpClientEngine,
    private val closeConnections: () -> Unit = {},
    private val updateRequired: () -> Boolean = { false },
    private val offlineOnly: () -> Boolean,
) {
    private val server = Url(config.root)

    private val guard = createClientPlugin("OnlyOurServerAndNeverOffline") {
        onRequest { request, _ ->
            if (offlineOnly()) {
                // However the mode was changed, nothing of the online mode is left open after the first refusal.
                disconnect()
                throw OfflineOnlyException()
            }
            val url = request.url
            if (request.attributes.contains(PACK_MIRROR)) {
                if (config.packMirror?.allows(url) != true) throw ForeignHostException(url.host)
                // The key belongs to our server; another host gets nothing but the app's name and version.
                request.headers.remove(APP_KEY_HEADER)
                if (updateRequired()) throw UpdateRequiredException()
                return@onRequest
            }
            if (request.attributes.contains(OPEN_FOOD_FACTS)) {
                val openFoodFacts = config.openFoodFacts
                if (openFoodFacts?.allows(url) != true) throw ForeignHostException(url.host)
                request.headers.remove(APP_KEY_HEADER)
                request.headers[HttpHeaders.UserAgent] = openFoodFacts.userAgent(config.appVersion)
                if (updateRequired()) throw UpdateRequiredException()
                return@onRequest
            }
            // A port that is not written out is the protocol's own.
            val port = if (url.port == DEFAULT_PORT) url.protocol.defaultPort else url.port
            if (url.host != server.host || port != server.port || url.protocol != server.protocol) {
                throw ForeignHostException(url.host)
            }
            if (url.encodedPath == STATUS_PATH) {
                request.headers.remove(APP_KEY_HEADER)
                request.headers[HttpHeaders.UserAgent] = APP_NAME
            } else if (updateRequired()) {
                throw UpdateRequiredException()
            }
        }
    }

    val client: HttpClient = HttpClient(engine) {
        expectSuccess = false
        followRedirects = false
        install(guard)
        install(HttpTimeout) {
            connectTimeoutMillis = CONNECT_TIMEOUT_MS
            requestTimeoutMillis = REQUEST_TIMEOUT_MS
            socketTimeoutMillis = SOCKET_TIMEOUT_MS
        }
        defaultRequest {
            header(HttpHeaders.UserAgent, config.userAgent)
            config.appKey?.takeIf { it.isNotBlank() }?.let { header(APP_KEY_HEADER, it) }
        }
    }

    /** The full address of a server path (`/api/app/v1/...`). */
    fun url(path: String): String = config.root + path

    /**
     * Closes the connections to the server that are still open, and stops the calls that are running. Called when
     * the app goes offline-only: an idle connection would otherwise be closed later, by the server or by a
     * timeout, which is traffic in a mode that promises none.
     */
    fun disconnect() = closeConnections()

    companion object {
        const val APP_NAME = "NutriTrack"
        const val APP_KEY_HEADER = "X-App-Key"

        /** The mark of a pack download from the mirror. Only [PackMirrorApi] sets it. */
        internal val PACK_MIRROR = AttributeKey<Unit>("nutritrack.pack-mirror")

        /** The mark of a lookup in Open Food Facts. Only [OpenFoodFactsApi] sets it. */
        internal val OPEN_FOOD_FACTS = AttributeKey<Unit>("nutritrack.open-food-facts")

        /** Which app versions the server supports ([AppStatusCheck]). */
        const val STATUS_PATH = "/api/app/v1/status"
        const val CONNECT_TIMEOUT_MS = 10_000L
        const val REQUEST_TIMEOUT_MS = 15_000L
        const val SOCKET_TIMEOUT_MS = 15_000L
    }
}
