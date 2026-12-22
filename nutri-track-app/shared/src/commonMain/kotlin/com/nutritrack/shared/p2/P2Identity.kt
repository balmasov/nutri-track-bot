package com.nutritrack.shared.p2

import com.nutritrack.shared.db.NutriDatabase
import com.nutritrack.shared.db.P2_identity
import com.nutritrack.shared.p2.identity.Bip39
import com.nutritrack.shared.p2.identity.KeyDerivation
import com.nutritrack.shared.p2.identity.P2Keys
import com.nutritrack.shared.p2.identity.SeedVault
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.time.Clock
import kotlin.time.Duration.Companion.days

/** The identity row as the screens need it. */
data class IdentityState(
    val deviceId: String,
    val registered: Boolean,
    val coachMode: Boolean,
    val displayName: String?,
    val phraseConfirmed: Boolean,
    /** Epoch ms when the occasional re-check of the phrase is due; null: not scheduled. */
    val phraseRecheckAt: Long?,
    val phraseRecheckOn: Boolean,
    /** Restored without the phrase: there are no keys; every connection is broken. */
    val keysMissing: Boolean,
    /** Epoch ms when the identity was made (coach features turned on, or the first invite accepted). */
    val createdAt: Long = 0,
    /** Epoch ms when the phrase was last confirmed; null: never. */
    val phraseConfirmedAt: Long? = null,
)

internal fun P2_identity.toState() = IdentityState(
    deviceId = device_id,
    registered = registered_at != null,
    coachMode = coach_mode == 1L,
    displayName = display_name,
    phraseConfirmed = phrase_confirmed_at != null,
    phraseRecheckAt = phrase_recheck_at,
    phraseRecheckOn = phrase_recheck_on == 1L,
    keysMissing = keys_missing == 1L,
    createdAt = created_at,
    phraseConfirmedAt = phrase_confirmed_at,
)

/**
 * This installation's identity (§2.1): the seed in the [SeedVault], the public half in `p2_identity`. Nothing
 * here talks to the server.
 */
class P2Identity(private val db: NutriDatabase, private val vault: SeedVault, private val clock: Clock) {
    private val q get() = db.p2Queries
    private val lock = Mutex()
    private var cached: P2Keys? = null

    fun state(): IdentityState? = q.identity().executeAsOneOrNull()?.toState()

    /**
     * The key pairs, or null when there is no identity or its seed is not in the vault (a restore without the
     * phrase). The seed must give the device id of the row; otherwise the row is from another seed and null comes
     * back too.
     */
    suspend fun keys(): P2Keys? = lock.withLock {
        val row = q.identity().executeAsOneOrNull() ?: return@withLock null.also { cached = null }
        cached?.takeIf { it.deviceId == row.device_id }?.let { return@withLock it }
        Sodium.ready()
        val seed = vault.load() ?: return@withLock null
        KeyDerivation.fromSeed(seed).takeIf { it.deviceId == row.device_id }.also { cached = it }
    }

    /** A new identity (a new seed in the vault, a new row). Replaces any old one. */
    suspend fun create(displayName: String?, coachMode: Boolean): P2Keys = lock.withLock {
        Sodium.ready()
        val keys = KeyDerivation.fromSeed(KeyDerivation.newSeed())
        vault.save(keys.seed)
        q.insertIdentity(keys.deviceId, keys.signPublic, keys.boxPublic, clock.now().toEpochMilliseconds(),
            if (coachMode) 1L else 0L, displayName)
        cached = keys
        keys
    }

    /** The identity's keys, made first when there is none (a student accepting an invite). */
    suspend fun ensure(displayName: String?): P2Keys {
        keys()?.let { return it }
        return create(displayName, coachMode = false)
    }

    /** Result of entering the phrase after a restore. */
    enum class PhraseResult { RESTORED, WRONG_PHRASE, OTHER_IDENTITY, INVALID }

