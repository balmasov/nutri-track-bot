package com.nutritrack.shared.util

import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import com.google.zxing.qrcode.encoder.Encoder
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

/** The app's own QR encoder, read back by ZXing (the reference decoder). */
class QrCodeTest {
    @Test
    fun anInviteLinkReadsBack() {
        val link = "nutritrack://invite/ABCDEFGHIJKLMNOPQRSTUVWXYZ"
        val qr = QrCode.encode(link)
        assertEquals(4, qr.version)
        assertEquals(33, qr.size)
        assertEquals(link, decode(qr))
    }

    @Test
    fun everyVersionReadsBack() {
        val random = Random(7)
        for (version in 1..QrCode.MAX_VERSION) {
            val length = QrCode.capacity(version)
            val text = String(CharArray(length) { "abcdefghijklmnopqrstuvwxyz0123456789:/#-"[random.nextInt(40)] })
            val qr = QrCode.encode(text)
            assertEquals(version, qr.version, "length $length")
            assertEquals(text, decode(qr), "version $version")
        }
    }

    @Test
    fun capacitiesMatchTheStandard() {
        // Byte mode, level M (ISO/IEC 18004 table 7), as ZXing's own encoder computes them.
        val expected = intArrayOf(14, 26, 42, 62, 84, 106, 122, 152, 180, 213)
        for (version in 1..QrCode.MAX_VERSION) assertEquals(expected[version - 1], QrCode.capacity(version), "version $version")
        val zxing = Encoder.encode("x".repeat(62), ErrorCorrectionLevel.M)
        assertEquals(4, zxing.version.versionNumber)
    }

    @Test
    fun nonAsciiTextIsUtf8() {
        val text = "Мария: nutritrack://invite/X"
        val qr = QrCode.encode(text)
        assertEquals(text, decode(qr))
    }

    @Test
    fun tooLongIsRefused() {
        assertFailsWith<IllegalArgumentException> { QrCode.encode("x".repeat(214)) }
    }

    private fun decode(qr: QrCode): String {
        val scale = 4
        val quiet = 4
        val width = (qr.size + quiet * 2) * scale
        val pixels = IntArray(width * width) { 0xFFFFFF }
        for (row in 0 until qr.size) for (col in 0 until qr.size) {
            if (!qr.dark(row, col)) continue
            for (dy in 0 until scale) for (dx in 0 until scale) {
                pixels[((row + quiet) * scale + dy) * width + (col + quiet) * scale + dx] = 0
            }
        }
        val bitmap = BinaryBitmap(HybridBinarizer(RGBLuminanceSource(width, width, pixels)))
        val hints = mapOf(
            DecodeHintType.PURE_BARCODE to true,
            DecodeHintType.POSSIBLE_FORMATS to listOf(BarcodeFormat.QR_CODE),
            DecodeHintType.CHARACTER_SET to "UTF-8",
        )
        return QRCodeReader().decode(bitmap, hints).text
    }
}
