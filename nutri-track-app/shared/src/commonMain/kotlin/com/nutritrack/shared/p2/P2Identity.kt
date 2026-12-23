package com.nutritrack.shared.p2

import com.nutritrack.shared.db.NutriDatabase
import com.nutritrack.shared.db.P2_identity
import com.nutritrack.shared.p2.identity.Bip39
import com.nutritrack.shared.p2.identity.KeyDerivation
import com.nutritrack.shared.p2.identity.P2Keys
import com.nutritrack.shared.p2.identity.SeedUnreadableException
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
    /** Epoch ms when the identity was made (coach features turned on, the first invite accepted, a phone linked). */
    val createdAt: Long = 0,
    /** Epoch ms when the phrase was last confirmed; null: never. */
    val phraseConfirmedAt: Long? = null,
    /** Only device sync (§7) uses it: for coach features this phone has no identity yet. */
    val syncOnly: Boolean = false,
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
    syncOnly = sync_only == 1L,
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
     * phrase) or cannot be read (the Keystore key failed or is gone). The seed must give the device id of the row;
     * otherwise the row is from another seed and null comes back too.
     */
    suspend fun keys(): P2Keys? = lock.withLock {
        val row = q.identity().executeAsOneOrNull() ?: return@withLock null.also { cached = null }
        cached?.takeIf { it.deviceId == row.device_id }?.let { return@withLock it }
        Sodium.ready()
        val seed = try {
            vault.load()
        } catch (e: SeedUnreadableException) {
            null
        } ?: return@withLock null
        KeyDerivation.fromSeed(seed).takeIf { it.deviceId == row.device_id }.also { cached = it }
    }

    /** True when a seed is stored on this installation, readable or not. */
    fun seedStored(): Boolean = vault.exists()

    /**
     * A new identity (a new seed in the vault, a new row). Refused while an identity row or a stored seed exists,
     * even one that cannot be read right now: an identity is replaced only after the user chose to start over
     * ("I don't have the phrase", turning coach features off), which forgets the old one first.
     *
     * @throws IdentityExistsException when there is one
     */
    suspend fun create(displayName: String?, coachMode: Boolean, forSync: Boolean = false): P2Keys = lock.withLock {
        if (q.identity().executeAsOneOrNull() != null || vault.exists()) throw IdentityExistsException()
        Sodium.ready()
        val keys = KeyDerivation.fromSeed(KeyDerivation.newSeed())
        vault.save(keys.seed)
        insert(keys, displayName, coachMode, forSync)
        keys
    }

    private fun insert(keys: P2Keys, displayName: String?, coachMode: Boolean, forSync: Boolean) {
        db.transaction {
            q.insertIdentity(keys.deviceId, keys.signPublic, keys.boxPublic, clock.now().toEpochMilliseconds(), if (coachMode) 1L else 0L, displayName)
            if (forSync) q.keepForSync()
        }
        cached = keys
    }

    /**
     * The identity's keys, made first when there is none at all (a student accepting an invite). Null when there is
     * an identity whose keys cannot be used here (missing or unreadable seed): it is never replaced silently.
     *
     * A seed without a row (an older backup was restored, from before the identity was made) is this phone's identity
     * still: it is used again, not replaced.
     *
     * @param forSync for device sync: a new identity is marked as made for it only ([IdentityState.syncOnly]). False:
     * for coach features or a coach; one that only device sync used is theirs too from now on
     */
    suspend fun ensure(displayName: String?, forSync: Boolean = false): P2Keys? {
        keys()?.let {
            if (!forSync) useForCoaching()
            return it
        }
        if (state() != null) return null
        if (vault.exists()) return adoptStoredSeed(displayName, forSync)
        return try {
            create(displayName, coachMode = false, forSync)
        } catch (e: IdentityExistsException) {
            null
        }
    }

    private suspend fun adoptStoredSeed(displayName: String?, forSync: Boolean): P2Keys? = lock.withLock {
        if (q.identity().executeAsOneOrNull() != null) return@withLock null
        Sodium.ready()
        val seed = try {
            vault.load()
        } catch (e: SeedUnreadableException) {
            null
        } ?: return@withLock null
        KeyDerivation.fromSeed(seed).also { insert(it, displayName, coachMode = false, forSync) }
    }

    /** An identity that only device sync used is the coach features' (or the coach connection's) as well from now on. */
    internal fun useForCoaching() = q.useForCoaching(clock.now().toEpochMilliseconds())

    /** Coach features and the coach are gone; device sync goes on with the same identity. */
    internal fun keepForSync() = q.keepForSync()

    /** [create] while an identity exists. */
    class IdentityExistsException : IllegalStateException("an identity exists on this installation")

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
            // Entering the phrase is the user's choice: it replaces whatever seed is stored.
            vault.clear()
            vault.save(keys.seed)
            q.insertIdentity(keys.deviceId, keys.signPublic, keys.boxPublic, clock.now().toEpochMilliseconds(), 0L, null)
            q.setPhraseConfirmed(clock.now().toEpochMilliseconds(), null)
            cached = keys
            return@withLock PhraseResult.RESTORED
        }
        if (keys.deviceId != row.device_id) return@withLock PhraseResult.OTHER_IDENTITY
        // The same seed as the identity's: a stored copy that could not be read is replaced by this one.
        vault.clear()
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

    /**
     * No keys: nothing can be sent or read. [keepSeed]: a seed is stored but could not be read; it stays, so a later
     * start can read it again ([readableAgain]) and nothing replaces it.
     */
    internal suspend fun markKeysMissing(keepSeed: Boolean = false) = lock.withLock {
        q.setKeysMissing(1L)
        if (!keepSeed) vault.clear()
        cached = null
    }

    /** Keys marked missing while the stored seed could not be read: true when it reads now (the mark is cleared). */
    internal suspend fun readableAgain(): Boolean = lock.withLock {
        val row = q.identity().executeAsOneOrNull() ?: return@withLock false
        if (row.keys_missing != 1L || !vault.exists()) return@withLock false
        Sodium.ready()
        val seed = try {
            vault.load()
        } catch (e: SeedUnreadableException) {
            null
        } ?: return@withLock false
        val keys = KeyDerivation.fromSeed(seed).takeIf { it.deviceId == row.device_id } ?: return@withLock false
        q.setKeysMissing(0L)
        cached = keys
        true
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
