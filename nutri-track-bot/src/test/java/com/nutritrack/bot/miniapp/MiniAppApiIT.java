package com.nutritrack.bot.miniapp;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.nutritrack.bot.core.UpdateDispatcher;
import com.nutritrack.bot.diary.DiaryService;
import com.nutritrack.bot.diary.model.Meal;
import com.nutritrack.bot.diary.profile.UserProfileService;
import com.nutritrack.bot.food.fdc.FdcImporter;
import com.nutritrack.bot.recipe.RecipeService;
import com.nutritrack.bot.recipe.model.RecipeVersion;
import com.nutritrack.bot.support.CapturingTelegramBot;
import com.nutritrack.bot.support.FdcFixtures;
import com.nutritrack.bot.support.TestInitData;
import com.nutritrack.bot.support.TestTelegramConfig;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.telegram.telegrambots.meta.api.methods.send.SendMessage;
import org.telegram.telegrambots.meta.api.objects.replykeyboard.buttons.InlineKeyboardButton;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.io.InputStream;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

import static com.nutritrack.bot.support.Replies.inlineButtons;
import static com.nutritrack.bot.support.TestUpdates.text;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/**
 * Prompt 08 C: the Mini App API over HTTP on real PostgreSQL with the FDC fixtures, every call signed with valid
 * Telegram initData (and refused without). Diary calendar, recipe editor (new draft version from the latest
 * ready one, ready versions unchanged), barcode lookup and photo fallback, settings, static SPA, the "Open app"
 * button in /settings. The clock is fixed at 2026-12-02 17:00 UTC.
 */
@Testcontainers
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "bot.mode=none", "bot.token=" + TestInitData.TOKEN, "off.live.enabled=false",
        "miniapp.url=https://bot.example.com/app/", "miniapp.auth-max-age=1h"})
@Import({TestTelegramConfig.class, MiniAppApiIT.FixedClock.class})
class MiniAppApiIT {

    static final Instant NOW = Instant.parse("2026-12-02T17:00:00Z");
    static final LocalDate TODAY = LocalDate.of(2026, 12, 2); // also in New York (12:00)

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

    private static final AtomicLong USERS = new AtomicLong(15000);
    private static final ObjectMapper JSON = new ObjectMapper();

    @Autowired
    TestRestTemplate http;
    @Autowired
    FdcImporter importer;
    @Autowired
    JdbcTemplate jdbc;
    @Autowired
    DiaryService diary;
    @Autowired
    RecipeService recipes;
    @Autowired
    UserProfileService profiles;
    @Autowired
    UpdateDispatcher dispatcher;
    @Autowired
    CapturingTelegramBot bot;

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

    // --- authentication ------------------------------------------------------------------------------

    @Test
    void everyApiCallNeedsValidInitData() {
        String valid = TestInitData.signed(user, "en", NOW.minusSeconds(10));
        Map<String, String> fields = TestInitData.fields(user, "en", NOW.minusSeconds(10));
        String otherBot = TestInitData.signed("42:other-token", fields);
        String expired = TestInitData.signed(user, "en", NOW.minus(Duration.ofHours(1)).minusSeconds(1));
        String tampered = valid.replace("%22id%22%3A" + user, "%22id%22%3A" + (user + 1));
        String noHash = TestInitData.encode(fields);

        for (String path : List.of("/me", "/diary/month", "/recipes", "/barcode/041143051603")) {
            assertThat(call(HttpMethod.GET, path, null, null).getStatusCode().value()).as(path).isEqualTo(401);
            for (String bad : List.of(otherBot, expired, tampered, noHash, "")) {
                ResponseEntity<String> response = call(HttpMethod.GET, path, "tma " + bad, null);
                assertThat(response.getStatusCode().value()).as(path).isEqualTo(401);
                assertThat(response.getBody()).isEqualTo("{\"error\":\"unauthorized\"}");
            }
            // Only the "tma" scheme carries initData.
            assertThat(call(HttpMethod.GET, path, "Bearer " + valid, null).getStatusCode().value()).isEqualTo(401);
        }
        assertThat(call(HttpMethod.PUT, "/settings", "tma " + tampered, Map.of("unit", "oz")).getStatusCode().value())
                .isEqualTo(401);
        assertThat(profiles.find(user)).isEmpty(); // nothing was created or changed
        assertThat(call(HttpMethod.GET, "/me", "tma " + valid, null).getStatusCode().value()).isEqualTo(200);
    }

