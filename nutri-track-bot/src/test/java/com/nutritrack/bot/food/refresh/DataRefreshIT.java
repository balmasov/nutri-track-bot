package com.nutritrack.bot.food.refresh;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.nutritrack.bot.appapi.AppTables;
import com.nutritrack.bot.appapi.AppApiProperties;
import com.nutritrack.bot.appapi.packs.BuiltPack;
import com.nutritrack.bot.appapi.packs.PackBuilder;
import com.nutritrack.bot.appapi.packs.PackManifest;
import com.nutritrack.bot.appapi.packs.PackName;
import com.nutritrack.bot.appapi.packs.PackService;
import com.nutritrack.bot.appapi.packs.PackStore;
import com.nutritrack.bot.appapi.packs.PackVerifier;
import com.nutritrack.bot.support.FdcFixtures;
import com.nutritrack.bot.support.TestTelegramConfig;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.api.TestMethodOrder;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.sqlite.SQLiteDataSource;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Clock;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.UnaryOperator;
import java.util.stream.Stream;
import java.util.zip.GZIPInputStream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * App stage 2, S2-01 parts B and C: the data refresh end to end on real PostgreSQL. A local web server
 * plays the FDC site (the download page and the release zips, built from the FDC fixtures); the Open
 * Food Facts dump is a small local JSONL file. The tests are one story, in order:
 * first run → three packs; nothing changed → no-op; a new Branded release → only what changed is
 * republished; a product leaves a release → {@code active = 0}; a broken release → the run fails and
 * nothing changes; the page is down → the configured sources, never going back to an older release;
 * a pack that fails verification is not published.
 */
@Testcontainers
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
@SpringBootTest(properties = {"bot.mode=none", "off.live.enabled=false"})
@Import(TestTelegramConfig.class)
class DataRefreshIT {

    private static final String SR = "FoodData_Central_sr_legacy_food_csv_2018-04.zip";
    private static final String FNDDS = "FoodData_Central_survey_food_csv_2024-10-31.zip";
    private static final String FOUNDATION = "FoodData_Central_foundation_food_csv_2026-10-29.zip";
    private static final String BRANDED = "FoodData_Central_branded_food_csv_2026-10-29.zip";
    private static final String BRANDED_NEW_SERVING = "FoodData_Central_branded_food_csv_2027-04-29.zip";
    private static final String BRANDED_WITHOUT_YOGURT = "FoodData_Central_branded_food_csv_2027-10-28.zip";
    private static final String FOUNDATION_BROKEN = "FoodData_Central_foundation_food_csv_2027-04-29.zip";
    private static final String FOUNDATION_NEGATIVE_CARBS = "FoodData_Central_foundation_food_csv_2027-10-28.zip";
    private static final String FOUNDATION_TRUNCATED = "FoodData_Central_foundation_food_csv_2028-04-27.zip";
    private static final String FOUNDATION_RETRIED = "FoodData_Central_foundation_food_csv_2028-10-26.zip";
    /** The Foundation chicken breast ({@code fdc_id} 2646170): its "carbohydrate, by difference" row. */
    private static final String CHICKEN_CARBS_ROW = "\"33295326\",\"2646170\",\"1005\",\"0\",";
    private static final String GENERIC_SOURCES = "('fdc_foundation', 'fdc_sr_legacy', 'fdc_fndds')";
    private static final ObjectMapper JSON = new ObjectMapper();

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine");

    private static final FdcSite site = new FdcSite();
    private static Path work;

    @DynamicPropertySource
    static void sources(DynamicPropertyRegistry registry) throws Exception {
        work = Files.createTempDirectory("data-refresh-it");
        Path fixtures = Path.of(FdcFixtures.class.getResource("/fdc").toURI());
        site.publish(SR, zip(fixtures.resolve("sr_legacy"), lines -> lines));
        site.publish(FNDDS, zip(fixtures.resolve("fndds"), lines -> lines));
        site.publish(FOUNDATION, zip(fixtures.resolve("foundation"), lines -> lines));
        site.publish(BRANDED, zip(fixtures.resolve("branded"), lines -> lines));

        Path dump = work.resolve("openfoodfacts-products.jsonl");
        Files.writeString(dump, """
                {"code":"0000105000042","product_name":"Herbal tea, peppermint","brands":"Lagg's","countries_tags":["en:united-states"],"serving_size":"1 bag (2 g)","serving_quantity":2,"last_modified_t":1700000000,"nutriments":{"energy-kcal_100g":12,"proteins_100g":0,"fat_100g":0.5,"carbohydrates_100g":1.47}}
                {"code":"0070000000031","product_name":"Test oat bites","brands":"Acme","countries_tags":["en:united-states","en:canada"],"product_quantity":"300","product_quantity_unit":"g","nutriments":{"energy-kcal_100g":400,"proteins_100g":10,"fat_100g":15,"carbohydrates_100g":60}}
                {"code":"4006040002005","product_name":"Roggenbrot","countries_tags":["en:germany"],"nutriments":{"energy-kcal_100g":200}}
                {"code":"0000105000059","product_name":"No energy on the label","countries_tags":["en:united-states"],"nutriments":{}}
                """);

        registry.add("app-api.packs.dir", () -> work.resolve("packs").toString());
        registry.add("fdc.import.cache-dir", () -> work.resolve("cache").toString());
        registry.add("off.dump-url", dump::toString);
        registry.add("data-refresh.fdc-discovery-url", () -> site.base() + "/download-datasets/");
        // What the operator configured long ago: used when the page is down. Its Branded release is the old one.
        registry.add("fdc.import.sources", () -> String.join(",", site.url(SR), site.url(FNDDS), site.url(FOUNDATION),
                site.url(BRANDED)));
    }

    @AfterAll
    void stopSite() {
        site.stop();
    }

    @Autowired
    private DataRefreshService refresh;
    @Autowired
    private DataRefreshEndpoint endpoint;
    @Autowired
    private PackStore store;
    @Autowired
    private PackBuilder builder;
    @Autowired
    private PackService packs;
    @Autowired
    private Clock clock;
    @Autowired
    private TransactionTemplate transactions;
    @Autowired
    private AppApiProperties appApi;
    @Autowired
    private JdbcTemplate jdbc;

    // ---- 1 ------------------------------------------------------------------------------------------

