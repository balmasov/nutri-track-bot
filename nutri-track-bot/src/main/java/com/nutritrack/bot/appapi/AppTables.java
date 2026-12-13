package com.nutritrack.bot.appapi;

import com.nutritrack.bot.food.search.SearchQuery;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * The reference-food tables in the shape of the mobile app's local database (same table names, column
 * names, order and value domains as the app's {@code Food.sq} / {@code Off.sq} and as
 * {@code packs/pack-schema.sql}). The app API returns these rows as JSON objects and the pack builder
 * writes them into SQLite, both through this one definition, so the app can store either without
 * translating anything.
 * <p>
 * Value domains: {@code INT} and {@code REAL} numbers ({@code null} = unknown, never 0), {@code BOOL} as
 * {@code 0}/{@code 1}, {@code EPOCH_MS} as epoch milliseconds, {@code TEXT} as is.
 */
public final class AppTables {

    public enum Kind { INT, REAL, TEXT, BOOL, EPOCH_MS }

    /**
     * @param computed null for a column read from PostgreSQL; otherwise the value is derived from the
     *                 columns before it (the server has no such column)
     */
    public record Column(String name, Kind kind, Function<Map<String, Object>, Object> computed) {

        static Column of(String name, Kind kind) {
            return new Column(name, kind, null);
        }

        static Column computed(String name, Kind kind, Function<Map<String, Object>, Object> value) {
            return new Column(name, kind, value);
        }
    }

    /** One app table: its name, the alias its columns are selected with, and the columns in app order. */
    public record Table(String name, String alias, List<Column> columns) {

        /** {@code SELECT <alias>.<col>, ... FROM nutri_bot.<name> <alias>}; append joins, WHERE and ORDER BY. */
        public String select() {
            String selected = columns.stream()
                    .filter(column -> column.computed() == null)
                    .map(column -> alias + "." + column.name())
                    .collect(Collectors.joining(", "));
            return "SELECT " + selected + " FROM nutri_bot." + name + " " + alias;
        }

        public List<String> columnNames() {
            return columns.stream().map(Column::name).toList();
        }

        /** The current row as column name → value, in app column order. */
        public Map<String, Object> read(ResultSet rs) throws SQLException {
            Map<String, Object> row = new LinkedHashMap<>();
            for (Column column : columns) {
                row.put(column.name(), column.computed() != null ? column.computed().apply(row) : value(rs, column));
            }
            return row;
        }

        private static Object value(ResultSet rs, Column column) throws SQLException {
            String name = column.name();
            switch (column.kind()) {
                case INT -> {
                    long value = rs.getLong(name);
                    return rs.wasNull() ? null : value;
                }
                case REAL -> {
                    double value = rs.getDouble(name);
                    return rs.wasNull() ? null : value;
                }
                case BOOL -> {
                    boolean value = rs.getBoolean(name);
                    return rs.wasNull() ? null : (value ? 1L : 0L);
                }
                case EPOCH_MS -> {
                    Timestamp value = rs.getTimestamp(name);
                    return value == null ? null : value.getTime();
                }
                default -> {
                    return rs.getString(name);
                }
            }
        }
    }

    public static final Table FOOD = new Table("food", "f", List.of(
            Column.of("id", Kind.INT),
            Column.of("source", Kind.TEXT),
            Column.of("source_ref", Kind.TEXT),
            Column.of("name_en", Kind.TEXT),
            Column.of("brand", Kind.TEXT),
            // The app looks foods up by this text: the same normalization as its ReferenceDataWriter.
            Column.computed("search_name", Kind.TEXT, row -> searchName((String) row.get("brand"), (String) row.get("name_en"))),
            Column.of("state", Kind.TEXT),
            Column.of("cooking_method", Kind.TEXT),
            Column.of("basis_unit", Kind.TEXT),
            Column.of("kcal_100g", Kind.REAL),
            Column.of("protein_100g", Kind.REAL),
            Column.of("fat_100g", Kind.REAL),
            Column.of("carbs_100g", Kind.REAL),
            Column.of("fiber_100g", Kind.REAL),
            Column.of("sugars_100g", Kind.REAL),
            Column.of("sodium_mg_100g", Kind.REAL),
            Column.of("water_100g", Kind.REAL),
            Column.of("energy_nutrient_id", Kind.INT),
            Column.of("confidence", Kind.INT),
            Column.of("is_generic", Kind.BOOL),
            Column.of("energy_dense", Kind.BOOL),
            Column.of("superseded_by", Kind.INT),
            Column.of("active", Kind.BOOL)));

