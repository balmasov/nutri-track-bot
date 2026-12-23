package com.nutritrack.bot.appapi;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * {@code app-api.*}: the public food API for the mobile app.
 *
 * @param key       optional static key the app sends as {@code X-App-Key} (APP_API_KEY). It only filters
 *                  casual scraping: it ships inside the app, so it is not a secret and not authentication.
 *                  Empty: no check.
 * @param rateLimit per-client request budget
 * @param packs     where the offline packs live
 */
@ConfigurationProperties("app-api")
public record AppApiProperties(String key, RateLimit rateLimit, Packs packs) {

    public AppApiProperties {
        key = key == null ? "" : key.strip();
        rateLimit = rateLimit == null ? new RateLimit(0, 0, 0) : rateLimit;
        packs = packs == null ? new Packs(null, 0, 0, null) : packs;
    }

    /**
     * A token bucket per client address.
     *
     * @param perMinute  requests refilled per minute (APP_API_RATE_LIMIT_PER_MINUTE)
     * @param burst      bucket size: requests allowed at once (APP_API_RATE_LIMIT_BURST)
     * @param maxClients client addresses remembered at the same time
     */
    public record RateLimit(int perMinute, int burst, int maxClients) {
        public RateLimit {
            perMinute = perMinute <= 0 ? 300 : perMinute;
            burst = burst <= 0 ? 60 : burst;
            maxClients = maxClients <= 0 ? 50_000 : maxClients;
        }
    }

    /**
     * @param dir          directory of the pack files and their manifest (APP_PACKS_DIR)
     * @param keepVersions versions of a pack kept on disk, so a download in flight can finish
     * @param fetchSize    rows per database round trip while a pack is built
     * @param signingKey   Ed25519 private key the manifest is signed with (APP_PACKS_SIGNING_KEY); empty: unsigned
     */
    public record Packs(String dir, int keepVersions, int fetchSize, String signingKey) {
        public Packs {
            dir = dir == null || dir.isBlank() ? System.getProperty("java.io.tmpdir") + "/nutri-packs" : dir;
            keepVersions = keepVersions <= 0 ? 2 : keepVersions;
            fetchSize = fetchSize <= 0 ? 2000 : fetchSize;
            signingKey = signingKey == null ? "" : signingKey.strip();
        }

        /** Without the key: this text may end up in a log. */
        @Override
        public String toString() {
            return "Packs[dir=" + dir + ", keepVersions=" + keepVersions + ", fetchSize=" + fetchSize
                    + ", signingKey=" + (signingKey.isEmpty() ? "none" : "set") + "]";
        }
    }
}
