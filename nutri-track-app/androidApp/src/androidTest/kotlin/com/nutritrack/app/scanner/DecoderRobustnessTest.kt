package com.nutritrack.app.scanner

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.util.Log
import com.nutritrack.app.ui.scanner.RetailBarcodeDecoder
import com.nutritrack.shared.food.model.Gtin
import org.junit.Assert.assertEquals
import org.junit.Test
import kotlin.math.PI
import kotlin.math.asin
import kotlin.math.roundToInt
import kotlin.random.Random

/**
 * Feeds the scanner's decoder (zxing-cpp with the app's settings) pictures of retail barcodes that are turned,
 * blurred, faint, under glare, skewed, curved round a can and small in a 1280×720 camera frame (the size the scanner
 * asks CameraX for). Every variant is reported in logcat under the tag `DecoderRobustness`; the test fails only when a variant
 * that a phone camera meets every day ([Variant.mustRead]) is not read, or when anything is read wrongly.
 *
 * Run on a device or emulator (not part of the CI command, which has no device):
 * `adb install -r androidApp-debug.apk; adb install -r androidApp-debug-androidTest.apk;
 * adb shell am instrument -w com.nutritrack.app.test/androidx.test.runner.AndroidJUnitRunner`.
 */
class DecoderRobustnessTest {
    private class Symbol(val name: String, val digits: String, val upcE: Boolean, val bars: BooleanArray)

    private class Variant(val name: String, val mustRead: Boolean, val make: (Bitmap) -> Bitmap)

    private val symbols = listOf(
        Symbol("UPC-A", "041143051603", false, RetailBarcodeEncoder.upcA("041143051603")),
        Symbol("EAN-13", "4006381333931", false, RetailBarcodeEncoder.ean13("4006381333931")),
        Symbol("EAN-8", "96385074", false, RetailBarcodeEncoder.ean8("96385074")),
        Symbol("UPC-E", "04252614", true, RetailBarcodeEncoder.upcE("04252614")),
    )

    private val variants = listOf(
        Variant("clean", true) { it },
        Variant("turned 90°", true) { rotate(it, 90f) },
        Variant("upside down", true) { rotate(it, 180f) },
        Variant("tilted 10°", true) { rotate(it, 10f) },
        Variant("tilted 20°", false) { rotate(it, 20f) },
        Variant("tilted 30°", false) { rotate(it, 30f) },
        Variant("tilted 45°", false) { rotate(it, 45f) },
        Variant("blur 1 px", true) { boxBlur(it, 1) },
        Variant("blur 2 px (half a bar)", false) { boxBlur(it, 2) },
        Variant("blur 3 px", false) { boxBlur(it, 3) },
        Variant("blur 4 px (a whole bar)", false) { boxBlur(it, 4) },
        Variant("low contrast 150 on 210", true) { contrast(it, 150, 210) },
        Variant("low contrast 180 on 215", false) { contrast(it, 180, 215) },
        Variant("low contrast 195 on 215", false) { contrast(it, 195, 215) },
        Variant("dark 40 on 90", false) { contrast(it, 40, 90) },
        Variant("glare 60 % in the middle", false) { glare(it, 0.6f) },
        Variant("glare 90 % in the middle", false) { glare(it, 0.9f) },
        Variant("perspective 15 %", true) { perspective(it, 0.15f) },
        Variant("perspective 35 %", false) { perspective(it, 0.35f) },
        Variant("curved, 90° of a can", false) { curve(it, 90.0) },
        Variant("curved, 150° of a can", false) { curve(it, 150.0) },
        Variant("small: half the frame width", true) { inFrame(it, 0.5f) },
        Variant("small: 30 % of the frame width", true) { inFrame(it, 0.3f) },
        Variant("small: 20 % of the frame width", false) { inFrame(it, 0.2f) },
        Variant("small: 15 % of the frame width", false) { inFrame(it, 0.15f) },
        Variant("small: 10 % of the frame width", false) { inFrame(it, 0.1f) },
        Variant("sensor noise σ 20", false) { noise(it, 20.0) },
        Variant("phone-like: 40 % wide, tilted 8°, blur 1, 160 on 220, noise σ 8", true) {
            noise(contrast(boxBlur(inFrame(it, 0.4f, degrees = 8f), 1), 160, 220), 8.0)
        },
        Variant("phone-like: 25 % wide, tilted 8°, blur 1, 160 on 220, noise σ 8", false) {
            noise(contrast(boxBlur(inFrame(it, 0.25f, degrees = 8f), 1), 160, 220), 8.0)
        },
        Variant("phone-like: 40 % wide, blur 2, 160 on 220, noise σ 8", false) {
            noise(contrast(boxBlur(inFrame(it, 0.4f), 2), 160, 220), 8.0)
        },
    )

