package com.nutritrack.shared.data

import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.driver.native.NativeSqliteDriver
import co.touchlab.sqliter.DatabaseConfiguration
import com.nutritrack.shared.db.NutriDatabase
import com.nutritrack.shared.packs.PackFileSchema

actual class DriverFactory {
    actual fun createDriver(name: String): SqlDriver = NativeSqliteDriver(
        schema = NutriDatabase.Schema,
        name = name,
        onConfiguration = { config ->
            config.copy(extendedConfig = DatabaseConfiguration.Extended(foreignKeyConstraints = true))
        },
    )

    actual fun openPack(path: String): SqlDriver = NativeSqliteDriver(
        schema = PackFileSchema,
        name = path.substringAfterLast('/'),
        onConfiguration = { config ->
            config.copy(extendedConfig = DatabaseConfiguration.Extended(basePath = path.substringBeforeLast('/')))
        },
    )
}