    @Test
    void meCreatesTheProfileAndSendsTextsInTheUsersLanguage() {
        JsonNode me = get("/me", "ru");

        assertThat(me.path("userId").asLong()).isEqualTo(user);
        assertThat(me.path("firstName").asText()).isEqualTo("Ann & \"Bo\"");
        assertThat(me.path("lang").asText()).isEqualTo("ru");
        assertThat(me.path("langOverride").isNull()).isTrue();
        assertThat(me.path("timeZone").asText()).isEqualTo("America/New_York");
        assertThat(me.path("unit").asText()).isEqualTo("g");
        assertThat(me.path("trackingMode").asText()).isEqualTo("full");
        assertThat(me.path("today").asText()).isEqualTo("2026-12-02");
        assertThat(me.path("gramsPerOunce").asDouble()).isEqualTo(28.3495);
        assertThat(me.path("texts").path("tab_diary").asText()).isEqualTo("Дневник");
        assertThat(me.path("zones")).hasSize(6);
        assertThat(profiles.find(user)).isPresent();
    }

    // --- settings ------------------------------------------------------------------------------------

    @Test
    void settingsChangeTheSameProfileAsTheChat() {
        JsonNode me = put("/settings", Map.of("lang", "ru", "timeZone", "America/Los_Angeles", "unit", "oz",
                "trackingMode", "lite"));

        assertThat(me.path("lang").asText()).isEqualTo("ru");
        assertThat(me.path("langOverride").asText()).isEqualTo("ru");
        assertThat(me.path("timeZone").asText()).isEqualTo("America/Los_Angeles");
        assertThat(me.path("unit").asText()).isEqualTo("oz");
        assertThat(me.path("trackingMode").asText()).isEqualTo("lite");
        assertThat(me.path("texts").path("save").asText()).isEqualTo("Сохранить");
        assertThat(profiles.find(user)).hasValueSatisfying(p -> {
            assertThat(p.lang()).isEqualTo("ru");
            assertThat(p.zone().getId()).isEqualTo("America/Los_Angeles");
            assertThat(p.displayUnit().dbValue()).isEqualTo("oz");
            assertThat(p.lite()).isTrue();
        });

        // Only given fields change.
        assertThat(put("/settings", Map.of("unit", "g")).path("timeZone").asText()).isEqualTo("America/Los_Angeles");

        for (Map<String, String> bad : List.of(Map.of("timeZone", "Mars/Olympus"), Map.of("lang", "de"),
                Map.of("unit", "lb"), Map.of("trackingMode", "pro"))) {
            ResponseEntity<String> response = call(HttpMethod.PUT, "/settings", auth("en"), bad);
            assertThat(response.getStatusCode().value()).as(bad.toString()).isEqualTo(400);
            assertThat(response.getBody()).startsWith("{\"error\":\"bad_");
        }
    }

    // --- diary ---------------------------------------------------------------------------------------