    @Test
    @Order(1)
    void firstRunImportsEverythingAndPublishesThreePacks() throws Exception {
        DataRefreshService.Report report = refresh.run(DataRefreshService.Trigger.MANUAL).orElseThrow();

        assertThat(report.error()).isNull();
        assertThat(report.status()).isEqualTo("success");
        assertThat(report.datasets()).extracting(DatasetResult::dataset, DatasetResult::outcome).containsExactly(
                org.assertj.core.groups.Tuple.tuple("fdc_sr_legacy", DatasetResult.Outcome.IMPORTED),
                org.assertj.core.groups.Tuple.tuple("fdc_fndds", DatasetResult.Outcome.IMPORTED),
                org.assertj.core.groups.Tuple.tuple("fdc_foundation", DatasetResult.Outcome.IMPORTED),
                org.assertj.core.groups.Tuple.tuple("fdc_branded", DatasetResult.Outcome.IMPORTED),
                org.assertj.core.groups.Tuple.tuple("off", DatasetResult.Outcome.IMPORTED));
        DatasetResult branded = dataset(report, "fdc_branded");
        assertThat(branded.source().fileName()).isEqualTo(BRANDED);
        assertThat(branded.source().etag()).isEqualTo(site.etag(BRANDED));
        assertThat(branded.rowsNew()).isEqualTo(2); // six label records, two products after GTIN deduplication
        assertThat(branded.rowsUpdated()).isZero();
        assertThat(branded.rowsDeactivated()).isZero();
        DatasetResult off = dataset(report, "off");
        assertThat(off.rowsNew()).isEqualTo(2); // the two US products with energy; the German one and the empty one are not kept
        assertThat(off.source().etag()).isNull();
        assertThat(off.source().size()).isPositive();

        assertThat(report.packs()).extracting(PackService.Published::name).containsExactly("generic", "branded", "off_us");
        assertThat(report.packs()).allSatisfy(pack -> assertThat(pack.version()).matches("\\d{4}-\\d{2}-\\d{2}\\.1"));

        // the run is on record
        Map<String, Object> run = jdbc.queryForMap("SELECT * FROM nutri_bot.data_refresh_run WHERE id = ?", report.runId());
        assertThat(run.get("triggered_by")).isEqualTo("manual");
        assertThat(run.get("status")).isEqualTo("success");
        assertThat(run.get("finished_at")).isNotNull();
        assertThat(run.get("error")).isNull();
        assertThat(JSON.readTree(run.get("packs").toString())).hasSize(3);
        assertThat(jdbc.queryForObject("""
                SELECT count(*) FROM nutri_bot.data_refresh_dataset
                WHERE run_id = ? AND outcome = 'imported' AND rows_new > 0 AND source_file <> ''""", Integer.class,
                report.runId())).isEqualTo(5);

        // ---- generic ----
        PackManifest manifest = store.manifest();
        assertThat(manifest.packs()).extracting(PackManifest.Entry::name).containsExactly("generic", "branded", "off_us");
        try (Pack generic = open(PackName.GENERIC)) {
            assertThat(generic.tables()).containsExactlyInAnyOrder("food", "food_portion", "food_barcode", "branded_serving",
                    "food_alias", "raw_cooked_pair", "brand_word", "off_product", "pack_meta");
            for (AppTables.Table table : AppTables.ALL) {
                assertThat(generic.columns(table.name())).as(table.name()).containsExactlyElementsOf(table.columnNames());
            }
            // the same foods with the same ids and values as on the server (and so as in the API)
            List<Map<String, Object>> serverFoods = jdbc.queryForList("""
                    SELECT id, source, source_ref, name_en, kcal_100g::float8 AS kcal_100g, active::int AS active,
                           is_generic::int AS is_generic, superseded_by
                    FROM nutri_bot.food WHERE source IN %s ORDER BY id""".formatted(GENERIC_SOURCES));
            List<Map<String, Object>> packFoods = generic.rows("""
                    SELECT id, source, source_ref, name_en, kcal_100g, active, is_generic, superseded_by FROM food ORDER BY id""");
            assertThat(packFoods).hasSameSizeAs(serverFoods).isNotEmpty();
            for (int i = 0; i < serverFoods.size(); i++) {
                assertThat(normalize(packFoods.get(i))).isEqualTo(normalize(serverFoods.get(i)));
            }
            long dryBuckwheat = foodId("fdc_sr_legacy", "170685");
            long cookedBuckwheat = foodId("fdc_sr_legacy", "170686");
            assertThat(generic.rows("SELECT search_name FROM food WHERE id = " + dryBuckwheat).get(0).get("search_name"))
                    .isEqualTo("buckwheat groats roasted dry");
            assertThat(generic.count("food WHERE source = 'fdc_branded'")).isZero();
            assertThat(generic.count("food_portion")).isEqualTo(serverCount("""
                    nutri_bot.food_portion p JOIN nutri_bot.food f ON f.id = p.food_id WHERE f.source IN %s""".formatted(GENERIC_SOURCES)));
            assertThat(generic.count("food_portion WHERE food_id = " + dryBuckwheat + " AND gram_weight = 164")).isEqualTo(1);
            assertThat(generic.count("food_alias WHERE lang = 'ru' AND alias = 'гречка' AND food_id = " + dryBuckwheat)).isEqualTo(1);
            assertThat(generic.count("raw_cooked_pair WHERE raw_food_id = " + dryBuckwheat + " AND cooked_food_id = " + cookedBuckwheat))
                    .isEqualTo(1);
            assertThat(generic.count("brand_word")).isEqualTo(serverCount("nutri_bot.brand_word")).isPositive();
            // a Foundation food replaces an SR Legacy food: the link points inside the pack
            assertThat(generic.count("food WHERE superseded_by IS NOT NULL"))
                    .isEqualTo(serverCount("nutri_bot.food WHERE superseded_by IS NOT NULL")).isPositive();
            assertThat(generic.count("food_barcode") + generic.count("branded_serving") + generic.count("off_product")).isZero();

            Map<String, Object> meta = generic.rows("SELECT * FROM pack_meta").get(0);
            PackManifest.Entry entry = manifest.current(PackName.GENERIC).orElseThrow();
            assertThat(meta.get("name")).isEqualTo("generic");
            assertThat(meta.get("version")).isEqualTo(entry.version());
            assertThat(((Number) meta.get("built_at")).longValue()).isEqualTo(entry.builtAt().toEpochMilli());
            assertThat(meta.get("licence")).isEqualTo("CC0-1.0");
            assertThat(meta.get("attribution").toString()).contains("FoodData Central");
            assertThat(((Number) meta.get("min_app_schema_version")).intValue()).isEqualTo(1);
            JsonNode releases = JSON.readTree(meta.get("source_releases").toString());
            assertThat(releases.get("fdc_sr_legacy").asText()).isEqualTo(SR);
            assertThat(releases.get("fdc_fndds").asText()).isEqualTo(FNDDS);
            assertThat(releases.get("fdc_foundation").asText()).isEqualTo(FOUNDATION);
            assertThat(entry.sourceReleases()).containsOnlyKeys("fdc_sr_legacy", "fdc_fndds", "fdc_foundation");
            JsonNode counts = JSON.readTree(meta.get("row_counts").toString());
            assertThat(counts.get("food").asLong()).isEqualTo(generic.count("food")).isEqualTo(entry.rowCounts().get("food"));
            assertThat(counts.get("food_alias").asLong()).isEqualTo(generic.count("food_alias"));

            // the manifest describes the file
            Path file = store.file("generic", entry.version());
            assertThat(entry.size()).isEqualTo(Files.size(file));
            assertThat(entry.sha256()).isEqualTo(PackBuilder.sha256(file));
            assertThat(entry.uncompressedSize()).isEqualTo(Files.size(generic.file));
            assertThat(entry.minAppSchemaVersion()).isEqualTo(1);
        }

        // ---- branded ----
        try (Pack brandedPack = open(PackName.BRANDED)) {
            long raisins = jdbc.queryForObject("SELECT food_id FROM nutri_bot.food_barcode WHERE gtin = '41143051603'", Long.class);
            assertThat(brandedPack.count("food")).isEqualTo(2).isEqualTo(serverCount("nutri_bot.food WHERE source = 'fdc_branded'"));
            assertThat(brandedPack.count("food WHERE source <> 'fdc_branded'")).isZero();
            // as a long: a food's id no longer fits an int (FoodIdRange.FDC_ID_BASE)
            assertThat(((Number) brandedPack.rows("SELECT food_id FROM food_barcode WHERE gtin = '41143051603'").get(0)
                    .get("food_id")).longValue()).isEqualTo(raisins);
            Map<String, Object> serving = brandedPack.rows("SELECT * FROM branded_serving WHERE food_id = " + raisins).get(0);
            assertThat(((Number) serving.get("serving_size")).doubleValue()).isEqualTo(40.0);
            assertThat(serving.get("serving_unit")).isEqualTo("g");
            assertThat(brandedPack.count("food WHERE active = 1")).isEqualTo(2);
            assertThat(brandedPack.count("off_product") + brandedPack.count("brand_word") + brandedPack.count("raw_cooked_pair")).isZero();
            assertThat(brandedPack.rows("SELECT source_releases FROM pack_meta").get(0).get("source_releases").toString())
                    .contains(BRANDED);
        }

        // ---- off_us: ODbL, a file of its own ----
        try (Pack offPack = open(PackName.OFF_US)) {
            assertThat(offPack.count("off_product")).isEqualTo(2).isEqualTo(serverCount("nutri_bot.off_product"));
            Map<String, Object> oat = offPack.rows("SELECT * FROM off_product WHERE code = '70000000031'").get(0);
            assertThat(((Number) oat.get("kcal_100g")).doubleValue()).isEqualTo(400.0);
            assertThat(oat.get("fiber_100g")).isNull(); // unknown stays NULL
            assertThat(oat.get("origin")).isEqualTo("dump");
            assertThat(((Number) oat.get("package_quantity")).doubleValue()).isEqualTo(300.0);
            assertThat(((Number) oat.get("fetched_at")).longValue()).isGreaterThan(1_700_000_000_000L);
            assertThat(offPack.count("food")).isZero();
            Map<String, Object> meta = offPack.rows("SELECT * FROM pack_meta").get(0);
            assertThat(meta.get("licence")).isEqualTo("ODbL-1.0");
            assertThat(meta.get("licence_url")).isEqualTo("https://opendatacommons.org/licenses/odbl/1-0/");
            assertThat(meta.get("licence_notice").toString()).contains("Open Database License");
            assertThat(meta.get("attribution").toString()).contains("Open Food Facts");
            assertThat(meta.get("source_releases").toString()).contains("openfoodfacts-products.jsonl");
        }
        PackManifest.Entry offEntry = manifest.current(PackName.OFF_US).orElseThrow();
        assertThat(offEntry.licence()).isEqualTo("ODbL-1.0");
        assertThat(offEntry.licenceNotice()).contains("Open Database License");
        assertThat(offEntry.attribution()).contains("Open Food Facts");
    }

