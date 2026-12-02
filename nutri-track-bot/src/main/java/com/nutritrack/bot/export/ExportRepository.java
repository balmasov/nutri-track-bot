package com.nutritrack.bot.export;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowCallbackHandler;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.sql.Date;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * Read-only SQL of the export. Every query streams its rows to a consumer (PostgreSQL cursor with
 * {@code export.fetch-size} rows per round trip; this needs a transaction, see {@link ExportService}), so a long
 * history is never held in memory.
 */
@Repository
public class ExportRepository {

    /** A diary entry with what it was logged from. Values are the entry's snapshot. */
    public record DiaryRow(long id, LocalDate date, Instant createdAt, String meal, String description,
                           BigDecimal grams, BigDecimal servings, BigDecimal kcal, BigDecimal protein, BigDecimal fat,
                           BigDecimal carbs, String source, Long foodId, String foodSource, String foodSourceRef,
                           Long recipeId, Integer recipeVersion, String offCode) {
    }

    /** One version of a recipe (one cooking). */
    public record RecipeVersionRow(long recipeId, String name, Instant createdAt, Instant archivedAt,
                                   Integer versionNo, String status, Instant versionCreatedAt, Instant readyAt,
                                   boolean weightOnly, BigDecimal rawTotal, BigDecimal cookedWeight, String cookware,
                                   BigDecimal grossWeight, BigDecimal tare, BigDecimal kcalTotal,
                                   BigDecimal proteinTotal, BigDecimal fatTotal, BigDecimal carbsTotal,
                                   BigDecimal kcal100, BigDecimal protein100, BigDecimal fat100, BigDecimal carbs100) {
    }

    public record IngredientRow(long recipeId, String recipe, int versionNo, String food, String state,
                                BigDecimal rawGrams, String source, String sourceRef, String note) {
    }

    /** A product the user added from its label ({@code food.source = 'user'}). */
    public record ProductRow(long foodId, String gtin, String name, String servingText, BigDecimal servingSize,
                             String servingUnit, BigDecimal kcalServing, BigDecimal proteinServing,
                             BigDecimal fatServing, BigDecimal carbsServing, String basisUnit, BigDecimal kcal100,
                             BigDecimal protein100, BigDecimal fat100, BigDecimal carbs100, Boolean userConfirmed,
                             Instant addedAt) {
    }

    private final JdbcTemplate jdbc;
    private final int fetchSize;

    public ExportRepository(JdbcTemplate jdbc, ExportProperties properties) {
        this.jdbc = jdbc;
        this.fetchSize = properties.fetchSize();
    }

    /** Runs a query with the export's fetch size (a cursor inside a transaction) and hands every row to {@code rows}. */
    private void stream(String sql, RowCallbackHandler rows, Object... args) {
        jdbc.query(connection -> {
            PreparedStatement statement = connection.prepareStatement(sql);
            statement.setFetchSize(fetchSize);
            for (int i = 0; i < args.length; i++) {
                statement.setObject(i + 1, args[i]);
            }
            return statement;
        }, rows);
    }

    /** Entries (not deleted) from {@code from} (inclusive, null: all), ordered by day and logging time. */
    public void diary(long userId, LocalDate from, Consumer<DiaryRow> rows) {
        List<Object> args = new ArrayList<>();
        args.add(userId);
        String period = "";
        if (from != null) {
            period = " AND e.local_date >= ?";
            args.add(Date.valueOf(from));
        }
        stream("""
                SELECT e.id, e.local_date, e.created_at, e.meal, e.description, e.grams, e.servings, e.kcal, e.protein,
                       e.fat, e.carbs, e.source, e.food_id, f.source AS food_source, f.source_ref AS food_source_ref,
                       v.recipe_id, v.version_no, e.off_code
                FROM nutri_bot.diary_entry e
                LEFT JOIN nutri_bot.food f ON f.id = e.food_id
                LEFT JOIN nutri_bot.recipe_version v ON v.id = e.recipe_version_id
                WHERE e.user_id = ? AND e.deleted_at IS NULL""" + period + """

                ORDER BY e.local_date, e.created_at, e.id""",
                rs -> {
                    rows.accept(new DiaryRow(rs.getLong("id"), rs.getDate("local_date").toLocalDate(),
                            instant(rs, "created_at"), rs.getString("meal"), rs.getString("description"),
                            rs.getBigDecimal("grams"), rs.getBigDecimal("servings"), rs.getBigDecimal("kcal"),
                            rs.getBigDecimal("protein"), rs.getBigDecimal("fat"), rs.getBigDecimal("carbs"),
                            rs.getString("source"), longOrNull(rs, "food_id"), rs.getString("food_source"),
                            rs.getString("food_source_ref"), longOrNull(rs, "recipe_id"),
                            intOrNull(rs, "version_no"), rs.getString("off_code")));
                }, args.toArray());
    }

