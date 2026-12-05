package com.nutritrack.bot.diary.model;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.Locale;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class MealAndProfileTest {

    @ParameterizedTest
    @CsvSource({
            "00:00, BREAKFAST", "10:29, BREAKFAST", "10:30, LUNCH", "14:59, LUNCH", "15:00, DINNER",
            "20:59, DINNER", "21:00, SNACK", "23:59, SNACK"})
    void defaultMealByLocalTime(String time, Meal meal) {
        assertThat(Meal.forLocalTime(LocalTime.parse(time))).isEqualTo(meal);
    }

    @Test
    void dayBoundaryFollowsTheUsersTimeZone() {
        // 23:30 in Los Angeles on Dec 2 is already Dec 3 in New York and UTC.
        Clock clock = Clock.fixed(Instant.parse("2026-12-03T07:30:00Z"), ZoneOffset.UTC);
        UserProfile pacific = new UserProfile(1, null, ZoneId.of("America/Los_Angeles"), DisplayUnit.G, "full");
        UserProfile eastern = UserProfile.defaults(1);

        assertThat(pacific.today(clock)).isEqualTo(LocalDate.of(2026, 12, 2));
        assertThat(pacific.defaultMeal(clock)).isEqualTo(Meal.SNACK);
        assertThat(eastern.zone()).isEqualTo(ZoneId.of("America/New_York"));
        assertThat(eastern.today(clock)).isEqualTo(LocalDate.of(2026, 12, 3));
        assertThat(eastern.defaultMeal(clock)).isEqualTo(Meal.BREAKFAST);
    }

    @Test
    void languageOverrideWinsOverTelegram() {
        UserProfile auto = UserProfile.defaults(1);
        assertThat(auto.locale(new Locale("ru")).getLanguage()).isEqualTo("ru");
        assertThat(auto.locale(Locale.GERMAN).getLanguage()).isEqualTo("en");
        UserProfile russian = new UserProfile(1, "ru", UserProfile.DEFAULT_ZONE, DisplayUnit.G, "full");
        assertThat(russian.locale(Locale.ENGLISH).getLanguage()).isEqualTo("ru");
    }

    @Test
    void unitConversion() {
        assertThat(Units.ouncesToGrams(5)).isCloseTo(141.7475, within(1e-9));
        assertThat(Units.gramsToOunces(28.3495)).isCloseTo(1, within(1e-12));
        assertThat(Units.fluidOuncesToMl(8)).isCloseTo(236.588, within(1e-9));
        assertThat(Units.fromGrams(Units.toGrams(2.5, DisplayUnit.OZ), DisplayUnit.OZ)).isCloseTo(2.5, within(1e-12));
        assertThat(Units.toGrams(60, DisplayUnit.G)).isEqualTo(60);
    }

    @Test
    void totalsSumSnapshotsAndFlagUnknownValues() {
        DiaryEntry oatmeal = entry(228.0, 8.0, 4.0, 40.0);
        DiaryEntry quickAdd = entry(350.0, null, null, null);
        Totals totals = Totals.of(java.util.List.of(oatmeal, quickAdd));
        assertThat(totals.kcal()).isEqualTo(578.0);
        assertThat(totals.protein()).isEqualTo(8.0);
        assertThat(totals.incomplete()).isTrue();
        assertThat(Totals.of(java.util.List.of(oatmeal)).incomplete()).isFalse();
        assertThat(Totals.of(java.util.List.of()).kcal()).isNull();
    }

    private static DiaryEntry entry(Double kcal, Double protein, Double fat, Double carbs) {
        return new DiaryEntry(1, 1, LocalDate.of(2026, 12, 2), Meal.LUNCH, null, null, null, "x", null, kcal, protein,
                fat, carbs, "user", 1, Instant.EPOCH);
    }
}
