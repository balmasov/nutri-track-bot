package com.nutritrack.bot.food;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;

import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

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
    /** Signs the manifest of the packs that are there (a signing key that is new or was replaced); builds nothing. */
    public static final String SIGN_PACKS = "sign-packs";

    private static final Logger logger = LoggerFactory.getLogger(ImportCommand.class);

    private static final List<String> OPTIONS = List.of(IMPORT_FDC, IMPORT_OFF, REFRESH_DATA, SIGN_PACKS);

    private ImportCommand() {
    }

    public static boolean isImport(String[] args) {
        return Arrays.stream(args).anyMatch(arg -> OPTIONS.stream()
                .anyMatch(option -> arg.equals("--" + option) || arg.startsWith("--" + option + "=")));
    }

    /**
     * What makes the application an importer. Command-line arguments outrank application.yml and environment
     * variables (BOT_MODE etc.). scheduler.enabled=false: the importer must not pick up the bot's jobs (reminders,
     * the weekly refresh).
     */
    static final Map<String, String> IMPORTER_SETTINGS = importerSettings();

    public static int run(Class<?> application, String[] args) {
        ConfigurableApplicationContext context = new SpringApplicationBuilder(application)
                .web(WebApplicationType.NONE)
                .run(arguments(args));
        return SpringApplication.exit(context);
    }

    /**
     * The arguments the importer starts with: the importer settings, then the given arguments without repeats.
     * <p>
     * Spring joins a repeated option into one comma-separated value: {@code --off.import-job.enabled=false} given
     * once more would become {@code "false,false"}, which is not a boolean, and the importer would not start. So an
     * argument that sets one of the importer settings is dropped (with a warning when it asks for another value: these
     * settings are what makes the run an importer), and an argument given twice counts once.
     */
    static String[] arguments(String[] args) {
        Set<String> merged = new LinkedHashSet<>();
        IMPORTER_SETTINGS.forEach((key, value) -> merged.add("--" + key + "=" + value));
        for (String arg : args) {
            String key = optionName(arg);
            if (key != null && IMPORTER_SETTINGS.containsKey(key)) {
                String value = arg.contains("=") ? arg.substring(arg.indexOf('=') + 1) : "";
                if (!value.strip().equalsIgnoreCase(IMPORTER_SETTINGS.get(key))) {
                    logger.warn("Ignoring {}: the importer always runs with --{}={}", arg, key, IMPORTER_SETTINGS.get(key));
                }
                continue;
            }
            merged.add(arg);
        }
        return merged.toArray(String[]::new);
    }

    /** "--a.b=c" and "--a.b" → "a.b" (lower case: property names are case-insensitive); null for anything else. */
    private static String optionName(String arg) {
        if (!arg.startsWith("--") || arg.length() == 2) {
            return null;
        }
        int equals = arg.indexOf('=');
        return (equals < 0 ? arg.substring(2) : arg.substring(2, equals)).strip().toLowerCase(Locale.ROOT);
    }

    private static Map<String, String> importerSettings() {
        Map<String, String> settings = new LinkedHashMap<>();
        settings.put("bot.mode", "none");
        settings.put("off.import-job.enabled", "false");
        settings.put("scheduler.enabled", "false");
        return Collections.unmodifiableMap(settings);
    }
}
