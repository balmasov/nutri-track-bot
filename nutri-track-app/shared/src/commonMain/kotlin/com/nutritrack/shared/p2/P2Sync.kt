package com.nutritrack.shared.p2

import com.nutritrack.shared.db.NutriDatabase
import com.nutritrack.shared.db.P2_contact
import com.nutritrack.shared.net.RemoteException
import com.nutritrack.shared.p2.envelope.AccessLevel
import com.nutritrack.shared.p2.envelope.EnvelopeException
import com.nutritrack.shared.p2.envelope.Envelopes
import com.nutritrack.shared.p2.envelope.MessageType
import com.nutritrack.shared.p2.envelope.Plain
import com.nutritrack.shared.p2.identity.KeyDerivation
import com.nutritrack.shared.p2.identity.P2Keys
import com.nutritrack.shared.p2.identity.PublicKeys
import com.nutritrack.shared.p2.relay.RelayApi
import com.nutritrack.shared.p2.relay.RelayRefused
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

enum class ContactRole(val wire: String) { STUDENT("student"), COACH("coach") }

enum class ContactState(val wire: String) {
    ACTIVE("active"),
    STOPPED("stopped"),
    LEFT("left"),
    BROKEN("broken"),
    GONE("gone"),
    ;

    companion object {
        fun of(wire: String) = entries.firstOrNull { it.wire == wire } ?: ACTIVE
    }
}

/**
 * A student or the coach (a `p2_contact` row): one connection. The same phone can be both (S5-03), which is two of
 * these with the same [deviceId].
 */
data class Contact(
    val deviceId: String,
    val role: ContactRole,
    val name: String,
    val keys: PublicKeys,
    val level: AccessLevel,
    val recipes: Boolean,
    val state: ContactState,
    val since: Long,
    val stateAt: Long,
    val stateSent: Long,
    val lastReceivedAt: Long?,
    val lastSentAt: Long?,
    val inviteId: String?,
    /** What the coach of this connection shares of the coach's own diary with the student; [AccessLevel.PLANS_ONLY]: nothing. */
    val coachLevel: AccessLevel = AccessLevel.PLANS_ONLY,
    /** On the student's phone: the `sent` time of the last message about [coachLevel] that was applied. */
    val coachLevelSent: Long = 0,
    /**
     * "Can edit my diary" (S5-03 part 4): on the student's phone, the permission it gave this coach; on the coach's
     * phone, what this student said. See [mayEdit] for when it counts.
     */
    val canEdit: Boolean = false,
) {
    /** Messages can go to this contact: connected and the other phone still has its identity. */
    val reachable: Boolean get() = state == ContactState.ACTIVE || state == ContactState.STOPPED

    /** The coach of this connection may change the student's diary now: allowed, with the full diary, while sharing is on. */
    val mayEdit: Boolean get() = canEdit && level == AccessLevel.FULL && state == ContactState.ACTIVE
}

internal fun P2_contact.toContact() = Contact(
    deviceId = device_id,
    role = if (role == "coach") ContactRole.COACH else ContactRole.STUDENT,
    name = name,
    keys = PublicKeys(sign_key, box_key),
    level = AccessLevel.of(level),
    recipes = recipes == 1L,
    state = ContactState.of(state),
    since = since,
    stateAt = state_at,
    stateSent = state_sent,
    lastReceivedAt = last_received_at,
    lastSentAt = last_sent_at,
    inviteId = invite_id,
    coachLevel = AccessLevel.of(coach_level),
    coachLevelSent = coach_level_sent,
    canEdit = can_edit == 1L,
)

/** A message that was opened and checked, for a [P2Handler]. */
class Incoming(
    val plain: Plain,
    /**
     * The sender as a contact: the connection this message belongs to ([senderRole]) when the same phone is both
     * this phone's coach and its student. Null only for `invite_accept` from a phone that is not yet a student here.
     */
    val contact: Contact?,
    /** The sender as another phone of this person (§7); null for a coach, a student or an unknown sender. */
    val device: LinkedDevice?,
    /** The sender's keys (for an unknown sender: as the server reported them, to be checked by the handler). */
    val senderKeys: PublicKeys,
    /** This phone's keys, for replies queued by the handler ([P2Sync.reply]). */
    internal val keys: P2Keys,
) {
    /** The body; an invalid one throws [IllegalArgumentException] (a [kotlinx.serialization.SerializationException]). */
    fun <T> body(serializer: KSerializer<T>): T = Envelopes.JSON.decodeFromJsonElement(serializer, plain.body)
}

