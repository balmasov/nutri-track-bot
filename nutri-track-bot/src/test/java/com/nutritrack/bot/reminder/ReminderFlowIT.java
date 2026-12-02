package com.nutritrack.bot.reminder;

import com.nutritrack.bot.core.UpdateDispatcher;
import com.nutritrack.bot.diary.DiaryRepository;
import com.nutritrack.bot.diary.DiaryService;
import com.nutritrack.bot.diary.model.Meal;
import com.nutritrack.bot.diary.model.NewEntry;
import com.nutritrack.bot.food.model.Nutrients;
import com.nutritrack.bot.stats.FoodLogEndpoint;
import com.nutritrack.bot.stats.FoodLogMetrics;
import com.nutritrack.bot.support.CapturingTelegramBot;
import com.nutritrack.bot.support.MutableClock;
import com.nutritrack.bot.support.TestTelegramConfig;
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

import java.sql.Timestamp;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

import static com.nutritrack.bot.support.Replies.inlineButtons;
import static com.nutritrack.bot.support.TestUpdates.callback;
import static com.nutritrack.bot.support.TestUpdates.text;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * Reminders, evening summary and the weekly report end to end on PostgreSQL with the capturing Telegram fake.
 * Jobs are not run by the scheduler here ({@code scheduler.enabled=false}): the tests check what is scheduled
 * and call {@link ReminderService#fire} at chosen times of a {@link MutableClock} (Wed 2026-12-02 12:30 in New
 * York to start with). {@code SchedulerClusterIT} runs the real scheduler.
 */
@Testcontainers
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
@SpringBootTest(properties = {"bot.mode=none", "off.live.enabled=false", "scheduler.enabled=false"})
@Import({TestTelegramConfig.class, ReminderFlowIT.Clocks.class})
class ReminderFlowIT {

    static final Instant WED_LUNCH = Instant.parse("2026-12-02T17:30:20Z");
    static final LocalDate TODAY = LocalDate.of(2026, 12, 2);

    @TestConfiguration(proxyBeanMethods = false)
    static class Clocks {
        @Bean
        @Primary
        MutableClock mutableClock() {
            return new MutableClock(WED_LUNCH);
        }
    }

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine");

    private static final AtomicLong USERS = new AtomicLong(9000);
    private static final AtomicLong MESSAGE_IDS = new AtomicLong(100);

    @Autowired
    UpdateDispatcher dispatcher;
    @Autowired
    CapturingTelegramBot bot;
    @Autowired
    JdbcTemplate jdbc;
    @Autowired
    MutableClock clock;
    @Autowired
    ReminderService reminders;
    @Autowired
    ReminderRepository settings;
    @Autowired
    ReminderScheduling scheduling;
    @Autowired
    ReminderPlanner planner;
    @Autowired
    DiaryRepository diaryRepository;
    @Autowired
    DiaryService diary;
    @Autowired
    FoodLogMetrics metrics;
    @Autowired
    FoodLogEndpoint endpoint;

    long user;

    @BeforeEach
    void newUser() {
        user = USERS.incrementAndGet();
        bot.clear();
        clock.set(WED_LUNCH);
    }

