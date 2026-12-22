package com.nutritrack.bot.appapi.relay;

import com.nutritrack.bot.appapi.AppApiException;
import com.nutritrack.bot.appapi.AppDto;
import org.springframework.http.HttpStatus;

/** {@code 429 rate_limited} decided by the service (not the guard), answered with {@code Retry-After}. */
public class RelayRateLimited extends AppApiException {

    private final long retryAfterSeconds;

    public RelayRateLimited(long retryAfterSeconds) {
        super(HttpStatus.TOO_MANY_REQUESTS, AppDto.Error.of("rate_limited"));
        this.retryAfterSeconds = Math.max(1, retryAfterSeconds);
    }

    public long retryAfterSeconds() {
        return retryAfterSeconds;
    }
}
