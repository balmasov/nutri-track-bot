package com.nutritrack.bot.diary;

import com.nutritrack.bot.diary.model.DiaryEntry;
import com.nutritrack.bot.diary.model.Meal;
import com.nutritrack.bot.diary.model.NewEntry;
import com.nutritrack.bot.diary.model.RepeatCandidate;
import com.nutritrack.bot.diary.model.SavedMeal;
import com.nutritrack.bot.food.FoodRepository;
import com.nutritrack.bot.lite.LiteProperties;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

import java.sql.Date;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

/** SQL of the diary tables: {@code diary_entry}, {@code saved_meal(_item)}, {@code food_choice}, {@code diary_pending}. */
@Repository
public class DiaryRepository {

    private static final String ENTRY_COLUMNS = """
            id, user_id, local_date, meal, food_id, recipe_version_id, saved_meal_id, description, grams, kcal,
            protein, fat, carbs, source, batch_id, created_at, off_code, servings""";

    private static final RowMapper<DiaryEntry> ENTRY_MAPPER = DiaryRepository::mapEntry;

    /** A dialog in progress: the last typed food query and amount, the meal being saved under a name. */
    public record Pending(String logQuery, Double logAmount, String logUnit, LocalDate saveDate, Meal saveMeal) {
    }

    /** A saved-meal item: a food, an Open Food Facts product or a recipe; servings when logged as label servings. */
    public record SavedMealItem(Long foodId, Long recipeVersionId, double grams, String offCode, Double servings) {

        public SavedMealItem(Long foodId, Long recipeVersionId, double grams) {
            this(foodId, recipeVersionId, grams, null, null);
        }
    }

    private final JdbcTemplate jdbc;
    private final double energyDenseKcal;

    public DiaryRepository(JdbcTemplate jdbc, LiteProperties lite) {
        this.jdbc = jdbc;
        this.energyDenseKcal = lite.energyDenseKcal();
    }

    // --- entries -------------------------------------------------------------------------------------

    public long nextBatchId() {
        Long id = jdbc.queryForObject("SELECT nextval('nutri_bot.diary_batch_seq')", Long.class);
        return id == null ? 0 : id;
    }

    public long insert(long userId, LocalDate date, long batchId, NewEntry entry) {
        Long id = jdbc.queryForObject("""
                        INSERT INTO nutri_bot.diary_entry (user_id, local_date, meal, food_id, recipe_version_id,
                            saved_meal_id, description, grams, kcal, protein, fat, carbs, source, batch_id, off_code,
                            servings)
                        VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?) RETURNING id""", Long.class,
                userId, Date.valueOf(date), entry.meal().dbValue(), entry.foodId(), entry.recipeVersionId(),
                entry.savedMealId(), entry.description(), entry.grams(), entry.nutrients().kcal(),
                entry.nutrients().protein(), entry.nutrients().fat(), entry.nutrients().carbs(), entry.source(), batchId,
                entry.offCode(), entry.servings());
        return id == null ? 0 : id;
    }

    public Optional<DiaryEntry> find(long userId, long entryId) {
        return jdbc.query("SELECT " + ENTRY_COLUMNS + " FROM nutri_bot.diary_entry WHERE id = ? AND user_id = ?"
                + " AND deleted_at IS NULL", ENTRY_MAPPER, entryId, userId).stream().findFirst();
    }

    public List<DiaryEntry> batch(long userId, long batchId) {
        return jdbc.query("SELECT " + ENTRY_COLUMNS + " FROM nutri_bot.diary_entry WHERE batch_id = ? AND user_id = ?"
                + " AND deleted_at IS NULL ORDER BY id", ENTRY_MAPPER, batchId, userId);
    }

    /** Entries of one day in meal order, then logging order. */
    public List<DiaryEntry> day(long userId, LocalDate date) {
        return jdbc.query("SELECT " + ENTRY_COLUMNS + """
                         FROM nutri_bot.diary_entry WHERE user_id = ? AND local_date = ? AND deleted_at IS NULL
                        ORDER BY CASE meal WHEN 'breakfast' THEN 0 WHEN 'lunch' THEN 1 WHEN 'dinner' THEN 2 ELSE 3 END, id""",
                ENTRY_MAPPER, userId, Date.valueOf(date));
    }

