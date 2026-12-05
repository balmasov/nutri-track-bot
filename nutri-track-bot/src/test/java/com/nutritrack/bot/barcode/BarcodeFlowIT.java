package com.nutritrack.bot.barcode;

import com.nutritrack.bot.core.UpdateDispatcher;
import com.nutritrack.bot.food.fdc.FdcImporter;
import com.nutritrack.bot.support.CapturingTelegramBot;
import com.nutritrack.bot.support.FakeTelegramFiles;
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
import static com.nutritrack.bot.support.TestUpdates.document;
import static com.nutritrack.bot.support.TestUpdates.photo;
import static com.nutritrack.bot.support.TestUpdates.text;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/**
 * Barcode scanning end to end: committed fixture photos go through the fake Telegram file download, the
 * ZXing decoder, the barcode lookup (FDC Branded fixture, user products, Open Food Facts) and the diary.
 * The clock is fixed at 2026-12-02 12:00 in New York (default meal: lunch).
 */
@Testcontainers
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
@SpringBootTest(properties = {"bot.mode=none", "off.live.enabled=false"})
@Import({TestTelegramConfig.class, BarcodeFlowIT.FixedClock.class})
class BarcodeFlowIT {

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
    FakeTelegramFiles files;
    @Autowired
    JdbcTemplate jdbc;

    long user;

    @BeforeAll
    void importFixtures() throws Exception {
        importer.importAll(FdcFixtures.all());
        for (String fixture : List.of("upca-sharp.jpg", "upca-unknown.jpg", "upca-tilted-20.jpg", "no-barcode.jpg",
                "upca-sharp.png")) {
            files.put(fixture, BarcodeImageDecoderTest.read(fixture));
        }
    }

    @BeforeEach
    void newUser() {
        user = USERS.incrementAndGet();
        bot.clear();
    }

    @Test
    void photoFoundInBrandedIsLoggedAsOneServingInTwoTaps() throws Exception {
        SendMessage card = sendPhoto("upca-sharp.jpg");
        assertThat(card.getText())
                .startsWith("Sun-Maid California Golden Raisins 15 oz Bag in a Box\nBrand: Sun-Maid\nState: packaged\n")
                .contains("\nPer serving, label values (40 g, 1/4 cup (40g)): ")
                .contains("\nBarcode: 0041143051603\n")
                .contains("Branded Foods (manufacturer label) #2519126 · confidence: medium");
        assertThat(inlineButtons(card)).extracting(InlineKeyboardButton::getText)
                .containsExactly("1 serving", "½ serving", "2 servings", "✏️ Enter g / oz", "📦 Whole package (425 g)");

        Map<String, Object> serving = jdbc.queryForMap("""
                SELECT s.kcal, s.protein, s.fat, s.carbs, s.package_size FROM nutri_bot.food_barcode b
                JOIN nutri_bot.branded_serving s ON s.food_id = b.food_id WHERE b.gtin = '41143051603'""");
        double labelKcal = number(serving.get("kcal"));
        assertThat(number(serving.get("package_size"))).isEqualTo(425.0);

        // tap 1: "1 serving" → the diary draft card with the label values
        EditMessageText draft = press(button(card, "1 serving").getCallbackData());
        assertThat(draft.getText()).startsWith("Sun-Maid California Golden Raisins 15 oz Bag in a Box · packaged\n"
                + "1 serving (40 g) · Lunch\n" + Math.round(labelKcal) + " kcal · protein ");
        assertThat(buttons(draft)).extracting(InlineKeyboardButton::getText)
                .contains("✅ Log", "−½ serving", "+½ serving", "• Lunch").doesNotContain("🔄 Change food");

        // tap 2: ✅ Log
        EditMessageText logged = press(button(draft, "✅ Log").getCallbackData());
        assertThat(logged.getText()).startsWith("✅ Logged to Lunch:\n• Sun-Maid California Golden Raisins 15 oz Bag in a Box — 40 g · ");

        Map<String, Object> entry = jdbc.queryForMap("SELECT * FROM nutri_bot.diary_entry WHERE user_id = ?", user);
        assertThat(entry).containsEntry("source", "fdc_branded").containsEntry("meal", "lunch");
        assertThat(entry.get("off_code")).isNull();
        assertThat(number(entry.get("grams"))).isEqualTo(40.0);
        assertThat(number(entry.get("servings"))).isEqualTo(1.0);
        // the stored per-serving label values, not per 100 g × weight
        assertThat(number(entry.get("kcal"))).isEqualTo(labelKcal);
        assertThat(number(entry.get("protein"))).isEqualTo(number(serving.get("protein")));

        // remembered in Recent like any food; a repeat logs one serving again
        SendMessage recent = send("Recent");
        InlineKeyboardButton again = inlineButtons(recent).stream()
                .filter(b -> b.getText().contains("Sun-Maid California Golden Raisins")).findFirst().orElseThrow();
        reply(callback(user, again.getCallbackData(), 3, "en"));
        assertThat(jdbc.queryForList("SELECT servings FROM nutri_bot.diary_entry WHERE user_id = ? ORDER BY id",
                Double.class, user)).containsExactly(1.0, 1.0);
    }

