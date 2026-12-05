package com.nutritrack.shared.food.search

/**
 * Word matching that stands in for PostgreSQL full text search (`english`/`russian` configurations) and pg_trgm,
 * which the bot used and SQLite on a phone does not have. Words are normalized ([SearchQuery.normalize]),
 * stop words dropped and endings stripped, so "bananas" matches "Banana, raw" and "гречки" the alias "гречка".
 */
object TextMatch {
    private val EN_STOP = setOf(
        "a", "an", "and", "the", "of", "with", "in", "on", "for", "or", "to", "at", "by", "from", "as", "is",
    )
    private val RU_STOP = setOf("и", "в", "во", "с", "со", "на", "из", "по", "для", "или", "а", "к", "у", "от", "до")

    /** Russian noun/adjective endings, longest first; one is stripped when at least 3 letters remain. */
    private val RU_ENDINGS = listOf(
        "иями", "ями", "ами", "иях", "ией", "ием", "ого", "его", "ому", "ему", "ыми", "ими", "ая", "яя", "ое", "ее",
        "ые", "ие", "ый", "ий", "ой", "ей", "ую", "юю", "ом", "ем", "ам", "ям", "ах", "ях", "ов", "ев", "ы", "и",
        "а", "я", "у", "ю", "е", "о", "ь",
    )

    /** Stemmed words of [text] without stop words. */
    fun lexemes(text: String): Set<String> =
        SearchQuery.normalize(text).split(' ').filter { it.isNotEmpty() && it !in EN_STOP && it !in RU_STOP }
            .map(::stem).toSet()

    /** Lexemes in order with duplicates (for ranking by occurrences). */
    fun lexemeList(text: String): List<String> =
        SearchQuery.normalize(text).split(' ').filter { it.isNotEmpty() && it !in EN_STOP && it !in RU_STOP }.map(::stem)

    /** Every lexeme of [query] is in [text] (`to_tsvector(text) @@ plainto_tsquery(query)`). */
    fun matchesAll(query: Set<String>, text: String): Boolean = query.isNotEmpty() && lexemes(text).containsAll(query)

    fun stem(word: String): String = if (word.any { it in 'а'..'я' }) stemRussian(word) else stemEnglish(word)

    private fun stemEnglish(word: String): String = when {
        word.length > 4 && word.endsWith("ies") -> word.dropLast(3) + "y"
        word.length > 4 && (word.endsWith("oes") || word.endsWith("ches") || word.endsWith("shes") ||
            word.endsWith("xes") || word.endsWith("sses")) -> word.dropLast(2)
        word.length > 3 && word.endsWith("s") && !word.endsWith("ss") && !word.endsWith("us") -> word.dropLast(1)
        else -> word
    }

    private fun stemRussian(word: String): String {
        for (ending in RU_ENDINGS) {
            if (word.endsWith(ending) && word.length - ending.length >= 3) return word.dropLast(ending.length)
        }
        return word
    }

    /**
     * A `LIKE` pattern that finds every text whose lexemes may include the stem of [word]: the stem without its
     * last letter when it is longer than 3 letters ("berry" → "%berr%" also finds "berries").
     */
    fun likePattern(word: String): String {
        val stem = stem(word)
        val key = if (stem.length > 3) stem.dropLast(1) else stem
        return "%" + key.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%"
    }

    // --- trigrams (pg_trgm) -------------------------------------------------------------------------------

    /** Trigrams of each word padded with two spaces in front and one behind, in order, as pg_trgm makes them. */
    fun trigramSequence(text: String): List<String> {
        val result = ArrayList<String>()
        for (word in SearchQuery.normalize(text).split(' ')) {
            if (word.isEmpty()) continue
            val padded = "  $word "
            for (i in 0..padded.length - 3) result.add(padded.substring(i, i + 3))
        }
        return result
    }

    fun trigrams(text: String): Set<String> = trigramSequence(text).toSet()

    /** `similarity(a, b)`: shared trigrams / all trigrams. */
    fun similarity(a: String, b: String): Double {
        val ta = trigrams(a)
        val tb = trigrams(b)
        if (ta.isEmpty() || tb.isEmpty()) return 0.0
        val common = ta.count { it in tb }
        return common.toDouble() / (ta.size + tb.size - common)
    }

    /**
     * `word_similarity(query, text)`: the greatest similarity between the query's trigrams and any continuous
     * extent of the ordered trigrams of [text] (`word_similarity('word', 'two words')` = 0.8).
     */
    fun wordSimilarity(query: String, text: String): Double {
        val tq = trigrams(query)
        if (tq.isEmpty()) return 0.0
        val sequence = trigramSequence(text)
        var best = 0.0
        // The best extent starts and ends with a shared trigram, so only those starts are tried.
        for (start in sequence.indices) {
            if (sequence[start] !in tq) continue
            val extent = HashSet<String>()
            var common = 0
            for (end in start until sequence.size) {
                val t = sequence[end]
                if (extent.add(t) && t in tq) common++
                if (t in tq) {
                    val score = common.toDouble() / (tq.size + extent.size - common)
                    if (score > best) best = score
                }
            }
        }
        return best
    }

    /** pg_trgm's default `%` threshold. */
    const val SIMILARITY_THRESHOLD = 0.3

    /** pg_trgm's default `<%` threshold. */
    const val WORD_SIMILARITY_THRESHOLD = 0.6
}