    /** Every recipe of the user (archived ones too) with every version, ordered by recipe and version. */
    public void recipeVersions(long userId, Consumer<RecipeVersionRow> rows) {
        stream("""
                SELECT r.id, r.name, r.created_at, r.archived_at, v.version_no, v.status, v.created_at AS v_created_at,
                       v.ready_at, coalesce(v.weight_only, false) AS weight_only, v.raw_total_g, v.cooked_weight_g,
                       c.name AS cookware, v.gross_weight_g, v.tare_g, v.kcal_total, v.protein_total, v.fat_total,
                       v.carbs_total, v.kcal_100g_cooked, v.protein_100g_cooked, v.fat_100g_cooked, v.carbs_100g_cooked
                FROM nutri_bot.recipe r
                LEFT JOIN nutri_bot.recipe_version v ON v.recipe_id = r.id
                LEFT JOIN nutri_bot.cookware c ON c.id = v.cookware_id
                WHERE r.user_id = ?
                ORDER BY r.id, v.version_no""",
                rs -> {
                    rows.accept(new RecipeVersionRow(rs.getLong("id"), rs.getString("name"), instant(rs, "created_at"),
                            instant(rs, "archived_at"), intOrNull(rs, "version_no"), rs.getString("status"),
                            instant(rs, "v_created_at"), instant(rs, "ready_at"), rs.getBoolean("weight_only"),
                            rs.getBigDecimal("raw_total_g"), rs.getBigDecimal("cooked_weight_g"),
                            rs.getString("cookware"), rs.getBigDecimal("gross_weight_g"), rs.getBigDecimal("tare_g"),
                            rs.getBigDecimal("kcal_total"), rs.getBigDecimal("protein_total"),
                            rs.getBigDecimal("fat_total"), rs.getBigDecimal("carbs_total"),
                            rs.getBigDecimal("kcal_100g_cooked"), rs.getBigDecimal("protein_100g_cooked"),
                            rs.getBigDecimal("fat_100g_cooked"), rs.getBigDecimal("carbs_100g_cooked")));
                }, userId);
    }

    /** The ingredients of every version, ordered by recipe, version and entry order. */
    public void ingredients(long userId, Consumer<IngredientRow> rows) {
        stream("""
                SELECT r.id, r.name, v.version_no, f.name_en, f.state, i.raw_grams, f.source, f.source_ref, i.note
                FROM nutri_bot.recipe r
                JOIN nutri_bot.recipe_version v ON v.recipe_id = r.id
                JOIN nutri_bot.recipe_ingredient i ON i.recipe_version_id = v.id
                JOIN nutri_bot.food f ON f.id = i.food_id
                WHERE r.user_id = ?
                ORDER BY r.id, v.version_no, i.id""",
                rs -> {
                    rows.accept(new IngredientRow(rs.getLong("id"), rs.getString("name"), rs.getInt("version_no"),
                            rs.getString("name_en"), rs.getString("state"), rs.getBigDecimal("raw_grams"),
                            rs.getString("source"), rs.getString("source_ref"), rs.getString("note")));
                }, userId);
    }

    /**
     * Products the user added from a label: {@code food} rows of source {@code user} created for this user
     * ({@code source_ref = user:<userId>:<foodId>}), with the label serving and the barcode if still linked.
     */
    public void userProducts(long userId, Consumer<ProductRow> rows) {
        stream("""
                SELECT f.id, b.gtin, f.name_en, s.household_text, s.serving_size, s.serving_unit, s.kcal, s.protein,
                       s.fat, s.carbs, f.basis_unit, f.kcal_100g, f.protein_100g, f.fat_100g, f.carbs_100g,
                       b.user_confirmed, coalesce(b.created_at, f.updated_at) AS added_at
                FROM nutri_bot.food f
                LEFT JOIN nutri_bot.branded_serving s ON s.food_id = f.id
                LEFT JOIN nutri_bot.food_barcode_user b ON b.food_id = f.id AND b.user_id = ?
                WHERE f.source = 'user' AND f.source_ref LIKE ?
                ORDER BY f.id""",
                rs -> {
                    Object confirmed = rs.getObject("user_confirmed");
                    rows.accept(new ProductRow(rs.getLong("id"), rs.getString("gtin"), rs.getString("name_en"),
                            rs.getString("household_text"), rs.getBigDecimal("serving_size"),
                            rs.getString("serving_unit"), rs.getBigDecimal("kcal"), rs.getBigDecimal("protein"),
                            rs.getBigDecimal("fat"), rs.getBigDecimal("carbs"), rs.getString("basis_unit"),
                            rs.getBigDecimal("kcal_100g"), rs.getBigDecimal("protein_100g"),
                            rs.getBigDecimal("fat_100g"), rs.getBigDecimal("carbs_100g"),
                            confirmed == null ? null : (Boolean) confirmed, instant(rs, "added_at")));
                }, userId, "user:" + userId + ":%");
    }

    private static Instant instant(ResultSet rs, String column) throws SQLException {
        Timestamp ts = rs.getTimestamp(column);
        return ts == null ? null : ts.toInstant();
    }

    private static Long longOrNull(ResultSet rs, String column) throws SQLException {
        long value = rs.getLong(column);
        return rs.wasNull() ? null : value;
    }

    private static Integer intOrNull(ResultSet rs, String column) throws SQLException {
        int value = rs.getInt(column);
        return rs.wasNull() ? null : value;
    }
}