    @Test
    void wholePackageHalfServingAndTypedOunces() throws Exception {
        SendMessage card = sendPhoto("upca-tilted-20.jpg");

        EditMessageText whole = press(button(card, "📦 Whole package (425 g)").getCallbackData());
        assertThat(whole.getText()).contains("\n425 g · Lunch\n");
        EditMessageText half = press(button(card, "½ serving").getCallbackData());
        assertThat(half.getText()).contains("\n½ serving (20 g) · Lunch\n");
        EditMessageText one = press(button(half, "+½ serving").getCallbackData());
        assertThat(one.getText()).contains("\n1 serving (40 g) · Lunch\n");
        EditMessageText oneAndHalf = press(button(one, "+½ serving").getCallbackData());
        assertThat(oneAndHalf.getText()).contains("\n1½ servings (60 g) · Lunch\n");

        // "Enter g / oz" → "2 oz" → a new draft card in grams (per 100 g values)
        SendMessage ask = reply(callback(user, button(card, "✏️ Enter g / oz").getCallbackData(), 5, "en"));
        assertThat(ask.getText()).startsWith("Sun-Maid California Golden Raisins 15 oz Bag in a Box\nHow much?");
        SendMessage typed = send("2 oz");
        assertThat(typed.getText()).contains("\n57 g · Lunch\n");
        press(button(typed, "✅ Log").getCallbackData());
        Map<String, Object> entry = jdbc.queryForMap("SELECT * FROM nutri_bot.diary_entry WHERE user_id = ?", user);
        assertThat(number(entry.get("grams"))).isEqualTo(56.7);
        assertThat(entry.get("servings")).isNull();
    }

    @Test
    void typedUpcAAndEan13FindTheSameProduct() throws Exception {
        String upcA = send("041143051603").getText();
        String ean13 = send("0041143051603").getText();
        assertThat(upcA).isEqualTo(ean13).startsWith("Sun-Maid California Golden Raisins");
    }

    @Test
    void imageSentAsDocumentIsScannedToo() throws Exception {
        SendMessage card = reply(document(user, "upca-sharp.png", "image/png", "en"));
        assertThat(card.getText()).startsWith("Sun-Maid California Golden Raisins");
    }

    @Test
    void noBarcodeGivesTipsAndTypeTheDigits() throws Exception {
        SendMessage tip = sendPhoto("no-barcode.jpg");
        assertThat(tip.getText()).startsWith("I couldn't find a barcode in this photo.\nTips: move closer");
        SendMessage ask = reply(callback(user, button(tip, "⌨️ Type the digits").getCallbackData(), 7, "en"));
        assertThat(ask.getText()).isEqualTo("Send the digits under the barcode (8, 12 or 13 digits).");
        assertThat(send("12345").getText()).startsWith("That doesn't look like a barcode.");
        assertThat(send("0 41143 05160 3").getText()).startsWith("Sun-Maid California Golden Raisins");
        // back in the main menu
        assertThat(send("Today").getText()).startsWith("Wed, Dec 2 · today");
    }

