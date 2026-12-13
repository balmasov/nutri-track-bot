package com.nutritrack.bot.food.off;

import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.EnumerablePropertySource;
import org.springframework.core.env.MutablePropertySources;
import org.springframework.core.env.PropertySource;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.core.env.SystemEnvironmentPropertySource;
import org.springframework.core.io.ClassPathResource;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.Duration;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

/**
 * The Open Food Facts settings as the application gets them: the real {@code application.yml}, loaded with
 * Spring Boot's own YAML loader, plus a made-up process environment.
 * <p>
 * Regression: an unquoted YAML key {@code off} is the boolean {@code false} (YAML 1.1). The block was loaded
 * as {@code [false].*}, so {@code OFF_IMPORT_ENABLED}, {@code OFF_IMPORT_CRON} and
 * {@code OFF_LIVE_LOOKUP_ENABLED} had no effect: the nightly import could not be switched on and the live
 * lookup could not be switched off.
 */
class OffConfigurationTest {

    private static final String APPLICATION_YML = "application.yml";

    @Test
    void theBlockIsLoadedUnderItsOwnName() {
        ConfigurableEnvironment environment = environment(Map.of());

        assertThat(environment.containsProperty("off.import-job.enabled")).isTrue();
        assertThat(environment.containsProperty("off.import-job.cron")).isTrue();
        assertThat(environment.containsProperty("off.live.enabled")).isTrue();
    }

    @Test
    void defaultsWithoutEnvironmentVariables() {
        OffProperties off = bind(Map.of());

        assertThat(off.importJob().enabled()).isFalse();
        assertThat(off.importJob().cron()).isEqualTo("0 30 3 * * *");
        assertThat(off.live().enabled()).isTrue();
        assertThat(off.live().maxPerMinute()).isEqualTo(10);
        assertThat(off.live().recheckAfter()).isEqualTo(Duration.ofDays(7));
        assertThat(off.userAgent()).isEqualTo("NutriTrackBot/1.0 (Telegram food logging bot)");
        assertThat(off.dumpUrl()).isEqualTo("https://static.openfoodfacts.org/data/openfoodfacts-products.jsonl.gz");
    }

    @Test
    void theNightlyImportIsSwitchedOnFromTheEnvironment() {
        Map<String, Object> variables = Map.of("OFF_IMPORT_ENABLED", "true", "OFF_IMPORT_CRON", "0 15 4 * * *");

        OffProperties off = bind(variables);
        assertThat(off.importJob().enabled()).isTrue();
        assertThat(off.importJob().cron()).isEqualTo("0 15 4 * * *");
        // The names OffImportJob itself asks for (@ConditionalOnProperty, @Scheduled).
        ConfigurableEnvironment environment = environment(variables);
        assertThat(environment.getProperty("off.import-job.enabled")).isEqualTo("true");
        assertThat(environment.getProperty("off.import-job.cron")).isEqualTo("0 15 4 * * *");
    }

    @Test
    void theLiveLookupIsSwitchedOffFromTheEnvironment() {
        OffProperties off = bind(Map.of("OFF_LIVE_LOOKUP_ENABLED", "false"));

        assertThat(off.live().enabled()).isFalse();
        assertThat(new OffLiveClient(off).enabled()).isFalse();
    }

    @Test
    void theOtherVariablesAreReadToo() {
        OffProperties off = bind(Map.of(
                "OFF_LIVE_MAX_PER_MINUTE", "3",
                "OFF_LIVE_RECHECK_AFTER", "2d",
                "OFF_USER_AGENT", "TestAgent/1.0",
                "OFF_DUMP_URL", "/data/off.jsonl.gz"));

        assertThat(off.live().maxPerMinute()).isEqualTo(3);
        assertThat(off.live().recheckAfter()).isEqualTo(Duration.ofDays(2));
        assertThat(off.userAgent()).isEqualTo("TestAgent/1.0");
        assertThat(off.dumpUrl()).isEqualTo("/data/off.jsonl.gz");
        // Untouched switches keep their defaults.
        assertThat(off.importJob().enabled()).isFalse();
        assertThat(off.live().enabled()).isTrue();
    }

    @Test
    void theImportJobExistsOnlyWhenSwitchedOn() {
        contextWith(Map.of("OFF_IMPORT_ENABLED", "true")).run(context -> {
            assertThat(context).hasSingleBean(OffImportJob.class);
            assertThat(context.getBean(OffProperties.class).importJob().enabled()).isTrue();
        });
        contextWith(Map.of("OFF_IMPORT_ENABLED", "false")).run(context ->
                assertThat(context).doesNotHaveBean(OffImportJob.class));
        contextWith(Map.of()).run(context ->
                assertThat(context).doesNotHaveBean(OffImportJob.class));
    }

    /** {@code on}, {@code off}, {@code yes}, {@code no}, {@code true} and {@code false} are booleans in YAML 1.1. */
    @Test
    void noKeyOfApplicationYmlIsReadAsABoolean() {
        List<String> names = applicationYml().stream()
                .flatMap(source -> Arrays.stream(((EnumerablePropertySource<?>) source).getPropertyNames()))
                .toList();

        assertThat(names).isNotEmpty();
        assertThat(names)
                .as("a key that YAML reads as a boolean must be quoted, e.g. \"off\":")
                .noneMatch(name -> name.contains("[true]") || name.contains("[false]"));
    }

    // ---- helpers ------------------------------------------------------------------------------------

    private static OffProperties bind(Map<String, Object> variables) {
        return Binder.get(environment(variables)).bind("off", OffProperties.class)
                .orElseThrow(() -> new AssertionError("Nothing in application.yml or the environment binds to off.*"));
    }

    /** An application context with the Open Food Facts settings and the import job, as component scanning sets them up. */
    private static ApplicationContextRunner contextWith(Map<String, Object> variables) {
        return new ApplicationContextRunner()
                .withInitializer(context -> configure(context.getEnvironment(), variables))
                .withBean(OffDumpImporter.class, () -> mock(OffDumpImporter.class))
                .withUserConfiguration(OffSettings.class);
    }

    @Configuration(proxyBeanMethods = false)
    @EnableConfigurationProperties(OffProperties.class)
    @Import(OffImportJob.class)
    static class OffSettings {
    }

    private static ConfigurableEnvironment environment(Map<String, Object> variables) {
        StandardEnvironment environment = new StandardEnvironment();
        configure(environment, variables);
        return environment;
    }

    /**
     * {@code application.yml} below a process environment that holds only {@code variables}: what the
     * developer's machine or CI has set must not decide the result.
     */
    private static void configure(ConfigurableEnvironment environment, Map<String, Object> variables) {
        MutablePropertySources sources = environment.getPropertySources();
        sources.remove(StandardEnvironment.SYSTEM_PROPERTIES_PROPERTY_SOURCE_NAME);
        // Same class and name as the real one, so the binder applies its rules for environment variables.
        sources.replace(StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME, new SystemEnvironmentPropertySource(
                StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME, variables));
        applicationYml().forEach(sources::addLast);
    }

    private static List<PropertySource<?>> applicationYml() {
        try {
            return new YamlPropertySourceLoader().load(APPLICATION_YML, new ClassPathResource(APPLICATION_YML));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
