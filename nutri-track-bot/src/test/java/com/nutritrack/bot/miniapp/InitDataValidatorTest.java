package com.nutritrack.bot.miniapp;

import com.nutritrack.bot.miniapp.InitDataValidator.Failure;
import com.nutritrack.bot.miniapp.InitDataValidator.InvalidInitDataException;
import com.nutritrack.bot.support.TestInitData;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.LinkedHashMap;
import java.util.Map;

import static com.nutritrack.bot.support.TestInitData.TOKEN;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class InitDataValidatorTest {

    static final Instant NOW = Instant.parse("2026-12-02T17:00:00Z");
    static final long USER = 777000111L;

    private final InitDataValidator validator =
            new InitDataValidator(TOKEN, Duration.ofHours(24), Clock.fixed(NOW, ZoneOffset.UTC));

    @Test
    void acceptsDataSignedByTelegramForThisBot() {
        InitDataValidator.InitData data = validator.validate(TestInitData.signed(USER, "ru", NOW.minusSeconds(60)));

        assertThat(data.user().id()).isEqualTo(USER);
        assertThat(data.user().firstName()).isEqualTo("Ann & \"Bo\"");
        assertThat(data.user().username()).isEqualTo("ann_test");
        assertThat(data.user().languageCode()).isEqualTo("ru");
        assertThat(data.authDate()).isEqualTo(NOW.minusSeconds(60));
        assertThat(data.fields()).containsKeys("query_id", "signature").doesNotContainKey("hash");
    }

    /** A vector computed independently (Python hmac/hashlib), so the implementation is not checked against itself. */
    @Test
    void matchesAnIndependentlyComputedVector() {
        String initData = "query_id=AAA&user=%7B%22id%22%3A42%2C%22first_name%22%3A%22%D0%98%D0%B2%D0%B0%D0%BD%22%2C"
                + "%22language_code%22%3A%22ru%22%7D&auth_date=1700000000"
                + "&hash=ea8e1167e32a9d185c0cccd8db1d11a26193ca7ed419ca6ddb3ada3939cc89cb";
        InitDataValidator old = new InitDataValidator(TOKEN, Duration.ofDays(10_000),
                Clock.fixed(Instant.ofEpochSecond(1700000100), ZoneOffset.UTC));

        InitDataValidator.InitData data = old.validate(initData);

        assertThat(data.user().id()).isEqualTo(42);
        assertThat(data.user().firstName()).isEqualTo("Иван");
        assertThat(InitDataValidator.dataCheckString(Map.of("user", "{}", "auth_date", "1", "query_id", "q")))
                .isEqualTo("auth_date=1\nquery_id=q\nuser={}");
    }

    @Test
    void hashIsCaseInsensitiveHex() {
        Map<String, String> fields = TestInitData.fields(USER, "en", NOW);
        String hash = InitDataValidator.sign(TOKEN, InitDataValidator.dataCheckString(fields)).toUpperCase();
        Map<String, String> all = new LinkedHashMap<>(fields);
        all.put("hash", hash);

        assertThat(validator.validate(TestInitData.encode(all)).user().id()).isEqualTo(USER);
    }

    @Test
    void rejectsATamperedField() {
        Map<String, String> fields = TestInitData.fields(USER, "en", NOW);
        String signed = TestInitData.signed(TOKEN, fields);
        // Another user id with the original hash.
        String tampered = signed.replace("%7B%22id%22%3A" + USER, "%7B%22id%22%3A" + (USER + 1));
        assertThat(tampered).isNotEqualTo(signed);

        assertFailure(tampered, Failure.BAD_HASH);
    }

    @Test
    void rejectsAnAddedField() {
        String signed = TestInitData.signed(USER, "en", NOW);

        assertFailure(signed + "&chat_type=private", Failure.BAD_HASH);
    }

    @Test
    void rejectsATamperedHash() {
        String signed = TestInitData.signed(USER, "en", NOW);
        char last = signed.charAt(signed.length() - 1);
        String tampered = signed.substring(0, signed.length() - 1) + (last == '0' ? '1' : '0');

        assertFailure(tampered, Failure.BAD_HASH);
        assertFailure(signed.replaceAll("hash=[0-9a-f]+", "hash=zz"), Failure.BAD_HASH);
        assertFailure(signed.replaceAll("hash=[0-9a-f]+", "hash=abcd"), Failure.BAD_HASH); // wrong length
    }

    @Test
    void rejectsDataSignedWithAnotherBotsToken() {
        String other = TestInitData.signed("987654321:another-bot-token", TestInitData.fields(USER, "en", NOW));

        assertFailure(other, Failure.BAD_HASH);
    }

    @Test
    void rejectsMissingHash() {
        String withoutHash = TestInitData.encode(TestInitData.fields(USER, "en", NOW));

        assertFailure(withoutHash, Failure.MISSING_HASH);
        assertFailure(withoutHash + "&hash=", Failure.MISSING_HASH);
    }

    @Test
    void rejectsExpiredData() {
        assertFailure(TestInitData.signed(USER, "en", NOW.minus(Duration.ofHours(24)).minusSeconds(1)), Failure.EXPIRED);
        // Exactly at the limit is still fine.
        assertThat(validator.validate(TestInitData.signed(USER, "en", NOW.minus(Duration.ofHours(24)))).user().id())
                .isEqualTo(USER);
    }

    @Test
    void maxAgeIsConfigurable() {
        InitDataValidator strict = new InitDataValidator(TOKEN, Duration.ofMinutes(5), Clock.fixed(NOW, ZoneOffset.UTC));

        assertThat(strict.validate(TestInitData.signed(USER, "en", NOW.minusSeconds(299))).user().id()).isEqualTo(USER);
        assertThatThrownBy(() -> strict.validate(TestInitData.signed(USER, "en", NOW.minusSeconds(301))))
                .isInstanceOfSatisfying(InvalidInitDataException.class, e -> assertThat(e.failure()).isEqualTo(Failure.EXPIRED));
    }

    @Test
    void rejectsAuthDateFromTheFuture() {
        assertThat(validator.validate(TestInitData.signed(USER, "en", NOW.plusSeconds(30))).user().id()).isEqualTo(USER);
        assertFailure(TestInitData.signed(USER, "en", NOW.plus(Duration.ofMinutes(5))), Failure.FROM_FUTURE);
    }

    @Test
    void rejectsSignedDataWithoutAuthDateOrUser() {
        Map<String, String> noDate = TestInitData.fields(USER, "en", NOW);
        noDate.remove("auth_date");
        assertFailure(TestInitData.signed(TOKEN, noDate), Failure.MISSING_AUTH_DATE);

        Map<String, String> noUser = TestInitData.fields(USER, "en", NOW);
        noUser.remove("user");
        assertFailure(TestInitData.signed(TOKEN, noUser), Failure.MISSING_USER);

        Map<String, String> badUser = TestInitData.fields(USER, "en", NOW);
        badUser.put("user", "{\"first_name\":\"no id\"}");
        assertFailure(TestInitData.signed(TOKEN, badUser), Failure.MISSING_USER);

        Map<String, String> badDate = TestInitData.fields(USER, "en", NOW);
        badDate.put("auth_date", "yesterday");
        assertFailure(TestInitData.signed(TOKEN, badDate), Failure.MALFORMED);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {" "})
    void rejectsMissingData(String initData) {
        assertFailure(initData, Failure.MISSING);
    }

    @Test
    void rejectsMalformedData() {
        String signed = TestInitData.signed(USER, "en", NOW);
        assertFailure("just-text", Failure.MALFORMED);
        assertFailure(signed + "&auth_date=1", Failure.MALFORMED); // duplicate key
        assertFailure("user=%E0%A4%A&hash=00", Failure.MALFORMED);
        assertFailure("a=" + "x".repeat(InitDataValidator.MAX_LENGTH), Failure.MALFORMED);
    }

    @Test
    void refusesEverythingWithoutABotToken() {
        InitDataValidator unconfigured = new InitDataValidator("", Duration.ofHours(1), Clock.fixed(NOW, ZoneOffset.UTC));

        assertThatThrownBy(() -> unconfigured.validate(TestInitData.signed(USER, "en", NOW)))
                .isInstanceOfSatisfying(InvalidInitDataException.class,
                        e -> assertThat(e.failure()).isEqualTo(Failure.NOT_CONFIGURED));
    }

    private void assertFailure(String initData, Failure failure) {
        assertThatThrownBy(() -> validator.validate(initData))
                .isInstanceOfSatisfying(InvalidInitDataException.class, e -> assertThat(e.failure()).isEqualTo(failure));
    }
}