    // ---- 2 ------------------------------------------------------------------------------------------

    @Test
    @Order(2)
    void aSecondRunWithUnchangedSourcesChangesNothing() throws Exception {
        byte[] manifestBefore = Files.readAllBytes(work.resolve("packs").resolve("manifest.json"));
        long importsBefore = serverCount("nutri_bot.food_import_run");
        String foodsBefore = foodsState();
        int downloadsBefore = site.downloads();

        DataRefreshService.Report report = refresh.run(DataRefreshService.Trigger.SCHEDULE).orElseThrow();

        assertThat(report.status()).isEqualTo("unchanged");
        assertThat(report.error()).isNull();
        assertThat(report.packs()).isEmpty();
        assertThat(report.datasets()).hasSize(5).allSatisfy(result ->
                assertThat(result.outcome()).as(result.dataset()).isEqualTo(DatasetResult.Outcome.UNCHANGED));
        assertThat(Files.readAllBytes(work.resolve("packs").resolve("manifest.json"))).isEqualTo(manifestBefore);
        assertThat(serverCount("nutri_bot.food_import_run")).isEqualTo(importsBefore);
        assertThat(foodsState()).isEqualTo(foodsBefore);
        assertThat(site.downloads()).as("the sources were only asked (HEAD), nothing was downloaded").isEqualTo(downloadsBefore);
        assertThat(jdbc.queryForObject("SELECT status FROM nutri_bot.data_refresh_run WHERE id = ?", String.class, report.runId()))
                .isEqualTo("unchanged");
        assertThat(jdbc.queryForObject("SELECT triggered_by FROM nutri_bot.data_refresh_run WHERE id = ?", String.class,
                report.runId())).isEqualTo("schedule");
    }

    // ---- 3 ------------------------------------------------------------------------------------------