/**
 * Applies one message type. Runs inside the poll, in one database transaction with marking the message processed:
 * either both stay or neither. It must not call the relay (queue replies with [P2Sync.reply]). An exception rolls
 * back what the handler wrote. [IllegalArgumentException] (an invalid body: it does not decode or does not
 * validate) drops the message; any other exception (a database error, a bug) leaves it on the relay for the next
 * poll, and only after [P2Sync.MAX_FAILURES] failed polls is it dropped (§5).
 */
fun interface P2Handler {
    fun handle(message: Incoming)
}

/**
 * The bearer token of this device, registered first if the server does not know it yet (§3.2). The token lives in
 * memory only and is renewed after a `401`.
 */
class RelaySession(
    private val api: RelayApi,
    private val identity: P2Identity,
    private val installation: P2Installation,
    private val clock: Clock,
) {
    private val lock = Mutex()
    private var token: String? = null
    private var tokenUntil: Long = 0

    /** Runs [block] with a valid token; one retry with a new token after a `401`. */
    suspend fun <T> authed(keys: P2Keys, block: suspend (String) -> T): T {
        val first = token(keys, renew = false)
        return try {
            block(first)
        } catch (e: RelayRefused) {
            if (e.status != RelayApi.UNAUTHORIZED) throw e
            block(token(keys, renew = true))
        }
    }

    private suspend fun token(keys: P2Keys, renew: Boolean): String = lock.withLock {
        val now = clock.now().toEpochMilliseconds()
        token?.takeIf { !renew && now < tokenUntil }?.let { return@withLock it }
        if (identity.state()?.registered != true || renew) {
            api.register(keys)
            identity.markRegistered()
        }
        val fresh = try {
            login(keys)
        } catch (e: RelayRefused) {
            if (e.code != "unknown_device") throw e
            // The server lost this device (it was deleted there): register again.
            api.register(keys)
            identity.markRegistered()
            login(keys)
        }
        token = fresh
        tokenUntil = now + TOKEN_LIFETIME.inWholeMilliseconds
        fresh
    }

    /**
     * One login with this installation's id; a claim when one is pending. `409 superseded`: another installation of
     * the identity is the active one, so this one stops (P2-DESIGN.md §5) until the user claims it back.
     */
    private suspend fun login(keys: P2Keys): String {
        val claim = installation.claimPending()
        return try {
            api.token(keys, installation.id(), claim).also { installation.loggedIn() }
        } catch (e: RelayRefused) {
            if (e.status == 409 && e.code == RelayApi.SUPERSEDED) installation.markSuperseded(keys.deviceId)
            throw e
        }
    }

    fun forget() {
        token = null
        tokenUntil = 0
    }

    companion object {
        /** A little under the server's hour. */
        val TOKEN_LIFETIME: Duration = (50 * 60).seconds
    }
}

/** What one [P2Sync.poll] did. */
data class PollReport(
    val skipped: Boolean = false,
    val sent: Int = 0,
    val received: Int = 0,
    val dropped: Int = 0,
    /** A message whose handler failed (not for an invalid body): not acked; this poll stopped there, the next one
     *  tries it again. */
    val held: Int = 0,
    /** Null: the relay was reached. Otherwise why not (offline-only, unreachable, refused). */
    val failure: String? = null,
)

/**
 * The relay side of P2 (§5): the outbox and the poll. Everything is gated by [relayAllowed]: with coach mode off,
 * no coach and no invite in progress, nothing here makes a request.
 */
