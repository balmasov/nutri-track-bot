package com.nutritrack.app.ui.settings

import kotlin.test.Test
import kotlin.test.assertEquals

class ZoneSearchTest {
    private val ids = listOf("America/New_York", "Asia/Yekaterinburg", "Europe/Moscow", "Europe/London")

    @Test
    fun anyPartMatchesWithSpacesForUnderscores() {
        assertEquals(listOf("America/New_York"), ZoneSearch.filter(ids, "new york"))
        assertEquals(listOf("America/New_York"), ZoneSearch.filter(ids, "New_Y"))
        assertEquals(listOf("Europe/Moscow"), ZoneSearch.filter(ids, " mosc "))
        assertEquals(listOf("Europe/Moscow", "Europe/London"), ZoneSearch.filter(ids, "europe"))
        assertEquals(ids, ZoneSearch.filter(ids, ""))
        assertEquals(emptyList(), ZoneSearch.filter(ids, "Atlantis"))
    }

    @Test
    fun labelsReadWithSpaces() {
        assertEquals("America/New York", ZoneSearch.label("America/New_York"))
    }
}
