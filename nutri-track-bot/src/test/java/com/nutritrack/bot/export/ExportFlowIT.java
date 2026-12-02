package com.nutritrack.bot.export;

import com.nutritrack.bot.barcode.BarcodeRepository;
import com.nutritrack.bot.core.UpdateDispatcher;
import com.nutritrack.bot.diary.DiaryService;
import com.nutritrack.bot.diary.bot.DiaryTexts;
import com.nutritrack.bot.diary.input.ParsedInput;
import com.nutritrack.bot.diary.model.DisplayUnit;
import com.nutritrack.bot.diary.model.Meal;
import com.nutritrack.bot.diary.profile.UserProfileService;
import com.nutritrack.bot.food.fdc.FdcImporter;
import com.nutritrack.bot.food.model.Nutrients;
import com.nutritrack.bot.food.product.ProductCatalog;
import com.nutritrack.bot.food.product.ProductRef;
import com.nutritrack.bot.recipe.RecipeService;
import com.nutritrack.bot.recipe.model.RecipeVersion;
import com.nutritrack.bot.support.CapturingTelegramBot;
import com.nutritrack.bot.support.FdcFixtures;
import com.nutritrack.bot.support.TestTelegramConfig;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.util.unit.DataSize;
import org.telegram.telegrambots.meta.api.methods.send.SendMessage;
import org.telegram.telegrambots.meta.api.methods.updatingmessages.EditMessageText;
import org.telegram.telegrambots.meta.api.objects.Update;
import org.telegram.telegrambots.meta.api.objects.replykeyboard.InlineKeyboardMarkup;
import org.telegram.telegrambots.meta.api.objects.replykeyboard.buttons.InlineKeyboardButton;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

import static com.nutritrack.bot.support.Replies.inlineButtons;
import static com.nutritrack.bot.support.TestUpdates.callback;
import static com.nutritrack.bot.support.TestUpdates.text;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * Prompt 08 B end to end on real PostgreSQL with the FDC fixtures: {@code /export} → period → format → documents
 * via sendDocument; the XLSX and CSV files are parsed back (diary with snapshot values and sources of foods,
 * recipes, Open Food Facts products, label products and quick adds; recipes with versions and ingredients; user
 * products; attribution; local dates; ounces column) and a long history is split below the size cap.
 * The clock is fixed at 2026-12-02 17:00 UTC (09:00 in Los Angeles).
 */
@Testcontainers
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
@SpringBootTest(properties = {"bot.mode=none", "off.live.enabled=false"})
@Import({TestTelegramConfig.class, ExportFlowIT.FixedClock.class})
class ExportFlowIT {

    static final Instant NOW = Instant.parse("2026-12-02T17:00:00Z");
    static final LocalDate TODAY = LocalDate.of(2026, 12, 2);
    static final ZoneId LA = ZoneId.of("America/Los_Angeles");

    @TestConfiguration(proxyBeanMethods = false)
    static class FixedClock {
        @Bean
        @Primary
        Clock fixedClock() {
            return Clock.fixed(NOW, ZoneOffset.UTC);
        }
    }

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine");

    private static final AtomicLong USERS = new AtomicLong(14000);
    private static final AtomicLong MESSAGE_IDS = new AtomicLong(1400);

    @Autowired
    FdcImporter importer;
    @Autowired
    UpdateDispatcher dispatcher;
    @Autowired
    CapturingTelegramBot bot;
    @Autowired
    JdbcTemplate jdbc;
    @Autowired
    DiaryService diary;
    @Autowired
    UserProfileService profiles;
    @Autowired
    RecipeService recipes;
    @Autowired
    ProductCatalog products;
    @Autowired
    BarcodeRepository barcodes;
    @Autowired
    TransactionTemplate transactions;
    @Autowired
    DiaryTexts texts;
    @Autowired
    Clock clock;

    long user;
    long dryBuckwheat;
    long rawRice;

    @BeforeAll
    void importFixtures() throws Exception {
        importer.importAll(FdcFixtures.all());
        dryBuckwheat = foodId("fdc_sr_legacy", "170685");
        rawRice = foodId("fdc_sr_legacy", "168877");
        jdbc.update("""
                INSERT INTO nutri_bot.off_product (code, product_name, brands, kcal_100g, protein_100g, fat_100g,
                    carbs_100g, serving_size, serving_quantity, countries_tags, origin)
                VALUES ('70000000031', 'Test oat bites', 'Acme', 400, 10, 15, 60, '1 pouch (30 g)', 30,
                        'en:united-states', 'dump')
                ON CONFLICT (code) DO NOTHING""");
    }

