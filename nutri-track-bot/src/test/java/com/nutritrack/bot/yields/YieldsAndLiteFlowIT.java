package com.nutritrack.bot.yields;

import com.nutritrack.bot.core.UpdateDispatcher;
import com.nutritrack.bot.diary.DiaryService;
import com.nutritrack.bot.diary.model.Meal;
import com.nutritrack.bot.diary.profile.UserProfileService;
import com.nutritrack.bot.food.fdc.FdcImporter;
import com.nutritrack.bot.reminder.ReminderKind;
import com.nutritrack.bot.reminder.bot.ReminderBotService;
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

import java.sql.Date;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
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
import static org.assertj.core.api.Assertions.within;

/**
 * Prompt 07 end to end on real PostgreSQL with the FDC fixtures: raw ↔ cooked conversion of single foods
 * (reference factor → "weigh it once" single-ingredient recipe → the user's measured factor; manual factor;
 * logging a cooked food by its raw weight) and lite mode (offer once from user_day_stats, accept/dismiss,
 * /today with kcal and protein only, energy-dense Recent and reminders, switch back in /settings).
 * The clock is fixed at 2026-12-02 12:00 in New York (default meal: lunch).
 */
@Testcontainers
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
@SpringBootTest(properties = {"bot.mode=none", "off.live.enabled=false"})
@Import({TestTelegramConfig.class, YieldsAndLiteFlowIT.FixedClock.class})
class YieldsAndLiteFlowIT {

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

    private static final AtomicLong USERS = new AtomicLong(12000);
    private static final AtomicLong MESSAGE_IDS = new AtomicLong(1200);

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
    ReminderBotService reminders;

    long user;
    long dryBuckwheat;
    long cookedBuckwheat;
    long kefir;

    @BeforeAll
    void importFixtures() throws Exception {
        importer.importAll(FdcFixtures.all());
        dryBuckwheat = foodId("fdc_sr_legacy", "170685");
        cookedBuckwheat = foodId("fdc_sr_legacy", "170686");
        kefir = foodId("fdc_fndds", "2705394");
    }

    @BeforeEach
    void newUser() {
        user = USERS.incrementAndGet();
        bot.clear();
    }

    // --- Part B: raw <-> cooked ---------------------------------------------------------------------

    @Test
    void cookingBuckwheatOnceTeachesTheFactorThatConversionsThenUse() throws Exception {
        // Before: the USDA reference yield, and an offer to weigh it once
        SendMessage reference = send("70 g dry buckwheat → cooked");
        assertThat(reference.getText()).startsWith("⚖️ Raw ↔ cooked: Buckwheat groats, roasted, dry\n70 g dry → ")
                .contains("\nFactor: USDA reference: ×");
        assertThat(inlineButtons(reference)).extracting(InlineKeyboardButton::getText)
                .contains("🍲 Weigh it once", "✍️ My factor");

        // Weigh it once: a single-ingredient recipe of 100 g dry buckwheat that weighs 280 g cooked
        assertThat(click(reference, "🍲 Weigh it once").getText())
                .startsWith("How much Buckwheat groats, roasted, dry will you cook?");
        SendMessage ingredients = send("100 g");
        assertThat(ingredients.getText()).startsWith("Weighing Buckwheat groats once:")
                .contains("Buckwheat groats — ingredients (1):\n• Buckwheat groats, roasted, dry — 100 g");
        EditMessageText weighing = press(button(ingredients, "✅ Done").getCallbackData());
        assertThat(weighing.getText()).startsWith("Weigh the cooked Buckwheat groats without the pot");
        assertThat(send("280").getText()).contains("\nPot: 280 g cooked from 100 g raw");
        assertThat(decimal("SELECT factor FROM nutri_bot.user_yield WHERE user_id = ? AND source = 'measured'"))
                .isCloseTo(2.8, within(1e-9));

        // After: the user's own factor, said so
        SendMessage own = send("70 g dry buckwheat → cooked");
        double dryKcal = jdbc.queryForObject("SELECT kcal_100g FROM nutri_bot.food WHERE id = ?", Double.class, dryBuckwheat);
        assertThat(own.getText()).isEqualTo("⚖️ Raw ↔ cooked: Buckwheat groats, roasted, dry\n"
                + "70 g dry → 196 g cooked\n"
                + Math.round(dryKcal * 0.7) + " kcal · protein " + number("protein_100g", 0.7) + " g · fat "
                + number("fat_100g", 0.7) + " g · carbs " + number("carbs_100g", 0.7) + " g\n"
                + "Factor: your buckwheat groats, measured Dec 2: ×2.8");
        assertThat(inlineButtons(own)).extracting(InlineKeyboardButton::getText)
                .containsExactly("✅ Log 196 g cooked", "✍️ My factor");

        // The reverse, in Russian word order
        assertThat(send("гречка 196 г готовая в сухую").getText())
                .contains("\n196 g cooked → 70 g dry\n").endsWith("×2.8");

        // Logging by raw weight stores the cooked food with converted grams, the factor in the description
        SendMessage logged = click(own, "✅ Log 196 g cooked");
        assertThat(logged.getText()).startsWith("✅ Logged to Lunch:\n• Buckwheat groats, roasted, cooked "
                + "(from 70 g dry, ×2.8 your measurement) — 196 g · " + Math.round(dryKcal * 0.7) + " kcal");
        Map<String, Object> entry = jdbc.queryForMap(
                "SELECT * FROM nutri_bot.diary_entry WHERE user_id = ? ORDER BY id DESC LIMIT 1", user);
        assertThat(((Number) entry.get("food_id")).longValue()).isEqualTo(cookedBuckwheat);
        assertThat(((Number) entry.get("grams")).doubleValue()).isEqualTo(196);
        assertThat(((Number) entry.get("kcal")).doubleValue()).isCloseTo(dryKcal * 0.7, within(1e-6));

        // A typed factor is stored, but the measured one still wins
        assertThat(send("my buckwheat ×3").getText()).startsWith("Saved: your factor for buckwheat groats ×3.")
                .contains("\n100 g dry → 280 g cooked\n", "Factor: your buckwheat groats, measured Dec 2: ×2.8");
        assertThat(count("SELECT count(*) FROM nutri_bot.user_yield WHERE user_id = ? AND source = 'manual'")).isOne();
    }

