package com.nutritrack.bot.food;

import com.nutritrack.bot.appapi.FoodIdRange;
import com.nutritrack.bot.core.UpdateDispatcher;
import com.nutritrack.bot.food.fdc.FdcDataset;
import com.nutritrack.bot.food.fdc.FdcImportReport;
import com.nutritrack.bot.food.fdc.FdcImportRepository;
import com.nutritrack.bot.food.fdc.FdcImporter;
import com.nutritrack.bot.food.model.FoodSource;
import com.nutritrack.bot.food.model.PrepState;
import com.nutritrack.bot.food.rawcooked.ConversionResult;
import com.nutritrack.bot.food.rawcooked.RawCookedService;
import com.nutritrack.bot.food.search.BarcodeLookupService;
import com.nutritrack.bot.food.search.FoodSearchResult;
import com.nutritrack.bot.food.search.FoodSearchService;
import com.nutritrack.bot.support.CapturingTelegramBot;
import com.nutritrack.bot.support.TestTelegramConfig;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.telegram.telegrambots.meta.api.methods.send.SendMessage;
import org.telegram.telegrambots.meta.api.objects.Update;
import org.telegram.telegrambots.meta.api.objects.replykeyboard.buttons.InlineKeyboardButton;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.io.IOException;
import java.io.OutputStream;
import java.net.URISyntaxException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static com.nutritrack.bot.support.Replies.inlineButtons;
import static com.nutritrack.bot.support.TestUpdates.callback;
import static com.nutritrack.bot.support.TestUpdates.text;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

/**
 * Imports trimmed real FDC CSV fixtures (src/test/resources/fdc, one directory per data type; Branded
 * as a zip) into PostgreSQL 16 and checks search, barcode lookup, raw/cooked conversion and the
 * Telegram screens.
 */
@Testcontainers
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
@SpringBootTest(properties = {"bot.mode=none", "off.live.enabled=false"})
@Import(TestTelegramConfig.class)
class FoodDatabaseIT {

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine");

    @Autowired
    FdcImporter importer;
    @Autowired
    FdcImportRepository importRepository;
    @Autowired
    JdbcTemplate jdbc;
    @Autowired
    FoodSearchService search;
    @Autowired
    BarcodeLookupService barcodes;
    @Autowired
    RawCookedService rawCooked;
    @Autowired
    UpdateDispatcher dispatcher;
    @Autowired
    CapturingTelegramBot bot;

    private List<FdcImportReport> firstImport;

    @BeforeAll
    void importFixtures() throws Exception {
        firstImport = importer.importAll(fixtures());
    }

    @BeforeEach
    void clearMessages() {
        bot.clear();
    }

    private List<Path> fixtures() throws URISyntaxException, IOException {
        Path root = Path.of(getClass().getResource("/fdc").toURI());
        return List.of(root.resolve("sr_legacy"), root.resolve("fndds"), root.resolve("foundation"),
                zip(root.resolve("branded")));
    }