    @Test
    @Order(3)
    void aNewBrandedReleaseRepublishesOnlyTheBrandedPack() throws Exception {
        Path fixtures = Path.of(FdcFixtures.class.getResource("/fdc").toURI());
        // the label serving of the raisins changes from 40 g to 45 g; nothing else
        site.publish(BRANDED_NEW_SERVING, zip(fixtures.resolve("branded"), DataRefreshIT::servingOf45Grams));
        PackManifest before = store.manifest();

        DataRefreshService.Report report = refresh.run(DataRefreshService.Trigger.MANUAL).orElseThrow();

        assertThat(report.error()).isNull();
        assertThat(report.status()).isEqualTo("success");
        assertThat(dataset(report, "fdc_branded").outcome()).isEqualTo(DatasetResult.Outcome.IMPORTED);
        assertThat(dataset(report, "fdc_branded").source().fileName()).isEqualTo(BRANDED_NEW_SERVING);
        assertThat(dataset(report, "fdc_branded").rowsNew()).isZero();
        assertThat(dataset(report, "fdc_branded").rowsUpdated()).isEqualTo(2);
        for (String unchanged : List.of("fdc_sr_legacy", "fdc_fndds", "fdc_foundation", "off")) {
            assertThat(dataset(report, unchanged).outcome()).as(unchanged).isEqualTo(DatasetResult.Outcome.UNCHANGED);
        }

        // generic was rebuilt (an FDC import post-processes every food) but holds the same data: no new version
        assertThat(report.packs()).extracting(PackService.Published::name).containsExactly("branded");
        PackManifest manifest = store.manifest();
        assertThat(manifest.current(PackName.GENERIC).orElseThrow().version()).isEqualTo(version(before, PackName.GENERIC));
        assertThat(manifest.current(PackName.GENERIC).orElseThrow().sha256())
                .isEqualTo(before.current(PackName.GENERIC).orElseThrow().sha256());
        assertThat(manifest.current(PackName.OFF_US).orElseThrow().version()).isEqualTo(version(before, PackName.OFF_US));
        String brandedVersion = manifest.current(PackName.BRANDED).orElseThrow().version();
        assertThat(brandedVersion).endsWith(".2");
        assertThat(manifest.current(PackName.BRANDED).orElseThrow().sourceReleases()).containsEntry("fdc_branded", BRANDED_NEW_SERVING);
        // the previous version stays downloadable
        assertThat(manifest.retained()).extracting(PackManifest.Entry::name, PackManifest.Entry::version)
                .containsExactly(org.assertj.core.groups.Tuple.tuple("branded", version(before, PackName.BRANDED)));
        assertThat(store.file("branded", version(before, PackName.BRANDED))).exists();

        try (Pack branded = open(PackName.BRANDED)) {
            long raisins = jdbc.queryForObject("SELECT food_id FROM nutri_bot.food_barcode WHERE gtin = '41143051603'", Long.class);
            assertThat(((Number) branded.rows("SELECT serving_size FROM branded_serving WHERE food_id = " + raisins).get(0)
                    .get("serving_size")).doubleValue()).isEqualTo(45.0);
            assertThat(branded.rows("SELECT version FROM pack_meta").get(0).get("version")).isEqualTo(brandedVersion);
        }
        // the download of the release before is not kept
        assertThat(work.resolve("cache").resolve(BRANDED_NEW_SERVING)).exists();
        assertThat(work.resolve("cache").resolve(BRANDED)).doesNotExist();
        assertThat(work.resolve("cache").resolve(FOUNDATION)).exists();
    }

    // ---- 4 ------------------------------------------------------------------------------------------

    @Test
    @Order(4)
    void aProductThatLeftTheReleaseStaysInThePackAsInactive() throws Exception {
        Path fixtures = Path.of(FdcFixtures.class.getResource("/fdc").toURI());
        site.publish(BRANDED_WITHOUT_YOGURT, zip(fixtures.resolve("branded"), lines -> withoutYogurt(servingOf45Grams(lines))));
        long yogurt = jdbc.queryForObject("SELECT id FROM nutri_bot.food WHERE source = 'fdc_branded' AND name_en ILIKE '%yogurt%'",
                Long.class);
        List<String> brandWordsBefore = jdbc.queryForList("SELECT word FROM nutri_bot.brand_word ORDER BY word", String.class);
        PackManifest before = store.manifest();

        DataRefreshService.Report report = refresh.run(DataRefreshService.Trigger.MANUAL).orElseThrow();

        assertThat(report.error()).isNull();
        assertThat(dataset(report, "fdc_branded").rowsDeactivated()).isEqualTo(1);
        assertThat(dataset(report, "fdc_branded").rowsNew()).isZero();
        // deactivated, never deleted
        assertThat(jdbc.queryForObject("SELECT active FROM nutri_bot.food WHERE id = ?", Boolean.class, yogurt)).isFalse();

        PackManifest manifest = store.manifest();
        assertThat(manifest.current(PackName.BRANDED).orElseThrow().version()).endsWith(".3");
        try (Pack branded = open(PackName.BRANDED)) {
            assertThat(branded.count("food")).isEqualTo(2);
            assertThat(branded.rows("SELECT active FROM food WHERE id = " + yogurt).get(0).get("active")).isEqualTo(0);
            assertThat(branded.count("food WHERE active = 1")).isEqualTo(1);
        }
        // only the last two versions of a pack are kept
        assertThat(manifest.retained().stream().filter(entry -> entry.name().equals("branded")))
                .extracting(PackManifest.Entry::version).containsExactly(version(before, PackName.BRANDED));
        try (Stream<Path> files = Files.list(work.resolve("packs").resolve("branded"))) {
            assertThat(files.map(path -> path.getFileName().toString())).containsExactlyInAnyOrder(
                    version(before, PackName.BRANDED) + ".sqlite.gz", manifest.current(PackName.BRANDED).orElseThrow().version() + ".sqlite.gz");
        }

        // The brand words belong to the generic pack: it gets a new version exactly when they changed.
        List<String> brandWordsAfter = jdbc.queryForList("SELECT word FROM nutri_bot.brand_word ORDER BY word", String.class);
        boolean genericRepublished = !manifest.current(PackName.GENERIC).orElseThrow().version().equals(version(before, PackName.GENERIC));
        assertThat(genericRepublished).isEqualTo(!brandWordsAfter.equals(brandWordsBefore));
        assertThat(report.packs()).extracting(PackService.Published::name).contains("branded").doesNotContain("off_us");
        assertThat(manifest.current(PackName.OFF_US).orElseThrow().version()).isEqualTo(version(before, PackName.OFF_US));
    }

    // ---- 5 ------------------------------------------------------------------------------------------

    @Test
    @Order(5)
    void aBrokenReleaseFailsTheRunAndLeavesDataAndPacksUntouched() throws Exception {
        site.publish(FOUNDATION_BROKEN, "this is not a zip file".getBytes(StandardCharsets.UTF_8));
        byte[] manifestBefore = Files.readAllBytes(work.resolve("packs").resolve("manifest.json"));
        String foodsBefore = foodsState();
        long importsBefore = serverCount("nutri_bot.food_import_run");

        DataRefreshService.Report report = refresh.run(DataRefreshService.Trigger.SCHEDULE).orElseThrow();

        assertThat(report.failed()).isTrue();
        assertThat(report.status()).isEqualTo("failed");
        assertThat(report.error()).contains(FOUNDATION_BROKEN);
        assertThat(report.packs()).isEmpty();
        assertThat(dataset(report, "fdc_foundation").outcome()).isEqualTo(DatasetResult.Outcome.FAILED);
        assertThat(dataset(report, "fdc_foundation").note()).isNotBlank();
        // the run stopped: Open Food Facts was not started
        assertThat(report.datasets()).extracting(DatasetResult::dataset).doesNotContain("off");

        assertThat(foodsState()).isEqualTo(foodsBefore);
        assertThat(serverCount("nutri_bot.food_import_run")).isEqualTo(importsBefore);
        assertThat(Files.readAllBytes(work.resolve("packs").resolve("manifest.json"))).isEqualTo(manifestBefore);
        // the broken download is not kept for the next run
        assertThat(work.resolve("cache").resolve(FOUNDATION_BROKEN)).doesNotExist();

        Map<String, Object> run = jdbc.queryForMap("SELECT * FROM nutri_bot.data_refresh_run WHERE id = ?", report.runId());
        assertThat(run.get("status")).isEqualTo("failed");
        assertThat(run.get("error").toString()).contains(FOUNDATION_BROKEN);
        assertThat(run.get("finished_at")).isNotNull();
        // what the operator sees
        @SuppressWarnings("unchecked")
        Map<String, Object> lastRun = (Map<String, Object>) endpoint.status().get("lastRun");
        assertThat(lastRun.get("status")).isEqualTo("failed");
        assertThat(lastRun.get("error").toString()).contains(FOUNDATION_BROKEN);
        assertThat((List<?>) lastRun.get("datasets")).isNotEmpty();
        assertThat((List<?>) endpoint.status().get("packs")).hasSize(3);

        // the failed file is not remembered as loaded: once the site is fixed, the next run is clean
        site.withdraw(FOUNDATION_BROKEN);
        DataRefreshService.Report next = refresh.run(DataRefreshService.Trigger.SCHEDULE).orElseThrow();
        assertThat(next.status()).isEqualTo("unchanged");
        assertThat(dataset(next, "fdc_foundation").source().fileName()).isEqualTo(FOUNDATION);
    }

