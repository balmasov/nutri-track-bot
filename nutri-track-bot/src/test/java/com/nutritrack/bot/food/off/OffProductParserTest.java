package com.nutritrack.bot.food.off;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.nutritrack.bot.food.model.OffProduct;
import org.junit.jupiter.api.Test;

import java.io.BufferedReader;
import java.io.StringReader;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class OffProductParserTest {

    private final ObjectMapper mapper = new ObjectMapper();

    @Test
    void parsesTheDocumentedNutrimentFields() throws Exception {
        Optional<OffProduct> product = OffProductParser.parse(mapper.readTree("""
                {"code":"0000105000042","product_name":"Lagg's, herbal tea, peppermint","brands":"Lagg's",
                 "countries_tags":["en:united-states"],"serving_size":"1.61 ONZ (45 g)","serving_quantity":45,
                 "product_quantity":"425","product_quantity_unit":"g","last_modified_t":1700000000,
                 "nutriments":{"energy-kcal_100g":12,"proteins_100g":0,"fat_100g":0.5,"carbohydrates_100g":1.47,
                               "sodium_100g":0.004,"sugars_100g":"1.1"}}"""), "dump");

        assertThat(product).hasValueSatisfying(p -> {
            assertThat(p.code()).isEqualTo("105000042");
            assertThat(p.per100().kcal()).isEqualTo(12.0);
            assertThat(p.per100().protein()).isEqualTo(0.0);
            assertThat(p.per100().sugars()).isEqualTo(1.1);
            assertThat(p.per100().fiber()).isNull();
            assertThat(p.per100().sodiumMg()).isCloseTo(4.0, within(1e-9));
            assertThat(p.servingQuantity()).isEqualTo(45.0);
            assertThat(p.packageQuantity()).isEqualTo(425.0);
            assertThat(p.lastModifiedT()).isEqualTo(1700000000L);
            assertThat(OffProductParser.soldInUs(p)).isTrue();
        });
    }

    @Test
    void convertsKilojoulesWhenKcalIsMissing() throws Exception {
        Optional<OffProduct> product = OffProductParser.parse(mapper.readTree("""
                {"code":"4006040002005","product_name_en":"Rye bread","product_name":"Roggenbrot",
                 "countries_tags":["en:germany"],"nutriments":{"energy-kj_100g":836.8}}"""), "api");
        assertThat(product).hasValueSatisfying(p -> {
            assertThat(p.per100().kcal()).isCloseTo(200.0, within(0.01));
            assertThat(p.productName()).isEqualTo("Rye bread");
            assertThat(p.packageQuantity()).isNull();
            assertThat(OffProductParser.soldInUs(p)).isFalse();
        });
    }

    @Test
    void rejectsProductsWithoutBarcodeOrEnergy() throws Exception {
        assertThat(OffProductParser.parse(mapper.readTree("""
                {"code":"","nutriments":{"energy-kcal_100g":100}}"""), "dump")).isEmpty();
        assertThat(OffProductParser.parse(mapper.readTree("""
                {"code":"0000105000011","nutriments":{"energy-kcal":280}}"""), "dump")).isEmpty();
        assertThat(OffProductParser.parse(mapper.readTree("""
                {"code":"0000105000011","nutriments":{"energy-kcal_100g":"NaN"}}"""), "dump")).isEmpty();
    }

    @Test
    void rejectsPhysicallyImpossibleValues() throws Exception {
        // real dump row: 176.71 kcal per 15 g serving entered as per-100 g value
        assertThat(OffProductParser.parse(mapper.readTree("""
                {"code":"0041190047864","nutriments":{"energy-kcal_100g":1180}}"""), "dump")).isEmpty();
        assertThat(OffProductParser.parse(mapper.readTree("""
                {"code":"0041190047864","nutriments":{"energy-kcal_100g":400,"fat_100g":60,"carbohydrates_100g":60}}"""),
                "dump")).isEmpty();
    }

    @Test
    void rateLimiterAllowsTenPerMinute() {
        MutableClock clock = new MutableClock();
        SlidingWindowRateLimiter limiter = new SlidingWindowRateLimiter(10, Duration.ofMinutes(1), clock);
        for (int i = 0; i < 10; i++) {
            assertThat(limiter.tryAcquire()).isTrue();
        }
        assertThat(limiter.tryAcquire()).isFalse();
        clock.advance(Duration.ofSeconds(61));
        assertThat(limiter.tryAcquire()).isTrue();
    }

    private static final class MutableClock extends Clock {
        private Instant now = Instant.parse("2026-01-01T00:00:00Z");

        void advance(Duration duration) {
            now = now.plus(duration);
        }

        @Override
        public ZoneOffset getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(java.time.ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }
}
