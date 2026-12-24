package com.nutritrack.shared.net

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlin.time.Clock
import kotlin.time.Instant

/**
 * The activity log of Privacy (UX foundation 3.12, 6): every request the app sent since it was started, to our
 * server or to another host, newest first, with what it carried (the search text, the barcode, a food number, a
 * pack name).
 *
 * **Kept in memory only.** Nothing is written to the database or a file, so a search text lives exactly as long as
 * the log can show it: until the app is closed, or the user clears the log. At most [CAPACITY] requests are kept.
 * A request the app refused itself (offline-only mode, update required) never left the phone and is not listed.
 */
class RequestLog(private val clock: Clock = Clock.System) {
    enum class Kind {
        SEARCH, FOOD, BARCODE, PACK_LIST, PACK_FILE,

        /** The pack list and a pack file from the mirror (GitHub), when our server could not be reached. */
        MIRROR_PACK_LIST, MIRROR_PACK_FILE,

        /**
         * A barcode and a search text sent to Open Food Facts by the phone itself, while our server could not be
         * reached.
         */
        DIRECT_BARCODE, DIRECT_SEARCH,

        /** Which app versions the server supports; it carries nothing. */
        STATUS,
    }

    enum class Outcome { ANSWERED, NOT_FOUND, FAILED }

    /** [detail] is what the request carried: the search text, the barcode, the food number or the pack path. */
    data class Request(val at: Instant, val kind: Kind, val detail: String, val outcome: Outcome)

    private val _requests = MutableStateFlow<List<Request>>(emptyList())

    /** Newest first. */
    val requests: StateFlow<List<Request>> = _requests.asStateFlow()

    fun record(kind: Kind, detail: String, outcome: Outcome) {
        val request = Request(clock.now(), kind, detail, outcome)
        _requests.update { (listOf(request) + it).take(CAPACITY) }
    }

    fun clear() {
        _requests.value = emptyList()
    }

    companion object {
        const val CAPACITY = 100
    }
}