    @Test
    void calendarShowsDailyTotalsAndDays() {
        profiles.getOrCreate(user);
        long first = diary.logFood(user, dryBuckwheat, 70, Meal.BREAKFAST).entries().get(0).id();
        diary.logFood(user, rawRice, 50, Meal.LUNCH);
        long older = diary.logFood(user, rawRice, 100, Meal.DINNER).entries().get(0).id();
        jdbc.update("UPDATE nutri_bot.diary_entry SET local_date = '2026-12-01' WHERE id = ?", older);
        long november = diary.logFood(user, rawRice, 30, Meal.DINNER).entries().get(0).id();
        jdbc.update("UPDATE nutri_bot.diary_entry SET local_date = '2026-11-30' WHERE id = ?", november);
        long deleted = diary.logFood(user, rawRice, 999, Meal.SNACK).entries().get(0).id();
        diary.delete(user, deleted);

        JsonNode month = get("/diary/month", "en");
        assertThat(month.path("month").asText()).isEqualTo("2026-12");
        assertThat(month.path("today").asText()).isEqualTo("2026-12-02");
        assertThat(month.path("days")).extracting(d -> d.path("date").asText()).containsExactly("2026-12-01", "2026-12-02");
        JsonNode today = month.path("days").get(1);
        assertThat(today.path("entries").asInt()).isEqualTo(2);
        assertThat(today.path("kcal").asDouble()).isCloseTo(sum("kcal", TODAY), within(0.001));
        assertThat(today.path("protein").asDouble()).isCloseTo(sum("protein", TODAY), within(0.001));
        assertThat(get("/diary/month?month=2026-11", "en").path("days")).hasSize(1);
        assertThat(call(HttpMethod.GET, "/diary/month?month=Dec", auth("en"), null).getStatusCode().value()).isEqualTo(400);

        JsonNode day = get("/diary/day?date=2026-12-02", "en");
        assertThat(day.path("entries")).extracting(e -> e.path("meal").asText()).containsExactly("breakfast", "lunch");
        assertThat(day.path("entries").get(0).path("id").asLong()).isEqualTo(first);
        assertThat(day.path("entries").get(0).path("grams").asDouble()).isEqualTo(70.0);
        assertThat(day.path("totals").path("kcal").asDouble()).isCloseTo(sum("kcal", TODAY), within(0.001));
        assertThat(get("/diary/day", "en").path("date").asText()).isEqualTo("2026-12-02");

        assertThat(call(HttpMethod.DELETE, "/diary/entries/" + first, auth("en"), null).getStatusCode().value())
                .isEqualTo(204);
        assertThat(get("/diary/day?date=2026-12-02", "en").path("entries")).hasSize(1);
        assertThat(call(HttpMethod.DELETE, "/diary/entries/" + first, auth("en"), null).getStatusCode().value())
                .isEqualTo(404);
        // Another user's entry is not found.
        assertThat(call(HttpMethod.DELETE, "/diary/entries/" + older, auth(user + 1000, "en"), null)
                .getStatusCode().value()).isEqualTo(404);
    }

    @Test
    void scannedProductsAreLoggedWithASnapshot() {
        get("/me", "en");
        JsonNode off = post("/diary/entries", Map.of("ref", "o70000000031", "servings", 2), 201);
        assertThat(off.path("date").asText()).isEqualTo("2026-12-02");
        JsonNode entry = off.path("entries").get(0);
        assertThat(entry.path("grams").asDouble()).isEqualTo(60.0);
        assertThat(entry.path("servings").asDouble()).isEqualTo(2.0);
        assertThat(entry.path("kcal").asDouble()).isEqualTo(240.0);
        assertThat(entry.path("source").asText()).isEqualTo("off");
        assertThat(entry.path("meal").asText()).isEqualTo("lunch"); // 12:00 in New York

        JsonNode food = post("/diary/entries", Map.of("ref", String.valueOf(dryBuckwheat), "grams", 50, "meal", "snack"), 201);
        assertThat(food.path("entries").get(0).path("meal").asText()).isEqualTo("snack");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM nutri_bot.diary_entry WHERE user_id = ?", Integer.class, user))
                .isEqualTo(2);

        for (Map<String, Object> bad : List.of(Map.<String, Object>of("ref", "o70000000031", "grams", 0),
                Map.<String, Object>of("ref", "x", "grams", 10), Map.<String, Object>of("ref", "1", "grams", 10, "meal", "brunch"),
                Map.<String, Object>of("ref", String.valueOf(dryBuckwheat), "servings", 1))) {
            assertThat(call(HttpMethod.POST, "/diary/entries", auth("en"), bad).getStatusCode().value())
                    .as(bad.toString()).isIn(400, 404);
        }
    }