    @Test
    void remindersAreOptInAndScheduledAtLocalTimes() throws Exception {
        SendMessage screen = send("/reminders");
        assertThat(screen.getText()).isEqualTo("""
                🔔 Reminders: off
                Gentle nudges to log food: at most 3 messages a day, none between 10:00 PM and 8:00 AM. \
                Times are in your time zone (America/New_York).

                Breakfast: off
                Lunch: 12:30 PM
                Dinner: 7:30 PM
                Evening summary: 9:00 PM
                Weekends: on
                Weekly report: off""");
        assertThat(texts(screen.getReplyMarkup())).containsExactly("🔔 Turn reminders on", "Breakfast: off",
                "Lunch: 12:30 PM", "Dinner: 7:30 PM", "Evening summary: 9:00 PM", "Weekends: on", "Weekly report: off");
        assertThat(scheduled()).isEmpty();

        EditMessageText picker = press("rem:pick:l");
        assertThat(picker.getText()).isEqualTo("Lunch: choose a time.");
        assertThat(texts(picker.getReplyMarkup())).containsExactly("11:30 AM", "12:00 PM", "• 12:30 PM", "1:00 PM",
                "1:30 PM", "⌨️ Other time", "Off", "◀ Back");

        // choosing a time switches reminders on: lunch 13:00, dinner and the evening summary at their defaults
        EditMessageText on = press("rem:t:l_1300");
        assertThat(on.getText()).startsWith("🔔 Reminders: on\n").contains("\nLunch: 1:00 PM\n");
        assertThat(scheduled()).containsOnly(
                Map.entry("reminder/" + user + "-l", Instant.parse("2026-12-02T18:00:00Z")),
                Map.entry("reminder/" + user + "-d", Instant.parse("2026-12-03T00:30:00Z")),
                Map.entry("reminder/" + user + "-e", Instant.parse("2026-12-03T02:00:00Z")));

        // weekly report: Saturday 18:00
        EditMessageText weekly = press("rem:pick:w");
        assertThat(weekly.getText()).startsWith("Weekly report: choose the day and time.");
        assertThat(texts(weekly.getReplyMarkup())).startsWith("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun",
                "9:00 AM", "12:00 PM", "6:00 PM", "8:00 PM", "⌨️ Other time", "• Off");
        press("rem:wd:6");
        assertThat(scheduled()).containsEntry("reminder/" + user + "-w", Instant.parse("2026-12-05T23:00:00Z"));

        // a typed time; quiet hours are refused
        SendMessage ask = reply(callback(user, "rem:type:d", (int) MESSAGE_IDS.incrementAndGet(), "en"));
        assertThat(ask.getText()).isEqualTo("Send the time for \"Dinner\", e.g. 12:45 or 7:30 pm. Send /cancel to stop.");
        assertThat(send("23:00").getText()).endsWith(
                "11:00 PM is in the quiet hours (10:00 PM–8:00 AM), when the bot sends nothing. Please choose another time.");
        assertThat(send("dinner").getText()).endsWith("I couldn't read \"dinner\" as a time. Send e.g. 12:45 or 7:30 pm.");
        SendMessage typed = send("7:45 pm");
        assertThat(bot.sent().get(bot.sent().size() - 2).getText()).isEqualTo("Dinner: 7:45 PM ✓");
        assertThat(typed.getText()).contains("\nDinner: 7:45 PM\n");
        assertThat(scheduled()).containsEntry("reminder/" + user + "-d", Instant.parse("2026-12-03T00:45:00Z"));

        // a new time zone moves the reminders with it (13:00 Pacific = 21:00Z)
        press("set:tz:pt");
        assertThat(scheduled()).containsEntry("reminder/" + user + "-l", Instant.parse("2026-12-02T21:00:00Z"));

        // weekends off, then everything off except the separately chosen weekly report
        assertThat(press("rem:wkd").getText()).contains("\nWeekends: off\n");
        press("rem:all:0");
        assertThat(scheduled()).containsOnlyKeys("reminder/" + user + "-w");
        press("rem:t:w_off");
        assertThat(scheduled()).isEmpty();
    }

