package com.nutritrack.bot.barcode;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.Binarizer;
import com.google.zxing.BinaryBitmap;
import com.google.zxing.DecodeHintType;
import com.google.zxing.LuminanceSource;
import com.google.zxing.MultiFormatReader;
import com.google.zxing.NotFoundException;
import com.google.zxing.Result;
import com.google.zxing.client.j2se.BufferedImageLuminanceSource;
import com.google.zxing.common.GlobalHistogramBinarizer;
import com.google.zxing.common.HybridBinarizer;
import com.nutritrack.bot.food.model.Gtin;
import org.springframework.stereotype.Component;

import javax.imageio.ImageIO;
import javax.imageio.ImageReadParam;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.EnumMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;

/**
 * Finds a retail barcode (EAN-13, EAN-8, UPC-A, UPC-E) in a photo with ZXing, in memory only.
 * <p>
 * ZXing with {@code TRY_HARDER} already scans many rows, both directions and the image turned by 90°.
 * When that fails, the photo is retried as {@link ImageVariants} in order of cost: another binarizer,
 * rotations by 90/180/270°, a grayscale contrast-stretched copy, a center crop, downscaled copies
 * (smooth blur and JPEG noise), rotations by 15–45° (a barcode photographed at an angle) and sharpened /
 * unsharp-masked copies (out of focus). The first UPC-A/EAN-13 that decodes with a valid check digit
 * wins (8-digit symbols need a second confirming read, see {@link #decode(BufferedImage)}). A photo without a barcode runs through all variants (about 0.2–0.5 s for a 1280×960 photo).
 */
@Component
public class BarcodeImageDecoder {

    /** Longer side above which a photo is scaled down first (Telegram photos are at most 2560 px). */
    static final int MAX_SIDE = 2048;

    /** Larger images are refused (decompression bombs). */
    static final long MAX_PIXELS = 200_000_000L;

    private static final Map<DecodeHintType, Object> HINTS = hints();

    /** A decoded barcode: the symbol text, its normalized GTIN and the variant that found it. */
    public record Scan(String text, BarcodeFormat format, String gtin, String variant) {
    }

    public sealed interface Outcome {
    }

    public record Found(Scan scan) implements Outcome {
    }

    /** The image was read, but no barcode was found in it. */
    public record NoBarcode() implements Outcome {
    }

    /** Not an image ImageIO can read (e.g. HEIC) or corrupt data. */
    public record Unreadable() implements Outcome {
    }

    public Outcome decode(byte[] imageBytes) {
        BufferedImage image;
        try {
            image = imageBytes == null ? null : read(imageBytes);
        } catch (IOException | RuntimeException e) {
            image = null;
        }
        if (image == null) {
            return new Unreadable();
        }
        return decode(image).<Outcome>map(Found::new).orElseGet(NoBarcode::new);
    }

    /**
     * Reads an image with ImageIO (JPEG, PNG, GIF, BMP; not HEIC/WebP). Huge images are subsampled
     * while reading so that a 50-megapixel document cannot exhaust memory; absurd dimensions are refused.
     */
    static BufferedImage read(byte[] bytes) throws IOException {
        try (ImageInputStream in = ImageIO.createImageInputStream(new ByteArrayInputStream(bytes))) {
            if (in == null) {
                return null;
            }
            Iterator<ImageReader> readers = ImageIO.getImageReaders(in);
            if (!readers.hasNext()) {
                return null;
            }
            ImageReader reader = readers.next();
            try {
                reader.setInput(in, true, true);
                long width = reader.getWidth(0);
                long height = reader.getHeight(0);
                if (width <= 0 || height <= 0 || width * height > MAX_PIXELS) {
                    return null;
                }
                ImageReadParam param = reader.getDefaultReadParam();
                int step = (int) Math.max(1, Math.max(width, height) / (2L * MAX_SIDE));
                if (step > 1) {
                    param.setSourceSubsampling(step, step, 0, 0);
                }
                return reader.read(0, param);
            } finally {
                reader.dispose();
            }
        }
    }