    @Test
    void foodCardConvertsWithAManualFactorUntilOneIsMeasured() throws Exception {
        long rawRice = foodId("fdc_sr_legacy", "168877");
        SendMessage card = reply(callback(user, "food:card:" + rawRice, (int) MESSAGE_IDS.incrementAndGet(), "en"));
        assertThat(inlineButtons(card)).extracting(InlineKeyboardButton::getText)
                .containsExactly("➕ Log", "⚖️ Convert raw ↔ cooked");

        SendMessage convert = click(card, "⚖️ Convert raw ↔ cooked");
        assertThat(convert.getText()).startsWith("⚖️ Raw ↔ cooked: Rice, white, long-grain, regular, raw, enriched\n100 g raw → ")
                .contains("\n100 g cooked → ", "\nFactor: USDA reference: ×",
                        "To convert any amount, send e.g. \"70 g raw rice → cooked\"");

        assertThat(click(convert, "✍️ My factor").getText())
                .startsWith("Send your factor for Rice, white, long-grain, regular, raw, enriched:");
        assertThat(send("40").getText()).contains("Send a factor between 0.2 and 5, e.g. 2.8.");
        SendMessage saved = send("2,8");
        assertThat(saved.getText()).startsWith("Saved: your factor for rice ×2.8.")
                .contains("\n100 g raw → 280 g cooked\n100 g cooked → 36 g raw\n",
                        "Factor: your factor for rice (set Dec 2): ×2.8");
        assertThat(send("50 g raw rice → cooked").getText()).contains("\n50 g raw → 140 g cooked\n")
                .endsWith("Factor: your factor for rice (set Dec 2): ×2.8");
        assertThat(jdbc.queryForObject("SELECT upper(step) FROM nutri_bot.users WHERE id = ?", String.class, user))
                .isEqualTo("STEEPLES");
    }

    // --- Part A: lite mode ---------------------------------------------------------------------------

    @Test
    void energyDenseFlagIsSetOnImport() {
        assertThat(jdbc.queryForObject("SELECT energy_dense FROM nutri_bot.food WHERE id = ?", Boolean.class, dryBuckwheat))
                .isTrue();
        assertThat(jdbc.queryForObject("SELECT energy_dense FROM nutri_bot.food WHERE id = ?", Boolean.class, cookedBuckwheat))
                .isFalse();
        assertThat(jdbc.queryForObject("SELECT energy_dense FROM nutri_bot.food WHERE id = ?", Boolean.class, kefir))
                .isFalse();
        assertThat(jdbc.queryForObject("""
                SELECT count(*) FROM nutri_bot.food WHERE energy_dense <> coalesce(kcal_100g >= 250, false)""",
                Integer.class)).isZero();
    }

