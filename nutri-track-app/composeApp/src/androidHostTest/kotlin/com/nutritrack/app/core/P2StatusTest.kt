package com.nutritrack.app.core

import android.content.Context
import app.cash.sqldelight.db.SqlDriver
import com.nutritrack.shared.NutriCore
import com.nutritrack.shared.data.DriverFactory
import com.nutritrack.shared.data.createDatabase
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.SQLiteMode
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** What the screens learn about an identity: one made only for device sync is none for the coach screens. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], manifest = Config.NONE)
@SQLiteMode(SQLiteMode.Mode.NATIVE)
class P2StatusTest {
    private val context: Context = RuntimeEnvironment.getApplication()
    private val driver: SqlDriver = DriverFactory(context).createDriver()
    private val core = NutriCore(createDatabase(driver))

    private fun identity(syncOnly: Boolean, keysMissing: Boolean = false) {
        driver.execute(
            null,
            "INSERT INTO p2_identity(id, device_id, sign_key, box_key, created_at, sync_only, keys_missing) " +
                "VALUES (1, 'aaaa', x'00', x'00', 1, ${if (syncOnly) 1 else 0}, ${if (keysMissing) 1 else 0})",
            0,
        )
    }

    @Test
    fun someoneWhoOnlySyncsIsNotAskedToFinishCoachFeatures() {
        identity(syncOnly = true)
        val status = P2Status.of(core)
        assertNull(status.identity)
        assertFalse(status.setupPending)
        assertFalse(status.coaching)
        assertNull(status.movedAt)
        assertNull(status.sync.problem)
    }

    @Test
    fun coachFeaturesThatWereStartedStillAsk() {
        identity(syncOnly = false)
        val status = P2Status.of(core)
        assertNotNull(status.identity)
        assertTrue(status.setupPending)
    }

    @Test
    fun missingKeysAreTheProblemOfWhoeverUsesThem() {
        identity(syncOnly = true, keysMissing = true)
        assertEquals(DeviceSync.Problem.KEYS, P2Status.of(core).sync.problem)
        assertNull(P2Status.of(core).identity)
        driver.execute(null, "UPDATE p2_identity SET sync_only = 0", 0)
        assertEquals(DeviceSync.Problem.RESTORE, P2Status.of(core).sync.problem)
        assertTrue(P2Status.of(core).identity!!.keysMissing)
    }
}