    @Test
    fun readsRetailBarcodesTheWayAPhoneCameraSeesThem() {
        val decoder = RetailBarcodeDecoder()
        val missed = mutableListOf<String>()
        val wrong = mutableListOf<String>()
        val table = StringBuilder("variant | " + symbols.joinToString(" | ") { it.name } + "\n")
        for (variant in variants) {
            table.append(variant.name)
            for (symbol in symbols) {
                val picture = variant.make(draw(symbol.bars))
                val read = decoder.read(picture)
                val expected = Gtin.fromScan(symbol.digits, symbol.upcE)
                val got = read?.let { Gtin.fromScan(it.text, it.upcE) }
                val cell = when {
                    read == null -> "not read"
                    got == expected -> "read"
                    else -> "WRONG ${read.text}"
                }
                table.append(" | ").append(cell)
                if (read != null && got != expected) wrong += "${variant.name} / ${symbol.name}: ${read.text}"
                if (read == null && variant.mustRead) missed += "${variant.name} / ${symbol.name}"
            }
            table.append('\n')
        }
        table.lines().forEach { Log.i(TAG, it) }
        assertEquals("read as another number", emptyList<String>(), wrong)
        assertEquals("not read although a phone meets this every day", emptyList<String>(), missed)
    }

    // --- pictures -------------------------------------------------------------------------------------------------

    /** Black bars on white, 4 px a bar, 12 bars of quiet zone on each side, 160 px tall. */
    private fun draw(bars: BooleanArray, module: Int = 4, quiet: Int = 12, height: Int = 160): Bitmap {
        val width = (bars.size + 2 * quiet) * module
        val pixels = IntArray(width * height) { Color.WHITE }
        for (y in 0 until height) {
            for (x in 0 until width) {
                val m = x / module - quiet
                if (m in bars.indices && bars[m]) pixels[y * width + x] = Color.BLACK
            }
        }
        return Bitmap.createBitmap(pixels, width, height, Bitmap.Config.ARGB_8888)
    }

    private fun onWhite(width: Int, height: Int, drawing: Canvas.() -> Unit): Bitmap {
        val out = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        Canvas(out).apply { drawColor(Color.WHITE); drawing() }
        return out
    }

    private fun rotate(src: Bitmap, degrees: Float): Bitmap {
        val side = (maxOf(src.width, src.height) * 1.5f).roundToInt()
        val matrix = Matrix().apply {
            postTranslate((side - src.width) / 2f, (side - src.height) / 2f)
            postRotate(degrees, side / 2f, side / 2f)
        }
        return onWhite(side, side) { drawBitmap(src, matrix, Paint(Paint.FILTER_BITMAP_FLAG)) }
    }

    private fun boxBlur(src: Bitmap, radius: Int): Bitmap {
        val w = src.width
        val h = src.height
        val gray = luminance(src)
        val horizontal = IntArray(w * h)
        for (y in 0 until h) for (x in 0 until w) {
            var sum = 0
            for (k in -radius..radius) sum += gray[y * w + (x + k).coerceIn(0, w - 1)]
            horizontal[y * w + x] = sum / (2 * radius + 1)
        }
        val out = IntArray(w * h)
        for (y in 0 until h) for (x in 0 until w) {
            var sum = 0
            for (k in -radius..radius) sum += horizontal[(y + k).coerceIn(0, h - 1) * w + x]
            out[y * w + x] = sum / (2 * radius + 1)
        }
        return fromLuminance(out, w, h)
    }

    /** Bars become [dark], the paper [light]. */
    private fun contrast(src: Bitmap, dark: Int, light: Int): Bitmap {
        val gray = luminance(src)
        return fromLuminance(IntArray(gray.size) { dark + (light - dark) * gray[it] / 255 }, src.width, src.height)
    }

