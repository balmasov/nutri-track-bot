package com.nutritrack.bot.diary;

import com.nutritrack.bot.core.UpdateDispatcher;
import com.nutritrack.bot.diary.model.Meal;
import com.nutritrack.bot.diary.model.NewEntry;
import com.nutritrack.bot.food.fdc.FdcImporter;
import com.nutritrack.bot.food.model.Nutrients;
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
import org.springframework.jdbc.core.JdbcTemplate;
import org.telegram.telegrambots.meta.api.methods.send.SendMessage;
import org.telegram.telegrambots.meta.api.methods.updatingmessages.EditMessageText;
import org.telegram.telegrambots.meta.api.objects.Update;
import org.telegram.telegrambots.meta.api.objects.replykeyboard.InlineKeyboardMarkup;
import org.telegram.telegrambots.meta.api.objects.replykeyboard.buttons.InlineKeyboardButton;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

import static com.nutritrack.bot.support.Replies.inlineButtons;
import static com.nutritrack.bot.support.Replies.replyKeyboardButtons;
import static com.nutritrack.bot.support.TestUpdates.callback;
import static com.nutritrack.bot.support.TestUpdates.text;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/**
 * Food diary end to end: real PostgreSQL with the FDC test fixtures imported, the update dispatcher and
 * a capturing Telegram fake. The clock is fixed at 2026-12-02 12:00 in New York (default meal: lunch).
 */
@Testcontainers
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
@SpringBootTest(properties = {"bot.mode=none", "off.live.enabled=false"})
@Import({TestTelegramConfig.class, DiaryFlowIT.FixedClock.class})
class DiaryFlowIT {

    static final Instant NOW = Instant.parse("2026-12-02T17:00:00Z");
    static final LocalDate TODAY = LocalDate.of(2026, 12, 2);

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

    private static final AtomicLong USERS = new AtomicLong(5000);
    private static final AtomicLong MESSAGE_IDS = new AtomicLong(700);

    @Autowired
    FdcImporter importer;
    @Autowired
    UpdateDispatcher dispatcher;
    @Autowired
    CapturingTelegramBot bot;
    @Autowired
    JdbcTemplate jdbc;
    @Autowired
    DiaryRepository diaryRepository;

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
    void chickenBreastInOuncesIsLoggedInTwoTapsAndShownOnToday() throws Exception {
        SendMessage choices = send("chicken breast 5 oz");
        assertThat(choices.getText()).isEqualTo("Which food is \"chicken breast\"?");
        InlineKeyboardButton raw = inlineButtons(choices).stream()
                .filter(b -> b.getText().startsWith("Chicken, breast, boneless, skinless, raw")).findFirst().orElseThrow();

        // tap 1: the food → draft card with 5 oz converted to grams, default meal lunch
        EditMessageText draft = press(raw.getCallbackData());
        assertThat(draft.getText()).isEqualTo("Chicken, breast, boneless, skinless, raw · raw\n142 g · Lunch\n"
                + "159 kcal · protein 31.9 g · fat 2.7 g · carbs 0 g");
        assertThat(buttons(draft)).extracting(InlineKeyboardButton::getText)
                .contains("✅ Log", "−50 g", "−10 g", "+10 g", "+50 g", "Breakfast", "• Lunch", "Dinner", "Snack",
                        "🔄 Change food");

        // tap 2: ✅ Log
        EditMessageText logged = press(button(draft, "✅ Log").getCallbackData());
        assertThat(logged.getText()).isEqualTo("✅ Logged to Lunch:\n"
                + "• Chicken, breast, boneless, skinless, raw — 142 g · 159 kcal\n\nToday so far: 159 kcal");
        assertThat(buttons(logged)).extracting(InlineKeyboardButton::getText).containsExactly("↩ Undo", "📅 Today");

        Map<String, Object> entry = jdbc.queryForMap("SELECT * FROM nutri_bot.diary_entry WHERE user_id = ?", user);
        assertThat(((BigDecimal) entry.get("grams")).doubleValue()).isEqualTo(141.7);
        assertThat(entry).containsEntry("meal", "lunch").containsEntry("source", "fdc_foundation")
                .containsEntry("local_date", java.sql.Date.valueOf(TODAY));

        SendMessage today = send("Today");
        assertThat(today.getText()).isEqualTo("Wed, Dec 2 · today\n\n"
                + "Lunch — 159 kcal\n• Chicken, breast, boneless, skinless, raw — 142 g · 159 kcal\n\n"
                + "Total: 159 kcal · protein 31.9 g · fat 2.7 g · carbs 0 g");

        // the same words now pick the same food directly
        SendMessage again = send("chicken breast 200");
        assertThat(again.getText()).startsWith("Chicken, breast, boneless, skinless, raw · raw\n200 g · Lunch\n");
    }

