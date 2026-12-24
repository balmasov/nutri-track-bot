package com.nutritrack.shared.p2

import com.nutritrack.shared.db.NutriDatabase
import com.nutritrack.shared.db.P2_invite
import com.nutritrack.shared.net.RemoteException
import com.nutritrack.shared.p2.envelope.AccessLevel
import com.nutritrack.shared.p2.envelope.InviteAcceptBody
import com.nutritrack.shared.p2.envelope.InvitePayload
import com.nutritrack.shared.p2.envelope.MessageType
import com.nutritrack.shared.p2.identity.KeyDerivation
import com.nutritrack.shared.p2.identity.PublicKeys
import com.nutritrack.shared.p2.invite.InviteToken
import com.nutritrack.shared.p2.relay.RelayRefused
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.JsonObject
import kotlin.time.Clock
import kotlin.time.Duration.Companion.days

/** Why a relay step did not happen (offline-only mode, no connection, or the server refused). */
enum class RelayProblem { OFFLINE_ONLY, UPDATE_REQUIRED, UNREACHABLE, REFUSED }

/** Why a poll did not get through (only for a report with a [PollReport.failure]). */
internal fun PollReport.problem(): RelayProblem = when (failure) {
    RemoteException.Reason.OFFLINE_ONLY.name -> RelayProblem.OFFLINE_ONLY
    RemoteException.Reason.UPDATE_REQUIRED.name -> RelayProblem.UPDATE_REQUIRED
    null -> RelayProblem.UNREACHABLE
    else -> if (failure.first().isDigit()) RelayProblem.REFUSED else RelayProblem.UNREACHABLE
}

internal fun Exception.relayProblem(): RelayProblem = when (this) {
    is RemoteException -> when (reason) {
        RemoteException.Reason.OFFLINE_ONLY -> RelayProblem.OFFLINE_ONLY
        RemoteException.Reason.UPDATE_REQUIRED -> RelayProblem.UPDATE_REQUIRED
        else -> RelayProblem.UNREACHABLE
    }
    else -> RelayProblem.REFUSED
}

/**
 * Invites (§2.3, UX 3.11): the coach makes one, shows it as a QR code and a link, can cancel it; the student reads
 * it, chooses what to share and accepts. The coach's `invite_accept` handler checks the proof and adds the student.
 */
