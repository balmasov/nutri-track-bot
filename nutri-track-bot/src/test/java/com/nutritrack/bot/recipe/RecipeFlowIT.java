package com.nutritrack.bot.recipe;

import com.nutritrack.bot.core.UpdateDispatcher;
import com.nutritrack.bot.food.fdc.FdcImporter;
import com.nutritrack.bot.support.CapturingTelegramBot;
import com.nutritrack.bot.support.FdcFixtures;
import com.nutritrack.bot.support.TestTelegramConfig;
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
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.telegram.telegrambots.meta.api.methods.send.SendMessage;
import org.telegram.telegrambots.meta.api.methods.updatingmessages.EditMessageText;
import org.telegram.telegrambots.meta.api.objects.Update;
import org.telegram.telegrambots.meta.api.objects.replykeyboard.InlineKeyboardMarkup;
import org.telegram.telegrambots.meta.api.objects.replykeyboard.buttons.InlineKeyboardButton;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

import static com.nutritrack.bot.support.Replies.inlineButtons;
import static com.nutritrack.bot.support.TestUpdates.callback;
import static com.nutritrack.bot.support.TestUpdates.text;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

/**
 * Batch recipes end to end on real PostgreSQL with the FDC fixtures: create a recipe from three
 * ingredients, weigh it in a pot, log it three ways, cook again and edit (new versions; logged entries
 * keep their values), single-ingredient yields, search/Recent ranking, archive and cancel.
 * The clock is fixed at 2026-12-02 12:00 in New York (default meal: lunch).
 */
@Testcontainers
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
@SpringBootTest(properties = {"bot.mode=none", "off.live.enabled=false"})
@Import({TestTelegramConfig.class, RecipeFlowIT.FixedClock.class})
class RecipeFlowIT {

    static final Instant NOW = Instant.parse("2026-12-02T17:00:00Z");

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

    private static final AtomicLong USERS = new AtomicLong(9000);
    private static final AtomicLong MESSAGE_IDS = new AtomicLong(900);

    @Autowired
    FdcImporter importer;
    @Autowired
    UpdateDispatcher dispatcher;
    @Autowired
    CapturingTelegramBot bot;
    @Autowired
    JdbcTemplate jdbc;

    long user;

    @BeforeAll
    void importFixtures() throws Exception {
        importer.importAll(FdcFixtures.all());
    }

    @BeforeEach
    void newUser() {
        user = USERS.incrementAndGet();
        bot.clear();
    }

