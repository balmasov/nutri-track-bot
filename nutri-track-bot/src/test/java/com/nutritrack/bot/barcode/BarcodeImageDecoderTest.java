package com.nutritrack.bot.barcode;

import com.google.zxing.BarcodeFormat;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Decoding of the committed fixture photos ({@link BarcodeFixtureGenerator}): sharp, rotated, tilted,
 * blurry-but-decodable, dim, small, off-center in a large photo, and one without a barcode. Two fixtures
 * (tilted by 50°, very noisy) make plain ZXing return a wrong 8-digit code; the decoder must still
 * return the UPC-A.
 */
class BarcodeImageDecoderTest {

    private final BarcodeImageDecoder decoder = new BarcodeImageDecoder();

    @ParameterizedTest(name = "{0}")
    @CsvSource({
            "upca-sharp.jpg,                      UPC_A,  041143051603,  41143051603",
            "upca-unknown.jpg,                    UPC_A,  012345678905,  12345678905",
            "upca-rotated-90.jpg,                 UPC_A,  041143051603,  41143051603",
            "ean13-upside-down.jpg,               EAN_13, 4006381333931, 4006381333931",
            "upca-tilted-20.jpg,                  UPC_A,  041143051603,  41143051603",
            "upca-tilted-35.jpg,                  UPC_A,  041143051603,  41143051603",
            "upca-tilted-50.jpg,                  UPC_A,  041143051603,  41143051603",
            "upca-very-noisy.jpg,                 UPC_A,  041143051603,  41143051603",
            "upca-blurry.jpg,                     UPC_A,  041143051603,  41143051603",
            "upca-very-blurry.jpg,                UPC_A,  041143051603,  41143051603",
            "upca-dim-low-contrast.jpg,           UPC_A,  041143051603,  41143051603",
            "upce-small.jpg,                      UPC_E,  04252614,      42100005264",
            "ean8.jpg,                            EAN_8,  96385074,      96385074",
            "ean13-large-photo-off-center.jpg,    EAN_13, 4006381333931, 4006381333931",
            "upca-sharp.png,                      UPC_A,  041143051603,  41143051603",
    })
    void decodesFixturePhotos(String file, BarcodeFormat format, String text, String gtin) throws IOException {
        BarcodeImageDecoder.Outcome outcome = decoder.decode(read(file));

        assertThat(outcome).isInstanceOf(BarcodeImageDecoder.Found.class);
        BarcodeImageDecoder.Scan scan = ((BarcodeImageDecoder.Found) outcome).scan();
        System.out.printf("%-36s decoded by variant %s%n", file, scan.variant());
        assertThat(scan.format()).isEqualTo(format);
        assertThat(scan.text()).isEqualTo(text);
        assertThat(scan.gtin()).isEqualTo(gtin);
    }

    @Test
    void photoWithoutBarcodeIsNoBarcode() throws IOException {
        assertThat(decoder.decode(read("no-barcode.jpg"))).isInstanceOf(BarcodeImageDecoder.NoBarcode.class);
    }

    @Test
    void notAnImageIsUnreadable() {
        assertThat(decoder.decode("%PDF-1.4 not an image".getBytes())).isInstanceOf(BarcodeImageDecoder.Unreadable.class);
        assertThat(decoder.decode(new byte[0])).isInstanceOf(BarcodeImageDecoder.Unreadable.class);
        assertThat(decoder.decode((byte[]) null)).isInstanceOf(BarcodeImageDecoder.Unreadable.class);
    }

    static byte[] read(String file) throws IOException {
        try (InputStream in = BarcodeImageDecoderTest.class.getResourceAsStream("/barcodes/" + file)) {
            assertThat(in).as(file).isNotNull();
            return in.readAllBytes();
        }
    }
}
