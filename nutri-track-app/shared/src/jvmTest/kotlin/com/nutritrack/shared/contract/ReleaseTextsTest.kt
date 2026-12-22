package com.nutritrack.shared.contract

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The texts for Google Play (`docs/release/`) keep to its limits, and the privacy policy has one wording. */
class ReleaseTextsTest {

    private val release = File(ServerFiles.appRoot, "docs/release")

    /** The code blocks of the listing, by the bold name above each, once per language. */
    private val texts: List<Pair<String, String>> =
        Regex("""\*\*([^*\n]+)\*\*[^\n]*\n\n```\n(.*?)\n```""", RegexOption.DOT_MATCHES_ALL)
            .findAll(read("store-listing.md")).map { it.groupValues[1] to it.groupValues[2] }.toList()

    private fun read(name: String) = File(release, name).readText().replace("\r\n", "\n")

    private fun both(english: String, russian: String): List<String> =
        texts.filter { it.first == english || it.first == russian }.map { it.second }.also { assertEquals(2, it.size, english) }

    @Test
    fun theListingFitsIntoTheFieldsOfThePlayConsole() {
        val names = both("App name", "Название")
        val short = both("Short description", "Краткое описание")
        val full = both("Full description", "Полное описание")

        assertTrue(names.all { it.length <= 30 }, "names: ${names.map { it.length }}")
        assertTrue(short.all { it.length <= 80 && '\n' !in it }, "short descriptions: ${short.map { it.length }}")
        assertTrue(full.all { it.length <= 4000 }, "full descriptions: ${full.map { it.length }}")
        assertTrue(both("Release notes, first release", "Что нового, первый выпуск").all { it.length <= 500 })
    }

    @Test
    fun namesAndShortTextsMakeNoClaimsGooglePlayForbids() {
        val forbidden = Regex("""\b(best|top|new|free|sale|discount|download|install|лучш\w*|нов\w*|бесплатн\w*|скача\w*)\b|#1|[!★]""",
            RegexOption.IGNORE_CASE)
        val shown = both("App name", "Название") + both("Short description", "Краткое описание") +
            both("Feature graphic text", "Текст на баннере")

        shown.forEach { assertEquals(null, forbidden.find(it)?.value, it) }
    }

    @Test
    fun theDescriptionSaysThatTheAppIsNotAMedicalDevice() {
        val (english, russian) = both("Full description", "Полное описание")

        assertTrue("is not a medical device and does not diagnose, treat, cure, or prevent any medical condition" in english)
        assertTrue("не является медицинским изделием" in russian)
    }

    /** The server shows the policy at /privacy; these copies are for reading it next to the forms. */
    @Test
    fun thePrivacyPolicyIsTheOneTheServerShows() {
        for (language in listOf("en", "ru")) {
            val copy = read("privacy-policy.$language.md").substringAfter("\n\n")
            assertTrue(copy.startsWith("# "), language)
            assertTrue("{{contact}}" in copy, language)
            val served = File(ServerFiles.appRoot.parentFile, "nutri-track-bot/src/main/resources/privacy/policy_$language.md")
            // The server's part is merged into master; it is missing here until master is merged into mobile-app.
            if (served.isFile) assertEquals(served.readText().replace("\r\n", "\n"), copy, language)
        }
    }
}