    @Test
    void liteModeIsOfferedOnceToALapsingUserAndTodayAdapts() throws Exception {
        lapsingUser();
        SendMessage today = send("/today");
        assertThat(today.getText()).endsWith("\n\nWant a lighter way to log? In lite mode you only log the energy-dense "
                + "foods (oils, nuts, cheese, sweets, dishes); vegetables and other light foods are optional. Today shows "
                + "calories and protein. You can switch back any time in /settings.");
        assertThat(send("/today").getText()).doesNotContain("lighter way");

        SendMessage on = click(today, "🪶 Try lite mode");
        assertThat(on.getText()).startsWith("🪶 Lite mode is on.");
        assertThat(jdbc.queryForMap("SELECT tracking_mode, lite_offer_answer FROM nutri_bot.user_profile WHERE user_id = ?", user))
                .containsEntry("tracking_mode", "lite").containsEntry("lite_offer_answer", "accepted");

        diary.logFood(user, kefir, 200, Meal.LUNCH);
        diary.logFood(user, dryBuckwheat, 60, Meal.LUNCH);
        SendMessage lite = send("/today");
        assertThat(lite.getText()).startsWith("Wed, Dec 2 · today · 🪶 lite\n\nLunch — ")
                .containsPattern("\n\nTotal: \\d+ kcal · protein [\\d.]+ g$")
                .doesNotContain("fat");

        SendMessage recent = send("Recent");
        assertThat(recent.getText()).contains("🪶 Lite mode: energy-dense foods and recipes.");
        assertThat(inlineButtons(recent)).extracting(InlineKeyboardButton::getText)
                .anyMatch(b -> b.contains("Buckwheat groats, roasted, dry"))
                .noneMatch(b -> b.contains("Kefir"));

        assertThat(reminders.mealReminder(profiles.getOrCreate(user), Locale.ENGLISH, ReminderKind.DINNER).text())
                .endsWith("\n🪶 Lite mode: the energy-dense parts are enough.");

        // Back to full tracking in /settings; never offered again
        SendMessage settings = send("/settings");
        assertThat(settings.getText()).endsWith("\nTracking: 🪶 Lite");
        SendMessage full = click(settings, "Full");
        assertThat(full.getText()).startsWith("Full tracking is on again");
        assertThat(send("/today").getText()).doesNotContain("🪶").contains(" · fat ").doesNotContain("lighter way");
    }

    @Test
    void theOfferCanBeDismissedForGood() throws Exception {
        SendMessage notYet = send("/today");
        assertThat(notYet.getText()).doesNotContain("lighter way");   // never logged: no offer
        lapsingUser();
        SendMessage today = send("Today");
        assertThat(today.getText()).contains("Want a lighter way to log?");
        assertThat(click(today, "No thanks").getText()).isEqualTo("OK, nothing changes. Lite mode is in /settings if you ever want it.");
        assertThat(jdbc.queryForMap("SELECT tracking_mode, lite_offer_answer FROM nutri_bot.user_profile WHERE user_id = ?", user))
                .containsEntry("tracking_mode", "full").containsEntry("lite_offer_answer", "dismissed");
        assertThat(send("/today").getText()).doesNotContain("lighter way");
    }

    @Test
    void anActiveUserIsNotOffered() throws Exception {
        send("/today");
        for (int day = 1; day <= 10; day++) {
            logOn(kefir, TODAY.minusDays(day));
        }
        assertThat(send("/today").getText()).doesNotContain("lighter way");
    }

    // --- helpers -------------------------------------------------------------------------------------

    /** First logged 10 days ago; of the last 7 days only 2 have entries. */
    private void lapsingUser() {
        logOn(kefir, TODAY.minusDays(10));
        logOn(dryBuckwheat, TODAY.minusDays(5));
        logOn(kefir, TODAY.minusDays(3));
    }

    private void logOn(long foodId, LocalDate date) {
        DiaryService.Logged logged = diary.logFood(user, foodId, 100, Meal.LUNCH);
        jdbc.update("UPDATE nutri_bot.diary_entry SET local_date = ? WHERE batch_id = ?", Date.valueOf(date), logged.batchId());
    }

    private long foodId(String source, String ref) {
        return jdbc.queryForObject("SELECT id FROM nutri_bot.food WHERE source = ? AND source_ref = ?", Long.class,
                source, ref);
    }

    private String number(String column, double factor) {
        double value = jdbc.queryForObject("SELECT " + column + " FROM nutri_bot.food WHERE id = ?", Double.class,
                dryBuckwheat) * factor;
        return java.math.BigDecimal.valueOf(value).setScale(1, java.math.RoundingMode.HALF_UP).stripTrailingZeros()
                .toPlainString();
    }

    private double decimal(String sql) {
        return jdbc.queryForObject(sql, Double.class, user);
    }

    private long count(String sql) {
        return jdbc.queryForObject(sql, Long.class, user);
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

    private SendMessage click(SendMessage message, String button) throws Exception {
        return reply(callback(user, button(message, button).getCallbackData(), (int) MESSAGE_IDS.incrementAndGet(), "en"));
    }

    /** Presses an inline button whose screen is edited in place; returns the edit. */
    private EditMessageText press(String data) throws Exception {
        int before = bot.edited().size();
        dispatcher.dispatch(callback(user, data, (int) MESSAGE_IDS.incrementAndGet(), "en")).get(10, TimeUnit.SECONDS);
        List<EditMessageText> edited = bot.edited();
        assertThat(edited).as("edit for %s", data).hasSize(before + 1);
        return edited.get(edited.size() - 1);
    }

    private static InlineKeyboardButton button(SendMessage message, String text) {
        return inlineButtons(message).stream().filter(b -> b.getText().equals(text)).findFirst()
                .orElseThrow(() -> new AssertionError("No button " + text + " in " + inlineButtons(message)));
    }

    @SuppressWarnings("unused")
    private static List<InlineKeyboardButton> buttons(EditMessageText edit) {
        InlineKeyboardMarkup markup = edit.getReplyMarkup();
        return markup == null ? List.of() : markup.getKeyboard().stream().flatMap(Collection::stream).toList();
    }
}
