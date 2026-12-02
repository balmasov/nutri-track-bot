package com.nutritrack.bot.report;

import com.nutritrack.bot.diary.model.Meal;
import com.nutritrack.bot.report.WeeklyAggregator.EntryRow;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class WeeklyAggregatorTest {

    static final LocalDate TO = LocalDate.of(2026, 12, 2);

    static EntryRow row(int daysAgo, Meal meal, String key, String name, Double kcal, Double p, Double f, Double c) {
        return new EntryRow(TO.minusDays(daysAgo), meal, key, name, kcal, p, f, c);
    }

    @Test
    void averagesOverLoggedDaysAndConsistency() {
        List<EntryRow> rows = List.of(
                row(0, Meal.BREAKFAST, "f1", "Oatmeal", 228.0, 8.0, 4.0, 40.0),
                row(0, Meal.LUNCH, "r9", "Buckwheat with chicken", 600.0, 40.0, 15.0, 70.0),
                row(1, Meal.BREAKFAST, "f1", "Oatmeal", 228.0, 8.0, 4.0, 40.0),
                row(3, Meal.DINNER, "o0123", "Protein bar", 200.0, 20.0, 7.0, null),
                row(3, Meal.DINNER, "dQuick add", "Quick add", 350.0, null, null, null),
                // outside the range (8 days ago) is ignored
                row(7, Meal.LUNCH, "f1", "Oatmeal", 1000.0, 1.0, 1.0, 1.0));
        WeeklyReport r = WeeklyAggregator.aggregate(TO, rows, null, List.of());

        assertThat(r.from()).isEqualTo(LocalDate.of(2026, 11, 26));
        assertThat(r.days()).hasSize(7);
        assertThat(r.days().get(0).date()).isEqualTo(r.from());
        assertThat(r.days().get(6).kcal()).isEqualTo(828.0);
        assertThat(r.daysLogged()).isEqualTo(3);
        assertThat(r.daysWithTwoMeals()).isEqualTo(1); // today; day −3 has two entries but one meal
        assertThat(r.average().kcal()).isCloseTo((828 + 228 + 550) / 3.0, within(1e-9));
        assertThat(r.average().protein()).isCloseTo((48 + 8 + 20) / 3.0, within(1e-9));
        assertThat(r.average().carbs()).isCloseTo((110 + 40) / 3.0, within(1e-9));
        assertThat(r.incomplete()).isTrue();
        assertThat(r.totalKcal()).isEqualTo(1606.0);

        assertThat(r.mostLogged()).extracting(WeeklyReport.Item::name).first().isEqualTo("Oatmeal");
        assertThat(r.mostLogged().get(0).count()).isEqualTo(2);
        assertThat(r.topCalories()).extracting(WeeklyReport.Item::name)
                .containsExactly("Buckwheat with chicken", "Oatmeal", "Quick add", "Protein bar");
        assertThat(r.topCalories().get(1).kcal()).isEqualTo(456.0);
    }

    @Test
    void dayStatsDecideDaysLoggedAndTwoMealDays() {
        List<EntryRow> rows = List.of(row(0, Meal.LUNCH, "f1", "Oatmeal", 100.0, 1.0, 1.0, 1.0));
        WeeklyReport r = WeeklyAggregator.aggregate(TO, rows, Map.of(TO, 2, TO.minusDays(2), 1), List.of());
        assertThat(r.daysLogged()).isEqualTo(2);
        assertThat(r.daysWithTwoMeals()).isEqualTo(1);
    }

    @Test
    void topListsAreLimitedToFive() {
        List<EntryRow> rows = new java.util.ArrayList<>();
        for (int i = 0; i < 8; i++) {
            for (int n = 0; n <= i; n++) {
                rows.add(row(n % 7, Meal.SNACK, "f" + i, "Food " + i, 10.0 * (8 - i), 1.0, 1.0, 1.0));
            }
        }
        WeeklyReport r = WeeklyAggregator.aggregate(TO, rows, null, List.of());
        assertThat(r.mostLogged()).extracting(WeeklyReport.Item::name)
                .containsExactly("Food 7", "Food 6", "Food 5", "Food 4", "Food 3");
        assertThat(r.topCalories()).hasSize(5);
        assertThat(r.incomplete()).isFalse();
    }

    @Test
    void emptyWeek() {
        WeeklyReport r = WeeklyAggregator.aggregate(TO, List.of(), Map.of(), List.of());
        assertThat(r.empty()).isTrue();
        assertThat(r.average().kcal()).isNull();
        assertThat(r.mostLogged()).isEmpty();
        assertThat(r.days()).allMatch(d -> d.kcal() == 0);
    }
}