    @Test
    void buckwheatWithChickenFromThreeIngredientsLoggedThreeWaysThenCookedAgain() throws Exception {
        // A pot with its empty weight
        SendMessage cookware = send("/cookware");
        assertThat(cookware.getText()).startsWith("No cookware yet.");
        assertThat(click(cookware, "➕ Add pot").getText()).startsWith("Send the pot's name and its empty weight");
        assertThat(send("Big pot 1250 g").getText())
                .isEqualTo("Saved: Big pot (1250 g).\n\nYour cookware (empty weight):\n• Big pot — 1250 g");

        // New recipe: name → three ingredients (raw/dry preferred) → Done → pot → gross weight
        SendMessage recipes = send("Recipes");
        assertThat(click(recipes, "➕ New recipe").getText()).startsWith("What are you cooking?");
        SendMessage ingredients = send("Buckwheat with chicken");
        assertThat(ingredients.getText()).startsWith("Now send the ingredients one by one")
                .contains("Buckwheat with chicken — ingredients (0):");

        SendMessage buckwheat = send("гречка 200 г");
        assertThat(buckwheat.getText()).startsWith("Added: Buckwheat groats, roasted, dry · dry — 200 g");
        SendMessage chickenChoices = send("chicken breast 300 g");
        assertThat(chickenChoices.getText()).isEqualTo("Which food is \"chicken breast\"?");
        EditMessageText chicken = press(inlineButtons(chickenChoices).stream()
                .filter(b -> b.getText().startsWith("Chicken, breast, boneless, skinless, raw")).findFirst().orElseThrow()
                .getCallbackData());
        assertThat(chicken.getText()).startsWith("Added: Chicken, breast, boneless, skinless, raw · raw — 300 g");
        SendMessage hummus = send("hummus 50 g");
        assertThat(hummus.getText()).startsWith("Added: Hummus, commercial — 50 g")
                .contains("Buckwheat with chicken — ingredients (3):");

        EditMessageText weighing = press(button(hummus, "✅ Done").getCallbackData());
        assertThat(weighing.getText()).isEqualTo(
                "Weigh the cooked Buckwheat with chicken without the pot and send the weight, e.g. 1000 g.");
        EditMessageText inPot = press(button(weighing, "🍳 Big pot (1250 g)").getCallbackData());
        assertThat(inPot.getText()).isEqualTo("Weigh Buckwheat with chicken in Big pot and send the total weight; "
                + "the pot's 1250 g is subtracted. E.g. 2250 g.");
        assertThat(send("1000").getText()).startsWith("I'm sorry, but it seems you made a mistake.")
                .contains("That is not more than the empty Big pot (1250 g).");
        SendMessage card = send("2350");

        Map<String, Object> v1 = version(1);
        double totalKcal = expectedTotal("kcal_100g");
        assertThat(number(v1, "raw_total_g")).isEqualTo(550);
        assertThat(number(v1, "cooked_weight_g")).isEqualTo(1100);
        assertThat(number(v1, "gross_weight_g")).isEqualTo(2350);
        assertThat(number(v1, "tare_g")).isEqualTo(1250);
        assertThat(number(v1, "kcal_total")).isCloseTo(totalKcal, within(1e-6));
        assertThat(number(v1, "protein_total")).isCloseTo(expectedTotal("protein_100g"), within(1e-6));
        assertThat(number(v1, "kcal_100g_cooked")).isCloseTo(totalKcal / 1100 * 100, within(1e-6));
        assertThat(v1).containsEntry("status", "ready").containsEntry("weight_only", false);
        assertThat(card.getText()).startsWith("Buckwheat with chicken · version 1\nPer 100 g cooked: "
                        + Math.round(totalKcal / 11) + " kcal · protein ")
                .contains("\nPot: 1100 g cooked from 550 g raw\nWhole pot: " + Math.round(totalKcal) + " kcal",
                        "\nIngredients: Buckwheat groats, roasted, dry 200 g; Chicken, breast, boneless, skinless, raw 300 g; "
                                + "Hummus, commercial 50 g",
                        "Add any oil you cook with as an ingredient.");
        assertThat(inlineButtons(card)).extracting(InlineKeyboardButton::getText).containsExactly(
                "🍽 Log portion", "🔁 Cook again", "✏️ Edit", "🗄 Archive", "◀ Recipes");
        // three different foods: no learned yield
        assertThat(count("SELECT count(*) FROM nutri_bot.user_yield WHERE user_id = ?")).isZero();

        // 1) 250 g cooked
        EditMessageText logMenu = press(button(card, "🍽 Log portion").getCallbackData());
        assertThat(logMenu.getText()).isEqualTo("Buckwheat with chicken: how much did you eat? Tap a part of the pot "
                + "(1100 g) or enter grams. Logged to Lunch.");
        assertThat(buttons(logMenu)).extracting(InlineKeyboardButton::getText)
                .containsExactly("¼", "⅓", "½", "1", "Cooked grams…", "Raw-equivalent grams…", "◀ Back");
        assertThat(click(logMenu, "Cooked grams…").getText())
                .isEqualTo("How much cooked Buckwheat with chicken did you eat? Send the weight, e.g. 250 g.");
        SendMessage cooked = send("250");
        assertThat(cooked.getText()).isEqualTo("✅ Logged to Lunch:\n• Buckwheat with chicken — 250 g · "
                + Math.round(totalKcal * 250 / 1100) + " kcal\n\nToday so far: " + Math.round(totalKcal * 250 / 1100) + " kcal");
        Map<String, Object> entry = lastEntry();
        assertThat(number(entry, "kcal")).isCloseTo(totalKcal * 250 / 1100, within(1e-6));
        assertThat(number(entry, "grams")).isEqualTo(250);
        assertThat(entry).containsEntry("source", "user").containsEntry("food_id", null)
                .containsEntry("recipe_version_id", v1.get("id"));

        // 2) 70 g raw-equivalent = 70 / 550 of the pot = 140 g cooked (the original bot's formula)
        click(logMenu, "Raw-equivalent grams…");
        SendMessage raw = send("70");
        assertThat(raw.getText()).startsWith("✅ Logged to Lunch:\n• Buckwheat with chicken — 140 g · ")
                .endsWith("\n70 g raw → you need 140 g of cooked Buckwheat with chicken.");
        assertThat(number(lastEntry(), "kcal")).isCloseTo(totalKcal * 70 / 550, within(1e-6));
        assertThat(number(lastEntry(), "grams")).isCloseTo(140, within(1e-9));

        // 3) a quarter of the pot, one tap
        SendMessage quarter = click(logMenu, "¼");
        assertThat(quarter.getText()).startsWith("✅ Logged to Lunch:\n• Buckwheat with chicken — 275 g · ");
        assertThat(number(lastEntry(), "kcal")).isCloseTo(totalKcal / 4, within(1e-6));

        // Free text with the recipe's name: a draft card of cooked grams; "raw" means raw-equivalent
        SendMessage draft = send("buckwheat with chicken 300");
        assertThat(draft.getText()).startsWith("Buckwheat with chicken · cooked\n300 g · Lunch\n"
                + Math.round(totalKcal * 300 / 1100) + " kcal");
        EditMessageText logged = press(button(draft, "✅ Log").getCallbackData());
        assertThat(logged.getText()).startsWith("✅ Logged to Lunch:\n• Buckwheat with chicken — 300 g");
        assertThat(send("buckwheat with chicken raw 55 g").getText())
                .startsWith("Buckwheat with chicken · cooked\n110 g · Lunch\n")
                .contains("\n55 g raw → you need 110 g of cooked Buckwheat with chicken.");

        // The user's recipe ranks first in search and is on Recent / the main menu
        SendMessage search = send("/food buckwheat");
        assertThat(inlineButtons(search).get(0).getText()).startsWith("🍲 Buckwheat with chicken · ");
        SendMessage recent = send("Recent");
        InlineKeyboardButton again = inlineButtons(recent).stream()
                .filter(b -> b.getText().startsWith("★ Buckwheat with chicken · ")).findFirst().orElseThrow();
        assertThat(click(recent, again.getText()).getText()).startsWith("✅ Logged to Lunch:\n• Buckwheat with chicken — 300 g");

        long v1Entries = count("SELECT count(*) FROM nutri_bot.diary_entry WHERE user_id = ? AND deleted_at IS NULL");
        double v1Kcal = decimal("SELECT sum(kcal) FROM nutri_bot.diary_entry WHERE user_id = ? AND deleted_at IS NULL");

        // Cook again: same ingredients, same pot; only the new weight (2 interactions)
        SendMessage cookAgain = click(card, "🔁 Cook again");
        assertThat(cookAgain.getText()).isEqualTo("Buckwheat with chicken — cooking again (version 2).\n"
                + "Ingredients: Buckwheat groats, roasted, dry 200 g; Chicken, breast, boneless, skinless, raw 300 g; "
                + "Hummus, commercial 50 g\n\n"
                + "Weigh Buckwheat with chicken in Big pot and send the total weight; the pot's 1250 g is subtracted. E.g. 2250 g.");
        assertThat(inlineButtons(cookAgain)).extracting(InlineKeyboardButton::getText)
                .contains("No pot: I'll send the net weight", "Same as last time: 1100 g", "✏️ Ingredients");
        SendMessage card2 = send("2250");
        assertThat(card2.getText()).startsWith("Buckwheat with chicken · version 2\nPer 100 g cooked: "
                + Math.round(totalKcal / 10) + " kcal").contains("\nPot: 1000 g cooked from 550 g raw");
        Map<String, Object> v2 = version(2);
        assertThat(number(v2, "kcal_100g_cooked")).isCloseTo(totalKcal / 10, within(1e-6));

        // Historic entries keep their version and values; new logs use the new version
        assertThat(count("SELECT count(*) FROM nutri_bot.diary_entry WHERE user_id = ? AND recipe_version_id = "
                + v1.get("id"))).isEqualTo(v1Entries);
        assertThat(decimal("SELECT sum(kcal) FROM nutri_bot.diary_entry WHERE user_id = ? AND deleted_at IS NULL"))
                .isCloseTo(v1Kcal, within(1e-6));
        click(press(button(card2, "🍽 Log portion").getCallbackData()), "Cooked grams…");
        send("250");
        assertThat(lastEntry()).containsEntry("recipe_version_id", v2.get("id"));
        assertThat(number(lastEntry(), "kcal")).isCloseTo(totalKcal * 250 / 1000, within(1e-6));

        // A ready version cannot be changed
        assertThatThrownBy(() -> jdbc.update("UPDATE nutri_bot.recipe_version SET cooked_weight_g = 1 WHERE id = ?",
                v1.get("id"))).isInstanceOf(DataAccessException.class);
        assertThatThrownBy(() -> jdbc.update("DELETE FROM nutri_bot.recipe_ingredient WHERE recipe_version_id = ?",
                v1.get("id"))).isInstanceOf(DataAccessException.class);
    }