    /**
     * Puts the seed of [phrase] back into the vault. Valid only for the identity in the database (the backup's):
     * the phrase must give its device id. With no identity row, it becomes the identity.
     */
    suspend fun restore(phrase: String): PhraseResult = lock.withLock {
        Sodium.ready()
        val check = Bip39.check(phrase) as? Bip39.Check.Valid ?: return@withLock PhraseResult.INVALID
        val keys = KeyDerivation.fromSeed(check.seed)
        val row = q.identity().executeAsOneOrNull()
        if (row == null) {
            vault.save(keys.seed)
            q.insertIdentity(keys.deviceId, keys.signPublic, keys.boxPublic, clock.now().toEpochMilliseconds(), 0L, null)
            q.setPhraseConfirmed(clock.now().toEpochMilliseconds(), null)
            cached = keys
            return@withLock PhraseResult.RESTORED
        }
        if (keys.deviceId != row.device_id) return@withLock PhraseResult.OTHER_IDENTITY
        vault.save(keys.seed)
        q.setKeysMissing(0L)
        cached = keys
        PhraseResult.RESTORED
    }

    /** True when [words] (typed back, by position) match the phrase: the confirm step. */
    suspend fun confirmWords(answers: Map<Int, String>): Boolean {
        val phrase = keys()?.phrase ?: return false
        return answers.isNotEmpty() && answers.all { (position, typed) ->
            val index = Bip39.resolve(typed) ?: return@all false
            phrase.getOrNull(position) == Bip39.wordList[index]
        }
    }

    fun markPhraseConfirmed() {
        val now = clock.now()
        q.setPhraseConfirmed(now.toEpochMilliseconds(), (now + RECHECK_EVERY).toEpochMilliseconds())
    }

    /** "Not now" on the re-check card: ask again later. */
    fun snoozeRecheck() {
        q.setPhraseRecheckAt((clock.now() + RECHECK_SNOOZE).toEpochMilliseconds())
    }

    fun setRecheckOn(on: Boolean) = q.setPhraseRecheckOn(if (on) 1L else 0L)

    /** True when the occasional re-check of the phrase is due (coach mode only; UX 6.5). */
    fun recheckDue(): Boolean {
        val s = state() ?: return false
        val at = s.phraseRecheckAt ?: return false
        return s.coachMode && s.phraseConfirmed && s.phraseRecheckOn && !s.keysMissing && at <= clock.now().toEpochMilliseconds()
    }

    fun setCoachMode(on: Boolean) = q.setCoachMode(if (on) 1L else 0L)

    fun setDisplayName(name: String?) = q.setDisplayName(name?.trim()?.ifEmpty { null })

    internal fun markRegistered() = q.setRegisteredAt(clock.now().toEpochMilliseconds())

    /** After a restore without the phrase: no keys, nothing can be sent or read. */
    internal suspend fun markKeysMissing() = lock.withLock {
        q.setKeysMissing(1L)
        vault.clear()
        cached = null
    }

    /** Forgets the identity: the vault and the row. */
    internal suspend fun forget() = lock.withLock {
        vault.clear()
        q.deleteIdentity()
        cached = null
    }

    companion object {
        val RECHECK_EVERY = 30.days
        val RECHECK_SNOOZE = 7.days
    }
}

/** A random UUID v4 (from libsodium's random bytes). */
internal fun randomUuid(): String {
    val b = Sodium.random(16)
    b[6] = ((b[6].toInt() and 0x0f) or 0x40).toByte()
    b[8] = ((b[8].toInt() and 0x3f) or 0x80).toByte()
    val hex = b.joinToString("") { (it.toInt() and 0xff).toString(16).padStart(2, '0') }
    return "${hex.substring(0, 8)}-${hex.substring(8, 12)}-${hex.substring(12, 16)}-${hex.substring(16, 20)}-${hex.substring(20)}"
}
