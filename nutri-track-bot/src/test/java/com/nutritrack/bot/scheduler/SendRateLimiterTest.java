package com.nutritrack.bot.scheduler;

import org.junit.jupiter.api.Test;

import java.util.concurrent.atomic.AtomicLong;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SendRateLimiterTest {

    @Test
    void burstOfOneSecondThenSteadyRate() throws InterruptedException {
        AtomicLong now = new AtomicLong(0);
        AtomicLong slept = new AtomicLong(0);
        SendRateLimiter limiter = new SendRateLimiter(20, now::get, nanos -> {
            slept.addAndGet(nanos);
            now.addAndGet(nanos);
        });
        for (int i = 0; i < 20; i++) {
            limiter.acquire();
        }
        assertThat(slept.get()).isZero();
        // the next 40 permits take 2 s at 20/s
        for (int i = 0; i < 40; i++) {
            limiter.acquire();
        }
        assertThat(now.get()).isBetween(1_990_000_000L, 2_010_000_000L);
    }

    @Test
    void rejectsANonPositiveRate() {
        assertThatThrownBy(() -> new SendRateLimiter(0)).isInstanceOf(IllegalArgumentException.class);
    }
}
