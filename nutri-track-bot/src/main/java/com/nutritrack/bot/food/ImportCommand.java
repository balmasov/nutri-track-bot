package com.nutritrack.bot.food;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;

import java.util.Arrays;
import java.util.List;
import java.util.stream.Stream;

/**
 * Runs the application as a one-off importer instead of the bot: no web server, no Telegram
 * connection, no scheduled jobs, exits when {@link ImportRunner} is done (exit code 0 on success).
 * Used by {@code docker compose run --rm importer}.
 */
public final class ImportCommand {

    public static final String IMPORT_FDC = "import-fdc";
    public static final String IMPORT_OFF = "import-off";
    /** The weekly data refresh on demand: new FDC releases, the Open Food Facts dump, the packs. */
    public static final String REFRESH_DATA = "refresh-data";

    private static final List<String> OPTIONS = List.of(IMPORT_FDC, IMPORT_OFF, REFRESH_DATA);

    private ImportCommand() {
    }

    public static boolean isImport(String[] args) {
        return Arrays.stream(args).anyMatch(arg -> OPTIONS.stream()
                .anyMatch(option -> arg.equals("--" + option) || arg.startsWith("--" + option + "=")));
    }

    public static int run(Class<?> application, String[] args) {
        // Command-line arguments outrank application.yml / environment variables (BOT_MODE etc.).
        // scheduler.enabled=false: the importer must not pick up the bot's jobs (reminders, the weekly refresh).
        String[] importArgs = Stream.concat(
                Stream.of("--bot.mode=none", "--off.import-job.enabled=false", "--scheduler.enabled=false"),
                Arrays.stream(args)).toArray(String[]::new);
        ConfigurableApplicationContext context = new SpringApplicationBuilder(application)
                .web(WebApplicationType.NONE)
                .run(importArgs);
        return SpringApplication.exit(context);
    }
}
