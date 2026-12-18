package com.nutritrack.bot.appapi.relay;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.util.unit.DataSize;

import java.time.Duration;

/**
 * {@code app-api.relay.*}: the end-to-end-encrypted mailbox relay (P2-DESIGN.md §3). The limits that are part of
 * the wire contract (256 KiB per message, 50 messages per send, 4 KiB invite payload, ...) are constants in
 * {@link RelayService}; what is here may differ between servers.
 *
 * @param maxRequestSize     largest request body accepted (RELAY_MAX_REQUEST_SIZE)
 * @param pageMaxSize        a page of {@code GET /messages} stops after this much ciphertext (at least one message)
 * @param mailboxMaxMessages messages waiting in one mailbox (RELAY_MAILBOX_MAX_MESSAGES)
 * @param mailboxMaxSize     bytes waiting in one mailbox (RELAY_MAILBOX_MAX_SIZE)
 * @param maxTotalSize       bytes waiting in all mailboxes together; beyond it a send gets {@code relay_full}
 *                           (RELAY_MAX_TOTAL_BYTES)
 * @param senderDailySize    bytes one device may store per day (UTC); beyond it {@code daily_quota}
 *                           (RELAY_SENDER_DAILY_BYTES)
 * @param senderWaitingSize  bytes one device may have waiting in all mailboxes together (sent, not acked yet); beyond
 *                           it {@code sender_full} (RELAY_SENDER_WAITING_BYTES)
 * @param messageRetention   an unacked message is deleted after this (RELAY_MESSAGE_RETENTION)
 * @param inviteLifetime     an invite expires after this (RELAY_INVITE_LIFETIME)
 * @param tokenLifetime      a bearer token is valid this long (RELAY_TOKEN_LIFETIME)
 * @param challengeLifetime  a login challenge is valid this long (RELAY_CHALLENGE_LIFETIME)
 * @param deviceRetention    a device not seen for longer is deleted with everything of it (RELAY_DEVICE_RETENTION)
 * @param unusedDeviceRetention a device that never logged in is deleted after this (RELAY_UNUSED_DEVICE_RETENTION)
 * @param cleanup            the recurring {@code relay-cleanup} task
 * @param rateLimit          request budgets
 */
@ConfigurationProperties("app-api.relay")
public record RelayProperties(DataSize maxRequestSize, DataSize pageMaxSize, int mailboxMaxMessages,
                              DataSize mailboxMaxSize, DataSize maxTotalSize, DataSize senderDailySize,
                              DataSize senderWaitingSize,
                              Duration messageRetention, Duration inviteLifetime,
                              Duration tokenLifetime, Duration challengeLifetime, Duration deviceRetention,
                              Duration unusedDeviceRetention, Cleanup cleanup, RateLimit rateLimit) {

    public RelayProperties {
        maxRequestSize = positive(maxRequestSize, DataSize.ofMegabytes(6));
        pageMaxSize = positive(pageMaxSize, DataSize.ofMegabytes(4));
        mailboxMaxMessages = mailboxMaxMessages <= 0 ? 1000 : mailboxMaxMessages;
        mailboxMaxSize = positive(mailboxMaxSize, DataSize.ofMegabytes(32));
        maxTotalSize = positive(maxTotalSize, DataSize.ofGigabytes(2));
        senderDailySize = positive(senderDailySize, DataSize.ofMegabytes(64));
        senderWaitingSize = positive(senderWaitingSize, DataSize.ofMegabytes(64));
        messageRetention = positive(messageRetention, Duration.ofDays(30));
        inviteLifetime = positive(inviteLifetime, Duration.ofDays(7));
        tokenLifetime = positive(tokenLifetime, Duration.ofHours(1));
        challengeLifetime = positive(challengeLifetime, Duration.ofMinutes(5));
        deviceRetention = positive(deviceRetention, Duration.ofDays(180));
        unusedDeviceRetention = positive(unusedDeviceRetention, Duration.ofDays(7));
        cleanup = cleanup == null ? new Cleanup(true, null) : cleanup;
        rateLimit = rateLimit == null ? new RateLimit(0, 0, 0, 0, 0, 0) : rateLimit;
    }

    /** The defaults, as if nothing were configured. */
    public static RelayProperties defaults() {
        return new RelayProperties(null, null, 0, null, null, null, null, null, null, null, null, null, null, null, null);
    }

    /**
     * @param enabled  false: the task is registered but does nothing (RELAY_CLEANUP_ENABLED)
     * @param interval time between two runs (RELAY_CLEANUP_INTERVAL)
     */
    public record Cleanup(boolean enabled, Duration interval) {
        public Cleanup {
            interval = positive(interval, Duration.ofHours(1));
        }
    }

    /**
     * Token buckets kept in memory only, never logged.
     *
     * @param publicPerMinute calls without a token (register, challenge, token, read invite) per client address
     * @param publicBurst     ... and how many may come at once
     * @param devicePerMinute authenticated calls per device
     * @param deviceBurst     ... and how many may come at once
     * @param registrationsPerDay new devices per client address per day, on top of the public per-minute budget
     *                        (RELAY_REGISTRATIONS_PER_DAY)
     * @param maxClients      buckets remembered at the same time (per kind); when all are busy a new client gets 429
     */
    public record RateLimit(int publicPerMinute, int publicBurst, int devicePerMinute, int deviceBurst,
                            int registrationsPerDay, int maxClients) {
        public RateLimit {
            publicPerMinute = publicPerMinute <= 0 ? 30 : publicPerMinute;
            publicBurst = publicBurst <= 0 ? 10 : publicBurst;
            devicePerMinute = devicePerMinute <= 0 ? 240 : devicePerMinute;
            deviceBurst = deviceBurst <= 0 ? 60 : deviceBurst;
            registrationsPerDay = registrationsPerDay <= 0 ? 20 : registrationsPerDay;
            maxClients = maxClients <= 0 ? 50_000 : maxClients;
        }
    }

    private static DataSize positive(DataSize value, DataSize fallback) {
        return value == null || value.toBytes() <= 0 ? fallback : value;
    }

    private static Duration positive(Duration value, Duration fallback) {
        return value == null || value.isZero() || value.isNegative() ? fallback : value;
    }
}
