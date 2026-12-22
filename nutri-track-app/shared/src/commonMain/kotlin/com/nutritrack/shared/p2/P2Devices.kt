package com.nutritrack.shared.p2

import com.nutritrack.shared.db.NutriDatabase
import com.nutritrack.shared.db.P2_device
import com.nutritrack.shared.net.RemoteException
import com.nutritrack.shared.p2.P2Invites.Companion.constantTimeEquals
import com.nutritrack.shared.p2.envelope.Envelopes
import com.nutritrack.shared.p2.envelope.MessageType
import com.nutritrack.shared.p2.identity.KeyDerivation
import com.nutritrack.shared.p2.identity.P2Keys
import com.nutritrack.shared.p2.identity.PublicKeys
import com.nutritrack.shared.p2.relay.RelayRefused
import kotlinx.coroutines.CancellationException
import kotlinx.datetime.LocalDate
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlin.time.Clock
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.minutes

/** Another phone of this person (a `p2_device` row). */
data class LinkedDevice(
    val deviceId: String,
    val name: String,
    val keys: PublicKeys,
    val addedAt: Long,
    /** When something last came from it (epoch ms). */
    val lastActiveAt: Long?,
    /** False: its identity is gone from the relay, nothing reaches it any more. */
    val reachable: Boolean,
    internal val since: Long,
    internal val historyFrom: String?,
    internal val sentSeq: Long,
    internal val everything: Boolean,
)

private fun P2_device.toDevice() = LinkedDevice(
    device_id, name, PublicKeys(sign_key, box_key), added_at, last_received_at, state == "active", since, history_from, sent_seq, everything == 1L,
)

@Serializable
internal data class DeviceBody(val id: String, val signKey: String, val boxKey: String, val name: String, val added: Long)

@Serializable
internal data class LinkOfferBody(
    val proof: String,
    val signKey: String,
    val boxKey: String,
    /** What the offering phone is called, and what the new one is called from now on. */
    val name: String,
    val yourName: String,
    val historyFrom: String? = null,
    val devices: List<DeviceBody> = emptyList(),
)

@Serializable
internal data class DeviceAddedBody(val device: DeviceBody, val historyFrom: String? = null)

@Serializable
internal data class DeviceRemovedBody(val id: String)

/**
 * Device sync (P2-DESIGN.md §7, UX 6.5): links this person's phones to each other, keeps their list, and exchanges
 * their own rows ([OwnRows]). Nothing here runs or sends anything until a phone is linked or a code is shown.
 */
