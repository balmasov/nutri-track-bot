package com.nutritrack.bot.config;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Properties;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/** Every message key has an English and a Russian text. */
class MessageKeysTest {

    /** Legacy key without a text (never shown). */
    private static final Set<String> LEGACY = Set.of("msg_to_dev");

    @Test
    void everyKeyIsTranslated() throws IOException {
        Properties en = load("messages.properties");
        Properties ru = load("messages_ru.properties");
        for (String key : Arrays.stream(MessageKey.values()).map(MessageKey::getKey).filter(k -> !LEGACY.contains(k))
                .toList()) {
            assertThat(en.getProperty(key)).as("EN " + key).isNotBlank();
            assertThat(ru.getProperty(key)).as("RU " + key).isNotBlank();
        }
    }

    private static Properties load(String name) throws IOException {
        Properties properties = new Properties();
        try (InputStream in = MessageKeysTest.class.getClassLoader().getResourceAsStream(name)) {
            assertThat(in).as(name).isNotNull();
            properties.load(new InputStreamReader(in, StandardCharsets.UTF_8));
        }
        return properties;
    }
}
