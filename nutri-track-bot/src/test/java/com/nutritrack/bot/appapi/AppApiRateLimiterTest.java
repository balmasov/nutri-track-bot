package com.nutritrack.bot.appapi;

import org.junit.jupiter.api.Test;

import java.util.concurrent.atomic.AtomicLong;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AppApiRateLimiterTest {

    private static final long SECOND = 1_000_000_000L;

    private final AtomicLong now = new AtomicLong(1_000 * SECOND);

    private AppApiRateLimiter limiter(int perMinute, int burst, int maxClients) {
        return new AppApiRateLimiter(perMinute, burst, maxClients, now::get);
    }

    @Test
    void allowsTheBurstThenAnswersHowLongToWait() {
        AppApiRateLimiter limiter = limiter(60, 5, 100);

        for (int i = 0; i < 5; i++) {
            assertThat(limiter.tryAcquire("203.0.113.7")).isZero();
        }
        // 60 per minute = one token per second
        assertThat(limiter.tryAcquire("203.0.113.7")).isEqualTo(1);
    }

    @Test
    void refillsWithTime() {
        AppApiRateLimiter limiter = limiter(60, 2, 100);
        assertThat(limiter.tryAcquire("a")).isZero();
        assertThat(limiter.tryAcquire("a")).isZero();
        assertThat(limiter.tryAcquire("a")).isPositive();

        now.addAndGet(SECOND);
        assertThat(limiter.tryAcquire("a")).isZero();
        assertThat(limiter.tryAcquire("a")).isPositive();

        // never more than the burst, however long the client was away
        now.addAndGet(3600 * SECOND);
        assertThat(limiter.tryAcquire("a")).isZero();
        assertThat(limiter.tryAcquire("a")).isZero();
        assertThat(limiter.tryAcquire("a")).isPositive();
    }

    @Test
    void retryAfterIsTheTimeToTheNextToken() {
        // 6 per minute = one token per 10 seconds
        AppApiRateLimiter limiter = limiter(6, 1, 100);
        assertThat(limiter.tryAcquire("a")).isZero();
        assertThat(limiter.tryAcquire("a")).isEqualTo(10);
        now.addAndGet(4 * SECOND);
        assertThat(limiter.tryAcquire("a")).isEqualTo(6);
        now.addAndGet(6 * SECOND);
        assertThat(limiter.tryAcquire("a")).isZero();
    }

    @Test
    void clientsHaveSeparateBudgets() {
        AppApiRateLimiter limiter = limiter(60, 1, 100);
        assertThat(limiter.tryAcquire("a")).isZero();
        assertThat(limiter.tryAcquire("a")).isPositive();
        assertThat(limiter.tryAcquire("b")).isZero();
    }

    @Test
    void forgetsIdleClientsWhenTheMapIsFull() {
        AppApiRateLimiter limiter = limiter(60, 1, 3);
        limiter.tryAcquire("a");
        limiter.tryAcquire("b");
        limiter.tryAcquire("c");
        assertThat(limiter.trackedClients()).isEqualTo(3);

        // a, b and c have their token back after a second: they are forgotten when a fourth client comes
        now.addAndGet(2 * SECOND);
        assertThat(limiter.tryAcquire("d")).isZero();
        assertThat(limiter.trackedClients()).isEqualTo(1);
    }

    @Test
    void staysBoundedWhenEveryClientIsActive() {
        AppApiRateLimiter limiter = limiter(60, 1, 3);
        for (int i = 0; i < 50; i++) {
            assertThat(limiter.tryAcquire("client-" + i)).isZero();
            assertThat(limiter.trackedClients()).isLessThanOrEqualTo(3);
        }
    }

    @Test
    void rejectsNonsenseSettings() {
        assertThatThrownBy(() -> new AppApiRateLimiter(0, 1, 1)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new AppApiRateLimiter(1, 0, 1)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void propertiesHaveDocumentedDefaults() {
        AppApiProperties properties = new AppApiProperties(null, null, null);
        assertThat(properties.key()).isEmpty();
        assertThat(properties.rateLimit().perMinute()).isEqualTo(300);
        assertThat(properties.rateLimit().burst()).isEqualTo(60);
        assertThat(properties.packs().keepVersions()).isEqualTo(2);
    }
}
