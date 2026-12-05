package com.nutritrack.bot.reminder;

import com.github.kagkarlsson.scheduler.task.CompletionHandler;
import com.github.kagkarlsson.scheduler.task.ExecutionContext;
import com.github.kagkarlsson.scheduler.task.TaskInstance;
import com.github.kagkarlsson.scheduler.task.helper.CustomTask;
import com.github.kagkarlsson.scheduler.task.helper.OneTimeTask;
import com.github.kagkarlsson.scheduler.task.helper.Tasks;
import com.nutritrack.bot.core.ChatOrderedExecutor;
import com.nutritrack.bot.scheduler.SendRateLimiter;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicLong;

/**
 * The scheduled jobs of reminders. Each run of a {@code reminder} instance ({@code <userId>-<kind>}):
 * <ol>
 *     <li>takes a permit of the global {@link SendRateLimiter} on the job thread (never on a chat lane);</li>
 *     <li>runs {@link ReminderService#fire} on the user's lane of {@link ChatOrderedExecutor} and waits for it;</li>
 *     <li>reschedules itself to the next local occurrence computed from the settings as they are then (time zone
 *     and DST included), or removes itself when that reminder is off.</li>
 * </ol>
 * A failure is logged and never stops the series. {@code reminder-snooze} is a one-time job of a meal reminder.
 */
@Configuration(proxyBeanMethods = false)
public class ReminderJobs {

    private static final Logger logger = LoggerFactory.getLogger(ReminderJobs.class);

    /** How long a job waits for its work on the chat lane. */
    static final Duration LANE_TIMEOUT = Duration.ofMinutes(2);

    /** Runs of reminder jobs in this application instance (metrics, tests). */
    private final AtomicLong executions = new AtomicLong();

    private final ReminderService reminders;
    private final ReminderPlanner planner;
    private final ChatOrderedExecutor executor;
    private final SendRateLimiter limiter;
    private final Clock clock;

    public ReminderJobs(ReminderService reminders, ReminderPlanner planner, ChatOrderedExecutor executor,
                        ReminderProperties properties, Clock clock) {
        this.reminders = reminders;
        this.planner = planner;
        this.executor = executor;
        this.limiter = new SendRateLimiter(properties.sendsPerSecond());
        this.clock = clock;
    }

    @Bean
    CustomTask<Void> reminderTask() {
        return Tasks.custom(ReminderScheduling.TASK, Void.class)
                .execute(this::runReminder);
    }

    @Bean
    OneTimeTask<Void> reminderSnoozeTask() {
        return Tasks.oneTime(ReminderScheduling.SNOOZE_TASK, Void.class)
                .execute((instance, context) -> ReminderScheduling.parse(instance.getId())
                        .ifPresent(target -> runOnLane(target, true)));
    }

    public long executions() {
        return executions.get();
    }

    private CompletionHandler<Void> runReminder(TaskInstance<Void> instance, ExecutionContext context) {
        Optional<ReminderScheduling.Target> target = ReminderScheduling.parse(instance.getId());
        if (target.isEmpty()) {
            logger.warn("Unknown reminder instance {}; removing it", instance.getId());
            return (complete, ops) -> ops.remove();
        }
        runOnLane(target.get(), false);
        return (complete, ops) -> {
            Instant executionTime = complete.getExecution().getExecutionTime();
            Instant now = clock.instant();
            Instant after = now.isAfter(executionTime) ? now : executionTime;
            Instant next = planner.next(target.get().userId(), target.get().kind(), after);
            if (next == null) {
                ops.remove();
            } else {
                ops.reschedule(complete, next);
            }
        };
    }

    private void runOnLane(ReminderScheduling.Target target, boolean snooze) {
        executions.incrementAndGet();
        long userId = target.userId();
        try {
            limiter.acquire();
            executor.execute(userId, () -> reminders.fire(userId, target.kind(), snooze))
                    .get(LANE_TIMEOUT.toMillis(), TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (ExecutionException | TimeoutException | RejectedExecutionException e) {
            logger.warn("Reminder {} for user {} failed: {}", target.kind(), userId, e.toString());
        }
    }
}
