package com.nutritrack.shared.food.rawcooked

import com.nutritrack.shared.food.model.Nutrients
import com.nutritrack.shared.food.model.PrepState
import kotlin.time.Instant

/**
 * The factor (cooked weight / raw weight) a conversion uses and where it came from, so the answer can say it
 * ("your buckwheat, measured Nov 12: ×2.7").
 *
 * @param at              latest measurement (measured), when it was set (manual), null (reference)
 * @param measurements    how many measurements the median is of (measured), else 0
 * @param referenceSource `raw_cooked_pair.source` (reference), else null
 */
data class YieldFactor(
    val factor: Double,
    val source: Source,
    val at: Instant?,
    val measurements: Int,
    val referenceSource: String?,
) {
    init {
        require(factor > 0) { "Yield factor must be positive: $factor" }
    }

    /** In priority order. */
    enum class Source {
        /** The user's own measured yield of a single-ingredient recipe. */
        MEASURED,

        /** A factor the user typed ("my rice ×2.8"). */
        MANUAL,

        /** Reference yield of `raw_cooked_pair` (USDA data). */
        REFERENCE,
    }
}

/**
 * Factor priority of raw ↔ cooked conversions (pure): (1) the user's measured yields of the food, the median of
 * the last [MEASURED_COUNT]; (2) the user's latest manual factor; (3) the reference yield; otherwise none (the app
 * asks the user to weigh the food once).
 */
object YieldFactors {
    const val MEASURED_COUNT = 3

    /** One stored factor of the user. */
    data class Stored(val factor: Double, val at: Instant)

    /** A reference yield. */
    data class Reference(val factor: Double, val source: String)

    fun choose(measured: List<Stored>?, manual: Stored?, reference: Reference?): YieldFactor? {
        if (!measured.isNullOrEmpty()) {
            val latest = measured.sortedByDescending { it.at }.take(MEASURED_COUNT)
            return YieldFactor(median(latest.map { it.factor }), YieldFactor.Source.MEASURED, latest[0].at, latest.size, null)
        }
        if (manual != null) return YieldFactor(manual.factor, YieldFactor.Source.MANUAL, manual.at, 0, null)
        if (reference != null) return YieldFactor(reference.factor, YieldFactor.Source.REFERENCE, null, 0, reference.source)
        return null
    }

    /** Median; the mean of the middle two for an even count. */
    fun median(values: List<Double>): Double {
        require(values.isNotEmpty()) { "No values" }
        val sorted = values.sorted()
        val n = sorted.size
        return if (n % 2 == 1) sorted[n / 2] else (sorted[n / 2 - 1] + sorted[n / 2]) / 2
    }

    /** A factor a user may type: within the plausible range of a cooking yield. */
    fun plausible(factor: Double): Boolean = factor >= YieldMath.MIN_YIELD && factor <= YieldMath.MAX_YIELD
}

/**
 * Result of a raw ↔ cooked conversion with a reference yield.
 *
 * @param fromGrams    amount given, in [fromState]
 * @param toGrams      equivalent amount in [toState]
 * @param total        energy and macros of that amount (the same food mass in either state)
 * @param toPer100     values per 100 g in [toState]
 * @param yieldFactor  cooked weight / raw weight used
 * @param pairId       the `raw_cooked_pair` the factor came from
 * @param factorSource provenance of the factor, e.g. `fdc_sr_legacy:water_balance`
 */
data class ConversionResult(
    val fromGrams: Double,
    val fromState: PrepState,
    val toGrams: Double,
    val toState: PrepState,
    val total: Nutrients,
    val toPer100: Nutrients,
    val yieldFactor: Double,
    val pairId: Long,
    val factorSource: String,
    val rawFoodId: Long,
    val cookedFoodId: Long,
)

/** A row of `raw_cooked_pair`. */
data class PairRow(
    val id: Long,
    val rawFoodId: Long,
    val cookedFoodId: Long,
    val method: String?,
    val yieldFactor: Double?,
    val source: String,
)
