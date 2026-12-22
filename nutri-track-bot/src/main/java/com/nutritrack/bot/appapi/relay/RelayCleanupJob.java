package com.nutritrack.bot.appapi.relay;

import com.github.kagkarlsson.scheduler.task.helper.RecurringTask;
import com.github.kagkarlsson.scheduler.task.helper.Tasks;
import com.github.kagkarlsson.scheduler.task.schedule.Schedules;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Retention of the relay as the db-scheduler recurring task {@code relay-cleanup} (one run per cluster, hourly by
 * default, RELAY_CLEANUP_INTERVAL): devices not seen for RELAY_DEVICE_RETENTION and devices that never logged in
 * within RELAY_UNUSED_DEVICE_RETENTION (with their mailbox, tokens, challenges and invites), unacked messages older
 * than RELAY_MESSAGE_RETENTION, expired invites (used or not), expired tokens and challenges, and the per-sender
 * counts of earlier days. Logs counts only.
 * <p>
 * The task is always registered, so its row in {@code scheduled_tasks} always has an owner; with
 * {@code RELAY_CLEANUP_ENABLED=false} an execution does nothing.
 */
@Configuration(proxyBeanMethods = false)
public class RelayCleanupJob {

    public static final String TASK_NAME = "relay-cleanup";

    private static final Logger logger = LoggerFactory.getLogger(RelayCleanupJob.class);

    @Bean
    RecurringTask<Void> relayCleanupTask(RelayService relay, RelayProperties properties) {
        return Tasks.recurring(TASK_NAME, Schedules.fixedDelay(properties.cleanup().interval()))
                .execute((instance, context) -> {
                    if (!properties.cleanup().enabled()) {
                        return;
                    }
                    RelayRepository.CleanupCounts deleted = relay.cleanup();
                    if (deleted.devices() + deleted.messages() + deleted.invites() + deleted.tokens()
                            + deleted.challenges() + deleted.senderDays() > 0) {
                        logger.info("Relay cleanup: deleted {} devices, {} messages, {} invites, {} tokens, "
                                        + "{} challenges, {} sender days", deleted.devices(), deleted.messages(),
                                deleted.invites(), deleted.tokens(), deleted.challenges(), deleted.senderDays());
                    }
                });
    }
}