    @Test
    void mealReminderWithOneTapButtonsIsSkippedOnceTheMealIsLogged() throws Exception {
        enableLunch(user);
        quickAdd(user, TODAY.minusDays(1), Meal.LUNCH, 420);

        assertThat(fire(ReminderKind.LUNCH)).isEqualTo(ReminderPolicy.Outcome.SEND);
        SendMessage reminder = bot.lastSent();
        assertThat(reminder.getChatId()).isEqualTo(String.valueOf(user));
        assertThat(reminder.getText()).isEqualTo("🍽 Lunch time? Log it whenever you're ready.");
        assertThat(inlineButtons(reminder)).extracting(InlineKeyboardButton::getText)
                .containsExactly("↻ Repeat yesterday's lunch (1)", "🕘 Recent", "⏰ Snooze 30 min", "🔕 Turn off");
        assertThat(inlineButtons(reminder)).extracting(InlineKeyboardButton::getCallbackData)
                .containsExactly("rep:y:l", "rep:list:l", "rem:snz:l", "rem:mute:l");

        // the same reminder does not come twice a day
        assertThat(fire(ReminderKind.LUNCH)).isEqualTo(ReminderPolicy.Outcome.SKIP_ALREADY_SENT);

        // snooze → a one-time job in 30 minutes
        SendMessage snoozed = reply(callback(user, "rem:snz:l", 1, "en"));
        assertThat(snoozed.getText()).isEqualTo("⏰ OK, I'll remind you at 1:00 PM.");
        assertThat(scheduled()).containsEntry("reminder-snooze/" + user + "-l", Instant.parse("2026-12-02T18:00:20Z"));

        // one tap: repeat yesterday's lunch
        SendMessage logged = reply(callback(user, "rep:y:l", 1, "en"));
        assertThat(logged.getText()).startsWith("✅ Logged to Lunch:\n• Quick add · 420 kcal");

        // the snoozed reminder finds lunch logged
        clock.set(Instant.parse("2026-12-02T18:00:25Z"));
        assertThat(reminders.fire(user, ReminderKind.LUNCH, true).outcome())
                .isEqualTo(ReminderPolicy.Outcome.SKIP_MEAL_LOGGED);

        // next day: lunch already logged before 12:30 → no reminder
        clock.set(Instant.parse("2026-12-03T17:30:05Z"));
        quickAdd(user, TODAY.plusDays(1), Meal.LUNCH, 300);
        int before = bot.sent().size();
        assertThat(fire(ReminderKind.LUNCH)).isEqualTo(ReminderPolicy.Outcome.SKIP_MEAL_LOGGED);
        assertThat(bot.sent()).hasSize(before);

        // turn off from the reminder
        SendMessage muted = reply(callback(user, "rem:mute:l", 1, "en"));
        assertThat(muted.getText()).isEqualTo("🔕 Lunch reminder is off. /reminders to change.");
        assertThat(settings.get(user).lunchTime()).isNull();
        assertThat(scheduled()).doesNotContainKeys("reminder/" + user + "-l", "reminder-snooze/" + user + "-l");
    }

    @Test
    void atMostThreeBotMessagesPerDay() {
        settings.setEnabled(user, true);
        settings.setTime(user, ReminderKind.BREAKFAST, LocalTime.of(8, 30));
        clock.set(Instant.parse("2026-12-02T13:30:10Z"));
        assertThat(fire(ReminderKind.BREAKFAST)).isEqualTo(ReminderPolicy.Outcome.SEND);
        settings.recordSent(user, TODAY, ReminderService.SNOOZE_LOG_KIND);
        settings.recordSent(user, TODAY, ReminderService.SNOOZE_LOG_KIND);
        clock.set(WED_LUNCH);
        assertThat(fire(ReminderKind.LUNCH)).isEqualTo(ReminderPolicy.Outcome.SKIP_DAILY_CAP);
        // a new local day starts a new count
        clock.set(Instant.parse("2026-12-03T17:30:10Z"));
        assertThat(fire(ReminderKind.LUNCH)).isEqualTo(ReminderPolicy.Outcome.SEND);
    }

    @Test
    void eveningSummaryListsTheDayAndOffersDinner() {
        settings.setEnabled(user, true);
        quickAdd(user, TODAY, Meal.LUNCH, 650);
        clock.set(Instant.parse("2026-12-03T02:00:10Z")); // 21:00 in New York, still Dec 2 there

        assertThat(fire(ReminderKind.SUMMARY)).isEqualTo(ReminderPolicy.Outcome.SEND);
        SendMessage summary = bot.lastSent();
        assertThat(summary.getText()).isEqualTo("""
                🌙 Your day so far

                Wed, Dec 2 · today

                Lunch — 650 kcal
                • Quick add · 650 kcal

                Total: 650 kcal · protein — g · fat — g · carbs — g
                (some entries have no value for a nutrient; the total counts the known values)

                Dinner isn't logged yet. Log dinner?""");
        assertThat(inlineButtons(summary)).extracting(InlineKeyboardButton::getText)
                .containsExactly("🍲 Log dinner", "📅 Today");

        // nothing logged → no summary (no guilt messages)
        long other = USERS.incrementAndGet();
        settings.setEnabled(other, true);
        assertThat(reminders.fire(other, ReminderKind.SUMMARY, false).outcome())
                .isEqualTo(ReminderPolicy.Outcome.SKIP_NOTHING_LOGGED);
    }

    @Test
    void russianUserGetsRussianReminders() throws Exception {
        dispatcher.dispatch(text(user, "/start", "ru")).get(10, TimeUnit.SECONDS);
        enableLunch(user);
        assertThat(fire(ReminderKind.LUNCH)).isEqualTo(ReminderPolicy.Outcome.SEND);
        assertThat(bot.lastSent().getText()).isEqualTo("🍽 Время обеда? Запишите, когда будет удобно.");
        assertThat(inlineButtons(bot.lastSent())).extracting(InlineKeyboardButton::getText)
                .containsExactly("🕘 Недавнее", "⏰ Через 30 мин", "🔕 Выключить");
    }

