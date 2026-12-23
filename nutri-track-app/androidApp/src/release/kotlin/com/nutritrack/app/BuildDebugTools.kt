package com.nutritrack.app

import android.content.Context
import com.nutritrack.app.core.DebugTools

/** A release build has no testing settings: nothing can switch them on. */
@Suppress("UNUSED_PARAMETER")
internal fun buildDebugTools(context: Context): DebugTools? = null

/** StrictMode is for debug builds only. */
internal fun watchForSlowWork() = Unit
