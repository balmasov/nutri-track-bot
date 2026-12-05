package com.nutritrack.bot.recipe;

import com.nutritrack.bot.food.model.Nutrients;
import com.nutritrack.bot.food.model.PrepState;
import com.nutritrack.bot.recipe.model.Cookware;
import com.nutritrack.bot.recipe.model.PortionMode;
import com.nutritrack.bot.recipe.model.Recipe;
import com.nutritrack.bot.recipe.model.RecipeIngredient;
import com.nutritrack.bot.recipe.model.RecipeVersion;
import com.nutritrack.bot.recipe.model.VersionStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Clock;
import java.util.List;
import java.util.Optional;

import static com.nutritrack.bot.food.FoodRepository.doubleOrNull;

/** SQL of {@code recipe}, {@code recipe_version}, {@code recipe_ingredient}, {@code cookware}, {@code user_yield}, {@code recipe_pending}. */
@Repository
public class RecipeRepository {

    private static final String VERSION_COLUMNS = """
            v.id, v.recipe_id, r.name, r.user_id, v.version_no, v.raw_total_g, v.cooked_weight_g, v.cookware_id,
            v.gross_weight_g, v.tare_g, v.kcal_total, v.protein_total, v.fat_total, v.carbs_total, v.kcal_100g_cooked,
            v.protein_100g_cooked, v.fat_100g_cooked, v.carbs_100g_cooked, v.weight_only, v.status""";
    private static final String VERSION_FROM = " FROM nutri_bot.recipe_version v JOIN nutri_bot.recipe r ON r.id = v.recipe_id";

    private static final RowMapper<RecipeVersion> VERSION_MAPPER = RecipeRepository::mapVersion;
    private static final RowMapper<Recipe> RECIPE_MAPPER = (rs, i) -> new Recipe(rs.getLong("id"), rs.getLong("user_id"),
            rs.getString("name"), rs.getTimestamp("archived_at") != null);
    private static final RowMapper<Cookware> COOKWARE_MAPPER = (rs, i) -> new Cookware(rs.getLong("id"),
            rs.getLong("user_id"), rs.getString("name"), rs.getDouble("tare_g"));

    /** The recipe dialog in progress. */
    public record Pending(Long versionId, Long cookwareId, Long portionRecipeId, PortionMode portionMode) {
    }

    /** A recipe with its latest ready version (null if it was never finished). */
    public record Listed(Recipe recipe, RecipeVersion latest) {
    }

    private final JdbcTemplate jdbc;
    /** "Now" for {@code ready_at}, so it is the same day as the diary (tests use a fixed clock). */
    private final Clock clock;

    public RecipeRepository(JdbcTemplate jdbc, Clock clock) {
        this.jdbc = jdbc;
        this.clock = clock;
    }

    // --- recipes -------------------------------------------------------------------------------------

    public long createRecipe(long userId, String name) {
        return id(jdbc.queryForObject("INSERT INTO nutri_bot.recipe (user_id, name) VALUES (?, ?) RETURNING id",
                Long.class, userId, name));
    }

    public Optional<Recipe> recipe(long userId, long recipeId) {
        return jdbc.query("SELECT id, user_id, name, archived_at FROM nutri_bot.recipe WHERE id = ? AND user_id = ?",
                RECIPE_MAPPER, recipeId, userId).stream().findFirst();
    }

    public void archive(long userId, long recipeId) {
        jdbc.update("UPDATE nutri_bot.recipe SET archived_at = now() WHERE id = ? AND user_id = ? AND archived_at IS NULL",
                recipeId, userId);
    }

    public void deleteRecipe(long recipeId) {
        jdbc.update("DELETE FROM nutri_bot.recipe WHERE id = ?", recipeId);
    }

