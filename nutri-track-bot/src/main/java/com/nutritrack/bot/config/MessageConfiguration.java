package com.nutritrack.bot.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
public class MessageConfiguration {

    @Bean
    MessageConfig messageConfig() {
        return new MessageConfig("messages.properties");
    }
}
