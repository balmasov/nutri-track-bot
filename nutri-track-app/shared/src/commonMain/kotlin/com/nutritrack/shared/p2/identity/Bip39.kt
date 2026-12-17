package com.nutritrack.shared.p2.identity

import com.nutritrack.shared.p2.Sodium

/**
 * The recovery phrase: 16 bytes of seed as 12 BIP-39 English words (128 bits of entropy + the first 4 bits of its
 * SHA-256 as the checksum). Only the word encoding of BIP-39 is used: the seed is the 16 bytes themselves, there is
 * no PBKDF2 step and no passphrase (`docs/p2/P2-DESIGN.md` §2.1). Needs [Sodium.ready] (SHA-256).
 */
object Bip39 {
    const val WORDS = 12
    const val SEED_BYTES = 16

    val wordList: List<String> get() = BIP39_ENGLISH
    private val index: Map<String, Int> by lazy { BIP39_ENGLISH.withIndex().associate { it.value to it.index } }

    fun toWords(seed: ByteArray): List<String> {
        require(seed.size == SEED_BYTES) { "the seed has $SEED_BYTES bytes" }
        val checksum = Sodium.sha256(seed)[0].toInt() and 0xf0
        val bits = BooleanArray(SEED_BYTES * 8 + 4)
        for (i in 0 until SEED_BYTES * 8) bits[i] = (seed[i / 8].toInt() shr (7 - i % 8)) and 1 == 1
        for (i in 0 until 4) bits[SEED_BYTES * 8 + i] = (checksum shr (7 - i)) and 1 == 1
        return (0 until WORDS).map { w ->
            var value = 0
            for (b in 0 until 11) value = (value shl 1) or (if (bits[w * 11 + b]) 1 else 0)
            BIP39_ENGLISH[value]
        }
    }

    /** What is wrong with a typed phrase, for the restore and confirm screens. */
    sealed interface Check {
        data class Valid(val seed: ByteArray) : Check

        data class WrongCount(val count: Int) : Check

        /** Words (0-based positions) that are not on the list. */
        data class UnknownWords(val positions: List<Int>) : Check

        /** Every word is on the list but the checksum does not match: a word is wrong or the order is. */
        data object BadChecksum : Check
    }

    /** Splits on spaces, commas and new lines, ignores case; accepts the 4-letter prefixes BIP-39 guarantees unique. */
    fun check(phrase: String): Check {
        val typed = normalize(phrase)
        if (typed.size != WORDS) return Check.WrongCount(typed.size)
        val values = typed.map { resolve(it) }
        val unknown = values.withIndex().filter { it.value == null }.map { it.index }
        if (unknown.isNotEmpty()) return Check.UnknownWords(unknown)
        val bits = BooleanArray(WORDS * 11)
        values.forEachIndexed { w, v -> for (b in 0 until 11) bits[w * 11 + b] = (v!! shr (10 - b)) and 1 == 1 }
        val seed = ByteArray(SEED_BYTES)
        for (i in 0 until SEED_BYTES * 8) if (bits[i]) seed[i / 8] = (seed[i / 8].toInt() or (1 shl (7 - i % 8))).toByte()
        var checksum = 0
        for (i in 0 until 4) checksum = (checksum shl 1) or (if (bits[SEED_BYTES * 8 + i]) 1 else 0)
        val expected = (Sodium.sha256(seed)[0].toInt() and 0xf0) shr 4
        return if (checksum == expected) Check.Valid(seed) else Check.BadChecksum
    }

    fun normalize(phrase: String): List<String> =
        phrase.lowercase().split(Regex("[\\s,;.]+")).filter { it.isNotEmpty() }

    /** The list word a typed word means: itself, or the only word that starts with its first 4 letters. */
    fun resolve(typed: String): Int? {
        val word = typed.lowercase().trim()
        index[word]?.let { return it }
        if (word.length < 4) return null
        val matches = BIP39_ENGLISH.withIndex().filter { it.value.startsWith(word.take(4)) && it.value.startsWith(word) }
        return matches.singleOrNull()?.index
    }

    /** Words that start with [prefix], for autocomplete. */
    fun suggestions(prefix: String, limit: Int = 4): List<String> {
        val p = prefix.lowercase().trim()
        if (p.isEmpty()) return emptyList()
        return BIP39_ENGLISH.asSequence().filter { it.startsWith(p) }.take(limit).toList()
    }
}
