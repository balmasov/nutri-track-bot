package com.nutritrack.shared.p2

import com.nutritrack.shared.db.NutriDatabase
import kotlin.time.Clock

/**
 * This installation of the app (P2-DESIGN.md §3.2): a random 16-byte id, made the first time it is needed and kept in
 * `p2_installation`, which is never in a backup. Every login signs it, so the server tells two installations of one
 * identity apart: one is active, the other is answered `409 superseded`.
 */
class P2Installation(private val db: NutriDatabase, private val clock: Clock) {
    private val q get() = db.p2Queries

    /** This installation's id (made now when there is none yet). Needs [Sodium.ready]. */
    fun id(): ByteArray {
        q.installation().executeAsOneOrNull()?.let { return it.installation_id }
        q.insertInstallation(Sodium.random(ID_BYTES))
        return q.installation().executeAsOne().installation_id
    }

    /**
     * When the server answered a login of [deviceId] from here with `409 superseded`: the identity is in use on
     * another phone. Null: not superseded (or a claim is waiting to be sent).
     */
    fun supersededAt(deviceId: String): Long? {
        val row = q.installation().executeAsOneOrNull() ?: return null
        return row.superseded_at?.takeIf { row.superseded_device == deviceId && row.claim == 0L }
    }

    /** The next login claims the identity for this installation (it becomes the active one on the server). */
    fun claimPending(): Boolean = q.installation().executeAsOneOrNull()?.claim == 1L

    /** "Use it on this phone instead", or a restore with the phrase: claim with the next login. */
    fun requestClaim() {
        if (q.installation().executeAsOneOrNull() == null) q.insertInstallation(Sodium.random(ID_BYTES))
        q.setClaim(1L)
    }

    internal fun markSuperseded(deviceId: String) = q.setSuperseded(deviceId, clock.now().toEpochMilliseconds())

    /** A login went through (a claim included): this installation is the active one. */
    internal fun loggedIn() {
        val row = q.installation().executeAsOneOrNull() ?: return
        if (row.claim != 0L || row.superseded_at != null) q.clearSuperseded()
    }

    /** The identity is gone from this phone: nothing to claim and nobody superseded. The id itself stays. */
    internal fun reset() {
        if (q.installation().executeAsOneOrNull() != null) q.clearSuperseded()
    }

    companion object {
        const val ID_BYTES = 16
    }
}
