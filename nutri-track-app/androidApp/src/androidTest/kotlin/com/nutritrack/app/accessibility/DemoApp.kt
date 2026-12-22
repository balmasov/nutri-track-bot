package com.nutritrack.app.accessibility

import androidx.test.platform.app.InstrumentationRegistry
import com.nutritrack.app.core.AppCore
import com.nutritrack.shared.NutriCore
import com.nutritrack.shared.backup.AutomaticBackup
import com.nutritrack.shared.backup.BackupStorage
import com.nutritrack.shared.data.DriverFactory
import com.nutritrack.shared.data.createDatabase
import kotlin.time.Clock

/**
 * The app with two weeks of made-up data (`assets/demo-en.json`, written by `:shared:demoBackup`), on the last day it was
 * written for. It works in a database of its own, not in the installed app's.
 */
internal object DemoApp {
    private const val DATABASE = "accessibility-walk.db"
    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()

    fun open(): AppCore {
        val json = instrumentation.context.assets.open("demo-en.json").bufferedReader().use { it.readText() }
        delete()
        val driver = DriverFactory(instrumentation.targetContext).createDriver(DATABASE)
        var now = Clock.System.now()
        val clock = object : Clock {
            override fun now() = now
        }
        val core = NutriCore(createDatabase(driver), clock = clock)
        val file = core.backup.read(json)
        now = file.preview.createdAt
        core.backup.restore(file)
        core.appState.markOnboarded()
        core.appState.markGoalPrompted()
        return AppCore(core, AutomaticBackup(core.backup, NoFiles, null))
    }

    fun delete() {
        instrumentation.targetContext.deleteDatabase(DATABASE)
    }

    private object NoFiles : BackupStorage {
        override fun list(): List<String> = emptyList()
        override fun read(name: String): ByteArray = error("no files")
        override fun write(name: String, bytes: ByteArray) = Unit
        override fun delete(name: String) = Unit
    }
}
