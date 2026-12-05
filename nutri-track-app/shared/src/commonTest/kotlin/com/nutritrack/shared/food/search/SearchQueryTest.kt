package com.nutritrack.shared.food.search

import com.nutritrack.shared.food.model.PrepState
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SearchQueryTest {
    @Test
    fun stateWordsBecomeAPreference() {
        val query = SearchQuery.parse("Rice, cooked")
        assertEquals("rice", query.text)
        assertEquals("rice", query.head)
        assertEquals(PrepState.COOKED, query.desiredState)
        assertEquals("cooked", query.nameHint)
    }

    @Test
    fun russianStateWordsAndYo() {
        val query = SearchQuery.parse("Гречка варёная")
        assertEquals("гречка", query.text)
        assertEquals(PrepState.COOKED, query.desiredState)
        assertEquals("boiled", query.nameHint)
        val raw = SearchQuery.parse("куриная грудка сырая")
        assertEquals("куриная грудка", raw.text)
        assertEquals(listOf("куриная", "грудка"), raw.tokens)
        assertEquals(PrepState.RAW, raw.desiredState)
    }

    @Test
    fun qualifiersTheQueryMentionsAreNotPenalized() {
        val egg = assertNotNull(FoodRanker.qualifierRegex(SearchQuery.parse("egg"))).pattern
        assertTrue(egg.startsWith("\\b(dried|") && egg.contains("|canned|") && egg.endsWith(")\\b"), egg)
        assertFalse(assertNotNull(FoodRanker.qualifierRegex(SearchQuery.parse("dried apricots"))).pattern.contains("dried"))
        assertFalse(assertNotNull(FoodRanker.qualifierRegex(SearchQuery.parse("tomato soup"))).pattern.contains("|soup|"))
    }

    @Test
    fun packagedKeyword() {
        val query = SearchQuery.parse("packaged raisins")
        assertTrue(query.packaged)
        assertEquals("raisins", query.text)
    }

    @Test
    fun aLoneStateWordIsSearchedLiterally() {
        val query = SearchQuery.parse("raw")
        assertEquals("raw", query.text)
        assertNull(query.desiredState)
    }

    @Test
    fun emptyQuery() {
        assertTrue(SearchQuery.parse("  ,. ").isEmpty)
        assertTrue(SearchQuery.parse(null).isEmpty)
    }
}
