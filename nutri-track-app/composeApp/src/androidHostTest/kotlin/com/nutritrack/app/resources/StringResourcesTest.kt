package com.nutritrack.app.resources

import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Reads the two strings.xml files as they are in the source tree (the test runs in the module directory). */
class StringResourcesTest {
    private val en = load("values")
    private val ru = load("values-ru")

    @Test
    fun englishAndRussianHaveTheSameKeys() {
        assertEquals(emptySet(), en.strings.keys - ru.strings.keys, "strings missing in values-ru")
        assertEquals(emptySet(), ru.strings.keys - en.strings.keys, "strings missing in values")
        assertEquals(emptySet(), en.plurals.keys - ru.plurals.keys, "plurals missing in values-ru")
        assertEquals(emptySet(), ru.plurals.keys - en.plurals.keys, "plurals missing in values")
    }

    /** A key written twice is not an error for the build: one of the two texts wins and the other screen changes its words. */
    @Test
    fun noKeyIsThereTwice() {
        for (directory in listOf("values", "values-ru")) {
            val root = DocumentBuilderFactory.newInstance().newDocumentBuilder()
                .parse(File("src/commonMain/composeResources/$directory/strings.xml")).documentElement
            val names = (root.children("string") + root.children("plurals")).map { it.getAttribute("name") }
            assertEquals(emptyList(), names.groupingBy { it }.eachCount().filterValues { it > 1 }.keys.toList(), "keys twice in $directory")
        }
    }

    @Test
    fun pluralsHaveEveryCategoryOfTheLanguage() {
        for ((name, items) in en.plurals) assertEquals(setOf("one", "other"), items.keys, "values: $name")
        for ((name, items) in ru.plurals) assertEquals(setOf("one", "few", "many", "other"), items.keys, "values-ru: $name")
    }

    @Test
    fun everyPluralHasAFractionString() {
        for (name in en.plurals.keys) {
            assertTrue("${name}_fraction" in en.strings, "values: ${name}_fraction")
            // Every decimal takes the CLDR category "other", so the two texts are the same.
            assertEquals(ru.plurals.getValue(name)["other"], ru.strings["${name}_fraction"], "values-ru: $name")
        }
    }

    @Test
    fun translationsKeepThePlaceholders() {
        val placeholder = Regex("""%\d+\$[sd]""")
        for ((name, text) in en.strings) {
            assertEquals(
                placeholder.findAll(text).map { it.value }.toSet(),
                placeholder.findAll(ru.strings.getValue(name)).map { it.value }.toSet(),
                "placeholders of $name",
            )
        }
    }

    @Test
    fun aNumberPlaceholderAndItsUnitAreJoinedWithANoBreakSpace() {
        val texts = (en.plurals.values + ru.plurals.values).flatMap { it.values } +
            (en.strings + ru.strings).filterKeys { it.endsWith("_fraction") }.values
        for (text in texts) assertTrue(text.startsWith("%1\$s "), "no-break space after the number in \"$text\"")
    }

    @Test
    fun localeTagSelectsTheFormatConventions() {
        assertEquals("en", en.strings["locale_tag"])
        assertEquals("ru", ru.strings["locale_tag"])
    }

    private class Texts(val strings: Map<String, String>, val plurals: Map<String, Map<String, String>>)

    private fun load(directory: String): Texts {
        val file = File("src/commonMain/composeResources/$directory/strings.xml")
        val root = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file).documentElement
        val strings = root.children("string").associate { it.getAttribute("name") to it.textContent }
        val plurals = root.children("plurals").associate { plural ->
            plural.getAttribute("name") to plural.children("item").associate { it.getAttribute("quantity") to it.textContent }
        }
        return Texts(strings, plurals)
    }

    private fun Element.children(tag: String): List<Element> {
        val nodes = getElementsByTagName(tag)
        return List(nodes.length) { nodes.item(it) as Element }
    }
}
