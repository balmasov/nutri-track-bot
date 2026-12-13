package com.nutritrack.shared.data

import app.cash.sqldelight.db.SqlDriver
import com.nutritrack.shared.db.NutriDatabase

/** Opens the app's local database (offline-first: diary, recipes and the reference foods live on the device). */
fun createDatabase(driver: SqlDriver): NutriDatabase = NutriDatabase(driver)

/** Platform driver with foreign keys on; the schema is created on first open and migrated on later ones. */
expect class DriverFactory {
    fun createDriver(name: String = DATABASE_NAME): SqlDriver

    /** Opens a downloaded pack (a SQLite file at an absolute path) for reading; close the driver after use. */
    fun openPack(path: String): SqlDriver
}

const val DATABASE_NAME = "nutri_track.db"
