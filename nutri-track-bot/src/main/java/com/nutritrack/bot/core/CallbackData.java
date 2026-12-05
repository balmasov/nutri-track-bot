package com.nutritrack.bot.core;

import java.nio.charset.StandardCharsets;
import java.util.Objects;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * Namespaced inline-keyboard callback data: {@code <feature>:<action>[:<id>]}, e.g. {@code diary:edit:123}.
 * <p>
 * Telegram limits callback data to 64 bytes; {@link #encode()} enforces it. Feature and action are
 * lower-case identifiers ({@code [a-z][a-z0-9_-]*}); the id may be any text without {@code :}.
 * Callback data produced by the legacy keyboards (a bare food id, {@code "delete all:<userId>"}) does
 * not parse as {@code CallbackData} and keeps going through the step state machine.
 */
public record CallbackData(String feature, String action, String id) {

    public static final int MAX_BYTES = 64;

    private static final Pattern NAME = Pattern.compile("[a-z][a-z0-9_-]*");

    public CallbackData {
        requireName(feature, "feature");
        requireName(action, "action");
        if (id != null && (id.isEmpty() || id.contains(":"))) {
            throw new IllegalArgumentException("Callback id must be non-empty and must not contain ':': " + id);
        }
        int bytes = toString(feature, action, id).getBytes(StandardCharsets.UTF_8).length;
        if (bytes > MAX_BYTES) {
            throw new IllegalArgumentException("Callback data is " + bytes + " bytes, Telegram allows "
                    + MAX_BYTES + ": " + toString(feature, action, id));
        }
    }

    public static CallbackData of(String feature, String action) {
        return new CallbackData(feature, action, null);
    }

    public static CallbackData of(String feature, String action, Object id) {
        return new CallbackData(feature, action, String.valueOf(id));
    }

    /** Parses namespaced callback data; returns empty for anything else (including legacy data). */
    public static Optional<CallbackData> parse(String data) {
        if (data == null) {
            return Optional.empty();
        }
        String[] parts = data.split(":", -1);
        if (parts.length < 2 || parts.length > 3) {
            return Optional.empty();
        }
        if (!NAME.matcher(parts[0]).matches() || !NAME.matcher(parts[1]).matches()) {
            return Optional.empty();
        }
        try {
            return Optional.of(new CallbackData(parts[0], parts[1], parts.length == 3 ? parts[2] : null));
        } catch (IllegalArgumentException e) {
            return Optional.empty();
        }
    }

    public String encode() {
        return toString(feature, action, id);
    }

    public Optional<Long> idAsLong() {
        try {
            return Optional.ofNullable(id).map(Long::parseLong);
        } catch (NumberFormatException e) {
            return Optional.empty();
        }
    }

    private static String toString(String feature, String action, String id) {
        return id == null ? feature + ":" + action : feature + ":" + action + ":" + id;
    }

    private static void requireName(String value, String what) {
        Objects.requireNonNull(value, what);
        if (!NAME.matcher(value).matches()) {
            throw new IllegalArgumentException("Callback " + what + " must match " + NAME + ": " + value);
        }
    }
}
