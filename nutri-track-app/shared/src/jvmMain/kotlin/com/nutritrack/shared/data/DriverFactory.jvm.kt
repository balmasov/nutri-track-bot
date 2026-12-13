package com.nutritrack.shared.data

import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.nutritrack.shared.db.NutriDatabase
import java.util.Properties

/** JVM (desktop, tests): a SQLite file, or `JdbcSqliteDriver.IN_MEMORY` for [inMemory]. */
actual class DriverFactory(private val directory: String? = null, private val inMemory: Boolean = false) {
    actual fun createDriver(name: String): SqlDriver {
        val url = if (inMemory) JdbcSqliteDriver.IN_MEMORY else "jdbc:sqlite:" + (directory?.let { "$it/" } ?: "") + name
        return JdbcSqliteDriver(url, Properties().apply { put("foreign_keys", "true") }, NutriDatabase.Schema)
    }

    actual fun openPack(path: String): SqlDriver = JdbcSqliteDriver("jdbc:sqlite:$path")
}
