package com.nutritrack.app.data

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteException
import android.database.sqlite.SQLiteOpenHelper
import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.db.SqlDriver
import com.nutritrack.shared.data.DriverFactory
import com.nutritrack.shared.data.createDatabase
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.SQLiteMode
import java.io.File
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/**
 * The Android `DriverFactory` (`shared/androidMain`) with Android's own database helper and a real SQLite, on the
 * host JVM (Robolectric). The shared module's tests run on the desktop driver and cannot see this code; it is
 * tested here because this module has the Android host tests.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], manifest = Config.NONE)
@SQLiteMode(SQLiteMode.Mode.NATIVE)
class AndroidDriverFactoryTest {
    private val context: Context = RuntimeEnvironment.getApplication()
    private val opened = mutableListOf<SqlDriver>()

    @AfterTest
    fun close() = opened.forEach { runCatching { it.close() } }

    /** A file as a server could build it: one `pack_meta` row and the given `PRAGMA user_version`. */
    private fun packFile(name: String, userVersion: Int): File {
        val file = File(context.filesDir, "packs/$name").also { it.parentFile.mkdirs() }
        SQLiteDatabase.openOrCreateDatabase(file, null).use { db ->
            db.execSQL("CREATE TABLE pack_meta (name TEXT NOT NULL, version TEXT NOT NULL)")
            db.execSQL("INSERT INTO pack_meta VALUES ('generic', '2026-12-13.1')")
            db.version = userVersion
        }
        return file
    }

    private fun SqlDriver.text(sql: String): String? =
        executeQuery(null, sql, { cursor -> QueryResult.Value(if (cursor.next().value) cursor.getString(0) else null) }, 0).value

    private fun openPack(file: File): SqlDriver = DriverFactory(context).openPack(file.absolutePath).also(opened::add)

    @Test
    fun aPackFileWithAVersionNumberAboveTheAppsOwnIsReadAndNotRefusedAsADowngrade() {
        val file = packFile("newer.sqlite", userVersion = 5) // the app's helper for pack files has version 1
        assertEquals("generic", openPack(file).text("SELECT name FROM pack_meta"))
        assertEquals("2026-12-13.1", openPack(file).text("SELECT version FROM pack_meta")) // and a second time
    }

    @Test
    fun aPackFileWithoutAVersionNumberOrWithTheAppsOwnIsRead() {
        // 0 is what the server writes today.
        for (version in listOf(0, 1)) {
            assertEquals("generic", openPack(packFile("v$version.sqlite", version)).text("SELECT name FROM pack_meta"), "$version")
        }
    }

    @Test
    fun androidsHelperRefusesSuchAFileWhenTheDowngradeIsNotAllowed() {
        // The control: this is what opening the pack did before, so the first test would fail without the fix.
        val file = packFile("control.sqlite", userVersion = 5)
        val plain = object : SQLiteOpenHelper(context, file.absolutePath, null, 1) {
            override fun onCreate(db: SQLiteDatabase) = Unit
            override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
        }
        val refused = assertFailsWith<SQLiteException> { plain.readableDatabase }
        assertTrue("downgrade" in refused.message.orEmpty(), refused.message)
        plain.close()
    }

    @Test
    fun theScreensGoOnReadingWhileALongTransactionWrites() {
        // What a pack import is: one transaction that takes a while. With a rollback journal a query on another
        // thread waits for its end (the diary stayed blank); with write-ahead logging it is answered at once.
        val driver = DriverFactory(context).createDriver("reads-during-import.db").also(opened::add)
        assertEquals("wal", driver.text("PRAGMA journal_mode"))
        val database = createDatabase(driver)
        val reader = Executors.newSingleThreadExecutor()
        try {
            val during = database.transactionWithResult {
                driver.execute(null, "INSERT INTO brand_word (word) VALUES ('imported')", 0)
                reader.submit(Callable { driver.text("SELECT count(*) FROM brand_word") }).get(10, TimeUnit.SECONDS)
            }
            assertEquals("0", during) // answered while the transaction was open, without its uncommitted row
            assertEquals("1", reader.submit(Callable { driver.text("SELECT count(*) FROM brand_word") }).get(10, TimeUnit.SECONDS))
        } finally {
            reader.shutdownNow()
        }
    }
}