class P2Invites internal constructor(
    private val db: NutriDatabase,
    private val identity: P2Identity,
    private val sync: P2Sync,
    private val clock: Clock,
) {
    private val q get() = db.p2Queries

    /** An invite of this coach that is still open (QR and link shown again from [token]). */
    data class Pending(val inviteId: String, val token: InviteToken, val createdAt: Long, val expiresAt: Long, val replaces: String?)

    sealed interface Created {
        data class Done(val invite: Pending) : Created
        data class Failed(val problem: RelayProblem) : Created
        /** Coach mode is off or the identity has no keys. */
        data object NotCoach : Created
    }

    /**
     * A new invite, uploaded at once (the QR code is useless before the server has it). [replaces]: the student an
     * "Invite again" is for; their old row is replaced when the new invite is accepted.
     */
    suspend fun create(replaces: String? = null): Created {
        val state = identity.state() ?: return Created.NotCoach
        val keys = identity.keys() ?: return Created.NotCoach
        if (!state.coachMode) return Created.NotCoach
        val token = InviteToken.random()
        val now = clock.now().toEpochMilliseconds()
        val payload = InvitePayload(
            coach = keys.deviceId,
            signKey = B64.encode(keys.signPublic),
            boxKey = B64.encode(keys.boxPublic),
            name = state.displayName.orEmpty(),
            created = now,
            renew = replaces != null,
        )
        try {
            sync.authed { api, t -> api.createInvite(t, token.inviteId, token.sealPayload(payload)) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (e !is RemoteException && e !is RelayRefused) throw e
            return Created.Failed(e.relayProblem())
        }
        val expires = now + LIFETIME.inWholeMilliseconds
        db.transaction {
            q.insertInvite(token.inviteId, token.text, now, expires, replaces)
            q.setInviteUploaded(token.inviteId)
        }
        return Created.Done(Pending(token.inviteId, token, now, expires, replaces))
    }

    /** Open invites, newest first. */
    fun pending(): List<Pending> =
        q.pendingInvites(clock.now().toEpochMilliseconds()).executeAsList().mapNotNull { it.toPending() }

    fun pending(inviteId: String): Pending? = q.invite(inviteId).executeAsOneOrNull()
        ?.takeIf { it.state == STATE_PENDING && it.expires_at > clock.now().toEpochMilliseconds() }?.toPending()

    /** The student who accepted [inviteId], once the accept has arrived; null while it is open. */
    fun acceptedBy(inviteId: String): Contact? {
        val row = q.invite(inviteId).executeAsOneOrNull() ?: return null
        if (row.state != STATE_ACCEPTED) return null
        return row.student_id?.let { sync.contact(it, ContactRole.STUDENT) }
    }

    enum class Cancelled { DONE, ALREADY_ACCEPTED, OFFLINE_ONLY, UNREACHABLE }

    /**
     * Cancels an invite on the server first, so that nobody can use it any more. A `410` means it was used just now:
     * the accept is on its way, so the invite stays open for it.
     */
    suspend fun cancel(inviteId: String): Cancelled {
        val row = q.invite(inviteId).executeAsOneOrNull() ?: return Cancelled.DONE
        if (row.state != STATE_PENDING) return Cancelled.DONE
        val now = clock.now().toEpochMilliseconds()
        if (row.expires_at > now) {
            try {
                sync.authed { api, t -> api.cancelInvite(t, inviteId) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: RemoteException) {
                return if (e.reason == RemoteException.Reason.OFFLINE_ONLY) Cancelled.OFFLINE_ONLY else Cancelled.UNREACHABLE
            } catch (e: RelayRefused) {
                if (e.status == 410) return Cancelled.ALREADY_ACCEPTED
                if (e.status != 404) return Cancelled.UNREACHABLE
            }
        }
        q.setInviteState(STATE_CANCELLED, now, null, inviteId)
        return Cancelled.DONE
    }

    /**
     * Invites restored from a backup (P2-DESIGN.md §6): the backup holds no tokens, so they came back expired. One
     * that may still be open on the server is cancelled there, so nobody can use it (its accept could not be checked
     * here). Runs before every poll's flush until each is done; a network problem leaves the rest for the next poll.
     */
    internal suspend fun cancelRestored() {
        val restored = q.invites().executeAsList().filter { it.state == STATE_PENDING && it.token.isEmpty() }
        for (row in restored) {
            val now = clock.now().toEpochMilliseconds()
            if (row.created_at + LIFETIME.inWholeMilliseconds > now) {
                try {
                    sync.authed { api, t -> api.cancelInvite(t, row.invite_id) }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: RemoteException) {
                    return
                } catch (e: RelayRefused) {
                    // 404: gone or expired there; 410: used just now (its accept is dropped here: no token to check).
                    if (e.status != 404 && e.status != 410) return
                }
            }
            q.setInviteState(STATE_CANCELLED, now, null, row.invite_id)
        }
    }

    // student ----------------------------------------------------------------------------------------------------

    /** What an invite link says, after reading it from the server. */
    sealed interface Read {
        /**
         * [replacesCoach]: the name of this phone's coach on another device that accepting replaces (that connection
         * is broken, or the invite says it is a new connection for a lost phone); the app cannot prove it is the
         * same person, so the screen says to check with the coach first (UX 6.5).
         * [alsoStudent]: the invite comes from this phone's own student, under that name here. Accepting makes
         * the two phones coach and student of each other (S5-03): that connection stays as it is, and this is a
         * second one, with its own access.
         */
        data class Ok(
            val token: InviteToken,
            val payload: InvitePayload,
            val replacesCoach: String? = null,
            val alsoStudent: String? = null,
        ) : Read {
            val coachName: String get() = payload.name
        }
        /** Not a NutriTrack invite link. */
        data object NotALink : Read
        /** Unknown, expired, used or cancelled. */
        data object Gone : Read
        /** The link is this phone's own invite. */
        data object Own : Read
        /** Already connected to another coach (one coach at a time). */
        data class OtherCoach(val name: String) : Read
        data class Failed(val problem: RelayProblem) : Read
    }

    /**
     * Reads the invite behind [link]: a request with only the token's hash, no device id, nothing registered.
     * Offline-only mode refuses it below this (in `AppHttp`), like any other request.
     */
    suspend fun read(link: String): Read {
        val token = InviteToken.fromLink(link) ?: return Read.NotALink
        Sodium.ready()
        val response = try {
            sync.anonymous().readInvite(token.inviteId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: RelayRefused) {
            return if (e.status == 404 || e.status == 410) Read.Gone else Read.Failed(RelayProblem.REFUSED)
        } catch (e: RemoteException) {
            return Read.Failed(e.relayProblem())
        }
        val sealed = runCatching { B64.decode(response.payload) }.getOrNull() ?: return Read.Gone
        // Also refused when the coach id is not the id of the payload's keys (InviteToken.openPayload).
        val payload = token.openPayload(sealed) ?: return Read.Gone
        val own = identity.state()
        if (own != null && own.deviceId == payload.coach) return Read.Own
        // This phone's own student invites it: allowed since S5-03, and the screen says what it means.
        val alsoStudent = q.contact(payload.coach, ContactRole.STUDENT.wire).executeAsOneOrNull()
            ?.takeIf { ContactState.of(it.state).let { s -> s == ContactState.ACTIVE || s == ContactState.STOPPED } }
            ?.name
        val coach = q.contactsByRole(ContactRole.COACH.wire).executeAsList()
            .firstOrNull { it.state != ContactState.GONE.wire && it.device_id != payload.coach }
            ?: return Read.Ok(token, payload, alsoStudent = alsoStudent)
        if (coach.state == ContactState.BROKEN.wire || payload.renew) {
            return Read.Ok(token, payload, replacesCoach = coach.name, alsoStudent = alsoStudent)
        }
        return Read.OtherCoach(coach.name)
    }

    sealed interface Accepted {
        data object Done : Accepted
        /** Used, expired or cancelled in the meantime. */
        data object Gone : Accepted
        data class Failed(val problem: RelayProblem) : Accepted
    }

    /**
     * "Start sharing": makes this phone's identity if it has none (no recovery phrase for a student, UX 6.5), marks
     * the invite used on the server, adds the coach and sends `invite_accept` with the proof. On any failure before
     * the server took the invite, nothing stays behind.
     */
    suspend fun accept(invite: Read.Ok, name: String, level: AccessLevel, recipes: Boolean, edit: Boolean = false): Accepted {
        // "Can edit my diary" (S5-03 part 4) needs the full diary.
        val canEdit = edit && level == AccessLevel.FULL
        val coachKeys = PublicKeys(B64.decode(invite.payload.signKey), B64.decode(invite.payload.boxKey))
        val hadIdentity = identity.keys() != null
        // An identity whose keys cannot be used here is never replaced by a new one (P2-DESIGN.md §6).
        // One that only device sync uses stays that until the server took the invite.
        val syncOnly = identity.state()?.syncOnly == true
        val keys = identity.ensure(name.trim(), forSync = syncOnly) ?: return Accepted.Failed(RelayProblem.REFUSED)
        if (!syncOnly && identity.state()?.coachMode != true) identity.setDisplayName(name.trim())
        val now = clock.now().toEpochMilliseconds()
        val previous = q.contact(invite.payload.coach, ContactRole.COACH.wire).executeAsOneOrNull()
        val replaced = if (invite.replacesCoach == null) null else q.contactsByRole(ContactRole.COACH.wire).executeAsList()
            .firstOrNull { it.state != ContactState.GONE.wire && it.device_id != invite.payload.coach }
        try {
            sync.authed { api, t -> api.useInvite(t, invite.token.inviteId) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (e !is RemoteException && e !is RelayRefused) throw e
            val gone = e is RelayRefused && (e.status == 404 || e.status == 410)
            if (!hadIdentity) {
                if (gone) runCatching { sync.authed { api, t -> api.deleteMe(t) } }
                identity.forget()
                sync.forgetSession()
            }
            return if (gone) Accepted.Gone else Accepted.Failed(e.relayProblem())
        }
        if (syncOnly) {
            identity.useForCoaching()
            identity.setDisplayName(name.trim())
        }
        // The old coach is told, in case its phone still works (the student was warned that it might).
        replaced?.toContact()?.takeIf { it.reachable }?.let { sync.enqueue(it, MessageType.LEAVE_COACH, JsonObject(emptyMap())) }
        db.transaction {
            if (replaced != null) {
                // Received plans stay; they now belong to the new connection.
                q.movePlans(invite.payload.coach, replaced.device_id, ContactRole.STUDENT.wire)
                q.deleteContact(replaced.device_id, ContactRole.COACH.wire)
            }
            q.upsertContact(
                invite.payload.coach, ContactRole.COACH.wire, invite.payload.name.trim().take(MAX_NAME), coachKeys.signKey,
                coachKeys.boxKey, level.wire, if (recipes) 1L else 0L, ContactState.ACTIVE.wire, now, now, now,
                previous?.last_received_at, previous?.last_sent_at, invite.token.inviteId,
            )
            q.setCanEdit(if (canEdit) 1L else 0L, invite.payload.coach, ContactRole.COACH.wire)
        }
        val coach = sync.contact(invite.payload.coach, ContactRole.COACH)!!
        val body = InviteAcceptBody(
            inviteId = invite.token.inviteId,
            proof = invite.token.proof(keys.public),
            name = name.trim().take(MAX_NAME),
            signKey = B64.encode(keys.signPublic),
            boxKey = B64.encode(keys.boxPublic),
            level = level.wire,
            recipes = recipes,
            edit = canEdit,
        )
        sync.enqueue(coach, MessageType.INVITE_ACCEPT, InviteAcceptBody.serializer(), body)
        sync.poll()
        return Accepted.Done
    }

    // coach: the accept arrives -----------------------------------------------------------------------------------

    /**
     * `invite_accept` from a device this phone does not know yet. Its keys came from the server; they are believed
     * only if the proof, keyed by the invite token, covers exactly them (§2.3).
     */
    internal fun onAccept(message: Incoming) {
        val body = message.body(InviteAcceptBody.serializer())
        val row = q.invite(body.inviteId).executeAsOneOrNull() ?: return
        val now = clock.now().toEpochMilliseconds()
        if (row.state != STATE_PENDING || row.expires_at + P2Sync.INVITE_GRACE.inWholeMilliseconds < now) return
        val token = InviteToken.fromText(row.token) ?: return
        val keys = message.senderKeys
        if (!keys.signKey.contentEquals(runCatching { B64.decode(body.signKey) }.getOrNull())) return
        if (!keys.boxKey.contentEquals(runCatching { B64.decode(body.boxKey) }.getOrNull())) return
        if (!KeyDerivation.isDeviceId(message.plain.from) || keys.deviceId != message.plain.from) return
        if (!constantTimeEquals(token.proof(keys), body.proof)) return
        val own = identity.state() ?: return
        if (keys.deviceId == own.deviceId) return
        // The connection in which the sender is this phone's student. That the same phone is this phone's coach
        // changes nothing (S5-03): that is another connection, with a row of its own.
        val student = ContactRole.STUDENT.wire
        val existing = q.contact(keys.deviceId, student).executeAsOneOrNull()
        db.transaction {
            val replaced = row.replaces
            if (replaced != null && replaced != keys.deviceId) {
                // "Invite again": the student's plans go over to the new connection.
                q.movePlans(keys.deviceId, replaced, ContactRole.COACH.wire)
                q.deleteStudentItems(replaced, student)
                q.deleteStudentDays(replaced, student)
                q.deleteContact(replaced, student)
            }
            if (existing != null) {
                q.deleteStudentItems(keys.deviceId, student)
                q.deleteStudentDays(keys.deviceId, student)
                // What was sent to the connection of before is not what the new one has.
                q.clearDaysSent(keys.deviceId, student)
            }
            // `since` on the student's clock (the accept's `sent`), which every later message of the student follows.
            q.upsertContact(
                keys.deviceId, ContactRole.STUDENT.wire, body.name.trim().take(MAX_NAME), keys.signKey, keys.boxKey,
                AccessLevel.of(body.level).wire, if (body.recipes) 1L else 0L, ContactState.ACTIVE.wire,
                minOf(now, message.plain.sent), now, message.plain.sent, now, existing?.last_sent_at, body.inviteId,
            )
            val canEdit = body.edit && AccessLevel.of(body.level) == AccessLevel.FULL
            q.setCanEdit(if (canEdit) 1L else 0L, keys.deviceId, ContactRole.STUDENT.wire)
            q.setInviteState(STATE_ACCEPTED, now, keys.deviceId, body.inviteId)
        }
    }

    private fun P2_invite.toPending(): Pending? =
        InviteToken.fromText(token)?.let { Pending(invite_id, it, created_at, expires_at, replaces) }

    companion object {
        val LIFETIME = 7.days
        const val MAX_NAME = 60
        const val STATE_PENDING = "pending"
        const val STATE_ACCEPTED = "accepted"
        const val STATE_CANCELLED = "cancelled"

        internal fun constantTimeEquals(a: String, b: String): Boolean {
            if (a.length != b.length) return false
            var diff = 0
            for (i in a.indices) diff = diff or (a[i].code xor b[i].code)
            return diff == 0
        }
    }
}
