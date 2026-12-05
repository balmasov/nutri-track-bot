package com.nutritrack.bot;

import com.nutritrack.bot.food.ImportCommand;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@ConfigurationPropertiesScan
@EnableScheduling
public class NutriTrackBotApplication {

    public static void main(String[] args) {
        if (ImportCommand.isImport(args)) {
            // docker compose run --rm importer: load reference data, then exit
            System.exit(ImportCommand.run(NutriTrackBotApplication.class, args));
        }
        SpringApplication.run(NutriTrackBotApplication.class, args);
    }
}
