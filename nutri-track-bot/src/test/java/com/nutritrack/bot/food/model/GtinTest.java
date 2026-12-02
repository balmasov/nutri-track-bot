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
}
