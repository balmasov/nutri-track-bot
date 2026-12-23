package com.nutritrack.shared.direct

import com.nutritrack.shared.app.AppStateRepository
import com.nutritrack.shared.data.OffProductRepository
import com.nutritrack.shared.food.model.OffProduct
import com.nutritrack.shared.net.OpenFoodFactsApi
import com.nutritrack.shared.net.RemoteException
import com.nutritrack.shared.packs.PackOfferEnd
import com.nutritrack.shared.packs.PackOfferFor
import com.nutritrack.shared.packs.PackOfferKind
import com.nutritrack.shared.packs.PackOffers

/**
 * The last step of a lookup (S5-02): Open Food Facts asked by the phone itself. It is taken only when our server is
 * not there and the databases were not downloaded instead ([LookupFallback] decides that), and never
 * - in offline-only mode,
 * - with the Privacy switch "Look up Open Food Facts directly when our server is down" off,
 * - in a build without the address.
 *
 * A product found by its barcode is stored on the phone at once, like an answer of our server, so the next scan
 * finds it there; a product of a search is stored when the user opens it ([keep]). Such a product is marked
 * ([OffProduct.direct]) and shows "Open Food Facts (direct)" as its source until our server or a database replaces it.
 *
 * @param api null: this build has no server, and so nothing that could be down
 */
class DirectLookup(
    private val api: OpenFoodFactsApi?,
    private val appState: AppStateRepository,
    private val products: OffProductRepository,
    private val offlineOnly: () -> Boolean,
) {
    /** The build can ask Open Food Facts: the Privacy switch exists. */
    val available: Boolean get() = api?.available == true

    /** Right now a direct lookup may be made. */
    fun allowed(): Boolean = available && !offlineOnly() && appState.get().directLookup

    /** The answer for a barcode. */
    sealed interface Barcode {
        /** [gtin] is the candidate that matched; the product is on the phone now. */
        data class Found(val gtin: String, val product: OffProduct) : Barcode

        /** Open Food Facts knows no product for it, or none with usable values. */
        data object NotFound : Barcode

        /** No answer. [tooOften]: nothing was asked, the lookups of the last minute used up what the app allows itself. */
        data class Failed(val tooOften: Boolean) : Barcode

        /** Not asked: see [allowed]. */
        data object NotAllowed : Barcode
    }

    /** The answer for a search by name. */
    sealed interface Search {
        /** Not on the phone yet: [keep] the one the user opens. */
        data class Results(val products: List<OffProduct>) : Search
        data class Failed(val tooOften: Boolean) : Search
        data object NotAllowed : Search
    }

    /**
     * @param candidates the normalized GTINs the code may stand for, most likely first (`Gtin.candidates`)
     * @param onAsk      told right before the first request; `firstTime` once ever, for the notice (it is
     *                   remembered in `app_state`)
     */
    suspend fun barcode(candidates: List<String>, onAsk: (firstTime: Boolean) -> Unit = {}): Barcode {
        val api = api?.takeIf { allowed() } ?: return Barcode.NotAllowed
        if (candidates.isEmpty()) return Barcode.NotFound
        notice(onAsk)
        return try {
            for (gtin in candidates) {
                val product = api.product(gtin) ?: continue
                return Barcode.Found(gtin, products.storeDirect(product))
            }
            Barcode.NotFound
        } catch (e: OpenFoodFactsApi.TooOften) {
            Barcode.Failed(tooOften = true)
        } catch (e: RemoteException) {
            if (e.sent) Barcode.Failed(tooOften = false) else Barcode.NotAllowed // the mode changed meanwhile
        }
    }

    /** @param text what the user typed; shorter than [MIN_QUERY_LENGTH] is not asked */
    suspend fun search(text: String, limit: Int = SEARCH_LIMIT, onAsk: (firstTime: Boolean) -> Unit = {}): Search {
        val api = api?.takeIf { allowed() } ?: return Search.NotAllowed
        val query = text.trim().take(MAX_QUERY_LENGTH)
        if (query.length < MIN_QUERY_LENGTH) return Search.Results(emptyList())
        notice(onAsk)
        return try {
            Search.Results(api.search(query, limit))
        } catch (e: OpenFoodFactsApi.TooOften) {
            Search.Failed(tooOften = true)
        } catch (e: RemoteException) {
            if (e.sent) Search.Failed(tooOften = false) else Search.NotAllowed
        }
    }

    /**
     * A product of [search] that the user opens: stored on the phone, so the amount sheet, the diary and the next
     * lookup have it. A product that is on the phone already (from a database or our server) stays as it is.
     */
    fun keep(product: OffProduct): OffProduct = products.find(product.code) ?: products.storeDirect(product)

    private fun notice(onAsk: (Boolean) -> Unit) {
        val firstTime = appState.get().directNoticeShownAt == null
        if (firstTime) appState.markDirectNoticeShown()
        onAsk(firstTime)
    }

    companion object {
        /** How long the typing must have rested before a search is sent: Open Food Facts is not a search-as-you-type. */
        const val TYPING_PAUSE_MS = 600L
        const val SEARCH_LIMIT = 20
        const val MIN_QUERY_LENGTH = 2
        const val MAX_QUERY_LENGTH = 100
    }
}