    // ---- 6 ------------------------------------------------------------------------------------------

    @Test
    @Order(6)
    void whenTheDownloadPageIsDownTheConfiguredSourcesAreUsedWithoutGoingBack() {
        site.pageDown = true;
        try {
            String foodsBefore = foodsState();

            DataRefreshService.Report report = refresh.run(DataRefreshService.Trigger.SCHEDULE).orElseThrow();

            assertThat(report.error()).isNull();
            assertThat(report.status()).isEqualTo("unchanged");
            assertThat(report.datasets()).extracting(DatasetResult::dataset)
                    .containsExactly("fdc_sr_legacy", "fdc_fndds", "fdc_foundation", "fdc_branded", "off");
            assertThat(report.datasets()).allSatisfy(result ->
                    assertThat(result.outcome()).as(result.dataset()).isEqualTo(DatasetResult.Outcome.UNCHANGED));
            // FDC_IMPORT_SOURCES still names the first Branded release: the newer one that is loaded stays
            DatasetResult branded = dataset(report, "fdc_branded");
            assertThat(branded.note()).contains("older");
            assertThat(branded.source().fileName()).isEqualTo(BRANDED_WITHOUT_YOGURT);
            assertThat(foodsState()).isEqualTo(foodsBefore);
        } finally {
            site.pageDown = false;
        }
    }

    // ---- 7 ------------------------------------------------------------------------------------------

    @Test
    @Order(7)
    void aPackThatFailsVerificationIsNotPublished() throws Exception {
        PackVerifier rejecting = new PackVerifier() {
            @Override
            public void verify(BuiltPack pack) {
                throw new PackVerificationException(pack, "simulated damage");
            }
        };
        PackService broken = new PackService(jdbc, builder, rejecting, store, clock);
        jdbc.update("""
                INSERT INTO nutri_bot.off_product (code, product_name, kcal_100g, origin)
                VALUES ('5449000000996', 'Cola', 42, 'api')""");
        byte[] manifestBefore = Files.readAllBytes(work.resolve("packs").resolve("manifest.json"));
        List<String> filesBefore = packFiles();

        assertThatThrownBy(() -> broken.rebuild(Set.of(), Map.of()))
                .isInstanceOf(PackVerifier.PackVerificationException.class).hasMessageContaining("off_us");

        assertThat(Files.readAllBytes(work.resolve("packs").resolve("manifest.json"))).isEqualTo(manifestBefore);
        assertThat(packFiles()).isEqualTo(filesBefore);
        try (Stream<Path> temp = Files.list(work.resolve("packs").resolve(".tmp"))) {
            assertThat(temp).isEmpty();
        }

        // the real verifier lets the same pack through
        List<PackService.Published> published = packs.rebuild(Set.of(), Map.of());
        assertThat(published).extracting(PackService.Published::name).containsExactly("off_us");
        try (Pack off = open(PackName.OFF_US)) {
            assertThat(off.count("off_product")).isEqualTo(3);
            assertThat(off.count("off_product WHERE origin = 'api'")).isEqualTo(1);
        }
        // and with nothing new, nothing is published
        assertThat(packs.rebuild(Set.of(), Map.of())).isEmpty();
    }

    // ---- 8 ------------------------------------------------------------------------------------------

