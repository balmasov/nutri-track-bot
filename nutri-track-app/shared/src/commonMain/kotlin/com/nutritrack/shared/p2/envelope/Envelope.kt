package com.nutritrack.shared.p2.envelope

import com.ionspin.kotlin.crypto.box.Box
import com.ionspin.kotlin.crypto.util.LibsodiumUtil
import com.nutritrack.shared.p2.Sodium
import com.nutritrack.shared.p2.identity.KeyDerivation
import com.nutritrack.shared.p2.identity.P2Keys
import com.nutritrack.shared.p2.identity.PublicKeys
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject

/** The plaintext of an envelope (§2.2). [body] depends on [type] (§4, [MessageType]). */
@Serializable
data class Plain(
    val v: Int = 1,
    val type: String,
    val from: String,
    val to: String,
    val id: String,
    val sent: Long,
    val body: JsonObject,
)

/** The message types of §4. Unknown types are acked and ignored (a newer app may send more). */
object MessageType {
    const val INVITE_ACCEPT = "invite_accept"
    const val ACCESS_CHANGE = "access_change"
    const val STOP_SHARING = "stop_sharing"
    const val LEAVE_COACH = "leave_coach"
    const val REMOVE_STUDENT = "remove_student"
    const val RESYNC_REQUEST = "resync_request"
    const val DAY_SYNC = "day_sync"
    const val PLAN = "plan"
    const val PLAN_RECEIVED = "plan_received"
    const val PLAN_WITHDRAW = "plan_withdraw"
    const val PLANS_REQUEST = "plans_request"

    // The coach changes the student's diary (§4.4, S5-03 part 4).
    const val DIARY_EDIT = "diary_edit"
    const val DIARY_EDIT_RESULT = "diary_edit_result"

    // Between one person's phones (§7.3).
    const val LINK_OFFER = "link_offer"
    const val LINK_DONE = "link_done"
    const val DEVICE_ADDED = "device_added"
    const val DEVICE_REMOVED = "device_removed"
    const val ROWS_REQUEST = "rows_request"
    const val OWN_ROWS = "own_rows"
}

/** Why an envelope was refused; the message is acked and dropped either way. */
class EnvelopeException(message: String) : Exception(message)

/**
 * Sealing and opening envelopes (§2.2):
 * `wire = nonce(24) || crypto_box_easy(sodium_pad(sig(64) || P, 1024), nonce, recipientBox, senderBoxSecret)`.
 * Needs [Sodium.ready].
 */
@OptIn(ExperimentalUnsignedTypes::class)
object Envelopes {
    const val BLOCK = 1024
    const val NONCE_BYTES = 24
    const val MAC_BYTES = 16
    const val SIGNATURE_BYTES = 64

    /** The largest wire size the relay takes (256 KiB). */
    const val MAX_WIRE = 256 * 1024

    /** The largest padded plaintext that still fits [MAX_WIRE]. */
    const val MAX_PADDED = ((MAX_WIRE - NONCE_BYTES - MAC_BYTES) / BLOCK) * BLOCK