    @Test
    void editCreatesANewVersionAndSameWeightFinishesIt() throws Exception {
        SendMessage card = createRecipe("Buckwheat porridge", List.of("гречка 100 г", "кефир 200 g"), "900");
        assertThat(card.getText()).startsWith("Buckwheat porridge · version 1");

        SendMessage edit = click(card, "✏️ Edit");
        assertThat(edit.getText()).startsWith("Editing Buckwheat porridge (new version 2)")
                .contains("Buckwheat porridge — ingredients (2):");
        EditMessageText editor = press(inlineButtons(edit).stream().filter(b -> b.getText().startsWith("✏️ Buckwheat"))
                .findFirst().orElseThrow().getCallbackData());
        assertThat(editor.getText()).startsWith("Buckwheat groats, roasted, dry · dry\n100 g\n");
        EditMessageText plus = press(button(editor, "+50 g").getCallbackData());
        assertThat(plus.getText()).startsWith("Buckwheat groats, roasted, dry · dry\n150 g\n");
        EditMessageText list = press(button(plus, "◀ Back").getCallbackData());
        EditMessageText weighing = press(button(list, "✅ Done").getCallbackData());
        EditMessageText card2 = press(button(weighing, "Same as last time: 900 g").getCallbackData());
        assertThat(card2.getText()).startsWith("Buckwheat porridge · version 2").contains("\nPot: 900 g cooked from 350 g raw");
        assertThat(jdbc.queryForList("""
                        SELECT i.raw_grams FROM nutri_bot.recipe_ingredient i JOIN nutri_bot.recipe_version v
                          ON v.id = i.recipe_version_id JOIN nutri_bot.recipe r ON r.id = v.recipe_id
                        WHERE r.user_id = ? ORDER BY v.version_no, i.id""", Double.class, user))
                .containsExactly(100.0, 200.0, 150.0, 200.0);
        assertThat(userStep()).isEqualTo("STEEPLES");
    }