    /**
     * fdc.nal.usda.gov, December 2026: the servers behind the load balancer hold two copies of the Foundation
     * release under one name. The HEAD announced the older copy's size, the GET sent the newer file, and the refresh
     * refused the download as incomplete. Now the download is verified as a zip and recorded as what the GET sent.
     * The new copy also has a negative value from USDA (carbohydrate by difference), which is stored as it is.
     */
    @Test
    @Order(8)
    void aReleaseWhoseServersDisagreeIsDownloadedVerifiedAndImported() throws Exception {
        Path fixtures = Path.of(FdcFixtures.class.getResource("/fdc").toURI());
        byte[] stale = zip(fixtures.resolve("foundation"), lines -> lines);
        byte[] current = zip(fixtures.resolve("foundation"), "food_nutrient.csv", lines -> lines.stream()
                .map(line -> line.startsWith(CHICKEN_CARBS_ROW) ? line.replace(CHICKEN_CARBS_ROW,
                        "\"33295326\",\"2646170\",\"1005\",\"-0.43\",") : line).toList());
        assertThat(current.length).as("the two copies differ in size").isNotEqualTo(stale.length);
        site.publish(FOUNDATION_NEGATIVE_CARBS, current);
        site.getServes(FOUNDATION_NEGATIVE_CARBS, new Copy(current, "Fri, 19 Nov 2027 14:27:08 GMT"));
        site.headServes(FOUNDATION_NEGATIVE_CARBS, new Copy(stale, "Thu, 28 Oct 2027 18:48:19 GMT"));
        long chicken = foodId("fdc_foundation", "2646170");

        DataRefreshService.Report report = refresh.run(DataRefreshService.Trigger.SCHEDULE).orElseThrow();

        assertThat(report.error()).isNull();
        assertThat(report.status()).isEqualTo("success");
        DatasetResult foundation = dataset(report, "fdc_foundation");
        assertThat(foundation.outcome()).isEqualTo(DatasetResult.Outcome.IMPORTED);
        // recorded as what was downloaded, not as what the HEAD request announced
        assertThat(foundation.source().fileName()).isEqualTo(FOUNDATION_NEGATIVE_CARBS);
        assertThat(foundation.source().size()).isEqualTo(current.length);
        assertThat(foundation.source().etag()).isEqualTo(FdcSite.etagOf(current));
        assertThat(foundation.source().lastModified()).isEqualTo(java.time.Instant.parse("2027-11-19T14:27:08Z"));
        assertThat(jdbc.queryForObject("""
                SELECT size_bytes FROM nutri_bot.data_refresh_dataset WHERE run_id = ? AND dataset = 'fdc_foundation'""",
                Long.class, report.runId())).isEqualTo(current.length);
        // USDA's negative value is kept: in the food, its provenance and the app's generic pack
        assertThat(jdbc.queryForObject("SELECT carbs_100g FROM nutri_bot.food WHERE id = ?", Double.class, chicken))
                .isEqualTo(-0.43);
        assertThat(jdbc.queryForObject("""
                SELECT value FROM nutri_bot.food_nutrient_source WHERE food_id = ? AND nutrient = 'carbs'""",
                Double.class, chicken)).isEqualTo(-0.43);
        assertThat(report.packs()).extracting(PackService.Published::name).contains("generic");
        try (Pack generic = open(PackName.GENERIC)) {
            assertThat(((Number) generic.rows("SELECT carbs_100g FROM food WHERE id = " + chicken).get(0)
                    .get("carbs_100g")).doubleValue()).isEqualTo(-0.43);
        }

        // Next week the HEAD reaches the server with the older copy: its Last-Modified is older than the loaded
        // file's, so nothing is downloaded.
        int downloadsBefore = site.downloads();
        long importsBefore = serverCount("nutri_bot.food_import_run");
        String foodsBefore = foodsState();
        DataRefreshService.Report staleHead = refresh.run(DataRefreshService.Trigger.SCHEDULE).orElseThrow();
        assertThat(staleHead.status()).isEqualTo("unchanged");
        assertThat(dataset(staleHead, "fdc_foundation").note()).contains("older copy");
        assertThat(site.downloads()).isEqualTo(downloadsBefore);

        // Branded, December 2026: a copy with another date and ETag but the size of the loaded file is the same file.
        // Nothing is downloaded, and its date is remembered.
        byte[] otherEtag = current.clone();
        otherEtag[otherEtag.length - 1] ^= 1;
        site.headServes(FOUNDATION_NEGATIVE_CARBS, new Copy(otherEtag, "Fri, 19 Nov 2027 20:00:00 GMT"));
        DataRefreshService.Report sameSize = refresh.run(DataRefreshService.Trigger.SCHEDULE).orElseThrow();
        assertThat(sameSize.status()).isEqualTo("unchanged");
        assertThat(dataset(sameSize, "fdc_foundation").note()).contains("same file");
        assertThat(dataset(sameSize, "fdc_foundation").source().lastModified())
                .isEqualTo(java.time.Instant.parse("2027-11-19T20:00:00Z"));
        assertThat(site.downloads()).isEqualTo(downloadsBefore);

        // The HEAD describes a copy of another size with a later date: the file is downloaded again, and as it has the name
        // and size of the loaded one, nothing is imported.
        site.headServes(FOUNDATION_NEGATIVE_CARBS, new Copy(stale, "Sat, 20 Nov 2027 09:00:00 GMT"));
        DataRefreshService.Report again = refresh.run(DataRefreshService.Trigger.SCHEDULE).orElseThrow();
        assertThat(again.error()).isNull();
        assertThat(again.status()).isEqualTo("unchanged");
        assertThat(dataset(again, "fdc_foundation").outcome()).isEqualTo(DatasetResult.Outcome.UNCHANGED);
        assertThat(dataset(again, "fdc_foundation").note()).contains("same file");
        assertThat(site.downloads()).isEqualTo(downloadsBefore + 1);
        assertThat(serverCount("nutri_bot.food_import_run")).isEqualTo(importsBefore);
        assertThat(foodsState()).isEqualTo(foodsBefore);

        // The GET lands on the server with the older copy: it does not replace the newer one that is loaded.
        site.getServes(FOUNDATION_NEGATIVE_CARBS, new Copy(stale, "Thu, 28 Oct 2027 18:48:19 GMT"));
        DataRefreshService.Report stalePick = refresh.run(DataRefreshService.Trigger.SCHEDULE).orElseThrow();
        assertThat(stalePick.error()).isNull();
        assertThat(stalePick.status()).isEqualTo("unchanged");
        assertThat(dataset(stalePick, "fdc_foundation").note()).contains("older copy");
        assertThat(serverCount("nutri_bot.food_import_run")).isEqualTo(importsBefore);
        assertThat(jdbc.queryForObject("SELECT carbs_100g FROM nutri_bot.food WHERE id = ?", Double.class, chicken))
                .isEqualTo(-0.43);
    }

    // ---- 9 ------------------------------------------------------------------------------------------

    @Test
    @Order(9)
    void aTruncatedZipIsRefusedAndNotKept() throws Exception {
        // The transfer is complete (the server announces the length it sends), the file itself is cut off.
        byte[] whole = zip(Path.of(FdcFixtures.class.getResource("/fdc").toURI()).resolve("foundation"), lines -> lines);
        site.publish(FOUNDATION_TRUNCATED, java.util.Arrays.copyOf(whole, whole.length * 2 / 3));
        String foodsBefore = foodsState();
        byte[] manifestBefore = Files.readAllBytes(work.resolve("packs").resolve("manifest.json"));
        int downloadsBefore = site.downloads();

        DataRefreshService.Report report = refresh.run(DataRefreshService.Trigger.SCHEDULE).orElseThrow();

        assertThat(report.status()).isEqualTo("failed");
        assertThat(report.error()).contains(FOUNDATION_TRUNCATED).contains("not a usable FDC release");
        assertThat(site.downloads()).as("every attempt got the cut-off file")
                .isEqualTo(downloadsBefore + DataRefreshService.DOWNLOAD_ATTEMPTS);
        assertThat(dataset(report, "fdc_foundation").outcome()).isEqualTo(DatasetResult.Outcome.FAILED);
        assertThat(foodsState()).isEqualTo(foodsBefore);
        assertThat(Files.readAllBytes(work.resolve("packs").resolve("manifest.json"))).isEqualTo(manifestBefore);
        assertThat(work.resolve("cache").resolve(FOUNDATION_TRUNCATED)).doesNotExist();
        site.withdraw(FOUNDATION_TRUNCATED);
    }

    // ---- 10 -----------------------------------------------------------------------------------------

    /**
     * fdc.nal.usda.gov, December 2026: one of the servers had a Foundation zip without food.csv and
     * food_nutrient.csv under the current name. Such a download is refused and fetched again; the next server has
     * the complete release.
     */
    @Test
    @Order(10)
    void aDownloadThatFailsTheCheckIsFetchedAgain() throws Exception {
        Path foundation = Path.of(FdcFixtures.class.getResource("/fdc").toURI()).resolve("foundation");
        byte[] complete = zip(foundation, lines -> lines);
        byte[] incomplete = zipWithout(foundation, Set.of("food.csv", "food_nutrient.csv"));
        site.publish(FOUNDATION_RETRIED, complete);
        Copy bad = new Copy(incomplete, "Thu, 28 Oct 2027 18:48:19 GMT");
        site.nextGetsServe(FOUNDATION_RETRIED, bad, bad);
        int downloadsBefore = site.downloads();

        DataRefreshService.Report report = refresh.run(DataRefreshService.Trigger.SCHEDULE).orElseThrow();

        assertThat(report.error()).isNull();
        assertThat(report.status()).isEqualTo("success");
        DatasetResult result = dataset(report, "fdc_foundation");
        assertThat(result.outcome()).isEqualTo(DatasetResult.Outcome.IMPORTED);
        assertThat(result.source().fileName()).isEqualTo(FOUNDATION_RETRIED);
        assertThat(result.source().size()).isEqualTo(complete.length);
        assertThat(site.downloads()).isEqualTo(downloadsBefore + 3);
    }

