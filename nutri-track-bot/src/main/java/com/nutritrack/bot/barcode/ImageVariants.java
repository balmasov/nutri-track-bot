package com.nutritrack.bot.barcode;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.AffineTransform;
import java.awt.image.BufferedImage;
import java.awt.image.ConvolveOp;
import java.awt.image.Kernel;

/** Image transformations used to retry barcode decoding (all return new images). */
final class ImageVariants {

    private ImageVariants() {
    }

    static BufferedImage toRgb(BufferedImage image) {
        if (image.getType() == BufferedImage.TYPE_INT_RGB) {
            return image;
        }
        BufferedImage rgb = new BufferedImage(image.getWidth(), image.getHeight(), BufferedImage.TYPE_INT_RGB);
        Graphics2D g = rgb.createGraphics();
        g.setColor(Color.WHITE); // transparent PNG areas become white, not black
        g.fillRect(0, 0, image.getWidth(), image.getHeight());
        g.drawImage(image, 0, 0, null);
        g.dispose();
        return rgb;
    }

    static BufferedImage limitSize(BufferedImage image, int maxSide) {
        int longer = Math.max(image.getWidth(), image.getHeight());
        return longer <= maxSide ? image : scale(image, (double) maxSide / longer);
    }

    static BufferedImage scale(BufferedImage image, double factor) {
        int width = Math.max(1, (int) Math.round(image.getWidth() * factor));
        int height = Math.max(1, (int) Math.round(image.getHeight() * factor));
        BufferedImage scaled = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = scaled.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
        g.drawImage(image, 0, 0, width, height, null);
        g.dispose();
        return scaled;
    }

    /** Rotates clockwise by {@code quarters} × 90°. */
    static BufferedImage rotateQuarter(BufferedImage image, int quarters) {
        int q = ((quarters % 4) + 4) % 4;
        int w = image.getWidth();
        int h = image.getHeight();
        BufferedImage rotated = new BufferedImage(q % 2 == 0 ? w : h, q % 2 == 0 ? h : w, BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int rgb = image.getRGB(x, y);
                switch (q) {
                    case 0 -> rotated.setRGB(x, y, rgb);
                    case 1 -> rotated.setRGB(h - 1 - y, x, rgb);
                    case 2 -> rotated.setRGB(w - 1 - x, h - 1 - y, rgb);
                    default -> rotated.setRGB(y, w - 1 - x, rgb);
                }
            }
        }
        return rotated;
    }

    /** Rotates by any angle around the center; the canvas grows so nothing is cut off (white corners). */
    static BufferedImage rotateDegrees(BufferedImage image, double degrees) {
        double radians = Math.toRadians(degrees);
        double sin = Math.abs(Math.sin(radians));
        double cos = Math.abs(Math.cos(radians));
        int w = image.getWidth();
        int h = image.getHeight();
        int newW = (int) Math.ceil(w * cos + h * sin);
        int newH = (int) Math.ceil(h * cos + w * sin);
        BufferedImage rotated = new BufferedImage(newW, newH, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = rotated.createGraphics();
        g.setColor(Color.WHITE);
        g.fillRect(0, 0, newW, newH);
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        AffineTransform transform = new AffineTransform();
        transform.translate(newW / 2.0, newH / 2.0);
        transform.rotate(radians);
        transform.translate(-w / 2.0, -h / 2.0);
        g.drawImage(image, transform, null);
        g.dispose();
        return rotated;
    }

    /** Grayscale with the 1st–99th percentile of luminance stretched to black–white (dim or washed-out photos). */
    static BufferedImage contrastStretch(BufferedImage image) {
        int w = image.getWidth();
        int h = image.getHeight();
        int[] lum = new int[w * h];
        int[] histogram = new int[256];
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int rgb = image.getRGB(x, y);
                int l = luminance(rgb);
                lum[y * w + x] = l;
                histogram[l]++;
            }
        }
        int low = percentile(histogram, w * h, 0.01);
        int high = percentile(histogram, w * h, 0.99);
        double range = Math.max(1, high - low);
        BufferedImage out = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        for (int i = 0; i < lum.length; i++) {
            int v = (int) Math.round((lum[i] - low) * 255 / range);
            v = Math.max(0, Math.min(255, v));
            out.setRGB(i % w, i / w, (v << 16) | (v << 8) | v);
        }
        return out;
    }

    /** The middle {@code fraction} of the width and height, scaled up to the original size. */
    static BufferedImage centerCrop(BufferedImage image, double fraction) {
        int w = (int) Math.round(image.getWidth() * fraction);
        int h = (int) Math.round(image.getHeight() * fraction);
        BufferedImage crop = image.getSubimage((image.getWidth() - w) / 2, (image.getHeight() - h) / 2, w, h);
        return scale(crop, 1 / fraction);
    }

    static BufferedImage sharpen(BufferedImage image) {
        float[] kernel = {
                0, -1, 0,
                -1, 5, -1,
                0, -1, 0};
        return new ConvolveOp(new Kernel(3, 3, kernel), ConvolveOp.EDGE_NO_OP, null).filter(image, null);
    }

    /**
     * Unsharp mask on the luminance: {@code out = in + amount × (in − blur(in))}; recovers edges of a
     * slightly out-of-focus photo.
     */
    static BufferedImage unsharpMask(BufferedImage image, int radius, double amount) {
        BufferedImage blurred = gaussianBlur(image, radius);
        int w = image.getWidth();
        int h = image.getHeight();
        BufferedImage out = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int l = luminance(image.getRGB(x, y));
                int b = luminance(blurred.getRGB(x, y));
                int v = (int) Math.round(l + amount * (l - b));
                v = Math.max(0, Math.min(255, v));
                out.setRGB(x, y, (v << 16) | (v << 8) | v);
            }
        }
        return out;
    }

    static BufferedImage gaussianBlur(BufferedImage image, int radius) {
        int size = radius * 2 + 1;
        float[] kernel = new float[size];
        double sigma = radius / 2.0 + 0.5;
        float sum = 0;
        for (int i = 0; i < size; i++) {
            int d = i - radius;
            kernel[i] = (float) Math.exp(-(d * d) / (2 * sigma * sigma));
            sum += kernel[i];
        }
        for (int i = 0; i < size; i++) {
            kernel[i] /= sum;
        }
        BufferedImage horizontal = new ConvolveOp(new Kernel(size, 1, kernel), ConvolveOp.EDGE_NO_OP, null)
                .filter(image, null);
        return new ConvolveOp(new Kernel(1, size, kernel), ConvolveOp.EDGE_NO_OP, null).filter(horizontal, null);
    }

    private static int luminance(int rgb) {
        return (((rgb >> 16) & 0xff) * 299 + ((rgb >> 8) & 0xff) * 587 + (rgb & 0xff) * 114) / 1000;
    }

    private static int percentile(int[] histogram, int total, double p) {
        long target = Math.round(total * p);
        long seen = 0;
        for (int i = 0; i < histogram.length; i++) {
            seen += histogram[i];
            if (seen >= target) {
                return i;
            }
        }
        return 255;
    }
}
