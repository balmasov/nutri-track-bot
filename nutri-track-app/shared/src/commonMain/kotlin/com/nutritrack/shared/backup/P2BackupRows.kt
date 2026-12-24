// The coach-and-student tables in the backup file (format 3, docs/p2/P2-DESIGN.md §6). Public keys are base64url
// strings. Not in the backup: students' synced days, the outbox, processed ids, the seed and invite tokens (anyone
// reading the file could accept an open invite with one).
@file:Suppress("PropertyName")

package com.nutritrack.shared.backup

import com.nutritrack.shared.db.NutriDatabase
import com.nutritrack.shared.db.P2_contact
import com.nutritrack.shared.db.P2_device
import com.nutritrack.shared.db.P2_identity
import com.nutritrack.shared.db.P2_invite
import com.nutritrack.shared.db.P2_plan
import com.nutritrack.shared.db.P2_plan_version
import com.nutritrack.shared.db.P2_planned_meal
import com.nutritrack.shared.db.P2_template
import com.nutritrack.shared.db.Sync_row
import com.nutritrack.shared.p2.B64
import com.nutritrack.shared.p2.P2Invites
import com.nutritrack.shared.p2.RowKind
import kotlinx.serialization.Serializable

@Serializable
internal data class P2IdentityRow(
    val device_id: String,
    val sign_key: String,
    val box_key: String,
    val created_at: Long,
    val registered_at: Long? = null,
    val coach_mode: Long = 0,
    val display_name: String? = null,
    val phrase_confirmed_at: Long? = null,
    val phrase_recheck_at: Long? = null,
    val phrase_recheck_on: Long = 1,
    val keys_missing: Long = 0,
    /** Schema 14; absent in older files, where every identity was a coach's or a student's. */
    val sync_only: Long = 0,
)

@Serializable
internal data class P2ContactRow(
    val device_id: String,
    val role: String,
    val name: String,
    val sign_key: String,
    val box_key: String,
    val level: String,
    val recipes: Long = 0,
    val state: String,
    val since: Long,
    val state_at: Long,
    val state_sent: Long = 0,
    val last_received_at: Long? = null,
    val last_sent_at: Long? = null,
    val invite_id: String? = null,
    /** Since format 5 (S5-03): what the coach of the connection shares of its own diary. */
    val coach_level: String = "plans_only",
    val coach_level_sent: Long = 0,
    /** Since format 6 (S5-03 part 4): "Can edit my diary", as the student gave it. */
    val can_edit: Long = 0,
)

@Serializable
internal data class P2InviteRow(
    val invite_id: String,
    /** Always empty since the security fixes; older files may hold one, which a restore ignores. */
    val token: String = "",
    val created_at: Long,
    val expires_at: Long,
    val state: String,
    val state_at: Long? = null,
    val student_id: String? = null,
    val replaces: String? = null,
    val uploaded: Long = 0,
)

@Serializable
internal data class P2PlanRow(
    val plan_id: String,
    val contact_id: String,
    val role: String,
    val name: String,
    val draft_version: Long? = null,
    val sent_version: Long? = null,
    val sent_at: Long? = null,
    val received_version: Long? = null,
    val received_at: Long? = null,
    val created_at: Long,
    val updated_at: Long,
    val withdrawn_at: Long? = null,
    val withdrawn_on: String? = null,
)

@Serializable
internal data class P2PlanVersionRow(val plan_id: String, val version: Long, val start_date: String, val content: String, val created_at: Long)

@Serializable
internal data class P2TemplateRow(val template_id: String, val name: String, val content: String, val created_at: Long, val updated_at: Long)

@Serializable
internal data class P2PlannedMealRow(
    val plan_id: String,
    val local_date: String,
    val meal: String,
    val version: Long,
    val status: String,
    val entry_ids: String? = null,
    val updated_at: Long,
)

/** Another phone of this person (schema 14, device sync). Absent in older files. */
@Serializable
internal data class P2DeviceRow(
    val device_id: String,
    val name: String,
    val sign_key: String,
    val box_key: String,
    val added_at: Long,
    val since: Long,
    val history_from: String? = null,
    val state: String,
)