    @Test
    void logTodayRepeatAndUndo() throws Exception {
        SendMessage draft = send("гречка варёная 200");
        assertThat(draft.getText()).startsWith("Buckwheat groats, roasted, cooked · cooked\n200 g · Lunch\n");
        EditMessageText plus = press(button(draft, "+10 g").getCallbackData());
        assertThat(plus.getText()).contains("\n210 g · Lunch\n");
        EditMessageText dinner = press(button(plus, "Dinner").getCallbackData());
        assertThat(dinner.getText()).contains("\n210 g · Dinner\n");
        press(button(dinner, "✅ Log").getCallbackData());
        send("+350");

        // The main menu offers the food as a one-tap button.
        SendMessage menu = send("/start");
        List<String> keyboard = replyKeyboardButtons(menu);
        assertThat(keyboard).containsExactly("↻ Buckwheat groats, r… 210 g", "Today", "Log", "Recent", "Recipes");

        // One tap from the main menu logs it again (to the current meal).
        SendMessage oneTap = send("↻ Buckwheat groats, r… 210 g");
        assertThat(oneTap.getText()).startsWith("✅ Logged to Lunch:\n• Buckwheat groats, roasted, cooked — 210 g · ");
        assertThat(count("SELECT count(*) FROM nutri_bot.diary_entry WHERE user_id = ? AND deleted_at IS NULL")).isEqualTo(3);

        // Recent: one tap logs the food to the selected meal.
        SendMessage recent = send("Recent");
        assertThat(recent.getText()).isEqualTo("Tap to log to Lunch (★ most frequent in the last 30 days):");
        InlineKeyboardButton buckwheat = inlineButtons(recent).stream()
                .filter(b -> b.getText().startsWith("★ Buckwheat groats, roasted, cooked · 210 g")).findFirst().orElseThrow();
        SendMessage repeated = reply(callback(user, buckwheat.getCallbackData(), 1, "en"));
        assertThat(repeated.getText()).startsWith("✅ Logged to Lunch:");
        assertThat(count("SELECT count(*) FROM nutri_bot.diary_entry WHERE user_id = ? AND deleted_at IS NULL")).isEqualTo(4);

        // Undo within 5 minutes
        EditMessageText undone = press(button(repeated, "↩ Undo").getCallbackData());
        assertThat(undone.getText()).startsWith("↩ Undone:\n• Buckwheat groats, roasted, cooked — 210 g");
        assertThat(count("SELECT count(*) FROM nutri_bot.diary_entry WHERE user_id = ? AND deleted_at IS NULL")).isEqualTo(3);

        // Undo after 5 minutes is refused
        jdbc.update("UPDATE nutri_bot.diary_entry SET created_at = now() - interval '6 minutes' WHERE user_id = ?", user);
        SendMessage late = reply(callback(user, button(oneTap, "↩ Undo").getCallbackData(), 2, "en"));
        assertThat(late.getText()).startsWith("Undo is available for 5 minutes after logging.");
        assertThat(count("SELECT count(*) FROM nutri_bot.diary_entry WHERE user_id = ? AND deleted_at IS NULL")).isEqualTo(3);

        SendMessage today = send("/today");
        assertThat(today.getText()).contains("\n\nLunch — ", "\n• Quick add · 350 kcal", "\n\nDinner — ",
                "\n\nTotal: ", "(some entries have no value for a nutrient");
    }

    @Test
    void editEntryOnTodayScreenAndHistoryKeepsSnapshots() throws Exception {
        SendMessage draft = send("кефир 1");
        assertThat(draft.getText()).startsWith("Kefir\n244 g · Lunch\n");
        press(button(draft, "✅ Log").getCallbackData());
        long entryId = jdbc.queryForObject("SELECT id FROM nutri_bot.diary_entry WHERE user_id = ?", Long.class, user);
        double kcal = decimal("SELECT kcal FROM nutri_bot.diary_entry WHERE id = ?", entryId);

        // Changing the food in the database does not change the logged entry.
        jdbc.update("UPDATE nutri_bot.food SET kcal_100g = kcal_100g * 2 WHERE source = 'fdc_fndds' AND source_ref = '2705394'");
        try {
            SendMessage today = send("/today");
            assertThat(today.getText()).contains("• Kefir — 244 g · " + Math.round(kcal) + " kcal");

            EditMessageText list = press(button(today, "✏️ Edit").getCallbackData());
            EditMessageText editor = press(buttons(list).get(0).getCallbackData());
            assertThat(editor.getText()).startsWith("Kefir\n244 g · Lunch\n");
            EditMessageText minus = press(button(editor, "−50 g").getCallbackData());
            assertThat(minus.getText()).startsWith("Kefir\n194 g · Lunch\n");
            assertThat(decimal("SELECT kcal FROM nutri_bot.diary_entry WHERE id = ?", entryId))
                    .isCloseTo(kcal * 194 / 244, within(1e-6));
            EditMessageText snack = press(button(minus, "Snack").getCallbackData());
            assertThat(snack.getText()).startsWith("Kefir\n194 g · Snack\n");
            EditMessageText day = press(button(snack, "🗑 Delete").getCallbackData());
            assertThat(day.getText()).isEqualTo("Wed, Dec 2 · today\n\nNothing logged for this day yet. "
                    + "Send a food and an amount, e.g. \"oatmeal 60 g\".");
        } finally {
            jdbc.update("UPDATE nutri_bot.food SET kcal_100g = kcal_100g / 2 WHERE source = 'fdc_fndds' AND source_ref = '2705394'");
        }
    }