    @Test
    void calendarAddFoodSearchesAndLogsToTheSelectedDay() {
        get("/me", "en");
        recipes.start(user, "Buckwheat porridge");
        recipes.addIngredient(user, dryBuckwheat, 100);
        recipes.finishIngredients(user);
        RecipeVersion porridge = recipes.finishCooking(user, 300, true).orElseThrow();

        // Live search: the user's recipe first, then reference foods; short queries find nothing.
        JsonNode found = get("/foods/search?q=buckwheat", "en");
        assertThat(found.size()).isGreaterThan(1);
        assertThat(found.get(0).path("kind").asText()).isEqualTo("recipe");
        assertThat(found.get(0).path("recipeId").asLong()).isEqualTo(porridge.recipeId());
        assertThat(found.get(0).path("per100").path("kcal").asDouble())
                .isCloseTo(porridge.per100Cooked().kcal(), within(0.001));
        JsonNode food = found.get(1);
        assertThat(food.path("kind").asText()).isEqualTo("food");
        assertThat(food.path("ref").asText()).isNotEmpty();
        assertThat(get("/foods/search?q=b", "en")).isEmpty();
        assertThat(get("/foods/search?q=", "en")).isEmpty();
        assertThat(get("/foods/recent", "en")).isEmpty();

        // The card of a chosen product: an Open Food Facts product has a label serving.
        JsonNode card = get("/foods/product?ref=o70000000031", "en");
        assertThat(card.path("name").asText()).isEqualTo("Test oat bites");
        assertThat(card.path("serving").path("size").asDouble()).isEqualTo(30.0);
        assertThat(card.path("gtin").isNull()).isTrue();
        assertThat(call(HttpMethod.GET, "/foods/product?ref=x", auth("en"), null).getStatusCode().value()).isEqualTo(400);

        // Logging to the selected (past) day, with the meal chosen in the panel.
        JsonNode logged = post("/diary/entries", Map.of("ref", food.path("ref").asText(), "grams", 80, "meal", "dinner",
                "date", "2026-11-28"), 201);
        assertThat(logged.path("date").asText()).isEqualTo("2026-11-28");
        assertThat(logged.path("entries").get(0).path("meal").asText()).isEqualTo("dinner");
        assertThat(get("/diary/day?date=2026-11-28", "en").path("entries")).hasSize(1);
        assertThat(get("/diary/day?date=" + TODAY, "en").path("entries")).isEmpty();

        // A recipe by cooked grams: that version's share of the pot.
        JsonNode recipe = post("/diary/entries", Map.of("recipeId", porridge.recipeId(), "grams", 150,
                "meal", "breakfast", "date", TODAY.toString()), 201);
        JsonNode recipeEntry = recipe.path("entries").get(0);
        assertThat(recipeEntry.path("grams").asDouble()).isEqualTo(150.0);
        assertThat(recipeEntry.path("kcal").asDouble()).isCloseTo(porridge.totals().kcal() / 2, within(0.01));

        // Recent: newest first, with the last amount.
        JsonNode recent = get("/foods/recent", "en");
        assertThat(recent).extracting(r -> r.path("kind").asText()).containsExactly("recipe", "food");
        assertThat(recent.get(0).path("lastGrams").asDouble()).isEqualTo(150.0);
        assertThat(recent.get(1).path("lastGrams").asDouble()).isEqualTo(80.0);

        // Never ahead of the user's today, not more than a year back, not another user's recipe.
        for (Map<String, Object> bad : List.of(
                Map.<String, Object>of("ref", food.path("ref").asText(), "grams", 10, "date", TODAY.plusDays(1).toString()),
                Map.<String, Object>of("ref", food.path("ref").asText(), "grams", 10, "date", TODAY.minusDays(400).toString()),
                Map.<String, Object>of("ref", food.path("ref").asText(), "grams", 10, "date", "28.11.2026"),
                Map.<String, Object>of("recipeId", porridge.recipeId(), "grams", 0))) {
            assertThat(call(HttpMethod.POST, "/diary/entries", auth("en"), bad).getStatusCode().value())
                    .as(bad.toString()).isEqualTo(400);
        }
        assertThat(call(HttpMethod.POST, "/diary/entries", auth(user + 1000, "en"),
                Map.of("recipeId", porridge.recipeId(), "grams", 100)).getStatusCode().value()).isEqualTo(404);
    }