    @BeforeEach
    void newUser() {
        user = USERS.incrementAndGet();
        bot.clear();
    }

    @Test
    void xlsxExportOfTheLast30DaysHasDiaryRecipesProductsAndAttribution() throws Exception {
        profiles.getOrCreate(user);
        profiles.setZone(user, LA);
        profiles.setDisplayUnit(user, DisplayUnit.OZ);
        History h = history();

        SendMessage start = send("/export", "en");
        assertThat(start.getText()).startsWith("📤 Export your data — free, always.")
                .endsWith("Which diary period?");
        assertThat(inlineButtons(start)).extracting(InlineKeyboardButton::getText)
                .containsExactly("Last 30 days", "This year", "All time");
        assertThat(inlineButtons(start)).extracting(InlineKeyboardButton::getCallbackData)
                .containsExactly("exp:period:30d", "exp:period:year", "exp:period:all");

        EditMessageText formats = press(button(start, "Last 30 days"));
        assertThat(formats.getText()).startsWith("📤 Export · Last 30 days\nChoose the format:");
        assertThat(buttons(formats)).extracting(InlineKeyboardButton::getCallbackData)
                .containsExactly("exp:xlsx:30d", "exp:csv:30d", "exp:menu");
        assertThat(press("exp:menu").getText()).startsWith("📤 Export your data"); // back

        List<EditMessageText> edits = pressAll("exp:xlsx:30d", 2);
        assertThat(edits.get(0).getText()).isEqualTo("⏳ Preparing your export (Last 30 days, Excel (XLSX))…");
        assertThat(edits.get(1).getText()).isEqualTo(
                "✅ Export sent: Last 30 days (2026-11-03 – 2026-12-02), Excel (XLSX). Files: 1.\nRun /export again any time.");
        assertThat(bot.documents()).hasSize(1);
        CapturingTelegramBot.SentDocument document = bot.documents().get(0);
        assertThat(document.chatId()).isEqualTo(String.valueOf(user));
        assertThat(document.fileName()).isEqualTo("nutritrack-export-30d-2026-12-02.xlsx");
        assertThat(document.caption()).isEqualTo("""
                📤 nutri-track export · Last 30 days (2026-11-03 – 2026-12-02)
                Diary entries: 5 · recipes: 1 · products: 1
                Includes Open Food Facts data (ODbL), see the attribution inside.""");

        try (XSSFWorkbook workbook = ExportFiles.xlsx(document.bytes())) {
            assertThat(List.of(workbook.getSheetName(0), workbook.getSheetName(1), workbook.getSheetName(2),
                    workbook.getSheetName(3), workbook.getSheetName(4)))
                    .containsExactly("diary", "recipes", "recipe_ingredients", "products", "about");
            assertThat(ExportFiles.header(workbook.getSheet("diary"))).containsExactly("date", "time", "meal", "item",
                    "type", "grams", "ounces", "servings", "kcal", "protein_g", "fat_g", "carbs_g", "source", "fdc_id",
                    "off_code", "recipe_id", "recipe_version", "entry_id");
            List<Map<String, Object>> diaryRows = ExportFiles.rows(workbook.getSheet("diary"));
            assertThat(diaryRows).extracting(r -> r.get("type"))
                    .containsExactly("food", "recipe", "off_product", "user_product", "quick_add");
            assertThat(diaryRows).extracting(r -> r.get("date")).containsOnly(TODAY);
            assertThat(diaryRows).extracting(r -> r.get("time")).containsExactly("09:00", "09:01", "09:02", "09:03", "09:04");
            assertThat(diaryRows).extracting(r -> r.get("meal"))
                    .containsExactly("breakfast", "lunch", "snack", "snack", "dinner");

            Map<String, Object> food = diaryRows.get(0);
            assertThat(food).containsEntry("grams", 70.0).containsEntry("ounces", 2.47)
                    .containsEntry("source", "fdc_sr_legacy").containsEntry("fdc_id", "170685")
                    .containsEntry("entry_id", (double) h.food);
            assertSnapshot(food, h.food);

            Map<String, Object> recipe = diaryRows.get(1);
            assertThat(recipe).containsEntry("grams", 250.0).containsEntry("recipe_id", (double) h.recipe.recipeId())
                    .containsEntry("recipe_version", 1.0).containsEntry("fdc_id", null);
            assertSnapshot(recipe, h.recipeEntry);

            Map<String, Object> off = diaryRows.get(2);
            assertThat(off).containsEntry("item", description(h.off)).containsEntry("source", "off")
                    .containsEntry("off_code", "70000000031").containsEntry("grams", 45.0).containsEntry("kcal", 180.0);

            Map<String, Object> label = diaryRows.get(3);
            assertThat(label).containsEntry("source", "user").containsEntry("servings", 2.0)
                    .containsEntry("kcal", 360.0).containsEntry("grams", 80.0);

            Map<String, Object> quickAdd = diaryRows.get(4);
            assertThat(quickAdd).containsEntry("item", "Quick add").containsEntry("grams", null)
                    .containsEntry("kcal", 350.0).containsEntry("protein_g", 20.0).containsEntry("fat_g", null)
                    .containsEntry("carbs_g", 40.0).containsEntry("source", "user");

            List<Map<String, Object>> versions = ExportFiles.rows(workbook.getSheet("recipes"));
            assertThat(versions).hasSize(2);
            assertThat(versions.get(0)).containsEntry("recipe", "Buckwheat with rice").containsEntry("version", 1.0)
                    .containsEntry("status", "ready").containsEntry("cooked", TODAY)
                    .containsEntry("raw_weight_g", 200.0).containsEntry("cooked_weight_g", 600.0)
                    .containsEntry("weight_only", "no");
            assertThat((Double) versions.get(0).get("kcal_total")).isEqualTo(decimal(
                    "SELECT round(kcal_total, 2) FROM nutri_bot.recipe_version WHERE id = ?", h.recipe.id()));
            assertThat(versions.get(1)).containsEntry("version", 2.0).containsEntry("status", "ready")
                    .containsEntry("cooked_weight_g", 520.0);

            List<Map<String, Object>> ingredients = ExportFiles.rows(workbook.getSheet("recipe_ingredients"));
            assertThat(ingredients).extracting(r -> r.get("version"), r -> r.get("raw_grams"), r -> r.get("fdc_id"))
                    .containsExactly(org.assertj.core.groups.Tuple.tuple(1.0, 150.0, "170685"),
                            org.assertj.core.groups.Tuple.tuple(1.0, 50.0, "168877"),
                            org.assertj.core.groups.Tuple.tuple(2.0, 150.0, "170685"),
                            org.assertj.core.groups.Tuple.tuple(2.0, 50.0, "168877"));

            List<Map<String, Object>> productRows = ExportFiles.rows(workbook.getSheet("products"));
            assertThat(productRows).singleElement().satisfies(p -> assertThat(p)
                    .containsEntry("barcode", "0012345678905").containsEntry("name", "Granola bar")
                    .containsEntry("serving", "1 bar (40g)").containsEntry("serving_size", 40.0)
                    .containsEntry("kcal_serving", 180.0).containsEntry("kcal_100", 450.0)
                    .containsEntry("saved_as_typed", "no").containsEntry("source", "user"));

            List<String> about = ExportFiles.lines(workbook.getSheet("about"));
            assertThat(about.get(0)).isEqualTo("nutri-track-bot data export");
            assertThat(about).contains("Created: 2026-12-02 09:00 (America/Los_Angeles)",
                    "Diary period: Last 30 days (2026-11-03 – 2026-12-02). Recipes and products: all.");
            assertThat(String.join("\n", about))
                    .contains("USDA FoodData Central (https://fdc.nal.usda.gov), public domain (CC0 1.0)")
                    .contains("Open Food Facts (https://world.openfoodfacts.org), made available under the Open Database License (ODbL 1.0");
        }
        assertNoTempFilesLeft();
    }

