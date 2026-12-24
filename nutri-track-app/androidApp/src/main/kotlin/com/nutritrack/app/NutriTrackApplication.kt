package com.nutritrack.app

import android.app.Application
import com.nutritrack.app.backup.AndroidBackup
import com.nutritrack.app.core.AppCore
import com.nutritrack.app.core.BundledPacks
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
import com.nutritrack.shared.net.OpenFoodFacts
import com.nutritrack.shared.net.PackMirror
import com.nutritrack.shared.net.ServerAccess
import com.nutritrack.shared.net.ServerConfig
import com.nutritrack.shared.net.platformHttp
import com.nutritrack.shared.packs.PackFiles
import com.nutritrack.shared.packs.PackStorage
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
            // Also in a build without a server: the pack that comes inside the app is unpacked there.
            packStorage = PackStorage(PackFiles(packDirectory), drivers::openPack),
            diagnostics = crashLog,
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
            BundledPacks::basic,
        )
    }

    /**
     * Our server, the host the app talks to: its address is a setting of the build (`APP_API_BASE_URL`). A build
     * without one has no server and works on the phone's own data. `PACK_MIRROR_URL` is the second place pack files
     * may come from when the server cannot be reached ([PackMirror]), and `OFF_DIRECT_URL` is where a lookup may go
     * then ([OpenFoodFacts]).
     */
    private fun server(drivers: DriverFactory): ServerAccess? {
        val baseUrl = BuildConfig.APP_API_BASE_URL.takeIf { it.isNotBlank() } ?: return null
        val http = platformHttp()
        return ServerAccess(
            config = ServerConfig(
                baseUrl, BuildConfig.VERSION_NAME, BuildConfig.APP_API_KEY.takeIf { it.isNotBlank() }, BuildConfig.VERSION_CODE,
                PackMirror.of(BuildConfig.PACK_MIRROR_URL),
                OpenFoodFacts.of(BuildConfig.OFF_DIRECT_URL, platform = "Android", projectUrl = BuildConfig.PROJECT_URL),
            ),
            engine = http.engine,
            packDirectory = packDirectory,
            openPack = drivers::openPack,
            closeConnections = http.closeConnections,
        )
    }

    /** Pack files are here only until they are imported; the folder is not in Android's backup. */
    private val packDirectory: String get() = File(filesDir, PACKS_DIR).path

    private companion object {
        const val PACKS_DIR = "packs"
    }
}
