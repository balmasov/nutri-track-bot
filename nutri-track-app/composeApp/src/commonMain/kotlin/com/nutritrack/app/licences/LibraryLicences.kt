package com.nutritrack.app.licences

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** One library inside the app and the licences it is used under. */
data class LibraryLicence(val name: String, val version: String, val licences: List<LicenceText>)

/** @param text the full licence, or null when the library's publisher only names it */
data class LicenceText(val name: String, val text: String?) {
    /** The text's paragraphs without its line breaks and indents: those are made for 80 columns, not for a phone. */
    fun paragraphs(): List<String> = text.orEmpty().split(EMPTY_LINES).map { it.trim().replace(LINE_BREAK, " ") }.filter { it.isNotEmpty() }

    private companion object {
        val EMPTY_LINES = Regex("""\n\s*\n""")
        val LINE_BREAK = Regex("""\s*\n\s*""")
    }
}

/**
 * Reads the list of libraries that the licence plugin (AboutLibraries) writes into every Android build from the
 * libraries that are really in it, so nobody keeps a list by hand. Only the file's format is the plugin's; the app
 * contains no code of it.
 */
object LibraryLicences {
    private val json = Json { ignoreUnknownKeys = true }

    fun parse(file: String): List<LibraryLicence> {
        val content = json.decodeFromString<PluginFile>(file)
        return content.libraries
            .map { library ->
                LibraryLicence(
                    name = library.name?.takeIf { it.isNotBlank() && "\${" !in it } ?: library.uniqueId,
                    version = library.artifactVersion.orEmpty(),
                    licences = library.licenses.map { id ->
                        val licence = content.licenses[id]
                        LicenceText(licence?.name ?: id, licence?.content?.takeIf { it.isNotBlank() })
                    }.withTexts(),
                )
            }
            // One library is often published as several artifacts of the same name ("core", "core-android").
            .distinctBy { Triple(it.name, it.version, it.licences.map(LicenceText::name)) }
            .sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.name })
    }

    /**
     * The licences with a text, if there is one. `androidApp/licences` can only add to what the plugin finds: the text
     * with the library's own copyright line beside the bare name "MIT", or the licence we take beside the other one
     * a library offers.
     */
    private fun List<LicenceText>.withTexts() = filter { it.text != null }.ifEmpty { this }

    @Serializable
    private class PluginFile(val libraries: List<Library> = emptyList(), val licenses: Map<String, Licence> = emptyMap())

    @Serializable
    private class Library(
        val uniqueId: String,
        val artifactVersion: String? = null,
        val name: String? = null,
        val licenses: List<String> = emptyList(),
    )

    @Serializable
    private class Licence(val name: String? = null, @SerialName("content") val content: String? = null)
}