    @Test
    void unknownProductIsAddedFromTheLabelAndFoundOnTheNextScanByThatUserOnly() throws Exception {
        SendMessage notFound = sendPhoto("upca-unknown.jpg");
        assertThat(notFound.getText()).startsWith("No product found for barcode 0012345678905.\nAdd it once from the label?");

        SendMessage askName = reply(callback(user, button(notFound, "✍️ Add it from the label").getCallbackData(), 8, "en"));
        assertThat(askName.getText()).startsWith("Adding barcode 0012345678905.");
        assertThat(send("Acme Crunchy Granola").getText()).startsWith("Serving size as printed");
        SendMessage askValues = send("2/3 cup (55g)");
        assertThat(askValues.getText()).startsWith("Now the numbers per serving (55 g) in label order");
        assertThat(inlineButtons(askValues)).extracting(InlineKeyboardButton::getText)
                .containsExactly("My label shows values per 100 g");

        SendMessage saved = send("230 8 37 3");
        assertThat(saved.getText()).startsWith("✅ Saved. Next time you scan this barcode, I'll find it.\n\n"
                        + "Acme Crunchy Granola\nState: packaged\nPer 100 g: 418 kcal · protein 5.5 g · fat 14.5 g · carbs 67.3 g\n")
                .contains("\nPer serving, label values (55 g, 2/3 cup (55g)): 230 kcal · protein 3 g · fat 8 g · carbs 37 g\n")
                .contains("Source: your entry from the label · confidence: as you entered it");
        Map<String, Object> link = jdbc.queryForMap(
                "SELECT * FROM nutri_bot.food_barcode_user WHERE user_id = ? AND gtin = '12345678905'", user);
        assertThat(link).containsEntry("user_confirmed", false);
        Map<String, Object> food = jdbc.queryForMap("SELECT * FROM nutri_bot.food WHERE id = ?", link.get("food_id"));
        assertThat(food).containsEntry("source", "user").containsEntry("is_generic", false)
                .containsEntry("state", "as_sold");
        assertThat(number(food.get("confidence"))).isEqualTo(1.0);

        // the next scan by the same user finds it and logs one serving with the label values
        SendMessage card = sendPhoto("upca-unknown.jpg");
        assertThat(card.getText()).startsWith("Acme Crunchy Granola\n");
        EditMessageText draft = press(button(card, "1 serving").getCallbackData());
        press(button(draft, "✅ Log").getCallbackData());
        Map<String, Object> entry = jdbc.queryForMap("SELECT * FROM nutri_bot.diary_entry WHERE user_id = ?", user);
        assertThat(entry).containsEntry("source", "user");
        assertThat(number(entry.get("kcal"))).isEqualTo(230.0);
        assertThat(number(entry.get("grams"))).isEqualTo(55.0);

        // typed digits find it too; other users do not see it
        assertThat(send("012345678905").getText()).startsWith("Acme Crunchy Granola\n");
        long other = user + 100_000;
        SendMessage otherScan = reply(photo(other, "upca-unknown.jpg", "en"));
        assertThat(otherScan.getText()).startsWith("No product found for barcode 0012345678905.");
    }

    @Test
    void labelValuesFailingTheAtwaterCheckCanBeCorrectedOrSavedAsTyped() throws Exception {
        SendMessage notFound = send("012345678905");
        reply(callback(user, button(notFound, "✍️ Add it from the label").getCallbackData(), 8, "en"));
        send("Mystery bar");
        send("1 bar (40 g)");
        // the label is per 100 g here
        SendMessage askValues = lastSent();
        EditMessageText per100 = press(button(askValues, "My label shows values per 100 g").getCallbackData());
        assertThat(per100.getText()).startsWith("Now the numbers per 100 g in this order");

        SendMessage check = send("45 20 50 8");
        assertThat(check.getText()).startsWith("Please double-check: the label says 45 kcal, but fat 20 g, carbs 50 g"
                + " and protein 8 g add up to about 412 kcal");
        SendMessage saved = reply(callback(user, button(check, "✅ Save as typed").getCallbackData(), 9, "en"));
        assertThat(saved.getText()).startsWith("✅ Saved.").contains("\nPer 100 g: 45 kcal · protein 8 g · fat 20 g · carbs 50 g\n")
                .contains("(40 g, 1 bar (40 g)): 18 kcal · protein 3.2 g · fat 8 g · carbs 20 g");
        assertThat(jdbc.queryForObject("SELECT user_confirmed FROM nutri_bot.food_barcode_user WHERE user_id = ?",
                Boolean.class, user)).isTrue();
        assertThat(send("Today").getText()).startsWith("Wed, Dec 2 · today"); // the dialog is over
    }

