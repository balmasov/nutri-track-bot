package com.nutritrack.shared.support

import app.cash.sqldelight.db.SqlDriver
import com.nutritrack.shared.data.DriverFactory

actual fun inMemoryDriver(): SqlDriver = DriverFactory(inMemory = true).createDriver()
