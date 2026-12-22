package com.nutritrack.bot.appapi.relay;

import com.nutritrack.bot.appapi.AppApiProperties;
import com.nutritrack.bot.appapi.AppApiRateLimiter;
import com.nutritrack.bot.appapi.AppApiWebConfig;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * The mailbox relay under {@code /api/app/v1/relay}: every request passes {@link RelayGuard}, and only that guard
 * ({@link AppApiWebConfig} leaves this path out of the food API's guard).
 */
@Configuration(proxyBeanMethods = false)
public class RelayWebConfig implements WebMvcConfigurer {

    public static final String BASE = AppApiWebConfig.RELAY;

    private final AppApiProperties appApi;
    private final RelayProperties properties;
    private final RelayService service;

    public RelayWebConfig(AppApiProperties appApi, RelayProperties properties, RelayService service) {
        this.appApi = appApi;
        this.properties = properties;
        this.service = service;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        RelayProperties.RateLimit limit = properties.rateLimit();
        AppApiRateLimiter perAddress = new AppApiRateLimiter(limit.publicPerMinute(), limit.publicBurst(), limit.maxClients());
        AppApiRateLimiter perDevice = new AppApiRateLimiter(limit.devicePerMinute(), limit.deviceBurst(), limit.maxClients());
        registry.addInterceptor(new RelayGuard(appApi.key(), properties.maxRequestSize().toBytes(), perAddress, perDevice,
                service::authenticate)).addPathPatterns(BASE + "/**");
    }
}
