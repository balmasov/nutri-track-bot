package com.nutritrack.shared.data

import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.driver.native.NativeSqliteDriver
import co.touchlab.sqliter.DatabaseConfiguration
import com.nutritrack.shared.db.NutriDatabase

actual class DriverFactory {
    actual fun createDriver(name: String): SqlDriver = NativeSqliteDriver(
        schema = NutriDatabase.Schema,
        name = name,
        onConfiguration = { config ->
            config.copy(extendedConfig = DatabaseConfiguration.Extended(foreignKeyConstraints = true))
        },
    )
}
