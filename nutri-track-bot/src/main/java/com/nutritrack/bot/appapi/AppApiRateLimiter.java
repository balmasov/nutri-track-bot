package com.nutritrack.bot.appapi;

import java.time.Duration;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.LongSupplier;

/**
 * A token bucket per client: {@code burst} requests at once, refilled at {@code perMinute} per minute (or
 * {@code perPeriod} per {@code period}). Buckets live in memory of this instance only (never logged or stored).
 * <p>
 * The number of clients tracked at once is bounded by {@code maxClients}. When the map is full, the buckets that
 * are full again (idle clients: forgetting them loses nothing) are dropped; if that frees no room, a <b>new</b>
 * client is refused until some bucket refills (it fails closed). Clients already tracked keep their own budget.
 * Thread-safe.
 */
public final class AppApiRateLimiter {

    private static final long NANOS_PER_MINUTE = 60_000_000_000L;
    /** Retry-After for a new client while the map is full of active clients. */
    static final long FULL_RETRY_SECONDS = 60;
    static final long EVICT_INTERVAL_NANOS = 1_000_000_000L;
    /** Slack for floating-point sums: 0.4 + 0.6 of a token is a token. */
    private static final double ROUNDING = 1e-6;

    private final double tokensPerNano;
    private final int burst;
    private final int maxClients;
    private final LongSupplier nanoTime;
    private final ConcurrentHashMap<String, Bucket> buckets = new ConcurrentHashMap<>();
    /** When the map was last swept: at most once per {@link #EVICT_INTERVAL_NANOS}, so a flood of new clients
     *  against a full map costs one sweep a second, not one per request. */
    private final AtomicLong lastEvict;

    private static final class Bucket {
        double tokens;
        long updatedAt;

        Bucket(double tokens, long now) {
            this.tokens = tokens;
            this.updatedAt = now;
        }
    }

    public AppApiRateLimiter(int perMinute, int burst, int maxClients) {
        this(perMinute, Duration.ofMinutes(1), burst, maxClients, System::nanoTime);
    }

    /** {@code perPeriod} requests per {@code period} (e.g. 20 a day), {@code burst} at once. */
    public AppApiRateLimiter(int perPeriod, Duration period, int burst, int maxClients) {
        this(perPeriod, period, burst, maxClients, System::nanoTime);
    }

    AppApiRateLimiter(int perMinute, int burst, int maxClients, LongSupplier nanoTime) {
        this(perMinute, Duration.ofMinutes(1), burst, maxClients, nanoTime);
    }

    AppApiRateLimiter(int perPeriod, Duration period, int burst, int maxClients, LongSupplier nanoTime) {
        if (perPeriod <= 0 || burst <= 0 || maxClients <= 0 || period == null || period.isZero() || period.isNegative()) {
            throw new IllegalArgumentException("perPeriod, period, burst and maxClients must be positive");
        }
        this.tokensPerNano = (double) perPeriod / period.toNanos();
        this.burst = burst;
        this.maxClients = maxClients;
        this.nanoTime = nanoTime;
        this.lastEvict = new AtomicLong(nanoTime.getAsLong() - EVICT_INTERVAL_NANOS);
    }

    /**
     * Takes one request from the client's budget.
     *
     * @return 0 when the request may proceed, otherwise the seconds to wait before the next one (at least 1)
     */
    public long tryAcquire(String client) {
        long now = nanoTime.getAsLong();
        if (buckets.size() >= maxClients && !buckets.containsKey(client)) {
            long last = lastEvict.get();
            if (now - last >= EVICT_INTERVAL_NANOS && lastEvict.compareAndSet(last, now)) {
                evict(now);
            }
            if (buckets.size() >= maxClients) {
                return FULL_RETRY_SECONDS; // every tracked client is active: refuse a new one, never forget a debt
            }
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

    /** Forgets the clients whose bucket is full again (idle: their budget is back where a new one starts). */
    private void evict(long now) {
        buckets.entrySet().removeIf(entry -> {
            Bucket bucket = entry.getValue();
            synchronized (bucket) {
                refill(bucket, now);
                return bucket.tokens >= burst - ROUNDING;
            }
        });
    }
}
