package com.nutritrack.bot.barcode;

import com.nutritrack.bot.food.FoodRepository;
import com.nutritrack.bot.food.model.Nutrients;
import com.nutritrack.bot.lite.LiteProperties;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.Optional;

/** SQL of {@code barcode_pending} and of the products users add from the label. */
@Repository
public class BarcodeRepository {

    private final JdbcTemplate jdbc;
    private final LiteProperties lite;

    public BarcodeRepository(JdbcTemplate jdbc, LiteProperties lite) {
        this.jdbc = jdbc;
        this.lite = lite;
    }

    public Optional<BarcodePending> pending(long userId) {
        return jdbc.query("""
                        SELECT gtin, product_ref, name, serving_size, serving_unit, basis, kcal, protein, fat, carbs,
                               serving_text
                        FROM nutri_bot.barcode_pending WHERE user_id = ?""",
                (rs, i) -> new BarcodePending(rs.getString("gtin"), rs.getString("product_ref"), rs.getString("name"),
                        FoodRepository.doubleOrNull(rs, "serving_size"), rs.getString("serving_unit"),
                        rs.getString("serving_text"), BarcodePending.Basis.fromCode(rs.getString("basis")),
                        FoodRepository.doubleOrNull(rs, "kcal"), FoodRepository.doubleOrNull(rs, "protein"),
                        FoodRepository.doubleOrNull(rs, "fat"), FoodRepository.doubleOrNull(rs, "carbs")),
                userId).stream().findFirst();
    }

    /** Starts the "enter grams/oz" dialog for a product (clears an unfinished label entry). */
    public void startAmount(long userId, String productRef) {
        jdbc.update("""
                INSERT INTO nutri_bot.barcode_pending (user_id, product_ref) VALUES (?, ?)
                ON CONFLICT (user_id) DO UPDATE SET gtin = NULL, product_ref = EXCLUDED.product_ref, name = NULL,
                    serving_size = NULL, serving_unit = NULL, serving_text = NULL, basis = NULL, kcal = NULL,
                    protein = NULL, fat = NULL, carbs = NULL, updated_at = now()""", userId, productRef);
    }

    /** Starts "add from the label" for a barcode. */
    public void startProduct(long userId, String gtin) {
        jdbc.update("""
                INSERT INTO nutri_bot.barcode_pending (user_id, gtin, basis) VALUES (?, ?, 'serving')
                ON CONFLICT (user_id) DO UPDATE SET gtin = EXCLUDED.gtin, product_ref = NULL, name = NULL,
                    serving_size = NULL, serving_unit = NULL, serving_text = NULL, basis = 'serving', kcal = NULL,
                    protein = NULL, fat = NULL, carbs = NULL, updated_at = now()""", userId, gtin);
    }

    public void setName(long userId, String name) {
        jdbc.update("UPDATE nutri_bot.barcode_pending SET name = ?, updated_at = now() WHERE user_id = ?", name, userId);
    }

    public void setServing(long userId, double size, String unit, String text) {
        jdbc.update("""
                UPDATE nutri_bot.barcode_pending SET serving_size = ?, serving_unit = ?, serving_text = ?,
                    updated_at = now() WHERE user_id = ?""", size, unit, text, userId);
    }

    public void setBasis(long userId, BarcodePending.Basis basis) {
        jdbc.update("UPDATE nutri_bot.barcode_pending SET basis = ?, updated_at = now() WHERE user_id = ?",
                basis.code(), userId);
    }

    public void setValues(long userId, Double kcal, Double protein, Double fat, Double carbs) {
        jdbc.update("""
                UPDATE nutri_bot.barcode_pending SET kcal = ?, protein = ?, fat = ?, carbs = ?, updated_at = now()
                WHERE user_id = ?""", kcal, protein, fat, carbs, userId);
    }

    public void clear(long userId) {
        jdbc.update("DELETE FROM nutri_bot.barcode_pending WHERE user_id = ?", userId);
    }

    /**
     * Inserts a user product: {@code food} (source user, values per 100 g/ml), its label serving
     * ({@code branded_serving}, values per serving as printed), the serving as default portion, and the
     * user's barcode link (replacing an earlier product of this user for the barcode).
     *
     * @return the new food id
     */
    public long insertUserProduct(long userId, String gtin, String name, double servingSize, String servingUnit,
                                  String servingText, Nutrients per100, Nutrients perServing, boolean userConfirmed) {
        Long id = jdbc.queryForObject("SELECT nextval(pg_get_serial_sequence('nutri_bot.food', 'id'))", Long.class);
        long foodId = id == null ? 0 : id;
        jdbc.update("""
                        INSERT INTO nutri_bot.food (id, source, source_ref, name_en, state, basis_unit, kcal_100g,
                            protein_100g, fat_100g, carbs_100g, confidence, is_generic, energy_dense)
                        VALUES (?, 'user', ?, ?, 'as_sold', ?, ?, ?, ?, ?, 1, false, ?)""",
                foodId, "user:" + userId + ":" + foodId, name, servingUnit, per100.kcal(), per100.protein(),
                per100.fat(), per100.carbs(), lite.energyDense(per100.kcal()));
        jdbc.update("""
                        INSERT INTO nutri_bot.branded_serving (food_id, serving_size, serving_unit, household_text,
                            kcal, protein, fat, carbs)
                        VALUES (?, ?, ?, ?, ?, ?, ?, ?)""",
                foodId, servingSize, servingUnit, servingText, perServing.kcal(), perServing.protein(),
                perServing.fat(), perServing.carbs());
        // A portion is a weight: a serving in ml gets none (its weight is unknown; the label serving stays above).
        if ("g".equals(servingUnit)) {
            jdbc.update("""
                            INSERT INTO nutri_bot.food_portion (food_id, description, gram_weight, is_default, seq)
                            VALUES (?, ?, ?, true, 0)""",
                    foodId, servingText == null ? "1 serving" : "1 serving (" + servingText + ")", servingSize);
        }
        jdbc.update("""
                        INSERT INTO nutri_bot.food_barcode_user (user_id, gtin, food_id, user_confirmed)
                        VALUES (?, ?, ?, ?)
                        ON CONFLICT (user_id, gtin) DO UPDATE SET food_id = EXCLUDED.food_id,
                            user_confirmed = EXCLUDED.user_confirmed, created_at = now()""",
                userId, gtin, foodId, userConfirmed);
        return foodId;
    }
}