    public static final Table FOOD_PORTION = new Table("food_portion", "p", List.of(
            Column.of("id", Kind.INT),
            Column.of("food_id", Kind.INT),
            Column.of("description", Kind.TEXT),
            Column.of("gram_weight", Kind.REAL),
            Column.of("is_default", Kind.BOOL),
            Column.of("seq", Kind.INT)));

    public static final Table FOOD_BARCODE = new Table("food_barcode", "b", List.of(
            Column.of("gtin", Kind.TEXT),
            Column.of("food_id", Kind.INT)));

    public static final Table BRANDED_SERVING = new Table("branded_serving", "s", List.of(
            Column.of("food_id", Kind.INT),
            Column.of("serving_size", Kind.REAL),
            Column.of("serving_unit", Kind.TEXT),
            Column.of("household_text", Kind.TEXT),
            Column.of("kcal", Kind.REAL),
            Column.of("protein", Kind.REAL),
            Column.of("fat", Kind.REAL),
            Column.of("carbs", Kind.REAL),
            Column.of("package_size", Kind.REAL)));

    public static final Table FOOD_ALIAS = new Table("food_alias", "a", List.of(
            Column.of("id", Kind.INT),
            Column.of("food_id", Kind.INT),
            Column.of("lang", Kind.TEXT),
            Column.of("alias", Kind.TEXT)));

    public static final Table RAW_COOKED_PAIR = new Table("raw_cooked_pair", "rc", List.of(
            Column.of("id", Kind.INT),
            Column.of("raw_food_id", Kind.INT),
            Column.of("cooked_food_id", Kind.INT),
            Column.of("method", Kind.TEXT),
            Column.of("yield_factor", Kind.REAL),
            Column.of("source", Kind.TEXT)));

    public static final Table BRAND_WORD = new Table("brand_word", "w", List.of(
            Column.of("word", Kind.TEXT)));

    public static final Table OFF_PRODUCT = new Table("off_product", "o", List.of(
            Column.of("code", Kind.TEXT),
            Column.of("product_name", Kind.TEXT),
            Column.of("brands", Kind.TEXT),
            Column.of("kcal_100g", Kind.REAL),
            Column.of("protein_100g", Kind.REAL),
            Column.of("fat_100g", Kind.REAL),
            Column.of("carbs_100g", Kind.REAL),
            Column.of("fiber_100g", Kind.REAL),
            Column.of("sugars_100g", Kind.REAL),
            Column.of("sodium_mg_100g", Kind.REAL),
            Column.of("serving_size", Kind.TEXT),
            Column.of("serving_quantity", Kind.REAL),
            Column.of("countries_tags", Kind.TEXT),
            Column.of("last_modified_t", Kind.INT),
            Column.of("origin", Kind.TEXT),
            Column.of("package_quantity", Kind.REAL),
            Column.of("fetched_at", Kind.EPOCH_MS)));

    /** Every table of a pack, in the order of {@code pack-schema.sql}. */
    public static final List<Table> ALL = List.of(FOOD, FOOD_PORTION, FOOD_BARCODE, BRANDED_SERVING, FOOD_ALIAS,
            RAW_COOKED_PAIR, BRAND_WORD, OFF_PRODUCT);

    private AppTables() {
    }

    /** Normalized "brand name" text, as the app's {@code ReferenceDataWriter} builds it. */
    public static String searchName(String brand, String name) {
        return SearchQuery.normalize(brand == null ? name : brand + " " + name);
    }

    /**
     * A child row for the API: without its {@code id}. Portions, aliases and pairs are replaced by every
     * import on the server, so their ids are not stable and must not be stored by the app.
     */
    public static Map<String, Object> withoutId(Map<String, Object> row) {
        Map<String, Object> copy = new LinkedHashMap<>(row);
        copy.remove("id");
        return copy;
    }
}
