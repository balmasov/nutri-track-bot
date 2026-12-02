package com.nutritrack.bot.food.off;

import java.time.Clock;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.Deque;

/** At most {@code permits} acquisitions per {@code window}. Thread-safe. */
public final class SlidingWindowRateLimiter {

    private final int permits;
    private final long windowMillis;
    private final Clock clock;
    private final Deque<Long> acquired = new ArrayDeque<>();

    public SlidingWindowRateLimiter(int permits, Duration window) {
        this(permits, window, Clock.systemUTC());
    }

    SlidingWindowRateLimiter(int permits, Duration window, Clock clock) {
        this.permits = permits;
        this.windowMillis = window.toMillis();
        this.clock = clock;
    }

    public synchronized boolean tryAcquire() {
        long now = clock.millis();
        while (!acquired.isEmpty() && acquired.peekFirst() <= now - windowMillis) {
            acquired.pollFirst();
        }
        if (acquired.size() >= permits) {
            return false;
        }
        acquired.addLast(now);
        return true;
    }
}
