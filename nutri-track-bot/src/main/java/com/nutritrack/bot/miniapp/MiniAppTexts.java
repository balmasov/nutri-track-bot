package com.nutritrack.bot.miniapp;

import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Map;
import java.util.Properties;
import java.util.TreeMap;

/**
 * The SPA's texts: every {@code miniapp_*} key of {@code messages.properties} / {@code messages_ru.properties}
 * (prefix removed), sent with {@code GET /api/miniapp/me}, so all user-facing strings stay in the two bundles.
 */
@Component
public class MiniAppTexts {

    public static final String PREFIX = "miniapp_";

    private final Map<String, String> en;
    private final Map<String, String> ru;

    public MiniAppTexts() {
        this.en = load("messages.properties");
        Map<String, String> russian = new TreeMap<>(en);
        russian.putAll(load("messages_ru.properties"));
        this.ru = Map.copyOf(russian);
    }

    public Map<String, String> all(Locale locale) {
        return "ru".equals(locale.getLanguage()) ? ru : en;
    }

    public String text(String key, Locale locale) {
        return all(locale).getOrDefault(key, key);
    }

    static Map<String, String> load(String resource) {
        Properties properties = new Properties();
        try (InputStream in = MiniAppTexts.class.getClassLoader().getResourceAsStream(resource)) {
            if (in == null) {
                throw new IllegalStateException(resource + " not found");
            }
            properties.load(new InputStreamReader(in, StandardCharsets.UTF_8));
        } catch (IOException e) {
            throw new IllegalStateException("Cannot read " + resource, e);
        }
        Map<String, String> texts = new TreeMap<>();
        properties.stringPropertyNames().stream().filter(k -> k.startsWith(PREFIX))
                .forEach(k -> texts.put(k.substring(PREFIX.length()), properties.getProperty(k)));
        return Map.copyOf(texts);
    }
}
