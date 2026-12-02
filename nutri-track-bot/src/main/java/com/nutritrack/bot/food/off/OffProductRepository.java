package com.nutritrack.bot.food.off;

import com.nutritrack.bot.food.FoodRepository;
import com.nutritrack.bot.food.model.Nutrients;
import com.nutritrack.bot.food.model.OffProduct;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

@Repository
public class OffProductRepository {

    private static final String UPSERT = """
            INSERT INTO nutri_bot.off_product (code, product_name, brands, kcal_100g, protein_100g, fat_100g, carbs_100g,
                                               fiber_100g, sugars_100g, sodium_mg_100g, serving_size, serving_quantity,
                                               countries_tags, last_modified_t, origin, package_quantity, fetched_at)
            VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, now())
            ON CONFLICT (code) DO UPDATE SET product_name = EXCLUDED.product_name, brands = EXCLUDED.brands,
                kcal_100g = EXCLUDED.kcal_100g, protein_100g = EXCLUDED.protein_100g, fat_100g = EXCLUDED.fat_100g,
                carbs_100g = EXCLUDED.carbs_100g, fiber_100g = EXCLUDED.fiber_100g, sugars_100g = EXCLUDED.sugars_100g,
                sodium_mg_100g = EXCLUDED.sodium_mg_100g, serving_size = EXCLUDED.serving_size,
                serving_quantity = EXCLUDED.serving_quantity, countries_tags = EXCLUDED.countries_tags,
                last_modified_t = EXCLUDED.last_modified_t, origin = EXCLUDED.origin,
                package_quantity = EXCLUDED.package_quantity, fetched_at = now()
            """;

    private final JdbcTemplate jdbc;

    public OffProductRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public Optional<OffProduct> find(String normalizedCode) {
        return jdbc.query("SELECT * FROM nutri_bot.off_product WHERE code = ?", (rs, i) -> new OffProduct(
                rs.getString("code"), rs.getString("product_name"), rs.getString("brands"),
                new Nutrients(FoodRepository.doubleOrNull(rs, "kcal_100g"), FoodRepository.doubleOrNull(rs, "protein_100g"),
                        FoodRepository.doubleOrNull(rs, "fat_100g"), FoodRepository.doubleOrNull(rs, "carbs_100g"),
                        FoodRepository.doubleOrNull(rs, "fiber_100g"), FoodRepository.doubleOrNull(rs, "sugars_100g"),
                        FoodRepository.doubleOrNull(rs, "sodium_mg_100g")),
                rs.getString("serving_size"), FoodRepository.doubleOrNull(rs, "serving_quantity"),
                rs.getString("countries_tags"), (Long) rs.getObject("last_modified_t"), rs.getString("origin"),
                FoodRepository.doubleOrNull(rs, "package_quantity")),
                normalizedCode).stream().findFirst();
    }

    public void upsert(List<OffProduct> products) {
        jdbc.batchUpdate(UPSERT, products, 1000, (ps, p) -> {
            Nutrients n = p.per100();
            ps.setString(1, p.code());
            ps.setString(2, p.productName());
            ps.setString(3, p.brands());
            ps.setObject(4, n.kcal());
            ps.setObject(5, n.protein());
            ps.setObject(6, n.fat());
            ps.setObject(7, n.carbs());
            ps.setObject(8, n.fiber());
            ps.setObject(9, n.sugars());
            ps.setObject(10, n.sodiumMg());
            ps.setString(11, p.servingSize());
            ps.setObject(12, p.servingQuantity());
            ps.setString(13, p.countriesTags());
            ps.setObject(14, p.lastModifiedT());
            ps.setString(15, p.origin());
            ps.setObject(16, p.packageQuantity());
        });
    }

    /** Removes dump rows the latest complete dump import did not contain (or rejected). */
    public int deleteDumpRowsBefore(java.time.OffsetDateTime importStart) {
        return jdbc.update("DELETE FROM nutri_bot.off_product WHERE origin = 'dump' AND fetched_at < ?", importStart);
    }

    public java.time.OffsetDateTime databaseNow() {
        return jdbc.queryForObject("SELECT clock_timestamp()", java.time.OffsetDateTime.class);
    }

    /** Barcodes our users asked for (kept by the dump import regardless of country). */
    public Set<String> requestedBarcodes() {
        return new HashSet<>(jdbc.queryForList("SELECT gtin FROM nutri_bot.barcode_request", String.class));
    }
}
