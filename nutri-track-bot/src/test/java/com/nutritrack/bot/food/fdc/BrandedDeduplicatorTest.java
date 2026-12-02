package com.nutritrack.bot.food.fdc;

import org.junit.jupiter.api.Test;

import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;

class BrandedDeduplicatorTest {

    private static BrandedRecord record(long fdcId, String modified, String available, String discontinued) {
        return new BrandedRecord(fdcId, "41143051603", "Sun-Maid", 40.0, "g", "1/4 cup (40g)",
                modified == null ? null : LocalDate.parse(modified),
                available == null ? null : LocalDate.parse(available),
                discontinued == null ? null : LocalDate.parse(discontinued), "15 OZ/425 g");
    }

    @Test
    void keepsLatestModifiedThenLatestAvailableAndDropsDiscontinued() {
        BrandedDeduplicator dedup = new BrandedDeduplicator();
        dedup.offer(record(1106077, "2020-09-22", "2020-11-13", null));
        dedup.offer(record(2519126, "2022-01-19", "2023-04-27", null));
        dedup.offer(record(2386246, "2020-11-23", "2022-12-22", null));
        dedup.offer(record(2330767, "2022-01-19", "2022-07-29", null));
        dedup.offer(record(2758802, "2023-11-20", "2026-04-23", "2023-11-20"));

        assertThat(dedup.winners()).extracting(BrandedRecord::fdcId).containsExactly(2519126L);
        assertThat(dedup.offered()).isEqualTo(5);
        assertThat(dedup.duplicatesDropped()).isEqualTo(4);
    }

    @Test
    void keepsADiscontinuedProductWhenItIsTheOnlyRecord() {
        BrandedDeduplicator dedup = new BrandedDeduplicator();
        dedup.offer(record(1, "2020-01-01", "2020-02-01", "2021-01-01"));
        dedup.offer(record(2, "2019-01-01", "2019-02-01", "2020-01-01"));
        assertThat(dedup.winners()).extracting(BrandedRecord::fdcId).containsExactly(1L);
    }

    @Test
    void missingDatesLose() {
        BrandedDeduplicator dedup = new BrandedDeduplicator();
        dedup.offer(record(5, null, null, null));
        dedup.offer(record(3, "2020-01-01", null, null));
        assertThat(dedup.winners()).extracting(BrandedRecord::fdcId).containsExactly(3L);
    }

    @Test
    void normalizesServingUnits() {
        assertThat(BrandedRecord.normalizeUnit("GRM")).isEqualTo("g");
        assertThat(BrandedRecord.normalizeUnit("GM")).isEqualTo("g");
        assertThat(BrandedRecord.normalizeUnit("MLT")).isEqualTo("ml");
        assertThat(BrandedRecord.normalizeUnit("ml")).isEqualTo("ml");
        assertThat(BrandedRecord.normalizeUnit("MG")).isEqualTo("mg");
        assertThat(BrandedRecord.normalizeUnit(" ")).isNull();
        assertThat(record(1, null, null, null).hasMeasurableServing()).isTrue();
    }
}