    @Test
    void csvExportOfAllTimeInRussianIsAZipOfCsvFiles() throws Exception {
        profiles.getOrCreate(user);
        History h = history();

        SendMessage start = send("/export", "ru");
        assertThat(inlineButtons(start)).extracting(InlineKeyboardButton::getText)
                .containsExactly("Последние 30 дней", "Этот год", "Всё время");
        pressAll("exp:csv:all", 2, "ru");
        CapturingTelegramBot.SentDocument document = bot.documents().get(0);
        assertThat(document.fileName()).isEqualTo("nutritrack-export-all-2026-12-02.zip");
        assertThat(document.caption()).startsWith("📤 Выгрузка nutri-track · Всё время\nЗаписей: 7 · рецептов: 1 · продуктов: 1");

        Map<String, String> files = ExportFiles.unzip(document.bytes());
        assertThat(files.keySet()).containsExactly("diary.csv", "recipes.csv", "recipe_ingredients.csv", "products.csv",
                "README.txt");
        assertThat(ExportFiles.csvHeader(files.get("diary.csv"))).doesNotContain("ounces"); // grams users
        List<Map<String, String>> diaryRows = ExportFiles.csv(files.get("diary.csv"));
        assertThat(diaryRows).extracting(r -> r.get("date"))
                .containsExactly("2025-06-01", "2026-10-01", "2026-12-02", "2026-12-02", "2026-12-02", "2026-12-02",
                        "2026-12-02");
        assertThat(diaryRows).extracting(r -> r.get("entry_id")).doesNotContain(String.valueOf(h.deleted));
        assertThat(diaryRows.get(2)).containsEntry("time", "12:00").containsEntry("grams", "70")
                .containsEntry("kcal", plain("SELECT round(kcal, 2) FROM nutri_bot.diary_entry WHERE id = ?", h.food));
        assertThat(diaryRows.get(6)).containsEntry("type", "quick_add").containsEntry("grams", "")
                .containsEntry("fat_g", "").containsEntry("kcal", "350");
        assertThat(ExportFiles.csv(files.get("recipes.csv"))).hasSize(2);
        assertThat(ExportFiles.csv(files.get("recipe_ingredients.csv"))).hasSize(4);
        assertThat(ExportFiles.csv(files.get("products.csv"))).singleElement()
                .satisfies(p -> assertThat(p).containsEntry("barcode", "0012345678905").containsEntry("kcal_100", "450"));
        assertThat(files.get("README.txt")).startsWith("Выгрузка данных nutri-track-bot\r\n")
                .contains("Период дневника: Всё время. Рецепты и продукты: все.")
                .contains("CSV-файлы: UTF-8 (с BOM)")
                .contains("общественное достояние (CC0 1.0)")
                .contains("Open Database License (ODbL 1.0");
        assertThat(bot.edited().get(bot.edited().size() - 1).getText())
                .isEqualTo("✅ Выгрузка отправлена: Всё время, CSV (zip). Файлов: 1.\nПовторить можно в любой момент: /export.");
    }

