package com.nutritrack.shared.food.search

import com.nutritrack.shared.data.FoodRepository
import com.nutritrack.shared.food.model.FoodItem

/**
 * Text search over reference foods on the device: candidates come from a `LIKE` lookup of the longest query word
 * (names and aliases), then [FoodRanker] decides the match bucket and the order; misspellings fall back to
 * trigram similarity.
 */
class FoodSearchRepository(private val foods: FoodRepository) {

    fun searchGeneric(query: SearchQuery, limit: Int): List<FoodHit> {
        val key = longestToken(query) ?: return emptyList()
        val pattern = TextMatch.likePattern(key)
        val best = LinkedHashMap<Long, Int>()
        val byId = HashMap<Long, FoodItem>()
        for (food in foods.genericCandidates(pattern)) {
            val m = FoodRanker.nameMatch(query, food.name) ?: continue
            byId[food.id] = food
            best[food.id] = maxOf(best[food.id] ?: 0, m)
        }
        for ((foodId, alias) in foods.aliasCandidates(pattern)) {
            val m = FoodRanker.aliasMatch(query, alias) ?: continue
            best[foodId] = maxOf(best[foodId] ?: 0, m)
        }
        val missing = best.keys.filter { it !in byId }
        foods.findByIds(missing).forEach { byId[it.id] = it }
        val hits = best.mapNotNull { (id, m) -> byId[id]?.let { FoodHit(it, m) } }
        return FoodRanker.rank(query, hits).take(limit)
    }

    /** Trigram similarity on aliases and names, for misspellings. Slower; use when the main search finds little. */
    fun searchFuzzy(query: SearchQuery, limit: Int): List<FoodHit> {
        if (query.isEmpty) return emptyList()
        val ids = LinkedHashSet<Long>()
        for ((foodId, alias) in foods.fuzzyAliases()) {
            if (TextMatch.similarity(alias, query.text) >= TextMatch.SIMILARITY_THRESHOLD) ids.add(foodId)
        }
        for ((foodId, name) in foods.fuzzyNames()) {
            if (TextMatch.wordSimilarity(query.text, name) >= TextMatch.WORD_SIMILARITY_THRESHOLD) ids.add(foodId)
        }
        val hits = foods.findByIds(ids).map { FoodHit(it, FoodHit.FUZZY) }
        return FoodRanker.rank(query, hits).take(limit)
    }

    fun searchBranded(query: SearchQuery, limit: Int): List<FoodHit> {
        val key = longestToken(query) ?: return emptyList()
        val q = TextMatch.lexemes(query.text)
        val matching = foods.brandedCandidates(TextMatch.likePattern(key), BRANDED_CANDIDATES)
            .filter { TextMatch.matchesAll(q, listOfNotNull(it.brand, it.name).joinToString(" ")) }
        return FoodRanker.rankBranded(query, matching).take(limit).map { FoodHit(it, FoodHit.NAME) }
    }

    /** True if a word or a run of up to 4 words of the query is a brand (`brand_word`). */
    fun containsBrandWord(tokens: List<String>): Boolean {
        val phrases = ArrayList<String>()
        for (start in tokens.indices) {
            for (end in start + 1..minOf(tokens.size, start + 4)) {
                phrases.add(tokens.subList(start, end).joinToString(" "))
            }
        }
        return foods.containsAnyBrandWord(phrases)
    }

    private fun longestToken(query: SearchQuery): String? =
        query.tokens.filter { TextMatch.lexemes(it).isNotEmpty() }.maxByOrNull { it.length }

    private companion object {
        const val BRANDED_CANDIDATES = 500
    }
}