    @Test
    void importsEveryDataTypeWithTheVerifiedMapping() {
        assertThat(firstImport).extracting(FdcImportReport::dataset)
                .containsExactly(FdcDataset.SR_LEGACY, FdcDataset.FNDDS, FdcDataset.FOUNDATION, FdcDataset.BRANDED);
        Map<FdcDataset, FdcImportReport> byDataset = firstImport.stream()
                .collect(java.util.stream.Collectors.toMap(FdcImportReport::dataset, r -> r));
        assertThat(byDataset.get(FdcDataset.SR_LEGACY).upserted()).isEqualTo(7);
        assertThat(byDataset.get(FdcDataset.FNDDS).upserted()).isEqualTo(5);
        // two "Beans, Dry, Navy" Foundation foods lack carbohydrate: skipped; the sub_sample row is not staged
        assertThat(byDataset.get(FdcDataset.FOUNDATION).stagedFoods()).isEqualTo(4);
        assertThat(byDataset.get(FdcDataset.FOUNDATION).upserted()).isEqualTo(2);
        assertThat(byDataset.get(FdcDataset.FOUNDATION).skipped()).isEqualTo(2);
        // 6 branded records, 2 GTINs
        assertThat(byDataset.get(FdcDataset.BRANDED).upserted()).isEqualTo(2);
        assertThat(byDataset.get(FdcDataset.BRANDED).duplicatesDropped()).isEqualTo(4);

        // FNDDS food_nutrient.csv uses nutrient numbers (208 = energy): mapped to nutrient ids
        assertThat(food("fdc_fndds", "2708408"))
                .containsEntry("energy_nutrient_id", 1008)
                .containsEntry("state", "cooked");
        assertThat(decimal(food("fdc_fndds", "2708408"), "kcal_100g")).isPositive();
        // Foundation chicken has only Atwater energy: 2048 (specific) wins over 2047
        Map<String, Object> chicken = food("fdc_foundation", "2646170");
        assertThat(chicken).containsEntry("energy_nutrient_id", 2048).containsEntry("state", "raw");
        assertThat(decimal(chicken, "kcal_100g")).isCloseTo(112.20227, within(1e-6));
        assertThat(decimal(chicken, "carbs_100g")).isZero();          // reported 0 stays 0
        assertThat(chicken.get("sugars_100g")).isNull();              // not reported stays NULL
        // SR Legacy hummus is replaced by the Foundation hummus (same NDB number 16158)
        assertThat(food("fdc_sr_legacy", "174289").get("superseded_by"))
                .isEqualTo(food("fdc_foundation", "321358").get("id"));
        assertThat(food("fdc_sr_legacy", "170685")).containsEntry("state", "dry");

        // provenance with derivation codes from food_nutrient_derivation.csv
        List<Map<String, Object>> provenance = jdbc.queryForList("""
                SELECT ns.nutrient, ns.source_nutrient_id, ns.derivation_code FROM nutri_bot.food_nutrient_source ns
                JOIN nutri_bot.food f ON f.id = ns.food_id WHERE f.source = 'fdc_sr_legacy' AND f.source_ref = '168877'""");
        assertThat(provenance).extracting(r -> r.get("nutrient"))
                .contains("energy", "protein", "fat", "carbs");
        assertThat(provenance).filteredOn(r -> "energy".equals(r.get("nutrient")))
                .singleElement().satisfies(r -> assertThat(r.get("source_nutrient_id")).isEqualTo(1008));
        assertThat(provenance).anySatisfy(r -> assertThat(r.get("derivation_code")).isNotNull());

        // portions, one default per food
        assertThat(jdbc.queryForObject("""
                SELECT count(*) FROM nutri_bot.food_portion p JOIN nutri_bot.food f ON f.id = p.food_id
                WHERE f.source = 'fdc_fndds' AND f.source_ref = '2708408' AND p.is_default""", Integer.class))
                .isEqualTo(1);
    }

    @Test
    void brandedProductsAreDeduplicatedByGtinWithLabelServing() {
        Map<String, Object> raisins = jdbc.queryForMap("""
                SELECT f.source_ref, f.state, f.brand, f.kcal_100g, s.serving_size, s.serving_unit, s.kcal
                FROM nutri_bot.food_barcode b JOIN nutri_bot.food f ON f.id = b.food_id
                JOIN nutri_bot.branded_serving s ON s.food_id = f.id WHERE b.gtin = '41143051603'""");
        // latest modified non-discontinued record wins over the newer discontinued one
        assertThat(raisins).containsEntry("source_ref", "2519126").containsEntry("state", "as_sold")
                .containsEntry("brand", "Sun-Maid").containsEntry("serving_unit", "g");
        assertThat(decimal(raisins, "kcal")).isCloseTo(
                decimal(raisins, "kcal_100g") * 40 / 100, within(0.01));

        BarcodeLookupService.Result upcA = barcodes.lookup("041143051603");
        BarcodeLookupService.Result ean13 = barcodes.lookup("0041143051603");
        assertThat(upcA).isInstanceOf(BarcodeLookupService.FoundFood.class);
        assertThat(((BarcodeLookupService.FoundFood) upcA).food().id())
                .isEqualTo(((BarcodeLookupService.FoundFood) ean13).food().id());
    }

    @Test
    void searchRiceCookedRanksSimpleCookedRiceFirst() {
        List<FoodSearchResult> results = search.search(1L, "rice cooked", Locale.ENGLISH, 8);
        assertThat(results).isNotEmpty();
        assertThat(results.get(0).name()).isEqualTo("Rice, white, cooked, no added fat");
        assertThat(results.get(0).state()).isEqualTo(PrepState.COOKED);
        assertThat(results).extracting(FoodSearchResult::source).doesNotContain(FoodSource.FDC_BRANDED);
    }

