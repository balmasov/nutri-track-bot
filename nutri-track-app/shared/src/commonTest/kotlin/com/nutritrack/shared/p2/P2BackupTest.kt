package com.nutritrack.shared.p2

import com.nutritrack.shared.backup.BackupFormat
import com.nutritrack.shared.p2.identity.MemorySeedVault
import com.nutritrack.shared.support.MutableClock
import com.nutritrack.shared.support.testCore
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** What of P2 goes into the backup file (format 3) and what never does (P2-DESIGN.md §6). */
class P2BackupTest {
    private val clock = MutableClock()

    private fun hex(bytes: ByteArray) = bytes.joinToString("") { (it.toInt() and 0xff).toString(16).padStart(2, '0') }

    /**
     * Two neighbours of the phrase stand next to each other in [text]. One word alone proves nothing: "coach", "food"
     * and other words of every backup are in the word list too.
     */
    private fun holdsPhrase(text: String, phrase: List<String>) =
        phrase.zipWithNext().any { (a, b) -> Regex("\\b$a\\W{1,5}$b\\b").containsMatchIn(text) }

    @Test
    fun theCoachsWorkIsInTheBackupAndTheStudentsDaysAndTheSeedAreNot() = runTest {
        val core = testCore(clock)
        val keys = core.p2.identity.create("Maria", coachMode = true)
        val q = core.database.p2Queries
        val now = clock.now().toEpochMilliseconds()
        val student = KeyDerivationFixture.student()
        q.upsertContact(student.deviceId, "student", "Anna", student.signPublic, student.boxPublic, "full", 0, "active", now, now, 0, null, null, null)
        core.database.transaction {
            core.database.p2Queries.insertInvite("inv1", "TOKEN", now, now + 1, null)
        }
        core.database.backupQueries.restoreP2Plan(com.nutritrack.shared.db.P2_plan("plan1", student.deviceId, "coach", "December", 1, null, null, null, null, now, now, now, "2026-12-22"))
        core.database.backupQueries.restoreP2PlanVersion(com.nutritrack.shared.db.P2_plan_version("plan1", 1, "2026-12-21", "{}", now))
        core.database.backupQueries.restoreP2Template(com.nutritrack.shared.db.P2_template("t1", "Base", "{}", now, now))
        q.upsertStudentDay(student.deviceId, "2026-12-01", 1450.0, null, null, null, 0, 3, 0, 1, 1)
        q.enqueue("m", "x", "t", byteArrayOf(0), 1, 1)

        val json = core.backup.exportJson()
        assertTrue(json.contains("\"p2\""))
        assertTrue(json.contains("Anna") && json.contains("December") && json.contains("Base") && json.contains("inv1"))
        // With its decimal point: "1450" alone can turn up in the hex digits of a random key.
        assertTrue(!json.contains("1450.0"), "a student's synced day is not in the backup")
        assertTrue(json.contains("\"withdrawn_on\":\"2026-12-22\""), "a withdrawn plan stays withdrawn")
        assertTrue(!json.contains(hex(keys.seed)) && !json.contains(B64.encode(keys.seed)), "the seed is not in the backup")
        assertTrue(!holdsPhrase(json, keys.phrase), "the phrase is not in the backup")
        // The check finds a phrase in either form it could be written in.
        assertTrue(holdsPhrase(json + keys.phrase.joinToString(" "), keys.phrase))
        assertTrue(holdsPhrase(json + keys.phrase.joinToString(",") { "\"$it\"" }, keys.phrase))

        // Restore on a new phone: the public identity, contacts, plans and templates come back; no keys.
        val other = testCore(MutableClock())
        other.backup.restore(other.backup.read(json))
        assertEquals(keys.deviceId, other.p2.identity.state()?.deviceId)
        assertNull(other.p2.identity.keys())
        assertEquals(listOf("Anna"), other.p2.sync.contacts().map { it.name })
        assertEquals(1, other.database.backupQueries.allP2Plans().executeAsList().size)
        assertEquals(1, other.database.backupQueries.allP2Templates().executeAsList().size)
        assertEquals(0, other.database.backupQueries.allP2PlanVersions().executeAsList().size - 1)
        assertEquals(0L, other.database.p2Queries.outboxCount().executeAsOne())
        assertTrue(BackupFormat.VERSION >= 3, "coach and student came with format 3")
    }

    @Test
    fun aPhoneThatNeverUsedCoachFeaturesWritesNoP2Section() = runTest {
        val core = testCore(clock)
        assertTrue(!core.backup.exportJson().contains("\"p2\""))
    }

    @Test
    fun restoringAnOlderBackupClearsP2() = runTest {
        val old = testCore(clock).backup.exportJson()
        val core = testCore(clock)
        core.p2.identity.create("Maria", coachMode = true)
        core.backup.restore(core.backup.read(old))
        assertNull(core.p2.identity.state())
    }

    private object KeyDerivationFixture {
        suspend fun student() = MemorySeedVault().let {
            Sodium.ready()
            com.nutritrack.shared.p2.identity.KeyDerivation.fromSeed(ByteArray(16) { 5 })
        }
    }
}
