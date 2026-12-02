package com.nutritrack.bot.report;

import com.nutritrack.bot.diary.model.Meal;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Aggregates diary entry snapshots of a 7-day range into a {@link WeeklyReport} (pure). */
public final class WeeklyAggregator {

    public static final int TOP = 5;
    public static final int DAYS = 7;

    private WeeklyAggregator() {
    }

    /**
     * An entry of the range: {@code itemKey} identifies the food/product/recipe ({@code f<id>}, {@code o<code>},
     * {@code r<recipeId>}, else the description), {@code name} is shown.
     */
    public record EntryRow(LocalDate date, Meal meal, String itemKey, String name, Double kcal, Double protein,
                           Double fat, Double carbs) {
    }

    /**
     * @param to       last day (inclusive); the range is {@code to − 6 … to}
     * @param mealsPerDay distinct meals per day from {@code user_day_stats} (days without entries absent);
     *                 null = derive from the entries
     */
    public static WeeklyReport aggregate(LocalDate to, List<EntryRow> entries, Map<LocalDate, Integer> mealsPerDay,
                                         List<WeeklyReport.CookedRecipe> recipesCooked) {
        LocalDate from = to.minusDays(DAYS - 1);
        Map<LocalDate, double[]> sums = new LinkedHashMap<>();
        Map<LocalDate, Set<Meal>> meals = new HashMap<>();
        for (LocalDate d = from; !d.isAfter(to); d = d.plusDays(1)) {
            sums.put(d, new double[4]);
            meals.put(d, new HashSet<>());
        }
        double[] total = new double[4];
        boolean[] any = new boolean[4];
        boolean incomplete = false;
        Map<String, Acc> items = new LinkedHashMap<>();
        for (EntryRow e : entries) {
            double[] day = sums.get(e.date());
            if (day == null) {
                continue;
            }
            meals.get(e.date()).add(e.meal());
            Double[] values = {e.kcal(), e.protein(), e.fat(), e.carbs()};
            for (int i = 0; i < 4; i++) {
                if (values[i] == null) {
                    incomplete = true;
                } else {
                    day[i] += values[i];
                    total[i] += values[i];
                    any[i] = true;
                }
            }
            Acc acc = items.computeIfAbsent(e.itemKey(), k -> new Acc(e.name()));
            acc.name = e.name(); // the latest entry's name
            acc.count++;
            acc.kcal += e.kcal() == null ? 0 : e.kcal();
        }

        List<WeeklyReport.Day> days = new ArrayList<>();
        int daysLogged = 0;
        int twoMeals = 0;
        for (Map.Entry<LocalDate, double[]> d : sums.entrySet()) {
            int mealCount = mealsPerDay != null ? mealsPerDay.getOrDefault(d.getKey(), 0) : meals.get(d.getKey()).size();
            double[] v = d.getValue();
            days.add(new WeeklyReport.Day(d.getKey(), v[0], v[1], v[2], v[3], mealCount));
            if (mealCount > 0) {
                daysLogged++;
            }
            if (mealCount >= 2) {
                twoMeals++;
            }
        }
        WeeklyReport.Average average = daysLogged == 0
                ? new WeeklyReport.Average(null, null, null, null)
                : new WeeklyReport.Average(avg(total[0], any[0], daysLogged), avg(total[1], any[1], daysLogged),
                avg(total[2], any[2], daysLogged), avg(total[3], any[3], daysLogged));

        List<WeeklyReport.Item> all = items.entrySet().stream()
                .map(i -> new WeeklyReport.Item(i.getKey(), i.getValue().name, i.getValue().count, i.getValue().kcal))
                .toList();
        List<WeeklyReport.Item> mostLogged = all.stream()
                .sorted(Comparator.comparingInt(WeeklyReport.Item::count).reversed()
                        .thenComparing(Comparator.comparingDouble(WeeklyReport.Item::kcal).reversed())
                        .thenComparing(WeeklyReport.Item::name))
                .limit(TOP).toList();
        List<WeeklyReport.Item> topCalories = all.stream()
                .filter(i -> i.kcal() > 0)
                .sorted(Comparator.comparingDouble(WeeklyReport.Item::kcal).reversed()
                        .thenComparing(WeeklyReport.Item::name))
                .limit(TOP).toList();
        return new WeeklyReport(from, to, days, daysLogged, twoMeals, average, incomplete && !entries.isEmpty(),
                mostLogged, topCalories, total[0], recipesCooked == null ? List.of() : recipesCooked);
    }

    private static Double avg(double total, boolean any, int days) {
        return any ? total / days : null;
    }

    private static final class Acc {
        String name;
        int count;
        double kcal;

        Acc(String name) {
            this.name = name;
        }
    }
}
