package com.nutritrack.bot.scheduler;

import com.github.kagkarlsson.scheduler.SchedulerClient;
import com.github.kagkarlsson.scheduler.task.SchedulableInstance;
import com.github.kagkarlsson.scheduler.task.TaskInstance;
import com.nutritrack.bot.NutriTrackBotApplication;
import com.nutritrack.bot.reminder.ReminderJobs;
import com.nutritrack.bot.reminder.ReminderKind;
import com.nutritrack.bot.reminder.ReminderScheduling;
import com.nutritrack.bot.support.CapturingTelegramBot;
import com.nutritrack.bot.support.TestTelegramConfig;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.telegram.telegrambots.meta.api.methods.send.SendMessage;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.sql.Time;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Two application instances (two Spring contexts, each with its own scheduler, chat executor and Telegram fake)
 * on one PostgreSQL: every due reminder job runs exactly once in the cluster, sends exactly one message, and
 * reschedules itself to the next local day; jobs scheduled by an instance that then stops are run by the other.
 */
@Testcontainers
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class SchedulerClusterIT {

    static final int USERS = 40;
    static final ZoneId ZONE = ZoneId.of("America/Chicago");

    @Container
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine");

    ConfigurableApplicationContext a;
    ConfigurableApplicationContext b;

    @BeforeAll
    void startTwoInstances() {
        a = start();
        b = start();
    }

    @AfterAll
    void stop() {
        Stream.of(a, b).filter(c -> c != null && c.isActive()).forEach(ConfigurableApplicationContext::close);
    }

    private ConfigurableApplicationContext start() {
        return new SpringApplicationBuilder(NutriTrackBotApplication.class, TestTelegramConfig.class)
                .web(WebApplicationType.NONE)
                // command-line arguments: they win over application.yml
                .run("--spring.datasource.url=" + postgres.getJdbcUrl(),
                        "--spring.datasource.username=" + postgres.getUsername(),
                        "--spring.datasource.password=" + postgres.getPassword(),
                        "--bot.mode=none",
                        "--off.live.enabled=false",
                        "--scheduler.polling-interval=200ms",
                        "--scheduler.threads=4",
                        // no quiet hours, so the test runs at any time of day
                        "--reminders.quiet-start=00:00",
                        "--reminders.quiet-end=00:00",
                        "--reminders.sends-per-second=200");
    }

    @Test
    void eachDueJobRunsOnceAcrossTwoInstances() throws Exception {
        JdbcTemplate jdbc = a.getBean(JdbcTemplate.class);
        long firstUser = 700_000;
        LocalTime lunch = LocalTime.now(ZONE).truncatedTo(ChronoUnit.MINUTES);
        List<TaskInstance<?>> due = new ArrayList<>();
        for (int i = 0; i < USERS; i++) {
            long user = firstUser + i;
            settings(jdbc, user, lunch);
            due.add(new TaskInstance<>(ReminderScheduling.TASK, ReminderScheduling.instanceId(user, ReminderKind.LUNCH)));
        }
        // a user who blocked the bot: the job runs, nothing is sent, the job removes itself
        long blocked = firstUser + USERS;
        settings(jdbc, blocked, lunch);
        bot(a).block(blocked);
        bot(b).block(blocked);
        due.add(new TaskInstance<>(ReminderScheduling.TASK, ReminderScheduling.instanceId(blocked, ReminderKind.LUNCH)));

        bot(a).clear();
        bot(b).clear();
        long executionsBefore = executions();
        Instant now = Instant.now();
        a.getBean(JobScheduler.class).client().scheduleBatch(due, now);

        await(() -> bot(a).sent().size() + bot(b).sent().size() >= USERS
                && executions() - executionsBefore >= USERS + 1, Duration.ofSeconds(30));
        // give a second chance to any duplicate run
        Thread.sleep(2000);

        List<SendMessage> all = new ArrayList<>(bot(a).sent());
        all.addAll(bot(b).sent());
        assertThat(all).hasSize(USERS);
        Map<String, Integer> perChat = new HashMap<>();
        all.forEach(m -> perChat.merge(m.getChatId(), 1, Integer::sum));
        assertThat(perChat).hasSize(USERS).allSatisfy((chat, n) -> assertThat(n).as("messages to %s", chat).isEqualTo(1));
        assertThat(all).allSatisfy(m -> assertThat(m.getText()).isEqualTo("🍽 Lunch time? Log it whenever you're ready."));
        assertThat(executions() - executionsBefore).as("job runs in both instances together").isEqualTo(USERS + 1);
        System.out.printf("Cluster run: instance A ran %d jobs / sent %d, instance B ran %d jobs / sent %d%n",
                a.getBean(ReminderJobs.class).executions(), bot(a).sent().size(),
                b.getBean(ReminderJobs.class).executions(), bot(b).sent().size());

        // every series continues tomorrow at the same local time; the blocked user's job is gone
        List<Instant> next = jdbc.queryForList("""
                        SELECT execution_time FROM nutri_bot.scheduled_tasks WHERE task_name = 'reminder'
                        AND task_instance LIKE '7%-l' AND NOT picked""", java.sql.Timestamp.class)
                .stream().map(java.sql.Timestamp::toInstant).toList();
        assertThat(next).hasSize(USERS).allSatisfy(t -> {
            assertThat(t).isAfter(now.plus(Duration.ofHours(22)));
            assertThat(t.atZone(ZONE).toLocalTime()).isEqualTo(lunch);
        });
        assertThat(jdbc.queryForObject("SELECT blocked_at IS NOT NULL FROM nutri_bot.reminder_settings WHERE user_id = ?",
                Boolean.class, blocked)).isTrue();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM nutri_bot.bot_message_log WHERE user_id >= ? AND user_id < ?",
                Integer.class, firstUser, firstUser + 1000)).isEqualTo(USERS);
    }

    @Test
    void jobsSurviveTheInstanceThatScheduledThem() throws Exception {
        ConfigurableApplicationContext c = start();
        JdbcTemplate jdbc = c.getBean(JdbcTemplate.class);
        long user = 800_000;
        settings(jdbc, user, LocalTime.now(ZONE).truncatedTo(ChronoUnit.MINUTES));
        SchedulerClient client = c.getBean(JobScheduler.class).client();
        Instant at = Instant.now().plusSeconds(3);
        client.schedule(SchedulableInstance.of(new TaskInstance<>(ReminderScheduling.TASK,
                ReminderScheduling.instanceId(user, ReminderKind.LUNCH)), at));
        c.close(); // the scheduling instance stops before the job is due

        await(() -> bot(a).sentTo(user).size() + bot(b).sentTo(user).size() == 1, Duration.ofSeconds(30));
        Thread.sleep(1000);
        assertThat(bot(a).sentTo(user).size() + bot(b).sentTo(user).size()).isEqualTo(1);
    }

    private static void settings(JdbcTemplate jdbc, long user, LocalTime lunch) {
        jdbc.update("INSERT INTO nutri_bot.user_profile (user_id, tz) VALUES (?, ?)", user, ZONE.getId());
        jdbc.update("INSERT INTO nutri_bot.reminder_settings (user_id, enabled, lunch_time) VALUES (?, true, ?)",
                user, Time.valueOf(lunch));
    }

    private long executions() {
        return a.getBean(ReminderJobs.class).executions() + b.getBean(ReminderJobs.class).executions();
    }

    private static CapturingTelegramBot bot(ConfigurableApplicationContext context) {
        return context.getBean(CapturingTelegramBot.class);
    }

    private static void await(java.util.function.BooleanSupplier condition, Duration timeout) throws InterruptedException {
        long deadline = System.nanoTime() + timeout.toNanos();
        while (!condition.getAsBoolean()) {
            if (System.nanoTime() > deadline) {
                throw new AssertionError("Condition not met within " + timeout);
            }
            Thread.sleep(100);
        }
    }
}
