package com.nutritrack.bot.food.fdc;

import com.nutritrack.bot.appapi.FoodIdRange;
import com.nutritrack.bot.food.model.Plausibility;
import com.nutritrack.bot.lite.LiteProperties;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.OffsetDateTime;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/** SQL of the FDC import: staging → app tables. */
@Repository
public class FdcImportRepository {

    /** Corporate words that say nothing about a brand ("Kraft Heinz Foods Company"). */
    private static final Set<String> BRAND_STOP_WORDS = Set.of(
            "inc", "llc", "ltd", "co", "corp", "corporation", "company", "companies", "foods", "food", "brands",
            "brand", "products", "product", "the", "and", "usa", "international", "group", "holdings", "enterprises",
            "industries", "distributing", "distributors", "trading", "store", "stores", "market", "markets", "for");

    private final JdbcTemplate jdbc;
    private final TransactionTemplate transactions;
    private final double energyDenseKcal;

    public FdcImportRepository(JdbcTemplate jdbc, TransactionTemplate transactions, LiteProperties lite) {
        this.jdbc = jdbc;
        this.transactions = transactions;
        this.energyDenseKcal = lite.energyDenseKcal();
    }

    public record Derivation(int id, String code, String description) {
    }

    public record MergeResult(int upserted, int deactivated) {
    }

    public void truncateStaging() {
        jdbc.execute("TRUNCATE nutri_bot.stg_fdc_food, nutri_bot.stg_fdc_nutrient, nutri_bot.stg_fdc_portion");
    }

    public void upsertDerivations(List<Derivation> derivations) {
        jdbc.batchUpdate("""
                        INSERT INTO nutri_bot.fdc_nutrient_derivation (id, code, description) VALUES (?, ?, ?)
                        ON CONFLICT (id) DO UPDATE SET code = EXCLUDED.code, description = EXCLUDED.description
                        """,
                derivations, 500, (ps, d) -> {
                    ps.setInt(1, d.id());
                    ps.setString(2, d.code());
                    ps.setString(3, d.description());
                });
    }

    public long startRun(FdcDataset dataset, String location) {
        return jdbc.queryForObject(
                "INSERT INTO nutri_bot.food_import_run (source, location) VALUES (?, ?) RETURNING id",
                Long.class, dataset.source().dbValue(), location);
    }

    public void finishRun(long runId, FdcImportReport report) {
        jdbc.update("""
                        UPDATE nutri_bot.food_import_run
                        SET finished_at = now(), foods_upserted = ?, foods_skipped = ?, foods_inactive = ?, note = ?
                        WHERE id = ?""",
                report.upserted(), report.skipped(), report.deactivated(), report.toString(), runId);
    }

    /**
     * Upserts the staged foods of one dataset (one transaction) and replaces their nutrient
     * provenance, portions, barcodes and branded servings. Foods of the same source that are not in
     * this release any more are deactivated, not deleted.
     */
    public MergeResult merge(FdcDataset dataset) {
        return transactions.execute(status -> {
            String source = dataset.source().dbValue();
            OffsetDateTime started = jdbc.queryForObject("SELECT clock_timestamp()", OffsetDateTime.class);

            // The staging tables were just filled and have no statistics yet: the planner knows their size but
            // not their values, and expects a few hundred of the 440 000 staged Branded rows to pass a filter.
            analyzeStaging();

            // An FDC id that does not fit the block of FDC foods would get the id of another source's food.
            Long highestFdcId = jdbc.queryForObject("SELECT max(fdc_id) FROM nutri_bot.stg_fdc_food", Long.class);
            if (highestFdcId != null) {
                FoodIdRange.fdcFoodId(highestFdcId);
            }

            // Rows of this release get updated_at = started; everything older of this source is gone from it.
            int upserted = jdbc.update(upsertFoodsSql(dataset), source, dataset.source().confidence(),
                    dataset.source().generic(), started, energyDenseKcal);

            int deactivated = jdbc.update("""
                    UPDATE nutri_bot.food SET active = false, updated_at = now()
                    WHERE source = ? AND active AND updated_at < ?""", source, started);

            // The foods this transaction has just written are not in the statistics either: in an empty database
            // they say "no food of this source". With one row expected, a hash join and a nested loop cost the
            // same and the planner takes the nested loop, which reads every staged row once per food: the Branded
            // merge then runs for hours instead of a minute (docs/data/fdc-mapping.md).
            jdbc.execute("ANALYZE nutri_bot.food");

            jdbc.update("""
                    DELETE FROM nutri_bot.food_nutrient_source ns
                    USING nutri_bot.food f
                    WHERE ns.food_id = f.id AND f.source = ? AND f.updated_at >= ?""", source, started);
            jdbc.update(insertNutrientSourcesSql(), source, started);

            jdbc.update("""
                    DELETE FROM nutri_bot.food_portion p
                    USING nutri_bot.food f
                    WHERE p.food_id = f.id AND f.source = ? AND f.updated_at >= ?""", source, started);
            if (dataset == FdcDataset.BRANDED) {
                mergeBranded(source, started);
            } else {
                jdbc.update("""
                        INSERT INTO nutri_bot.food_portion (food_id, description, gram_weight, is_default, seq, source_portion_id)
                        SELECT f.id, p.description, p.gram_weight,
                               row_number() OVER (PARTITION BY f.id
                                   ORDER BY lower(p.description) = 'quantity not specified', p.seq NULLS LAST,
                                            p.source_portion_id) = 1,
                               p.seq, p.source_portion_id
                        FROM nutri_bot.stg_fdc_portion p
                        JOIN nutri_bot.food f ON f.source = ? AND f.source_ref = p.fdc_id::text
                        WHERE f.updated_at >= ?""", source, started);
            }
            return new MergeResult(upserted, deactivated);
        });
    }

