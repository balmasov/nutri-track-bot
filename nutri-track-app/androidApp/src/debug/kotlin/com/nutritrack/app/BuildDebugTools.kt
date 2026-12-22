package com.nutritrack.app

import android.content.Context
import android.os.StrictMode
import com.nutritrack.app.core.DebugTools
import com.nutritrack.app.ui.text.PadTexts

/** A debug build's testing settings (More → About), kept in their own preferences file. */
internal fun buildDebugTools(context: Context): DebugTools {
    val prefs = context.getSharedPreferences("debug_tools", Context.MODE_PRIVATE)
    return PadTexts(
        on = prefs.getBoolean(PAD_TEXTS, false),
        store = { prefs.edit().putBoolean(PAD_TEXTS, it).apply() },
    )
}

/**
 * Reports slow work on the main thread (disk, network) and leaks of closable things in the log, tag `StrictMode`.
 * It only reports: some of it comes from Android itself and from libraries.
 */
internal fun watchForSlowWork() {
    StrictMode.setThreadPolicy(StrictMode.ThreadPolicy.Builder().detectAll().penaltyLog().build())
    StrictMode.setVmPolicy(StrictMode.VmPolicy.Builder().detectAll().penaltyLog().build())
}

private const val PAD_TEXTS = "pad_texts"