    // ---- 11 -----------------------------------------------------------------------------------------

    /**
     * After deploy/restore.sh on a new server: the dump has no Open Food Facts rows, their record is deleted, and the
     * packs volume is empty. A pack without rows is never published; the next refresh brings everything back.
     */
    @Test
    @Order(11)
    void afterARestoreARefreshLoadsOpenFoodFactsAndBuildsEveryPackAgain() throws Exception {
        jdbc.update("DELETE FROM nutri_bot.off_product");
        jdbc.update("DELETE FROM nutri_bot.data_refresh_dataset WHERE dataset = 'off'");
        String offBefore = version(store.manifest(), PackName.OFF_US);
        assertThat(packs.rebuild(Set.of(), Map.of())).as("the published pack stays").isEmpty();
        assertThat(version(store.manifest(), PackName.OFF_US)).isEqualTo(offBefore);

        PackStore empty = new PackStore(work.resolve("packs-of-a-new-server"), 2);
        PackService onNewServer = new PackService(jdbc, new PackBuilder(jdbc, transactions, empty, appApi), new PackVerifier(),
                empty, clock);
        assertThat(onNewServer.rebuild(Set.of(), Map.of())).extracting(PackService.Published::name)
                .containsExactly("generic", "branded");

        DataRefreshService.Report report = refresh.run(DataRefreshService.Trigger.MANUAL).orElseThrow();
        assertThat(report.error()).isNull();
        assertThat(dataset(report, "off").outcome()).isEqualTo(DatasetResult.Outcome.IMPORTED);
        assertThat(onNewServer.rebuild(Set.of(), Map.of())).extracting(PackService.Published::name)
                .containsExactly("off_us");
    }

    // ---- helpers ------------------------------------------------------------------------------------

    private static DatasetResult dataset(DataRefreshService.Report report, String name) {
        return report.datasets().stream().filter(result -> result.dataset().equals(name)).findFirst()
                .orElseThrow(() -> new AssertionError("no result for " + name + " in " + report.datasets()));
    }

    private static String version(PackManifest manifest, PackName name) {
        return manifest.current(name).orElseThrow().version();
    }

    private long foodId(String source, String sourceRef) {
        return jdbc.queryForObject("SELECT id FROM nutri_bot.food WHERE source = ? AND source_ref = ?", Long.class,
                source, sourceRef);
    }

    private long serverCount(String fromWhere) {
        return jdbc.queryForObject("SELECT count(*) FROM " + fromWhere, Long.class);
    }

    /** Changes whenever any food row is written. */
    private String foodsState() {
        return jdbc.queryForObject(
                "SELECT count(*) || ' ' || count(*) FILTER (WHERE active) || ' ' || max(updated_at) FROM nutri_bot.food", String.class);
    }

    private List<String> packFiles() throws IOException {
        try (Stream<Path> files = Files.walk(work.resolve("packs"))) {
            return files.filter(path -> path.toString().endsWith(".sqlite.gz"))
                    .map(path -> work.relativize(path).toString()).sorted().toList();
        }
    }

    /** Numbers as doubles, so PostgreSQL and SQLite values compare. */
    private static Map<String, Object> normalize(Map<String, Object> row) {
        Map<String, Object> normalized = new LinkedHashMap<>();
        row.forEach((key, value) -> normalized.put(key, value instanceof Number number ? (Object) number.doubleValue() : value));
        return normalized;
    }

    /** Every label record of the raisins (the importer keeps the most recent one per GTIN) says 45 g instead of 40 g. */
    private static List<String> servingOf45Grams(List<String> brandedFood) {
        return brandedFood.stream()
                .map(line -> line.contains("041143051603") ? line.replace("\"40.0\"", "\"45.0\"") : line).toList();
    }

    private static List<String> withoutYogurt(List<String> brandedFood) {
        return brandedFood.stream().filter(line -> !line.toLowerCase().contains("yocrunch")).toList();
    }

    /** A release zip like the real download: a top-level folder with the CSV files. */
    private static byte[] zip(Path directory, UnaryOperator<List<String>> brandedFoodEdit) throws IOException {
        return zip(directory, "branded_food.csv", brandedFoodEdit);
    }