    @Test
    void searchChickenBreastOffersRawAndCookedInBothLanguages() {
        for (String query : List.of("chicken breast", "куриная грудка")) {
            List<FoodSearchResult> results = search.search(1L, query, Locale.ENGLISH, 8);
            assertThat(results).as(query).extracting(FoodSearchResult::state)
                    .contains(PrepState.RAW, PrepState.COOKED);
            assertThat(results).as(query).allSatisfy(r -> assertThat(r.name()).containsIgnoringCase("breast"));
        }
    }

    @Test
    void searchBuckwheatInRussian() {
        List<FoodSearchResult> results = search.search(1L, "гречка", new Locale("ru"), 8);
        assertThat(results).isNotEmpty().allSatisfy(r -> assertThat(r.name()).startsWith("Buckwheat"));
        assertThat(search.search(1L, "гречка варёная", new Locale("ru"), 8).get(0).state())
                .isEqualTo(PrepState.COOKED);
        assertThat(search.search(1L, "гречкаа", new Locale("ru"), 8)).isNotEmpty(); // typo: trigram fallback
    }

    @Test
    void brandedFoodsOnlyForBrandWordsOrPackagedQueries() {
        assertThat(search.search(1L, "raisins", Locale.ENGLISH, 8)).extracting(FoodSearchResult::source)
                .doesNotContain(FoodSource.FDC_BRANDED);
        assertThat(search.search(1L, "sun-maid raisins", Locale.ENGLISH, 8).get(0).source())
                .isEqualTo(FoodSource.FDC_BRANDED);
        assertThat(search.search(1L, "packaged raisins", Locale.ENGLISH, 8).get(0).source())
                .isEqualTo(FoodSource.FDC_BRANDED);
    }

    @Test
    void rawCookedConversionUsesTheReferenceYield() {
        long rawRice = ((Number) food("fdc_sr_legacy", "168877").get("id")).longValue();
        ConversionResult result = rawCooked.convert(rawRice, 100, PrepState.RAW, PrepState.COOKED).orElseThrow();
        assertThat(result.yieldFactor()).isBetween(2.5, 3.1);
        assertThat(result.toGrams()).isCloseTo(100 * result.yieldFactor(), within(1e-9));
        assertThat(result.total().kcal()).isCloseTo(decimal(food("fdc_sr_legacy", "168877"), "kcal_100g"), within(1e-6));
        assertThat(result.factorSource()).isEqualTo("fdc_sr_legacy:water_balance");

        long chickenRaw = ((Number) food("fdc_sr_legacy", "171077").get("id")).longValue();
        assertThat(rawCooked.convert(chickenRaw, 100, PrepState.RAW, PrepState.COOKED))
                .hasValueSatisfying(r -> assertThat(r.toGrams()).isBetween(60.0, 90.0));
    }

    @Test
    void foodCommandListsResultsAndShowsACard() throws Exception {
        SendMessage list = reply(text("/food rice cooked"));
        assertThat(list.getText()).isEqualTo("Results for \"rice cooked\" (kcal per 100 g):");
        List<InlineKeyboardButton> buttons = inlineButtons(list);
        assertThat(buttons).hasSizeBetween(1, 8);
        assertThat(buttons.get(0).getText()).startsWith("Rice, white, cooked, no added fat · ").endsWith(" kcal · cooked");
        assertThat(buttons.get(0).getCallbackData()).matches("food:card:\\d+");

        SendMessage card = reply(callback(buttons.get(0).getCallbackData(), 50));
        assertThat(card.getText())
                .startsWith("Rice, white, cooked, no added fat\nState: cooked\nPer 100 g: ")
                .contains(" kcal · protein ", "\nPer ", "Source: USDA FoodData Central, FNDDS #2708408 · confidence: high");

        assertThat(reply(text("/food")).getText()).startsWith("Send /food and a food name");
        assertThat(reply(text("/food zzzzqqq")).getText()).startsWith("Nothing found for \"zzzzqqq\"");
    }

