package com.nutritrack.bot.food.refresh;

import com.github.kagkarlsson.scheduler.task.helper.RecurringTask;
import com.github.kagkarlsson.scheduler.task.helper.Tasks;
import com.github.kagkarlsson.scheduler.task.schedule.Schedule;
import com.github.kagkarlsson.scheduler.task.schedule.Schedules;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.ZoneOffset;

/**
 * The weekly data refresh as a recurring job of the persistent scheduler (one run per cluster, not per
 * instance; default Sunday 03:00 UTC, DATA_REFRESH_CRON).
 * <p>
 * The task is always registered, so its row in {@code scheduled_tasks} always has an owner; with
 * {@code DATA_REFRESH_ENABLED=false} an execution does nothing (the refresh is then run from outside:
 * {@code docker compose run --rm importer --refresh-data}).
 * <p>
 * A refresh can run for a long time and needs memory. If the process dies in the middle, the scheduler
 * finds the execution dead (no heartbeat); it is then put back to its next regular time instead of being
 * started again at once, so a run that kills the process cannot loop.
 */
@Configuration(proxyBeanMethods = false)
public class DataRefreshJob {

    public static final String TASK_NAME = "data-refresh";

    private static final Logger logger = LoggerFactory.getLogger(DataRefreshJob.class);

    @Bean
    RecurringTask<Void> dataRefreshTask(DataRefreshService service, DataRefreshProperties properties) {
        Schedule schedule = schedule(properties.cron());
        return Tasks.recurring(TASK_NAME, schedule)
                .onDeadExecution((execution, operations) -> {
                    logger.warn("The data refresh did not finish (the process stopped); next run at its regular time");
                    operations.reschedule(execution, schedule.getNextExecutionTime(execution));
                })
                .execute((instance, context) -> {
                    if (!properties.enabled()) {
                        logger.info("Scheduled data refresh skipped: DATA_REFRESH_ENABLED=false");
                        return;
                    }
                    service.run(DataRefreshService.Trigger.SCHEDULE);
                });
    }

    /** Cron with seconds, in UTC. */
    static Schedule schedule(String cron) {
        return Schedules.cron(cron, ZoneOffset.UTC);
    }
}