    /**
     * Daily sums of the entry snapshots of {@code from}..{@code to} (days without entries are absent). A sum is
     * null when no entry of the day has the value; {@code incomplete} when some entry lacks one of them.
     */
    public List<DayTotal> dayTotals(long userId, LocalDate from, LocalDate to) {
        return jdbc.query("""
                        SELECT local_date, count(*) AS entries, sum(kcal) AS kcal, sum(protein) AS protein, sum(fat) AS fat,
                               sum(carbs) AS carbs,
                               bool_or(kcal IS NULL OR protein IS NULL OR fat IS NULL OR carbs IS NULL) AS incomplete
                        FROM nutri_bot.diary_entry
                        WHERE user_id = ? AND local_date BETWEEN ? AND ? AND deleted_at IS NULL
                        GROUP BY local_date ORDER BY local_date""",
                (rs, i) -> new DayTotal(rs.getDate("local_date").toLocalDate(), rs.getInt("entries"),
                        FoodRepository.doubleOrNull(rs, "kcal"), FoodRepository.doubleOrNull(rs, "protein"),
                        FoodRepository.doubleOrNull(rs, "fat"), FoodRepository.doubleOrNull(rs, "carbs"),
                        rs.getBoolean("incomplete")),
                userId, Date.valueOf(from), Date.valueOf(to));
    }

    /** Totals of one diary day ({@link #dayTotals}). */
    public record DayTotal(LocalDate date, int entries, Double kcal, Double protein, Double fat, Double carbs,
                           boolean incomplete) {
    }

    /** Soft-deletes a batch if it was logged less than {@code minutes} ago; returns the number of entries undone. */
    public int undoBatch(long userId, long batchId, int minutes) {
        return jdbc.update("""
                UPDATE nutri_bot.diary_entry SET deleted_at = now()
                WHERE user_id = ? AND batch_id = ? AND deleted_at IS NULL
                  AND created_at > now() - make_interval(mins => ?)""", userId, batchId, minutes);
    }

    public boolean softDelete(long userId, long entryId) {
        return jdbc.update("UPDATE nutri_bot.diary_entry SET deleted_at = now() WHERE id = ? AND user_id = ?"
                + " AND deleted_at IS NULL", entryId, userId) > 0;
    }

    public void updateMeal(long userId, long entryId, Meal meal) {
        jdbc.update("UPDATE nutri_bot.diary_entry SET meal = ? WHERE id = ? AND user_id = ? AND deleted_at IS NULL",
                meal.dbValue(), entryId, userId);
    }

    public void updateAmount(long userId, long entryId, double grams, Double kcal, Double protein, Double fat,
                             Double carbs) {
        jdbc.update("""
                        UPDATE nutri_bot.diary_entry SET servings = servings * ? / grams, grams = ?, kcal = ?,
                            protein = ?, fat = ?, carbs = ?
                        WHERE id = ? AND user_id = ? AND deleted_at IS NULL""",
                grams, grams, kcal, protein, fat, carbs, entryId, userId);
    }

    /** Copies entries (snapshots as they are) to another day/meal under a new batch; returns the new ids. */
    public List<Long> copy(long userId, List<Long> entryIds, LocalDate toDate, Meal toMeal, long batchId) {
        if (entryIds.isEmpty()) {
            return List.of();
        }
        String ids = String.join(",", entryIds.stream().map(String::valueOf).toList());
        return jdbc.queryForList("""
                        INSERT INTO nutri_bot.diary_entry (user_id, local_date, meal, food_id, recipe_version_id,
                            saved_meal_id, description, grams, kcal, protein, fat, carbs, source, batch_id, off_code,
                            servings)
                        SELECT user_id, CAST(? AS date), COALESCE(CAST(? AS varchar), meal), food_id, recipe_version_id, saved_meal_id, description,
                               grams, kcal, protein, fat, carbs, source, ?, off_code, servings
                        FROM nutri_bot.diary_entry
                        WHERE user_id = ? AND deleted_at IS NULL AND id IN (%s)
                        ORDER BY id
                        RETURNING id""".formatted(ids), Long.class,
                Date.valueOf(toDate), toMeal == null ? null : toMeal.dbValue(), batchId, userId);
    }