    val JSON = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        explicitNulls = false
    }

    /** The wire size of a plaintext of [plainBytes] bytes: what the server sees. */
    fun wireSize(plainBytes: Int): Int {
        val framed = SIGNATURE_BYTES + plainBytes
        val padded = (framed / BLOCK + 1) * BLOCK // sodium_pad always adds at least the 0x80 byte
        return NONCE_BYTES + MAC_BYTES + padded
    }

    fun encode(plain: Plain): ByteArray = JSON.encodeToString(Plain.serializer(), plain).encodeToByteArray()

    /** @throws EnvelopeException when the message would be larger than [MAX_WIRE] (the caller splits it) */
    fun seal(plain: Plain, sender: P2Keys, recipient: PublicKeys, nonce: ByteArray = Sodium.random(NONCE_BYTES)): ByteArray {
        require(plain.from == sender.deviceId) { "from must be this device" }
        require(plain.to == recipient.deviceId) { "to must be the recipient" }
        val p = encode(plain)
        if (wireSize(p.size) > MAX_WIRE) throw EnvelopeException("too large: ${p.size} bytes")
        val frame = sender.sign(p) + p
        val padded = LibsodiumUtil.pad(frame.asUByteArray(), BLOCK)
        val box = Box.easy(padded, nonce.asUByteArray(), recipient.boxKey.asUByteArray(), sender.boxSecret.asUByteArray())
        return nonce + box.asByteArray()
    }

    /**
     * Opens what [senderId] (as the server reports it) sent to [recipient], with the sender's keys from the contacts
     * table, and checks the signature, `from` and `to`.
     *
     * @throws EnvelopeException on any failure
     */
    fun open(wire: ByteArray, senderId: String, sender: PublicKeys, recipient: P2Keys): Plain {
        if (sender.deviceId != senderId) throw EnvelopeException("the sender's keys are not this device id")
        if (wire.size < NONCE_BYTES + MAC_BYTES + BLOCK || wire.size > MAX_WIRE) throw EnvelopeException("bad size")
        val nonce = wire.copyOfRange(0, NONCE_BYTES).asUByteArray()
        val box = wire.copyOfRange(NONCE_BYTES, wire.size).asUByteArray()
        val padded = try {
            Box.openEasy(box, nonce, sender.boxKey.asUByteArray(), recipient.boxSecret.asUByteArray())
        } catch (e: Exception) {
            throw EnvelopeException("cannot open")
        }
        val frame = try {
            LibsodiumUtil.unpad(padded, BLOCK).asByteArray()
        } catch (e: Exception) {
            throw EnvelopeException("bad padding")
        }
        if (frame.size <= SIGNATURE_BYTES) throw EnvelopeException("too short")
        val signature = frame.copyOfRange(0, SIGNATURE_BYTES)
        val p = frame.copyOfRange(SIGNATURE_BYTES, frame.size)
        if (!KeyDerivation.verify(signature, p, sender.signKey)) throw EnvelopeException("bad signature")
        val plain = try {
            JSON.decodeFromString(Plain.serializer(), p.decodeToString())
        } catch (e: Exception) {
            throw EnvelopeException("bad plaintext")
        }
        if (plain.from != senderId) throw EnvelopeException("from does not match the sender")
        if (plain.to != recipient.deviceId) throw EnvelopeException("not for this device")
        if (plain.v != 1) throw EnvelopeException("unknown version ${plain.v}")
        return plain
    }
}

/** Access levels of §4 (UX 3.11): the student's choice, least first. */
enum class AccessLevel(val wire: String) {
    PLANS_ONLY("plans_only"),
    TOTALS("totals"),
    FULL("full"),
    ;

    companion object {
        fun of(wire: String): AccessLevel = entries.firstOrNull { it.wire == wire } ?: PLANS_ONLY
    }
}

@Serializable
data class InviteAcceptBody(
    val inviteId: String,
    val proof: String,
    val name: String,
    val signKey: String,
    val boxKey: String,
    val level: String,
    val recipes: Boolean = false,
    /** "Can edit my diary" (S5-03 part 4); counts only with the full diary. */
    val edit: Boolean = false,
)

/**
 * `access_change`. [role]: the sender's role in the connection. Absent: the student changes what its coach sees of
 * the student's diary. `coach` (S5-03): the coach changes what this student sees of the coach's own diary.
 * [edit]: from the student, "Can edit my diary" (S5-03 part 4); it counts only with the full diary.
 */
@Serializable
data class AccessChangeBody(val level: String, val recipes: Boolean = false, val role: String? = null, val edit: Boolean = false)

/** `resync_request`. [role] absent: the coach asks the student for its days again; `student`: the student asks the coach. */
@Serializable
data class ResyncRequestBody(val role: String? = null)

@Serializable
data class PlanReceivedBody(val planId: String, val version: Int)

/** `plan_withdraw` (§4.2): the coach takes back the plan, this version and older. */
@Serializable
data class PlanWithdrawBody(val planId: String, val version: Int)

@Serializable
data class Macros(
    val kcal: Double? = null,
    val protein: Double? = null,
    val fat: Double? = null,
    val carbs: Double? = null,
)

@Serializable
data class SyncedItem(
    val meal: String,
    val name: String,
    val grams: Double? = null,
    val kcal: Double? = null,
    val protein: Double? = null,
    val fat: Double? = null,
    val carbs: Double? = null,
    val loggedAt: Long? = null,
    /** The entry's name in the sender's diary (a UUID); only for a coach who may edit the diary (S5-03 part 4). */
    val id: String? = null,
)