class P2Devices internal constructor(
    private val db: NutriDatabase,
    private val identity: P2Identity,
    private val sync: P2Sync,
    private val clock: Clock,
) {
    private val q get() = db.p2Queries
    private val d get() = db.devicesQueries
    private val rows = OwnRows(db, clock)

    fun devices(): List<LinkedDevice> = d.devices().executeAsList().map { it.toDevice() }

    internal fun device(deviceId: String): LinkedDevice? = d.device(deviceId).executeAsOneOrNull()?.toDevice()

    fun linked(): Boolean = d.deviceCount().executeAsOne() > 0

    /** What the other phones call this one. */
    fun ownName(): String? = d.syncState().executeAsOneOrNull()?.own_name

    /** When another phone removed this one from the list, until [dismissRemoved]. */
    fun removedAt(): Long? = d.syncState().executeAsOneOrNull()?.removed_at

    fun dismissRemoved() = d.setRemovedAt(null)

    // the new phone ----------------------------------------------------------------------------------------------

    private class Shown(val code: LinkCode, val until: Long)

    private var shown: Shown? = null

    sealed interface Code {
        /** Show [text] as a QR code until [expiresAt] (epoch ms) and poll meanwhile. */
        data class Ready(val text: String, val expiresAt: Long) : Code

        data class Failed(val problem: RelayProblem) : Code
    }

    /**
     * "Show a code on this phone": makes this phone's identity if it has none and registers it with the relay, so that
     * the other phone's offer can reach it. The code is good for [CODE_LIFETIME] and for one phone.
     */
    suspend fun showCode(): Code {
        val keys = identity.ensure(null) ?: return Code.Failed(RelayProblem.REFUSED)
        try {
            sync.authed { _, _ -> }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (e !is RemoteException && e !is RelayRefused) throw e
            return Code.Failed(e.relayProblem())
        }
        val until = clock.now().toEpochMilliseconds() + CODE_LIFETIME.inWholeMilliseconds
        val code = LinkCode.create(keys.public)
        shown = Shown(code, until)
        return Code.Ready(code.text, until)
    }

    /** The screen was left: the code is worth nothing from now on. */
    fun hideCode() {
        shown = null
    }

    internal fun codeShown(): Boolean = activeCode() != null

    private fun activeCode(): LinkCode? = shown?.takeIf { it.until > clock.now().toEpochMilliseconds() }?.code

    // the existing phone -----------------------------------------------------------------------------------------

    sealed interface Scanned {
        data class Ok(val code: LinkCode) : Scanned

        data object NotACode : Scanned

        /** This phone's own code. */
        data object Own : Scanned

        /** It is the coach or a student of this phone: a phone is one or the other. */
        data class Contact(val name: String) : Scanned

        data object AlreadyLinked : Scanned

        data object TooMany : Scanned
    }

    /** What the scanner read; nothing is sent yet. */
    suspend fun scanned(text: String): Scanned {
        Sodium.ready()
        val code = LinkCode.read(text) ?: return Scanned.NotACode
        val id = code.keys.deviceId
        if (id == identity.state()?.deviceId) return Scanned.Own
        sync.contact(id)?.takeIf { it.state != ContactState.GONE }?.let { return Scanned.Contact(it.name) }
        if (device(id)?.reachable == true) return Scanned.AlreadyLinked
        if (devices().size >= MAX_OTHERS) return Scanned.TooMany
        return Scanned.Ok(code)
    }

    sealed interface Linked {
        data object Done : Linked

        /** The other phone is no longer there (its code was closed long ago). */
        data object Gone : Linked

        data class Failed(val problem: RelayProblem) : Linked
    }

    /**
     * Links the phone whose code was scanned, called [name] from now on; this phone is called [ownName] there.
     * [historyFrom]: null for the whole diary, else the first day that is synced. When the offer does not reach the
     * relay, nothing stays behind.
     */
    suspend fun link(code: LinkCode, name: String, ownName: String, historyFrom: LocalDate?): Linked {
        val hadIdentity = identity.state() != null
        val keys = identity.ensure(null) ?: return Linked.Failed(RelayProblem.REFUSED)
        val id = code.keys.deviceId
        val now = clock.now().toEpochMilliseconds()
        val others = devices().filter { it.deviceId != id }
        db.transaction {
            d.initSyncState()
            if (this@P2Devices.ownName() == null) d.setOwnName(ownName.clean())
            d.setRemovedAt(null)
            put(id, name.clean(), code.keys, now, historyFrom?.toString(), everything = true)
            val offer = LinkOfferBody(
                code.proof(keys.public), B64.encode(keys.signPublic), B64.encode(keys.boxPublic), this@P2Devices.ownName() ?: ownName.clean(),
                name.clean(), historyFrom?.toString(), others.filter { it.reachable }.map { it.toBody() },
            )
            send(keys, id, code.keys, MessageType.LINK_OFFER, LinkOfferBody.serializer(), offer)
        }
        val report = sync.poll()
        val waiting = q.outboxOf(id).executeAsList().any { it == MessageType.LINK_OFFER }
        val gone = device(id)?.reachable != true
        if (waiting || gone) {
            forgetDevice(id)
            if (!hadIdentity && !linked()) identity.forget().also { sync.forgetSession() }
            return if (gone) Linked.Gone else Linked.Failed(report.problem())
        }
        val added = DeviceAddedBody(device(id)!!.toBody(), historyFrom?.toString())
        others.filter { it.reachable }.forEach { send(keys, it, MessageType.DEVICE_ADDED, DeviceAddedBody.serializer(), added) }
        if (others.isNotEmpty()) sync.poll()
        return Linked.Done
    }

    /** Removes another phone: it and the others are told, and nothing goes to it any more. What it has stays on it. */
    suspend fun remove(deviceId: String) {
        val keys = identity.keys()
        if (keys != null) {
            val body = DeviceRemovedBody(deviceId)
            // Rows still waiting for it are not sent any more; only the note that it was removed goes.
            q.deleteOutboxFor(deviceId)
            devices().filter { it.reachable }.forEach { send(keys, it, MessageType.DEVICE_REMOVED, DeviceRemovedBody.serializer(), body) }
        }
        d.deleteDevice(deviceId)
        sync.poll()
    }

    fun rename(deviceId: String, name: String) {
        device(deviceId)?.let { d.renameDevice(name.clean(), deviceId) }
    }

    /** "Stop syncing this phone": the others drop it; the diary stays here. The caller cleans up the identity. */
    internal suspend fun leave() {
        val keys = identity.keys()
        if (keys != null) {
            val body = DeviceRemovedBody(keys.deviceId)
            devices().filter { it.reachable }.forEach { send(keys, it, MessageType.DEVICE_REMOVED, DeviceRemovedBody.serializer(), body) }
        }
    }

    /** This phone may have missed messages (a restore, a claim): every linked phone is asked for all of its rows. */
    internal fun askAgain() {
        if (!linked()) return
        d.initSyncState()
        d.setAskAgain(1)
        devices().forEach { d.sendEverything(it.deviceId) }
    }

    /** Forgets the linked phones and what was synced with them; the diary stays. */
    internal fun forgetAll() {
        shown = null
        db.transaction {
            d.deleteAllDevices()
            d.wipeSyncRows()
            d.wipeSyncState()
        }
    }

    // sending ----------------------------------------------------------------------------------------------------

    /** Before every poll: queues what changed here, for each linked phone. */
    internal suspend fun queueChanged() {
        val keys = identity.keys() ?: return
        if (!linked()) return
        val now = clock.now().toEpochMilliseconds()
        db.transaction {
            d.initSyncState()
            val state = d.syncState().executeAsOne()
            // The relay keeps messages for 30 days: after a longer silence some are lost, so everything is sent again.
            val missed = state.polled_at?.let { now - it > MISSED_AFTER.inWholeMilliseconds } == true
            if (missed || state.ask_again == 1L) {
                devices().filter { it.reachable }.forEach { send(keys, it, MessageType.ROWS_REQUEST, JsonObject(emptyMap())) }
                d.setAskAgain(0)
                d.setPolledAt(now)
            }
        }
        queueChanged(keys)
    }

    private fun queueChanged(keys: P2Keys) = db.transaction {
        for (device in devices().filter { it.reachable }) {
            val sending = rows.changes(keys.deviceId, device.sentSeq, device.everything, device.historyFrom)
            sending.parts.forEach { send(keys, device, MessageType.OWN_ROWS, OwnRowsBody.serializer(), it) }
            if (device.everything || sending.seq != device.sentSeq) d.deviceQueued(sending.seq, device.deviceId)
        }
    }

    /** After a complete poll. */
    internal fun polled() {
        if (linked()) d.setPolledAt(clock.now().toEpochMilliseconds())
    }

    private fun <T> send(keys: P2Keys, to: LinkedDevice, type: String, serializer: KSerializer<T>, body: T) =
        send(keys, to.deviceId, to.keys, type, serializer, body)

    private fun <T> send(keys: P2Keys, id: String, to: PublicKeys, type: String, serializer: KSerializer<T>, body: T) {
        sync.enqueue(keys, id, to, type, Envelopes.JSON.encodeToJsonElement(serializer, body).jsonObject)
    }

    private fun send(keys: P2Keys, to: LinkedDevice, type: String, body: JsonObject) {
        sync.enqueue(keys, to.deviceId, to.keys, type, body)
    }

    // receiving --------------------------------------------------------------------------------------------------

    internal fun register() {
        sync.register(MessageType.LINK_OFFER) { onOffer(it) }
        sync.register(MessageType.LINK_DONE) { }
        sync.register(MessageType.DEVICE_ADDED) { onAdded(it) }
        sync.register(MessageType.DEVICE_REMOVED) { onRemoved(it) }
        sync.register(MessageType.ROWS_REQUEST) { m ->
            m.device?.let { d.sendEverything(it.deviceId) }
            queueChanged(m.keys)
        }
        sync.register(MessageType.OWN_ROWS) { m ->
            if (m.device != null) rows.apply(m.keys.deviceId, m.body(OwnRowsBody.serializer()))
        }
    }

    /**
     * New phone: an offer is believed only while the code is shown, from whoever read it from the screen: the proof
     * covers the sender's keys (as the server reported them) and this phone's id.
     */
    private fun onOffer(m: Incoming) {
        val code = activeCode() ?: return
        val body = m.body(LinkOfferBody.serializer())
        val sender = m.senderKeys
        if (!sender.signKey.contentEquals(B64.decode(body.signKey)) || !sender.boxKey.contentEquals(B64.decode(body.boxKey))) return
        if (!KeyDerivation.isDeviceId(m.plain.from) || sender.deviceId != m.plain.from) return
        if (!constantTimeEquals(code.proof(sender), body.proof)) return
        if (m.contact != null) return
        val from = body.historyFrom?.let { LocalDate.parse(it).toString() }
        val now = clock.now().toEpochMilliseconds()
        shown = null
        d.initSyncState()
        d.setOwnName(body.yourName.clean())
        d.setRemovedAt(null)
        d.setPolledAt(now)
        put(m.plain.from, body.name.clean(), sender, minOf(now, m.plain.sent), from, everything = false)
        for (other in body.devices.take(MAX_OTHERS - 1)) add(other, from, m.keys.deviceId)
        sync.enqueue(m.keys, m.plain.from, sender, MessageType.LINK_DONE, JsonObject(emptyMap()))
        queueChanged(m.keys)
    }

    private fun onAdded(m: Incoming) {
        if (m.device == null) return
        val body = m.body(DeviceAddedBody.serializer())
        if (devices().size >= MAX_OTHERS) return
        add(body.device, body.historyFrom?.let { LocalDate.parse(it).toString() }, m.keys.deviceId)
        queueChanged(m.keys)
    }

    /** A phone that a linked phone vouches for; its id must be the one of its keys, and it is nobody known here. */
    private fun add(other: DeviceBody, historyFrom: String?, self: String) {
        val keys = PublicKeys(B64.decode(other.signKey), B64.decode(other.boxKey))
        if (keys.deviceId != other.id || other.id == self || device(other.id) != null || sync.contact(other.id) != null) return
        put(other.id, other.name.clean(), keys, minOf(other.added, clock.now().toEpochMilliseconds()), historyFrom, everything = false)
    }

    private fun onRemoved(m: Incoming) {
        if (m.device == null) return
        val id = m.body(DeviceRemovedBody.serializer()).id
        if (id != m.keys.deviceId) return forgetDevice(id)
        // This phone was removed. Its diary stays; the connection to the others is over.
        devices().forEach { q.deleteOutboxFor(it.deviceId) }
        forgetAll()
        d.initSyncState()
        d.setRemovedAt(clock.now().toEpochMilliseconds())
    }

    private fun forgetDevice(id: String) = db.transaction {
        q.deleteOutboxFor(id)
        d.deleteDevice(id)
    }

    private fun put(id: String, name: String, keys: PublicKeys, since: Long, historyFrom: String?, everything: Boolean) = d.putDevice(
        P2_device(id, name, keys.signKey, keys.boxKey, clock.now().toEpochMilliseconds(), since, historyFrom, "active", 0, if (everything) 1 else 0, null, null),
    )

    private fun LinkedDevice.toBody() = DeviceBody(deviceId, B64.encode(keys.signKey), B64.encode(keys.boxKey), name, addedAt)

    private fun String.clean() = trim().take(P2Invites.MAX_NAME)

    companion object {
        /** Phones besides this one. */
        const val MAX_OTHERS = 4
        val CODE_LIFETIME = 5.minutes
        val MISSED_AFTER = 25.days

        /** The messages between linked phones; nobody else may send them, and linked phones send no others. */
        internal val TYPES = setOf(
            MessageType.LINK_OFFER, MessageType.LINK_DONE, MessageType.DEVICE_ADDED, MessageType.DEVICE_REMOVED, MessageType.ROWS_REQUEST,
            MessageType.OWN_ROWS,
        )
    }
}
