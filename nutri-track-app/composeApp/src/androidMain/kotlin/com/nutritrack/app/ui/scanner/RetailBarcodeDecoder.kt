package com.nutritrack.app.ui.scanner

import android.graphics.Bitmap
import androidx.camera.core.ImageProxy
import zxingcpp.BarcodeReader

/**
 * The scanner's decoder: zxing-cpp on the phone, retail symbols only (EAN-13, EAN-8, UPC-A, UPC-E), turned 90° and
 * 180° as well, trying harder on each frame, and once more on a smaller copy of the frame: on a 1280×720 frame
 * that is what reads a faint, slightly blurred, noisy symbol (DecoderRobustnessTest). Nothing leaves the phone.
 * Public so that the decoder test of `:androidApp` (androidTest) reads pictures with exactly these settings.
 */
class RetailBarcodeDecoder {
    private val reader = BarcodeReader(
        BarcodeReader.Options(
            formats = setOf(
                BarcodeReader.Format.EAN_13, BarcodeReader.Format.EAN_8,
                BarcodeReader.Format.UPC_A, BarcodeReader.Format.UPC_E,
            ),
            tryRotate = true,
            tryHarder = true,
            tryDownscale = true,
        ),
    )

    /** A camera frame (its luminance plane, turned as the camera says). */
    fun read(image: ImageProxy): ScannedSymbol? = first { reader.read(image) }

    /** A picture, as the decoder test feeds it. */
    fun read(bitmap: Bitmap): ScannedSymbol? = first { reader.read(bitmap) }

    private inline fun first(read: () -> List<BarcodeReader.Result>): ScannedSymbol? =
        runCatching(read).getOrDefault(emptyList()).firstNotNullOfOrNull { it.symbol() }

    /** The digits of a retail symbol. A UPC-E may come as its 8 digits or already expanded to the 12 of its UPC-A. */
    private fun BarcodeReader.Result.symbol(): ScannedSymbol? {
        if (error != null) return null
        val digits = text?.takeIf { it.isNotEmpty() && it.all(Char::isDigit) } ?: return null
        return ScannedSymbol(digits, upcE = format == BarcodeReader.Format.UPC_E && digits.length == 8)
    }
}
