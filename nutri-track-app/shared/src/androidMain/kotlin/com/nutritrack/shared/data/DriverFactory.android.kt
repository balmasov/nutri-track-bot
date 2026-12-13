package com.nutritrack.shared.data

import android.content.Context
import androidx.sqlite.db.SupportSQLiteDatabase
import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.driver.android.AndroidSqliteDriver
import com.nutritrack.shared.db.NutriDatabase
import com.nutritrack.shared.packs.PackFileSchema

/** Android: a SQLite file in the app's database directory. */
actual class DriverFactory(private val context: Context) {
    actual fun createDriver(name: String): SqlDriver = AndroidSqliteDriver(
        schema = NutriDatabase.Schema,
        context = context.applicationContext,
        name = name,
        callback = object : AndroidSqliteDriver.Callback(NutriDatabase.Schema) {
            override fun onConfigure(db: SupportSQLiteDatabase) {
                db.setForeignKeyConstraintsEnabled(true)
                // Write-ahead logging: the screens go on reading while a pack is imported in one long
                // transaction. With the default rollback journal every query waits until the import is done
                // (measured: the diary stayed blank for about half a minute during a 450 000 product pack).
                db.enableWriteAheadLogging()
            }
        },
    )

    // A name that starts with "/" is taken as the file's full path.
    actual fun openPack(path: String): SqlDriver = AndroidSqliteDriver(
        schema = PackFileSchema,
        context = context.applicationContext,
        name = path,
        callback = object : AndroidSqliteDriver.Callback(PackFileSchema) {
            // The file is only read, whatever version number it carries. Without this a pack whose `user_version`
            // is above the helper's is refused as a downgrade ("Can't downgrade database from version …").
            override fun onDowngrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
        },
    )
}