/** The name of a synced row (schema 14): with it a restored phone and the others still mean the same row. */
@Serializable
internal data class SyncRowRow(
    val kind: String,
    val uid: String,
    val local_id: Long? = null,
    val digest: String,
    val stamp: Long,
    val by_device: String,
    val deleted: Long = 0,
    val seq: Long = 0,
)

@Serializable
internal data class P2BackupData(
    val identity: List<P2IdentityRow> = emptyList(),
    val contacts: List<P2ContactRow> = emptyList(),
    val invites: List<P2InviteRow> = emptyList(),
    val plans: List<P2PlanRow> = emptyList(),
    val versions: List<P2PlanVersionRow> = emptyList(),
    val templates: List<P2TemplateRow> = emptyList(),
    val planned: List<P2PlannedMealRow> = emptyList(),
    val devices: List<P2DeviceRow> = emptyList(),
    val sync_rows: List<SyncRowRow> = emptyList(),
    val own_name: String? = null,
) {
    val isEmpty: Boolean
        get() = identity.isEmpty() && contacts.isEmpty() && invites.isEmpty() && plans.isEmpty() && templates.isEmpty() &&
            planned.isEmpty() && devices.isEmpty() && sync_rows.isEmpty()
}

internal object P2Backup {
    fun snapshot(db: NutriDatabase): P2BackupData {
        val q = db.backupQueries
        return P2BackupData(
            identity = q.allP2Identity().executeAsList().map {
                P2IdentityRow(it.device_id, B64.encode(it.sign_key), B64.encode(it.box_key), it.created_at, it.registered_at,
                    it.coach_mode, it.display_name, it.phrase_confirmed_at, it.phrase_recheck_at, it.phrase_recheck_on, it.keys_missing,
                    it.sync_only)
            },
            contacts = q.allP2Contacts().executeAsList().map {
                P2ContactRow(it.device_id, it.role, it.name, B64.encode(it.sign_key), B64.encode(it.box_key), it.level, it.recipes,
                    it.state, it.since, it.state_at, it.state_sent, it.last_received_at, it.last_sent_at, it.invite_id,
                    it.coach_level, it.coach_level_sent, it.can_edit)
            },
            invites = q.allP2Invites().executeAsList().map {
                P2InviteRow(it.invite_id, "", it.created_at, it.expires_at, it.state, it.state_at, it.student_id, it.replaces, it.uploaded)
            },
            plans = q.allP2Plans().executeAsList().map {
                P2PlanRow(it.plan_id, it.contact_id, it.role, it.name, it.draft_version, it.sent_version, it.sent_at,
                    it.received_version, it.received_at, it.created_at, it.updated_at, it.withdrawn_at, it.withdrawn_on)
            },
            versions = q.allP2PlanVersions().executeAsList().map { P2PlanVersionRow(it.plan_id, it.version, it.start_date, it.content, it.created_at) },
            templates = q.allP2Templates().executeAsList().map { P2TemplateRow(it.template_id, it.name, it.content, it.created_at, it.updated_at) },
            planned = q.allP2PlannedMeals().executeAsList().map {
                P2PlannedMealRow(it.plan_id, it.local_date, it.meal, it.version, it.status, it.entry_ids, it.updated_at)
            },
            devices = db.devicesQueries.devices().executeAsList().map {
                P2DeviceRow(it.device_id, it.name, B64.encode(it.sign_key), B64.encode(it.box_key), it.added_at, it.since, it.history_from, it.state)
            },
            sync_rows = db.devicesQueries.syncRows().executeAsList().map {
                SyncRowRow(it.kind, it.uid, it.local_id, it.digest, it.stamp, it.by_device, it.deleted, it.seq)
            },
            own_name = db.devicesQueries.syncState().executeAsOneOrNull()?.own_name,
        )
    }

