package com.nutritrack.bot.appapi;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * The public food API for the mobile app under {@code /api/app/v1}: no accounts, no user data. Every
 * request passes {@link AppApiGuard}. No CORS configuration: the client is a native app, not a browser.
 */
@Configuration(proxyBeanMethods = false)
public class AppApiWebConfig implements WebMvcConfigurer {

    /** Everything the guard covers, whatever the version. */
    public static final String ROOT = "/api/app";
    /** Version 1 of the contract: additive changes only. */
    public static final String API = ROOT + "/v1";
    /** The mailbox relay ({@code appapi.relay}): not guarded here. */
    public static final String RELAY = API + "/relay";

    private final AppApiProperties properties;
    private final AppApiRateLimiter limiter;

    public AppApiWebConfig(AppApiProperties properties, AppApiRateLimiter limiter) {
        this.properties = properties;
        this.limiter = limiter;
    }

    @Configuration(proxyBeanMethods = false)
    static class LimiterConfig {
        @Bean
        AppApiRateLimiter appApiRateLimiter(AppApiProperties properties) {
            AppApiProperties.RateLimit limit = properties.rateLimit();
            return new AppApiRateLimiter(limit.perMinute(), limit.burst(), limit.maxClients());
        }
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        // The relay takes request bodies and has its own guard (RelayGuard, same logging rule).
        registry.addInterceptor(new AppApiGuard(properties.key(), limiter)).addPathPatterns(ROOT + "/**")
                .excludePathPatterns(RELAY + "/**");
    }
}
