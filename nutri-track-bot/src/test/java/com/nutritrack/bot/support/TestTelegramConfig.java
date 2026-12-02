package com.nutritrack.bot.support;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

@TestConfiguration(proxyBeanMethods = false)
public class TestTelegramConfig {

    @Bean
    @Primary
    CapturingTelegramBot capturingTelegramBot() {
        return new CapturingTelegramBot();
    }

    @Bean
    @Primary
    FakeTelegramFiles fakeTelegramFiles() {
        return new FakeTelegramFiles();
    }
}