    @Test
    void openFoodFactsProductIsLoggableWithAttributionAndKeptOutOfTheFoodTable() throws Exception {
        jdbc.update("""
                INSERT INTO nutri_bot.off_product (code, product_name, brands, kcal_100g, protein_100g, fat_100g,
                    carbs_100g, serving_size, serving_quantity, countries_tags, origin, package_quantity)
                VALUES ('70000000024', 'Test oat bites', 'Acme', 400, 10, 15, 60, '1 pouch (30 g)', 30,
                        'en:united-states', 'dump', 180)
                ON CONFLICT (code) DO NOTHING""");
        long foods = jdbc.queryForObject("SELECT count(*) FROM nutri_bot.food", Long.class);

        SendMessage card = send("070000000024");
        assertThat(card.getText()).startsWith("Test oat bites\nBrand: Acme\nState: packaged · lower confidence\n")
                .contains("Per serving (1 pouch (30 g), 30 g): 120 kcal")
                .contains("confidence: low (community data)")
                .endsWith("Data: Open Food Facts (ODbL)");
        assertThat(inlineButtons(card)).extracting(InlineKeyboardButton::getText)
                .contains("1 serving", "📦 Whole package (180 g)");

        EditMessageText draft = press(button(card, "2 servings").getCallbackData());
        assertThat(draft.getText()).isEqualTo("Test oat bites · packaged · lower confidence\n2 servings (60 g) · Lunch\n"
                + "240 kcal · protein 6 g · fat 9 g · carbs 36 g\nData: Open Food Facts (ODbL)");
        press(button(draft, "✅ Log").getCallbackData());

        Map<String, Object> entry = jdbc.queryForMap("SELECT * FROM nutri_bot.diary_entry WHERE user_id = ?", user);
        assertThat(entry).containsEntry("source", "off").containsEntry("off_code", "70000000024")
                .containsEntry("description", "Acme Test oat bites");
        assertThat(entry.get("food_id")).isNull();
        assertThat(number(entry.get("kcal"))).isEqualTo(240.0);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM nutri_bot.food", Long.class)).isEqualTo(foods);

        // Recent and repeat work for Open Food Facts products as well
        SendMessage recent = send("Recent");
        InlineKeyboardButton again = inlineButtons(recent).stream()
                .filter(b -> b.getText().contains("Acme Test oat bites")).findFirst().orElseThrow();
        SendMessage repeated = reply(callback(user, again.getCallbackData(), 4, "en"));
        assertThat(repeated.getText()).contains("Acme Test oat bites — 60 g · 240 kcal");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM nutri_bot.diary_entry WHERE user_id = ? AND off_code IS NOT NULL",
                Long.class, user)).isEqualTo(2);
    }

    @Test
    void russianUserGetsRussianScreens() throws Exception {
        SendMessage card = reply(photo(user, "upca-sharp.jpg", "ru"));
        assertThat(inlineButtons(card)).extracting(InlineKeyboardButton::getText)
                .containsExactly("1 порция", "½ порции", "2 порции", "✏️ Ввести граммы / унции", "📦 Вся упаковка (425 г)");
        int messageId = (int) MESSAGE_IDS.incrementAndGet();
        dispatcher.dispatch(callback(user, button(card, "2 порции").getCallbackData(), messageId, "ru")).get(10, TimeUnit.SECONDS);
        assertThat(bot.edited().get(bot.edited().size() - 1).getText()).contains("\n2 порции (80 г) · Обед\n");
    }

    // --- helpers -------------------------------------------------------------------------------------

    private SendMessage sendPhoto(String fixture) throws Exception {
        return reply(photo(user, fixture, "en"));
    }

    private SendMessage send(String message) throws Exception {
        return reply(text(user, message, "en"));
    }

    private SendMessage lastSent() {
        return bot.lastSent();
    }

    private SendMessage reply(Update update) throws Exception {
        int before = bot.sent().size();
        dispatcher.dispatch(update).get(20, TimeUnit.SECONDS);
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

    private static double number(Object value) {
        return ((Number) value).doubleValue();
    }
}