    @Test
    void russianUserSearchesInRussian() throws Exception {
        SendMessage list = reply(text(77L, "/food гречка", "ru"));
        assertThat(list.getText()).isEqualTo("Результаты по запросу «гречка» (ккал на 100 г):");
        List<InlineKeyboardButton> buttons = inlineButtons(list);
        assertThat(buttons).isNotEmpty()
                .allSatisfy(b -> assertThat(b.getText()).startsWith("Buckwheat").contains(" ккал"));
        SendMessage card = reply(callback(77L, buttons.get(0).getCallbackData(), 60, "ru"));
        assertThat(card.getText()).contains("\nНа 100 г: ", " ккал · белки ", "достоверность: высокая");
    }

    @Test
    void barcodeMessageShowsPerServingAndPer100g() throws Exception {
        String card = reply(text("041143051603")).getText();
        assertThat(card)
                .startsWith("Sun-Maid California Golden Raisins 15 oz Bag in a Box\nBrand: Sun-Maid\nState: packaged\nPer 100 g: ")
                .contains("\nPer serving, label values (40 g, 1/4 cup (40g)): ")
                .contains("\nBarcode: 0041143051603\n")
                .contains("USDA FoodData Central, Branded Foods (manufacturer label) #2519126 · confidence: medium");
    }

    @Test
    void barcodeFallsBackToOpenFoodFactsWithAttributionThenNotFound() throws Exception {
        jdbc.update("""
                INSERT INTO nutri_bot.off_product (code, product_name, brands, kcal_100g, protein_100g, fat_100g,
                    carbs_100g, serving_size, serving_quantity, countries_tags, origin)
                VALUES ('70000000017', 'Test granola', 'Acme', 450, 10, 15, 65, '1/2 cup (50 g)', 50,
                        'en:united-states', 'dump')
                ON CONFLICT (code) DO NOTHING""");
        String card = reply(text("070000000017")).getText();
        assertThat(card).startsWith("Test granola\nBrand: Acme\n")
                .contains("Per 100 g: 450 kcal · protein 10 g · fat 15 g · carbs 65 g")
                .contains("Per serving (1/2 cup (50 g), 50 g): 225 kcal")
                .endsWith("Data: Open Food Facts (ODbL)");

        assertThat(reply(text("012345678905")).getText())
                .startsWith("No product found for barcode 0012345678905.\nAdd it once from the label?");
        assertThat(jdbc.queryForObject("SELECT request_count FROM nutri_bot.barcode_request WHERE gtin = '12345678905'",
                Integer.class)).isEqualTo(1);
    }

    @Test
    void everyImportedFoodHasTheIdEveryDatabaseGivesIt() {
        // The id comes from the food's FDC id, not from the order or the time of the import: this database and any
        // other give the same food the same id, so a pack built from one fits a phone that knows the other.
        assertThat(jdbc.queryForObject("SELECT count(*) FROM nutri_bot.food WHERE source LIKE 'fdc%'", Long.class))
                .isPositive();
        assertThat(jdbc.queryForList("""
                SELECT source || ' ' || source_ref || ' has id ' || id FROM nutri_bot.food
                WHERE source LIKE 'fdc%' AND id <> ? + source_ref::bigint""", String.class, FoodIdRange.FDC_ID_BASE))
                .isEmpty();
    }

    @Test
    void aFoodImportedBeforeTheRuleKeepsItsId() throws Exception {
        // A database filled earlier numbered its foods with its sequence. An import must not renumber them: diary
        // entries, recipes and the packs already published refer to those ids.
        Map<String, Object> food = jdbc.queryForMap("""
                SELECT id, source, source_ref FROM nutri_bot.food
                WHERE source = 'fdc_sr_legacy' AND superseded_by IS NULL ORDER BY id LIMIT 1""");
        long newId = ((Number) food.get("id")).longValue();
        long oldId = 4242;
        // As it was before: the same food under an id of the sequence. Its child rows go with the delete and come
        // back with the import.
        jdbc.update("DELETE FROM nutri_bot.food WHERE id = ?", newId);
        jdbc.update("""
                INSERT INTO nutri_bot.food (id, source, source_ref, name_en, state, basis_unit, confidence, is_generic)
                VALUES (?, ?, ?, 'placeholder', 'unknown', 'g', 3, true)""", oldId, food.get("source"), food.get("source_ref"));
        try {
            importer.importAll(fixtures());

            assertThat(jdbc.queryForObject("SELECT id FROM nutri_bot.food WHERE source = ? AND source_ref = ?",
                    Long.class, food.get("source"), food.get("source_ref"))).isEqualTo(oldId);
            assertThat(jdbc.queryForObject("SELECT name_en FROM nutri_bot.food WHERE id = ?", String.class, oldId))
                    .isNotEqualTo("placeholder");
            assertThat(jdbc.queryForObject("SELECT count(*) FROM nutri_bot.food WHERE id = ?", Long.class, newId)).isZero();
        } finally {
            // Back to the numbering of the other tests.
            jdbc.update("DELETE FROM nutri_bot.food WHERE id = ?", oldId);
            importer.importAll(fixtures());
        }
        assertThat(jdbc.queryForObject("SELECT id FROM nutri_bot.food WHERE source = ? AND source_ref = ?",
                Long.class, food.get("source"), food.get("source_ref"))).isEqualTo(newId);
    }