    /** Not archived recipes that have a ready version, latest cooked first. */
    public List<Listed> activeRecipes(long userId) {
        return jdbc.query("SELECT DISTINCT ON (v.recipe_id) " + VERSION_COLUMNS + ", r.archived_at" + VERSION_FROM + """
                         WHERE r.user_id = ? AND r.archived_at IS NULL AND v.status = 'ready'
                        ORDER BY v.recipe_id, v.version_no DESC""", (rs, i) -> {
            RecipeVersion v = mapVersion(rs, i);
            return new Listed(new Recipe(v.recipeId(), v.userId(), v.recipeName(), false), v);
        }, userId).stream().sorted((a, b) -> Long.compare(b.latest().id(), a.latest().id())).toList();
    }

    // --- versions ------------------------------------------------------------------------------------

    public long createVersion(long recipeId, VersionStatus status) {
        return id(jdbc.queryForObject("""
                        INSERT INTO nutri_bot.recipe_version (recipe_id, version_no, status)
                        SELECT ?, coalesce(max(version_no), 0) + 1, ? FROM nutri_bot.recipe_version WHERE recipe_id = ?
                        RETURNING id""", Long.class, recipeId, status.dbValue(), recipeId));
    }

    public Optional<RecipeVersion> version(long userId, long versionId) {
        return jdbc.query("SELECT " + VERSION_COLUMNS + VERSION_FROM + " WHERE v.id = ? AND r.user_id = ?",
                VERSION_MAPPER, versionId, userId).stream().findFirst();
    }

    public Optional<RecipeVersion> latestReady(long userId, long recipeId) {
        return jdbc.query("SELECT " + VERSION_COLUMNS + VERSION_FROM + """
                         WHERE v.recipe_id = ? AND r.user_id = ? AND v.status = 'ready'
                        ORDER BY v.version_no DESC LIMIT 1""", VERSION_MAPPER, recipeId, userId).stream().findFirst();
    }

    /** All versions of a recipe, newest first. */
    public List<RecipeVersion> versions(long userId, long recipeId) {
        return jdbc.query("SELECT " + VERSION_COLUMNS + VERSION_FROM
                        + " WHERE v.recipe_id = ? AND r.user_id = ? ORDER BY v.version_no DESC",
                VERSION_MAPPER, recipeId, userId);
    }

    /** Versions of a user that are not ready (abandoned or in progress). */
    public List<RecipeVersion> unfinished(long userId) {
        return jdbc.query("SELECT " + VERSION_COLUMNS + VERSION_FROM + " WHERE r.user_id = ? AND v.status <> 'ready'",
                VERSION_MAPPER, userId);
    }

    public void deleteVersion(long versionId) {
        jdbc.update("DELETE FROM nutri_bot.recipe_version WHERE id = ? AND status <> 'ready'", versionId);
    }

    public boolean hasVersions(long recipeId) {
        Integer n = jdbc.queryForObject("SELECT count(*) FROM nutri_bot.recipe_version WHERE recipe_id = ?",
                Integer.class, recipeId);
        return n != null && n > 0;
    }

    public void setStatus(long versionId, VersionStatus status) {
        jdbc.update("UPDATE nutri_bot.recipe_version SET status = ? WHERE id = ?", status.dbValue(), versionId);
    }

    public void setRawTotal(long versionId, double rawGrams) {
        jdbc.update("UPDATE nutri_bot.recipe_version SET raw_total_g = ? WHERE id = ?", rawGrams, versionId);
    }

    /** Marks a version ready with its weights and computed values (it is immutable afterwards). */
    public void markReady(long versionId, double rawTotal, double cookedWeight, Long cookwareId, Double gross, Double tare,
                          Nutrients totals, Nutrients per100, boolean weightOnly) {
        Nutrients t = totals == null ? Nutrients.EMPTY : totals;
        Nutrients p = per100 == null ? Nutrients.EMPTY : per100;
        jdbc.update("""
                        UPDATE nutri_bot.recipe_version SET raw_total_g = ?, cooked_weight_g = ?, cookware_id = ?,
                            gross_weight_g = ?, tare_g = ?, kcal_total = ?, protein_total = ?, fat_total = ?, carbs_total = ?,
                            kcal_100g_cooked = ?, protein_100g_cooked = ?, fat_100g_cooked = ?, carbs_100g_cooked = ?,
                            weight_only = ?, status = 'ready', ready_at = ?
                        WHERE id = ?""",
                rawTotal, cookedWeight, cookwareId, gross, tare, t.kcal(), t.protein(), t.fat(), t.carbs(),
                p.kcal(), p.protein(), p.fat(), p.carbs(), weightOnly, Timestamp.from(clock.instant()), versionId);
    }

