package com.nutritrack.shared.food.search

import com.nutritrack.shared.support.assertClose
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class TextMatchTest {
    @Test
    fun stemsMakePluralsAndCasesEqual() {
        assertEquals(TextMatch.stem("banana"), TextMatch.stem("bananas"))
        assertEquals(TextMatch.stem("cherry"), TextMatch.stem("cherries"))
        assertEquals(TextMatch.stem("tomato"), TextMatch.stem("tomatoes"))
        assertEquals("glass", TextMatch.stem("glass"))
        assertEquals("hummus", TextMatch.stem("hummus"))
        assertEquals(TextMatch.stem("гречка"), TextMatch.stem("гречки"))
        assertEquals(TextMatch.stem("гречка"), TextMatch.stem("гречкой"))
        assertEquals(TextMatch.stem("куриная"), TextMatch.stem("куриной"))
        assertEquals("рис", TextMatch.stem("рис"))
    }

    @Test
    fun stopWordsAndPunctuationDoNotCount() {
        assertEquals(setOf("chicken", "rice"), TextMatch.lexemes("Chicken with rice"))
        assertEquals(setOf("гречк", "молок"), TextMatch.lexemes("гречка с молоком"))
        assertTrue(TextMatch.matchesAll(TextMatch.lexemes("rice white"), "Rice, white, long-grain, regular, raw"))
        assertFalse(TextMatch.matchesAll(TextMatch.lexemes("rice brown"), "Rice, white, long-grain, regular, raw"))
        assertFalse(TextMatch.matchesAll(emptySet(), "Rice"))
    }

    @Test
    fun likePatternsFindEveryForm() {
        assertEquals("%berr%", TextMatch.likePattern("berries"))
        assertEquals("%греч%", TextMatch.likePattern("гречки"))
        assertEquals("%egg%", TextMatch.likePattern("egg"))
        assertEquals("%50\\%%", TextMatch.likePattern("50%"))
    }

    @Test
    fun trigramSimilarityLikePgTrgm() {
        // pg_trgm: similarity('word', 'two words') = 0.36363637, word_similarity('word', 'two words') ~ 0.8
        assertClose(4.0 / 11, TextMatch.similarity("word", "two words"), 1e-6)
        assertClose(0.8, TextMatch.wordSimilarity("word", "two words"), 1e-6)
        assertTrue(TextMatch.wordSimilarity("buckwheet", "Buckwheat groats, roasted, dry") >= TextMatch.WORD_SIMILARITY_THRESHOLD)
        // like pg_trgm, a missing letter in the middle is below the 0.6 threshold (7 of 12 trigrams)
        assertClose(7.0 / 12, TextMatch.wordSimilarity("buckweat", "Buckwheat groats, roasted, dry"), 1e-6)
        assertTrue(TextMatch.wordSimilarity("salmon", "Bananas, raw") < TextMatch.WORD_SIMILARITY_THRESHOLD)
        assertEquals(1.0, TextMatch.similarity("гречка", "Гречка"))
    }
}
