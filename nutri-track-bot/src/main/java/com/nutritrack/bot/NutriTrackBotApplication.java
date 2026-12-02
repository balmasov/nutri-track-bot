package com.nutritrack.bot;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

@SpringBootApplication
@ConfigurationPropertiesScan
public class NutriTrackBotApplication {

    public static void main(String[] args) {
        SpringApplication.run(NutriTrackBotApplication.class, args);
    }
}