    // --- ingredients ---------------------------------------------------------------------------------

    public long addIngredient(long versionId, long foodId, double grams) {
        return id(jdbc.queryForObject("""
                        INSERT INTO nutri_bot.recipe_ingredient (recipe_version_id, food_id, raw_grams)
                        VALUES (?, ?, ?) RETURNING id""", Long.class, versionId, foodId, grams));
    }

    public void copyIngredients(long fromVersionId, long toVersionId) {
        jdbc.update("""
                INSERT INTO nutri_bot.recipe_ingredient (recipe_version_id, food_id, raw_grams, note)
                SELECT ?, food_id, raw_grams, note FROM nutri_bot.recipe_ingredient WHERE recipe_version_id = ?
                ORDER BY id""", toVersionId, fromVersionId);
    }

    public List<RecipeIngredient> ingredients(long versionId) {
        return jdbc.query("""
                        SELECT i.id, i.recipe_version_id, i.food_id, i.raw_grams, f.name_en, f.state, f.kcal_100g,
                               f.protein_100g, f.fat_100g, f.carbs_100g
                        FROM nutri_bot.recipe_ingredient i JOIN nutri_bot.food f ON f.id = i.food_id
                        WHERE i.recipe_version_id = ? ORDER BY i.id""",
                (rs, i) -> new RecipeIngredient(rs.getLong("id"), rs.getLong("recipe_version_id"), rs.getLong("food_id"),
                        rs.getDouble("raw_grams"), rs.getString("name_en"), PrepState.fromDb(rs.getString("state")),
                        new Nutrients(doubleOrNull(rs, "kcal_100g"), doubleOrNull(rs, "protein_100g"),
                                doubleOrNull(rs, "fat_100g"), doubleOrNull(rs, "carbs_100g"), null, null, null)),
                versionId);
    }

    public Optional<RecipeIngredient> ingredient(long versionId, long ingredientId) {
        return ingredients(versionId).stream().filter(i -> i.id() == ingredientId).findFirst();
    }

    public void updateIngredient(long versionId, long ingredientId, long foodId, double grams) {
        jdbc.update("UPDATE nutri_bot.recipe_ingredient SET food_id = ?, raw_grams = ? WHERE id = ? AND recipe_version_id = ?",
                foodId, grams, ingredientId, versionId);
    }

    public void deleteIngredient(long versionId, long ingredientId) {
        jdbc.update("DELETE FROM nutri_bot.recipe_ingredient WHERE id = ? AND recipe_version_id = ?", ingredientId, versionId);
    }

    // --- cookware ------------------------------------------------------------------------------------

    public long addCookware(long userId, String name, double tare) {
        return id(jdbc.queryForObject("INSERT INTO nutri_bot.cookware (user_id, name, tare_g) VALUES (?, ?, ?) RETURNING id",
                Long.class, userId, name, tare));
    }

    public List<Cookware> cookware(long userId) {
        return jdbc.query("SELECT id, user_id, name, tare_g FROM nutri_bot.cookware WHERE user_id = ? ORDER BY id",
                COOKWARE_MAPPER, userId);
    }

    public Optional<Cookware> cookware(long userId, long cookwareId) {
        return jdbc.query("SELECT id, user_id, name, tare_g FROM nutri_bot.cookware WHERE id = ? AND user_id = ?",
                COOKWARE_MAPPER, cookwareId, userId).stream().findFirst();
    }