    @Test
    void anFdcIdThatDoesNotFitItsBlockStopsTheImportBeforeItWritesAnything() {
        // Its id would be 11 000 000 000: the first id of the next source's block (FoodIdRange.Block).
        long foods = count("nutri_bot.food");
        long active = jdbc.queryForObject("SELECT count(*) FROM nutri_bot.food WHERE active", Long.class);
        importRepository.truncateStaging();
        jdbc.update("""
                INSERT INTO nutri_bot.stg_fdc_food (fdc_id, data_type, description, state, basis_unit)
                VALUES (?, 'sr_legacy_food', 'A food with an FDC id of ten digits', 'unknown', 'g')""",
                FoodIdRange.BLOCK_SIZE);
        try {
            assertThatThrownBy(() -> importRepository.merge(FdcDataset.SR_LEGACY))
                    .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("FDC");

            assertThat(count("nutri_bot.food")).isEqualTo(foods);
            // Nothing of the source was switched off either, as a release without these foods would do.
            assertThat(jdbc.queryForObject("SELECT count(*) FROM nutri_bot.food WHERE active", Long.class)).isEqualTo(active);
        } finally {
            importRepository.truncateStaging();
        }
    }

    @Test
    void reimportIsIdempotent() throws Exception {
        long foods = count("nutri_bot.food");
        long aliases = count("nutri_bot.food_alias");
        long portions = count("nutri_bot.food_portion");
        long pairs = count("nutri_bot.raw_cooked_pair");
        long barcodesBefore = count("nutri_bot.food_barcode");

        List<FdcImportReport> again = importer.importAll(fixtures());

        assertThat(again).allSatisfy(r -> assertThat(r.deactivated()).isZero());
        assertThat(count("nutri_bot.food")).isEqualTo(foods);
        assertThat(count("nutri_bot.food_alias")).isEqualTo(aliases).isPositive();
        assertThat(count("nutri_bot.food_portion")).isEqualTo(portions);
        assertThat(count("nutri_bot.raw_cooked_pair")).isEqualTo(pairs).isPositive();
        assertThat(count("nutri_bot.food_barcode")).isEqualTo(barcodesBefore).isEqualTo(2);
    }

    private SendMessage reply(Update update) throws Exception {
        int before = bot.sent().size();
        dispatcher.dispatch(update).get(10, TimeUnit.SECONDS);
        List<SendMessage> sent = bot.sent();
        assertThat(sent).as("replies to %s", update).hasSize(before + 1);
        return sent.get(sent.size() - 1);
    }

    private Map<String, Object> food(String source, String ref) {
        return jdbc.queryForMap("SELECT * FROM nutri_bot.food WHERE source = ? AND source_ref = ?", source, ref);
    }

    private static double decimal(Map<String, Object> row, String column) {
        return ((Number) row.get(column)).doubleValue();
    }

    private long count(String table) {
        return jdbc.queryForObject("SELECT count(*) FROM " + table, Long.class);
    }

    private static Path zip(Path directory) throws IOException {
        Path zip = Files.createTempFile("FoodData_Central_branded_food_csv_fixture", ".zip");
        try (OutputStream out = Files.newOutputStream(zip);
             ZipOutputStream zipOut = new ZipOutputStream(out);
             Stream<Path> files = Files.list(directory)) {
            for (Path file : files.sorted().toList()) {
                zipOut.putNextEntry(new ZipEntry("FoodData_Central_branded_food_csv_fixture/" + file.getFileName()));
                Files.copy(file, zipOut);
                zipOut.closeEntry();
            }
        }
        return zip;
    }
}
