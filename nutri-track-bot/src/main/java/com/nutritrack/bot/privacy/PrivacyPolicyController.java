package com.nutritrack.bot.privacy;

import org.commonmark.parser.Parser;
import org.commonmark.renderer.html.HtmlRenderer;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.format.DateTimeFormatter;
import java.time.format.FormatStyle;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * {@code GET /privacy}: the mobile app's privacy policy, linked from the app and the store listing. A plain page: no
 * script, no cookie, nothing loaded from elsewhere, and nothing logged about who reads it.
 */
@RestController
public class PrivacyPolicyController {

    private static final Locale RUSSIAN = Locale.of("ru");
    private static final List<Locale> LANGUAGES = List.of(Locale.ENGLISH, RUSSIAN);

    private final Map<Locale, String> pages;

    public PrivacyPolicyController(PrivacyProperties properties) {
        this.pages = Stream.of(Locale.ENGLISH, RUSSIAN)
                .collect(Collectors.toMap(language -> language, language -> page(language, properties)));
    }

    @GetMapping("/privacy")
    public ResponseEntity<String> policy(@RequestParam(name = "lang", required = false) String lang,
                                         @RequestHeader(name = HttpHeaders.ACCEPT_LANGUAGE, required = false) String accepted) {
        Locale language = language(lang, accepted);
        return ResponseEntity.ok()
                .contentType(new MediaType(MediaType.TEXT_HTML, StandardCharsets.UTF_8))
                .header(HttpHeaders.CONTENT_LANGUAGE, language.toLanguageTag())
                .varyBy(HttpHeaders.ACCEPT_LANGUAGE)
                .header("Content-Security-Policy", "default-src 'none'; style-src 'unsafe-inline'; base-uri 'none'; "
                        + "form-action 'none'; frame-ancestors 'none'")
                .cacheControl(CacheControl.maxAge(Duration.ofHours(1)).cachePublic())
                .body(pages.get(language));
    }

    /** The language asked for in the address, else the browser's, else English. */
    static Locale language(String lang, String accepted) {
        if (lang != null) {
            return lang.toLowerCase(Locale.ROOT).startsWith("ru") ? RUSSIAN : Locale.ENGLISH;
        }
        try {
            Locale best = accepted == null || accepted.isBlank() ? null
                    : Locale.lookup(Locale.LanguageRange.parse(accepted), LANGUAGES);
            return best == null ? Locale.ENGLISH : best;
        } catch (IllegalArgumentException e) {
            return Locale.ENGLISH; // not a language list
        }
    }

    private static String page(Locale language, PrivacyProperties properties) {
        boolean russian = RUSSIAN.equals(language);
        String contact = !properties.contactEmail().isEmpty()
                ? "[" + properties.contactEmail() + "](mailto:" + properties.contactEmail() + ")"
                : russian ? "(адрес ещё не указан)" : "(address not filled in yet)";
        String markdown = text(language).replace("{{contact}}", contact);
        // The policy is our own text, but nothing in it needs raw HTML or other link types.
        String body = HtmlRenderer.builder().escapeHtml(true).sanitizeUrls(true).build()
                .render(Parser.builder().build().parse(markdown));
        String state = properties.draft()
                ? "<p class=\"draft\">" + (russian ? "Черновик: этот текст ещё не проверен и не действует."
                        : "Draft: this text has not been reviewed and is not in force yet.") + "</p>"
                : "<p class=\"date\">" + (russian ? "Действует с " : "In force since ")
                        + DateTimeFormatter.ofLocalizedDate(FormatStyle.LONG).withLocale(russian ? RUSSIAN : Locale.US)
                        .format(properties.effectiveDate()) + "</p>";
        // The title stays the first thing on the page; the state goes under it.
        int afterTitle = body.indexOf("</h1>") + "</h1>".length();
        return """
                <!DOCTYPE html>
                <html lang="%s">
                <head>
                <meta charset="utf-8">
                <meta name="viewport" content="width=device-width, initial-scale=1">
                <meta name="color-scheme" content="light dark">
                <title>%s</title>
                <style>
                body { font: 1rem/1.6 system-ui, sans-serif; max-width: 42rem; margin: 0 auto; padding: 1.5rem 1rem 4rem; }
                h1 { font-size: 1.75rem; line-height: 1.25; }
                h2 { font-size: 1.25rem; line-height: 1.3; margin-top: 2rem; }
                li { margin: .35rem 0; }
                .draft { border: 2px solid currentColor; padding: .5rem .75rem; font-weight: 600; }
                nav { text-align: right; }
                </style>
                </head>
                <body>
                <nav><a href="/privacy?lang=%s" hreflang="%s" lang="%s">%s</a></nav>
                <main>
                %s
                </main>
                </body>
                </html>
                """.formatted(language.toLanguageTag(), russian ? "Политика конфиденциальности NutriTrack" : "NutriTrack privacy policy",
                russian ? "en" : "ru", russian ? "en" : "ru", russian ? "en" : "ru", russian ? "English" : "Русский",
                body.substring(0, afterTitle) + "\n" + state + body.substring(afterTitle));
    }

    static String text(Locale language) {
        ClassPathResource resource = new ClassPathResource("privacy/policy_" + language.getLanguage() + ".md");
        try {
            return resource.getContentAsString(StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new IllegalStateException("The privacy policy is missing: " + resource.getPath(), e);
        }
    }
}
