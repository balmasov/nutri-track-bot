package com.nutritrack.shared.data

import app.cash.sqldelight.db.SqlDriver
import com.nutritrack.shared.db.NutriDatabase

/** Opens the app's local database (offline-first: diary, recipes and the reference foods live on the device). */
fun createDatabase(driver: SqlDriver): NutriDatabase = NutriDatabase(driver)

/** Platform driver with foreign keys on; the schema is created on first open. */
expect class DriverFactory {
    fun createDriver(name: String = DATABASE_NAME): SqlDriver
}

const val DATABASE_NAME = "nutri_track.db"
