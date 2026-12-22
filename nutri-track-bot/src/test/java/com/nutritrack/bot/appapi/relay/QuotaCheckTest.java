package com.nutritrack.bot.appapi.relay;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class QuotaCheckTest {

    private static final int MAX_MESSAGES = 1000;
    private static final long MAX_BYTES = 32L * 1024 * 1024;

    private static boolean fits(long messages, long bytes, long size) {
        return QuotaCheck.fits(new RelayRepository.Usage(messages, bytes), size, MAX_MESSAGES, MAX_BYTES);
    }

    @Test
    void anEmptyMailboxTakesTheLargestMessage() {
        assertThat(fits(0, 0, RelayService.MAX_MESSAGE_BYTES)).isTrue();
    }

    @Test
    void theThousandthMessageFitsTheNextDoesNot() {
        assertThat(fits(999, 1000, 1064)).isTrue();
        assertThat(fits(1000, 1000, 1064)).isFalse();
    }

    @Test
    void bytesUpToTheLimitInclusive() {
        assertThat(fits(10, MAX_BYTES - 1064, 1064)).isTrue();
        assertThat(fits(10, MAX_BYTES - 1063, 1064)).isFalse();
        assertThat(fits(10, MAX_BYTES, 1)).isFalse();
    }

    @Test
    void bothLimitsApply() {
        assertThat(fits(1000, 0, 1)).isFalse();
        assertThat(fits(0, MAX_BYTES, 1)).isFalse();
    }
}
