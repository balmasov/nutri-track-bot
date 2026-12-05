package com.nutritrack.shared.food.search

import com.nutritrack.shared.food.model.FoodItem

/**
 * Match buckets and ranking of reference foods, as the bot's SQL did it. Ranking: match bucket (alias exact,
 * alias, name "headed" by the query, name), requested state, the state/method word in the name, no processing
 * qualifier the query did not ask for ("dried", "canned", "chips"...), confidence tier, then the simpler name
 * (fewer comma-separated qualifiers, shorter).
 */
object FoodRanker {
    /**
     * FDC names often start with a category ("Fish, salmon, ..."); then the second segment is the food's head.
     * Plain words, not nutrition data.
     */
    val CATEGORY_PREFIXES = listOf(
        "fish", "crustaceans", "mollusks", "nuts", "seeds", "spices", "beverages", "cereals", "candies", "snacks",
        "soup", "game meat", "cheese", "alcoholic beverage", "cereals ready-to-eat",
    )

    /** Qualifiers that make a food a less likely match unless the query names them. */
    val QUALIFIERS = listOf(
        "dried", "dehydrated", "powder", "powdered", "frozen", "canned", "juice", "nectar", "flour", "babyfood", "baby",
        "toddler", "infant", "puffed", "imitation", "mix", "substitute", "dessert", "pudding", "chips", "sauce", "soup",
        "salad", "sandwich", "split", "pickled", "smoked", "syrup", "candied", "fried", "breaded", "batter", "dip",
        "spread", "bar", "drink", "beverage", "stuffed", "casserole", "pie", "cake", "restaurant", "fast foods", "with",
    )

    /** Name bucket of a generic food: [FoodHit.NAME_HEAD], [FoodHit.NAME] or null when not every word matches. */
    fun nameMatch(query: SearchQuery, name: String): Int? {
        val q = TextMatch.lexemes(query.text)
        if (!TextMatch.matchesAll(q, name)) return null
        val segments = name.split(',')
        val first = TextMatch.lexemes(segments[0])
        val headed = (first.isNotEmpty() && q.containsAll(first)) ||
            (segments[0].trim().lowercase() in CATEGORY_PREFIXES && segments.size > 1 &&
                TextMatch.lexemes(segments[1]).let { it.isNotEmpty() && q.containsAll(it) })
        return if (headed) FoodHit.NAME_HEAD else FoodHit.NAME
    }

    /** Alias bucket: [FoodHit.ALIAS_EXACT] for the alias itself, [FoodHit.ALIAS] when every word matches. */
    fun aliasMatch(query: SearchQuery, alias: String): Int? = when {
        alias == query.text -> FoodHit.ALIAS_EXACT
        TextMatch.matchesAll(TextMatch.lexemes(query.text), alias) -> FoodHit.ALIAS
        else -> null
    }

    /** The qualifiers the query does not mention, as one word-boundary regex; null when it mentions them all. */
    fun qualifierRegex(query: SearchQuery): Regex? {
        val words = QUALIFIERS.filter { q -> query.tokens.none { t -> t.startsWith(q) || (t.length >= 3 && q.startsWith(t)) } }
        return if (words.isEmpty()) null else Regex("\\b(" + words.joinToString("|") + ")\\b", RegexOption.IGNORE_CASE)
    }

    fun comparator(query: SearchQuery): Comparator<FoodHit> {
        val qualifiers = qualifierRegex(query)
        val hint = query.nameHint?.let { Regex("\\b" + Regex.escape(it) + "\\b", RegexOption.IGNORE_CASE) }
        val desired = query.desiredState
        return compareByDescending<FoodHit> { it.match }
            .thenByDescending { desired != null && it.food.state == desired }
            .thenByDescending { hint != null && hint.containsMatchIn(it.food.name) }
            .thenBy { qualifiers != null && qualifiers.containsMatchIn(it.food.name) }
            .thenByDescending { it.food.confidence }
            .thenBy { food -> food.food.name.count { it == ',' } }
            .thenBy { it.food.name.length }
            .thenBy { it.food.id }
    }

    fun rank(query: SearchQuery, hits: Collection<FoodHit>): List<FoodHit> = hits.sortedWith(comparator(query))

    /** Branded ranking: query word occurrences (`ts_rank`), then the shorter name. */
    fun rankBranded(query: SearchQuery, foods: Collection<FoodItem>): List<FoodItem> {
        val q = TextMatch.lexemes(query.text)
        return foods.sortedWith(
            compareByDescending<FoodItem> { f -> TextMatch.lexemeList(listOfNotNull(f.brand, f.name).joinToString(" ")).count { it in q } }
                .thenBy { it.name.length }
                .thenBy { it.id },
        )
    }
}
