package com.nutritrack.shared.p2

import com.nutritrack.shared.db.NutriDatabase
import com.nutritrack.shared.db.P2_student_day
import com.nutritrack.shared.db.P2_student_item
import com.nutritrack.shared.diary.DiaryService
import com.nutritrack.shared.p2.envelope.AccessLevel
import com.nutritrack.shared.p2.envelope.DaySyncBody
import com.nutritrack.shared.p2.envelope.Envelopes
import com.nutritrack.shared.p2.envelope.MessageType
import com.nutritrack.shared.p2.envelope.SyncedDay
import com.nutritrack.shared.p2.envelope.SyncedItem
import com.nutritrack.shared.p2.identity.P2Keys
import kotlinx.serialization.json.jsonObject
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.minus
import kotlin.time.Clock

/**
 * `day_sync` (§4, UX 3.9): the student's phone sends the days its coach may see; the coach's phone keeps them apart
 * from its own diary.
 *
 * Student side: before each poll the last [SharedDays.DAYS_BACK] days are built at the current level and compared
 * with what was last sent (`p2_day_sent`); changed days go, a day emptied since goes as an empty day. With nothing
 * recorded for the coach (new connection, access change, share again, restore) the sync is complete: every day in
 * the window, and the coach replaces what it had.
 */
