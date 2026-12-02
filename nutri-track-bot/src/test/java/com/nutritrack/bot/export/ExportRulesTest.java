package com.nutritrack.bot.export;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;

/** Periods, entry types, rounding and the size bounds of rows. */
class ExportRulesTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 2);

    @Test
    void periodsByLocalDate() {
        assertThat(ExportPeriod.LAST_30_DAYS.from(TODAY)).isEqualTo(LocalDate.of(2026, 11, 3));
        assertThat(ExportPeriod.THIS_YEAR.from(TODAY)).isEqualTo(LocalDate.of(2026, 1, 1));
        assertThat(ExportPeriod.ALL.from(TODAY)).isNull();
        assertThat(ExportPeriod.fromCode("year")).contains(ExportPeriod.THIS_YEAR);
        assertThat(ExportPeriod.fromCode("week")).isEmpty();
        assertThat(ExportFormat.fromCode("xlsx")).contains(ExportFormat.XLSX);
    }

    @Test
    void entryTypeFollowsWhatItWasLoggedFrom() {
        assertThat(ExportService.type(row(null, null, null, "off", "12345678", BigDecimal.TEN))).isEqualTo("off_product");
        assertThat(ExportService.type(row(null, null, 5L, "user", null, BigDecimal.TEN))).isEqualTo("recipe");
        assertThat(ExportService.type(row(7L, "user", null, "user", null, BigDecimal.TEN))).isEqualTo("user_product");
        assertThat(ExportService.type(row(7L, "fdc_fndds", null, "fdc_fndds", null, BigDecimal.TEN))).isEqualTo("food");
        assertThat(ExportService.type(row(null, null, null, "user", null, null))).isEqualTo("quick_add");
        assertThat(ExportService.fdcId("fdc_sr_legacy", "170685")).isEqualTo("170685");
        assertThat(ExportService.fdcId("user", "user:1:2")).isNull();
    }

    @Test
    void valuesAreRoundedToTwoDecimalsWithoutTrailingZeros() {
        assertThat(ExportService.round(new BigDecimal("123.456789"))).isEqualByComparingTo("123.46");
        assertThat(Cells.text(ExportService.round(new BigDecimal("200.000")))).isEqualTo("200");
        assertThat(Cells.text(ExportService.round(new BigDecimal("1E+3")))).isEqualTo("1000");
        assertThat(Cells.text(ExportService.round(new BigDecimal("0.005")))).isEqualTo("0.01");
        assertThat(ExportService.round(null)).isNull();
        assertThat(Cells.text(LocalDate.of(2026, 1, 2))).isEqualTo("2026-01-02");
        assertThat(Cells.text(null)).isEmpty();
    }

    @Test
    void sizeBoundsCoverMultiByteTextAndEscaping() {
        assertThat(Cells.utf8Length("гречка")).isEqualTo(12);
        assertThat(Cells.utf8Length("🍲")).isEqualTo(4);
        assertThat(Cells.xmlLength("a&b")).isEqualTo(8);
    }

    private static ExportRepository.DiaryRow row(Long foodId, String foodSource, Long recipeId, String source,
                                                 String offCode, BigDecimal grams) {
        return new ExportRepository.DiaryRow(1, TODAY, Instant.EPOCH, "lunch", "x", grams, null, null, null, null,
                null, source, foodId, foodSource, null, recipeId, recipeId == null ? null : 1, offCode);
    }
}