    @Test
    void rawOrCookedIsAskedWhenTheTextDoesNotSay() throws Exception {
        SendMessage question = send("грудка 150");
        assertThat(question.getText()).isEqualTo("\"грудка\": is this the raw (dry) or the cooked weight?");
        assertThat(inlineButtons(question)).extracting(InlineKeyboardButton::getText)
                .containsExactly("Raw / dry", "Cooked", "🔄 Change food");
        EditMessageText cooked = press(button(question, "Cooked").getCallbackData());
        assertThat(cooked.getText()).startsWith("Chicken, broiler or fryers, breast, skinless, boneless, meat only, "
                + "cooked, grilled · cooked\n150 g · Lunch\n");
    }

    @Test
    void portionButtonsWhenNoAmountIsGiven() throws Exception {
        SendMessage portions = send("hummus");
        assertThat(portions.getText()).startsWith("Hummus, commercial\nHow much?");
        assertThat(inlineButtons(portions)).extracting(InlineKeyboardButton::getText).contains("100 g");
        EditMessageText draft = press(inlineButtons(portions).get(0).getCallbackData());
        assertThat(draft.getText()).startsWith("Hummus, commercial\n34 g · Lunch\n");
    }

    @Test
    void copyYesterdaysMealAndCopyDay() throws Exception {
        long yesterdayBatch = diaryRepository.nextBatchId();
        LocalDate yesterday = TODAY.minusDays(1);
        diaryRepository.insert(user, yesterday, yesterdayBatch, new NewEntry(Meal.BREAKFAST, null, null, null,
                "Quick add", null, new Nutrients(300.0, 10.0, null, null, null, null, null), "user"));
        diaryRepository.insert(user, yesterday, yesterdayBatch, new NewEntry(Meal.LUNCH, null, null, null,
                "Quick add", null, new Nutrients(500.0, null, null, null, null, null, null), "user"));

        // "Repeat yesterday's breakfast" on the Recent screen, after choosing Breakfast
        SendMessage recent = send("Recent");
        EditMessageText breakfast = press(button(recent, "Breakfast").getCallbackData());
        assertThat(breakfast.getText()).startsWith("Tap to log to Breakfast");
        SendMessage copied = reply(callback(user, button(breakfast, "↻ Same as yesterday: Breakfast (1)").getCallbackData(),
                3, "en"));
        assertThat(copied.getText()).isEqualTo("✅ Logged to Breakfast:\n• Quick add · 300 kcal\n\nToday so far: 300 kcal");

        // Yesterday on the today screen: copy the whole day
        SendMessage today = send("/today");
        EditMessageText previous = press(button(today, "◀").getCallbackData());
        assertThat(previous.getText()).startsWith("Tue, Dec 1\n\nBreakfast — 300 kcal");
        SendMessage day = reply(callback(user, button(previous, "Copy day to today").getCallbackData(), 4, "en"));
        assertThat(day.getText()).startsWith("✅ Logged:\n• Quick add · 300 kcal\n• Quick add · 500 kcal");
        assertThat(count("SELECT count(*) FROM nutri_bot.diary_entry WHERE user_id = ? AND local_date = '2026-12-02'"))
                .isEqualTo(3);
        // copy one meal
        EditMessageText meals = press(button(previous, "Copy meal to today").getCallbackData());
        SendMessage lunch = reply(callback(user, button(meals, "Lunch (1)").getCallbackData(), 5, "en"));
        assertThat(lunch.getText()).startsWith("✅ Logged to Lunch:\n• Quick add · 500 kcal");
    }

