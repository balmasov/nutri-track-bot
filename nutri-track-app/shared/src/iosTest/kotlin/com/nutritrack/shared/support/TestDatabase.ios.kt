package com.nutritrack.shared.support

import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.driver.native.inMemoryDriver
import com.nutritrack.shared.db.NutriDatabase

actual fun inMemoryDriver(): SqlDriver = inMemoryDriver(NutriDatabase.Schema)
