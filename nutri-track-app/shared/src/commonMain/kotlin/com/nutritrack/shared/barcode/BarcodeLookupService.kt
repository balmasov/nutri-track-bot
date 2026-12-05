package com.nutritrack.shared.barcode

import com.nutritrack.shared.data.FoodRepository
import com.nutritrack.shared.data.OffProductRepository
import com.nutritrack.shared.food.model.FoodItem
import com.nutritrack.shared.food.model.Gtin
import com.nutritrack.shared.food.model.OffProduct
import com.nutritrack.shared.food.off.OffApiClient
import com.nutritrack.shared.food.off.OffApiException
import kotlin.time.Clock

/**
 * Barcode lookup: `food_barcode` (FDC Branded) → the user's own products added from the label → `off_product`
 * (OFF products cached on the device) → live OFF API call (last resort, rate limited, answer cached) → not found.
 * A typed 8-digit code is tried as EAN-8 and then as UPC-E expanded to UPC-A.
 */
class BarcodeLookupService(
    private val foods: FoodRepository,
    private val offProducts: OffProductRepository,
    private val offApi: OffApiClient?,
    private val clock: Clock,
) {
    sealed interface Result {
        val gtin: String
    }

    data class FoundFood(override val gtin: String, val food: FoodItem) : Result
    data class FoundOff(override val gtin: String, val product: OffProduct) : Result

    /** A product the user added from its label (food.source = user). */
    data class FoundUserProduct(override val gtin: String, val food: FoodItem) : Result
    data class NotFound(override val gtin: String) : Result

    /** @param barcode digits as typed; leading zeros do not matter */
    suspend fun lookup(barcode: String): Result {
        val candidates = Gtin.candidates(barcode)
        require(candidates.isNotEmpty()) { "Not a barcode: $barcode" }
        return lookupCandidates(candidates)
    }

    /** A decoded symbol, already normalized (UPC-E expanded): exactly this GTIN. */
    suspend fun lookupGtin(normalizedGtin: String): Result = lookupCandidates(listOf(normalizedGtin))

    private suspend fun lookupCandidates(candidates: List<String>): Result {
        for (gtin in candidates) {
            val local = local(gtin)
            if (local != null) {
                offProducts.recordRequest(gtin)
                return local
            }
        }
        val gtin = candidates[0]
        val lastLiveCheck = offProducts.recordRequest(gtin)
        val live = liveLookup(gtin, lastLiveCheck)
        return if (live != null) FoundOff(gtin, live) else NotFound(gtin)
    }

    private fun local(gtin: String): Result? {
        foods.findByBarcode(gtin)?.let { return FoundFood(gtin, it) }
        foods.findUserProduct(gtin)?.let { return FoundUserProduct(gtin, it) }
        return offProducts.find(gtin)?.let { FoundOff(gtin, it) }
    }

    private suspend fun liveLookup(gtin: String, lastCheck: kotlin.time.Instant?): OffProduct? {
        val api = offApi ?: return null
        if (!api.enabled) return null
        if (lastCheck != null && lastCheck + api.settings.recheckAfter > clock.now()) return null // asked recently, unknown
        if (!api.tryAcquire()) return null
        offProducts.markLiveChecked(gtin)
        return try {
            val product = api.fetch(Gtin.toEan13(gtin)) ?: return null
            offProducts.upsert(listOf(product))
            offProducts.find(product.code)
        } catch (e: OffApiException) {
            null // offline or OFF down: the user can add the product from its label
        }
    }
}
