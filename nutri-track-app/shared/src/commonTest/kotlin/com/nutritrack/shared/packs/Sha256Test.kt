package com.nutritrack.shared.packs

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class Sha256Test {
    private fun sha256(text: String) = Sha256().apply { update(text.encodeToByteArray()) }.hex()

    @Test
    fun theStandardTestVectors() {
        // FIPS 180-4 / NIST examples.
        assertEquals("e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855", sha256(""))
        assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad", sha256("abc"))
        assertEquals(
            "248d6a61d20638b8e5c026930c3e6039a33ce45964ff2167f6ecedd419db06c1",
            sha256("abcdbcdecdefdefgefghfghighijhijkijkljklmklmnlmnomnopnopq"),
        )
        assertEquals(
            "cf5b16a778af8380036ce59e7b0492370b249b11e8f07a51afac45037afee9d1",
            sha256("abcdefghbcdefghicdefghijdefghijkefghijklfghijklmghijklmnhijklmnoijklmnopjklmnopqklmnopqrlmnopqrsmnopqrstnopqrstu"),
        )
    }

    @Test
    fun aMillionBytesFedInUnevenPieces() {
        val digest = Sha256()
        val a = ByteArray(1_000_000) { 'a'.code.toByte() }
        var offset = 0
        var piece = 1
        while (offset < a.size) {
            val count = minOf(piece, a.size - offset)
            digest.update(a, offset, count)
            offset += count
            piece = piece * 3 % 4099 + 1
        }
        assertEquals("cdc76e5c9914fb9281a1c7e284d73e67f1809a48a497200e046d39ccc7112cd0", digest.hex())
    }

    @Test
    fun lengthsAroundTheBlockBoundary() {
        // 55, 56 and 64 bytes: the padding fits, needs another block, starts a new one.
        assertEquals("9f4390f8d30c2dd92ec9f095b65e2b9ae9b0a925a5258e241c9f1e910f734318", sha256("a".repeat(55)))
        assertEquals("b35439a4ac6f0948b6d6f9e3c6af0f5f590ce20f1bde7090ef7970686ec6738a", sha256("a".repeat(56)))
        assertEquals("ffe054fe7ae0cb6dc65c3af9b61d5209f439851db43d0ba5997337df154668eb", sha256("a".repeat(64)))
    }
}

class PackVersionTest {
    @Test
    fun aLaterDateOrCounterIsNewer() {
        assertTrue(PackVersion.isNewer("2026-12-20.1", "2026-12-13.1"))
        assertTrue(PackVersion.isNewer("2026-12-13.2", "2026-12-13.1"))
        assertTrue(PackVersion.isNewer("2026-12-13.10", "2026-12-13.9")) // the counter is a number
        assertTrue(PackVersion.isNewer("2027-01-03.1", "2026-12-27.3"))
        assertFalse(PackVersion.isNewer("2026-12-13.1", "2026-12-13.1"))
        assertFalse(PackVersion.isNewer("2026-12-06.1", "2026-12-13.1")) // an older manifest never downgrades
        assertFalse(PackVersion.isNewer("2026-12-13.1", "2026-12-13.2"))
    }

    @Test
    fun versionsInAnotherFormatOnlyCountAsDifferent() {
        assertTrue(PackVersion.isNewer("v2", "2026-12-13.1"))
        assertTrue(PackVersion.isNewer("2026-12-13.1", "build-7"))
        assertFalse(PackVersion.isNewer("build-7", "build-7"))
    }

    @Test
    fun thePacksTheAppKnows() {
        assertEquals(PackKind.GENERIC, PackKind.of("generic"))
        assertEquals(PackKind.BRANDED, PackKind.of("branded"))
        assertEquals(PackKind.OFF_US, PackKind.of("off_us"))
        assertEquals(null, PackKind.of("recipes"))
        assertFalse(PackKind.GENERIC.wifiOnlyByDefault)
        assertTrue(PackKind.BRANDED.wifiOnlyByDefault)
        assertTrue(PackKind.OFF_US.wifiOnlyByDefault)
        assertEquals(PackKind.entries.map { it to it.wifiOnlyByDefault }, PacksState.EMPTY.packs.map { it.kind to it.wifiOnly })
    }
}
