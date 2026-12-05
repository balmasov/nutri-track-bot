package com.nutritrack.bot.food.model;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class GtinTest {

    @Test
    void upcAAndEan13AndGtin14AreTheSameProduct() {
        assertThat(Gtin.normalize("012345678905")).contains("12345678905");
        assertThat(Gtin.normalize("0012345678905")).contains("12345678905");
        assertThat(Gtin.normalize("00012345678905")).contains("12345678905");
        assertThat(Gtin.normalize("12345678905")).contains("12345678905");
    }

    @Test
    void ignoresSpacesAndDashes() {
        assertThat(Gtin.normalize(" 0 41143-05160 3 ")).contains("41143051603");
    }

    @Test
    void rejectsNonCodes() {
        assertThat(Gtin.normalize("abc")).isEmpty();
        assertThat(Gtin.normalize("000000")).isEmpty();
        assertThat(Gtin.normalize("123456789012345")).isEmpty();
        assertThat(Gtin.normalize(null)).isEmpty();
        assertThat(Gtin.normalize("")).isEmpty();
    }

    @Test
    void barcodeMessagesAre8Or12Or13Digits() {
        assertThat(Gtin.looksLikeBarcode("96385074")).isTrue();
        assertThat(Gtin.looksLikeBarcode("041143051603")).isTrue();
        assertThat(Gtin.looksLikeBarcode("0041143051603")).isTrue();
        assertThat(Gtin.looksLikeBarcode(" 0041143051603 ")).isTrue();
        assertThat(Gtin.looksLikeBarcode("250")).isFalse();
        assertThat(Gtin.looksLikeBarcode("1234567890")).isFalse();
        assertThat(Gtin.looksLikeBarcode("00041143051603")).isFalse();
        assertThat(Gtin.looksLikeBarcode("rice")).isFalse();
        assertThat(Gtin.looksLikeBarcode(null)).isFalse();
    }

    @Test
    void displaysAs13Digits() {
        assertThat(Gtin.toEan13("41143051603")).isEqualTo("0041143051603");
        assertThat(Gtin.toEan13("12345678901234")).isEqualTo("12345678901234");
    }

    @Test
    void upcEExpandsToUpcA() {
        // the three manufacturer/product splits and the plain one
        assertThat(Gtin.expandUpcE("04252614")).contains("042100005264");
        assertThat(Gtin.expandUpcE("01234505")).contains("012000003455");
        assertThat(Gtin.expandUpcE("01234531")).contains("012300000451");
        assertThat(Gtin.expandUpcE("01234543")).contains("012340000053");
        assertThat(Gtin.expandUpcE("01234558")).contains("012345000058");
        assertThat(Gtin.expandUpcE("04252615")).isEmpty(); // wrong check digit
        assertThat(Gtin.expandUpcE("24252614")).isEmpty(); // number system 2 has no UPC-E
        assertThat(Gtin.expandUpcE("0425261")).isEmpty();
    }

    @Test
    void checkDigits() {
        assertThat(Gtin.hasValidCheckDigit("041143051603")).isTrue();
        assertThat(Gtin.hasValidCheckDigit("0041143051603")).isTrue();
        assertThat(Gtin.hasValidCheckDigit("4006381333931")).isTrue();
        assertThat(Gtin.hasValidCheckDigit("96385074")).isTrue();
        assertThat(Gtin.hasValidCheckDigit("041143051604")).isFalse();
        assertThat(Gtin.hasValidCheckDigit("1234567")).isFalse();
    }

    @Test
    void typedEightDigitsAreEan8ThenUpcE() {
        assertThat(Gtin.candidates("04252614")).containsExactly("4252614", "42100005264");
        assertThat(Gtin.candidates("96385074")).containsExactly("96385074");
        // the UPC-A, its EAN-13 form and the UPC-E of the same product meet in one normalized GTIN
        assertThat(Gtin.candidates("042100005264")).containsExactly("42100005264");
        assertThat(Gtin.candidates("0042100005264")).containsExactly("42100005264");
        assertThat(Gtin.candidates("abc")).isEmpty();
    }

    @Test
    void scannedUpcEIsExpanded() {
        assertThat(Gtin.fromScan("04252614", true)).contains("42100005264");
        assertThat(Gtin.fromScan("041143051603", false)).contains("41143051603");
        assertThat(Gtin.fromScan("96385074", false)).contains("96385074");
    }
}
