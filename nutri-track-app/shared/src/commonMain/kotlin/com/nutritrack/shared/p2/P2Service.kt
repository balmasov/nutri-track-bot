package com.nutritrack.shared.p2

import com.nutritrack.shared.db.NutriDatabase
import com.nutritrack.shared.diary.DiaryService
import com.nutritrack.shared.net.AppHttp
import com.nutritrack.shared.net.RemoteException
import com.nutritrack.shared.p2.envelope.MessageType
import com.nutritrack.shared.p2.identity.SeedVault
import com.nutritrack.shared.p2.relay.RelayApi
import com.nutritrack.shared.p2.relay.RelayRefused
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.JsonObject
import kotlin.time.Clock

/**
 * Coach and student (P2): the entry point for the screens. The parts are [identity] (keys and phrase) and [sync]
 * (outbox, poll, message handlers); the coach and student features register their handlers on [sync].
 *
 * @param http null: a build without a server; nothing of P2 can be turned on
 */
class P2Service(
    private val db: NutriDatabase,
    http: AppHttp?,
    vault: SeedVault,
    private val clock: Clock,
    diary: DiaryService,
) {
    private val q get() = db.p2Queries
    val identity = P2Identity(db, vault, clock)
    val sync = P2Sync(db, identity, http?.let(::RelayApi), clock)
    val invites = P2Invites(db, identity, sync, clock)
    val sharing = P2Sharing(db, sync, clock)
    val days = P2Days(db, sync, diary, clock)
    val plans = P2Plans(db, sync, diary, clock)
    val hasServer: Boolean = http != null

    init {
        sync.register(MessageType.INVITE_ACCEPT) { invites.onAccept(it) }
        sharing.register()
        days.register()
        plans.register()
        sync.beforeFlush = { days.queueChanged() }
    }

    /** Result of [turnOff]. */
    enum class TurnOffResult { DONE, OFFLINE_ONLY, UNREACHABLE }

    /**
     * Turns coach features (and any coach connection) off: tells every connected contact (students get
     * `remove_student`, the coach `leave_coach`), deletes this phone's ID, mailbox and invites from the server
     * (`DELETE /devices/me`), then forgets the identity, the contacts with their synced days, the invites and the
     * outbox on this phone. Plans and templates stay: they are the user's own work.
     *
     * The server must be reachable, so the ID really is gone there; otherwise nothing changes on the phone.
     */
    suspend fun turnOff(): TurnOffResult {
        val state = identity.state() ?: return TurnOffResult.DONE
        val keys = identity.keys()
        if (keys != null && state.registered && hasServer) {
            try {
                for (c in sync.contacts().filter { it.reachable }) {
                    val type = if (c.role == ContactRole.STUDENT) MessageType.REMOVE_STUDENT else MessageType.LEAVE_COACH
                    sync.enqueue(c, type, JsonObject(emptyMap()))
                }
                sync.poll()
                sync.authed { api, token -> api.deleteMe(token) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: RemoteException) {
                return if (e.reason == RemoteException.Reason.OFFLINE_ONLY) TurnOffResult.OFFLINE_ONLY else TurnOffResult.UNREACHABLE
            } catch (e: RelayRefused) {
                if (e.status != 404) return TurnOffResult.UNREACHABLE
            }
        }
        forgetLocally()
        return TurnOffResult.DONE
    }

    /**
     * The student leaves the coach ("Stop and leave coach", UX 3.11). Without coach features of its own this phone
     * needs its identity no more, so it is turned off as a whole ([turnOff] tells the coach first). A coach who is
     * also a student only drops the coach and tells it.
     */
    suspend fun leaveCoach(): TurnOffResult {
        val coach = sharing.coach() ?: return TurnOffResult.DONE
        // A connection broken by a restore without the phrase: there is no identity and nobody to tell.
        if (identity.state() == null) {
            q.deleteContact(coach.deviceId)
            return TurnOffResult.DONE
        }
        if (identity.state()?.coachMode != true) return turnOff()
        if (coach.reachable) sync.enqueue(coach, MessageType.LEAVE_COACH, JsonObject(emptyMap()))
        q.deleteContact(coach.deviceId)
        sync.poll()
        return TurnOffResult.DONE
    }

    // restore (UX 6.5, P2-DESIGN.md §6) -------------------------------------------------------------------------

    /**
     * After a restore, and at every start: a backup brings the identity row but never the seed, and Android's own
     * backup can bring the database without the Keystore key. When this installation cannot produce the keys of the
     * identity in the database, the keys are missing. A phone whose phrase was confirmed (a coach) may enter it
     * ([restoreWithPhrase]) or go on without ([withoutPhrase]); a phone that never confirmed a phrase (a student)
     * has none to enter, so its connections are marked broken at once.
     *
     * @return true when the keys turned out to be missing just now
     */
    suspend fun checkKeys(): Boolean {
        val s = identity.state() ?: return false
        if (s.keysMissing || identity.keys() != null) return false
        identity.markKeysMissing()
        sync.forgetSession()
        if (!s.phraseConfirmed) withoutPhrase()
        return true
    }

    /**
     * The recovery phrase entered after a restore: valid only if it gives the identity of the backup. Then every
     * connection resumes as it was: the server still keeps this phone's ID and mailbox, so what the students sent in
     * the meantime arrives with the next poll. The students' days are not in the backup, so every connected student
     * gets `resync_request` and answers with a complete day sync.
     */
    suspend fun restoreWithPhrase(phrase: String): P2Identity.PhraseResult {
        if (identity.state()?.keysMissing != true) return P2Identity.PhraseResult.INVALID
        val result = identity.restore(phrase)
        if (result != P2Identity.PhraseResult.RESTORED) return result
        identity.markPhraseConfirmed()
        sync.forgetSession()
        q.clearAllDaysSent()
        for (student in sync.contacts().filter { it.role == ContactRole.STUDENT && it.state == ContactState.ACTIVE }) {
            sync.enqueue(student, MessageType.RESYNC_REQUEST, JsonObject(emptyMap()))
        }
        sync.poll()
        return result
    }

    /**
     * "I don't have the phrase": the identity is cleared and every connection is marked broken. Plans, templates,
     * received plans and the student list stay. A coach turns coach features on again with a new phrase and mends
     * each connection with "Invite again"; a student waits for the coach's new invite. Nothing is sent: without the
     * keys nothing can be.
     */
    suspend fun withoutPhrase() {
        if (identity.state()?.keysMissing != true) return
        db.transaction {
            q.clearOutbox()
            q.clearProcessed()
            q.deleteAllInvites()
            q.clearAllDaysSent()
            q.breakAllContacts(clock.now().toEpochMilliseconds())
        }
        identity.forget()
        sync.forgetSession()
    }

    /** Removes every trace of the identity and connections on this phone (plans and templates stay). */
    internal suspend fun forgetLocally() {
        db.transaction {
            q.clearOutbox()
            q.clearProcessed()
            q.deleteAllInvites()
            q.deleteAllContacts()
            q.clearAllDaysSent()
        }
        identity.forget()
        sync.forgetSession()
    }
}
