package com.nutritrack.app.core

import com.nutritrack.shared.NutriCore
import com.nutritrack.shared.p2.Contact
import com.nutritrack.shared.p2.ContactRole
import com.nutritrack.shared.p2.IdentityState
import com.nutritrack.shared.p2.LinkedDevice
import com.nutritrack.shared.p2.P2Invites
import kotlinx.datetime.LocalDate

/**
 * Coach and student state for the screens, read in one go after every data change.
 *
 * @param coachActive coach mode is on and the recovery phrase is confirmed: the Students destination shows
 * @param offlineOnly the relay is blocked (offline-only mode); coach screens say so
 */
data class P2Status(
    /**
     * The identity as coach features and a coach connection use it. Null also when there is one that only device sync
     * uses ([IdentityState.syncOnly]): for the coach screens nothing was started then.
     */
    val identity: IdentityState?,
    val coachActive: Boolean,
    val students: List<Contact>,
    val coach: Contact?,
    val offlineOnly: Boolean,
    val hasServer: Boolean,
    val recheckDue: Boolean,
    /** The coach's open invites, newest first. */
    val invites: List<P2Invites.Pending> = emptyList(),
    /** What arrived from each student, by device id (coach). */
    val days: Map<String, StudentDays> = emptyMap(),
    /** This phone's today, for "today" and "no entries for N days". */
    val today: LocalDate? = null,
    /** When the server said that another phone runs this identity now (P2-DESIGN.md §3.2); null: this one does. */
    val movedAt: Long? = null,
    /** This person's other phones (P2-DESIGN.md §7). */
    val sync: DeviceSync = DeviceSync(),
) {
    /** Coach features or a coach connection send messages through our server. */
    val coaching: Boolean get() = coachActive || coach != null

    /** Turned on but not finished: an identity exists, the phrase is not confirmed yet and coach mode is off. */
    val setupPending: Boolean get() = identity != null && !identity.coachMode && !identity.phraseConfirmed && coach == null

    companion object {
        val NONE = P2Status(null, false, emptyList(), null, offlineOnly = false, hasServer = false, recheckDue = false)

        fun of(core: NutriCore): P2Status {
            val stored = core.p2.identity.state()
            val identity = stored?.takeUnless { it.syncOnly }
            val movedAt = core.p2.movedAt()
            val contacts = core.p2.sync.contacts()
            val today = core.diary.today()
            val students = contacts.filter { it.role == ContactRole.STUDENT }
            return P2Status(
                identity = identity,
                coachActive = identity != null && identity.coachMode && identity.phraseConfirmed && !identity.keysMissing,
                students = students,
                coach = contacts.firstOrNull { it.role == ContactRole.COACH },
                offlineOnly = core.appState.get().offlineOnly,
                hasServer = core.p2.hasServer,
                recheckDue = core.p2.identity.recheckDue(),
                invites = if (identity?.coachMode == true) core.p2.invites.pending() else emptyList(),
                days = students.associate { s ->
                    val day = core.p2.days.day(s.deviceId, today)
                    s.deviceId to StudentDays(day?.kcal, day?.entries ?: 0, core.p2.days.lastDayWithEntries(s.deviceId), core.p2.days.lastUpdate(s.deviceId))
                },
                today = today,
                movedAt = movedAt.takeIf { identity != null },
                sync = DeviceSync(
                    devices = core.p2.devices.devices(),
                    ownName = core.p2.devices.ownName(),
                    removedAt = core.p2.devices.removedAt(),
                    linkLost = core.p2.devices.linkLost(),
                    problem = when {
                        stored?.keysMissing == true -> if (identity != null) DeviceSync.Problem.RESTORE else DeviceSync.Problem.KEYS
                        movedAt != null -> if (identity != null) DeviceSync.Problem.MOVED else DeviceSync.Problem.ELSEWHERE
                        else -> null
                    },
                ),
            )
        }
    }
}

/**
 * Device sync for the screens.
 *
 * @param devices   the other phones of this person; empty: sync is off
 * @param ownName   what the other phones call this one
 * @param removedAt another phone removed this one (epoch ms), until the note is dismissed
 * @param linkLost  restored from a backup of a linked phone: the phones have to be linked again
 */
data class DeviceSync(
    val devices: List<LinkedDevice> = emptyList(),
    val ownName: String? = null,
    val removedAt: Long? = null,
    val linkLost: Boolean = false,
    val problem: Problem? = null,
) {
    /** Why this phone can neither be linked nor sync now. */
    enum class Problem {
        /** The coach identity waits for its recovery phrase after a restore. */
        RESTORE,

        /** The coach identity runs on another phone now. */
        MOVED,

        /** The keys of an identity that only the sync uses cannot be read. */
        KEYS,

        /** An identity that only the sync uses runs on another phone now. */
        ELSEWHERE,
    }

    val on: Boolean get() = devices.isNotEmpty()

    /** There is something to see also in a build without a server. */
    val any: Boolean get() = on || removedAt != null || linkLost
}

/** A student's days as the list needs them: today's kcal and entries, the last day with entries, the last update. */
data class StudentDays(val todayKcal: Double?, val todayEntries: Int, val lastEntry: LocalDate?, val lastUpdate: Long?)

/**
 * The periodic poll of the relay while coach mode is on, a coach is connected or phones are linked (P2-DESIGN.md §5):
 * the platform's background work (Android: WorkManager, every 15 minutes, network required). [sync] starts or stops it.
 */
interface P2Polling {
    fun sync(wanted: Boolean)

    object None : P2Polling {
        override fun sync(wanted: Boolean) = Unit
    }
}