    @Test
    void blockedUserGetsRemindersSwitchedOff() {
        enableLunch(user);
        settings.setWeekly(user, true);
        bot.block(user);

        ReminderService.Fired fired = reminders.fire(user, ReminderKind.LUNCH, false);
        assertThat(fired.result()).isEqualTo(ReminderService.Result.BLOCKED);
        ReminderSettings after = settings.get(user);
        assertThat(after.enabled()).isFalse();
        assertThat(after.weeklyEnabled()).isFalse();
        assertThat(after.blockedAt()).isNotNull();
        // the failed send does not count, and the jobs remove themselves on their next run
        assertThat(settings.sentCount(user, TODAY)).isZero();
        for (ReminderKind kind : ReminderKind.values()) {
            assertThat(planner.next(user, kind, clock.instant())).as(kind.name()).isNull();
        }
    }

    @Test
    void userDayStatsFollowEveryDiaryChange() throws Exception {
        // log by text (quick add, default meal lunch at 12:30) and undo
        SendMessage logged = send("+350");
        assertThat(stats(TODAY)).isEqualTo(List.of(1, 1, 350));
        String undo = inlineButtons(logged).stream().filter(b -> b.getText().equals("↩ Undo")).findFirst()
                .orElseThrow().getCallbackData();
        dispatcher.dispatch(callback(user, undo, 1, "en")).get(10, TimeUnit.SECONDS);
        assertThat(stats(TODAY)).isEmpty();

        long breakfast = quickAdd(user, TODAY, Meal.BREAKFAST, 300);
        long dinner = quickAdd(user, TODAY, Meal.DINNER, 500);
        assertThat(stats(TODAY)).isEqualTo(List.of(2, 2, 800));
        // edit the meal
        diary.changeMeal(user, dinner, Meal.BREAKFAST);
        assertThat(stats(TODAY)).isEqualTo(List.of(1, 2, 800));
        // edit the amount (the snapshot changes)
        diaryRepository.updateAmount(user, breakfast, 100, 450.0, null, null, null);
        assertThat(stats(TODAY)).isEqualTo(List.of(1, 2, 950));
        // copy the day to tomorrow
        clock.set(Instant.parse("2026-12-03T17:30:00Z"));
        diary.copyToToday(user, TODAY, null, null);
        assertThat(stats(TODAY.plusDays(1))).isEqualTo(List.of(1, 2, 950));
        // delete
        diary.delete(user, dinner);
        assertThat(stats(TODAY)).isEqualTo(List.of(1, 1, 450));
        diary.delete(user, breakfast);
        assertThat(stats(TODAY)).isEmpty();
    }

