package com.nutritrack.shared.p2

import com.nutritrack.shared.db.NutriDatabase
import com.nutritrack.shared.diary.DiaryService
import com.nutritrack.shared.net.AppHttp
import com.nutritrack.shared.net.RemoteException
import com.nutritrack.shared.p2.envelope.MessageType
import com.nutritrack.shared.p2.envelope.ResyncRequestBody
import com.nutritrack.shared.p2.identity.SeedVault
import com.nutritrack.shared.p2.relay.RelayApi
import com.nutritrack.shared.p2.relay.RelayRefused
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.withLock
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
    val sharing = P2Sharing(db, sync, clock, diary::today)
    val days = P2Days(db, sync, diary, clock)
    val copies = P2Copy(days, diary)
    val edits = P2Edits(db, sync, days, diary, clock)
    val plans = P2Plans(db, sync, diary, clock)
    val devices = P2Devices(db, identity, sync, clock)
    val hasServer: Boolean = http != null

    init {
        sync.register(MessageType.INVITE_ACCEPT) { invites.onAccept(it) }
        sharing.register()
        days.register()
        edits.register()
        plans.register()
        sync.devices = devices
        devices.register()
        // The coach moved or restored with the phrase: the student re-sends its days and confirms its plans.
        sync.register(MessageType.RESYNC_REQUEST) {
            days.onResyncRequest(it)
            plans.onResyncRequest(it)
        }
        sync.beforeFlush = {
            invites.cancelRestored()
            plans.answerWaitingRequests()
            edits.releaseForgotten()
            days.queueChanged()
            devices.queueChanged()
        }
    }

    /** Result of [turnOff]. */
    enum class TurnOffResult { DONE, OFFLINE_ONLY, UNREACHABLE }

    /**
     * Turns coach features (and any coach connection) off: tells every connected contact (students get
     * `remove_student`, the coach `leave_coach`), deletes this phone's ID, mailbox and invites from the server
     * (`DELETE /devices/me`), then forgets the identity, the contacts with their synced days, the invites and the
     * outbox on this phone. Plans and templates stay: they are the user's own work.
     *
     * With phones linked (§7) the ID and the keys stay, because the other phones know this one by them; the contacts
     * are told and forgotten and the open invites cancelled all the same.
     *
     * The server must be reachable, so all of that really is gone there; otherwise nothing changes on the phone.
     */
    suspend fun turnOff(): TurnOffResult = devices.lifecycle.withLock {
        if (devices.linked() && identity.keys() != null && movedAt() == null) coachingOff() else everythingOff()
    }

    private suspend fun everythingOff(): TurnOffResult {
        val state = identity.state() ?: return TurnOffResult.DONE
        // Superseded: the identity lives on in another installation, which keeps the server's device and mailbox and
        // tells the contacts whatever it decides. Here it is only forgotten.
        val moved = movedAt() != null
        if (identity.keys() == null || !state.registered || !hasServer || moved) {
            forgetLocally()
            return TurnOffResult.DONE
        }
        val said = sayGoodbye() + devices.leave()
        q.outboxDueNow()
        sync.poll()
        val result = sync.betweenPolls {
            try {
                sync.authed { api, token -> api.deleteMe(token) }
                TurnOffResult.DONE
            } catch (e: CancellationException) {
                throw e
            } catch (e: RemoteException) {
                if (e.reason == RemoteException.Reason.OFFLINE_ONLY) TurnOffResult.OFFLINE_ONLY else TurnOffResult.UNREACHABLE
            } catch (e: RelayRefused) {
                if (e.status == 404) TurnOffResult.DONE else TurnOffResult.UNREACHABLE
            }.also { if (it == TurnOffResult.DONE) forgetLocally() }
        }
        if (result != TurnOffResult.DONE) takeBack(said)
        return result
    }

    /** [turnOff] while phones are linked. */
    private suspend fun coachingOff(): TurnOffResult {
        // First what is waiting: an accept that arrives now is a student who has to be told as well.
        sync.poll().takeIf { it.failure != null }?.let { return it.asResult() }
        for (open in invites.pending()) {
            when (invites.cancel(open.inviteId)) {
                P2Invites.Cancelled.DONE -> Unit
                P2Invites.Cancelled.ALREADY_ACCEPTED -> sync.poll()
                P2Invites.Cancelled.OFFLINE_ONLY -> return TurnOffResult.OFFLINE_ONLY
                P2Invites.Cancelled.UNREACHABLE -> return TurnOffResult.UNREACHABLE
            }
        }
        val said = sayGoodbye()
        val report = sync.poll()
        if (takeBack(said)) return report.asResult()
        db.transaction {
            sync.contacts().forEach { q.deleteOutboxFor(it.deviceId) }
            q.deleteAllInvites()
            q.deleteAllContacts()
            q.clearEditsSent()
            q.clearEditGroups()
            q.clearEditsApplied()
            q.clearAllDaysSent()
            identity.keepForSync()
        }
        return TurnOffResult.DONE
    }

    private fun PollReport.asResult(): TurnOffResult =
        if (failure == RemoteException.Reason.OFFLINE_ONLY.name) TurnOffResult.OFFLINE_ONLY else TurnOffResult.UNREACHABLE

    /** Queues the end of every coach and student connection; [takeBack] undoes what did not go out. */
    private suspend fun sayGoodbye(): List<String> = sync.contacts().filter { it.reachable }.mapNotNull { c ->
        sync.enqueue(c, if (c.role == ContactRole.STUDENT) MessageType.REMOVE_STUDENT else MessageType.LEAVE_COACH, JsonObject(emptyMap()))
    }

    /** Turning off failed, so nothing may say later that it happened. @return true when some of [said] was still waiting */
    private fun takeBack(said: List<String>): Boolean {
        val waiting = q.waitingMessages().executeAsList().toSet()
        val unsent = said.filter { it in waiting }
        db.transaction { unsent.forEach { q.deleteMessage(it) } }
        return unsent.isNotEmpty()
    }

    /**
     * The student leaves the coach ("Stop and leave coach", UX 3.11). Without coach features of its own this phone
     * needs its identity no more, so it is turned off as a whole ([turnOff] tells the coach first). A coach who is
     * also a student, and a student with linked phones, only drop the coach and tell it.
     */
    suspend fun leaveCoach(): TurnOffResult = devices.lifecycle.withLock { dropCoach() }

    private suspend fun dropCoach(): TurnOffResult {
        val coach = sharing.coach() ?: return TurnOffResult.DONE
        // A connection broken by a restore without the phrase: there is no identity and nobody to tell.
        if (identity.state() == null) {
            q.deleteContact(coach.deviceId, ContactRole.COACH.wire)
            return TurnOffResult.DONE
        }
        val coachMode = identity.state()?.coachMode == true
        if (!coachMode && !devices.linked()) return everythingOff()
        if (coach.reachable && movedAt() == null) sync.enqueue(coach, MessageType.LEAVE_COACH, JsonObject(emptyMap()))
        q.deleteContact(coach.deviceId, ContactRole.COACH.wire)
        if (!coachMode) identity.keepForSync()
        sync.poll()
        return TurnOffResult.DONE
    }

    /**
     * "Stop syncing this phone" (§7.5): the other phones drop it, the diary stays. Without coach features and a coach
     * this phone needs its identity no more, so that goes too, on the server as well.
     */
    suspend fun stopDeviceSync(): TurnOffResult = devices.lifecycle.withLock {
        if (usedForSyncOnly()) return everythingOff()
        devices.leave()
        devices.forgetAll()
        sync.poll()
        TurnOffResult.DONE
    }

    /** Removes another phone from the list (§7.5). With the last one the identity goes too when only the sync used it. */
    suspend fun removeDevice(deviceId: String) = devices.lifecycle.withLock {
        devices.remove(deviceId)
        dropUnused()
    }

    /** "This phone was removed from your devices" was read. */
    suspend fun dismissRemoved() {
        devices.dismissRemoved()
        forgetUnusedIdentity()
    }

    /**
     * The code screen was left, or the note that this phone was removed was read: an identity made only for device sync
     * goes again when no phone is linked. Waits for a code that is still being made.
     */
    suspend fun forgetUnusedIdentity() = devices.lifecycle.withLock {
        devices.hideCode()
        dropUnused()
    }

    /**
     * At start: the app was closed while the code was on the screen, or the server could not be reached when the last
     * phone was removed. Without such a leftover nothing is sent.
     */
    suspend fun cleanUp() = devices.lifecycle.withLock { if (!devices.codeShown()) dropUnused() }

    /**
     * The app's regular poll. It may bring the news that the last other phone stopped its sync: then an identity that
     * only the sync used goes at once, not at the next start.
     */
    suspend fun poll(): PollReport = sync.poll().also { cleanUp() }

    private suspend fun dropUnused() {
        // While the note that this phone was removed is on the screen, it stays (it goes with the identity).
        if (usedForSyncOnly() && !devices.linked() && devices.removedAt() == null) everythingOff()
    }

    private fun usedForSyncOnly(): Boolean = identity.state()?.syncOnly == true

    // restore (UX 6.5, P2-DESIGN.md §6) -------------------------------------------------------------------------

    /**
     * After a restore, and at every start: a backup brings the identity row but never the seed, and Android's own
     * backup can bring the database without the Keystore key. When this installation cannot produce the keys of the
     * identity in the database, the keys are missing. A phone whose phrase was confirmed (a coach) may enter it
     * ([restoreWithPhrase]) or go on without ([withoutPhrase]); a phone that never confirmed a phrase (a student)
     * has none to enter, so its connections are marked broken at once.
     *
     * A seed that is stored but cannot be decrypted (a Keystore failure) is different: the keys are marked missing
     * and everything stops, but the seed stays, nothing is broken or replaced, and every start tries to read it
     * again. Only the user's choice ([withoutPhrase], turning off) starts over.
     *
     * @return true when the keys turned out to be missing just now
     */
    suspend fun checkKeys(): Boolean {
        val s = identity.state() ?: return false
        if (s.keysMissing) {
            if (identity.readableAgain()) sync.forgetSession()
            return false
        }
        if (identity.keys() != null) return false
        val unreadable = identity.seedStored()
        identity.markKeysMissing(keepSeed = unreadable)
        sync.forgetSession()
        if (!s.phraseConfirmed && !unreadable) withoutPhrase()
        return true
    }

    /**
     * After a backup replaced the data on this phone. Without the keys, [checkKeys] says so and the recovery phrase
     * or "I don't have the phrase" goes on from there. With them (a backup restored on the phone that made it) every
     * connection simply runs on, but the backup is older than what was here: the students' days are not in it, nor any
     * plan or answer that came since, and the relay does not bring those twice. So they are asked for again,
     * with the next poll.
     */
    suspend fun restored() {
        checkKeys()
        if (identity.state()?.keysMissing == false) askForEverythingAgain()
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
        // The old phone may still run this identity: this installation becomes the active one (§3.2).
        sync.installation.requestClaim()
        sync.forgetSession()
        askForEverythingAgain()
        sync.poll()
        return result
    }

    /**
     * After a claim or a restore, what the other installation (or this one, before the restore) took from the mailbox is not here
     * (P2-DESIGN.md §6, open question 41). The students re-send all their days and confirm their plans
     * (`resync_request`); this phone, as a student, re-sends all of its own days, asks its coach for the plans again
     * (`plans_request`) and confirms the plans it holds.
     */
    private suspend fun askForEverythingAgain() {
        q.clearAllDaysSent()
        for (student in sync.contacts().filter { it.role == ContactRole.STUDENT && it.state == ContactState.ACTIVE }) {
            sync.enqueue(student, MessageType.RESYNC_REQUEST, JsonObject(emptyMap()))
        }
        // What the coach shares of its own diary (S5-03) is not in a backup either: the coach is asked for it again.
        for (coach in sync.contacts().filter { it.role == ContactRole.COACH && it.reachable }) {
            sync.enqueue(coach, MessageType.RESYNC_REQUEST, ResyncRequestBody.serializer(), ResyncRequestBody(ContactRole.STUDENT.wire))
        }
        plans.askCoachesAgain()
        devices.askAgain()
    }

    // two installations of one identity (P2-DESIGN.md §3.2, §6) ---------------------------------------------------

    /**
     * When the server said that another installation of this identity is the active one ("Your coach connection
     * moved to another phone"); null: this phone is the active one (or has no identity). Nothing goes to the relay
     * from here while it is set.
     */
    fun movedAt(): Long? = identity.state()?.let { sync.installation.supersededAt(it.deviceId) }

    /**
     * "Use it on this phone instead": the next login claims the identity back, so the other phone stops at its next
     * login. Whatever the other phone took from the mailbox meanwhile is not here, so the students re-send their
     * days (and this phone, as a student, its own), as after a restore.
     */
    suspend fun useOnThisPhone(): PollReport {
        if (movedAt() == null) return PollReport(skipped = true)
        sync.installation.requestClaim()
        sync.forgetSession()
        askForEverythingAgain()
        return sync.poll()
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
        // The names of the rows stay: when the phones are linked again, nothing doubles.
        db.devicesQueries.deleteAllDevices()
        identity.forget()
        sync.installation.reset()
        sync.forgetSession()
    }

    /** Removes every trace of the identity and connections on this phone (plans and templates stay). */
    internal suspend fun forgetLocally() {
        db.transaction {
            q.clearOutbox()
            q.clearProcessed()
            q.deleteAllInvites()
            q.deleteAllContacts()
            q.clearEditsSent()
            q.clearEditGroups()
            q.clearEditsApplied()
            q.clearAllDaysSent()
        }
        devices.forgetAll()
        identity.forget()
        sync.installation.reset()
        sync.forgetSession()
    }
}