    /**
     * Repeatable items (a food, an Open Food Facts product, or a recipe whatever its version) of a user's
     * entries with an amount; recipes that are archived are left out.
     */
    private static final String REPEAT_ITEMS = """
            WITH items AS (
                SELECT e.id, e.food_id, e.off_code, v.recipe_id, e.description, e.grams, e.local_date,
                       CASE WHEN e.food_id IS NOT NULL THEN 'f' || e.food_id
                            WHEN e.off_code IS NOT NULL THEN 'o' || e.off_code
                            ELSE 'r' || v.recipe_id END AS item,
                       CASE WHEN e.food_id IS NOT NULL THEN coalesce(f.energy_dense, false)
                            ELSE coalesce(coalesce(o.kcal_100g, latest.kcal_100g_cooked) >= ?, false) END AS energy_dense
                FROM nutri_bot.diary_entry e
                LEFT JOIN nutri_bot.food f ON f.id = e.food_id
                LEFT JOIN nutri_bot.off_product o ON o.code = e.off_code AND e.food_id IS NULL
                LEFT JOIN nutri_bot.recipe_version v ON v.id = e.recipe_version_id
                LEFT JOIN nutri_bot.recipe r ON r.id = v.recipe_id
                LEFT JOIN LATERAL (
                    SELECT lv.kcal_100g_cooked FROM nutri_bot.recipe_version lv
                    WHERE lv.recipe_id = v.recipe_id AND lv.status = 'ready'
                    ORDER BY lv.version_no DESC LIMIT 1) latest ON v.id IS NOT NULL
                WHERE e.user_id = ? AND e.deleted_at IS NULL AND e.grams IS NOT NULL
                  AND (e.food_id IS NOT NULL OR e.off_code IS NOT NULL OR (v.id IS NOT NULL AND r.archived_at IS NULL))
            ), last AS (
                SELECT DISTINCT ON (item) id, food_id, off_code, recipe_id, description, grams, item, energy_dense
                FROM items ORDER BY item, id DESC
            )
            """;

    /** Last {@code limit} distinct foods and recipes, most recent first, with the last-used amount. */
    public List<RepeatCandidate> recentFoods(long userId, int limit) {
        return jdbc.query(REPEAT_ITEMS + "SELECT id, food_id, off_code, recipe_id, description, grams, energy_dense, 1 AS n"
                        + " FROM last ORDER BY id DESC LIMIT ?",
                (rs, i) -> candidate(rs), energyDenseKcal, userId, limit);
    }

    /** Foods and recipes logged most often since {@code since}, with the latest entry and amount of each. */
    public List<RepeatCandidate> frequentFoods(long userId, LocalDate since, int limit) {
        return jdbc.query(REPEAT_ITEMS + """
                        SELECT last.id, last.food_id, last.off_code, last.recipe_id, last.description, last.grams,
                               last.energy_dense, counts.n
                        FROM (SELECT item, count(*) AS n FROM items WHERE local_date >= ? GROUP BY item) counts
                        JOIN last ON last.item = counts.item
                        ORDER BY counts.n DESC, last.id DESC LIMIT ?""",
                (rs, i) -> candidate(rs), energyDenseKcal, userId, Date.valueOf(since), limit);
    }

    // --- saved meals ---------------------------------------------------------------------------------

    public long createSavedMeal(long userId, String name, List<SavedMealItem> items) {
        Long id = jdbc.queryForObject("INSERT INTO nutri_bot.saved_meal (user_id, name) VALUES (?, ?) RETURNING id",
                Long.class, userId, name);
        long mealId = id == null ? 0 : id;
        for (SavedMealItem item : items) {
            jdbc.update("""
                            INSERT INTO nutri_bot.saved_meal_item (saved_meal_id, food_id, recipe_version_id, grams,
                                off_code, servings)
                            VALUES (?, ?, ?, ?, ?, ?)""",
                    mealId, item.foodId(), item.recipeVersionId(), item.grams(), item.offCode(), item.servings());
        }
        return mealId;
    }

    public List<SavedMeal> savedMeals(long userId) {
        return jdbc.query("""
                        SELECT m.id, m.name, count(i.id) AS items FROM nutri_bot.saved_meal m
                        LEFT JOIN nutri_bot.saved_meal_item i ON i.saved_meal_id = m.id
                        WHERE m.user_id = ? GROUP BY m.id, m.name ORDER BY m.id DESC""",
                (rs, i) -> new SavedMeal(rs.getLong("id"), rs.getString("name"), rs.getInt("items")), userId);
    }

