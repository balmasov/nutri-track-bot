package com.nutritrack.shared.net

import com.nutritrack.shared.db.NutriDatabase
import io.ktor.client.plugins.timeout
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import kotlin.concurrent.Volatile
import kotlin.time.Clock
import kotlin.time.Duration.Companion.hours
import kotlin.time.Instant

/** Thrown instead of sending a request when our server no longer supports this version of the app. */
class UpdateRequiredException : IllegalStateException("The server needs a newer version of the app")

/**
 * What the server's last answer means for this version of the app.
 *
 * @param updateRequired  the server does not support this version any more: no food and relay calls until an update
 * @param updateAvailable the store has a newer version, and the user has not closed the line about it
 * @param noticeKey       a notice of the server operator; the screens have the texts and ignore a key without one
 */
data class AppStatus(
    val updateRequired: Boolean = false,
    val updateAvailable: Boolean = false,
    val noticeKey: String? = null,
)

/**
 * The server's last answer to `GET /api/app/v1/status`, kept in the database, compared with this build's
 * [versionCode]. An update of the app therefore ends a block at once, without a new answer.
 *
 * @param versionCode null: this build does not take part (tests, previews); nothing is ever required
 */
class AppStatusStore(private val db: NutriDatabase, private val versionCode: Int?, private val clock: Clock) {
    private val q get() = db.serverStatusQueries
    private val _state = MutableStateFlow(AppStatus())

    /** Follows every answer and [dismissUpdate]; empty until the first [refresh]. */
    val state: StateFlow<AppStatus> = _state.asStateFlow()

    @Volatile
    private var loaded = false

    /**
     * Reads the stored answer again (a database read).
     *
     * Two threads can be here at once: the first food call after a start reads the stored answer while the status
     * check it started saves a new one. The reader may then publish the older answer after the newer one. So after
     * publishing, the row is read once more, and the whole thing is repeated when it has changed: the thread that
     * published last has always seen the row as it is.
     */
    fun refresh(): AppStatus {
        while (true) {
            val row = stored()
            val status = if (row == null || versionCode == null) AppStatus() else {
                val age = clock.now() - Instant.fromEpochMilliseconds(row.checked_at)
                val required = versionCode < row.min_supported
                AppStatus(
                    updateRequired = required,
                    updateAvailable = !required && versionCode < row.latest && (row.dismissed_latest ?: 0) < row.latest,
                    // An old notice says nothing about today.
                    noticeKey = row.notice_key?.takeIf { age < NOTICE_MAX_AGE },
                )
            }
            _state.value = status
            loaded = true
            if (stored() == row) return status
        }
    }

    private fun stored() = versionCode?.let { q.serverStatus().executeAsOneOrNull() }

    /** True: [AppHttp] sends nothing but the status request. Reads the database once per process. */
    fun updateRequired(): Boolean = (if (loaded) _state.value else refresh()).updateRequired

    /** The user closed the "new version" line; it comes back with the next version. */
    fun dismissUpdate() {
        q.dismissLatestVersion()
        refresh()
    }

    internal fun save(answer: ApiStatus) {
        q.saveServerStatus(
            answer.minSupportedVersionCode.toLong(), answer.latestVersionCode.toLong(),
            answer.noticeKey?.takeIf(NOTICE_KEY::matches), clock.now().toEpochMilliseconds(),
        )
        refresh()
    }

    companion object {
        private val NOTICE_KEY = Regex("[a-z0-9_]{1,40}")
        private val NOTICE_MAX_AGE = 24.hours
    }
}

/**
 * Asks our server which app versions it supports, along with the food calls the app makes anyway: with the first
 * one after the app was started and then at most every [INTERVAL], failed attempts included. There is no schedule of
 * its own and no request in offline-only mode. The request says nothing about the app or the user, not even the
 * version ([AppHttp] leaves the headers out).
 *
 * A food call never waits for it and never fails because of it, with one exception: while an update is required, the
 * call that is due for a check waits for the answer, because that answer may end the block.
 *
 * @param scope where the check runs: it must outlive the call it goes along with (a newer search cancels the old one)
 */
class AppStatusCheck(
    private val http: AppHttp,
    private val store: AppStatusStore,
    private val log: RequestLog?,
    private val clock: Clock,
    private val offlineOnly: () -> Boolean,
    private val scope: CoroutineScope,
) {
    private val json = Json { ignoreUnknownKeys = true }
    private val mutex = Mutex()
    private var attemptedAt: Instant? = null
    private var running: Job? = null

    /** To call before every food request. */
    suspend fun beforeCall() {
        if (http.config.appVersionCode == null || offlineOnly()) return
        val check = mutex.withLock {
            running?.takeIf { it.isActive } ?: if (due()) start() else null
        }
        if (check != null && store.updateRequired()) check.join()
    }

    private fun due(): Boolean {
        val last = attemptedAt ?: return true
        // A clock that was set back must not stop the checks.
        return clock.now() !in last..<last + INTERVAL
    }

    private fun start(): Job {
        attemptedAt = clock.now()
        return scope.launch { ask() }.also { running = it }
    }

    private suspend fun ask() {
        val outcome = try {
            val response = http.client.get(http.url(AppHttp.STATUS_PATH)) { timeout { requestTimeoutMillis = TIMEOUT_MS } }
            val answer = if (response.status == HttpStatusCode.OK) {
                json.decodeFromString(ApiStatus.serializer(), response.bodyAsText()).takeIf { it.valid }
            } else {
                null
            }
            if (answer != null) store.save(answer)
            if (answer != null) RequestLog.Outcome.ANSWERED else RequestLog.Outcome.FAILED
        } catch (e: OfflineOnlyException) {
            return // the mode changed in between: nothing was sent
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            RequestLog.Outcome.FAILED // the last answer stays
        }
        log?.record(RequestLog.Kind.STATUS, "", outcome)
    }

    companion object {
        val INTERVAL = 6.hours

        /** Short: while an update is required, the search on the screen waits for this. */
        const val TIMEOUT_MS = 5_000L
    }
}
