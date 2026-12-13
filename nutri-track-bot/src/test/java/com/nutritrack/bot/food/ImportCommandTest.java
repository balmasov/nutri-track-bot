package com.nutritrack.bot.food;

import com.nutritrack.bot.food.off.OffProperties;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.bind.BindException;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.context.properties.source.ConfigurationPropertySources;
import org.springframework.core.env.SimpleCommandLinePropertySource;
import org.springframework.core.env.StandardEnvironment;

import java.util.Arrays;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** The arguments the importer starts with: no setting twice, so every value still binds. */
class ImportCommandTest {

    private static final String[] IMPORTER = {"--bot.mode=none", "--off.import-job.enabled=false", "--scheduler.enabled=false"};

    @Test
    void anImporterSettingGivenAgainCountsOnceInEitherOrder() {
        assertThat(ImportCommand.arguments(new String[]{"--refresh-data", "--off.import-job.enabled=false"}))
                .containsExactly(concat(IMPORTER, "--refresh-data"));
        assertThat(ImportCommand.arguments(new String[]{"--off.import-job.enabled=false", "--refresh-data"}))
                .containsExactly(concat(IMPORTER, "--refresh-data"));
    }

    @Test
    void theImportersSettingsStayWhatTheyAre() {
        // these settings are what makes the run an importer: no polling bot, no scheduled jobs
        assertThat(ImportCommand.arguments(new String[]{"--import-fdc", "--BOT.MODE=polling", "--scheduler.enabled",
                "--off.import-job.enabled=true"}))
                .containsExactly(concat(IMPORTER, "--import-fdc"));
    }

    @Test
    void otherArgumentsKeepTheirOrderAndARepeatCountsOnce() {
        assertThat(ImportCommand.arguments(new String[]{"--import-fdc=/data/a.zip", "--import-fdc=/data/b.zip",
                "--import-fdc=/data/a.zip", "--server.port=8081", "plain"}))
                .containsExactly(concat(IMPORTER, "--import-fdc=/data/a.zip", "--import-fdc=/data/b.zip",
                        "--server.port=8081", "plain"));
    }

    @Test
    void refreshDataWithTheOffJobSwitchedOffBinds() {
        String[] given = {"--refresh-data", "--off.import-job.enabled=false"};

        // what used to happen: the setting twice, joined into "false,false", which is not a boolean
        String[] appended = concat(IMPORTER, given);
        assertThatThrownBy(() -> off(appended)).isInstanceOf(BindException.class);

        assertThat(off(ImportCommand.arguments(given)).importJob().enabled()).isFalse();
        assertThat(ImportCommand.isImport(ImportCommand.arguments(given))).isTrue();
    }

    private static OffProperties off(String[] args) {
        StandardEnvironment environment = new StandardEnvironment();
        environment.getPropertySources().addFirst(new SimpleCommandLinePropertySource(args));
        return new Binder(ConfigurationPropertySources.get(environment)).bind("off", OffProperties.class).get();
    }

    private static String[] concat(String[] first, String... rest) {
        return Stream.concat(Arrays.stream(first), Arrays.stream(rest)).toArray(String[]::new);
    }
}