/**
 * What follows a lookup that our server did not answer because it is not there (S5-02, steps 3 and 4 of the order:
 * the phone → our server → the offer to download the databases → Open Food Facts directly):
 * - the sheet that offers the databases, when it is due ([PackOffers]);
 * - else, and after "Not now" in that sheet or a download that cannot start, the direct lookup, when it is allowed
 *   ([DirectLookup.allowed]);
 * - else nothing: the lookup ends as "couldn't reach the server".
 *
 * "Not found" from our server never gets here: it is an answer.
 */
class LookupFallback(private val offers: PackOffers, private val direct: DirectLookup) {
    enum class Step {
        /** Show the sheet that offers the databases. */
        OFFER,

        /** Ask Open Food Facts. */
        DIRECT,

        /** Look the same thing up again: the databases are on the phone now. */
        AGAIN,

        /** Nothing more: the lookup stays as it ended. */
        STOP,
    }

    /**
     * After a barcode lookup.
     *
     * @param offer  how the databases are offered ([PackOffers.afterScan]; the first-scan offer included)
     * @param direct ask Open Food Facts now: the server is down and no sheet comes up first
     */
    data class AfterScan(val offer: PackOfferKind, val direct: Boolean)

    /** @param serverDown the lookup ended because our server is not there */
    fun afterScan(serverDown: Boolean): AfterScan {
        val offer = offers.afterScan(serverDown)
        return AfterScan(offer, direct = serverDown && offer != PackOfferKind.SHEET && direct.allowed())
    }

    /**
     * After a search by name that our server did not answer.
     *
     * @param deadEnd the phone found nothing for the text: only then does the sheet come up by itself
     */
    fun afterSearch(deadEnd: Boolean): Step = when {
        offers.whenServerDown(PackOfferFor.SEARCH, deadEnd) == PackOfferKind.SHEET -> Step.OFFER
        direct.allowed() -> Step.DIRECT
        else -> Step.STOP
    }

    /**
     * After the sheet, for the lookup it came up for.
     *
     * @param serverDown that lookup ended because our server is not there (the first-scan offer also comes up after a
     *                   lookup the server answered)
     */
    fun afterOffer(end: PackOfferEnd, serverDown: Boolean): Step = when (end) {
        PackOfferEnd.DOWNLOADED -> Step.AGAIN
        PackOfferEnd.NOT_NOW, PackOfferEnd.CANNOT_START -> if (serverDown && direct.allowed()) Step.DIRECT else Step.STOP
        PackOfferEnd.HIDDEN -> Step.STOP
    }
}
