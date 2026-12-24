package com.nutritrack.app.core

import com.nutritrack.app.resources.Res
import com.nutritrack.shared.packs.BundledPack
import kotlinx.coroutines.CancellationException

/**
 * The food database that comes inside the app, so that search finds everyday foods at the first start with no
 * network: the basic USDA pack (`generic`), about 1.3 MB.
 *
 * Two files in `composeResources/files/packs`: `generic.pack` is the file our server published
 * (`generic/<version>.sqlite.gz`), byte for byte, and `generic.json` is its entry of that manifest (version, build
 * time, size, SHA-256). The app checks the file against the entry before it imports it.
 * `tools/update_bundled_pack.py` replaces both from a published manifest; `BundledPackFileTest` checks that they fit
 * together and that the app can read the pack.
 *
 * The file is not called `.gz` on purpose: the Android build unpacks an asset with that ending and drops the ending
 * from its name, so the app would find neither the name nor the bytes its checksum is of.
 */
object BundledPacks {
    private const val FOLDER = "files/packs"

    /** Null when this build has no pack inside, or its two files do not fit together. */
    suspend fun basic(): BundledPack? = try {
        BundledPack.of(Res.readBytes("$FOLDER/generic.json").decodeToString()) { Res.readBytes("$FOLDER/generic.pack") }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        null
    }
}
