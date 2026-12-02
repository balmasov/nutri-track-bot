package com.nutritrack.bot.food;

import com.nutritrack.bot.food.model.BrandedServing;
import com.nutritrack.bot.food.model.FoodItem;
import com.nutritrack.bot.food.model.FoodPortion;
import com.nutritrack.bot.food.model.FoodSource;
import com.nutritrack.bot.food.model.Nutrients;
import com.nutritrack.bot.food.model.PrepState;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.Optional;

/** Read access to the reference food tables. */
@Repository
public class FoodRepository {

    public static final String FOOD_COLUMNS = """
            f.id, f.source, f.source_ref, f.name_en, f.brand, f.state, f.cooking_method, f.basis_unit, f.kcal_100g,
            f.protein_100g, f.fat_100g, f.carbs_100g, f.fiber_100g, f.sugars_100g, f.sodium_mg_100g,
            f.energy_nutrient_id, f.confidence, f.is_generic""";

    public static final RowMapper<FoodItem> FOOD_MAPPER = FoodRepository::mapFood;

    private final JdbcTemplate jdbc;

    public FoodRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public Optional<FoodItem> findById(long id) {
        return jdbc.query("SELECT " + FOOD_COLUMNS + " FROM nutri_bot.food f WHERE f.id = ?", FOOD_MAPPER, id)
                .stream().findFirst();
    }

    public Optional<FoodItem> findByBarcode(String normalizedGtin) {
        return jdbc.query("SELECT " + FOOD_COLUMNS + """
                         FROM nutri_bot.food_barcode b JOIN nutri_bot.food f ON f.id = b.food_id
                        WHERE b.gtin = ? AND f.active""", FOOD_MAPPER, normalizedGtin)
                .stream().findFirst();
    }

    /** A product the user added from its label for this barcode (other users do not see it). */
    public Optional<FoodItem> findUserProduct(long userId, String normalizedGtin) {
        return jdbc.query("SELECT " + FOOD_COLUMNS + """
                         FROM nutri_bot.food_barcode_user b JOIN nutri_bot.food f ON f.id = b.food_id
                        WHERE b.user_id = ? AND b.gtin = ? AND f.active""", FOOD_MAPPER, userId, normalizedGtin)
                .stream().findFirst();
    }

    public List<FoodPortion> portions(long foodId) {
        return jdbc.query("""
                        SELECT id, description, gram_weight, is_default FROM nutri_bot.food_portion
                        WHERE food_id = ? ORDER BY is_default DESC, seq NULLS LAST, id""",
                (rs, i) -> new FoodPortion(rs.getLong("id"), rs.getString("description"),
                        rs.getDouble("gram_weight"), rs.getBoolean("is_default")),
                foodId);
    }

    public Optional<FoodPortion> defaultPortion(long foodId) {
        return portions(foodId).stream().filter(FoodPortion::isDefault).findFirst();
    }

    public Optional<BrandedServing> brandedServing(long foodId) {
        return jdbc.query("""
                        SELECT serving_size, serving_unit, household_text, kcal, protein, fat, carbs, package_size
                        FROM nutri_bot.branded_serving WHERE food_id = ?""",
                (rs, i) -> new BrandedServing(doubleOrNull(rs, "serving_size"), rs.getString("serving_unit"),
                        rs.getString("household_text"),
                        new Nutrients(doubleOrNull(rs, "kcal"), doubleOrNull(rs, "protein"), doubleOrNull(rs, "fat"),
                                doubleOrNull(rs, "carbs"), null, null, null),
                        doubleOrNull(rs, "package_size")),
                foodId).stream().findFirst();
    }

    private static FoodItem mapFood(ResultSet rs, int row) throws SQLException {
        return new FoodItem(
                rs.getLong("id"),
                FoodSource.fromDb(rs.getString("source")),
                rs.getString("source_ref"),
                rs.getString("name_en"),
                rs.getString("brand"),
                PrepState.fromDb(rs.getString("state")),
                rs.getString("cooking_method"),
                rs.getString("basis_unit"),
                new Nutrients(doubleOrNull(rs, "kcal_100g"), doubleOrNull(rs, "protein_100g"),
                        doubleOrNull(rs, "fat_100g"), doubleOrNull(rs, "carbs_100g"), doubleOrNull(rs, "fiber_100g"),
                        doubleOrNull(rs, "sugars_100g"), doubleOrNull(rs, "sodium_mg_100g")),
                (Integer) rs.getObject("energy_nutrient_id"),
                rs.getInt("confidence"),
                rs.getBoolean("is_generic"));
    }

    public static Double doubleOrNull(ResultSet rs, String column) throws SQLException {
        double value = rs.getDouble(column);
        return rs.wasNull() ? null : value;
    }
}
