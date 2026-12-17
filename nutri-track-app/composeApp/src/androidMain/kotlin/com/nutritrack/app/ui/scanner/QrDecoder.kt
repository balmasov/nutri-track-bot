package com.nutritrack.app.ui.scanner

import androidx.camera.core.ImageProxy
import zxingcpp.BarcodeReader

/** QR codes only (invite links, UX 3.11), decoded on the phone with zxing-cpp; nothing leaves it. */
class QrDecoder {
    private val reader = BarcodeReader(
        BarcodeReader.Options(formats = setOf(BarcodeReader.Format.QR_CODE), tryRotate = true, tryHarder = true),
    )

    fun read(image: ImageProxy): String? =
        runCatching { reader.read(image) }.getOrDefault(emptyList())
            .firstOrNull { it.error == null && !it.text.isNullOrEmpty() }?.text
}
