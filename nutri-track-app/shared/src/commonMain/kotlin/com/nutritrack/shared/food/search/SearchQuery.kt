package com.nutritrack.shared.food.search

import com.nutritrack.shared.food.model.PrepState

/**
 * A parsed search query. State words ("raw", "cooked", "boiled", "сырая", "варёная") are taken out of the text
 * and become a ranking preference, so "rice cooked" finds every rice and ranks cooked rice first, and
 * "гречка варёная" matches the alias "гречка".
 *
 * @param text         normalized text used for matching (lower case, ё → е, state/packaged words removed)
 * @param tokens       words of [text]
 * @param head         first word of [text]
 * @param desiredState requested state or null
 * @param nameHint     word an FDC name of the requested state/method contains ("cooked", "boiled", "raw") or null
 * @param packaged     the user asked for packaged (branded) products
 */
data class SearchQuery(
    val text: String,
    val tokens: List<String>,
    val head: String,
    val desiredState: PrepState?,
    val nameHint: String?,
    val packaged: Boolean,
) {
    val isEmpty: Boolean get() = text.isBlank()

    private data class StateWord(val state: PrepState, val nameHint: String)

    companion object {
        private val NON_WORD = Regex("[^\\p{L}\\p{N}]+")
        private val SPACES = Regex("\\s+")
        private val STATE_WORDS: Map<String, StateWord> = stateWords()
        private val PACKAGED_WORDS = setOf(
            "packaged", "branded", "упаковка", "упаковке", "упакованный", "упакованная", "магазинный", "магазинная",
        )

        fun parse(raw: String?): SearchQuery {
            val normalized = normalize(raw)
            var tokens = mutableListOf<String>()
            var state: PrepState? = null
            var method: String? = null
            var packaged = false
            for (word in normalized.split(" ")) {
                if (word.isEmpty()) continue
                val stateWord = STATE_WORDS[word]
                when {
                    stateWord != null -> {
                        state = state ?: stateWord.state
                        method = method ?: stateWord.nameHint
                    }
                    word in PACKAGED_WORDS -> packaged = true
                    else -> tokens.add(word)
                }
            }
            if (tokens.isEmpty() && normalized.isNotEmpty() && !packaged) {
                // The query is only a state word ("raw"): search for it literally.
                tokens = normalized.split(" ").toMutableList()
                state = null
                method = null
            }
            val text = tokens.joinToString(" ")
            return SearchQuery(text, tokens.toList(), tokens.firstOrNull() ?: "", state, method, packaged)
        }

        /** Lower case, ё → е, punctuation → spaces, single spaces. Also used for aliases and names. */
        fun normalize(raw: String?): String {
            if (raw == null) return ""
            val lower = raw.lowercase().replace('ё', 'е')
            return lower.replace(NON_WORD, " ").trim().replace(SPACES, " ")
        }

        private fun stateWords(): Map<String, StateWord> {
            val words = HashMap<String, StateWord>()
            val raw = StateWord(PrepState.RAW, "raw")
            val dry = StateWord(PrepState.DRY, "dry")
            listOf("raw", "uncooked").forEach { words[it] = raw }
            words["dry"] = dry
            words["cooked"] = StateWord(PrepState.COOKED, "cooked")
            listOf(
                "boiled", "roasted", "baked", "fried", "grilled", "steamed", "stewed", "braised",
                "broiled", "poached", "microwaved", "sauteed",
            ).forEach { words[it] = StateWord(PrepState.COOKED, it) }
            addRussian(words, raw, "сыр", "ой", "ая", "ое", "ые", "ую", "ого", "ом")
            addRussian(words, dry, "сух", "ой", "ая", "ое", "ие", "ую")
            val boiled = StateWord(PrepState.COOKED, "boiled")
            addRussian(words, boiled, "варен", "ый", "ая", "ое", "ые", "ую", "ого")
            addRussian(words, boiled, "отварн", "ой", "ая", "ое", "ые", "ую", "ого")
            addRussian(words, StateWord(PrepState.COOKED, "cooked"), "приготовленн", "ый", "ая", "ое", "ые", "ую")
            addRussian(words, StateWord(PrepState.COOKED, "fried"), "жарен", "ый", "ая", "ое", "ые", "ую", "ого")
            addRussian(words, StateWord(PrepState.COOKED, "baked"), "запеченн", "ый", "ая", "ое", "ые", "ую")
            addRussian(words, StateWord(PrepState.COOKED, "stewed"), "тушен", "ый", "ая", "ое", "ые", "ую")
            words["гриль"] = StateWord(PrepState.COOKED, "grilled")
            return words.toMap()
        }

        private fun addRussian(words: MutableMap<String, StateWord>, value: StateWord, stem: String, vararg endings: String) {
            for (ending in endings) words[stem + ending] = value
        }
    }
}
