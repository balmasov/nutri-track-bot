package com.nutritrack.app

import android.app.Application
import com.nutritrack.app.backup.AndroidBackup
import com.nutritrack.app.core.AppCore
import com.nutritrack.app.crash.AndroidCrashLog
import com.nutritrack.app.p2.AndroidSeedVault
import com.nutritrack.app.p2.WorkManagerP2Polling
import com.nutritrack.app.packs.AppCoreOwner
import com.nutritrack.app.packs.WorkManagerPackDownloads
import com.nutritrack.app.reminders.AndroidReminderAlarms
import com.nutritrack.shared.NutriCore
import com.nutritrack.shared.data.DriverFactory
import com.nutritrack.shared.data.createDatabase
import com.nutritrack.shared.lite.LiteOfferRule
import com.nutritrack.shared.net.ServerAccess
import com.nutritrack.shared.net.ServerConfig
import com.nutritrack.shared.net.platformHttp
import java.io.File

/**
 * Holds the app's one domain instance for the whole process. The database opens lazily, on first use: by the
 * activity, or by a pack download the system started without it ([AppCoreOwner]).
 */
class NutriTrackApplication : Application(), AppCoreOwner {
    /** The last crash's report, kept on this phone (More → About); installed first thing, so it catches start-up. */
    private val crashLog by lazy { AndroidCrashLog(filesDir, BuildConfig.VERSION_NAME) }

    override fun onCreate() {
        super.onCreate()
        crashLog.install()
        watchForSlowWork()
    }

    override val appCore: AppCore by lazy {
        val drivers = DriverFactory(this)
        val core = NutriCore(
            createDatabase(drivers.createDriver()),
            server(drivers),
            energyDenseKcal = BuildConfig.LITE_ENERGY_DENSE_KCAL,
            liteOfferRule = LiteOfferRule(
                BuildConfig.LITE_OFFER_MIN_DAYS_OF_USE,
                BuildConfig.LITE_OFFER_WINDOW_DAYS,
                BuildConfig.LITE_OFFER_MIN_MISSED_DAYS,
            ),
            seedVault = AndroidSeedVault(noBackupFilesDir),
        )
        AppCore(
            core,
            AndroidBackup.automatic(this, core),
            WorkManagerPackDownloads(this, core.packs),
            AndroidReminderAlarms(this, core),
            crashLog,
            // Only a debug build has them (src/debug); the release source set returns null.
            buildDebugTools(this),
            WorkManagerP2Polling(this),
            BuildConfig.VERSION_NAME,
            { resources.openRawResource(R.raw.aboutlibraries).bufferedReader().use { it.readText() } },
        )
    }

    /**
     * Our server, the only host the app talks to: its address is a setting of the build (`APP_API_BASE_URL`).
     * A build without one has no server and works on the phone's own data.
     */
    private fun server(drivers: DriverFactory): ServerAccess? {
        val baseUrl = BuildConfig.APP_API_BASE_URL.takeIf { it.isNotBlank() } ?: return null
        val http = platformHttp()
        return ServerAccess(
            config = ServerConfig(
                baseUrl, BuildConfig.VERSION_NAME, BuildConfig.APP_API_KEY.takeIf { it.isNotBlank() }, BuildConfig.VERSION_CODE,
            ),
            engine = http.engine,
            // Downloaded pack files are here only until they are imported; the folder is not in Android's backup.
            packDirectory = File(filesDir, PACKS_DIR).path,
            openPack = drivers::openPack,
            closeConnections = http.closeConnections,
        )
    }

    private companion object {
        const val PACKS_DIR = "packs"
    }
}