    // --- recipes -------------------------------------------------------------------------------------

    @Test
    void editingARecipeCreatesANewVersionAndNeverChangesReadyOnes() {
        long pot = recipes.addCookware(user, "Big pot", 1000);
        recipes.start(user, "Buckwheat with rice");
        recipes.addIngredient(user, dryBuckwheat, 150);
        recipes.addIngredient(user, rawRice, 50);
        recipes.finishIngredients(user);
        RecipeVersion v1 = recipes.finishCooking(user, 600, true).orElseThrow();
        String v1Before = versionRow(v1.id());

        JsonNode list = get("/recipes", "en");
        assertThat(list.path("recipes")).extracting(r -> r.path("name").asText()).containsExactly("Buckwheat with rice");
        assertThat(list.path("draft").isNull()).isTrue();

        JsonNode detail = get("/recipes/" + v1.recipeId(), "en");
        assertThat(detail.path("versions")).hasSize(1);
        assertThat(detail.path("versions").get(0).path("status").asText()).isEqualTo("ready");
        JsonNode readyVersion = get("/recipes/" + v1.recipeId() + "/versions/" + v1.id(), "en");
        assertThat(readyVersion.path("ingredients")).extracting(i -> i.path("grams").asDouble()).containsExactly(150.0, 50.0);
        assertThat(readyVersion.path("cookedWeightGrams").asDouble()).isEqualTo(600.0);
        assertThat(readyVersion.path("per100Cooked").path("kcal").asDouble())
                .isCloseTo(v1.per100Cooked().kcal(), within(0.001));

        // No unfinished version yet: the draft endpoints refuse (ready versions are not reachable through them).
        long ingredientOfV1 = readyVersion.path("ingredients").get(0).path("id").asLong();
        ResponseEntity<String> refused = call(HttpMethod.PUT, "/recipes/draft/ingredients/" + ingredientOfV1,
                auth("en"), Map.of("grams", 1));
        assertThat(refused.getStatusCode().value()).isEqualTo(409);
        assertThat(refused.getBody()).isEqualTo("{\"error\":\"no_draft\"}");
        assertThat(call(HttpMethod.GET, "/recipes/draft", auth("en"), null).getStatusCode().value()).isEqualTo(204);

        // Edit → a draft version 2 with the same ingredients.
        JsonNode draft = post("/recipes/" + v1.recipeId() + "/edit", Map.of(), 201);
        assertThat(draft.path("versionNo").asInt()).isEqualTo(2);
        assertThat(draft.path("status").asText()).isEqualTo("draft");
        assertThat(draft.path("ingredients")).extracting(i -> i.path("foodId").asLong()).containsExactly(dryBuckwheat, rawRice);
        long buckwheatLine = draft.path("ingredients").get(0).path("id").asLong();
        long riceLine = draft.path("ingredients").get(1).path("id").asLong();
        assertThat(buckwheatLine).isNotEqualTo(ingredientOfV1);
        assertThat(get("/recipes", "en").path("draft").path("versionNo").asInt()).isEqualTo(2);

        draft = put("/recipes/draft/ingredients/" + buckwheatLine, Map.of("grams", 200));
        assertThat(draft.path("ingredients").get(0).path("grams").asDouble()).isEqualTo(200.0);
        draft = delete("/recipes/draft/ingredients/" + riceLine);
        assertThat(draft.path("ingredients")).hasSize(1);
        draft = post("/recipes/draft/ingredients", Map.of("foodId", rawRice, "grams", 80), 200);
        assertThat(draft.path("ingredients")).extracting(i -> i.path("grams").asDouble()).containsExactly(200.0, 80.0);
        // A v1 ingredient id does not belong to the draft.
        assertThat(call(HttpMethod.PUT, "/recipes/draft/ingredients/" + ingredientOfV1, auth("en"), Map.of("grams", 5))
                .getStatusCode().value()).isEqualTo(404);
        assertThat(call(HttpMethod.POST, "/recipes/draft/ingredients", auth("en"), Map.of("foodId", -1, "grams", 5))
                .getStatusCode().value()).isEqualTo(400);

        // Gross weight not above the tare → 400; then cooked in the pot.
        ResponseEntity<String> light = call(HttpMethod.POST, "/recipes/draft/cook", auth("en"),
                Map.of("weightGrams", 900, "cookwareId", pot));
        assertThat(light.getStatusCode().value()).isEqualTo(400);
        assertThat(light.getBody()).isEqualTo("{\"error\":\"weight_not_above_tare\"}");
        JsonNode ready = post("/recipes/draft/cook", Map.of("weightGrams", 1700, "cookwareId", pot), 200);
        assertThat(ready.path("status").asText()).isEqualTo("ready");
        assertThat(ready.path("versionNo").asInt()).isEqualTo(2);
        assertThat(ready.path("cookedWeightGrams").asDouble()).isEqualTo(700.0);
        assertThat(ready.path("tareGrams").asDouble()).isEqualTo(1000.0);
        assertThat(ready.path("rawTotalGrams").asDouble()).isEqualTo(280.0);
        RecipeVersion v2 = recipes.version(user, ready.path("id").asLong()).orElseThrow();
        assertThat(ready.path("totals").path("kcal").asDouble()).isCloseTo(v2.totals().kcal(), within(0.001));

        // Version 1 is exactly as it was; the chat sees version 2 as the latest.
        assertThat(versionRow(v1.id())).isEqualTo(v1Before);
        assertThat(get("/recipes/" + v1.recipeId() + "/versions/" + v1.id(), "en").path("ingredients"))
                .extracting(i -> i.path("grams").asDouble()).containsExactly(150.0, 50.0);
        assertThat(recipes.latest(user, v1.recipeId())).hasValueSatisfying(v -> assertThat(v.versionNo()).isEqualTo(2));
        assertThat(get("/recipes/" + v1.recipeId(), "en").path("versions")).extracting(v -> v.path("versionNo").asInt())
                .containsExactly(2, 1);
        assertThat(call(HttpMethod.DELETE, "/recipes/draft/ingredients/" + buckwheatLine, auth("en"), null)
                .getStatusCode().value()).isEqualTo(409);

        // Another user cannot see the recipe.
        assertThat(call(HttpMethod.GET, "/recipes/" + v1.recipeId(), auth(user + 1000, "en"), null).getStatusCode().value())
                .isEqualTo(404);
    }

