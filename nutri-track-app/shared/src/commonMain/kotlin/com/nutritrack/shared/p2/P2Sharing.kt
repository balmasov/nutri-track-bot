package com.nutritrack.shared.p2

import com.nutritrack.shared.db.NutriDatabase
import com.nutritrack.shared.p2.envelope.AccessChangeBody
import com.nutritrack.shared.p2.envelope.AccessLevel
import com.nutritrack.shared.p2.envelope.MessageType
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.plus
import kotlinx.serialization.json.JsonObject
import kotlin.time.Clock

/**
 * The connection between a student and the coach after the invite (§4, UX 3.11 "Coach and sharing"): the student
 * changes what the coach sees, stops sharing or leaves; the coach removes a student. Each side applies the other's
 * message here. State messages apply in the order they were sent (`state_sent`), whatever order they arrive in.
 */
class P2Sharing internal constructor(
    private val db: NutriDatabase,
    private val sync: P2Sync,
    private val clock: Clock,
    /** Today in the user's diary, on this phone. */
    private val today: () -> LocalDate,
) {
    private val q get() = db.p2Queries

    /** The coach of this phone (a student's view), including one that ended the connection. */
    fun coach(): Contact? = sync.contacts().firstOrNull { it.role == ContactRole.COACH }

    /**
     * The student changes the level. A narrower level is applied here at once (nothing above it is sent again) and
     * the coach's app deletes what is above it when the message arrives. Queued: works in offline-only mode too and
     * goes out when the relay is reachable.
     *
     * [edit]: "Can edit my diary" (S5-03 part 4). It needs the full diary: with any other level it is off. Turning
     * it off counts here at once: a change the coach sent before is not applied when it arrives.
     */
    suspend fun changeAccess(level: AccessLevel, recipes: Boolean, edit: Boolean = false): Boolean {
        val coach = coach()?.takeIf { it.reachable } ?: return false
        val now = clock.now().toEpochMilliseconds()
        val canEdit = edit && level == AccessLevel.FULL
        db.transaction {
            q.setContactLevel(level.wire, if (recipes) 1L else 0L, ContactState.ACTIVE.wire, now, now, coach.deviceId, COACH)
            q.setCanEdit(if (canEdit) 1L else 0L, coach.deviceId, COACH)
            // Everything goes again at the new level (a complete day sync, after this message).
            q.clearDaysSent(coach.deviceId, COACH)
        }
        sync.enqueue(coach, MessageType.ACCESS_CHANGE, AccessChangeBody.serializer(), AccessChangeBody(level.wire, recipes, edit = canEdit))
        sync.poll()
        return true
    }

    /** "Stop sharing": the coach deletes the student's days; plans still arrive (UX 6.4). */
    suspend fun stopSharing(): Boolean {
        val coach = coach()?.takeIf { it.reachable } ?: return false
        val now = clock.now().toEpochMilliseconds()
        db.transaction {
            q.setContactLevel(AccessLevel.PLANS_ONLY.wire, 0L, ContactState.STOPPED.wire, now, now, coach.deviceId, COACH)
            q.setCanEdit(0L, coach.deviceId, COACH)
            q.clearDaysSent(coach.deviceId, COACH)
        }
        sync.enqueue(coach, MessageType.STOP_SHARING, JsonObject(emptyMap()))
        sync.poll()
        return true
    }

    /**
     * The coach removes a student: `remove_student`, then the row, the student's days and the plans made for this
     * student are gone here (templates stay).
     */
    suspend fun removeStudent(deviceId: String): Boolean {
        val student = sync.contact(deviceId, ContactRole.STUDENT) ?: return false
        if (student.reachable) sync.enqueue(student, MessageType.REMOVE_STUDENT, JsonObject(emptyMap()))
        db.transaction {
            q.deleteStudentItems(deviceId, STUDENT)
            q.deleteStudentDays(deviceId, STUDENT)
            q.deleteCoachPlansOf(deviceId)
            q.deleteOrphanPlanVersions()
            q.deleteContact(deviceId, STUDENT)
        }
        sync.poll()
        return true
    }

    /**
     * The coach chooses what a student sees of the coach's own diary (S5-03): nothing ([AccessLevel.PLANS_ONLY],
     * as every connection starts), the day's totals, or the full diary. The student's phone is told first
     * (`access_change` with the coach's role) and deletes what is above a narrower level; then the days go, as a
     * complete sync at the new level. Queued: works in offline-only mode too.
     */
    suspend fun shareWithStudent(deviceId: String, level: AccessLevel): Boolean {
        val student = sync.contact(deviceId, ContactRole.STUDENT)?.takeIf { it.reachable } ?: return false
        if (student.coachLevel == level) return true
        val now = clock.now().toEpochMilliseconds()
        db.transaction {
            q.setCoachLevel(level.wire, now, deviceId, STUDENT)
            q.clearDaysSent(deviceId, STUDENT)
        }
        sync.enqueue(student, MessageType.ACCESS_CHANGE, AccessChangeBody.serializer(), AccessChangeBody(level.wire, role = COACH))
        sync.poll()
        return true
    }

    // handlers -----------------------------------------------------------------------------------------------------

    internal fun register() {
        sync.register(MessageType.ACCESS_CHANGE) { onAccessChange(it) }
        sync.register(MessageType.STOP_SHARING) { onStudentState(it, ContactState.STOPPED) }
        sync.register(MessageType.LEAVE_COACH) { onStudentState(it, ContactState.LEFT) }
        sync.register(MessageType.REMOVE_STUDENT) { onRemoved(it) }
    }

    /** A message about a contact's state that is older than the last one applied is ignored. */
    private fun stale(contact: Contact, message: Incoming) = message.plain.sent < contact.stateSent

    private fun onAccessChange(message: Incoming) {
        val from = message.contact?.takeIf { it.state != ContactState.GONE } ?: return
        // From the coach: what it shares of its own diary. From a student: what the coach sees of the student's.
        if (from.role == ContactRole.COACH) return onCoachShares(message, from)
        val student = from
        if (stale(student, message)) return
        val body = message.body(AccessChangeBody.serializer())
        val level = AccessLevel.of(body.level)
        val now = clock.now().toEpochMilliseconds()
        val canEdit = body.edit && level == AccessLevel.FULL
        db.transaction {
            deleteAbove(level, student)
            q.setContactLevel(level.wire, if (body.recipes) 1L else 0L, ContactState.ACTIVE.wire, now, message.plain.sent, student.deviceId, STUDENT)
            q.setCanEdit(if (canEdit) 1L else 0L, student.deviceId, STUDENT)
            // The days ahead came only for editing: when that ends, they go.
            if (student.canEdit && !canEdit) deleteDaysAhead(student)
        }
    }

    /**
     * A coach who may edit also gets the student's days ahead (to see what was planned there). Without the
     * permission they are not sent any more, so what this phone holds of them goes. A day of slack for the two
     * phones' calendars.
     */
    private fun deleteDaysAhead(student: Contact) {
        val after = today().plus(1, DateTimeUnit.DAY).toString()
        q.deleteStudentItemsAfter(student.deviceId, STUDENT, after)
        q.deleteStudentDaysAfter(student.deviceId, STUDENT, after)
    }

    /** The student's phone: the coach changed what it shares of its own diary. What is above the level goes at once. */
    private fun onCoachShares(message: Incoming, coach: Contact) {
        if (message.plain.sent < coach.coachLevelSent) return
        val level = AccessLevel.of(message.body(AccessChangeBody.serializer()).level)
        db.transaction {
            deleteAbove(level, coach)
            q.setCoachLevel(level.wire, message.plain.sent, coach.deviceId, COACH)
        }
    }

    /** Deletes what this phone holds of [contact]'s days above [level]. */
    private fun deleteAbove(level: AccessLevel, contact: Contact) {
        val role = contact.role.wire
        when (level) {
            AccessLevel.PLANS_ONLY -> {
                q.deleteStudentItems(contact.deviceId, role)
                q.deleteStudentDays(contact.deviceId, role)
            }
            AccessLevel.TOTALS -> {
                q.deleteStudentItems(contact.deviceId, role)
                q.clearStudentItemFlags(contact.deviceId, role)
            }
            AccessLevel.FULL -> Unit
        }
    }

    private fun onStudentState(message: Incoming, state: ContactState) {
        val student = message.contact?.takeIf { it.role == ContactRole.STUDENT && it.state != ContactState.GONE } ?: return
        if (stale(student, message)) return
        val now = clock.now().toEpochMilliseconds()
        db.transaction {
            q.deleteStudentItems(student.deviceId, STUDENT)
            q.deleteStudentDays(student.deviceId, STUDENT)
            q.setContactLevel(AccessLevel.PLANS_ONLY.wire, 0L, state.wire, now, message.plain.sent, student.deviceId, STUDENT)
            q.setCanEdit(0L, student.deviceId, STUDENT)
            // A student who left gets nothing of the coach's diary any more, also if it comes back later.
            if (state == ContactState.LEFT) {
                q.setCoachLevel(AccessLevel.PLANS_ONLY.wire, now, student.deviceId, STUDENT)
                q.clearDaysSent(student.deviceId, STUDENT)
            }
        }
    }

    /**
     * The coach removed this student: the coach row stays, marked gone, so the screen can say so; nothing is sent.
     * What the coach shared of its own diary goes. If the same phone is also this phone's student, that connection
     * and what waits for it stay.
     */
    private fun onRemoved(message: Incoming) {
        val coach = message.contact?.takeIf { it.role == ContactRole.COACH } ?: return
        if (stale(coach, message)) return
        db.transaction {
            q.deleteOutboxOfRole(coach.deviceId, COACH)
            q.deleteStudentItems(coach.deviceId, COACH)
            q.deleteStudentDays(coach.deviceId, COACH)
            q.setCoachLevel(AccessLevel.PLANS_ONLY.wire, message.plain.sent, coach.deviceId, COACH)
            q.setCanEdit(0L, coach.deviceId, COACH)
            q.setContactState(ContactState.GONE.wire, clock.now().toEpochMilliseconds(), message.plain.sent, coach.deviceId, COACH)
        }
    }

    private companion object {
        val STUDENT = ContactRole.STUDENT.wire
        val COACH = ContactRole.COACH.wire
    }
}
