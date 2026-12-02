package com.nutritrack.bot.barcode;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.EncodeHintType;
import com.google.zxing.MultiFormatWriter;
import com.google.zxing.WriterException;
import com.google.zxing.client.j2se.MatrixToImageWriter;
import com.google.zxing.common.BitMatrix;

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.ImageOutputStream;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.AffineTransform;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.Random;

/**
 * Generates the committed barcode "photos" in {@code src/test/resources/barcodes/} (no real photos are
 * available): a ZXing-rendered symbol on a white label, placed on a package-like background with
 * gradient, shapes and text, then rotated / tilted / blurred / dimmed, with sensor noise and JPEG
 * compression like a phone photo. Deterministic (fixed seeds).
 * <p>
 * Regenerate by running {@link #main} (e.g. from the IDE) in the {@code nutri-track-bot} module directory.
 */
public final class BarcodeFixtureGenerator {

    /** Sun-Maid golden raisins in the FDC Branded test fixture. */
    public static final String RAISINS_UPC_A = "041143051603";
    /** Not in any test database. */
    public static final String UNKNOWN_UPC_A = "012345678905";
    public static final String UPC_E = "04252614";
    public static final String EAN_8 = "96385074";
    public static final String EAN_13 = "4006381333931";

    private BarcodeFixtureGenerator() {
    }

    public static void main(String[] args) throws Exception {
        Path dir = Path.of(args.length > 0 ? args[0] : "src/test/resources/barcodes");
        Files.createDirectories(dir);
        for (Map.Entry<String, BufferedImage> fixture : fixtures().entrySet()) {
            Path file = dir.resolve(fixture.getKey());
            if (fixture.getKey().endsWith(".png")) {
                ImageIO.write(fixture.getValue(), "png", file.toFile()); // an image sent as a document
            } else {
                writeJpeg(fixture.getValue(), file, 0.8f);
            }
        }
    }

    static Map<String, BufferedImage> fixtures() throws WriterException {
        return Map.ofEntries(
                Map.entry("upca-sharp.jpg", photo(symbol(BarcodeFormat.UPC_A, RAISINS_UPC_A, 3), 1280, 960, 0, 0.0, 0, 6, 1)),
                Map.entry("upca-unknown.jpg", photo(symbol(BarcodeFormat.UPC_A, UNKNOWN_UPC_A, 3), 1280, 960, 0, 0.0, 0, 6, 2)),
                Map.entry("upca-rotated-90.jpg", photo(symbol(BarcodeFormat.UPC_A, RAISINS_UPC_A, 3), 1280, 960, 90, 0.0, 0, 6, 3)),
                Map.entry("ean13-upside-down.jpg", photo(symbol(BarcodeFormat.EAN_13, EAN_13, 3), 1280, 960, 180, 0.0, 0, 6, 4)),
                Map.entry("upca-tilted-20.jpg", photo(symbol(BarcodeFormat.UPC_A, RAISINS_UPC_A, 3), 1280, 960, 20, 0.0, 0, 8, 5)),
                Map.entry("upca-tilted-35.jpg", photo(symbol(BarcodeFormat.UPC_A, RAISINS_UPC_A, 3), 1280, 960, -35, 0.0, 1, 8, 12)),
                // ZXing alone reads a wrong EAN-8 out of these two (regression fixtures for the 8-digit rule)
                Map.entry("upca-tilted-50.jpg", photo(symbol(BarcodeFormat.UPC_A, RAISINS_UPC_A, 3), 1280, 960, 50, 0.0, 1, 8, 250)),
                Map.entry("upca-very-noisy.jpg", photo(symbol(BarcodeFormat.UPC_A, RAISINS_UPC_A, 3), 1280, 960, 0, 0.0, 1, 45, 445)),
                Map.entry("upca-very-blurry.jpg", photo(symbol(BarcodeFormat.UPC_A, RAISINS_UPC_A, 3), 1280, 960, 0, 0.0, 6, 10, 13)),
                Map.entry("upca-sharp.png", photo(symbol(BarcodeFormat.UPC_A, RAISINS_UPC_A, 2), 800, 600, 0, 0.0, 0, 0, 14)),
                Map.entry("upca-blurry.jpg", photo(symbol(BarcodeFormat.UPC_A, RAISINS_UPC_A, 3), 1280, 960, 0, 0.0, 3, 10, 6)),
                Map.entry("upca-dim-low-contrast.jpg", photo(symbol(BarcodeFormat.UPC_A, RAISINS_UPC_A, 3), 1280, 960, 0, 0.55, 1, 8, 7)),
                Map.entry("upce-small.jpg", photo(symbol(BarcodeFormat.UPC_E, UPC_E, 2), 1280, 960, 0, 0.0, 1, 6, 8)),
                Map.entry("ean8.jpg", photo(symbol(BarcodeFormat.EAN_8, EAN_8, 3), 1280, 960, -8, 0.0, 1, 6, 9)),
                Map.entry("ean13-large-photo-off-center.jpg", offCenter(symbol(BarcodeFormat.EAN_13, EAN_13, 4), 10)),
                Map.entry("no-barcode.jpg", photo(null, 1280, 960, 0, 0.0, 1, 8, 11)));
    }