    @Test
    void thisYearLeavesOutOlderEntriesAndNoOffAttributionWithoutOffRows() throws Exception {
        profiles.getOrCreate(user);
        long food = diary.logFood(user, dryBuckwheat, 60, Meal.BREAKFAST).entries().get(0).id();
        long old = diary.logFood(user, dryBuckwheat, 61, Meal.BREAKFAST).entries().get(0).id();
        jdbc.update("UPDATE nutri_bot.diary_entry SET local_date = '2025-12-31' WHERE id = ?", old);

        pressAll("exp:csv:year", 2);
        CapturingTelegramBot.SentDocument document = bot.documents().get(0);
        assertThat(document.caption()).isEqualTo("📤 nutri-track export · This year (2026-01-01 – 2026-12-02)\n"
                + "Diary entries: 1 · recipes: 0 · products: 0");
        Map<String, String> files = ExportFiles.unzip(document.bytes());
        assertThat(ExportFiles.csv(files.get("diary.csv"))).extracting(r -> r.get("entry_id"))
                .containsExactly(String.valueOf(food));
        assertThat(ExportFiles.csv(files.get("recipes.csv"))).isEmpty();
        assertThat(files.get("README.txt")).contains("public domain").doesNotContain("Open Food Facts");
    }

    @Test
    void nothingToExportSendsNoFile() throws Exception {
        pressAll("exp:xlsx:all", 2);
        assertThat(bot.documents()).isEmpty();
        assertThat(bot.edited().get(1).getText()).startsWith("Nothing to export for All time yet");
    }