    @Test
    void singleIngredientRecipeRecordsTheMeasuredYield() throws Exception {
        SendMessage card = createRecipe("Buckwheat", List.of("buckwheat dry 100 g"), "280");
        assertThat(card.getText()).contains("\nPot: 280 g cooked from 100 g raw");

        Map<String, Object> yield = jdbc.queryForMap("""
                SELECT y.factor, f.name_en, y.method FROM nutri_bot.user_yield y JOIN nutri_bot.food f ON f.id = y.food_id
                WHERE y.user_id = ?""", user);
        assertThat(number(yield, "factor")).isCloseTo(2.8, within(1e-9));
        assertThat(yield).containsEntry("name_en", "Buckwheat groats, roasted, dry").containsEntry("method", null);
    }

    @Test
    void archiveHidesTheRecipeAndCancelDropsADraft() throws Exception {
        SendMessage card = createRecipe("Kefir bowl", List.of("кефир 300 g"), "300");
        EditMessageText archived = press(button(card, "🗄 Archive").getCallbackData());
        assertThat(archived.getText()).endsWith("Archived: it is no longer shown in Recipes, Recent and search. "
                + "Entries in your diary stay.");
        assertThat(send("Recipes").getText()).startsWith("No recipes yet.");
        assertThat(send("kefir bowl 100").getText()).doesNotContain("Kefir bowl");

        click(send("Recipes"), "➕ New recipe");
        send("Soup");
        send("кефир 100 g");
        assertThat(send("/cancel").getText()).isEqualTo("You can start over now!");
        assertThat(count("SELECT count(*) FROM nutri_bot.recipe WHERE user_id = ? AND name = 'Soup'")).isZero();
        assertThat(userStep()).isEqualTo("STEEPLES");
    }

    // --- helpers -------------------------------------------------------------------------------------