    public List<SavedMealItem> savedMealItems(long userId, long savedMealId) {
        return jdbc.query("""
                        SELECT i.food_id, i.recipe_version_id, i.grams, i.off_code, i.servings
                        FROM nutri_bot.saved_meal_item i
                        JOIN nutri_bot.saved_meal m ON m.id = i.saved_meal_id
                        WHERE m.user_id = ? AND m.id = ? ORDER BY i.id""",
                (rs, i) -> new SavedMealItem(rs.getObject("food_id", Long.class),
                        rs.getObject("recipe_version_id", Long.class), rs.getDouble("grams"), rs.getString("off_code"),
                        FoodRepository.doubleOrNull(rs, "servings")),
                userId, savedMealId);
    }

    // --- learned choices -----------------------------------------------------------------------------

    public Optional<Long> choice(long userId, String query) {
        return jdbc.queryForList("""
                        SELECT c.food_id FROM nutri_bot.food_choice c JOIN nutri_bot.food f ON f.id = c.food_id
                        WHERE c.user_id = ? AND c.query = ? AND f.active""", Long.class, userId, query)
                .stream().findFirst();
    }

    public void saveChoice(long userId, String query, long foodId) {
        jdbc.update("""
                INSERT INTO nutri_bot.food_choice (user_id, query, food_id) VALUES (?, ?, ?)
                ON CONFLICT (user_id, query) DO UPDATE SET food_id = EXCLUDED.food_id, used_at = now()""",
                userId, query, foodId);
    }

    // --- pending dialog context ----------------------------------------------------------------------

    public Optional<Pending> pending(long userId) {
        return jdbc.query("""
                        SELECT log_query, log_amount, log_unit, save_date, save_meal
                        FROM nutri_bot.diary_pending WHERE user_id = ?""",
                (rs, i) -> new Pending(rs.getString("log_query"), FoodRepository.doubleOrNull(rs, "log_amount"),
                        rs.getString("log_unit"),
                        rs.getDate("save_date") == null ? null : rs.getDate("save_date").toLocalDate(),
                        rs.getString("save_meal") == null ? null : Meal.fromDb(rs.getString("save_meal"))),
                userId).stream().findFirst();
    }

    public void setPendingLog(long userId, String query, Double amount, String unit) {
        jdbc.update("""
                INSERT INTO nutri_bot.diary_pending (user_id, log_query, log_amount, log_unit) VALUES (?, ?, ?, ?)
                ON CONFLICT (user_id) DO UPDATE SET log_query = EXCLUDED.log_query, log_amount = EXCLUDED.log_amount,
                    log_unit = EXCLUDED.log_unit, updated_at = now()""", userId, query, amount, unit);
    }

    public void setPendingSave(long userId, LocalDate date, Meal meal) {
        jdbc.update("""
                INSERT INTO nutri_bot.diary_pending (user_id, save_date, save_meal) VALUES (?, ?, ?)
                ON CONFLICT (user_id) DO UPDATE SET save_date = EXCLUDED.save_date, save_meal = EXCLUDED.save_meal,
                    updated_at = now()""",
                userId, date == null ? null : Date.valueOf(date), meal == null ? null : meal.dbValue());
    }

    // --- mapping -------------------------------------------------------------------------------------

    private static RepeatCandidate candidate(ResultSet rs) throws SQLException {
        return new RepeatCandidate(rs.getLong("id"), rs.getObject("food_id", Long.class),
                rs.getObject("recipe_id", Long.class), rs.getString("description"), rs.getDouble("grams"), rs.getInt("n"),
                rs.getString("off_code"), rs.getBoolean("energy_dense"));
    }

    private static DiaryEntry mapEntry(ResultSet rs, int row) throws SQLException {
        Timestamp created = rs.getTimestamp("created_at");
        return new DiaryEntry(
                rs.getLong("id"),
                rs.getLong("user_id"),
                rs.getDate("local_date").toLocalDate(),
                Meal.fromDb(rs.getString("meal")),
                rs.getObject("food_id", Long.class),
                rs.getObject("recipe_version_id", Long.class),
                rs.getObject("saved_meal_id", Long.class),
                rs.getString("description"),
                FoodRepository.doubleOrNull(rs, "grams"),
                FoodRepository.doubleOrNull(rs, "kcal"),
                FoodRepository.doubleOrNull(rs, "protein"),
                FoodRepository.doubleOrNull(rs, "fat"),
                FoodRepository.doubleOrNull(rs, "carbs"),
                rs.getString("source"),
                rs.getLong("batch_id"),
                created == null ? Instant.EPOCH : created.toInstant(),
                rs.getString("off_code"),
                FoodRepository.doubleOrNull(rs, "servings"));
    }
}