    @Test
    void weekReportOnDemandAndScheduled() throws Exception {
        long recipe = jdbc.queryForObject("INSERT INTO nutri_bot.recipe (user_id, name) VALUES (?, 'Buckwheat with chicken')"
                + " RETURNING id", Long.class, user);
        long cooked = version(recipe, 1, Instant.parse("2026-11-27T01:00:00Z")); // Nov 26, 20:00 New York
        version(recipe, 2, Instant.parse("2026-11-20T01:00:00Z")); // before the week (not listed)
        quickAdd(user, LocalDate.of(2026, 11, 26), Meal.BREAKFAST, 350);
        recipeEntry(cooked, LocalDate.of(2026, 11, 27), Meal.LUNCH, 400, 30, 10, 45);
        bar(LocalDate.of(2026, 11, 27), Meal.SNACK);
        recipeEntry(cooked, LocalDate.of(2026, 11, 29), Meal.DINNER, 480, 36, 12, 54);
        recipeEntry(cooked, LocalDate.of(2026, 12, 1), Meal.LUNCH, 400, 30, 10, 45);
        bar(LocalDate.of(2026, 12, 1), Meal.SNACK);
        bar(TODAY, Meal.BREAKFAST);
        quickAdd(user, LocalDate.of(2026, 11, 25), Meal.LUNCH, 9999); // the day before the week

        long started = System.nanoTime();
        dispatcher.dispatch(text(user, "/week", "en")).get(10, TimeUnit.SECONDS);
        long millis = (System.nanoTime() - started) / 1_000_000;
        assertThat(millis).as("/week took %d ms", millis).isLessThan(3000);

        String expected = """
                📊 Your week: Nov 26 – Dec 2

                Days logged: 5 of 7 · days with 2+ meals: 2
                Average per logged day: 446 kcal · protein 31.2 g · fat 10.6 g · carbs 42 g
                (some entries have no value for a nutrient; the total counts the known values)

                Most logged:
                1. Buckwheat with chicken — 3×
                2. Protein bar — 3×
                3. Quick add — 1×

                Top calorie sources:
                1. Buckwheat with chicken — 1280 kcal (57%)
                2. Protein bar — 600 kcal (27%)
                3. Quick add — 350 kcal (16%)

                Recipes cooked: Buckwheat with chicken""";
        assertThat(bot.lastSent().getText()).isEqualTo(expected);
        assertThat(bot.photos()).hasSize(1);
        CapturingTelegramBot.SentPhoto chart = bot.photos().get(0);
        assertThat(chart.caption()).isEqualTo(
                "kcal per day from protein, fat and carbs (other: kcal without macros, e.g. quick adds).");
        assertThat(chart.bytes().length).isGreaterThan(1000);
        assertThat(javax.imageio.ImageIO.read(new java.io.ByteArrayInputStream(chart.bytes())).getWidth()).isEqualTo(800);
        java.nio.file.Files.write(java.nio.file.Path.of("target", "week-chart.png"), chart.bytes());

        // the report's consistency numbers are the day aggregates
        assertThat(jdbc.queryForObject("""
                SELECT count(*) FROM nutri_bot.user_day_stats WHERE user_id = ? AND local_date >= ? AND meals_logged >= 2""",
                Integer.class, user, java.sql.Date.valueOf(TODAY.minusDays(6)))).isEqualTo(2);

        // scheduled weekly report (Wednesday 12:30 here) sends the same, then nothing more that day
        settings.setWeeklyDay(user, DayOfWeek.WEDNESDAY);
        settings.setTime(user, ReminderKind.WEEKLY, LocalTime.of(12, 30));
        bot.clear();
        assertThat(fire(ReminderKind.WEEKLY)).isEqualTo(ReminderPolicy.Outcome.SEND);
        assertThat(bot.lastSent().getText()).isEqualTo(expected);
        assertThat(bot.photos()).hasSize(1);
        assertThat(fire(ReminderKind.WEEKLY)).isEqualTo(ReminderPolicy.Outcome.SKIP_ALREADY_SENT);

        // an empty week: text only, no chart, and no scheduled report
        long empty = USERS.incrementAndGet();
        bot.clear();
        dispatcher.dispatch(text(empty, "/week", "en")).get(10, TimeUnit.SECONDS);
        assertThat(bot.lastSent().getText()).isEqualTo("📊 Your week: Nov 26 – Dec 2\n\n"
                + "Nothing logged in these 7 days. Send a food and an amount, e.g. \"oatmeal 60 g\".");
        assertThat(bot.photos()).isEmpty();
    }

    @Test
    void aggregateMetricsCountActiveUsersWithoutPerUserData() {
        long other = USERS.incrementAndGet();
        // this user: 2 meals on two days this week, one day last week → retained
        quickAdd(user, TODAY, Meal.BREAKFAST, 300);
        quickAdd(user, TODAY, Meal.LUNCH, 500);
        quickAdd(user, TODAY.minusDays(1), Meal.LUNCH, 500);
        quickAdd(user, TODAY.minusDays(1), Meal.DINNER, 500);
        quickAdd(user, TODAY.minusDays(9), Meal.LUNCH, 500);
        // the other: one meal, only last week → not retained
        quickAdd(other, TODAY.minusDays(10), Meal.LUNCH, 400);
        // a separate date range so other tests' users do not count: shift both users far into the future
        jdbc.update("UPDATE nutri_bot.diary_entry SET local_date = local_date + 3650 WHERE user_id IN (?, ?)", user, other);

        FoodLogMetrics.Snapshot snapshot = metrics.snapshot(TODAY.plusDays(3650));
        assertThat(snapshot.activeUsers7d()).isEqualTo(1);
        assertThat(snapshot.activeUsers30d()).isEqualTo(2);
        assertThat(snapshot.weeklyRetention()).isEqualTo(0.5);
        assertThat(snapshot.twoMealsUserShare7d()).isEqualTo(1.0);
        assertThat(snapshot.twoMealsDayShare7d()).isEqualTo(1.0);
        assertThat(snapshot.loggedDays7d()).isEqualTo(2);
        assertThat(endpoint.metrics()).containsKeys("activeUsers7d", "weeklyRetention", "twoMealsUserShare7d")
                .doesNotContainKey("userId");
    }

