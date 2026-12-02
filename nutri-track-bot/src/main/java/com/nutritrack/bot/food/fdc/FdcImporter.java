package com.nutritrack.bot.food.fdc;

import com.nutritrack.bot.food.model.Gtin;
import org.apache.commons.csv.CSVParser;
import org.apache.commons.csv.CSVRecord;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import javax.sql.DataSource;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Bulk import of FDC CSV releases (Foundation, SR Legacy, FNDDS, Branded).
 * <p>
 * Per dataset: the CSV files are streamed into the {@code stg_fdc_*} staging tables (only the
 * nutrients of {@link FdcNutrient}; Branded deduplicated by GTIN first), then
 * {@link FdcImportRepository#merge} upserts them into the app tables. After all datasets,
 * {@link #postProcess()} links Foundation overrides, rebuilds raw/cooked pairs, seeds aliases and
 * brand words. Every step is idempotent, so the import can be re-run (e.g. monthly Branded refresh).
 */
@Component
public class FdcImporter {

    private static final Logger logger = LoggerFactory.getLogger(FdcImporter.class);

    private final DataSource dataSource;
    private final FdcImportRepository repository;
    private final RawCookedPairBuilder pairBuilder;
    private final AliasSeedLoader aliasSeedLoader;

    public FdcImporter(JdbcTemplate jdbc,
                       FdcImportRepository repository,
                       RawCookedPairBuilder pairBuilder,
                       AliasSeedLoader aliasSeedLoader) {
        this.dataSource = jdbc.getDataSource();
        this.repository = repository;
        this.pairBuilder = pairBuilder;
        this.aliasSeedLoader = aliasSeedLoader;
    }

    /** Advisory lock key: imports share the staging tables, so only one may run at a time. */
    static final long IMPORT_LOCK = 0x4e75747269464443L;

    /** Imports every dataset found in each archive (zip or directory), then post-processes. */
    public List<FdcImportReport> importAll(List<Path> archives) {
        try (Connection lock = dataSource.getConnection()) {
            if (!tryLock(lock)) {
                throw new IllegalStateException("Another FDC import is running (advisory lock " + IMPORT_LOCK + ")");
            }
            try {
                List<FdcImportReport> reports = new ArrayList<>();
                for (Path archive : archives) {
                    reports.addAll(importArchive(archive));
                }
                postProcess();
                return reports;
            } finally {
                try (var statement = lock.prepareStatement("SELECT pg_advisory_unlock(?)")) {
                    statement.setLong(1, IMPORT_LOCK);
                    statement.execute();
                }
            }
        } catch (SQLException e) {
            throw new IllegalStateException("FDC import failed", e);
        }
    }

    private static boolean tryLock(Connection connection) throws SQLException {
        try (var statement = connection.prepareStatement("SELECT pg_try_advisory_lock(?)")) {
            statement.setLong(1, IMPORT_LOCK);
            try (var result = statement.executeQuery()) {
                return result.next() && result.getBoolean(1);
            }
        }
    }

    public List<FdcImportReport> importArchive(Path location) {
        try (FdcArchive archive = FdcArchive.open(location)) {
            List<FdcDataset> datasets = Arrays.stream(FdcDataset.values())
                    .filter(dataset -> archive.has(dataset.markerFile()))
                    .toList();
            if (datasets.isEmpty()) {
                throw new IllegalArgumentException(location + " is not an FDC CSV release (no "
                        + Arrays.stream(FdcDataset.values()).map(FdcDataset::markerFile).toList() + ")");
            }
            List<FdcImportReport> reports = new ArrayList<>();
            for (FdcDataset dataset : datasets) {
                FdcImportReport report = importDataset(archive, dataset);
                logger.info("Imported {}", report);
                reports.add(report);
            }
            return reports;
        } catch (IOException e) {
            throw new UncheckedIOException("FDC import of " + location + " failed", e);
        } catch (SQLException e) {
            throw new IllegalStateException("FDC import of " + location + " failed", e);
        }
    }

    public void postProcess() {
        int superseded = repository.linkFoundationOverrides();
        int pairs = pairBuilder.rebuild();
        int aliases = aliasSeedLoader.load();
        int brandWords = repository.rebuildBrandWords();
        int energyDense = repository.refreshEnergyDense();
        logger.info("Post-processing: energy_dense recomputed for {} foods", energyDense);
        repository.analyze();
        logger.info("Post-processing: {} SR Legacy foods superseded by Foundation, {} raw/cooked pairs, "
                + "{} seed aliases, {} brand words", superseded, pairs, aliases, brandWords);
    }

    private FdcImportReport importDataset(FdcArchive archive, FdcDataset dataset) throws IOException, SQLException {
        logger.info("Importing {} from {}", dataset, archive.location());
        long runId = repository.startRun(dataset, archive.location().toString());
        repository.truncateStaging();
        if (archive.has("food_nutrient_derivation.csv")) {
            repository.upsertDerivations(readDerivations(archive));
        }
        Map<String, Integer> nutrientIds = readNutrientIds(archive);
        Map<String, String> measureUnits = readMeasureUnits(archive);
        Map<Long, String> ndbNumbers = dataset == FdcDataset.SR_LEGACY || dataset == FdcDataset.FOUNDATION
                ? readNdbNumbers(archive, dataset.markerFile())
                : Map.of();

        Map<Long, BrandedRecord> branded = null;
        long duplicates = 0;
        if (dataset == FdcDataset.BRANDED) {
            BrandedDeduplicator deduplicator = readBranded(archive);
            duplicates = deduplicator.duplicatesDropped();
            branded = new HashMap<>();
            for (BrandedRecord record : deduplicator.winners()) {
                branded.put(record.fdcId(), record);
            }
            logger.info("Branded: {} records, {} GTINs after deduplication", deduplicator.offered(), branded.size());
        }

        Set<Long> fdcIds = new HashSet<>();
        long foods;
        long nutrients;
        long portions;
        try (Connection connection = dataSource.getConnection()) {
            foods = stageFoods(connection, archive, dataset, ndbNumbers, branded, fdcIds);
            nutrients = stageNutrients(connection, archive, nutrientIds, fdcIds);
            portions = dataset == FdcDataset.BRANDED ? 0 : stagePortions(connection, archive, measureUnits, fdcIds);
        }
        logger.info("{}: staged {} foods, {} nutrient values, {} portions", dataset, foods, nutrients, portions);

        FdcImportRepository.MergeResult merge = repository.merge(dataset);
        FdcImportReport report = new FdcImportReport(dataset, archive.location().toString(), foods, nutrients, portions,
                duplicates, merge.upserted(), (int) (foods - merge.upserted()), merge.deactivated());
        repository.finishRun(runId, report);
        return report;
    }

    private long stageFoods(Connection connection, FdcArchive archive, FdcDataset dataset, Map<Long, String> ndbNumbers,
                            Map<Long, BrandedRecord> branded, Set<Long> fdcIds) throws IOException, SQLException {
        try (CopyWriter copy = new CopyWriter(connection, "nutri_bot.stg_fdc_food",
                "fdc_id, data_type, description, state, cooking_method, ndb_number, brand, gtin, serving_size, "
                        + "serving_unit, household_text, basis_unit, modified_date, available_date, package_size");
             CSVParser parser = Csv.parse(archive.reader("food.csv"))) {
            for (CSVRecord row : parser) {
                if (!dataset.dataType().equals(Csv.text(row, "data_type"))) {
                    continue;
                }
                Long fdcId = Csv.longValue(row, "fdc_id");
                String description = Csv.text(row, "description");
                if (fdcId == null || description == null || fdcIds.contains(fdcId)) {
                    continue;
                }
                BrandedRecord brandedRecord = null;
                if (branded != null) {
                    brandedRecord = branded.get(fdcId);
                    if (brandedRecord == null) {
                        continue;
                    }
                }
                FoodStateParser.Parsed parsed = brandedRecord != null
                        ? new FoodStateParser.Parsed(com.nutritrack.bot.food.model.PrepState.AS_SOLD, null)
                        : FoodStateParser.parse(description);
                fdcIds.add(fdcId);
                copy.row(fdcId, dataset.dataType(), description, parsed.state().dbValue(), parsed.method(),
                        ndbNumbers.get(fdcId),
                        brandedRecord == null ? null : brandedRecord.brand(),
                        brandedRecord == null ? null : brandedRecord.gtin(),
                        brandedRecord == null ? null : brandedRecord.servingSize(),
                        brandedRecord == null ? null : brandedRecord.servingUnit(),
                        brandedRecord == null ? null : brandedRecord.householdText(),
                        brandedRecord == null ? "g" : brandedRecord.basisUnit(),
                        brandedRecord == null ? null : brandedRecord.modifiedDate(),
                        brandedRecord == null ? null : brandedRecord.availableDate(),
                        brandedRecord == null ? null : brandedRecord.packageSize());
            }
            return copy.finish();
        }
    }

    private long stageNutrients(Connection connection, FdcArchive archive, Map<String, Integer> nutrientIds,
                                Set<Long> fdcIds) throws IOException, SQLException {
        try (CopyWriter copy = new CopyWriter(connection, "nutri_bot.stg_fdc_nutrient",
                "fdc_id, nutrient_id, amount, derivation_id");
             CSVParser parser = Csv.parse(archive.reader("food_nutrient.csv"))) {
            for (CSVRecord row : parser) {
                Integer nutrientId = nutrientIds.get(Csv.text(row, "nutrient_id"));
                if (nutrientId == null) {
                    continue;
                }
                Long fdcId = Csv.longValue(row, "fdc_id");
                if (fdcId == null || !fdcIds.contains(fdcId)) {
                    continue;
                }
                BigDecimal amount = Csv.decimal(row, "amount");
                if (amount == null) {
                    continue; // missing stays missing (NULL), never 0
                }
                copy.row(fdcId, nutrientId, amount.toPlainString(), Csv.intValue(row, "derivation_id"));
            }
            return copy.finish();
        }
    }

    private long stagePortions(Connection connection, FdcArchive archive, Map<String, String> measureUnits,
                               Set<Long> fdcIds) throws IOException, SQLException {
        if (!archive.has("food_portion.csv")) {
            return 0;
        }
        try (CopyWriter copy = new CopyWriter(connection, "nutri_bot.stg_fdc_portion",
                "source_portion_id, fdc_id, seq, description, gram_weight");
             CSVParser parser = Csv.parse(archive.reader("food_portion.csv"))) {
            for (CSVRecord row : parser) {
                Long fdcId = Csv.longValue(row, "fdc_id");
                if (fdcId == null || !fdcIds.contains(fdcId)) {
                    continue;
                }
                BigDecimal grams = Csv.decimal(row, "gram_weight");
                String description = PortionDescriptions.describe(Csv.text(row, "amount"),
                        measureUnits.get(Csv.text(row, "measure_unit_id")),
                        Csv.text(row, "portion_description"), Csv.text(row, "modifier"));
                if (grams == null || grams.signum() <= 0 || description == null) {
                    continue;
                }
                copy.row(Csv.longValue(row, "id"), fdcId, Csv.intValue(row, "seq_num"), description,
                        grams.toPlainString());
            }
            return copy.finish();
        }
    }

    private BrandedDeduplicator readBranded(FdcArchive archive) throws IOException {
        BrandedDeduplicator deduplicator = new BrandedDeduplicator();
        try (CSVParser parser = Csv.parse(archive.reader("branded_food.csv"))) {
            for (CSVRecord row : parser) {
                Long fdcId = Csv.longValue(row, "fdc_id");
                String gtin = Gtin.normalize(Csv.text(row, "gtin_upc")).orElse(null);
                if (fdcId == null || gtin == null) {
                    continue;
                }
                String brand = Csv.text(row, "brand_name");
                if (brand == null) {
                    brand = Csv.text(row, "brand_owner");
                }
                BigDecimal servingSize = Csv.decimal(row, "serving_size");
                deduplicator.offer(new BrandedRecord(fdcId, gtin, brand,
                        servingSize == null ? null : servingSize.doubleValue(),
                        BrandedRecord.normalizeUnit(Csv.text(row, "serving_size_unit")),
                        Csv.text(row, "household_serving_fulltext"),
                        Csv.date(row, "modified_date"),
                        Csv.date(row, "available_date"),
                        Csv.date(row, "discontinued_date"),
                        Csv.text(row, "package_weight")));
            }
        }
        return deduplicator;
    }

    /**
     * Maps the values found in food_nutrient.nutrient_id to canonical nutrient ids. Most releases use
     * {@code nutrient.id}; FNDDS uses the legacy {@code nutrient_nbr} (e.g. 208 for energy) instead,
     * so both are accepted. Only the nutrients of {@link FdcNutrient} are kept.
     */
    static Map<String, Integer> nutrientIdMapping(List<String[]> nutrientRows) {
        Map<String, Integer> mapping = new HashMap<>();
        Set<String> allIds = new HashSet<>();
        nutrientRows.forEach(row -> allIds.add(row[0]));
        for (String[] row : nutrientRows) {
            Integer id = parseInt(row[0]);
            if (id == null || FdcNutrient.byId(id).isEmpty()) {
                continue;
            }
            mapping.put(row[0], id);
            String nbr = row[1];
            if (nbr != null && !nbr.isBlank() && !allIds.contains(nbr)) {
                mapping.put(stripDecimal(nbr), id);
            }
        }
        return mapping;
    }

    private Map<String, Integer> readNutrientIds(FdcArchive archive) throws IOException {
        List<String[]> rows = new ArrayList<>();
        if (archive.has("nutrient.csv")) {
            try (CSVParser parser = Csv.parse(archive.reader("nutrient.csv"))) {
                for (CSVRecord row : parser) {
                    rows.add(new String[]{Csv.text(row, "id"), Csv.text(row, "nutrient_nbr")});
                }
            }
        } else {
            for (FdcNutrient nutrient : FdcNutrient.values()) {
                rows.add(new String[]{String.valueOf(nutrient.id()), nutrient.nutrientNbr()});
            }
        }
        return nutrientIdMapping(rows);
    }

    private Map<String, String> readMeasureUnits(FdcArchive archive) throws IOException {
        Map<String, String> units = new HashMap<>();
        if (archive.has("measure_unit.csv")) {
            try (CSVParser parser = Csv.parse(archive.reader("measure_unit.csv"))) {
                for (CSVRecord row : parser) {
                    units.put(Csv.text(row, "id"), Csv.text(row, "name"));
                }
            }
        }
        return units;
    }

    private Map<Long, String> readNdbNumbers(FdcArchive archive, String file) throws IOException {
        Map<Long, String> ndb = new HashMap<>();
        try (CSVParser parser = Csv.parse(archive.reader(file))) {
            for (CSVRecord row : parser) {
                Long fdcId = Csv.longValue(row, "fdc_id");
                String number = Csv.text(row, "NDB_number");
                if (fdcId != null && number != null) {
                    ndb.put(fdcId, number);
                }
            }
        }
        return ndb;
    }

    private List<FdcImportRepository.Derivation> readDerivations(FdcArchive archive) throws IOException {
        List<FdcImportRepository.Derivation> derivations = new ArrayList<>();
        try (CSVParser parser = Csv.parse(archive.reader("food_nutrient_derivation.csv"))) {
            for (CSVRecord row : parser) {
                Integer id = Csv.intValue(row, "id");
                String code = Csv.text(row, "code");
                if (id != null && code != null) {
                    derivations.add(new FdcImportRepository.Derivation(id, code, Csv.text(row, "description")));
                }
            }
        }
        return derivations;
    }

    private static Integer parseInt(String value) {
        try {
            return value == null ? null : Integer.parseInt(value);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static String stripDecimal(String nbr) {
        return nbr.endsWith(".0") ? nbr.substring(0, nbr.length() - 2) : nbr;
    }
}
