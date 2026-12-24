package com.nutritrack.shared.contract

import org.junit.Assume
import java.io.File

/**
 * Where the tests find the files the app is compared with. The build passes two system properties
 * (`shared/build.gradle.kts`): the app's root folder, and a checkout of the repository that has the server part
 * (the repository root by default; `-Pnutritrack.server.checkout=<dir>` for another one).
 */
internal object ServerFiles {
    /** `nutri-track-app/`. */
    val appRoot: File
        get() = File(checkNotNull(System.getProperty("nutritrack.app.root")) { "nutritrack.app.root is not set: run the tests with Gradle" })

    private val checkout: File? get() = System.getProperty("nutritrack.server.checkout")?.let(::File)

    /** The OpenAPI contract of the app food API; the calling test is skipped when the checkout does not have it. */
    fun contract(): File = required("docs/api/app-food-api.yaml")

    /** The one copy of the pack schema, on the server side. */
    fun packSchema(): File = required("nutri-track-bot/src/main/resources/packs/pack-schema.sql")

    /** The public keys the server signs pack lists with (current and next). */
    fun signingKeys(): File = required("nutri-track-bot/src/main/resources/packs/signing-keys.txt")

    private fun required(path: String): File {
        val file = checkout?.resolve(path)
        Assume.assumeTrue(
            "$path is not in ${checkout ?: "the checkout"}: the server part is not merged here. " +
                "Run with -Pnutritrack.server.checkout=<a checkout that has it> to compare.",
            file != null && file.isFile,
        )
        return file!!
    }
}
