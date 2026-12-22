package com.nutritrack.bot.privacy;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;

import java.time.LocalDate;
import java.util.List;
import java.util.Locale;

import static org.assertj.core.api.Assertions.assertThat;

class PrivacyPolicyControllerTest {

    private static final PrivacyProperties REVIEWED = new PrivacyProperties("privacy@example.com", LocalDate.of(2027, 1, 15));

    private static ResponseEntity<String> get(PrivacyProperties properties, String lang, String accepted) {
        return new PrivacyPolicyController(properties).policy(lang, accepted);
    }

    @Test
    void theAddressDecidesTheLanguageThenTheBrowser() {
        assertThat(get(REVIEWED, null, null).getBody()).contains("<html lang=\"en\">", "What stays on your phone");
        assertThat(get(REVIEWED, null, "ru-RU,ru;q=0.9,en;q=0.8").getBody()).contains("<html lang=\"ru\">", "Что остаётся на телефоне");
        assertThat(get(REVIEWED, null, "de-DE,de;q=0.9").getBody()).contains("<html lang=\"en\">");
        assertThat(get(REVIEWED, null, "%%%").getBody()).contains("<html lang=\"en\">");
        assertThat(get(REVIEWED, "en", "ru").getBody()).contains("<html lang=\"en\">");
        assertThat(get(REVIEWED, "ru", "en").getHeaders().getFirst(HttpHeaders.CONTENT_LANGUAGE)).isEqualTo("ru");
    }

    @Test
    void untilTheOwnerFilledInContactAndDateThePageIsADraft() {
        for (PrivacyProperties unfinished : List.of(new PrivacyProperties(null, null),
                new PrivacyProperties("privacy@example.com", null), new PrivacyProperties(" ", LocalDate.of(2027, 1, 15)))) {
            assertThat(get(unfinished, "en", null).getBody()).contains("Draft: this text has not been reviewed");
            assertThat(get(unfinished, "ru", null).getBody()).contains("Черновик");
        }
        assertThat(get(REVIEWED, "en", null).getBody()).doesNotContain("Draft").contains("In force since January 15, 2027",
                "href=\"mailto:privacy@example.com\">privacy@example.com</a>");
        assertThat(get(REVIEWED, "ru", null).getBody()).doesNotContain("Черновик").contains("Действует с 15 января 2027");
    }

    @Test
    void thePageLoadsAndRunsNothing() {
        ResponseEntity<String> page = get(REVIEWED, "en", null);

        assertThat(page.getHeaders().getFirst("Content-Security-Policy")).startsWith("default-src 'none'");
        assertThat(page.getHeaders()).doesNotContainKey(HttpHeaders.SET_COOKIE);
        assertThat(page.getBody()).doesNotContain("<script", "<img", "<link", "src=", "{{");
    }

    /** The two texts say the same: same sections, same lists, same numbers of days. */
    @Test
    void bothLanguagesHaveTheSameStructureAndNumbers() {
        String en = PrivacyPolicyController.text(Locale.ENGLISH);
        String ru = PrivacyPolicyController.text(Locale.of("ru"));

        for (String start : List.of("# ", "## ", "- ")) {
            assertThat(ru.lines().filter(line -> line.startsWith(start)).count()).as(start)
                    .isEqualTo(en.lines().filter(line -> line.startsWith(start)).count());
        }
        assertThat(numbers(ru)).isEqualTo(numbers(en)).contains("180", "30", "7", "5");
    }

    private static List<String> numbers(String text) {
        return java.util.regex.Pattern.compile("\\d+").matcher(text).results().map(match -> match.group()).toList();
    }
}
