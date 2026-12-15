package com.nutritrack.shared.net

import com.nutritrack.shared.net.RequestLog.Kind
import com.nutritrack.shared.net.RequestLog.Outcome
import com.nutritrack.shared.support.ApiExamples
import com.nutritrack.shared.support.FakeServer
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/** Privacy's activity log (UX foundation 3.12): what each request to our server carried, in memory only. */
class RequestLogTest {
    private val server = FakeServer()
    private var offlineOnly = false
    private val log = RequestLog()
    private val api = FoodApi(AppHttp(ServerConfig(FakeServer.BASE_URL, "0.1-test"), server.engine) { offlineOnly }, log)

    @Test
    fun everyRequestIsListedNewestFirstWithWhatItCarried() = runTest {
        server.search["гречка"] = ApiExamples.SEARCH
        server.barcodes["041143051603"] = ApiExamples.BARCODE_FDC
        api.search("гречка", "ru", 20)
        api.barcode("041143051603")
        api.food(999_999)
        assertEquals(
            listOf(
                Triple(Kind.FOOD, "999999", Outcome.NOT_FOUND),
                Triple(Kind.BARCODE, "041143051603", Outcome.ANSWERED),
                Triple(Kind.SEARCH, "гречка", Outcome.ANSWERED),
            ),
            log.requests.value.map { Triple(it.kind, it.detail, it.outcome) },
        )
    }

    @Test
    fun aFailedRequestIsListedButOneRefusedOfflineIsNot() = runTest {
        server.down = true
        assertFailsWith<RemoteException> { api.search("oats", "en", 20) }
        assertEquals(Outcome.FAILED, log.requests.value.single().outcome)
        offlineOnly = true
        assertFailsWith<RemoteException> { api.search("rice", "en", 20) }
        assertEquals(1, log.requests.value.size) // nothing left the phone
    }

    @Test
    fun theLogKeepsTheLatestRequestsAndCanBeCleared() {
        repeat(RequestLog.CAPACITY + 5) { log.record(Kind.SEARCH, "q$it", Outcome.ANSWERED) }
        assertEquals(RequestLog.CAPACITY, log.requests.value.size)
        assertEquals("q${RequestLog.CAPACITY + 4}", log.requests.value.first().detail)
        log.clear()
        assertTrue(log.requests.value.isEmpty())
    }
}
