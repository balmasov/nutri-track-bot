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
        q.upsertStudentDay(student.deviceId, "student", "2026-12-01", 1450.0, null, null, null, 0, 3, 0, 1, 1)
        q.enqueue("m", "x", "t", byteArrayOf(0), 1, 1, null)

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
    fun bothConnectionsWithOnePhoneAndWhatTheCoachSharesComeBack() = runTest {
        val core = testCore(clock)
        core.p2.identity.create("Maria", coachMode = true)
        val q = core.database.p2Queries
        val now = clock.now().toEpochMilliseconds()
        val anna = KeyDerivationFixture.student()
        // Anna is Maria's student and her coach (S5-03), and Maria shares her full diary with Anna.
        q.upsertContact(anna.deviceId, "student", "Anna", anna.signPublic, anna.boxPublic, "full", 0, "active", now, now, 0, null, null, "i1")
        q.upsertContact(anna.deviceId, "coach", "Anna", anna.signPublic, anna.boxPublic, "totals", 0, "stopped", now, now, 0, null, null, "i2")
        q.setCoachLevel("full", 123, anna.deviceId, "student")
        q.setCoachLevel("totals", 456, anna.deviceId, "coach")
        // What Anna shared as a coach is not in the backup, like a student's days.
        q.upsertStudentDay(anna.deviceId, "coach", "2026-12-01", 1450.0, null, null, null, 0, 3, 0, 1, 1)

        val json = core.backup.exportJson()
        assertTrue(BackupFormat.VERSION >= 5, "two rows for one phone: an older app must refuse the file")
        assertTrue(!json.contains("1450.0"))

        val other = testCore(MutableClock())
        other.backup.restore(other.backup.read(json))
        val rows = other.p2.sync.connections(anna.deviceId)
        assertEquals(listOf(ContactRole.COACH, ContactRole.STUDENT), rows.map { it.role })
        val asStudent = rows.single { it.role == ContactRole.STUDENT }
        assertEquals(com.nutritrack.shared.p2.envelope.AccessLevel.FULL, asStudent.level)
        assertEquals(com.nutritrack.shared.p2.envelope.AccessLevel.FULL, asStudent.coachLevel)
        assertEquals("i1", asStudent.inviteId)
        val asCoach = rows.single { it.role == ContactRole.COACH }
        assertEquals(ContactState.STOPPED, asCoach.state)
        assertEquals(com.nutritrack.shared.p2.envelope.AccessLevel.TOTALS, asCoach.coachLevel)
        assertEquals(456, asCoach.coachLevelSent)
        assertTrue(other.p2.days.days(anna.deviceId, ContactRole.COACH).isEmpty())
        // A second backup of the restored phone is the same file.
        assertEquals(contacts(json), contacts(other.backup.exportJson()))
    }

    @Test
    fun aBackupOfBeforeRestoresWithNothingOfTheCoachsDiaryShared() = runTest {
        val core = testCore(clock)
        core.p2.identity.create("Maria", coachMode = true)
        val now = clock.now().toEpochMilliseconds()
        val anna = KeyDerivationFixture.student()
        core.database.p2Queries.upsertContact(anna.deviceId, "student", "Anna", anna.signPublic, anna.boxPublic, "full", 0, "active", now, now, 0, null, null, null)
        // As format 4 wrote it: no coach_level in a contact.
        val old = core.backup.exportJson()
            .replace("\"format_version\":${BackupFormat.VERSION}", "\"format_version\":4")
            .replace(Regex(",\"coach_level\":\"[a-z_]+\",\"coach_level_sent\":\\d+"), "")
            .replace(Regex(",\"can_edit\":\\d"), "")
        assertTrue(old.contains("\"format_version\":4") && !old.contains("coach_level"))

        val other = testCore(MutableClock())
        val file = other.backup.read(old)
        assertEquals(4, file.preview.formatVersion)
        other.backup.restore(file)
        val restored = other.p2.sync.connections(anna.deviceId).single()
        assertEquals(ContactRole.STUDENT, restored.role)
        assertEquals(com.nutritrack.shared.p2.envelope.AccessLevel.PLANS_ONLY, restored.coachLevel)
    }

    @Test
    fun thePermissionToEditAndWhoAddedAnEntryComeBack() = runTest {
        val core = testCore(clock)
        core.p2.identity.create("Anna", coachMode = false)
        val q = core.database.p2Queries
        val now = clock.now().toEpochMilliseconds()
        val maria = KeyDerivationFixture.student()
        q.upsertContact(maria.deviceId, "coach", "Maria", maria.signPublic, maria.boxPublic, "full", 0, "active", now, now, 0, null, null, "i1")
        q.setCanEdit(1, maria.deviceId, "coach")
        // An entry Maria added, and what her changes did (the banner's memory, which is not in a backup).
        val entry = com.nutritrack.shared.diary.model.NewEntry(
            com.nutritrack.shared.diary.model.Meal.LUNCH, null, null, null, "Soup", 300.0,
            com.nutritrack.shared.food.model.Nutrients(200.0, null, null, null), "user", author = maria.deviceId, addedBy = maria.deviceId,
        )
        val today = core.diary.today()
        core.diary.logEntry(entry, today)
        q.insertEditApplied(maria.deviceId, "b1", "add", "u1", today.toString(), null, now)
        assertEquals(6, BackupFormat.VERSION, "an older app would drop the permission and who added what")

        val json = core.backup.exportJson()
        val other = testCore(MutableClock())
        other.database.p2Queries.insertEditApplied("x", "b0", "add", "u0", today.toString(), null, now)
        other.backup.restore(other.backup.read(json))
        assertTrue(other.p2.sharing.coach()!!.mayEdit)
        val restored = other.diary.day(today).single()
        assertEquals(maria.deviceId, restored.addedBy)
        assertEquals(maria.deviceId, restored.author)
        assertTrue(other.p2.edits.banners(today).isEmpty(), "a restore starts without banners")

        // A file of before (format 5): no permission in it, so there is none.
        val old = json.replace("\"format_version\":6", "\"format_version\":5").replace(Regex(",\"can_edit\":\\d"), "").replace(Regex(",\"added_by\":\"[^\"]+\""), "")
        assertTrue(!old.contains("can_edit") && !old.contains("added_by"))
        val third = testCore(MutableClock())
        third.backup.restore(third.backup.read(old))
        assertTrue(!third.p2.sharing.coach()!!.canEdit)
        assertEquals(null, third.diary.day(today).single().addedBy)

        // The permission never comes back wider than the level: a file that says "totals" and "can edit" restores without it.
        val odd = json.replace("\"level\":\"full\"", "\"level\":\"totals\"")
        val fourth = testCore(MutableClock())
        fourth.backup.restore(fourth.backup.read(odd))
        assertTrue(!fourth.p2.sharing.coach()!!.canEdit)
    }

    private fun contacts(json: String): String =
        kotlinx.serialization.json.Json.parseToJsonElement(json).let { root ->
            (root as kotlinx.serialization.json.JsonObject).getValue("data").let { (it as kotlinx.serialization.json.JsonObject).getValue("p2") }
                .let { (it as kotlinx.serialization.json.JsonObject).getValue("contacts").toString() }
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
