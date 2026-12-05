package com.nutritrack.bot.report;

import java.time.LocalDate;
import java.util.List;

/**
 * What a user ate in 7 local days (sums of diary snapshots; no targets, no weight).
 *
 * @param days             one row per day of the range, also for days without entries
 * @param daysLogged       days with at least one entry
 * @param daysWithTwoMeals days with entries in at least two different meals (the consistency metric)
 * @param average          kcal and macros per logged day (a value is null when no entry has it)
 * @param incomplete       some entries lack a value, averages count the known values
 * @param mostLogged       top foods/recipes by number of entries
 * @param topCalories      top foods/recipes by kcal
 * @param totalKcal        kcal of the whole range
 * @param recipesCooked    recipes cooked (versions finished) in the range
 */
public record WeeklyReport(LocalDate from, LocalDate to, List<Day> days, int daysLogged, int daysWithTwoMeals,
                           Average average, boolean incomplete, List<Item> mostLogged, List<Item> topCalories,
                           double totalKcal, List<CookedRecipe> recipesCooked) {

    /** Sums of one day; zero for a day without entries. */
    public record Day(LocalDate date, double kcal, double protein, double fat, double carbs, int meals) {
    }

    public record Average(Double kcal, Double protein, Double fat, Double carbs) {
    }

    /** A food, product or recipe (all versions of a recipe together) of the range. */
    public record Item(String key, String name, int count, double kcal) {
    }

    public record CookedRecipe(String name, int times) {
    }

    public boolean empty() {
        return daysLogged == 0;
    }
}