    public void deleteCookware(long userId, long cookwareId) {
        jdbc.update("DELETE FROM nutri_bot.cookware WHERE id = ? AND user_id = ?", cookwareId, userId);
    }

    // --- learned yields ------------------------------------------------------------------------------

    public void recordYield(long userId, long foodId, double factor, long versionId, java.time.Instant measuredAt) {
        jdbc.update("""
                        INSERT INTO nutri_bot.user_yield (user_id, food_id, factor, recipe_version_id, source, measured_at)
                        VALUES (?, ?, ?, ?, 'measured', ?)""",
                userId, foodId, factor, versionId, java.sql.Timestamp.from(measuredAt));
    }

    // --- dialog context ------------------------------------------------------------------------------

    public Optional<Pending> pending(long userId) {
        return jdbc.query("""
                        SELECT recipe_version_id, cookware_id, portion_recipe_id, portion_mode
                        FROM nutri_bot.recipe_pending WHERE user_id = ?""",
                (rs, i) -> new Pending(rs.getObject("recipe_version_id", Long.class),
                        rs.getObject("cookware_id", Long.class), rs.getObject("portion_recipe_id", Long.class),
                        rs.getString("portion_mode") == null ? null
                                : PortionMode.fromCode(rs.getString("portion_mode")).orElse(null)),
                userId).stream().findFirst();
    }

    public void setPendingVersion(long userId, Long versionId, Long cookwareId) {
        jdbc.update("""
                INSERT INTO nutri_bot.recipe_pending (user_id, recipe_version_id, cookware_id) VALUES (?, ?, ?)
                ON CONFLICT (user_id) DO UPDATE SET recipe_version_id = EXCLUDED.recipe_version_id,
                    cookware_id = EXCLUDED.cookware_id, updated_at = now()""", userId, versionId, cookwareId);
    }

    public void setPendingPortion(long userId, long recipeId, PortionMode mode) {
        jdbc.update("""
                INSERT INTO nutri_bot.recipe_pending (user_id, portion_recipe_id, portion_mode) VALUES (?, ?, ?)
                ON CONFLICT (user_id) DO UPDATE SET portion_recipe_id = EXCLUDED.portion_recipe_id,
                    portion_mode = EXCLUDED.portion_mode, updated_at = now()""", userId, recipeId, mode.code());
    }

    // --- mapping -------------------------------------------------------------------------------------

    private static RecipeVersion mapVersion(ResultSet rs, int row) throws SQLException {
        boolean weightOnly = rs.getBoolean("weight_only");
        VersionStatus status = VersionStatus.fromDb(rs.getString("status"));
        boolean computed = status == VersionStatus.READY && !weightOnly;
        Nutrients totals = computed ? new Nutrients(doubleOrNull(rs, "kcal_total"), doubleOrNull(rs, "protein_total"),
                doubleOrNull(rs, "fat_total"), doubleOrNull(rs, "carbs_total"), null, null, null) : null;
        Nutrients per100 = computed ? new Nutrients(doubleOrNull(rs, "kcal_100g_cooked"),
                doubleOrNull(rs, "protein_100g_cooked"), doubleOrNull(rs, "fat_100g_cooked"),
                doubleOrNull(rs, "carbs_100g_cooked"), null, null, null) : null;
        return new RecipeVersion(rs.getLong("id"), rs.getLong("recipe_id"), rs.getString("name"), rs.getLong("user_id"),
                rs.getInt("version_no"), doubleOrNull(rs, "raw_total_g"), doubleOrNull(rs, "cooked_weight_g"),
                rs.getObject("cookware_id", Long.class), doubleOrNull(rs, "gross_weight_g"), doubleOrNull(rs, "tare_g"),
                totals, per100, weightOnly, status);
    }

    private static long id(Long id) {
        return id == null ? 0 : id;
    }
}
