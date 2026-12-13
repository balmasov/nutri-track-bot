package com.nutritrack.shared.support

import app.cash.sqldelight.db.SqlDriver
import com.nutritrack.shared.NutriCore
import com.nutritrack.shared.data.createDatabase
import com.nutritrack.shared.net.ServerAccess
import kotlinx.datetime.TimeZone

/** A fresh in-memory database with the schema created and foreign keys on. */
expect fun inMemoryDriver(): SqlDriver

/**
 * The whole domain over a fresh in-memory database, in New York time like the bot's tests.
 *
 * @param server null: a phone without a server; otherwise [FakeServer.access]
 */
fun testCore(
    clock: MutableClock = MutableClock(),
    server: ServerAccess? = null,
    zone: TimeZone = TimeZone.of("America/New_York"),
): NutriCore = NutriCore(createDatabase(inMemoryDriver()), server, clock, { zone })
