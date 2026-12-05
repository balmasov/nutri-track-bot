package com.nutritrack.bot.reminder;

import com.github.kagkarlsson.scheduler.SchedulerClient;
import com.github.kagkarlsson.scheduler.exceptions.TaskInstanceCurrentlyExecutingException;
import com.github.kagkarlsson.scheduler.task.SchedulableInstance;
import com.github.kagkarlsson.scheduler.task.TaskInstance;
import com.github.kagkarlsson.scheduler.task.TaskInstanceId;
import com.nutritrack.bot.diary.profile.UserProfileService;
import com.nutritrack.bot.scheduler.JobScheduler;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Instant;
import java.util.Optional;

/**
 * Keeps a user's job instances in line with their settings: one {@code reminder} instance per active kind
 * ({@code <userId>-<code>}, rescheduled to the next local occurrence after every run) and one-time
 * {@code reminder-snooze} instances. Called after every settings or time-zone change.
 */
@Service
public class ReminderScheduling {

    public static final String TASK = "reminder";
    public static final String SNOOZE_TASK = "reminder-snooze";

    private static final Logger logger = LoggerFactory.getLogger(ReminderScheduling.class);

    private final JobScheduler scheduler;
    private final ReminderRepository repository;
    private final ReminderPlanner planner;
    private final Clock clock;

    public ReminderScheduling(JobScheduler scheduler, ReminderRepository repository, ReminderPlanner planner,
                              Clock clock) {
        this.scheduler = scheduler;
        this.repository = repository;
        this.planner = planner;
        this.clock = clock;
    }

    /** Instance id of a user's job: {@code <userId>-<code>}. */
    public static String instanceId(long userId, ReminderKind kind) {
        return userId + "-" + kind.code();
    }

    public record Target(long userId, ReminderKind kind) {
    }

    public static Optional<Target> parse(String instanceId) {
        int sep = instanceId == null ? -1 : instanceId.lastIndexOf('-');
        if (sep <= 0) {
            return Optional.empty();
        }
        try {
            long userId = Long.parseLong(instanceId.substring(0, sep));
            return ReminderKind.fromCode(instanceId.substring(sep + 1)).map(kind -> new Target(userId, kind));
        } catch (NumberFormatException e) {
            return Optional.empty();
        }
    }

    /** Schedules, moves or cancels every reminder instance of the user. */
    public void sync(long userId) {
        SchedulerClient client = scheduler.client();
        Instant now = clock.instant();
        for (ReminderKind kind : ReminderKind.values()) {
            TaskInstance<Void> instance = new TaskInstance<>(TASK, instanceId(userId, kind));
            Instant next = planner.next(userId, kind, now);
            try {
                if (next != null) {
                    client.schedule(SchedulableInstance.of(instance, next),
                            SchedulerClient.ScheduleOptions.WHEN_EXISTS_RESCHEDULE);
                } else {
                    cancel(client, instance);
                    if (kind.isMeal()) {
                        cancel(client, new TaskInstance<>(SNOOZE_TASK, instanceId(userId, kind)));
                    }
                }
            } catch (TaskInstanceCurrentlyExecutingException e) {
                // It is running right now; its completion reschedules it from the new settings.
                logger.debug("Reminder {} is executing; it reschedules itself", instance.getTaskAndInstance());
            }
        }
    }

    /** A one-time "snooze" of a meal reminder at {@code at} (replaces an earlier snooze of that meal). */
    public void snooze(long userId, ReminderKind kind, Instant at) {
        TaskInstance<Void> instance = new TaskInstance<>(SNOOZE_TASK, instanceId(userId, kind));
        try {
            scheduler.client().schedule(SchedulableInstance.of(instance, at),
                    SchedulerClient.ScheduleOptions.WHEN_EXISTS_RESCHEDULE);
        } catch (TaskInstanceCurrentlyExecutingException e) {
            logger.debug("Snooze {} is executing", instance.getTaskAndInstance());
        }
    }

    public Optional<Instant> scheduled(long userId, ReminderKind kind) {
        return scheduler.client().getScheduledExecution(TaskInstanceId.of(TASK, instanceId(userId, kind)))
                .map(e -> e.getExecutionTime());
    }

    /** The user changed their time zone: local reminder times move with it. */
    @EventListener
    public void onZoneChanged(UserProfileService.ZoneChanged event) {
        if (repository.find(event.userId()).isPresent()) {
            sync(event.userId());
        }
    }

    private static void cancel(SchedulerClient client, TaskInstanceId id) {
        if (client.getScheduledExecution(id).isPresent()) {
            try {
                client.cancel(id);
            } catch (com.github.kagkarlsson.scheduler.exceptions.TaskInstanceNotFoundException e) {
                // removed concurrently
            }
        }
    }
}
