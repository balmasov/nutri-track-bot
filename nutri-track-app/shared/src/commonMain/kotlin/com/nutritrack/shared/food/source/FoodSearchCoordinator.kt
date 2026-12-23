package com.nutritrack.shared.food.source

import com.nutritrack.shared.food.search.FoodSearchResult
import com.nutritrack.shared.net.FoodApi
import com.nutritrack.shared.net.RemoteException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.transformLatest
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds

/** What the search screen shows for a query at one moment. */
data class FoodSearchState(
    val query: String,
    val results: List<FoodSearchResult>,
    val server: Server,
    /**
     * With [Server.UNREACHABLE]: our server is not there (no connection to it, a timeout, a 5xx answer), as opposed
     * to a server that answered with a refusal (too many requests, a wrong app key). Only then are the databases
     * offered for download.
     */
    val serverDown: Boolean = false,
) {
    /** What the server contributed to [results]. */
    enum class Server {
        /** The server is not asked: offline-only mode, or the query is too short for it. */
        NOT_ASKED,

        /** [results] are the foods on this phone; the server's are on their way. */
        LOADING,

        /** [results] hold the server's foods too. */
        ANSWERED,

        /** The server gave no answer: [results] are the foods on this phone. */
        UNREACHABLE,

        /** Not asked: the server no longer supports this version of the app. [results] are the foods on this phone. */
        UPDATE_REQUIRED,
    }

    companion object {
        val EMPTY = FoodSearchState("", emptyList(), Server.NOT_ASKED)
    }
}

/**
 * Food search over the phone and our server.
 *
 * - **Online**: the foods on the phone come first, without waiting for the server (the user's recipes and
 *   products, then local foods); the server is asked after [debounce] without a newer query, and its foods are
 *   appended, without those that are already in the list (same food id). When the server gives no answer the list
 *   stays as it is and the state says [FoodSearchState.Server.UNREACHABLE]: a line on the screen, never an error.
 * - **Offline-only**: the phone only. The server source is not called at all.
 *
 * Typing: a query waits [localDebounce] before the phone is searched, and a newer query drops it while it waits
 * (the collection is cancelled). The search of the phone is database work that cannot be stopped once it runs, so
 * without the pause every keystroke would start a search of all installed foods whose result nobody sees.
 *
 * @param remote        null: this build has no server
 * @param offlineOnly   the mode, read for every query
 * @param onDevice      of the given food ids, those that are on the phone and usable (for the "not on this phone" mark)
 * @param debounce      pause in typing before the server is asked, counted from the keystroke
 * @param dispatcher    where the local search (database work) runs
 * @param localDebounce pause in typing before the phone is searched; not longer than [debounce]
 */
class FoodSearchCoordinator(
    private val local: FoodDataSource,
    private val remote: FoodDataSource?,
    private val offlineOnly: () -> Boolean,
    private val onDevice: (Collection<Long>) -> Set<Long> = { emptySet() },
    private val debounce: Duration = DEBOUNCE,
    private val dispatcher: CoroutineDispatcher = Dispatchers.Default,
    private val localDebounce: Duration = LOCAL_DEBOUNCE,
) {
    /**
     * The states of one query: the local results, then (online) the merged ones or the unreachable state.
     * Cancelling the collection cancels the query while it waits and the request to the server.
     */
    fun search(query: String, lang: String, limit: Int): Flow<FoodSearchState> = flow {
        val text = query.trim()
        if (text.isEmpty() || limit <= 0) {
            emit(FoodSearchState.EMPTY)
            return@flow
        }
        val request = FoodQuery(text, limit, lang)
        delay(localDebounce)
        val onPhone = local.search(request)
        val server = remote?.takeIf { !offlineOnly() && text.length >= FoodApi.MIN_QUERY_LENGTH }
        if (server == null) {
            emit(FoodSearchState(text, onPhone, FoodSearchState.Server.NOT_ASKED))
            return@flow
        }
        emit(FoodSearchState(text, onPhone, FoodSearchState.Server.LOADING))
        delay(debounce - localDebounce) // not positive: no wait
        val fromServer = try {
            server.search(request)
        } catch (e: RemoteException) {
            val state = when (e.reason) {
                RemoteException.Reason.OFFLINE_ONLY -> FoodSearchState.Server.NOT_ASKED // the mode changed while the query waited
                RemoteException.Reason.UPDATE_REQUIRED -> FoodSearchState.Server.UPDATE_REQUIRED
                else -> FoodSearchState.Server.UNREACHABLE
            }
            emit(FoodSearchState(text, onPhone, state, serverDown = state == FoodSearchState.Server.UNREACHABLE && e.serverDown))
            return@flow
        }
        emit(FoodSearchState(text, merge(onPhone, fromServer), FoodSearchState.Server.ANSWERED))
    }.flowOn(dispatcher)

    /** The states for a stream of typed queries: a new query drops the previous one, its request included. */
    @OptIn(ExperimentalCoroutinesApi::class)
    fun searchLatest(queries: Flow<String>, lang: String, limit: Int): Flow<FoodSearchState> =
        queries.distinctUntilChanged().transformLatest { emitAll(search(it, lang, limit)) }

    /** Local results as they are, then the server's foods that are not among them, each food id once. */
    private fun merge(onPhone: List<FoodSearchResult>, fromServer: List<FoodSearchResult>): List<FoodSearchResult> {
        val shown = onPhone.filter { it.type != FoodSearchResult.Type.USER_RECIPE }.mapTo(HashSet()) { it.id }
        val added = fromServer.filter { it.type == FoodSearchResult.Type.REFERENCE_FOOD && shown.add(it.id) }
        if (added.isEmpty()) return onPhone
        val here = onDevice(added.map { it.id })
        return onPhone + added.map { if (it.id in here) it.copy(onDevice = true) else it }
    }

    companion object {
        /** Pause in typing before the server is asked. */
        val DEBOUNCE = 250.milliseconds

        /** Pause in typing before the phone is searched (what the Add food screen waited before it had a server). */
        val LOCAL_DEBOUNCE = 200.milliseconds
    }
}