    /** A white highlight over the middle of the symbol, [strength] opaque at its centre. */
    private fun glare(src: Bitmap, strength: Float): Bitmap {
        val out = src.copy(Bitmap.Config.ARGB_8888, true)
        val alpha = (255 * strength).roundToInt()
        val paint = Paint().apply {
            shader = RadialGradient(
                src.width / 2f, src.height / 2f, src.height * 0.6f,
                Color.argb(alpha, 255, 255, 255), Color.argb(0, 255, 255, 255), Shader.TileMode.CLAMP,
            )
        }
        Canvas(out).drawRect(0f, 0f, src.width.toFloat(), src.height.toFloat(), paint)
        return out
    }

    /** The right edge is [amount] shorter than the left one, as when the phone is held at an angle. */
    private fun perspective(src: Bitmap, amount: Float): Bitmap {
        val w = src.width.toFloat()
        val h = src.height.toFloat()
        val pad = 40f
        val matrix = Matrix().apply {
            setPolyToPoly(
                floatArrayOf(0f, 0f, w, 0f, w, h, 0f, h), 0,
                floatArrayOf(pad, pad, pad + w * 0.9f, pad + h * amount / 2, pad + w * 0.9f, pad + h * (1 - amount / 2), pad, pad + h), 0,
                4,
            )
        }
        return onWhite((w + 2 * pad).roundToInt(), (h + 2 * pad).roundToInt()) { drawBitmap(src, matrix, Paint(Paint.FILTER_BITMAP_FLAG)) }
    }

    /** Printed on a can: the symbol covers [arcDegrees] of the cylinder and is seen from the front. */
    private fun curve(src: Bitmap, arcDegrees: Double): Bitmap {
        val w = src.width
        val h = src.height
        val half = arcDegrees / 2 * PI / 180
        val radius = w / 2.0 / half
        val outWidth = (2 * radius * kotlin.math.sin(half)).roundToInt()
        val gray = luminance(src)
        val out = IntArray(outWidth * h)
        for (x in 0 until outWidth) {
            val angle = asin(((x - outWidth / 2.0) / radius).coerceIn(-1.0, 1.0))
            val sx = (w / 2.0 + angle * radius).roundToInt().coerceIn(0, w - 1)
            for (y in 0 until h) out[y * outWidth + x] = gray[y * w + sx]
        }
        return padded(fromLuminance(out, outWidth, h), 40)
    }

    /** The symbol takes [fraction] of the width of a [width]×[height] camera frame, turned by [degrees]. */
    private fun inFrame(src: Bitmap, fraction: Float, degrees: Float = 0f, width: Int = FRAME_WIDTH, height: Int = FRAME_HEIGHT): Bitmap {
        val scale = width * fraction / src.width
        val matrix = Matrix().apply {
            postScale(scale, scale)
            postTranslate((width - src.width * scale) / 2, (height - src.height * scale) / 2)
            postRotate(degrees, width / 2f, height / 2f)
        }
        return onWhite(width, height) { drawBitmap(src, matrix, Paint(Paint.FILTER_BITMAP_FLAG)) }
    }

    private fun noise(src: Bitmap, sigma: Double): Bitmap {
        val random = Random(42)
        val gray = luminance(src)
        return fromLuminance(
            IntArray(gray.size) { (gray[it] + random.nextGaussian() * sigma).roundToInt().coerceIn(0, 255) },
            src.width, src.height,
        )
    }

    private fun padded(src: Bitmap, pad: Int) =
        onWhite(src.width + 2 * pad, src.height + 2 * pad) { drawBitmap(src, pad.toFloat(), pad.toFloat(), null) }

    private fun luminance(src: Bitmap): IntArray {
        val pixels = IntArray(src.width * src.height)
        src.getPixels(pixels, 0, src.width, 0, 0, src.width, src.height)
        return IntArray(pixels.size) {
            val c = pixels[it]
            (Color.red(c) * 299 + Color.green(c) * 587 + Color.blue(c) * 114) / 1000
        }
    }

    private fun fromLuminance(gray: IntArray, w: Int, h: Int): Bitmap =
        Bitmap.createBitmap(IntArray(gray.size) { Color.rgb(gray[it], gray[it], gray[it]) }, w, h, Bitmap.Config.ARGB_8888)

    private fun Random.nextGaussian(): Double {
        // Box-Muller.
        val u = nextDouble().coerceAtLeast(1e-12)
        val v = nextDouble()
        return kotlin.math.sqrt(-2 * kotlin.math.ln(u)) * kotlin.math.cos(2 * PI * v)
    }

    private companion object {
        const val TAG = "DecoderRobustness"
        const val FRAME_WIDTH = 1280
        const val FRAME_HEIGHT = 720
    }
}
