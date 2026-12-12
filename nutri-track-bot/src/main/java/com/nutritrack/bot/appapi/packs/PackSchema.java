package com.nutritrack.bot.appapi.packs;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;

/**
 * The schema of a pack: {@code packs/pack-schema.sql}, the single server-side copy of the app's
 * reference-food tables plus {@code pack_meta}. See that file for how it is kept equal to the app.
 */
public final class PackSchema {

    public static final String RESOURCE = "/packs/pack-schema.sql";

    /**
     * Lowest version of the app's local database schema (SQLDelight) that can read the packs built from
     * this schema. Raise it together with a change of {@code pack-schema.sql} that an older app cannot read.
     */
    public static final int MIN_APP_SCHEMA_VERSION = 1;

    public static final String META_TABLE = "pack_meta";

    private PackSchema() {
    }

    /** The whole file. */
    public static String sql() {
        try (InputStream in = PackSchema.class.getResourceAsStream(RESOURCE)) {
            if (in == null) {
                throw new IllegalStateException(RESOURCE + " is missing from the classpath");
            }
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** The {@code CREATE TABLE} statements, in file order. */
    public static List<String> statements() {
        return statements(sql());
    }

    /** Splits a script without string literals containing {@code ;} or {@code --} into its statements. */
    public static List<String> statements(String script) {
        StringBuilder withoutComments = new StringBuilder();
        for (String line : script.split("\\R")) {
            int comment = line.indexOf("--");
            withoutComments.append(comment < 0 ? line : line.substring(0, comment)).append('\n');
        }
        List<String> statements = new ArrayList<>();
        for (String statement : withoutComments.toString().split(";")) {
            if (!statement.isBlank()) {
                statements.add(statement.strip());
            }
        }
        return statements;
    }

    /** Short digest of the schema: part of a pack's fingerprint, so a schema change rebuilds every pack. */
    public static String digest() {
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256")
                    .digest(String.join(";", statements()).replaceAll("\\s+", " ").getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash, 0, 6);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
