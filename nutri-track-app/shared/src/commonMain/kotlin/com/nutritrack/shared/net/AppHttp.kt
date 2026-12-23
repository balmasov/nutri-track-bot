package com.nutritrack.shared.net

import app.cash.sqldelight.db.SqlDriver
import io.ktor.client.HttpClient
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.api.createClientPlugin
import io.ktor.client.plugins.defaultRequest
import io.ktor.client.request.header
import io.ktor.http.DEFAULT_PORT
import io.ktor.http.HttpHeaders
import io.ktor.http.Url
import io.ktor.http.encodedPath

/**
 * Build-time settings of the connection to our server, the only host the app talks to.
 *
 * @param baseUrl    `APP_API_BASE_URL` of the build: scheme, host and, if needed, port of our server, no path
 * @param appVersion goes into `User-Agent: NutriTrack/<version>`; it identifies the app, never the user
 * @param appKey     `X-App-Key`, only when the server operator set one; not a secret and not authentication
 * @param appVersionCode the build's `versionCode`, compared on the phone with the versions the server supports
 *                   ([AppStatusStore]) and never sent; null: the build does not ask (tests)
 */
data class ServerConfig(
    val baseUrl: String,
    val appVersion: String,
    val appKey: String? = null,
    val appVersionCode: Int? = null,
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
 */
class ServerAccess(
    val config: ServerConfig,
    val engine: HttpClientEngine,
    val packDirectory: String,
    val openPack: (String) -> SqlDriver,
    val closeConnections: () -> Unit = {},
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

/** Thrown instead of sending a request to any host but our server. */
class ForeignHostException(host: String) : IllegalStateException("Not our server: $host")

/**
 * The app's only way to the network. Every HTTP client of the app is [client]; nothing else may create one
 * (`NoOtherHostsTest` checks the sources).
 *
 * Three rules are enforced here, before a request reaches the engine, so no code path can get around them:
 * - **offline-only mode**: every request fails at once with [OfflineOnlyException]; no connection is opened, and
 *   connections that are still open from the online mode are closed ([disconnect]);
 * - **one host**: a request to anything but [ServerConfig.baseUrl] fails with [ForeignHostException], and
 *   redirects are not followed;
 * - **update required**: when the server no longer supports this version of the app, every request but the one for
 *   [STATUS_PATH] fails with [UpdateRequiredException].
 *
 * Requests carry no cookie, no user id and no device id: only `User-Agent: NutriTrack/<version>` and, when the
 * build has one, the static `X-App-Key`. The status request has neither the version nor the key.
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

        /** Which app versions the server supports ([AppStatusCheck]). */
        const val STATUS_PATH = "/api/app/v1/status"
        const val CONNECT_TIMEOUT_MS = 10_000L
        const val REQUEST_TIMEOUT_MS = 15_000L
        const val SOCKET_TIMEOUT_MS = 15_000L
    }
}