/**
 * One operation of a `diary_edit` (§4.4). [id]: the entry's UUID; a new one for `add`.
 *
 * - `add`: [date], [meal] and [name], and what is known of [grams] (in [unit]: absent for grams, `ml`), [kcal],
 *   [protein], [fat] and [carbs]: a snapshot, as a copy is.
 * - `change`: [set] names what changes. `meal`: the entry moves to [meal]. `grams`: the amount becomes [grams] and
 *   the student's phone scales the entry's own values. `values`: [kcal] and the macros replace the entry's (typed
 *   by hand). `food`: another food in its place: [name], [grams] and the values, all as given.
 * - `delete`: nothing else.
 */
@Serializable
data class EditOp(
    val op: String,
    val id: String,
    val date: String? = null,
    val meal: String? = null,
    val name: String? = null,
    val grams: Double? = null,
    val unit: String? = null,
    val kcal: Double? = null,
    val protein: Double? = null,
    val fat: Double? = null,
    val carbs: Double? = null,
    val set: List<String> = emptyList(),
) {
    companion object {
        const val ADD = "add"
        const val CHANGE = "change"
        const val DELETE = "delete"

        const val SET_MEAL = "meal"
        const val SET_GRAMS = "grams"
        const val SET_VALUES = "values"
        const val SET_FOOD = "food"
    }
}

/**
 * `diary_edit` (§4.4), from a coach to a student: what the coach changes in the student's diary. A big batch goes
 * in several messages with the same [batchId]; each is applied and answered on its own.
 */
@Serializable
data class DiaryEditBody(val batchId: String, val part: Int = 1, val parts: Int = 1, val ops: List<EditOp>) {
    companion object {
        /** Operations in one message; a message with more is dropped. */
        const val MAX_OPS = 200
    }
}

/** What became of the [i]-th operation of a `diary_edit`: applied when [skip] is absent, else why it was not. */
@Serializable
data class EditOutcome(val i: Int, val skip: String? = null) {
    companion object {
        /** The entry is not in the diary (any more). */
        const val ENTRY_GONE = "entry_gone"

        /** The student has not allowed editing, or took it back. */
        const val PERMISSION_OFF = "permission_off"

        /** The day is outside what a coach may write: too long ago or too far ahead. */
        const val DATE_TOO_FAR = "date_too_far"

        /** The operation makes no sense: a name that is taken, no name, a number that is not one. */
        const val INVALID = "invalid"
    }
}

/** `diary_edit_result` (§4.4), from the student: one outcome for each operation of that part. */
@Serializable
data class DiaryEditResultBody(val batchId: String, val part: Int = 1, val results: List<EditOutcome>)

@Serializable
data class SyncedDay(
    val date: String,
    val kcal: Double? = null,
    val protein: Double? = null,
    val fat: Double? = null,
    val carbs: Double? = null,
    val incomplete: Boolean = false,
    val entries: Int = 0,
    val items: List<SyncedItem>? = null,
)

/** `day_sync`. [role]: the sender's role in the connection; absent: a student's days for its coach, `coach` (S5-03): the coach's own. */
@Serializable
data class DaySyncBody(
    val level: String,
    val complete: Boolean = false,
    val syncId: String,
    val part: Int = 1,
    val parts: Int = 1,
    val days: List<SyncedDay>,
    val role: String? = null,
)

@Serializable
data class PlanDish(
    val name: String,
    val grams: Double,
    val per100g: Macros,
)

@Serializable
data class PlanMeal(
    val meal: String,
    /** `dishes` or `targets` */
    val kind: String,
    val dishes: List<PlanDish> = emptyList(),
    val targets: Macros? = null,
)

@Serializable
data class PlanDay(
    val day: Int,
    val targets: Macros? = null,
    val meals: List<PlanMeal> = emptyList(),
)

@Serializable
data class PlanBody(
    val planId: String,
    val version: Int,
    val name: String,
    val startDate: String,
    val days: List<PlanDay>,
) {
    companion object {
        const val MAX_DAYS = 14
        const val DISHES = "dishes"
        const val TARGETS = "targets"
    }
}

/** The invite payload of §2.3, inside the secretbox. */
@Serializable
data class InvitePayload(
    val v: Int = 1,
    val coach: String,
    val signKey: String,
    val boxKey: String,
    val name: String,
    val created: Long,
    /**
     * "Invite again": the coach says this is a new connection that replaces a lost one (UX 6.5). A student who has
     * a coach on another device may then accept it after a warning, instead of having to leave first.
     */
    val renew: Boolean = false,
)

@Serializable
internal data class EmptyBody(@SerialName("_") val unused: Int? = null)
