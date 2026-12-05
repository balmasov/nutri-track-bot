package com.nutritrack.bot.scheduler;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

import java.time.Duration;

/**
 * {@code scheduler.*}: the persistent job scheduler (db-scheduler on PostgreSQL).
 *
 * @param enabled         run jobs in this instance (scheduling from bot actions works either way)
 * @param threads         parallel job executions in this instance
 * @param pollingInterval how often due jobs are looked for (reminder precision)
 * @param shutdownMaxWait how long shutdown waits for running jobs
 * @param metricsCron     daily aggregate metrics log line (cron, UTC)
 */
@ConfigurationProperties(prefix = "scheduler")
public record SchedulerProperties(
        @DefaultValue("true") boolean enabled,
        @DefaultValue("4") int threads,
        @DefaultValue("10s") Duration pollingInterval,
        @DefaultValue("30s") Duration shutdownMaxWait,
        @DefaultValue("0 5 6 * * *") String metricsCron) {
}
