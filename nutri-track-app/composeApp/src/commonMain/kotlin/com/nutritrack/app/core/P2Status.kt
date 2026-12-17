package com.nutritrack.app.core

import com.nutritrack.shared.NutriCore
import com.nutritrack.shared.p2.Contact
import com.nutritrack.shared.p2.ContactRole
import com.nutritrack.shared.p2.IdentityState
import com.nutritrack.shared.p2.P2Invites

/**
 * Coach and student state for the screens, read in one go after every data change.
 *
 * @param coachActive coach mode is on and the recovery phrase is confirmed: the Students destination shows
 * @param offlineOnly the relay is blocked (offline-only mode); coach screens say so
 */
data class P2Status(
    val identity: IdentityState?,
    val coachActive: Boolean,
    val students: List<Contact>,
    val coach: Contact?,
    val offlineOnly: Boolean,
    val hasServer: Boolean,
    val recheckDue: Boolean,
    /** The coach's open invites, newest first. */
    val invites: List<P2Invites.Pending> = emptyList(),
) {
    /** Turned on but not finished: an identity exists, the phrase is not confirmed yet and coach mode is off. */
    val setupPending: Boolean get() = identity != null && !identity.coachMode && !identity.phraseConfirmed && coach == null

    companion object {
        val NONE = P2Status(null, false, emptyList(), null, offlineOnly = false, hasServer = false, recheckDue = false)

        fun of(core: NutriCore): P2Status {
            val identity = core.p2.identity.state()
            val contacts = core.p2.sync.contacts()
            return P2Status(
                identity = identity,
                coachActive = identity != null && identity.coachMode && identity.phraseConfirmed && !identity.keysMissing,
                students = contacts.filter { it.role == ContactRole.STUDENT },
                coach = contacts.firstOrNull { it.role == ContactRole.COACH },
                offlineOnly = core.appState.get().offlineOnly,
                hasServer = core.p2.hasServer,
                recheckDue = core.p2.identity.recheckDue(),
                invites = if (identity?.coachMode == true) core.p2.invites.pending() else emptyList(),
            )
        }
    }
}

/**
 * The periodic poll of the relay while coach mode is on or a coach is connected (P2-DESIGN.md §5): the platform's
 * background work (Android: WorkManager, every 15 minutes, network required). [sync] starts or stops it.
 */
interface P2Polling {
    fun sync(wanted: Boolean)

    object None : P2Polling {
        override fun sync(wanted: Boolean) = Unit
    }
}
