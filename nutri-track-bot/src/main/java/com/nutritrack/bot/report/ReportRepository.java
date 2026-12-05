package com.nutritrack.bot.report;

import com.nutritrack.bot.diary.model.Meal;
import com.nutritrack.bot.food.FoodRepository;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.Date;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Reads for the weekly report: entry snapshots, {@code user_day_stats}, recipes cooked. */
@Repository
public class ReportRepository {

    private final JdbcTemplate jdbc;

    public ReportRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * Live entries of [from, to] in logging order. Foods, Open Food Facts products and recipes (all versions of
     * a recipe together) are grouped by their id; quick adds by their description. Values are the entries' own
     * snapshots (servings entries included: their snapshot is already per logged servings).
     */
    public List<WeeklyAggregator.EntryRow> entries(long userId, LocalDate from, LocalDate to) {
        return jdbc.query("""
                        SELECT e.local_date, e.meal, e.description, e.kcal, e.protein, e.fat, e.carbs,
                               CASE WHEN e.food_id IS NOT NULL THEN 'f' || e.food_id
                                    WHEN e.off_code IS NOT NULL THEN 'o' || e.off_code
                                    WHEN v.recipe_id IS NOT NULL THEN 'r' || v.recipe_id
                                    ELSE 'd' || e.description END AS item,
                               COALESCE(r.name, e.description) AS name
                        FROM nutri_bot.diary_entry e
                        LEFT JOIN nutri_bot.recipe_version v ON v.id = e.recipe_version_id
                        LEFT JOIN nutri_bot.recipe r ON r.id = v.recipe_id
                        WHERE e.user_id = ? AND e.local_date BETWEEN ? AND ? AND e.deleted_at IS NULL
                        ORDER BY e.id""",
                (rs, i) -> new WeeklyAggregator.EntryRow(rs.getDate("local_date").toLocalDate(),
                        Meal.fromDb(rs.getString("meal")), rs.getString("item"), rs.getString("name"),
                        FoodRepository.doubleOrNull(rs, "kcal"), FoodRepository.doubleOrNull(rs, "protein"),
                        FoodRepository.doubleOrNull(rs, "fat"), FoodRepository.doubleOrNull(rs, "carbs")),
                userId, Date.valueOf(from), Date.valueOf(to));
    }

    /** Distinct meals per day from {@code user_day_stats}. */
    public Map<LocalDate, Integer> mealsPerDay(long userId, LocalDate from, LocalDate to) {
        Map<LocalDate, Integer> result = new HashMap<>();
        jdbc.query("""
                        SELECT local_date, meals_logged FROM nutri_bot.user_day_stats
                        WHERE user_id = ? AND local_date BETWEEN ? AND ?""",
                rs -> {
                    result.put(rs.getDate("local_date").toLocalDate(), rs.getInt("meals_logged"));
                }, userId, Date.valueOf(from), Date.valueOf(to));
        return result;
    }

    /** Recipes with a version finished (weighed) in [start, end), with how often. */
    public List<WeeklyReport.CookedRecipe> recipesCooked(long userId, Instant start, Instant end) {
        return jdbc.query("""
                        SELECT r.name, count(*) AS n, max(v.ready_at) AS last
                        FROM nutri_bot.recipe_version v JOIN nutri_bot.recipe r ON r.id = v.recipe_id
                        WHERE r.user_id = ? AND v.status = 'ready' AND v.ready_at >= ? AND v.ready_at < ?
                        GROUP BY r.id, r.name ORDER BY last""",
                (rs, i) -> new WeeklyReport.CookedRecipe(rs.getString("name"), rs.getInt("n")),
                userId, Timestamp.from(start), Timestamp.from(end));
    }
}
