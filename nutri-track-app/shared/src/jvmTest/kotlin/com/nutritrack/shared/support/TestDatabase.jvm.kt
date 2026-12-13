package com.nutritrack.shared.support

import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.nutritrack.shared.db.NutriDatabase
import java.util.Properties

/** The most host parameters one statement may have on the oldest SQLite the app runs on (before 3.32: Android 8 to 11). */
const val OLDEST_SQLITE_MAX_PARAMETERS = 999

/**
 * In memory, with foreign keys on like the app's database, and with the parameter limit of the oldest SQLite the
 * app runs on. The desktop SQLite takes 32 766 parameters, so without the limit a statement with too long an `IN`
 * list passes every test here and fails on such a phone.
 */
actual fun inMemoryDriver(): SqlDriver = JdbcSqliteDriver(
    JdbcSqliteDriver.IN_MEMORY,
    Properties().apply {
        put("foreign_keys", "true")
        put("limit_variable_number", OLDEST_SQLITE_MAX_PARAMETERS.toString())
    },
    NutriDatabase.Schema,
)
