package com.nutritrack.shared.data

/**
 * Notes for whoever looks into a problem later: things the app handled by itself and did not show the user. They
 * stay on this phone (Android: beside the crash report, `crash/AndroidCrashLog`) and nothing sends them anywhere.
 *
 * A note says what happened in the app's own terms (a pack, a count, food ids). It never carries what the user
 * ate, typed or scanned, nor a food's name.
 */
fun interface Diagnostics {
    fun note(text: String)

    companion object {
        /** A platform or a test that keeps no notes. */
        val None = Diagnostics { }
    }
}