    @Test
    void newRecipeIngredientSearchAndWeightOnlyRecipes() {
        JsonNode foods = get("/recipes/foods?q=buckwheat", "en");
        assertThat(foods.size()).isGreaterThan(0);
        assertThat(foods.get(0).path("state").asText()).isNotEqualTo("cooked"); // raw/dry preferred, as in the chat
        assertThat(get("/recipes/foods?q=b", "en")).isEmpty();

        JsonNode draft = post("/recipes", Map.of("name", "  Plov  "), 201);
        assertThat(draft.path("recipeName").asText()).isEqualTo("Plov");
        assertThat(draft.path("ingredients")).isEmpty();
        assertThat(call(HttpMethod.POST, "/recipes", auth("en"), Map.of("name", " ")).getStatusCode().value()).isEqualTo(400);

        // No ingredients: a weight-only recipe needs the raw weight.
        assertThat(call(HttpMethod.POST, "/recipes/draft/cook", auth("en"), Map.of("weightGrams", 500))
                .getStatusCode().value()).isEqualTo(400);
        JsonNode ready = post("/recipes/draft/cook", Map.of("weightGrams", 500, "rawGrams", 200), 200);
        assertThat(ready.path("weightOnly").asBoolean()).isTrue();
        assertThat(ready.path("rawTotalGrams").asDouble()).isEqualTo(200.0);
        assertThat(ready.path("cookedWeightGrams").asDouble()).isEqualTo(500.0);
        assertThat(ready.path("totals").isNull()).isTrue();

        // Discarding a draft of a new recipe removes the recipe (as /cancel in the chat).
        long recipeId = post("/recipes", Map.of("name", "Soup"), 201).path("recipeId").asLong();
        assertThat(call(HttpMethod.DELETE, "/recipes/draft", auth("en"), null).getStatusCode().value()).isEqualTo(204);
        assertThat(call(HttpMethod.GET, "/recipes/" + recipeId, auth("en"), null).getStatusCode().value()).isEqualTo(404);
    }

