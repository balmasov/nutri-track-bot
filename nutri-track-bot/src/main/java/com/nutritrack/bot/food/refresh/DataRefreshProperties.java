package com.nutritrack.bot.food.refresh;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

import java.time.Duration;

/**
 * {@code data-refresh.*}: the weekly refresh of the reference data and of the offline packs.
 *
 * @param enabled         run the refresh on schedule in this instance's cluster (DATA_REFRESH_ENABLED); the
 *                        manual {@code --refresh-data} works either way
 * @param cron            when (cron with seconds, UTC; DATA_REFRESH_CRON), default Sunday 03:00
 * @param fdcDiscoveryUrl the FDC download page the latest release of each dataset is read from
 *                        (FDC_DISCOVERY_URL); empty: no discovery, FDC_IMPORT_SOURCES are used as they are
 * @param offEnabled      also load the Open Food Facts dump (DATA_REFRESH_OFF_ENABLED)
 * @param httpTimeout     for the download page and for asking a source about its file (not for downloads)
 */
@ConfigurationProperties("data-refresh")
public record DataRefreshProperties(
        @DefaultValue("true") boolean enabled,
        @DefaultValue(DEFAULT_CRON) String cron,
        @DefaultValue(DEFAULT_DISCOVERY_URL) String fdcDiscoveryUrl,
        @DefaultValue("true") boolean offEnabled,
        @DefaultValue("60s") Duration httpTimeout) {

    /** Sunday 03:00 UTC. */
    public static final String DEFAULT_CRON = "0 0 3 * * SUN";

    /** With the trailing slash: without it the site redirects from https to http, which is not followed. */
    public static final String DEFAULT_DISCOVERY_URL = "https://fdc.nal.usda.gov/download-datasets/";

    public DataRefreshProperties {
        cron = cron == null || cron.isBlank() ? DEFAULT_CRON : cron.strip();
        fdcDiscoveryUrl = fdcDiscoveryUrl == null ? "" : fdcDiscoveryUrl.strip();
    }

    public boolean fdcDiscoveryEnabled() {
        return !fdcDiscoveryUrl.isEmpty();
    }
}