    @Test
    void longHistoryIsStreamedIntoPartsBelowTheCap() throws Exception {
        profiles.getOrCreate(user);
        int entries = 1200;
        jdbc.update("""
                INSERT INTO nutri_bot.diary_entry (user_id, local_date, meal, food_id, description, grams, kcal,
                    protein, fat, carbs, source, batch_id, created_at)
                SELECT ?, DATE '2026-12-02' - (g / 4), 'lunch', ?, 'Buckwheat groats, roasted, dry ' || g, 50 + g % 7,
                       171.5, 6.6, 1.7, 35.8, 'fdc_sr_legacy', nextval('nutri_bot.diary_batch_seq'),
                       TIMESTAMPTZ '2026-12-02 12:00Z' - g * INTERVAL '6 hours'
                FROM generate_series(1, ?) g""", user, dryBuckwheat, entries);
        long cap = DataSize.ofKilobytes(64).toBytes();
        ExportService small = new ExportService(new ExportRepository(jdbc, new ExportProperties(
                DataSize.ofBytes(cap), 50)), new ExportProperties(DataSize.ofBytes(cap), 50), transactions, texts, clock);

        ExportService.Export csv = small.export(profiles.getOrCreate(user), ExportPeriod.ALL, ExportFormat.CSV,
                Locale.ENGLISH);
        try {
            assertThat(csv.diaryEntries()).isEqualTo(entries);
            assertThat(csv.files()).hasSizeGreaterThan(1);
            List<String> ids = new ArrayList<>();
            for (int i = 0; i < csv.files().size(); i++) {
                Path file = csv.files().get(i);
                assertThat(Files.size(file)).isLessThanOrEqualTo(cap);
                Map<String, String> zip = ExportFiles.unzip(Files.readAllBytes(file));
                assertThat(zip.get("README.txt")).contains("Part " + (i + 1) + " of a split export");
                ExportFiles.csv(zip.get("diary.csv")).forEach(r -> ids.add(r.get("entry_id")));
            }
            assertThat(ids).hasSize(entries).doesNotHaveDuplicates();
            assertThat(ids).isEqualTo(jdbc.queryForList("""
                    SELECT id::text FROM nutri_bot.diary_entry WHERE user_id = ?
                    ORDER BY local_date, created_at, id""", String.class, user));
        } finally {
            ExportService.delete(csv);
        }
        assertThat(csv.files()).noneMatch(Files::exists);

        ExportService.Export xlsx = small.export(profiles.getOrCreate(user), ExportPeriod.LAST_30_DAYS,
                ExportFormat.XLSX, Locale.ENGLISH);
        try {
            assertThat(xlsx.diaryEntries()).isEqualTo(119); // 3 today, then 4 per day for 29 days
            assertThat(xlsx.files()).hasSizeGreaterThan(1);
            int rows = 0;
            for (Path file : xlsx.files()) {
                assertThat(Files.size(file)).isLessThanOrEqualTo(cap);
                try (XSSFWorkbook workbook = ExportFiles.xlsx(Files.readAllBytes(file))) {
                    rows += ExportFiles.rows(workbook.getSheet("diary")).size();
                }
            }
            assertThat(rows).isEqualTo(119);
        } finally {
            ExportService.delete(xlsx);
        }
    }

    // --- fixtures ------------------------------------------------------------------------------------------

    record History(long food, RecipeVersion recipe, long recipeEntry, long off, long label, long quickAdd,
                   long deleted) {
    }

    /**
     * Today (in this order): 70 g dry buckwheat, 250 g of a recipe, 45 g of an OFF product, 2 servings of a label
     * product, a quick add; a deleted entry; entries on 2026-10-01 and 2025-06-01. A second cooking of the recipe.
     */
    private History history() {
        long food = diary.logFood(user, dryBuckwheat, 70, Meal.BREAKFAST).entries().get(0).id();

        recipes.start(user, "Buckwheat with rice");
        recipes.addIngredient(user, dryBuckwheat, 150);
        recipes.addIngredient(user, rawRice, 50);
        recipes.finishIngredients(user);
        RecipeVersion version = recipes.finishCooking(user, 600, true).orElseThrow();
        long recipeEntry = recipes.log(user, RecipeService.cooked(version, 250), Meal.LUNCH).entries().get(0).id();
        recipes.cookAgain(user, version.recipeId()).orElseThrow();
        recipes.finishIngredients(user);
        recipes.finishCooking(user, 520, true).orElseThrow();

        long off = diary.logProduct(user, products.find(new ProductRef.Off("70000000031")).orElseThrow(), 45.0, null,
                Meal.SNACK).entries().get(0).id();
        long productId = barcodes.insertUserProduct(user, "0012345678905", "Granola bar", 40, "g", "1 bar (40g)",
                new Nutrients(450.0, 10.0, 20.0, 60.0, null, null, null),
                new Nutrients(180.0, 4.0, 8.0, 24.0, null, null, null), false);
        long label = diary.logProduct(user, products.find(new ProductRef.Food(productId)).orElseThrow(), null, 2.0,
                Meal.SNACK).entries().get(0).id();
        long quickAdd = diary.logQuickAdd(user, new ParsedInput.QuickAdd(350, 20.0, null, 40.0), Meal.DINNER)
                .entries().get(0).id();
        long deleted = diary.logFood(user, rawRice, 10, Meal.DINNER).entries().get(0).id();
        diary.delete(user, deleted);
        jdbc.update("""
                UPDATE nutri_bot.diary_entry SET created_at = TIMESTAMPTZ '2026-12-02 17:00Z'
                    + (id - (SELECT min(id) FROM nutri_bot.diary_entry WHERE user_id = ?)) * INTERVAL '1 minute'
                WHERE user_id = ?""", user, user);
        long october = diary.logFood(user, rawRice, 30, Meal.LUNCH).entries().get(0).id();
        jdbc.update("UPDATE nutri_bot.diary_entry SET local_date = '2026-10-01' WHERE id = ?", october);
        long lastYear = diary.logFood(user, rawRice, 40, Meal.LUNCH).entries().get(0).id();
        jdbc.update("UPDATE nutri_bot.diary_entry SET local_date = '2025-06-01' WHERE id = ?", lastYear);
        return new History(food, version, recipeEntry, off, label, quickAdd, deleted);
    }