class P2Sync(
    private val db: NutriDatabase,
    private val identity: P2Identity,
    private val api: RelayApi?,
    private val clock: Clock,
    val installation: P2Installation = P2Installation(db, clock),
) {
    /** The person's other phones (§7); set by [P2Service]. */
    internal var devices: P2Devices? = null

    private val q get() = db.p2Queries
    private val session = api?.let { RelaySession(it, identity, installation, clock) }
    private val handlers = HashMap<String, P2Handler>()
    private val pollLock = Mutex()

    /** Called after a poll that received or sent something (screens refresh). */
    var onChange: (() -> Unit)? = null

    /**
     * Runs at the start of every poll that may reach the relay, before the outbox goes out: the student's changed days
     * are queued here, so every caller of [poll] (app start, foreground, WorkManager, coach screens) sends them.
     */
    internal var beforeFlush: (suspend () -> Unit)? = null

    fun register(type: String, handler: P2Handler) {
        handlers[type] = handler
    }

    /**
     * True when this phone may talk to the relay: an identity with keys, not superseded by another installation, and
     * coach mode on or a coach connected or an invite of this phone still pending. Offline-only mode is enforced below
     * this, in `AppHttp`.
     */
    fun relayAllowed(): Boolean {
        val s = identity.state() ?: return false
        if (s.keysMissing) return false
        if (installation.supersededAt(s.deviceId) != null) return false
        if (s.coachMode) return true
        if (devices?.let { it.linked() || it.codeShown() } == true) return true
        return q.contactsByRole(ContactRole.COACH.wire).executeAsList().any { it.state != ContactState.GONE.wire } ||
            q.outboxCount().executeAsOne() > 0
    }

    /** Should the periodic job run: [relayAllowed] (the job itself is the platform's). */
    fun wantsPolling(): Boolean = relayAllowed()

    fun contacts(): List<Contact> = q.contacts().executeAsList().map { it.toContact() }

    /** The connection with a phone in one role (it can have both). */
    fun contact(deviceId: String, role: ContactRole): Contact? = q.contact(deviceId, role.wire).executeAsOneOrNull()?.toContact()

    /** Every connection with a phone: none, one, or two when it is this phone's coach and its student. */
    fun connections(deviceId: String): List<Contact> = q.contactRows(deviceId).executeAsList().map { it.toContact() }

    /**
     * Encrypts a message to [to] and queues it in the outbox; [poll] sends it. Returns the message id, or null when
     * there are no keys.
     *
     * @throws EnvelopeException when it is larger than one envelope (the caller splits)
     */
    suspend fun enqueue(to: Contact, type: String, body: JsonObject): String? {
        val keys = identity.keys() ?: return null
        return enqueue(keys, to, type, body)
    }

    suspend fun <T> enqueue(to: Contact, type: String, serializer: KSerializer<T>, body: T): String? =
        enqueue(to, type, Envelopes.JSON.encodeToJsonElement(serializer, body).jsonObject)

    /** A reply from a handler: queued in the handler's transaction (nothing suspends there). */
    internal fun <T> reply(message: Incoming, to: Contact, type: String, serializer: KSerializer<T>, body: T): String =
        enqueue(message.keys, to, type, Envelopes.JSON.encodeToJsonElement(serializer, body).jsonObject)

    internal fun reply(message: Incoming, to: Contact, type: String, body: JsonObject): String =
        enqueue(message.keys, to, type, body)

    /** This phone's keys (null: no identity, or its keys are missing). */
    internal suspend fun keys(): P2Keys? = identity.keys()

    internal fun enqueue(keys: P2Keys, to: Contact, type: String, body: JsonObject): String =
        enqueue(keys, to.deviceId, to.keys, type, body, to.role)

    /** [role]: the connection the message belongs to (the recipient's role here); null for one of this person's phones. */
    internal fun enqueue(keys: P2Keys, to: String, toKeys: PublicKeys, type: String, body: JsonObject, role: ContactRole? = null): String {
        val id = randomUuid()
        val now = clock.now().toEpochMilliseconds()
        val plain = Plain(type = type, from = keys.deviceId, to = to, id = id, sent = now, body = body)
        val wire = Envelopes.seal(plain, keys, toKeys)
        q.enqueue(id, to, type, wire, now, now, role?.wire)
        return id
    }

    /** Calls the relay with this device's token (registering first if needed). */
    suspend fun <T> authed(block: suspend (RelayApi, String) -> T): T {
        val api = api ?: throw RemoteException(RemoteException.Reason.UNREACHABLE, "no server in this build")
        val keys = identity.keys() ?: throw IllegalStateException("no identity")
        return session!!.authed(keys) { block(api, it) }
    }

    /** The relay without a token (reading an invite). */
    fun anonymous(): RelayApi = api ?: throw RemoteException(RemoteException.Reason.UNREACHABLE, "no server in this build")

    fun forgetSession() = session?.forget()

    /** Runs [block] between two polls: a poll that is under way cannot register an identity again that [block] deletes. */
    internal suspend fun <T> betweenPolls(block: suspend () -> T): T = pollLock.withLock { block() }

    /**
     * Sends what is due in the outbox, then reads and processes the mailbox until it is empty. Never throws for a
     * network problem: the report says what happened.
     */
    suspend fun poll(): PollReport = pollLock.withLock {
        if (api == null || !relayAllowed()) return@withLock PollReport(skipped = true)
        val keys = identity.keys() ?: return@withLock PollReport(skipped = true)
        var sent = 0
        var received = 0
        var dropped = 0
        var held = 0
        try {
            beforeFlush?.invoke()
            sent = flush(keys)
            var after: Long? = null
            while (true) {
                val page = session!!.authed(keys) { api.messages(it, after) }
                val done = ArrayList<Long>()
                for (m in page.messages) {
                    when (process(keys, m.from, m.body)) {
                        Outcome.APPLIED -> received++
                        Outcome.DROPPED -> dropped++
                        Outcome.FAILED -> {
                            val now = clock.now().toEpochMilliseconds()
                            q.addFailure(m.id, now)
                            if (q.failures(m.id).executeAsOne() < MAX_FAILURES) {
                                // Not acked: this message and the rest of the page come again at the next poll.
                                held++
                                break
                            }
                            dropped++
                        }
                    }
                    q.forgetFailing(m.id)
                    done.add(m.id)
                    after = m.id
                }
                if (done.isNotEmpty()) session.authed(keys) { api.ack(it, done) }
                if (held > 0 || !page.more || page.messages.isEmpty()) break
            }
            // Replies queued by the handlers go out in the same poll.
            sent += flush(keys)
            val kept = (clock.now() - PROCESSED_KEPT).toEpochMilliseconds()
            q.pruneProcessed(kept)
            q.pruneFailing(kept)
            if (held == 0) devices?.polled()
            if (sent + received > 0) onChange?.invoke()
            PollReport(sent = sent, received = received, dropped = dropped, held = held)
        } catch (e: CancellationException) {
            throw e
        } catch (e: RemoteException) {
            if (sent + received > 0) onChange?.invoke()
            PollReport(sent = sent, received = received, dropped = dropped, held = held, failure = e.reason.name)
        } catch (e: RelayRefused) {
            if (sent + received > 0 || e.code == RelayApi.SUPERSEDED) onChange?.invoke()
            PollReport(sent = sent, received = received, dropped = dropped, held = held, failure = "${e.status} ${e.code}")
        }
    }

    /** @return messages delivered to the relay */
    private suspend fun flush(keys: P2Keys): Int {
        var delivered = 0
        while (true) {
            val now = clock.now().toEpochMilliseconds()
            val due = RelayApi.fitting(q.dueOutbox(now, RelayApi.MAX_BATCH.toLong()).executeAsList()) { it.wire.size }
            if (due.isEmpty()) return delivered
            val results = try {
                session!!.authed(keys) { token -> api!!.send(token, due.map { it.recipient to it.wire }) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                due.forEach { q.retryLater(now + backoff(it.attempts).inWholeMilliseconds, e.message?.take(80), it.id) }
                throw e
            }
            due.forEachIndexed { i, row ->
                val result = results.getOrNull(i)
                when {
                    result?.id != null -> {
                        q.deleteOutbox(row.id)
                        q.contactSent(now, row.recipient)
                        db.devicesQueries.deviceSent(now, row.recipient)
                        delivered++
                    }
                    result?.error == "unknown_recipient" -> {
                        // The other phone turned coach features off: nothing will reach it again.
                        q.deleteOutboxFor(row.recipient)
                        q.setDeviceGone(now, row.recipient)
                        db.devicesQueries.deviceState("gone", row.recipient)
                    }
                    result?.error == "too_large" -> q.deleteOutbox(row.id)
                    else -> q.retryLater(now + backoff(row.attempts).inWholeMilliseconds, result?.error ?: "no result", row.id)
                }
            }
            if (delivered == 0 && results.none { it.id != null }) return delivered
        }
    }

    /** What became of one message of a page. */
    private enum class Outcome {
        /** Applied (its handler's writes committed). Acked. */
        APPLIED,

        /** Cannot open, unknown sender, not admitted, duplicate, unknown type or an invalid body. Acked. */
        DROPPED,

        /** The handler failed otherwise (database, bug): rolled back, not acked, tried again at the next poll. */
        FAILED,
    }

    private suspend fun process(keys: P2Keys, from: String, body: String): Outcome {
        val wire = runCatching { B64.decode(body) }.getOrNull() ?: return Outcome.DROPPED
        // The sender's connections with this phone: one, or two when it is both the coach and a student here. The
        // keys are the phone's, the same in both rows; which connection the message is for is known once it is open.
        val connections = q.contactRows(from).executeAsList().map { it.toContact() }
        val device = if (connections.isEmpty()) devices?.device(from) else null
        val senderKeys = connections.firstOrNull()?.keys ?: device?.keys ?: unknownSenderKeys(keys, from) ?: return Outcome.DROPPED
        val plain = try {
            Envelopes.open(wire, from, senderKeys, keys)
        } catch (e: EnvelopeException) {
            return Outcome.DROPPED
        }
        val contact = if (connections.isEmpty()) null else {
            // A type that no connection sends (device sync) is refused by the gate below whatever the row.
            val role = senderRole(plain)
            if (role == null) connections.first() else connections.firstOrNull { it.role == role }
        }
        // A known phone, but not in the role this message needs: only an accept may start that connection.
        if (connections.isNotEmpty() && contact == null && plain.type != MessageType.INVITE_ACCEPT) return Outcome.DROPPED
        if (!admitted(contact, device, plain)) return Outcome.DROPPED
        val handler = handlers[plain.type] ?: return Outcome.DROPPED
        val now = clock.now().toEpochMilliseconds()
        return try {
            // Processed, received and the handler's writes commit together: a crash in between leaves none of them,
            // so the message (not acked yet) is applied at the next poll; an exception rolls all of them back.
            db.transactionWithResult {
                if (q.isProcessed(plain.id).executeAsOne()) return@transactionWithResult Outcome.DROPPED
                // Kept until PROCESSED_KEPT after the later of now and `sent`: as long as the message could be accepted.
                q.markProcessed(plain.id, maxOf(now, plain.sent))
                if (connections.isNotEmpty()) q.contactReceived(now, from)
                if (device != null) db.devicesQueries.deviceReceived(now, from)
                handler.handle(Incoming(plain, contact, device, senderKeys, keys))
                Outcome.APPLIED
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: IllegalArgumentException) {
            // The body does not decode or does not validate: it never will, so it is dropped.
            Outcome.DROPPED
        } catch (e: Exception) {
            // A database error or a bug: maybe not next time.
            Outcome.FAILED
        }
    }

    /**
     * The one gate for every opened message (P2-DESIGN.md §5): what each contact state may still send, and nothing
     * older than the connection or than the window of remembered message ids (a replay).
     */
    private fun admitted(contact: Contact?, device: LinkedDevice?, plain: Plain): Boolean {
        val now = clock.now().toEpochMilliseconds()
        if (plain.sent < now - REPLAY_WINDOW.inWholeMilliseconds) return false
        // From the future: its id would be forgotten before it stops being accepted (a later replay).
        if (plain.sent > now + FUTURE_SLACK.inWholeMilliseconds) return false
        // The person's own phones and the coach or students never send each other's messages (§7.3).
        if (device != null) return plain.type in P2Devices.TYPES && plain.sent >= device.since - CLOCK_SLACK.inWholeMilliseconds
        // A sender this phone does not know: a student accepting an invite of this phone, or the phone that scanned
        // the code this one shows. Their handlers check the proof.
        if (contact == null) {
            return plain.type == MessageType.INVITE_ACCEPT || (plain.type == MessageType.LINK_OFFER && devices?.codeShown() == true)
        }
        if (plain.type in P2Devices.TYPES) return false
        if (plain.sent < contact.since - CLOCK_SLACK.inWholeMilliseconds) return false
        // Left, gone or broken: the connection ended; only a new accept (the replacement flow) starts another.
        return contact.reachable || plain.type in AFTER_END
    }

    /**
     * A sender this phone does not know can only be a student accepting an invite of this phone. Its keys come from
     * the server here; the `invite_accept` handler checks them against the invite token (§2.3).
     */
    private suspend fun unknownSenderKeys(keys: P2Keys, from: String): PublicKeys? {
        if (!KeyDerivation.isDeviceId(from)) return null
        val invited = q.pendingInvites(clock.now().toEpochMilliseconds() - INVITE_GRACE.inWholeMilliseconds).executeAsList().isNotEmpty()
        if (!invited && devices?.codeShown() != true) return null
        val reported = try {
            session!!.authed(keys) { api!!.deviceKeys(it, from) }
        } catch (e: RelayRefused) {
            return null
        }
        val k = runCatching { PublicKeys(B64.decode(reported.signKey), B64.decode(reported.boxKey)) }.getOrNull() ?: return null
        return k.takeIf { it.deviceId == from }
    }

    companion object {
        val PROCESSED_KEPT = 60.days

        /** Messages older than this are dropped: their ids may no longer be remembered (§5). */
        val REPLAY_WINDOW = PROCESSED_KEPT - 1.days

        /**
         * How much earlier than a contact's `since` a message may be stamped. The coach's `since` for a student is
         * the accept's own `sent` (the student's clock); the student's for the coach is its own clock at the accept,
         * so this covers the two phones' clocks differing.
         */
        val CLOCK_SLACK = 1.hours

        /** How far ahead of this phone's clock a message may be stamped; later ones are dropped. */
        val FUTURE_SLACK = 10.minutes

        /** Polls in a row a message's handler may fail (not for an invalid body) before it is dropped. */
        const val MAX_FAILURES = 5L

        /** The types a contact that is no longer reachable (left, gone, broken) may still send. */
        private val AFTER_END = setOf(MessageType.INVITE_ACCEPT)

        /** What only a student sends its coach. */
        private val FROM_STUDENT = setOf(
            MessageType.INVITE_ACCEPT, MessageType.STOP_SHARING, MessageType.LEAVE_COACH, MessageType.PLANS_REQUEST,
            MessageType.PLAN_RECEIVED, MessageType.DIARY_EDIT_RESULT,
        )

        /** What only a coach sends a student. */
        private val FROM_COACH = setOf(MessageType.REMOVE_STUDENT, MessageType.PLAN, MessageType.PLAN_WITHDRAW, MessageType.DIARY_EDIT)

        /**
         * The role the sender has on this phone for this message, which says which of the two connections with the
         * same phone it belongs to (§4). Most types go one way only. `day_sync` and `access_change` came from the
         * student and `resync_request` from the coach before S5-03; the other direction names itself in the body
         * (`"role"`: the sender's role), so a message without it means what it always meant. Null: not a message
         * between coach and student.
         */
        internal fun senderRole(plain: Plain): ContactRole? {
            val named = (plain.body["role"] as? JsonPrimitive)?.takeIf { it.isString }?.content
            return when (plain.type) {
                in FROM_STUDENT -> ContactRole.STUDENT
                in FROM_COACH -> ContactRole.COACH
                MessageType.DAY_SYNC, MessageType.ACCESS_CHANGE -> if (named == ContactRole.COACH.wire) ContactRole.COACH else ContactRole.STUDENT
                MessageType.RESYNC_REQUEST -> if (named == ContactRole.STUDENT.wire) ContactRole.STUDENT else ContactRole.COACH
                else -> null
            }
        }

        /** An accept may arrive a little after the invite expired on this phone's clock. */
        val INVITE_GRACE = 1.days

        fun backoff(attempts: Long): Duration {
            val seconds = 30L shl attempts.coerceIn(0, 7).toInt()
            return minOf(seconds.seconds, 1.hours)
        }
    }
}