    // --- barcode -------------------------------------------------------------------------------------

    @Test
    void barcodeLookupAndPhotoFallback() throws Exception {
        JsonNode off = get("/barcode/0070000000031", "en");
        assertThat(off.path("found").asBoolean()).isTrue();
        assertThat(off.path("ref").asText()).isEqualTo("o70000000031");
        assertThat(off.path("source").asText()).isEqualTo("off");
        assertThat(off.path("attribution").asText()).isEqualTo("Data: Open Food Facts (ODbL)");
        assertThat(off.path("serving").path("size").asDouble()).isEqualTo(30.0);

        JsonNode missing = get("/barcode/012345678905", "en");
        assertThat(missing.path("found").asBoolean()).isFalse();
        assertThat(missing.path("gtin").asText()).isEqualTo("0012345678905");
        assertThat(call(HttpMethod.GET, "/barcode/12ab", auth("en"), null).getStatusCode().value()).isEqualTo(400);

        // Photo fallback: the same decoder as chat photos; a UPC-A of an FDC Branded product.
        ResponseEntity<String> photo = upload("upca-sharp.jpg");
        assertThat(photo.getStatusCode().value()).isEqualTo(200);
        JsonNode raisins = JSON.readTree(photo.getBody());
        assertThat(raisins.path("gtin").asText()).isEqualTo("0041143051603");
        assertThat(raisins.path("source").asText()).isEqualTo("fdc_branded");
        assertThat(raisins.path("name").asText()).containsIgnoringCase("raisins");
        assertThat(raisins.path("attribution").isNull()).isTrue();

        ResponseEntity<String> none = upload("no-barcode.jpg");
        assertThat(none.getStatusCode().value()).isEqualTo(422);
        assertThat(none.getBody()).isEqualTo("{\"error\":\"no_barcode\"}");
    }

    // --- static SPA and chat button ------------------------------------------------------------------

    @Test
    void servesTheSpaWithoutAuthentication() {
        ResponseEntity<String> index = http.getForEntity("/app/", String.class);
        assertThat(index.getStatusCode().value()).isEqualTo(200);
        assertThat(index.getBody()).contains("https://telegram.org/js/telegram-web-app.js").contains("/app/assets/");
        assertThat(index.getHeaders().getCacheControl()).contains("no-cache");
        assertThat(http.getForEntity("/app/index.html", String.class).getStatusCode().value()).isEqualTo(200);

        String wasm = assetName(".wasm");
        ResponseEntity<byte[]> module = http.getForEntity("/app/assets/" + wasm, byte[].class);
        assertThat(module.getStatusCode().value()).isEqualTo(200);
        assertThat(module.getHeaders().getContentType()).hasToString("application/wasm");
        assertThat(module.getHeaders().getCacheControl()).contains("max-age=31536000");
    }

    @Test
    void settingsInTheChatOfferTheMiniAppWhenConfigured() throws Exception {
        int before = bot.sent().size();
        dispatcher.dispatch(text(user, "/settings", "en")).get(10, TimeUnit.SECONDS);
        SendMessage settings = bot.sent().get(before);

        InlineKeyboardButton open = inlineButtons(settings).stream().filter(b -> b.getWebApp() != null).findFirst()
                .orElseThrow(() -> new AssertionError("no web_app button"));
        assertThat(open.getText()).isEqualTo("Open app");
        assertThat(open.getWebApp().getUrl()).isEqualTo("https://bot.example.com/app/");
    }