    /** A release zip without some of its files. */
    private static byte[] zipWithout(Path directory, Set<String> left) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(bytes); Stream<Path> files = Files.list(directory)) {
            for (Path file : files.sorted().filter(file -> !left.contains(file.getFileName().toString())).toList()) {
                zip.putNextEntry(new ZipEntry("FoodData_Central_csv/" + file.getFileName()));
                Files.copy(file, zip);
                zip.closeEntry();
            }
        }
        return bytes.toByteArray();
    }

    /** A release zip whose {@code editedFile} is changed by {@code edit}. */
    private static byte[] zip(Path directory, String editedFile, UnaryOperator<List<String>> edit) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(bytes); Stream<Path> files = Files.list(directory)) {
            for (Path file : files.sorted().toList()) {
                zip.putNextEntry(new ZipEntry("FoodData_Central_csv/" + file.getFileName()));
                if (file.getFileName().toString().equals(editedFile)) {
                    List<String> lines = edit.apply(Files.readAllLines(file, StandardCharsets.UTF_8));
                    zip.write((String.join("\n", lines) + "\n").getBytes(StandardCharsets.UTF_8));
                } else {
                    Files.copy(file, zip);
                }
                zip.closeEntry();
            }
        }
        return bytes.toByteArray();
    }

    /** The published version of a pack, gunzipped and opened. */
    private Pack open(PackName name) throws IOException, SQLException {
        PackManifest.Entry entry = store.manifest().current(name).orElseThrow();
        Path sqlite = Files.createTempFile(work, name.id() + "-", ".sqlite");
        try (InputStream in = new GZIPInputStream(Files.newInputStream(store.file(entry.name(), entry.version())))) {
            Files.write(sqlite, in.readAllBytes());
        }
        return new Pack(sqlite);
    }

    private static final class Pack implements AutoCloseable {

        private final Path file;
        private final Connection connection;

        Pack(Path file) throws SQLException {
            this.file = file;
            SQLiteDataSource source = new SQLiteDataSource();
            source.setUrl("jdbc:sqlite:" + file.toAbsolutePath());
            this.connection = source.getConnection();
        }

        long count(String fromWhere) throws SQLException {
            return ((Number) rows("SELECT count(*) AS n FROM " + fromWhere).get(0).get("n")).longValue();
        }

        List<String> tables() throws SQLException {
            return rows("SELECT name FROM sqlite_master WHERE type = 'table'").stream().map(row -> (String) row.get("name")).toList();
        }

        List<String> columns(String table) throws SQLException {
            return rows("PRAGMA table_info(" + table + ")").stream().map(row -> (String) row.get("name")).toList();
        }

        List<Map<String, Object>> rows(String sql) throws SQLException {
            List<Map<String, Object>> rows = new ArrayList<>();
            try (Statement statement = connection.createStatement(); ResultSet rs = statement.executeQuery(sql)) {
                int columns = rs.getMetaData().getColumnCount();
                while (rs.next()) {
                    Map<String, Object> row = new LinkedHashMap<>();
                    for (int i = 1; i <= columns; i++) {
                        row.put(rs.getMetaData().getColumnLabel(i), rs.getObject(i));
                    }
                    rows.add(row);
                }
            }
            return rows;
        }

        @Override
        public void close() throws SQLException, IOException {
            connection.close();
            Files.deleteIfExists(file);
        }
    }

    /** One server's copy of a release file. */
    private record Copy(byte[] content, String lastModified) {
    }

    /** Plays fdc.nal.usda.gov: the download page with its links, and the zips with ETag and size. */
    private static final class FdcSite {

        private final HttpServer server;
        private static final String LAST_MODIFIED = "Thu, 29 Oct 2026 12:00:00 GMT";

        private final Map<String, byte[]> files = new ConcurrentHashMap<>();
        /** Like fdc.nal.usda.gov behind its load balancer: another server's copy answers HEAD or GET requests. */
        private final Map<String, Copy> headCopies = new ConcurrentHashMap<>();
        private final Map<String, Copy> getCopies = new ConcurrentHashMap<>();
        /** Copies that answer the next GET requests, one each, before {@link #getCopies} or the file. */
        private final Map<String, java.util.Queue<Copy>> nextGets = new ConcurrentHashMap<>();
        private final List<String> listed = new CopyOnWriteArrayList<>();
        private final List<String> requests = new CopyOnWriteArrayList<>();
        volatile boolean pageDown;

        FdcSite() {
            try {
                server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
            } catch (IOException e) {
                throw new IllegalStateException(e);
            }
            server.createContext("/download-datasets/", this::page);
            server.createContext("/fdc-datasets/", this::file);
            server.start();
        }

        String base() {
            return "http://" + server.getAddress().getAddress().getHostAddress() + ":" + server.getAddress().getPort();
        }

        String url(String fileName) {
            return base() + "/fdc-datasets/" + fileName;
        }

        String etag(String fileName) {
            return etagOf(files.get(fileName));
        }

        static String etagOf(byte[] content) {
            return "\"" + Integer.toHexString(java.util.Arrays.hashCode(content)) + "-" + content.length + "\"";
        }

        /** HEAD requests for {@code fileName} are answered by a server that has {@code copy}. */
        void headServes(String fileName, Copy copy) {
            headCopies.put(fileName, copy);
        }

        /** GET requests for {@code fileName} are answered by a server that has {@code copy}. */
        void getServes(String fileName, Copy copy) {
            getCopies.put(fileName, copy);
        }

        /** The next GET requests for {@code fileName} get these copies, one each, in order. */
        void nextGetsServe(String fileName, Copy... copies) {
            nextGets.computeIfAbsent(fileName, name -> new java.util.concurrent.ConcurrentLinkedQueue<>())
                    .addAll(List.of(copies));
        }

        void publish(String fileName, byte[] content) {
            files.put(fileName, content);
            listed.add(fileName);
        }

        void withdraw(String fileName) {
            listed.remove(fileName);
            files.remove(fileName);
            headCopies.remove(fileName);
            getCopies.remove(fileName);
            nextGets.remove(fileName);
        }

        /** GET requests for release files so far. */
        int downloads() {
            return (int) requests.stream().filter(request -> request.startsWith("GET /fdc-datasets/")).count();
        }

        void stop() {
            server.stop(0);
        }

        private void page(HttpExchange exchange) throws IOException {
            requests.add(exchange.getRequestMethod() + " " + exchange.getRequestURI().getPath());
            if (pageDown) {
                respond(exchange, 503, "text/html", "<html><body>Service unavailable</body></html>".getBytes(StandardCharsets.UTF_8));
                return;
            }
            StringBuilder html = new StringBuilder("<!DOCTYPE html><html><body><app-root><table>");
            for (String file : listed) {
                html.append("<tr><td><a _ngcontent-ng-c1 href=\"/fdc-datasets/").append(file)
                        .append("\" download><img alt src=\"/img/download_icon.svg\">CSV</a></td></tr>");
            }
            // links the discovery must not take: the JSON download and the "all data types" zip
            html.append("<a href=\"/fdc-datasets/FoodData_Central_branded_food_json_2030-01-01.zip\">JSON</a>")
                    .append("<a href=\"/fdc-datasets/FoodData_Central_csv_2030-01-01.zip\">Full download</a>")
                    .append("</table></app-root></body></html>");
            respond(exchange, 200, "text/html", html.toString().getBytes(StandardCharsets.UTF_8));
        }

        private void file(HttpExchange exchange) throws IOException {
            requests.add(exchange.getRequestMethod() + " " + exchange.getRequestURI().getPath());
            String path = exchange.getRequestURI().getPath();
            String name = path.substring(path.lastIndexOf('/') + 1);
            byte[] content = files.get(name);
            if (content == null) {
                respond(exchange, 404, "text/plain", "not found".getBytes(StandardCharsets.UTF_8));
                return;
            }
            boolean head = "HEAD".equals(exchange.getRequestMethod());
            java.util.Queue<Copy> queued = head ? null : nextGets.get(name);
            Copy next = queued == null ? null : queued.poll();
            Copy copy = next != null ? next
                    : (head ? headCopies : getCopies).getOrDefault(name, new Copy(content, LAST_MODIFIED));
            exchange.getResponseHeaders().set("ETag", etagOf(copy.content()));
            exchange.getResponseHeaders().set("Last-Modified", copy.lastModified());
            respond(exchange, 200, "application/zip", copy.content());
        }

        private static void respond(HttpExchange exchange, int status, String type, byte[] body) throws IOException {
            exchange.getResponseHeaders().set("Content-Type", type);
            if ("HEAD".equals(exchange.getRequestMethod())) {
                exchange.getResponseHeaders().set("Content-Length", String.valueOf(body.length));
                exchange.sendResponseHeaders(status, -1);
                exchange.close();
                return;
            }
            exchange.sendResponseHeaders(status, body.length);
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(body);
            }
        }
    }
}