    @Test
    void saveMealAndLogItInOneTap() throws Exception {
        press(button(send("гречка варёная 150"), "✅ Log").getCallbackData());
        press(button(send("кефир 200 ml"), "✅ Log").getCallbackData());
        SendMessage today = send("/today");
        EditMessageText meals = press(button(today, "📌 Save meal").getCallbackData());
        SendMessage ask = reply(callback(user, button(meals, "Lunch (2)").getCallbackData(), 6, "en"));
        assertThat(ask.getText()).startsWith("Send a name for this Lunch (2 items)");
        SendMessage saved = send("Usual lunch");
        assertThat(saved.getText()).isEqualTo("Saved \"Usual lunch\" (2 items). Log it in one tap under Recent.");
        assertThat(jdbc.queryForObject("SELECT upper(step) FROM nutri_bot.users WHERE id = ?", String.class, user))
                .isEqualTo("STEEPLES");

        SendMessage recent = send("Recent");
        SendMessage logged = reply(callback(user, button(recent, "📌 Usual lunch (2)").getCallbackData(), 7, "en"));
        assertThat(logged.getText()).startsWith("✅ Logged to Lunch:\n• Buckwheat groats, roasted, cooked — 150 g")
                .contains("\n• Kefir — 200 g");
        assertThat(count("SELECT count(*) FROM nutri_bot.diary_entry WHERE user_id = ? AND saved_meal_id IS NOT NULL"))
                .isEqualTo(2);
    }

    @Test
    void settingsChangeUnitTimeZoneAndLanguage() throws Exception {
        SendMessage settings = send("/settings");
        assertThat(settings.getText()).isEqualTo("Settings\nLanguage: English (from Telegram)\n"
                + "Time zone: America/New_York (Eastern)\nUnits: grams (g)");

        EditMessageText oz = press(button(settings, "ounces (oz)").getCallbackData());
        assertThat(oz.getText()).endsWith("Units: ounces (oz)");
        SendMessage draft = send("chicken breast 5 oz");
        EditMessageText card = press(inlineButtons(draft).get(0).getCallbackData());
        assertThat(card.getText()).contains("\n5 oz · Lunch\n");
        assertThat(buttons(card)).extracting(InlineKeyboardButton::getText).contains("−2 oz", "+0.5 oz");

        // /food card shows ounces too
        SendMessage list = send("/food rice cooked");
        SendMessage foodCard = reply(callback(user, inlineButtons(list).get(0).getCallbackData(), 8, "en"));
        assertThat(foodCard.getText()).contains("\nPer 1 oz (28.35 g): ", "\nPer 1 cup, cooked (5.6 oz): ");
        assertThat(inlineButtons(foodCard)).extracting(InlineKeyboardButton::getText).containsExactly("➕ Log");

        // Pacific time zone: 09:00 → breakfast
        press(button(settings, "Pacific").getCallbackData());
        assertThat(send("+100").getText()).startsWith("✅ Logged to Breakfast:");
        // Other time zone typed by the user
        SendMessage ask = reply(callback(user, button(settings, "Other…").getCallbackData(), 9, "en"));
        assertThat(ask.getText()).startsWith("Send a time zone name");
        assertThat(send("Mars/Olympus").getText()).contains("\"Mars/Olympus\" is not a time zone name.");
        assertThat(send("Europe/Moscow").getText()).isEqualTo("Time zone set: Europe/Moscow");
        assertThat(jdbc.queryForObject("SELECT tz FROM nutri_bot.user_profile WHERE user_id = ?", String.class, user))
                .isEqualTo("Europe/Moscow");

        // Russian
        SendMessage russian = reply(callback(user, button(settings, "Русский").getCallbackData(), 10, "en"));
        assertThat(russian.getText()).isEqualTo("Сохранено.");
        assertThat(replyKeyboardButtons(russian)).containsSubsequence("Сегодня", "Записать", "Недавнее", "Рецепты");
        assertThat(send("/today").getText()).contains("сегодня");
    }

    @Test
    void legacyRawCookedFlowsWorkUnderRecipes() throws Exception {
        SendMessage recipes = send("Recipes");
        assertThat(replyKeyboardButtons(recipes)).containsExactly("Preparing", "Eating", "⬅ Menu");
        assertThat(send("Preparing").getText()).isEqualTo("What is the name of the food you are preparing?");
        send("Rice");
        send("200");
        SendMessage done = send("430");
        assertThat(done.getText()).startsWith("Your food info:");
        assertThat(replyKeyboardButtons(done)).containsExactly("Today", "Log", "Recent", "Recipes");
        assertThat(send("⬅ Menu").getText()).startsWith("Main menu.");
    }

    @Test
    void barcodeInMainMenuStillWorksAndCanBeLogged() throws Exception {
        SendMessage card = send("041143051603");
        assertThat(card.getText()).startsWith("Sun-Maid California Golden Raisins 15 oz Bag in a Box\n");
        SendMessage portions = reply(callback(user, button(card, "➕ Log").getCallbackData(), 11, "en"));
        assertThat(portions.getText()).contains("How much?");
    }

    // --- helpers -------------------------------------------------------------------------------------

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

    private double decimal(String sql, Object arg) {
        return jdbc.queryForObject(sql, Double.class, arg);
    }
}
