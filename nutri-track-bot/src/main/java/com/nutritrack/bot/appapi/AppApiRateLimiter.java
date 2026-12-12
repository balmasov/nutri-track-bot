package com.nutritrack.bot.appapi;

import java.util.concurrent.ConcurrentHashMap;
import java.util.function.LongSupplier;

/**
 * A token bucket per client: {@code burst} requests at once, refilled at {@code perMinute} per minute.
 * Buckets live in memory of this instance only (never logged or stored); a full bucket is forgotten, and
 * when more than {@code maxClients} are tracked at once the idle ones are dropped first.
 * Thread-safe.
 */
public final class AppApiRateLimiter {

    private static final long NANOS_PER_MINUTE = 60_000_000_000L;
    /** Slack for floating-point sums: 0.4 + 0.6 of a token is a token. */
    private static final double ROUNDING = 1e-6;

    private final double tokensPerNano;
    private final int burst;
    private final int maxClients;
    private final LongSupplier nanoTime;
    private final ConcurrentHashMap<String, Bucket> buckets = new ConcurrentHashMap<>();

    private static final class Bucket {
        double tokens;
        long updatedAt;

        Bucket(double tokens, long now) {
            this.tokens = tokens;
            this.updatedAt = now;
        }
    }

    public AppApiRateLimiter(int perMinute, int burst, int maxClients) {
        this(perMinute, burst, maxClients, System::nanoTime);
    }

    AppApiRateLimiter(int perMinute, int burst, int maxClients, LongSupplier nanoTime) {
        if (perMinute <= 0 || burst <= 0 || maxClients <= 0) {
            throw new IllegalArgumentException("perMinute, burst and maxClients must be positive");
        }
        this.tokensPerNano = (double) perMinute / NANOS_PER_MINUTE;
        this.burst = burst;
        this.maxClients = maxClients;
        this.nanoTime = nanoTime;
    }

    /**
     * Takes one request from the client's budget.
     *
     * @return 0 when the request may proceed, otherwise the seconds to wait before the next one (at least 1)
     */
    public long tryAcquire(String client) {
        long now = nanoTime.getAsLong();
        if (buckets.size() >= maxClients && !buckets.containsKey(client)) {
            evict(now);
        }
        Bucket bucket = buckets.computeIfAbsent(client, key -> new Bucket(burst, now));
        synchronized (bucket) {
            refill(bucket, now);
            if (bucket.tokens >= 1 - ROUNDING) {
                bucket.tokens = Math.max(0, bucket.tokens - 1);
                return 0;
            }
            double nanosToNextToken = (1 - bucket.tokens) / tokensPerNano;
            return Math.max(1, (long) Math.ceil(nanosToNextToken / 1_000_000_000d - ROUNDING));
        }
    }

    /** Clients currently tracked (for tests and diagnostics). */
    int trackedClients() {
        return buckets.size();
    }

    private void refill(Bucket bucket, long now) {
        long elapsed = now - bucket.updatedAt;
        if (elapsed > 0) {
            bucket.tokens = Math.min(burst, bucket.tokens + elapsed * tokensPerNano);
            bucket.updatedAt = now;
        }
    }

    /** Forgets clients whose bucket is full again; if every client is active, starts over (fails open). */
    private void evict(long now) {
        buckets.entrySet().removeIf(entry -> {
            Bucket bucket = entry.getValue();
            synchronized (bucket) {
                refill(bucket, now);
                return bucket.tokens >= burst;
            }
        });
        if (buckets.size() >= maxClients) {
            buckets.clear();
        }
    }
}
