package com.nutritrack.app

import android.app.Application
import com.nutritrack.app.backup.AndroidBackup
import com.nutritrack.app.core.AppCore
import com.nutritrack.shared.NutriCore
import com.nutritrack.shared.data.DriverFactory
import com.nutritrack.shared.data.createDatabase

/** Holds the app's one domain instance for the whole process. The database opens lazily, on first use. */
class NutriTrackApplication : Application() {
    val appCore: AppCore by lazy {
        val core = NutriCore(createDatabase(DriverFactory(this).createDriver()))
        AppCore(core, AndroidBackup.automatic(this, core))
    }
}