    // --- helpers -------------------------------------------------------------------------------------

    private ReminderPolicy.Outcome fire(ReminderKind kind) {
        return reminders.fire(user, kind, false).outcome();
    }

    private void enableLunch(long userId) {
        settings.setEnabled(userId, true);
        settings.setTime(userId, ReminderKind.LUNCH, LocalTime.of(12, 30));
        scheduling.sync(userId);
    }

    private long quickAdd(long userId, LocalDate date, Meal meal, double kcal) {
        return diaryRepository.insert(userId, date, diaryRepository.nextBatchId(), new NewEntry(meal, null, null, null,
                DiaryService.QUICK_ADD_DESCRIPTION, null, new Nutrients(kcal, null, null, null, null, null, null), "user"));
    }

    private long version(long recipe, int no, Instant readyAt) {
        return jdbc.queryForObject("""
                        INSERT INTO nutri_bot.recipe_version (recipe_id, version_no, raw_total_g, cooked_weight_g,
                            kcal_total, protein_total, fat_total, carbs_total, kcal_100g_cooked, protein_100g_cooked,
                            fat_100g_cooked, carbs_100g_cooked, status, ready_at)
                        VALUES (?, ?, 500, 1250, 2000, 150, 50, 225, 160, 12, 4, 18, 'ready', ?) RETURNING id""",
                Long.class, recipe, no, Timestamp.from(readyAt));
    }

    private void recipeEntry(long version, LocalDate date, Meal meal, double kcal, double p, double f, double c) {
        diaryRepository.insert(user, date, diaryRepository.nextBatchId(), new NewEntry(meal, null, version, null,
                "Buckwheat with chicken", kcal / 1.6, new Nutrients(kcal, p, f, c, null, null, null), "user"));
    }

    /** An Open Food Facts product logged as 1 label serving. */
    private void bar(LocalDate date, Meal meal) {
        diaryRepository.insert(user, date, diaryRepository.nextBatchId(), new NewEntry(meal, null, null, null,
                "Protein bar", 60.0, new Nutrients(200.0, 20.0, 7.0, 22.0, null, null, null), "off", "0012345678905", 1.0));
    }

    private List<Integer> stats(LocalDate date) {
        return jdbc.query("SELECT meals_logged, entries, kcal FROM nutri_bot.user_day_stats WHERE user_id = ? AND local_date = ?",
                (rs, i) -> List.of(rs.getInt(1), rs.getInt(2), rs.getInt(3)), user, java.sql.Date.valueOf(date))
                .stream().findFirst().orElse(List.of());
    }

    private Map<String, Instant> scheduled() {
        Map<String, Instant> result = new java.util.TreeMap<>();
        jdbc.query("SELECT task_name, task_instance, execution_time FROM nutri_bot.scheduled_tasks WHERE task_instance LIKE ?",
                rs -> {
                    result.put(rs.getString(1) + "/" + rs.getString(2), rs.getTimestamp(3).toInstant());
                }, user + "-%");
        return result;
    }

    private static List<String> texts(Object markup) {
        return ((InlineKeyboardMarkup) markup).getKeyboard().stream().flatMap(Collection::stream)
                .map(InlineKeyboardButton::getText).toList();
    }

    private SendMessage send(String message) throws Exception {
        return reply(text(user, message, "en"));
    }

    private SendMessage reply(Update update) throws Exception {
        int before = bot.sent().size();
        dispatcher.dispatch(update).get(10, TimeUnit.SECONDS);
        List<SendMessage> sent = bot.sent();
        assertThat(sent).as("replies to %s", update).hasSizeGreaterThan(before);
        return sent.get(sent.size() - 1);
    }

    private EditMessageText press(String data) throws Exception {
        int before = bot.edited().size();
        dispatcher.dispatch(callback(user, data, (int) MESSAGE_IDS.incrementAndGet(), "en")).get(10, TimeUnit.SECONDS);
        List<EditMessageText> edited = bot.edited();
        assertThat(edited).as("edit for %s", data).hasSize(before + 1);
        return edited.get(edited.size() - 1);
    }
}
