package com.nutritrack.shared.p2

import com.nutritrack.shared.p2.identity.Bip39
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class Bip39Test {
    private fun hex(text: String) = ByteArray(text.length / 2) { text.substring(it * 2, it * 2 + 2).toInt(16).toByte() }

    private fun toHex(bytes: ByteArray) = bytes.joinToString("") { (it.toInt() and 0xff).toString(16).padStart(2, '0') }

    @Test
    fun theWordListIsTheStandardOne() = runTest {
        Sodium.ready()
        assertEquals(2048, Bip39.wordList.size)
        assertEquals(2048, Bip39.wordList.toSet().size)
        // SHA-256 of bip-0039/english.txt (every word on its own line, a final new line).
        val file = Bip39.wordList.joinToString("\n", postfix = "\n").encodeToByteArray()
        assertEquals("2f5eed53a4727b4bf8880d8f3f199efc90e58503646d9ff8eff3a2ed3b24dbda", toHex(Sodium.sha256(file)))
        // Every word is unique by its first four letters (what the prefix entry relies on).
        assertEquals(2048, Bip39.wordList.map { it.take(4) }.toSet().size)
    }

    @Test
    fun theOfficialTestVectors() = runTest {
        Sodium.ready()
        // The 128-bit vectors of the BIP-39 reference implementation (python-mnemonic, vectors.json).
        val vectors = mapOf(
            "00000000000000000000000000000000" to "abandon abandon abandon abandon abandon abandon abandon abandon abandon abandon abandon about",
            "7f7f7f7f7f7f7f7f7f7f7f7f7f7f7f7f" to "legal winner thank year wave sausage worth useful legal winner thank yellow",
            "80808080808080808080808080808080" to "letter advice cage absurd amount doctor acoustic avoid letter advice cage above",
            "ffffffffffffffffffffffffffffffff" to "zoo zoo zoo zoo zoo zoo zoo zoo zoo zoo zoo wrong",
            "9e885d952ad362caeb4efe34a8e91bd2" to "ozone drill grab fiber curtain grace pudding thank cruise elder eight picnic",
            "c0ba5a8e914111210f2bd131f3d5e08d" to "scheme spot photo card baby mountain device kick cradle pact join borrow",
        )
        for ((entropy, phrase) in vectors) {
            assertEquals(phrase, Bip39.toWords(hex(entropy)).joinToString(" "))
            val back = assertIs<Bip39.Check.Valid>(Bip39.check(phrase))
            assertContentEquals(hex(entropy), back.seed)
        }
    }

    @Test
    fun typedPhrasesAreForgiving() = runTest {
        Sodium.ready()
        val phrase = "legal winner thank year wave sausage worth useful legal winner thank yellow"
        // Upper case, commas, new lines and the four-letter prefixes are all accepted.
        assertIs<Bip39.Check.Valid>(Bip39.check(" LEGAL, winn thank\nyear wave saus worth usef legal winner thank yell "))
        assertEquals(Bip39.Check.WrongCount(11), Bip39.check(phrase.substringBeforeLast(' ')))
        assertEquals(Bip39.Check.UnknownWords(listOf(1)), Bip39.check(phrase.replaceFirst("winner", "winnr")))
        // A valid word in the wrong place breaks the checksum.
        assertEquals(Bip39.Check.BadChecksum, Bip39.check(phrase.replace("yellow", "year")))
        assertNull(Bip39.resolve("abc"))
        assertEquals(listOf("abandon", "ability", "able", "about"), Bip39.suggestions("ab"))
        assertTrue(Bip39.suggestions("").isEmpty())
    }
}
