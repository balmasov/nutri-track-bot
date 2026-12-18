package com.nutritrack.bot.appapi;

import org.junit.jupiter.api.Test;

import java.time.Duration;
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
    void sweepsAFullMapAtMostOnceASecond() {
        AppApiRateLimiter limiter = limiter(600, 1, 2); // a token every 0.1 s
        assertThat(limiter.tryAcquire("a")).isZero();
        assertThat(limiter.tryAcquire("b")).isZero();
        now.addAndGet(SECOND / 20);
        assertThat(limiter.tryAcquire("c")).as("swept: nobody idle yet").isEqualTo(AppApiRateLimiter.FULL_RETRY_SECONDS);

        // a and b are idle again, but the last sweep was less than a second ago: no sweep, still refused
        now.addAndGet(SECOND / 2);
        assertThat(limiter.tryAcquire("d")).isEqualTo(AppApiRateLimiter.FULL_RETRY_SECONDS);
        assertThat(limiter.trackedClients()).isEqualTo(2);

        // a second after the last sweep the next one runs and makes room
        now.addAndGet(SECOND / 2);
        assertThat(limiter.tryAcquire("e")).isZero();
        assertThat(limiter.trackedClients()).isEqualTo(1);
    }

    @Test
    void failsClosedWhenEveryTrackedClientIsActive() {
        AppApiRateLimiter limiter = limiter(60, 1, 3);
        for (String client : new String[] {"a", "b", "c"}) {
            assertThat(limiter.tryAcquire(client)).isZero();
        }
        // the map is full of clients that still owe: a new one is refused, nobody's budget is forgotten
        for (int i = 0; i < 50; i++) {
            assertThat(limiter.tryAcquire("new-" + i)).isEqualTo(AppApiRateLimiter.FULL_RETRY_SECONDS);
            assertThat(limiter.trackedClients()).isEqualTo(3);
        }
        assertThat(limiter.tryAcquire("a")).as("a's empty bucket was kept").isPositive();

        // once one of them is idle again (its bucket full), it makes room for a new client
        now.addAndGet(2 * SECOND);
        assertThat(limiter.tryAcquire("new-0")).isZero();
    }

    @Test
    void aBudgetCanBePerDay() {
        AppApiRateLimiter limiter = new AppApiRateLimiter(3, Duration.ofDays(1), 3, 100, now::get);
        for (int i = 0; i < 3; i++) {
            assertThat(limiter.tryAcquire("203.0.113.7")).isZero();
        }
        long wait = limiter.tryAcquire("203.0.113.7");
        assertThat(wait).isEqualTo(8 * 3600); // one token per 8 hours
        now.addAndGet(8 * 3600 * SECOND);
        assertThat(limiter.tryAcquire("203.0.113.7")).isZero();
        assertThat(limiter.tryAcquire("203.0.113.7")).isPositive();
    }

    @Test
    void rejectsNonsenseSettings() {
        assertThatThrownBy(() -> new AppApiRateLimiter(0, 1, 1)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new AppApiRateLimiter(1, 0, 1)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new AppApiRateLimiter(1, Duration.ZERO, 1, 1)).isInstanceOf(IllegalArgumentException.class);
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
