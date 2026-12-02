package com.nutritrack.bot.food.off;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

/**
 * Open Food Facts settings ({@code off.*}).
 *
 * @param userAgent   sent with every request (OFF etiquette: app name, no personal data)
 * @param dumpUrl     JSONL dump (.jsonl or .jsonl.gz), URL or local path
 * @param importJob   nightly dump import
 * @param live        last-resort single-product API lookups
 */
@ConfigurationProperties("off")
public record OffProperties(String userAgent, String dumpUrl, ImportJob importJob, Live live) {

    public OffProperties {
        userAgent = userAgent == null || userAgent.isBlank() ? "NutriTrackBot/1.0 (Telegram food logging bot)" : userAgent;
        dumpUrl = dumpUrl == null || dumpUrl.isBlank()
                ? "https://static.openfoodfacts.org/data/openfoodfacts-products.jsonl.gz" : dumpUrl;
        importJob = importJob == null ? new ImportJob(false, null) : importJob;
        live = live == null ? new Live(true, null, 0, null, null) : live;
    }

    /** @param enabled off by default (dev); the dump is ~14 GB compressed */
    public record ImportJob(boolean enabled, String cron) {
        public ImportJob {
            cron = cron == null || cron.isBlank() ? "0 30 3 * * *" : cron;
        }
    }

    /**
     * @param maxPerMinute  OFF asks for at most ~10 product reads per minute from one app
     * @param recheckAfter  how long a "not found" answer is cached before asking OFF again
     */
    public record Live(boolean enabled, String baseUrl, int maxPerMinute, Duration recheckAfter, Duration timeout) {
        public Live {
            baseUrl = baseUrl == null || baseUrl.isBlank() ? "https://world.openfoodfacts.org" : baseUrl;
            maxPerMinute = maxPerMinute <= 0 ? 10 : maxPerMinute;
            recheckAfter = recheckAfter == null ? Duration.ofDays(7) : recheckAfter;
            timeout = timeout == null ? Duration.ofSeconds(5) : timeout;
        }
    }
}
