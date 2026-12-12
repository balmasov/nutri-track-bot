package com.nutritrack.shared.data

import android.content.Context
import androidx.sqlite.db.SupportSQLiteDatabase
import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.driver.android.AndroidSqliteDriver
import com.nutritrack.shared.db.NutriDatabase

/** Android: a SQLite file in the app's database directory. */
actual class DriverFactory(private val context: Context) {
    actual fun createDriver(name: String): SqlDriver = AndroidSqliteDriver(
        schema = NutriDatabase.Schema,
        context = context.applicationContext,
        name = name,
        callback = object : AndroidSqliteDriver.Callback(NutriDatabase.Schema) {
            override fun onConfigure(db: SupportSQLiteDatabase) {
                db.setForeignKeyConstraintsEnabled(true)
            }
        },
    )
}
