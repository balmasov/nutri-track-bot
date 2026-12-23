package com.nutritrack.app.core

import com.nutritrack.app.resources.Res
import com.nutritrack.shared.packs.BundledPack
import kotlinx.coroutines.CancellationException

/**
 * The food database that comes inside the app, so that search finds everyday foods at the first start with no
 * network: the basic USDA pack (`generic`), about 1.3 MB.
 *
 * Two files in `composeResources/files/packs`: `generic.sqlite.gz` is the file our server published, byte for byte,
 * and `generic.json` is its entry of that manifest (version, build time, size, SHA-256). The app checks the file
 * against the entry before it imports it. `tools/update_bundled_pack.py` replaces both from a published manifest;
 * `BundledPackFileTest` checks that they fit together and that the app can read the pack.
 */
object BundledPacks {
    private const val FOLDER = "files/packs"

    /** Null when this build has no pack inside, or its two files do not fit together. */
    suspend fun basic(): BundledPack? = try {
        BundledPack.of(Res.readBytes("$FOLDER/generic.json").decodeToString()) { Res.readBytes("$FOLDER/generic.sqlite.gz") }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        null
    }
}
