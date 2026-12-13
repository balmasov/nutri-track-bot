package com.nutritrack.bot.appapi;

import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Reads reference foods as rows of the app's local tables ({@link AppTables}). Only USDA FoodData Central
 * foods are ever returned from {@code food}: products that bot users added from a label
 * ({@code source = 'user'}) live in the same table and must never reach the app API.
 */
@Repository
public class AppFoodRepository {

    /** Sources whose foods the app API and the packs may contain. */
    public static final List<String> GENERIC_SOURCES = List.of("fdc_foundation", "fdc_sr_legacy", "fdc_fndds");
    public static final String BRANDED_SOURCE = "fdc_branded";
    public static final List<String> REFERENCE_SOURCES =
            List.of("fdc_foundation", "fdc_sr_legacy", "fdc_fndds", BRANDED_SOURCE);

    private final NamedParameterJdbcTemplate jdbc;

    public AppFoodRepository(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** The {@code food} row of a reference food (active or not); empty for any other id. */
    public Optional<Map<String, Object>> food(long id) {
        return foods(List.of(id)).stream().findFirst();
    }

    /** {@code food} rows of the reference foods among {@code ids}, in the order of {@code ids}. */
    public List<Map<String, Object>> foods(List<Long> ids) {
        if (ids.isEmpty()) {
            return List.of();
        }
        List<Map<String, Object>> rows = jdbc.query(
                AppTables.FOOD.select() + " WHERE f.id IN (:ids) AND f.source IN (:sources)",
                new MapSqlParameterSource("ids", ids).addValue("sources", REFERENCE_SOURCES),
                mapper(AppTables.FOOD));
        Map<Long, Map<String, Object>> byId = new HashMap<>();
        rows.forEach(row -> byId.put((Long) row.get("id"), row));
        List<Map<String, Object>> ordered = new ArrayList<>();
        for (Long id : ids) {
            Map<String, Object> row = byId.remove(id);
            if (row != null) {
                ordered.add(row);
            }
        }
        return ordered;
    }

    public List<Map<String, Object>> portions(long foodId) {
        return children(AppTables.FOOD_PORTION,
                " WHERE p.food_id = :id ORDER BY p.is_default DESC, p.seq NULLS LAST, p.id", foodId);
    }

    public Optional<Map<String, Object>> brandedServing(long foodId) {
        return children(AppTables.BRANDED_SERVING, " WHERE s.food_id = :id", foodId).stream().findFirst();
    }

    public List<Map<String, Object>> aliases(long foodId) {
        return children(AppTables.FOOD_ALIAS, " WHERE a.food_id = :id ORDER BY a.lang, a.alias", foodId);
    }

    public List<Map<String, Object>> barcodes(long foodId) {
        return children(AppTables.FOOD_BARCODE, " WHERE b.food_id = :id ORDER BY b.gtin", foodId);
    }

    /** Pairs the food belongs to whose two foods are both in use (active, not superseded), as the app reads them. */
    public List<Map<String, Object>> pairs(long foodId) {
        return children(AppTables.RAW_COOKED_PAIR, " JOIN nutri_bot.food r ON r.id = rc.raw_food_id"
                + " JOIN nutri_bot.food c ON c.id = rc.cooked_food_id"
                + " WHERE (rc.raw_food_id = :id OR rc.cooked_food_id = :id)"
                + " AND r.active AND c.active AND r.superseded_by IS NULL AND c.superseded_by IS NULL"
                + " ORDER BY rc.raw_food_id, rc.cooked_food_id", foodId);
    }

    /** The {@code off_product} row of a normalized barcode. */
    public Optional<Map<String, Object>> offProduct(String code) {
        return jdbc.query(AppTables.OFF_PRODUCT.select() + " WHERE o.code = :code",
                new MapSqlParameterSource("code", code), mapper(AppTables.OFF_PRODUCT)).stream().findFirst();
    }

    private List<Map<String, Object>> children(AppTables.Table table, String tail, long foodId) {
        return jdbc.query(table.select() + tail, new MapSqlParameterSource("id", foodId), mapper(table));
    }

    private static RowMapper<Map<String, Object>> mapper(AppTables.Table table) {
        return (rs, row) -> table.read(rs);
    }
}
