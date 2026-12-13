package com.nutritrack.shared.packs

/**
 * Not written yet: the iOS app is not built in this stage. Until it is, a pack install fails on iOS at this step
 * (reported as "couldn't save on this phone") and leaves the food tables untouched; online search works.
 */
internal actual fun gunzip(source: String, target: String) {
    throw UnsupportedOperationException("Offline packs are not available on iOS yet")
}
