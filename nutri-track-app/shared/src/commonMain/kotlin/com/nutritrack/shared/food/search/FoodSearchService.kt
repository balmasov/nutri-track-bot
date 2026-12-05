package com.nutritrack.shared.food.search

import com.nutritrack.shared.food.model.FoodItem

/**
 * Food search: (1) the user's own recipes and foods ([UserFoodSearchProvider]), (2) generic FDC foods,
 * near-duplicates collapsed, raw and cooked variants on the first page, (3) branded foods only when the query
 * contains a brand word or asks for packaged products. Works the same for English and Russian queries (Russian
 * matches the reviewed aliases).
 */
class FoodSearchService(
    private val repository: FoodSearchRepository,
    private val userProviders: List<UserFoodSearchProvider> = emptyList(),
) {
    fun search(query: String, limit: Int): List<FoodSearchResult> = search(SearchQuery.parse(query), limit)

    fun search(query: SearchQuery, limit: Int): List<FoodSearchResult> {
        if (query.isEmpty || limit <= 0) return emptyList()
        val results = ArrayList<FoodSearchResult>()
        for (provider in userProviders) results.addAll(provider.search(query, limit))
        val brandFirst = query.packaged || repository.containsBrandWord(query.tokens)
        val branded = if (brandFirst) repository.searchBranded(query, limit) else emptyList()
        for (hit in branded + referenceFoods(query, limit)) results.add(toResult(hit.food))
        return results.take(limit)
    }

    /** Generic reference foods, ranked, collapsed and diversified. */
    fun referenceFoods(query: SearchQuery, limit: Int): List<FoodHit> {
        val candidates = limit * CANDIDATE_FACTOR
        val hits = LinkedHashMap<Long, FoodHit>()
        repository.searchGeneric(query, candidates).forEach { hits.getOrPut(it.food.id) { it } }
        if (hits.isEmpty()) repository.searchFuzzy(query, candidates).forEach { hits.getOrPut(it.food.id) { it } }
        val collapsed = NearDuplicateCollapser.collapse(hits.values.toList())
        return StateDiversifier.diversify(collapsed, limit, query.desiredState).take(limit)
    }

    private companion object {
        /** Candidates fetched per requested result, so collapsing and diversifying have material. */
        const val CANDIDATE_FACTOR = 5

        fun toResult(food: FoodItem) = FoodSearchResult(
            FoodSearchResult.Type.REFERENCE_FOOD, food.id, food.name, food.brand, food.state, food.basisUnit,
            food.source, food.per100,
        )
    }
}
