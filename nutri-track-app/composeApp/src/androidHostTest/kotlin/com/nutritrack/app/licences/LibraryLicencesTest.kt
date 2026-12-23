package com.nutritrack.app.licences

import kotlin.test.Test
import kotlin.test.assertEquals

class LibraryLicencesTest {
    private val file = """
        {"metadata":{"generated":"2026-12-22"},
         "libraries":[
          {"uniqueId":"io.ktor:ktor-client-core-jvm","artifactVersion":"3.6.2","name":"ktor-client-core","website":"https://x.example","licenses":["Apache-2.0"]},
          {"uniqueId":"b:two","artifactVersion":"1.0","name":"Activity","developers":[{"name":"A"}],"licenses":["Apache-2.0","MIT"]},
          {"uniqueId":"b:two-android","artifactVersion":"1.0","name":"Activity","licenses":["Apache-2.0","MIT"]},
          {"uniqueId":"c:unnamed","name":"${'$'}{project.name}","licenses":["custom"]}],
         "licenses":{
          "Apache-2.0":{"hash":"Apache-2.0","name":"Apache License 2.0","url":"https://x.example","content":"Apache text"},
          "MIT":{"hash":"MIT","name":"MIT License","content":""}}}
    """.trimIndent()

    @Test
    fun everyLibraryIsListedOnceByNameWithItsLicences() {
        val libraries = LibraryLicences.parse(file)

        assertEquals(listOf("Activity", "c:unnamed", "ktor-client-core"), libraries.map { it.name })
        assertEquals(listOf("Apache License 2.0"), libraries[0].licences.map { it.name })
        assertEquals("Apache text", libraries[2].licences.single().text)
        assertEquals("3.6.2", libraries[2].version)
    }

    @Test
    fun aTextReplacesTheBareNamesBesideIt() {
        val activity = LibraryLicences.parse(file)[0]

        assertEquals(listOf(LicenceText("Apache License 2.0", "Apache text")), activity.licences)
    }

    @Test
    fun theParagraphsWrapLikeAnyText() {
        val text = "\n   Apache License\n   Version 2.0\n\n   1. Definitions.\n \n      \"License\" shall mean\n      the terms.\n"

        assertEquals(listOf("Apache License Version 2.0", "1. Definitions.", "\"License\" shall mean the terms."), LicenceText("A", text).paragraphs())
        assertEquals(emptyList(), LicenceText("A", null).paragraphs())
    }

    @Test
    fun aLicenceWithoutATextKeepsItsName() {
        val libraries = LibraryLicences.parse(file)

        assertEquals(LicenceText("custom", null), libraries[1].licences.single())
        assertEquals("", libraries[1].version)
    }
}
