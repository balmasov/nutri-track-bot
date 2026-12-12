package com.nutritrack.bot.appapi.packs;

import org.springframework.stereotype.Component;
import org.sqlite.SQLiteConfig;
import org.sqlite.SQLiteDataSource;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Map;
import java.util.zip.GZIPInputStream;

/**
 * Checks a built pack the way the app will read it, before it is published: the file has the recorded
 * size and SHA-256, it gunzips to a healthy SQLite database (integrity and foreign keys), every table
 * holds the recorded number of rows, and {@code pack_meta} says what the pack is.
 */
@Component
public class PackVerifier {

    /** @throws PackVerificationException when the pack must not be published */
    public void verify(BuiltPack pack) {
        Path sqlite = pack.file().resolveSibling(pack.file().getFileName() + ".verify");
        try {
            if (Files.size(pack.file()) != pack.size()) {
                throw new PackVerificationException(pack, "file size is not " + pack.size());
            }
            if (!PackBuilder.sha256(pack.file()).equals(pack.sha256())) {
                throw new PackVerificationException(pack, "SHA-256 differs from the recorded one");
            }
            try (InputStream in = new GZIPInputStream(Files.newInputStream(pack.file()), 1 << 16)) {
                Files.copy(in, sqlite, StandardCopyOption.REPLACE_EXISTING);
            }
            if (Files.size(sqlite) != pack.uncompressedSize()) {
                throw new PackVerificationException(pack, "uncompressed size is not " + pack.uncompressedSize());
            }
            check(pack, sqlite);
        } catch (IOException | SQLException e) {
            throw new PackVerificationException(pack, e.toString(), e);
        } finally {
            PackStore.deleteQuietly(sqlite);
        }
    }

    private static void check(BuiltPack pack, Path sqlite) throws SQLException {
        SQLiteConfig config = new SQLiteConfig();
        config.setReadOnly(true);
        SQLiteDataSource source = new SQLiteDataSource(config);
        source.setUrl("jdbc:sqlite:" + sqlite.toAbsolutePath());
        try (Connection connection = source.getConnection(); Statement statement = connection.createStatement()) {
            try (ResultSet result = statement.executeQuery("PRAGMA integrity_check")) {
                if (!result.next() || !"ok".equalsIgnoreCase(result.getString(1))) {
                    throw new PackVerificationException(pack, "SQLite integrity check failed");
                }
            }
            try (ResultSet result = statement.executeQuery("PRAGMA foreign_key_check")) {
                if (result.next()) {
                    throw new PackVerificationException(pack, "a row of " + result.getString(1)
                            + " refers to a row that is not in the pack");
                }
            }
            for (Map.Entry<String, Long> expected : pack.rowCounts().entrySet()) {
                try (ResultSet result = statement.executeQuery("SELECT count(*) FROM " + expected.getKey())) {
                    result.next();
                    if (result.getLong(1) != expected.getValue()) {
                        throw new PackVerificationException(pack, expected.getKey() + " has " + result.getLong(1)
                                + " rows, expected " + expected.getValue());
                    }
                }
            }
            try (ResultSet result = statement.executeQuery("SELECT count(*), min(name), min(version) FROM pack_meta")) {
                result.next();
                if (result.getLong(1) != 1 || !pack.name().id().equals(result.getString(2))
                        || !pack.version().equals(result.getString(3))) {
                    throw new PackVerificationException(pack, "pack_meta does not describe this pack");
                }
            }
        }
    }

    /** A built pack failed verification; nothing was published. */
    public static class PackVerificationException extends RuntimeException {

        public PackVerificationException(BuiltPack pack, String problem) {
            this(pack, problem, null);
        }

        public PackVerificationException(BuiltPack pack, String problem, Throwable cause) {
            super("Pack " + pack.name().id() + " " + pack.version() + " failed verification: " + problem, cause);
        }
    }
}
