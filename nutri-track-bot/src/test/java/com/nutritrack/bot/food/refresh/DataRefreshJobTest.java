package com.nutritrack.bot.food.refresh;

import com.github.kagkarlsson.scheduler.task.ExecutionComplete;
import com.github.kagkarlsson.scheduler.task.schedule.Schedule;
import com.nutritrack.bot.food.ImportCommand;
import org.junit.jupiter.api.Test;

import java.time.DayOfWeek;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;

import static org.assertj.core.api.Assertions.assertThat;

class DataRefreshJobTest {

    @Test
    void defaultScheduleIsSundayThreeOClockUtc() {
        DataRefreshProperties defaults = new DataRefreshProperties(true, null, null, true, Duration.ofSeconds(60));
        assertThat(defaults.cron()).isEqualTo("0 0 3 * * SUN");
        Schedule schedule = DataRefreshJob.schedule(defaults.cron());

        // Saturday 2026-12-12 10:00 UTC -> Sunday 2026-12-13 03:00 UTC -> the Sunday after
        Instant first = schedule.getNextExecutionTime(ExecutionComplete.simulatedSuccess(Instant.parse("2026-12-12T10:00:00Z")));
        assertThat(first).isEqualTo(Instant.parse("2026-12-13T03:00:00Z"));
        assertThat(ZonedDateTime.ofInstant(first, ZoneOffset.UTC).getDayOfWeek()).isEqualTo(DayOfWeek.SUNDAY);

        Instant second = schedule.getNextExecutionTime(ExecutionComplete.simulatedSuccess(first));
        assertThat(second).isEqualTo(Instant.parse("2026-12-20T03:00:00Z"));
    }

    @Test
    void discoveryCanBeSwitchedOffWithAnEmptyUrl() {
        assertThat(new DataRefreshProperties(true, "0 0 4 * * MON", "", true, null).fdcDiscoveryEnabled()).isFalse();
        assertThat(new DataRefreshProperties(true, null, DataRefreshProperties.DEFAULT_DISCOVERY_URL, true, null)
                .fdcDiscoveryEnabled()).isTrue();
    }

    @Test
    void refreshDataIsAnImportCommand() {
        assertThat(ImportCommand.isImport(new String[]{"--refresh-data"})).isTrue();
        assertThat(ImportCommand.isImport(new String[]{"--import-fdc=/data/x.zip"})).isTrue();
        assertThat(ImportCommand.isImport(new String[]{"--import-off"})).isTrue();
        assertThat(ImportCommand.isImport(new String[]{"--sign-packs"})).isTrue();
        assertThat(ImportCommand.isImport(new String[]{"--refresh-database", "--server.port=8081"})).isFalse();
    }
}
