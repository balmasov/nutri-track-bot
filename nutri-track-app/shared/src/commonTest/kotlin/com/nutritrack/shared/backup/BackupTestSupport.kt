package com.nutritrack.shared.backup

import app.cash.sqldelight.db.SqlDriver
import com.nutritrack.shared.NutriCore
import com.nutritrack.shared.data.createDatabase
import com.nutritrack.shared.support.Fixtures
import com.nutritrack.shared.support.MutableClock
import com.nutritrack.shared.support.inMemoryDriver
import kotlinx.datetime.TimeZone

/** A phone: its own database with the reference foods, the domain and the backup over it. */
class Phone(val clock: MutableClock = MutableClock(), seed: Boolean = true) {
    val driver: SqlDriver = inMemoryDriver()
    val core = NutriCore(createDatabase(driver), null, clock, { ZONE })
    val backup = core.backup

    init {
        if (seed) Fixtures.seed(core)
    }

    companion object {
        val ZONE: TimeZone = TimeZone.of("America/New_York")
    }
}

/** A folder in memory. */
class MemoryStorage : BackupStorage {
    val files = linkedMapOf<String, ByteArray>()
    var failWrites = false

    override fun list(): List<String> = files.keys.toList()
    override fun read(name: String): ByteArray = files[name] ?: throw NoSuchElementException(name)
    override fun write(name: String, bytes: ByteArray) {
        if (failWrites) throw IllegalStateException("disk full")
        files[name] = bytes
    }
    override fun delete(name: String) {
        files.remove(name)
    }
}
