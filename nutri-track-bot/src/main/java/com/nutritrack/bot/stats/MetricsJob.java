package com.nutritrack.bot.stats;

import com.github.kagkarlsson.scheduler.task.helper.RecurringTask;
import com.github.kagkarlsson.scheduler.task.helper.Tasks;
import com.github.kagkarlsson.scheduler.task.schedule.Schedules;
import com.nutritrack.bot.scheduler.SchedulerProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.ZoneOffset;

/** Logs the aggregate metrics once a day (a recurring job: one log line per cluster, not per instance). */
@Configuration(proxyBeanMethods = false)
public class MetricsJob {

    private static final Logger logger = LoggerFactory.getLogger(MetricsJob.class);

    @Bean
    RecurringTask<Void> foodLogMetricsTask(FoodLogMetrics metrics, SchedulerProperties properties) {
        return Tasks.recurring("food-log-metrics", Schedules.cron(properties.metricsCron(), ZoneOffset.UTC))
                .execute((instance, context) -> logger.info("Food log metrics: {}", metrics.snapshot().asMap()));
    }
}