    /** Inside the restore transaction, after [wipe]. [food]: the id here of a food id in the backup. */
    fun restore(db: NutriDatabase, d: P2BackupData, food: (Long?) -> Long?) {
        val q = db.backupQueries
        d.identity.take(1).forEach {
            q.restoreP2Identity(P2_identity(1, it.device_id, B64.decode(it.sign_key), B64.decode(it.box_key), it.created_at,
                it.registered_at, it.coach_mode, it.display_name, it.phrase_confirmed_at, it.phrase_recheck_at, it.phrase_recheck_on,
                it.keys_missing, it.sync_only))
        }
        d.contacts.forEach {
            q.restoreP2Contact(P2_contact(it.device_id, it.role, it.name, B64.decode(it.sign_key), B64.decode(it.box_key), it.level,
                it.recipes, it.state, it.since, it.state_at, it.state_sent, it.last_received_at, it.last_sent_at, it.invite_id,
                it.coach_level, it.coach_level_sent, if (it.can_edit == 1L && it.level == "full") 1L else 0L))
        }
        // Without its token an open invite cannot check an accept: it comes back expired, and P2Invites.cancelRestored
        // cancels it on the server at the next poll (pending with an empty token marks it).
        d.invites.forEach {
            val expires = if (it.state == P2Invites.STATE_PENDING) minOf(it.expires_at, it.created_at) else it.expires_at
            q.restoreP2Invite(P2_invite(it.invite_id, "", it.created_at, expires, it.state, it.state_at, it.student_id,
                it.replaces, it.uploaded))
        }
        d.plans.forEach {
            q.restoreP2Plan(P2_plan(it.plan_id, it.contact_id, it.role, it.name, it.draft_version, it.sent_version, it.sent_at,
                it.received_version, it.received_at, it.created_at, it.updated_at, it.withdrawn_at, it.withdrawn_on))
        }
        d.versions.forEach { q.restoreP2PlanVersion(P2_plan_version(it.plan_id, it.version, it.start_date, it.content, it.created_at)) }
        d.templates.forEach { q.restoreP2Template(P2_template(it.template_id, it.name, it.content, it.created_at, it.updated_at)) }
        d.planned.forEach {
            q.restoreP2PlannedMeal(P2_planned_meal(it.plan_id, it.local_date, it.meal, it.version, it.status, it.entry_ids, it.updated_at))
        }
        restoreDevices(db, d, food)
    }

    /**
     * The other phones may have changed rows since this backup: they are asked for everything, and get everything, at
     * the next poll (P2-DESIGN.md §7.4).
     */
    private fun restoreDevices(db: NutriDatabase, d: P2BackupData, food: (Long?) -> Long?) {
        val q = db.devicesQueries
        d.devices.forEach {
            q.putDevice(P2_device(it.device_id, it.name, B64.decode(it.sign_key), B64.decode(it.box_key), it.added_at, it.since,
                it.history_from, it.state, 0, 1, null, null))
        }
        val ofFoods = setOf(RowKind.PRODUCT.wire, RowKind.WEIGHT.wire)
        d.sync_rows.forEach { q.putSyncRow(Sync_row(it.kind, it.uid, if (it.kind in ofFoods) food(it.local_id) else it.local_id, it.digest, it.stamp, it.by_device, it.deleted, it.seq)) }
        if (d.devices.isEmpty() && d.own_name == null) return
        q.initSyncState()
        q.setOwnName(d.own_name)
        q.setAskAgain(1)
    }

    /** Every P2 table, children first (one statement per query: SQLDelight runs only the first of a group). */
    fun wipe(db: NutriDatabase) {
        val q = db.backupQueries
        db.devicesQueries.deleteAllDevices()
        db.devicesQueries.wipeSyncRows()
        db.devicesQueries.wipeSyncState()
        q.wipeP2_day_sent()
        q.wipeP2_student_item()
        q.wipeP2_student_day()
        q.wipeP2_planned_meal()
        q.wipeP2_plan_version()
        q.wipeP2_plan()
        q.wipeP2_template()
        q.wipeP2_outbox()
        q.wipeP2_processed()
        q.wipeP2_failing()
        q.wipeP2_edit_sent()
        q.wipeP2_edit_group()
        q.wipeP2_edit_applied()
        q.wipeP2_plans_answer()
        q.wipeP2_invite()
        q.wipeP2_contact()
        q.wipeP2_identity()
    }
}
