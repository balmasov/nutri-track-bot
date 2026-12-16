package com.nutritrack.app

import android.content.Context
import com.nutritrack.app.core.DebugTools

/** A debug build's testing settings (More → About), kept in their own preferences file. */
internal fun buildDebugTools(context: Context): DebugTools {
    val prefs = context.getSharedPreferences("debug_tools", Context.MODE_PRIVATE)
    return DebugTools(
        padTexts = prefs.getBoolean(PAD_TEXTS, false),
        store = { prefs.edit().putBoolean(PAD_TEXTS, it).apply() },
    )
}

private const val PAD_TEXTS = "pad_texts"