    private void mergeBranded(String source, OffsetDateTime started) {
        // The label serving is the default portion of a branded food when it is a weight. A serving in ml is no weight
        // (60 ml of syrup is about 80 g): it stays in branded_serving only, never as gram_weight 60.
        jdbc.update("""
                INSERT INTO nutri_bot.food_portion (food_id, description, gram_weight, is_default, seq)
                SELECT f.id,
                       CASE WHEN s.household_text IS NULL OR lower(s.household_text) = 'amount per serving'
                            THEN '1 serving' ELSE '1 serving (' || s.household_text || ')' END,
                       s.serving_size, true, 0
                FROM nutri_bot.stg_fdc_food s
                JOIN nutri_bot.food f ON f.source = ? AND f.source_ref = s.fdc_id::text
                WHERE f.updated_at >= ? AND s.serving_size > 0 AND s.serving_unit = 'g'""", source, started);
        jdbc.update("""
                INSERT INTO nutri_bot.food_barcode (gtin, food_id)
                SELECT s.gtin, f.id
                FROM nutri_bot.stg_fdc_food s
                JOIN nutri_bot.food f ON f.source = ? AND f.source_ref = s.fdc_id::text
                WHERE f.updated_at >= ? AND s.gtin IS NOT NULL
                ON CONFLICT (gtin) DO UPDATE SET food_id = EXCLUDED.food_id""", source, started);
        // FDC derives branded per-100 values from the label's per-serving values (derivation LCCS),
        // so value_per_100 * serving_size / 100 gives back the label value.
        jdbc.update("""
                INSERT INTO nutri_bot.branded_serving (food_id, serving_size, serving_unit, household_text,
                                                       kcal, protein, fat, carbs, modified_date, available_date,
                                                       package_size)
                SELECT f.id, s.serving_size, s.serving_unit, s.household_text,
                       CASE WHEN m THEN round(f.kcal_100g * s.serving_size / 100, 2) END,
                       CASE WHEN m THEN round(f.protein_100g * s.serving_size / 100, 2) END,
                       CASE WHEN m THEN round(f.fat_100g * s.serving_size / 100, 2) END,
                       CASE WHEN m THEN round(f.carbs_100g * s.serving_size / 100, 2) END,
                       s.modified_date, s.available_date, s.package_size
                FROM nutri_bot.stg_fdc_food s
                JOIN nutri_bot.food f ON f.source = ? AND f.source_ref = s.fdc_id::text
                CROSS JOIN LATERAL (SELECT s.serving_size > 0 AND s.serving_unit IN ('g', 'ml') AS m) measurable
                WHERE f.updated_at >= ?
                ON CONFLICT (food_id) DO UPDATE SET serving_size = EXCLUDED.serving_size,
                    serving_unit = EXCLUDED.serving_unit, household_text = EXCLUDED.household_text,
                    kcal = EXCLUDED.kcal, protein = EXCLUDED.protein, fat = EXCLUDED.fat, carbs = EXCLUDED.carbs,
                    modified_date = EXCLUDED.modified_date, available_date = EXCLUDED.available_date,
                    package_size = EXCLUDED.package_size""",
                source, started);
    }

