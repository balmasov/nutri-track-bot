package com.nutritrack.bot.appapi.relay;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * A relay endpoint called without a bearer token (register, challenge, token, read invite): {@link RelayGuard}
 * rate-limits it per client address instead of per device. Every other relay endpoint requires a token.
 */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
public @interface RelayPublic {
}