    /**
     * A 12/13-digit symbol (UPC-A, EAN-13) is accepted at once. An 8-digit one (EAN-8, UPC-E) has weaker
     * checks: ZXing can read one out of a skewed or degraded UPC-A (seen on fixtures tilted by 50°, very
     * dim or very noisy, consistently over several variants). So after an 8-digit read all variants are
     * tried: any 12/13-digit symbol wins; otherwise the 8-digit text read by the most variants (at least
     * two) is accepted.
     */
    public Optional<Scan> decode(BufferedImage original) {
        BufferedImage image = ImageVariants.limitSize(ImageVariants.toRgb(original), MAX_SIDE);
        Map<String, List<Scan>> shortSymbols = new java.util.LinkedHashMap<>();
        for (Variant variant : VARIANTS) {
            BufferedImage candidate = variant.transform().apply(image);
            Optional<Scan> scan = tryDecode(candidate, variant);
            if (scan.isEmpty()) {
                continue;
            }
            if (!isShort(scan.get().format())) {
                return scan;
            }
            shortSymbols.computeIfAbsent(scan.get().text(), k -> new java.util.ArrayList<>()).add(scan.get());
        }
        return shortSymbols.values().stream()
                .filter(reads -> reads.size() >= 2)
                .max(java.util.Comparator.comparingInt(List::size))
                .map(reads -> reads.get(0));
    }

    private static boolean isShort(BarcodeFormat format) {
        return format == BarcodeFormat.EAN_8 || format == BarcodeFormat.UPC_E;
    }

    record Variant(String name, Function<BufferedImage, BufferedImage> transform, boolean globalBinarizer) {
    }

    static final List<Variant> VARIANTS = List.of(
            new Variant("original", Function.identity(), false),
            new Variant("original/global", Function.identity(), true),
            new Variant("rotate90", img -> ImageVariants.rotateQuarter(img, 1), false),
            new Variant("rotate180", img -> ImageVariants.rotateQuarter(img, 2), false),
            new Variant("rotate270", img -> ImageVariants.rotateQuarter(img, 3), false),
            new Variant("contrast", ImageVariants::contrastStretch, false),
            new Variant("contrast/global", ImageVariants::contrastStretch, true),
            new Variant("center-crop", img -> ImageVariants.centerCrop(img, 0.6), false),
            new Variant("center-crop/contrast", img -> ImageVariants.contrastStretch(ImageVariants.centerCrop(img, 0.6)), true),
            new Variant("half-size", img -> ImageVariants.scale(img, 0.5), false),
            new Variant("half-size/global", img -> ImageVariants.scale(img, 0.5), true),
            new Variant("quarter-size", img -> ImageVariants.scale(img, 0.25), true),
            new Variant("tilt+15", img -> ImageVariants.rotateDegrees(img, 15), false),
            new Variant("tilt-15", img -> ImageVariants.rotateDegrees(img, -15), false),
            new Variant("tilt+30", img -> ImageVariants.rotateDegrees(img, 30), false),
            new Variant("tilt-30", img -> ImageVariants.rotateDegrees(img, -30), false),
            new Variant("tilt+45", img -> ImageVariants.rotateDegrees(img, 45), false),
            new Variant("tilt-45", img -> ImageVariants.rotateDegrees(img, -45), false),
            new Variant("sharpen", ImageVariants::sharpen, false),
            new Variant("unsharp-3", img -> ImageVariants.unsharpMask(img, 3, 1.5), false),
            new Variant("unsharp-6", img -> ImageVariants.unsharpMask(img, 6, 2.0), false),
            new Variant("unsharp-6/global", img -> ImageVariants.unsharpMask(img, 6, 2.0), true),
            new Variant("half-size/unsharp", img -> ImageVariants.unsharpMask(ImageVariants.scale(img, 0.5), 3, 2.0), false));

    static Optional<Scan> tryDecode(BufferedImage image, Variant variant) {
        LuminanceSource source = new BufferedImageLuminanceSource(image);
        Binarizer binarizer = variant.globalBinarizer() ? new GlobalHistogramBinarizer(source) : new HybridBinarizer(source);
        MultiFormatReader reader = new MultiFormatReader();
        try {
            Result result = reader.decode(new BinaryBitmap(binarizer), HINTS);
            return toScan(result, variant.name());
        } catch (NotFoundException e) {
            return Optional.empty();
        } finally {
            reader.reset();
        }
    }

    private static Optional<Scan> toScan(Result result, String variant) {
        BarcodeFormat format = result.getBarcodeFormat();
        String text = result.getText();
        return Gtin.fromScan(text, format == BarcodeFormat.UPC_E)
                .map(gtin -> new Scan(text, format, gtin, variant));
    }

    private static Map<DecodeHintType, Object> hints() {
        Map<DecodeHintType, Object> hints = new EnumMap<>(DecodeHintType.class);
        hints.put(DecodeHintType.TRY_HARDER, Boolean.TRUE);
        hints.put(DecodeHintType.POSSIBLE_FORMATS,
                List.of(BarcodeFormat.EAN_13, BarcodeFormat.EAN_8, BarcodeFormat.UPC_A, BarcodeFormat.UPC_E));
        return Map.copyOf(hints);
    }
}
