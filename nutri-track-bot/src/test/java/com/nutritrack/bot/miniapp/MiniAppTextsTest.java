package com.nutritrack.bot.miniapp;

import com.nutritrack.bot.food.model.FoodSource;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/** The SPA's texts: English and Russian have the same keys, and every key the SPA or the API uses exists. */
class MiniAppTextsTest {

    private final MiniAppTexts texts = new MiniAppTexts();

    @Test
    void englishAndRussianHaveTheSameKeys() {
        Map<String, String> en = MiniAppTexts.load("messages.properties");
        Map<String, String> ru = MiniAppTexts.load("messages_ru.properties");

        assertThat(ru.keySet()).isEqualTo(en.keySet());
        assertThat(en.values()).allSatisfy(v -> assertThat(v).isNotBlank());
        assertThat(ru.values()).allSatisfy(v -> assertThat(v).isNotBlank());
        assertThat(texts.all(Locale.forLanguageTag("ru")).get("tab_diary")).isEqualTo("Дневник");
        assertThat(texts.all(Locale.ENGLISH).get("tab_diary")).isEqualTo("Diary");
    }

    /** {@code t("key")} literals in frontend/src (dynamic keys are listed explicitly below). */
    @Test
    void everyKeyUsedByTheFrontendExists() throws IOException {
        Set<String> used = new TreeSet<>();
        Pattern literal = Pattern.compile("\\bt\\(\\s*\"([a-z0-9_]+)\"");
        Pattern ternary = Pattern.compile("\\bt\\([^()]*\\?\\s*\"([a-z0-9_]+)\"\\s*:\\s*\"([a-z0-9_]+)\"");
        Path src = Path.of("frontend/src");
        assertThat(src).isDirectory();
        try (Stream<Path> files = Files.walk(src)) {
            for (Path file : files.filter(f -> f.toString().endsWith(".ts")).toList()) {
                String code = Files.readString(file);
                for (Pattern p : new Pattern[]{literal, ternary}) {
                    Matcher m = p.matcher(code);
                    while (m.find()) {
                        for (int g = 1; g <= m.groupCount(); g++) {
                            used.add(m.group(g));
                        }
                    }
                }
            }
        }
        for (String meal : new String[]{"breakfast", "lunch", "dinner", "snack"}) {
            used.add("meal_" + meal);
        }
        for (String tab : new String[]{"diary", "recipes", "scan", "settings"}) {
            used.add("tab_" + tab);
        }
        for (String status : new String[]{"draft", "cooking", "ready"}) {
            used.add("status_" + status);
        }
        Arrays.stream(FoodSource.values()).forEach(s -> used.add("source_" + s.dbValue()));
        used.add("error_network");
        used.add("error_unauthorized");

        assertThat(used).hasSizeGreaterThan(60);
        assertThat(texts.all(Locale.ENGLISH).keySet()).containsAll(used);
    }

    /** Every error code thrown by the API has a text ({@code miniapp_error_<code>}). */
    @Test
    void everyApiErrorCodeHasAText() throws IOException {
        Set<String> codes = new TreeSet<>(Set.of("not_found", "bad_request", "too_large", "server"));
        Pattern code = Pattern.compile("(?:badRequest|conflict)\\(\"([a-z_]+)\"\\)|HttpStatus\\.[A-Z_]+, \"([a-z_]+)\"\\)");
        try (Stream<Path> files = Files.walk(Path.of("src/main/java/com/nutritrack/bot/miniapp"))) {
            for (Path file : files.filter(f -> f.toString().endsWith(".java")).toList()) {
                Matcher m = code.matcher(Files.readString(file));
                while (m.find()) {
                    codes.add(m.group(1) != null ? m.group(1) : m.group(2));
                }
            }
        }
        assertThat(codes).contains("no_draft", "weight_not_above_tare", "no_barcode", "busy");
        assertThat(texts.all(Locale.ENGLISH).keySet()).containsAll(codes.stream().map(c -> "error_" + c).toList());
    }
}
