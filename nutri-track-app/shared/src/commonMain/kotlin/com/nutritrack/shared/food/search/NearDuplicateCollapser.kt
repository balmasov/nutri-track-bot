package com.nutritrack.shared.food.search

import kotlin.math.abs
import kotlin.math.max

/**
 * Collapses near-duplicates (typically the same food in SR Legacy and FNDDS): same normalized name and energy
 * within 3%. The higher-confidence food stays, at the position of the better-ranked one.
 */
object NearDuplicateCollapser {
    const val KCAL_TOLERANCE = 0.03
    private val WORD_SPLIT = Regex("[^\\p{L}\\p{N}]+")

    fun collapse(hits: List<FoodHit>): List<FoodHit> {
        val kept = mutableListOf<FoodHit>()
        val keys = mutableListOf<String>()
        outer@ for (hit in hits) {
            val key = normalizedName(hit.food.name)
            for (i in kept.indices) {
                val existing = kept[i]
                if (keys[i] == key && kcalClose(existing.food.per100.kcal, hit.food.per100.kcal)) {
                    if (hit.food.confidence > existing.food.confidence) kept[i] = hit
                    continue@outer
                }
            }
            kept.add(hit)
            keys.add(key)
        }
        return kept
    }

    /** Lower-case words, singularized, sorted and de-duplicated: "Bananas, raw" = "Banana, raw". */
    fun normalizedName(name: String): String =
        name.lowercase().split(WORD_SPLIT).filter { it.isNotEmpty() }.map(::singular).toSet().sorted().joinToString(" ")

    fun kcalClose(a: Double?, b: Double?): Boolean {
        if (a == null || b == null) return a == null && b == null
        val m = max(abs(a), abs(b))
        return m == 0.0 || abs(a - b) <= KCAL_TOLERANCE * m
    }

    internal fun singular(word: String): String = when {
        word.length > 4 && word.endsWith("ies") -> word.dropLast(3) + "y"
        word.length > 4 && word.endsWith("oes") -> word.dropLast(2)
        word.length > 3 && word.endsWith("s") && !word.endsWith("ss") -> word.dropLast(1)
        else -> word
    }
}