class P2Days internal constructor(
    private val db: NutriDatabase,
    private val sync: P2Sync,
    private val diary: DiaryService,
    private val clock: Clock,
) {
    private val q get() = db.p2Queries

    // student ------------------------------------------------------------------------------------------------------

    /** Queues the days that changed since the last sync, if this phone shares a diary with a coach. */
    internal suspend fun queueChanged() {
        val keys = sync.keys() ?: return
        queueChanged(keys)
    }

    private fun queueChanged(keys: P2Keys) {
        val coach = sync.contacts().firstOrNull { it.role == ContactRole.COACH }
        if (coach == null) {
            q.clearAllDaysSent()
            return
        }
        q.clearDaysSentExcept(coach.deviceId)
        if (coach.state != ContactState.ACTIVE || coach.level == AccessLevel.PLANS_ONLY) return
        val today = diary.today()
        val from = today.minus(DatePeriod(days = SharedDays.DAYS_BACK - 1))
        val built = SharedDays.build(diary, coach.level, from, today).associateBy { it.date }
        val sent = q.daysSent(coach.deviceId).executeAsList().associate { it.local_date to it.digest }
        val complete = sent.isEmpty()
        val days = ArrayList<Pair<SyncedDay, String>>()
        var date = today
        while (date >= from) {
            val key = date.toString()
            val day = built[key] ?: SyncedDay(key)
            val digest = digest(day)
            val before = sent[key]
            // Unchanged; or empty and never sent (in a complete sync an empty day is recorded, not sent).
            if (digest != before && !(before == null && day.entries == 0)) days.add(day to digest)
            date = date.minus(DatePeriod(days = 1))
        }
        // Nothing to send. A complete sync without days is only recorded: wherever one starts (a new connection, an
        // access change, sharing again) the coach's phone has already deleted what is above the level.
        if (days.isNotEmpty()) {
            val parts = split(days.map { it.first })
            val syncId = randomUuid()
            parts.forEachIndexed { i, part ->
                val body = DaySyncBody(coach.level.wire, complete, syncId, part = i + 1, parts = parts.size, days = part)
                sync.enqueue(keys, coach, MessageType.DAY_SYNC, Envelopes.JSON.encodeToJsonElement(DaySyncBody.serializer(), body).jsonObject)
            }
        } else if (!complete) {
            return
        }
        val now = clock.now().toEpochMilliseconds()
        db.transaction {
            q.pruneDaysSent(coach.deviceId, from.toString())
            days.forEach { (day, digest) -> q.upsertDaySent(coach.deviceId, day.date, digest, now) }
            if (complete) {
                // Days that are empty now count as sent, so the next sync is not complete again.
                var d = today
                while (d >= from) {
                    val key = d.toString()
                    if (built[key] == null) q.upsertDaySent(coach.deviceId, key, digest(SyncedDay(key)), now)
                    d = d.minus(DatePeriod(days = 1))
                }
            }
        }
    }

    // coach --------------------------------------------------------------------------------------------------------

    /** The days a student sent, newest first. */
    fun days(deviceId: String): List<P2_student_day> = q.studentDays(deviceId).executeAsList()

    /** One day of a student with its entries (entries only with full access), or null if nothing came for it. */
    fun day(deviceId: String, date: LocalDate): SyncedDay? {
        val row = q.studentDay(deviceId, date.toString()).executeAsOneOrNull() ?: return null
        val items = if (row.has_items == 1L) q.studentItems(deviceId, date.toString()).executeAsList().map { it.toItem() } else null
        return SyncedDay(row.local_date, row.kcal, row.protein, row.fat, row.carbs, row.incomplete == 1L, row.entries.toInt(), items)
    }

    /** The last day with entries, if any came. */
    fun lastDayWithEntries(deviceId: String): LocalDate? =
        q.lastStudentDayWithEntries(deviceId).executeAsOneOrNull()?.last_date?.let { runCatching { LocalDate.parse(it) }.getOrNull() }

    /** When a day from this student last arrived (epoch ms). */
    fun lastUpdate(deviceId: String): Long? = q.lastStudentUpdate(deviceId).executeAsOneOrNull()?.last_update

    internal fun register() {
        sync.register(MessageType.DAY_SYNC) { onDaySync(it) }
    }

    /**
     * Student: the coach restored its phone with the phrase and lost the days it had (they are not in its backup):
     * forget what was sent, so the days go again as a complete sync, in this same poll.
     */
    internal fun onResyncRequest(m: Incoming) {
        val coach = m.contact?.takeIf { it.role == ContactRole.COACH && it.state == ContactState.ACTIVE } ?: return
        q.clearDaysSent(coach.deviceId)
        queueChanged(m.keys)
    }

    private fun onDaySync(m: Incoming) {
        val student = m.contact?.takeIf { it.role == ContactRole.STUDENT && it.state == ContactState.ACTIVE } ?: return
        // Days sent before the last access or state change are not at the current level.
        if (m.plain.sent < student.stateSent) return
        val body = runCatching { m.body(DaySyncBody.serializer()) }.getOrNull() ?: return
        val sentLevel = AccessLevel.entries.firstOrNull { it.wire == body.level } ?: return
        val level = minOf(sentLevel, student.level)
        if (level == AccessLevel.PLANS_ONLY) return
        val now = clock.now().toEpochMilliseconds()
        val id = student.deviceId
        db.transaction {
            if (body.complete && body.part == 1) {
                q.deleteStudentItems(id)
                q.deleteStudentDays(id)
            }
            for (day in body.days) {
                val date = runCatching { LocalDate.parse(day.date) }.getOrNull()?.toString() ?: continue
                q.deleteStudentItemsOfDay(id, date)
                if (day.entries <= 0) {
                    q.deleteStudentDay(id, date)
                    continue
                }
                val items = day.items?.takeIf { level == AccessLevel.FULL }
                q.upsertStudentDay(
                    id, date, day.kcal, day.protein, day.fat, day.carbs, if (day.incomplete) 1L else 0L,
                    day.entries.toLong(), if (items != null) 1L else 0L, m.plain.sent, now,
                )
                items?.forEachIndexed { seq, it ->
                    q.insertStudentItem(
                        id, date, seq.toLong(), it.meal.take(MAX_TEXT), it.name.take(MAX_TEXT), it.grams, it.kcal,
                        it.protein, it.fat, it.carbs, it.loggedAt,
                    )
                }
            }
        }
    }

    private fun P2_student_item.toItem() = SyncedItem(meal, name, grams, kcal, protein, fat, carbs, logged_at)

    companion object {
        /** A day_sync message stays well below the 256 KiB envelope cap. */
        internal const val PART_BYTES = 160 * 1024
        private const val MAX_TEXT = 200

        internal fun digest(day: SyncedDay): String =
            B64.encode(Sodium.blake2b(Envelopes.JSON.encodeToString(SyncedDay.serializer(), day).encodeToByteArray(), 16))

        /** Days in parts of at most [PART_BYTES] of JSON (a single bigger day is a part of its own). */
        internal fun split(days: List<SyncedDay>): List<List<SyncedDay>> {
            if (days.isEmpty()) return listOf(emptyList())
            val parts = ArrayList<List<SyncedDay>>()
            var current = ArrayList<SyncedDay>()
            var size = 0
            for (day in days) {
                val bytes = Envelopes.JSON.encodeToString(SyncedDay.serializer(), day).length
                if (current.isNotEmpty() && size + bytes > PART_BYTES) {
                    parts.add(current)
                    current = ArrayList()
                    size = 0
                }
                current.add(day)
                size += bytes
            }
            parts.add(current)
            return parts
        }
    }
}
