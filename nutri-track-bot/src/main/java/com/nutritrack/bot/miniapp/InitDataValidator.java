package com.nutritrack.bot.miniapp;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Collectors;

/**
 * Validates Telegram Mini App {@code initData} (https://core.telegram.org/bots/webapps#validating-data-received-via-the-mini-app):
 * the data-check-string is every received field except {@code hash}, sorted by key, as {@code key=value} joined
 * with {@code \n}; {@code hash} must equal {@code hex(HMAC_SHA256(secret, data_check_string))} with
 * {@code secret = HMAC_SHA256(key = "WebAppData", message = bot_token)}. The hash is compared in constant time,
 * and {@code auth_date} must be at most {@code maxAge} old (and not in the future beyond a small clock skew).
 */
public class InitDataValidator {

    /** Tolerated clock difference between Telegram and this server for an {@code auth_date} "from the future". */
    static final Duration CLOCK_SKEW = Duration.ofMinutes(1);
    /** initData of real clients is about 0.5–1 KB; anything much larger is not initData. */
    static final int MAX_LENGTH = 8192;

    private static final String HMAC = "HmacSHA256";
    private static final ObjectMapper JSON = new ObjectMapper();

    /** Why initData was refused (logged, never shown in detail to the client). */
    public enum Failure {
        MISSING,
        MALFORMED,
        MISSING_HASH,
        BAD_HASH,
        MISSING_AUTH_DATE,
        EXPIRED,
        FROM_FUTURE,
        MISSING_USER,
        NOT_CONFIGURED
    }

    public static final class InvalidInitDataException extends RuntimeException {
        private final Failure failure;

        public InvalidInitDataException(Failure failure) {
            super("Invalid Telegram initData: " + failure);
            this.failure = failure;
        }

        public Failure failure() {
            return failure;
        }
    }

    /** The Telegram user who opened the Mini App. */
    public record WebAppUser(long id, String firstName, String username, String languageCode) {
    }

    /** Valid initData: its user and when Telegram signed it. */
    public record InitData(WebAppUser user, Instant authDate, Map<String, String> fields) {
    }

    private final byte[] secretKey;
    private final Duration maxAge;
    private final Clock clock;

    /** @param botToken null or blank: every request is refused ({@link Failure#NOT_CONFIGURED}) */
    public InitDataValidator(String botToken, Duration maxAge, Clock clock) {
        this.secretKey = botToken == null || botToken.isBlank() ? null
                : hmac("WebAppData".getBytes(StandardCharsets.UTF_8), botToken.getBytes(StandardCharsets.UTF_8));
        this.maxAge = maxAge;
        this.clock = clock;
    }

    /**
     * @throws InvalidInitDataException when the data is missing, malformed, not signed with this bot's token,
     *                                  too old or has no user
     */
    public InitData validate(String initData) {
        if (secretKey == null) {
            throw new InvalidInitDataException(Failure.NOT_CONFIGURED);
        }
        if (initData == null || initData.isBlank()) {
            throw new InvalidInitDataException(Failure.MISSING);
        }
        if (initData.length() > MAX_LENGTH) {
            throw new InvalidInitDataException(Failure.MALFORMED);
        }
        Map<String, String> fields = parse(initData);
        String hash = fields.remove("hash");
        if (hash == null || hash.isEmpty()) {
            throw new InvalidInitDataException(Failure.MISSING_HASH);
        }
        byte[] expected = hmac(secretKey, dataCheckString(fields).getBytes(StandardCharsets.UTF_8));
        byte[] given;
        try {
            given = HexFormat.of().parseHex(hash);
        } catch (IllegalArgumentException e) {
            throw new InvalidInitDataException(Failure.BAD_HASH);
        }
        if (!MessageDigest.isEqual(expected, given)) {
            throw new InvalidInitDataException(Failure.BAD_HASH);
        }
        Instant authDate = authDate(fields.get("auth_date"));
        Instant now = clock.instant();
        if (authDate.isAfter(now.plus(CLOCK_SKEW))) {
            throw new InvalidInitDataException(Failure.FROM_FUTURE);
        }
        if (authDate.plus(maxAge).isBefore(now)) {
            throw new InvalidInitDataException(Failure.EXPIRED);
        }
        return new InitData(user(fields.get("user")), authDate, Map.copyOf(fields));
    }

    /** The data-check-string of the fields (without {@code hash}). */
    public static String dataCheckString(Map<String, String> fieldsWithoutHash) {
        return new TreeMap<>(fieldsWithoutHash).entrySet().stream()
                .map(e -> e.getKey() + "=" + e.getValue())
                .collect(Collectors.joining("\n"));
    }

    /** {@code hex(HMAC_SHA256(HMAC_SHA256("WebAppData", botToken), dataCheckString))}. */
    public static String sign(String botToken, String dataCheckString) {
        byte[] secret = hmac("WebAppData".getBytes(StandardCharsets.UTF_8), botToken.getBytes(StandardCharsets.UTF_8));
        return HexFormat.of().formatHex(hmac(secret, dataCheckString.getBytes(StandardCharsets.UTF_8)));
    }

    private static Map<String, String> parse(String initData) {
        Map<String, String> fields = new TreeMap<>();
        for (String pair : initData.split("&")) {
            if (pair.isEmpty()) {
                continue;
            }
            int eq = pair.indexOf('=');
            if (eq <= 0) {
                throw new InvalidInitDataException(Failure.MALFORMED);
            }
            String key;
            String value;
            try {
                key = URLDecoder.decode(pair.substring(0, eq), StandardCharsets.UTF_8);
                value = URLDecoder.decode(pair.substring(eq + 1), StandardCharsets.UTF_8);
            } catch (IllegalArgumentException e) {
                throw new InvalidInitDataException(Failure.MALFORMED);
            }
            if (fields.put(key, value) != null) {
                throw new InvalidInitDataException(Failure.MALFORMED); // duplicate key: ambiguous
            }
        }
        return fields;
    }

    private static Instant authDate(String value) {
        if (value == null || value.isEmpty()) {
            throw new InvalidInitDataException(Failure.MISSING_AUTH_DATE);
        }
        try {
            return Instant.ofEpochSecond(Long.parseLong(value));
        } catch (NumberFormatException | java.time.DateTimeException e) {
            throw new InvalidInitDataException(Failure.MALFORMED);
        }
    }

    private static WebAppUser user(String json) {
        if (json == null || json.isEmpty()) {
            throw new InvalidInitDataException(Failure.MISSING_USER);
        }
        try {
            JsonNode node = JSON.readTree(json);
            if (node == null || !node.path("id").canConvertToLong() || node.path("id").asLong() <= 0) {
                throw new InvalidInitDataException(Failure.MISSING_USER);
            }
            return new WebAppUser(node.path("id").asLong(), text(node, "first_name"), text(node, "username"),
                    text(node, "language_code"));
        } catch (com.fasterxml.jackson.core.JsonProcessingException e) {
            throw new InvalidInitDataException(Failure.MALFORMED);
        }
    }

    private static String text(JsonNode node, String field) {
        JsonNode value = node.get(field);
        return value == null || value.isNull() ? null : value.asText();
    }

    private static byte[] hmac(byte[] key, byte[] message) {
        try {
            Mac mac = Mac.getInstance(HMAC);
            mac.init(new SecretKeySpec(key, HMAC));
            return mac.doFinal(message);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("HmacSHA256 is not available", e);
        }
    }
}
