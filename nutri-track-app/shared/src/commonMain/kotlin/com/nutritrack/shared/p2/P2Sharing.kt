package com.nutritrack.shared.p2

import com.nutritrack.shared.db.NutriDatabase
import com.nutritrack.shared.p2.envelope.AccessChangeBody
import com.nutritrack.shared.p2.envelope.AccessLevel
import com.nutritrack.shared.p2.envelope.MessageType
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
) {
    private val q get() = db.p2Queries

    /** The coach of this phone (a student's view), including one that ended the connection. */
    fun coach(): Contact? = sync.contacts().firstOrNull { it.role == ContactRole.COACH }

    /**
     * The student changes the level. A narrower level is applied here at once (nothing above it is sent again) and
     * the coach's app deletes what is above it when the message arrives. Queued: works in offline-only mode too and
     * goes out when the relay is reachable.
     */
    suspend fun changeAccess(level: AccessLevel, recipes: Boolean): Boolean {
        val coach = coach()?.takeIf { it.reachable } ?: return false
        val now = clock.now().toEpochMilliseconds()
        db.transaction {
            q.setContactLevel(level.wire, if (recipes) 1L else 0L, ContactState.ACTIVE.wire, now, now, coach.deviceId)
            // Everything goes again at the new level (a complete day sync, after this message).
            q.clearDaysSent(coach.deviceId)
        }
        sync.enqueue(coach, MessageType.ACCESS_CHANGE, AccessChangeBody.serializer(), AccessChangeBody(level.wire, recipes))
        sync.poll()
        return true
    }

    /** "Stop sharing": the coach deletes the student's days; plans still arrive (UX 6.4). */
    suspend fun stopSharing(): Boolean {
        val coach = coach()?.takeIf { it.reachable } ?: return false
        val now = clock.now().toEpochMilliseconds()
        db.transaction {
            q.setContactLevel(AccessLevel.PLANS_ONLY.wire, 0L, ContactState.STOPPED.wire, now, now, coach.deviceId)
            q.clearDaysSent(coach.deviceId)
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
        val student = sync.contact(deviceId)?.takeIf { it.role == ContactRole.STUDENT } ?: return false
        if (student.reachable) sync.enqueue(student, MessageType.REMOVE_STUDENT, JsonObject(emptyMap()))
        db.transaction {
            q.deleteStudentItems(deviceId)
            q.deleteStudentDays(deviceId)
            q.deleteCoachPlansOf(deviceId)
            q.deleteOrphanPlanVersions()
            q.deleteContact(deviceId)
        }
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
        val student = message.contact?.takeIf { it.role == ContactRole.STUDENT && it.state != ContactState.GONE } ?: return
        if (stale(student, message)) return
        val body = message.body(AccessChangeBody.serializer())
        val level = AccessLevel.of(body.level)
        val now = clock.now().toEpochMilliseconds()
        db.transaction {
            when (level) {
                AccessLevel.PLANS_ONLY -> {
                    q.deleteStudentItems(student.deviceId)
                    q.deleteStudentDays(student.deviceId)
                }
                AccessLevel.TOTALS -> {
                    q.deleteStudentItems(student.deviceId)
                    q.clearStudentItemFlags(student.deviceId)
                }
                AccessLevel.FULL -> Unit
            }
            q.setContactLevel(level.wire, if (body.recipes) 1L else 0L, ContactState.ACTIVE.wire, now, message.plain.sent, student.deviceId)
        }
    }

    private fun onStudentState(message: Incoming, state: ContactState) {
        val student = message.contact?.takeIf { it.role == ContactRole.STUDENT && it.state != ContactState.GONE } ?: return
        if (stale(student, message)) return
        val now = clock.now().toEpochMilliseconds()
        db.transaction {
            q.deleteStudentItems(student.deviceId)
            q.deleteStudentDays(student.deviceId)
            q.setContactLevel(AccessLevel.PLANS_ONLY.wire, 0L, state.wire, now, message.plain.sent, student.deviceId)
        }
    }

    /** The coach removed this student: the coach row stays, marked gone, so the screen can say so; nothing is sent. */
    private fun onRemoved(message: Incoming) {
        val coach = message.contact?.takeIf { it.role == ContactRole.COACH } ?: return
        if (stale(coach, message)) return
        q.deleteOutboxFor(coach.deviceId)
        q.setContactState(ContactState.GONE.wire, clock.now().toEpochMilliseconds(), message.plain.sent, coach.deviceId)
    }
}