    /**
     * A food that is new to this database gets the id {@link FoodIdRange#fdcFoodId}, the same in every database. A
     * food that is already here (same source and FDC id) keeps the id it has: the update never touches it.
     */
    static String upsertFoodsSql(FdcDataset dataset) {
        String pivot = Arrays.stream(FdcNutrient.values())
                .map(n -> "max(amount) FILTER (WHERE nutrient_id = " + n.id() + ") AS n" + n.id())
                .collect(Collectors.joining(",\n       "));
        // Label data: drop physically impossible rows (data-entry errors), see Plausibility.
        String plausible = dataset == FdcDataset.BRANDED
                ? " AND %s <= %s AND coalesce(n%d, 0) + coalesce(n%d, 0) + coalesce(n%d, 0) <= %s".formatted(
                        EnergyNormalizer.sqlValue("n"), Plausibility.MAX_KCAL_100G, FdcNutrient.PROTEIN.id(),
                        FdcNutrient.FAT.id(), FdcNutrient.CARBS_BY_DIFFERENCE.id(), Plausibility.MAX_MACROS_100G)
                : "";
        String macrosRequired = plausible + (dataset.requiresCompleteMacros()
                ? " AND n" + FdcNutrient.PROTEIN.id() + " IS NOT NULL AND n" + FdcNutrient.FAT.id()
                  + " IS NOT NULL AND n" + FdcNutrient.CARBS_BY_DIFFERENCE.id() + " IS NOT NULL"
                : "");
        return """
                WITH n AS (
                    SELECT fdc_id,
                           %s
                    FROM nutri_bot.stg_fdc_nutrient
                    GROUP BY fdc_id
                )
                INSERT INTO nutri_bot.food (id, source, source_ref, fdc_data_type, ndb_number, name_en, brand, state,
                                            cooking_method, basis_unit, kcal_100g, protein_100g, fat_100g, carbs_100g,
                                            fiber_100g, sugars_100g, sodium_mg_100g, water_100g, energy_nutrient_id,
                                            confidence, is_generic, active, updated_at, energy_dense)
                SELECT %d + s.fdc_id, ?, s.fdc_id::text, s.data_type, s.ndb_number, s.description, s.brand, s.state,
                       s.cooking_method, s.basis_unit, %s, n%d, n%d, n%d, n%d, n%d, n%d, n%d, %s,
                       ?, ?, true, ?, coalesce(%s >= ?, false)
                FROM nutri_bot.stg_fdc_food s
                JOIN n ON n.fdc_id = s.fdc_id
                WHERE %s IS NOT NULL%s
                ON CONFLICT (source, source_ref) DO UPDATE SET
                    fdc_data_type = EXCLUDED.fdc_data_type, ndb_number = EXCLUDED.ndb_number,
                    name_en = EXCLUDED.name_en, brand = EXCLUDED.brand, state = EXCLUDED.state,
                    cooking_method = EXCLUDED.cooking_method, basis_unit = EXCLUDED.basis_unit,
                    kcal_100g = EXCLUDED.kcal_100g, protein_100g = EXCLUDED.protein_100g, fat_100g = EXCLUDED.fat_100g,
                    carbs_100g = EXCLUDED.carbs_100g, fiber_100g = EXCLUDED.fiber_100g,
                    sugars_100g = EXCLUDED.sugars_100g, sodium_mg_100g = EXCLUDED.sodium_mg_100g,
                    water_100g = EXCLUDED.water_100g, energy_nutrient_id = EXCLUDED.energy_nutrient_id,
                    confidence = EXCLUDED.confidence, is_generic = EXCLUDED.is_generic, active = true,
                    updated_at = EXCLUDED.updated_at, energy_dense = EXCLUDED.energy_dense
                """.formatted(pivot, FoodIdRange.FDC_ID_BASE,
                EnergyNormalizer.sqlValue("n"),
                FdcNutrient.PROTEIN.id(), FdcNutrient.FAT.id(), FdcNutrient.CARBS_BY_DIFFERENCE.id(),
                FdcNutrient.FIBER.id(), FdcNutrient.SUGARS.id(), FdcNutrient.SODIUM.id(), FdcNutrient.WATER.id(),
                EnergyNormalizer.sqlNutrientId("n"), EnergyNormalizer.sqlValue("n"),
                EnergyNormalizer.sqlValue("n"), macrosRequired);
    }