    /** The symbol on a white label with its human-readable digits below, as printed on packages. */
    static BufferedImage symbol(BarcodeFormat format, String digits, int moduleWidth) throws WriterException {
        BitMatrix matrix = new MultiFormatWriter().encode(digits, format, 0, 0, Map.of(EncodeHintType.MARGIN, 0));
        int bars = matrix.getWidth();
        int width = bars * moduleWidth;
        int barHeight = (int) (width * 0.55);
        int quiet = 12 * moduleWidth;
        BufferedImage label = new BufferedImage(width + 2 * quiet, barHeight + 2 * quiet + 18 * moduleWidth / 2,
                BufferedImage.TYPE_INT_RGB);
        Graphics2D g = label.createGraphics();
        g.setColor(Color.WHITE);
        g.fillRect(0, 0, label.getWidth(), label.getHeight());
        BufferedImage bits = MatrixToImageWriter.toBufferedImage(matrix);
        g.drawImage(bits, quiet, quiet, width, barHeight, null);
        g.setColor(Color.BLACK);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 7 * moduleWidth));
        g.drawString(digits, quiet, quiet + barHeight + 8 * moduleWidth);
        g.dispose();
        return label;
    }

    /**
     * @param rotation  degrees, applied to the whole photo (90/180 = phone held sideways/upside down;
     *                  other values = barcode at an angle)
     * @param dim       0 = normal, up to 1 = barcode almost invisible (gray on gray)
     * @param blur      Gaussian blur radius in pixels (out of focus / camera shake)
     * @param noise     sensor noise amplitude (0–255)
     */
    static BufferedImage photo(BufferedImage label, int width, int height, int rotation, double dim, int blur, int noise,
                               long seed) {
        Random random = new Random(seed);
        BufferedImage photo = background(width, height, random);
        Graphics2D g = photo.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        if (label != null) {
            BufferedImage placed = dim > 0 ? dimmed(label, dim) : label;
            double scale = Math.min(width * 0.5 / placed.getWidth(), height * 0.5 / placed.getHeight());
            if (label.getWidth() < 250) {
                scale = Math.min(scale, 1.4); // a small UPC-E stays small
            }
            int w = (int) (placed.getWidth() * scale);
            int h = (int) (placed.getHeight() * scale);
            AffineTransform transform = new AffineTransform();
            transform.translate(width / 2.0 + random.nextInt(60) - 30, height / 2.0 + random.nextInt(40) - 20);
            if (rotation % 90 != 0) {
                transform.rotate(Math.toRadians(rotation));
            }
            transform.translate(-w / 2.0, -h / 2.0);
            transform.scale(scale, scale);
            g.drawImage(placed, transform, null);
        }
        g.dispose();
        if (dim > 0) {
            photo = darken(photo, 1 - dim * 0.5);
        }
        if (rotation % 90 == 0 && rotation % 360 != 0) {
            photo = ImageVariants.rotateQuarter(photo, rotation / 90);
        }
        if (blur > 0) {
            photo = gaussianBlur(photo, blur);
        }
        return addNoise(photo, noise, random);
    }

    /** A 2560×1920 photo with a small barcode near a corner. */
    static BufferedImage offCenter(BufferedImage label, long seed) {
        Random random = new Random(seed);
        BufferedImage photo = background(2560, 1920, random);
        Graphics2D g = photo.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        g.drawImage(label, 1700, 1250, (int) (label.getWidth() * 1.2), (int) (label.getHeight() * 1.2), null);
        g.dispose();
        return addNoise(gaussianBlur(photo, 1), 6, random);
    }

    private static BufferedImage background(int width, int height, Random random) {
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = image.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        Color a = new Color(150 + random.nextInt(90), 80 + random.nextInt(120), 40 + random.nextInt(100));
        Color b = new Color(60 + random.nextInt(80), 40 + random.nextInt(80), 20 + random.nextInt(60));
        g.setPaint(new GradientPaint(0, 0, a, width, height, b));
        g.fillRect(0, 0, width, height);
        // package artwork: blobs, stripes and words
        for (int i = 0; i < 14; i++) {
            g.setColor(new Color(random.nextInt(256), random.nextInt(256), random.nextInt(256), 90 + random.nextInt(120)));
            int x = random.nextInt(width);
            int y = random.nextInt(height);
            int s = 40 + random.nextInt(260);
            if (i % 3 == 0) {
                g.fillOval(x, y, s, (int) (s * 0.7));
            } else if (i % 3 == 1) {
                g.setStroke(new BasicStroke(4 + random.nextInt(18)));
                g.drawLine(x, y, x + random.nextInt(400) - 200, y + random.nextInt(400) - 200);
            } else {
                g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 30 + random.nextInt(60)));
                g.drawString(new String[]{"GOLDEN", "Natural", "NET WT 15 OZ", "Nutrition Facts", "Serving size",
                        "Calories 130", "Total Fat 0g"}[random.nextInt(7)], x, y);
            }
        }
        g.dispose();
        return image;
    }

    private static BufferedImage dimmed(BufferedImage label, double dim) {
        BufferedImage out = new BufferedImage(label.getWidth(), label.getHeight(), BufferedImage.TYPE_INT_RGB);
        int dark = (int) (dim * 150);          // black bars become gray
        int light = 255 - (int) (dim * 70);    // white becomes light gray
        for (int y = 0; y < label.getHeight(); y++) {
            for (int x = 0; x < label.getWidth(); x++) {
                int v = label.getRGB(x, y) & 0xff;
                int mapped = dark + (light - dark) * v / 255;
                out.setRGB(x, y, (mapped << 16) | (mapped << 8) | mapped);
            }
        }
        return out;
    }

    private static BufferedImage darken(BufferedImage image, double factor) {
        BufferedImage out = new BufferedImage(image.getWidth(), image.getHeight(), BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < image.getHeight(); y++) {
            for (int x = 0; x < image.getWidth(); x++) {
                int rgb = image.getRGB(x, y);
                int r = (int) (((rgb >> 16) & 0xff) * factor);
                int gr = (int) (((rgb >> 8) & 0xff) * factor);
                int b = (int) ((rgb & 0xff) * factor);
                out.setRGB(x, y, (r << 16) | (gr << 8) | b);
            }
        }
        return out;
    }

    static BufferedImage gaussianBlur(BufferedImage image, int radius) {
        return ImageVariants.gaussianBlur(image, radius);
    }

    private static BufferedImage addNoise(BufferedImage image, int amplitude, Random random) {
        BufferedImage out = new BufferedImage(image.getWidth(), image.getHeight(), BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < image.getHeight(); y++) {
            for (int x = 0; x < image.getWidth(); x++) {
                int rgb = image.getRGB(x, y);
                int n = (int) (random.nextGaussian() * amplitude);
                int r = clamp(((rgb >> 16) & 0xff) + n);
                int gr = clamp(((rgb >> 8) & 0xff) + n);
                int b = clamp((rgb & 0xff) + n);
                out.setRGB(x, y, (r << 16) | (gr << 8) | b);
            }
        }
        return out;
    }

    private static int clamp(int v) {
        return Math.max(0, Math.min(255, v));
    }

    static void writeJpeg(BufferedImage image, Path file, float quality) throws IOException {
        ImageWriter writer = ImageIO.getImageWritersByFormatName("jpeg").next();
        ImageWriteParam param = writer.getDefaultWriteParam();
        param.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
        param.setCompressionQuality(quality);
        try (ImageOutputStream out = ImageIO.createImageOutputStream(Files.newOutputStream(file))) {
            writer.setOutput(out);
            writer.write(null, new IIOImage(image, null, null), param);
        } finally {
            writer.dispose();
        }
    }
}