    /** New recipe with the given ingredient texts and net cooked weight; returns its card. */
    private SendMessage createRecipe(String name, List<String> ingredients, String netWeight) throws Exception {
        click(send("Recipes"), "➕ New recipe");
        SendMessage last = send(name);
        for (String ingredient : ingredients) {
            last = send(ingredient);
            assertThat(last.getText()).startsWith("Added: ");
        }
        press(button(last, "✅ Done").getCallbackData());
        return send(netWeight);
    }

    private Map<String, Object> version(int versionNo) {
        return jdbc.queryForMap("""
                SELECT v.* FROM nutri_bot.recipe_version v JOIN nutri_bot.recipe r ON r.id = v.recipe_id
                WHERE r.user_id = ? AND v.version_no = ?""", user, versionNo);
    }

    /** Σ grams × value per 100 g of the three ingredients of the first test. */
    private double expectedTotal(String column) {
        return jdbc.queryForObject("""
                SELECT sum(i.raw_grams * f.%s / 100) FROM nutri_bot.recipe_ingredient i
                JOIN nutri_bot.food f ON f.id = i.food_id
                JOIN nutri_bot.recipe_version v ON v.id = i.recipe_version_id
                JOIN nutri_bot.recipe r ON r.id = v.recipe_id
                WHERE r.user_id = ? AND v.version_no = 1""".formatted(column), Double.class, user);
    }

    private Map<String, Object> lastEntry() {
        return jdbc.queryForMap("SELECT * FROM nutri_bot.diary_entry WHERE user_id = ? ORDER BY id DESC LIMIT 1", user);
    }

    private static double number(Map<String, Object> row, String column) {
        return ((Number) row.get(column)).doubleValue();
    }

    private String userStep() {
        return jdbc.queryForObject("SELECT upper(step) FROM nutri_bot.users WHERE id = ?", String.class, user);
    }

    private SendMessage send(String message) throws Exception {
        return reply(text(user, message, "en"));
    }

    private SendMessage reply(Update update) throws Exception {
        int before = bot.sent().size();
        dispatcher.dispatch(update).get(10, TimeUnit.SECONDS);
        List<SendMessage> sent = bot.sent();
        assertThat(sent).as("replies to %s", update).hasSize(before + 1);
        return sent.get(sent.size() - 1);
    }

    /** Presses a button that answers with a new message. */
    private SendMessage click(SendMessage message, String button) throws Exception {
        return reply(callback(user, button(message, button).getCallbackData(), (int) MESSAGE_IDS.incrementAndGet(), "en"));
    }

    private SendMessage click(EditMessageText message, String button) throws Exception {
        return reply(callback(user, button(message, button).getCallbackData(), (int) MESSAGE_IDS.incrementAndGet(), "en"));
    }

    /** Presses an inline button whose screen is edited in place; returns the edit. */
    private EditMessageText press(String data) throws Exception {
        int sentBefore = bot.sent().size();
        int before = bot.edited().size();
        dispatcher.dispatch(callback(user, data, (int) MESSAGE_IDS.incrementAndGet(), "en")).get(10, TimeUnit.SECONDS);
        assertThat(bot.sent()).as("no new message for %s: %s", data, bot.sent()).hasSize(sentBefore);
        List<EditMessageText> edited = bot.edited();
        assertThat(edited).as("edit for %s", data).hasSize(before + 1);
        return edited.get(edited.size() - 1);
    }

    private static List<InlineKeyboardButton> buttons(EditMessageText edit) {
        InlineKeyboardMarkup markup = edit.getReplyMarkup();
        return markup == null ? List.of() : markup.getKeyboard().stream().flatMap(Collection::stream).toList();
    }

    private static InlineKeyboardButton button(EditMessageText edit, String text) {
        return buttons(edit).stream().filter(b -> b.getText().equals(text)).findFirst()
                .orElseThrow(() -> new AssertionError("No button " + text + " in " + buttons(edit)));
    }

    private static InlineKeyboardButton button(SendMessage message, String text) {
        return inlineButtons(message).stream().filter(b -> b.getText().equals(text)).findFirst()
                .orElseThrow(() -> new AssertionError("No button " + text + " in " + inlineButtons(message)));
    }

    private long count(String sql) {
        return jdbc.queryForObject(sql, Long.class, user);
    }

    private double decimal(String sql) {
        return jdbc.queryForObject(sql, Double.class, user);
    }
}