    private void assertSnapshot(Map<String, Object> row, long entryId) {
        assertThat(row.get("item")).isEqualTo(description(entryId));
        for (String[] column : new String[][]{{"kcal", "kcal"}, {"protein_g", "protein"}, {"fat_g", "fat"},
                {"carbs_g", "carbs"}}) {
            assertThat(row.get(column[0])).as(column[0]).isEqualTo(decimal(
                    "SELECT round(" + column[1] + ", 2) FROM nutri_bot.diary_entry WHERE id = ?", entryId));
        }
    }

    private String description(long entryId) {
        return jdbc.queryForObject("SELECT description FROM nutri_bot.diary_entry WHERE id = ?", String.class, entryId);
    }

    private Double decimal(String sql, long id) {
        BigDecimal value = jdbc.queryForObject(sql, BigDecimal.class, id);
        return value == null ? null : value.doubleValue();
    }

    private String plain(String sql, long id) {
        BigDecimal value = jdbc.queryForObject(sql, BigDecimal.class, id);
        return value.setScale(2, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString();
    }

    private long foodId(String source, String ref) {
        return jdbc.queryForObject("SELECT id FROM nutri_bot.food WHERE source = ? AND source_ref = ?", Long.class,
                source, ref);
    }

    private void assertNoTempFilesLeft() throws Exception {
        try (var files = Files.list(Path.of(System.getProperty("java.io.tmpdir")))) {
            assertThat(files.map(p -> p.getFileName().toString()).filter(n -> n.startsWith("nutritrack-export-")))
                    .isEmpty();
        }
    }

    private SendMessage send(String message, String language) throws Exception {
        Update update = text(user, message, language);
        int before = bot.sent().size();
        dispatcher.dispatch(update).get(10, TimeUnit.SECONDS);
        List<SendMessage> sent = bot.sent();
        assertThat(sent).as("replies to %s", message).hasSize(before + 1);
        return sent.get(sent.size() - 1);
    }

    private EditMessageText press(String data) throws Exception {
        return pressAll(data, 1).get(0);
    }

    private List<EditMessageText> pressAll(String data, int edits) throws Exception {
        return pressAll(data, edits, "en");
    }

    /** Presses a button whose screen is edited in place {@code edits} times; nothing new is sent as a message. */
    private List<EditMessageText> pressAll(String data, int edits, String language) throws Exception {
        int before = bot.edited().size();
        int sentBefore = bot.sent().size();
        dispatcher.dispatch(callback(user, data, (int) MESSAGE_IDS.incrementAndGet(), language)).get(30, TimeUnit.SECONDS);
        List<EditMessageText> edited = bot.edited();
        assertThat(edited).as("edits for %s", data).hasSize(before + edits);
        assertThat(bot.sent()).hasSize(sentBefore);
        return edited.subList(before, edited.size());
    }

    private static String button(SendMessage message, String text) {
        return inlineButtons(message).stream().filter(b -> b.getText().equals(text)).findFirst()
                .orElseThrow(() -> new AssertionError("No button " + text)).getCallbackData();
    }

    private static List<InlineKeyboardButton> buttons(EditMessageText edit) {
        InlineKeyboardMarkup markup = edit.getReplyMarkup();
        return markup == null ? List.of() : markup.getKeyboard().stream().flatMap(Collection::stream).toList();
    }
}
