package com.nutritrack.shared.p2

import com.nutritrack.shared.db.NutriDatabase
import com.nutritrack.shared.db.P2_student_day
import com.nutritrack.shared.db.P2_student_item
import com.nutritrack.shared.diary.DiaryService
import com.nutritrack.shared.p2.envelope.AccessChangeBody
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
import kotlinx.datetime.plus
import kotlin.time.Clock

/**
 * `day_sync` (§4, UX 3.9): a phone sends a contact the days of its own diary that the contact may see, and the other
 * phone keeps them apart from its own diary. A student's days go to its coach at the level the student chose; since
 * S5-03 a coach's own days go to each student the coach shares them with, at the level the coach chose for that
 * student ([Contact.coachLevel]). Two phones that are coach and student of each other do both, in both directions.
 *
 * Sending side: before each poll the last [SharedDays.DAYS_BACK] days are built at the contact's level and compared
 * with what was last sent to it (`p2_day_sent`); changed days go, a day emptied since goes as an empty day. With
 * nothing recorded for the contact (new connection, access change, share again, restore) the sync is complete:
 * every day in the window, and the other phone replaces what it had.
 *
 * A coach who may edit the student's diary (S5-03 part 4) gets more: every entry with its name ([SyncedItem.id]),
 * so that a change finds it, and the days ahead that have entries (up to [DiaryService.MAX_DAYS] days), so that
 * the coach sees what a template wrote there and what "replace" would remove.
 */
