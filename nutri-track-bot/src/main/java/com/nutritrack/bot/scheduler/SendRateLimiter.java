package com.nutritrack.bot.scheduler;

import java.util.function.LongSupplier;

/**
 * Global limit of bot-initiated sends: at most {@code permitsPerSecond} on average, with a burst of one
 * second's worth. {@link #acquire()} blocks the calling job thread (never a chat lane) until a permit is free,
 * so a burst of reminders at 12:30 is spread out instead of hitting Telegram's broadcast limit. Thread-safe.
 */
public class SendRateLimiter {

    private final double permitsPerNano;
    private final double maxPermits;
    private final LongSupplier nanoTime;
    private final Sleeper sleeper;

    private double available;
    private long lastRefill;

    /** Sleeps for nanoseconds; replaced in tests. */
    @FunctionalInterface
    public interface Sleeper {
        void sleep(long nanos) throws InterruptedException;
    }

    public SendRateLimiter(double permitsPerSecond) {
        this(permitsPerSecond, System::nanoTime,
                nanos -> Thread.sleep(nanos / 1_000_000, (int) (nanos % 1_000_000)));
    }

    public SendRateLimiter(double permitsPerSecond, LongSupplier nanoTime, Sleeper sleeper) {
        if (!(permitsPerSecond > 0)) {
            throw new IllegalArgumentException("reminders.sends-per-second must be > 0, was " + permitsPerSecond);
        }
        this.permitsPerNano = permitsPerSecond / 1e9;
        this.maxPermits = Math.max(1, permitsPerSecond);
        this.nanoTime = nanoTime;
        this.sleeper = sleeper;
        this.available = maxPermits;
        this.lastRefill = nanoTime.getAsLong();
    }

    /** Blocks until a permit is available and takes it. */
    public void acquire() throws InterruptedException {
        while (true) {
            long wait;
            synchronized (this) {
                refill();
                if (available >= 1) {
                    available -= 1;
                    return;
                }
                wait = (long) Math.ceil((1 - available) / permitsPerNano);
            }
            sleeper.sleep(Math.max(wait, 1));
        }
    }

    private void refill() {
        long now = nanoTime.getAsLong();
        available = Math.min(maxPermits, available + (now - lastRefill) * permitsPerNano);
        lastRefill = now;
    }
}