    // --- helpers -------------------------------------------------------------------------------------

    private String auth(String language) {
        return auth(user, language);
    }

    private static String auth(long userId, String language) {
        return "tma " + TestInitData.signed(userId, language, NOW.minusSeconds(5));
    }

    private ResponseEntity<String> call(HttpMethod method, String path, String authorization, Object body) {
        HttpHeaders headers = new HttpHeaders();
        if (authorization != null) {
            headers.set(HttpHeaders.AUTHORIZATION, authorization);
        }
        headers.setContentType(MediaType.APPLICATION_JSON);
        return http.exchange("/api/miniapp" + path, method, new HttpEntity<>(body, headers), String.class);
    }

    private JsonNode get(String path, String language) {
        return ok(call(HttpMethod.GET, path, auth(language), null), 200);
    }

    private JsonNode put(String path, Object body) {
        return ok(call(HttpMethod.PUT, path, auth("en"), body), 200);
    }

    private JsonNode post(String path, Object body, int status) {
        return ok(call(HttpMethod.POST, path, auth("en"), body), status);
    }

    private JsonNode delete(String path) {
        return ok(call(HttpMethod.DELETE, path, auth("en"), null), 200);
    }

    private static JsonNode ok(ResponseEntity<String> response, int status) {
        assertThat(response.getStatusCode().value()).as(response.getBody()).isEqualTo(status);
        try {
            return JSON.readTree(response.getBody());
        } catch (Exception e) {
            throw new AssertionError(e);
        }
    }

    private ResponseEntity<String> upload(String fixture) throws Exception {
        byte[] bytes;
        try (InputStream in = getClass().getResourceAsStream("/barcodes/" + fixture)) {
            bytes = in.readAllBytes();
        }
        MultiValueMap<String, Object> form = new LinkedMultiValueMap<>();
        form.add("image", new ByteArrayResource(bytes) {
            @Override
            public String getFilename() {
                return fixture;
            }
        });
        HttpHeaders headers = new HttpHeaders();
        headers.set(HttpHeaders.AUTHORIZATION, auth("en"));
        headers.setContentType(MediaType.MULTIPART_FORM_DATA);
        return http.exchange("/api/miniapp/barcode/decode", HttpMethod.POST, new HttpEntity<>(form, headers), String.class);
    }

    private static String assetName(String suffix) {
        try (var files = java.nio.file.Files.list(java.nio.file.Path.of("src/main/resources/static/app/assets"))) {
            return files.map(p -> p.getFileName().toString()).filter(n -> n.endsWith(suffix)).findFirst().orElseThrow();
        } catch (java.io.IOException e) {
            throw new AssertionError(e);
        }
    }

    private double sum(String column, LocalDate date) {
        return jdbc.queryForObject("SELECT sum(" + column + ") FROM nutri_bot.diary_entry WHERE user_id = ? AND local_date = ?"
                + " AND deleted_at IS NULL", Double.class, user, java.sql.Date.valueOf(date));
    }

    private String versionRow(long versionId) {
        return jdbc.queryForObject("""
                SELECT concat_ws('|', v.status, v.raw_total_g, v.cooked_weight_g, v.kcal_total, v.kcal_100g_cooked,
                    (SELECT string_agg(i.food_id || ':' || i.raw_grams, ',' ORDER BY i.id)
                     FROM nutri_bot.recipe_ingredient i WHERE i.recipe_version_id = v.id))
                FROM nutri_bot.recipe_version v WHERE v.id = ?""", String.class, versionId);
    }

    private long foodId(String source, String ref) {
        return jdbc.queryForObject("SELECT id FROM nutri_bot.food WHERE source = ? AND source_ref = ?", Long.class,
                source, ref);
    }
}