class P2Days internal constructor(
    private val db: NutriDatabase,
    private val sync: P2Sync,
    private val diary: DiaryService,
    private val clock: Clock,
) {
    private val q get() = db.p2Queries

    // sending ------------------------------------------------------------------------------------------------------

    /** Queues the days that changed since the last sync, for every contact this phone shares its diary with. */
    internal suspend fun queueChanged() {
        val keys = sync.keys() ?: return
        queueChanged(keys)
    }

    private fun queueChanged(keys: P2Keys) {
        q.clearDaysSentOfNobody()
        val today = diary.today()
        val from = today.minus(DatePeriod(days = SharedDays.DAYS_BACK - 1))
        // Built once for each level, however many students get it.
        val built = HashMap<Pair<AccessLevel, Boolean>, Map<String, SyncedDay>>()
        for (contact in sync.contacts()) {
            val level = sharedWith(contact)
            if (level == AccessLevel.PLANS_ONLY) continue
            // A coach who may edit: the entries by name, and the days ahead.
            val editable = contact.role == ContactRole.COACH && contact.mayEdit
            val days = built.getOrPut(level to editable) {
                val to = if (editable) today.plus(DatePeriod(days = DiaryService.MAX_DAYS)) else today
                SharedDays.build(diary, level, from, to, ids = editable).associateBy { it.date }
            }
            queueFor(keys, contact, level, days, from, today)
        }
    }

    /**
     * A coach's change was applied to these days (S5-03 part 4): they go to that coach again with the next sync,
     * whatever they look like now, so that its phone knows the day it holds is the day after the change. Nothing
     * to do while a complete sync is due anyway.
     */
    internal fun sendAgain(coach: Contact, dates: Collection<String>) {
        val to = coach.role.wire
        if (dates.isEmpty() || q.daysSent(coach.deviceId, to).executeAsList().isEmpty()) return
        val now = clock.now().toEpochMilliseconds()
        dates.forEach { q.upsertDaySent(coach.deviceId, to, it, CHANGED, now) }
    }

    /** [queueChanged] from inside a message handler: what it queues goes out in the same poll, after the reply. */
    internal fun queueChangedIn(message: Incoming) = queueChanged(message.keys)

    /**
     * What [contact] gets of this phone's diary now. The coach: what the student chose, while sharing is on. A
     * student: what the coach chose for it, while the connection is there (a student who stopped sharing its own
     * diary still has its coach).
     */
    private fun sharedWith(contact: Contact): AccessLevel = when (contact.role) {
        ContactRole.COACH -> if (contact.state == ContactState.ACTIVE) contact.level else AccessLevel.PLANS_ONLY
        ContactRole.STUDENT -> if (contact.reachable) contact.coachLevel else AccessLevel.PLANS_ONLY
    }

    private fun queueFor(keys: P2Keys, contact: Contact, level: AccessLevel, built: Map<String, SyncedDay>, from: LocalDate, today: LocalDate) {
        val to = contact.role.wire
        val sent = q.daysSent(contact.deviceId, to).executeAsList().associate { it.local_date to it.digest }
        val complete = sent.isEmpty()
        val days = ArrayList<Pair<SyncedDay, String>>()
        fun consider(key: String) {
            val day = built[key] ?: SyncedDay(key)
            val digest = digest(day)
            val before = sent[key]
            // Unchanged; or empty and never sent (in a complete sync an empty day is recorded, not sent).
            if (digest != before && !(before == null && day.entries == 0)) days.add(day to digest)
        }
        var date = today
        while (date >= from) {
            consider(date.toString())
            date = date.minus(DatePeriod(days = 1))
        }
        // The days ahead (only a coach who may edit gets them): the ones with entries, and the ones sent before,
        // which go as empty days when they are empty now or the coach may not edit any more.
        val todayKey = today.toString()
        (built.keys + sent.keys).filter { it > todayKey }.distinct().sortedDescending().forEach(::consider)
        // Nothing to send. A complete sync without days is only recorded: wherever one starts (a new connection, an
        // access change, sharing again) the other phone has already deleted what is above the level.
        if (days.isNotEmpty()) {
            val parts = split(days.map { it.first })
            val syncId = randomUuid()
            parts.forEachIndexed { i, part ->
                // A coach's own days say so; a student's days go as they always did.
                val role = if (contact.role == ContactRole.STUDENT) ContactRole.COACH.wire else null
                val body = DaySyncBody(level.wire, complete, syncId, part = i + 1, parts = parts.size, days = part, role = role)
                sync.enqueue(keys, contact, MessageType.DAY_SYNC, Envelopes.JSON.encodeToJsonElement(DaySyncBody.serializer(), body).jsonObject)
            }
        } else if (!complete) {
            return
        }
        val now = clock.now().toEpochMilliseconds()
        db.transaction {
            q.pruneDaysSent(contact.deviceId, to, from.toString())
            days.forEach { (day, digest) -> q.upsertDaySent(contact.deviceId, to, day.date, digest, now) }
            if (complete) {
                // Days that are empty now count as sent, so the next sync is not complete again.
                var d = today
                while (d >= from) {
                    val key = d.toString()
                    if (built[key] == null) q.upsertDaySent(contact.deviceId, to, key, digest(SyncedDay(key)), now)
                    d = d.minus(DatePeriod(days = 1))
                }
            }
        }
    }

    // receiving ----------------------------------------------------------------------------------------------------

    /**
     * The days a contact sent, newest first. [role] is the contact's: a student's diary on its coach's phone (the
     * default), the coach's own diary on a student's phone.
     */
    fun days(deviceId: String, role: ContactRole = ContactRole.STUDENT): List<P2_student_day> = q.studentDays(deviceId, role.wire).executeAsList()

    /** One day of a contact with its entries (entries only with the full diary), or null if nothing came for it. */
    fun day(deviceId: String, date: LocalDate, role: ContactRole = ContactRole.STUDENT): SyncedDay? =
        q.studentDay(deviceId, role.wire, date.toString()).executeAsOneOrNull()?.let { synced(it) }

    /** The days that came for [from]..[to], oldest first (days without entries are not there). */
    fun days(deviceId: String, from: LocalDate, to: LocalDate, role: ContactRole = ContactRole.STUDENT): List<SyncedDay> =
        q.studentDaysBetween(deviceId, role.wire, from.toString(), to.toString()).executeAsList().map { synced(it) }

    private fun synced(row: P2_student_day): SyncedDay {
        val items = if (row.has_items == 1L) q.studentItems(row.device_id, row.role, row.local_date).executeAsList().map { it.toItem() } else null
        return SyncedDay(row.local_date, row.kcal, row.protein, row.fat, row.carbs, row.incomplete == 1L, row.entries.toInt(), items)
    }

    /** The last day with entries, if any came. */
    fun lastDayWithEntries(deviceId: String, role: ContactRole = ContactRole.STUDENT): LocalDate? =
        q.lastStudentDayWithEntries(deviceId, role.wire, diary.today().toString()).executeAsOneOrNull()?.last_date
            ?.let { runCatching { LocalDate.parse(it) }.getOrNull() }

    /** When a day from this contact last arrived (epoch ms). */
    fun lastUpdate(deviceId: String, role: ContactRole = ContactRole.STUDENT): Long? =
        q.lastStudentUpdate(deviceId, role.wire).executeAsOneOrNull()?.last_update

    internal fun register() {
        sync.register(MessageType.DAY_SYNC) { onDaySync(it) }
    }

    /**
     * The other phone restored with the phrase and lost the days it had of this one (they are not in its backup):
     * forget what was sent, so the days go again as a complete sync, in this same poll. From the coach: the
     * student's days. From a student (S5-03): the coach's own days, after the level again, which the restored
     * phone may have as it was when its backup was made.
     */
    internal fun onResyncRequest(m: Incoming) {
        val contact = m.contact ?: return
        when (contact.role) {
            ContactRole.COACH -> {
                if (contact.state != ContactState.ACTIVE) return
                // What the coach may see and do, again: its phone has it as it was when its backup was made.
                val body = AccessChangeBody(contact.level.wire, contact.recipes, edit = contact.mayEdit)
                sync.reply(m, contact, MessageType.ACCESS_CHANGE, AccessChangeBody.serializer(), body)
            }
            ContactRole.STUDENT -> {
                if (!contact.reachable) return
                val body = AccessChangeBody(contact.coachLevel.wire, role = ContactRole.COACH.wire)
                sync.reply(m, contact, MessageType.ACCESS_CHANGE, AccessChangeBody.serializer(), body)
            }
        }
        q.clearDaysSent(contact.deviceId, contact.role.wire)
        queueChanged(m.keys)
    }

    private fun onDaySync(m: Incoming) {
        val from = m.contact ?: return
        // The level the days may have here, and since when: days sent before the last change of it are not at it.
        val allowed = when (from.role) {
            // A student's days: what the student shares, while it shares.
            ContactRole.STUDENT -> from.level.takeIf { from.state == ContactState.ACTIVE && m.plain.sent >= from.stateSent }
            // The coach's own days: what the coach said it shares with this phone.
            ContactRole.COACH -> from.coachLevel.takeIf { from.reachable && m.plain.sent >= from.coachLevelSent }
        } ?: return
        val body = runCatching { m.body(DaySyncBody.serializer()) }.getOrNull() ?: return
        val sentLevel = AccessLevel.entries.firstOrNull { it.wire == body.level } ?: return
        val level = minOf(sentLevel, allowed)
        if (level == AccessLevel.PLANS_ONLY) return
        val now = clock.now().toEpochMilliseconds()
        val id = from.deviceId
        val role = from.role.wire
        // Only a student's entries have names here, and only while this coach may edit them.
        val named = from.role == ContactRole.STUDENT && from.mayEdit
        db.transaction {
            if (body.complete && body.part == 1) {
                q.deleteStudentItems(id, role)
                q.deleteStudentDays(id, role)
                // Everything the student applied of this coach's changes is in the days that come now.
                if (from.role == ContactRole.STUDENT) q.deleteEditsApplied(id)
            }
            for (day in body.days) {
                val date = runCatching { LocalDate.parse(day.date) }.getOrNull()?.toString() ?: continue
                q.deleteStudentItemsOfDay(id, role, date)
                // The day as it is after what the student's phone applied of this coach's changes (§4.4).
                if (from.role == ContactRole.STUDENT) q.deleteEditsAppliedOfDay(id, date)
                if (day.entries <= 0) {
                    q.deleteStudentDay(id, role, date)
                    continue
                }
                val items = day.items?.takeIf { level == AccessLevel.FULL }
                q.upsertStudentDay(
                    id, role, date, day.kcal, day.protein, day.fat, day.carbs, if (day.incomplete) 1L else 0L,
                    day.entries.toLong(), if (items != null) 1L else 0L, m.plain.sent, now,
                )
                items?.forEachIndexed { seq, it ->
                    q.insertStudentItem(
                        id, role, date, seq.toLong(), it.meal.take(MAX_TEXT), it.name.take(MAX_TEXT), it.grams, it.kcal,
                        it.protein, it.fat, it.carbs, it.loggedAt, it.id?.takeIf { uid -> named && P2Edits.isUuid(uid) },
                    )
                }
            }
        }
    }

    private fun P2_student_item.toItem() = SyncedItem(meal, name, grams, kcal, protein, fat, carbs, logged_at, entry_uid)

    companion object {
        /** A day_sync message stays well below the 256 KiB envelope cap. */
        internal const val PART_BYTES = 160 * 1024
        private const val MAX_TEXT = 200

        /** In `p2_day_sent`, in place of a digest: the day goes again whatever it holds ([sendAgain]). */
        private const val CHANGED = "changed"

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