    private static String insertNutrientSourcesSql() {
        String key = Arrays.stream(FdcNutrient.values())
                .map(n -> "WHEN " + n.id() + " THEN '" + n.key() + "'")
                .collect(Collectors.joining(" ", "CASE sn.nutrient_id ", " END"));
        String nonEnergy = Arrays.stream(FdcNutrient.values())
                .filter(n -> !n.key().equals("energy"))
                .map(n -> String.valueOf(n.id()))
                .collect(Collectors.joining(", "));
        return """
                INSERT INTO nutri_bot.food_nutrient_source (food_id, nutrient, value, source_nutrient_id,
                                                            derivation_id, derivation_code)
                SELECT f.id, %s, sn.amount, sn.nutrient_id, sn.derivation_id, d.code
                FROM nutri_bot.stg_fdc_nutrient sn
                JOIN nutri_bot.food f ON f.source = ? AND f.source_ref = sn.fdc_id::text
                LEFT JOIN nutri_bot.fdc_nutrient_derivation d ON d.id = sn.derivation_id
                WHERE f.updated_at >= ?
                  AND (sn.nutrient_id = f.energy_nutrient_id OR sn.nutrient_id IN (%s))
                ON CONFLICT (food_id, nutrient) DO NOTHING
                """.formatted(key, nonEnergy);
    }

    /**
     * Foundation foods with complete macros replace the SR Legacy food with the same NDB number in
     * search (the SR row stays for history/provenance).
     */
    public int linkFoundationOverrides() {
        return transactions.execute(status -> {
            jdbc.update("UPDATE nutri_bot.food SET superseded_by = NULL WHERE superseded_by IS NOT NULL");
            return jdbc.update("""
                    UPDATE nutri_bot.food sr SET superseded_by = fd.id
                    FROM (SELECT DISTINCT ON (ndb_number) id, ndb_number
                          FROM nutri_bot.food
                          WHERE source = 'fdc_foundation' AND active AND ndb_number IS NOT NULL
                          ORDER BY ndb_number, id) fd
                    WHERE sr.source = 'fdc_sr_legacy' AND sr.ndb_number = fd.ndb_number""");
        });
    }

    /**
     * Brand vocabulary: whole brand names of two or more words ("sun maid", "great value") and
     * single brand words that never occur in a generic food name ("yocrunch").
     */
    public int rebuildBrandWords() {
        String stopWords = BRAND_STOP_WORDS.stream().map(w -> "'" + w + "'").collect(Collectors.joining(", "));
        return transactions.execute(status -> {
            jdbc.update("TRUNCATE nutri_bot.brand_word");
            int phrases = jdbc.update("""
                    INSERT INTO nutri_bot.brand_word (word)
                    SELECT DISTINCT p FROM (
                        SELECT trim(regexp_replace(lower(brand), '[^a-z0-9]+', ' ', 'g')) AS p
                        FROM nutri_bot.food WHERE source = 'fdc_branded' AND active AND brand IS NOT NULL
                    ) b
                    WHERE p LIKE '%% %%' AND length(p) <= 64
                    """.formatted());
            return phrases + jdbc.update("""
                    INSERT INTO nutri_bot.brand_word (word)
                    SELECT w FROM (
                        SELECT DISTINCT regexp_split_to_table(lower(brand), '[^a-z0-9]+') AS w
                        FROM nutri_bot.food WHERE source = 'fdc_branded' AND active AND brand IS NOT NULL
                    ) b
                    WHERE length(w) BETWEEN 3 AND 64 AND w !~ '^[0-9]+$' AND w NOT IN (%s)
                    EXCEPT
                    SELECT regexp_split_to_table(lower(name_en), '[^a-z0-9]+') FROM nutri_bot.food WHERE is_generic
                    ON CONFLICT (word) DO NOTHING
                    """.formatted(stopWords));
        });
    }

    /**
     * Recomputes {@code food.energy_dense} of every food (all sources, user products too) whose flag does not match
     * the configured threshold, so a changed {@code LITE_ENERGY_DENSE_KCAL} takes effect with the next import.
     */
    public int refreshEnergyDense() {
        return jdbc.update("""
                UPDATE nutri_bot.food SET energy_dense = coalesce(kcal_100g >= ?, false)
                WHERE energy_dense <> coalesce(kcal_100g >= ?, false)""", energyDenseKcal, energyDenseKcal);
    }

    /** Row counts and value statistics of the staging tables; allowed inside a transaction, and sees its rows. */
    private void analyzeStaging() {
        jdbc.execute("ANALYZE nutri_bot.stg_fdc_food");
        jdbc.execute("ANALYZE nutri_bot.stg_fdc_nutrient");
        jdbc.execute("ANALYZE nutri_bot.stg_fdc_portion");
    }

    public void analyze() {
        jdbc.execute("ANALYZE nutri_bot.food");
        jdbc.execute("ANALYZE nutri_bot.food_alias");
        jdbc.execute("ANALYZE nutri_bot.food_portion");
    }
}
