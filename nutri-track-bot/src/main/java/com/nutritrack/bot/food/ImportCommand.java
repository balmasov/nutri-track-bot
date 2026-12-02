package com.nutritrack.bot.food;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;

import java.util.Arrays;
import java.util.stream.Stream;

/**
 * Runs the application as a one-off importer instead of the bot: no web server, no Telegram
 * connection, exits when {@link ImportRunner} is done (exit code 0 on success).
 * Used by {@code docker compose run --rm importer}.
 */
public final class ImportCommand {

    public static final String IMPORT_FDC = "import-fdc";
    public static final String IMPORT_OFF = "import-off";

    private ImportCommand() {
    }

    public static boolean isImport(String[] args) {
        return Arrays.stream(args).anyMatch(arg -> arg.equals("--" + IMPORT_FDC) || arg.startsWith("--" + IMPORT_FDC + "=")
                || arg.equals("--" + IMPORT_OFF) || arg.startsWith("--" + IMPORT_OFF + "="));
    }

    public static int run(Class<?> application, String[] args) {
        // Command-line arguments outrank application.yml / environment variables (BOT_MODE etc.).
        String[] importArgs = Stream.concat(Stream.of("--bot.mode=none", "--off.import-job.enabled=false"),
                Arrays.stream(args)).toArray(String[]::new);
        ConfigurableApplicationContext context = new SpringApplicationBuilder(application)
                .web(WebApplicationType.NONE)
                .run(importArgs);
        return SpringApplication.exit(context);
    }
}
