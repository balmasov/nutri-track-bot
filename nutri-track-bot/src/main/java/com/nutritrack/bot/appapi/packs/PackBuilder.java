package com.nutritrack.bot.appapi.packs;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.nutritrack.bot.appapi.AppApiProperties;
import com.nutritrack.bot.appapi.AppTables;
import com.nutritrack.bot.appapi.FoodIdRange;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowCallbackHandler;
import org.springframework.stereotype.Component;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import org.sqlite.SQLiteDataSource;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.DigestOutputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Types;
import java.time.Instant;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Collectors;
import java.util.zip.GZIPOutputStream;

/**
 * Builds one pack: a SQLite file with the schema of {@code packs/pack-schema.sql}, filled from PostgreSQL
 * and gzipped.
 * <p>
 * The rows are read in one read-only repeatable-read transaction (a consistent snapshot, even while an
 * import runs) through a cursor ({@code fetchSize} rows per round trip) and written in batches, so memory
 * use does not depend on the size of the pack. Ids are the server's ids, the same as in the API; foods
 * that left their source are included with {@code active = 0}.
 * <p>
 * The <i>content digest</i> covers every row in a fixed order, without what changes from one import to
 * the next although the data is the same: the ids of portion, alias and pair rows (those rows are
 * re-created by every import) and {@code off_product.fetched_at}. Two builds with the same digest hold
 * the same data.
 */
@Component
public class PackBuilder {

    private static final Logger logger = LoggerFactory.getLogger(PackBuilder.class);
    private static final int BATCH = 1000;

    private static final String GENERIC = "('fdc_foundation', 'fdc_sr_legacy', 'fdc_fndds')";
    private static final String BRANDED = "('fdc_branded')";

    /** Columns left out of the content digest, per table. */
    private static final Map<String, Set<String>> NOT_CONTENT = Map.of(
            "food_portion", Set.of("id"),
            "food_alias", Set.of("id"),
            "raw_cooked_pair", Set.of("id"),
            "off_product", Set.of("fetched_at"));

    /** One table of a pack: which rows, in which (stable) order. */
    record Section(AppTables.Table table, String tail) {
    }

    private final JdbcTemplate jdbc;
    private final TransactionTemplate snapshot;
    private final PackStore store;
    private final int fetchSize;
    private final ObjectMapper json = new ObjectMapper();

    public PackBuilder(JdbcTemplate jdbc, TransactionTemplate transactions, PackStore store,
                       AppApiProperties properties) {
        this.jdbc = jdbc;
        this.store = store;
        this.fetchSize = properties.packs().fetchSize();
        // A template of its own on the application's transaction manager (as ExportService does): one
        // read-only snapshot for the whole pack.
        this.snapshot = new TransactionTemplate(transactions.getTransactionManager());
        this.snapshot.setReadOnly(true);
        this.snapshot.setIsolationLevel(TransactionDefinition.ISOLATION_REPEATABLE_READ);
    }

    /** The tables a pack fills, in the order they are written. */
    static List<Section> sections(PackName name) {
        return switch (name) {
            case GENERIC -> List.of(
                    new Section(AppTables.FOOD, " WHERE f.source IN " + GENERIC + " ORDER BY f.id"),
                    portions(GENERIC),
                    aliases(GENERIC),
                    new Section(AppTables.RAW_COOKED_PAIR, " JOIN nutri_bot.food r ON r.id = rc.raw_food_id"
                            + " JOIN nutri_bot.food c ON c.id = rc.cooked_food_id"
                            + " WHERE r.source IN " + GENERIC + " AND c.source IN " + GENERIC
                            + " ORDER BY rc.raw_food_id, rc.cooked_food_id"),
                    new Section(AppTables.BRAND_WORD, " ORDER BY w.word"));
            case BRANDED -> List.of(
                    new Section(AppTables.FOOD, " WHERE f.source IN " + BRANDED + " ORDER BY f.id"),
                    portions(BRANDED),
                    new Section(AppTables.FOOD_BARCODE, " JOIN nutri_bot.food f ON f.id = b.food_id"
                            + " WHERE f.source IN " + BRANDED + " ORDER BY b.gtin"),
                    new Section(AppTables.BRANDED_SERVING, " JOIN nutri_bot.food f ON f.id = s.food_id"
                            + " WHERE f.source IN " + BRANDED + " ORDER BY s.food_id"),
                    aliases(BRANDED));
            case OFF_US -> List.of(new Section(AppTables.OFF_PRODUCT, " ORDER BY o.code"));
        };
    }

    private static Section portions(String sources) {
        return new Section(AppTables.FOOD_PORTION, " JOIN nutri_bot.food f ON f.id = p.food_id WHERE f.source IN " + sources
                + " ORDER BY p.food_id, p.is_default DESC, p.seq NULLS LAST, p.description, p.gram_weight, p.id");
    }

    private static Section aliases(String sources) {
        return new Section(AppTables.FOOD_ALIAS, " JOIN nutri_bot.food f ON f.id = a.food_id WHERE f.source IN " + sources
                + " ORDER BY a.food_id, a.lang, a.alias");
    }

    /**
     * Builds the pack into a temporary file of the store.
     *
     * @param sourceReleases       per source dataset, the release file the data came from
     * @param publishedContentSha  content digest of the published version, or null to always produce a file
     * @return the built pack, or empty when its content digest equals {@code publishedContentSha}
     * (nothing new to publish; no file is left behind)
     */
    public Optional<BuiltPack> build(PackName name, String version, Instant builtAt, Map<String, String> sourceReleases,
                                     String publishedContentSha) {
        long started = System.nanoTime();
        Path sqlite = store.newTempFile("-" + name.id() + ".sqlite");
        Path gzip = store.newTempFile("-" + name.id() + ".sqlite.gz");
        try {
            Map<String, Long> rowCounts = new LinkedHashMap<>();
            String contentSha = fill(sqlite, name, version, builtAt, sourceReleases, rowCounts);
            if (contentSha.equals(publishedContentSha)) {
                logger.info("Pack {}: same content as the published version, nothing to publish", name.id());
                return Optional.empty();
            }
            long uncompressedSize = Files.size(sqlite);
            String sha256 = gzip(sqlite, gzip);
            BuiltPack pack = new BuiltPack(name, version, builtAt, gzip, Files.size(gzip), uncompressedSize, sha256,
                    contentSha, rowCounts, new TreeMap<>(sourceReleases));
            logger.info("Pack {} {} built in {} s: {} bytes ({} uncompressed), rows {}", name.id(), version,
                    (System.nanoTime() - started) / 1_000_000_000, pack.size(), uncompressedSize, rowCounts);
            return Optional.of(pack);
        } catch (IOException e) {
            PackStore.deleteQuietly(gzip);
            throw new UncheckedIOException("Building pack " + name.id() + " failed", e);
        } catch (RuntimeException e) {
            PackStore.deleteQuietly(gzip);
            throw e;
        } finally {
            PackStore.deleteQuietly(sqlite);
        }
    }

    /** Creates the SQLite file and copies the rows; returns the content digest. */
    private String fill(Path sqlite, PackName name, String version, Instant builtAt, Map<String, String> sourceReleases,
                        Map<String, Long> rowCounts) {
        SQLiteDataSource target = new SQLiteDataSource();
        target.setUrl("jdbc:sqlite:" + sqlite.toAbsolutePath());
        MessageDigest content = sha256();
        try (Connection connection = target.getConnection()) {
            try (Statement statement = connection.createStatement()) {
                // A file that is thrown away on failure needs no rollback journal and no fsync per write.
                statement.execute("PRAGMA journal_mode = OFF");
                statement.execute("PRAGMA synchronous = OFF");
                statement.execute("PRAGMA foreign_keys = OFF");
                for (String create : PackSchema.statements()) {
                    statement.execute(create);
                }
            }
            connection.setAutoCommit(false);
            snapshot.executeWithoutResult(status -> {
                for (Section section : sections(name)) {
                    rowCounts.put(section.table().name(), copy(connection, section, content));
                }
            });
            writeMeta(connection, name, version, builtAt, sourceReleases, rowCounts);
            connection.commit();
        } catch (SQLException e) {
            throw new IllegalStateException("Building pack " + name.id() + " failed", e);
        }
        return HexFormat.of().formatHex(content.digest());
    }

    private long copy(Connection sqlite, Section section, MessageDigest content) {
        AppTables.Table table = section.table();
        List<String> columns = table.columnNames();
        Set<String> notContent = NOT_CONTENT.getOrDefault(table.name(), Set.of());
        String insert = "INSERT INTO " + table.name() + " (" + String.join(", ", columns) + ") VALUES ("
                + columns.stream().map(column -> "?").collect(Collectors.joining(", ")) + ")";
        content.update(table.name().getBytes(StandardCharsets.UTF_8));
        long[] rows = {0};
        try (PreparedStatement statement = sqlite.prepareStatement(insert)) {
            jdbc.query(connection -> {
                PreparedStatement select = connection.prepareStatement(table.select() + section.tail());
                select.setFetchSize(fetchSize);
                return select;
            }, (RowCallbackHandler) rs -> {
                Map<String, Object> row = table.read(rs);
                if (table == AppTables.FOOD) {
                    FoodIdRange.requireBelowUserIds((Long) row.get("id"));
                }
                StringBuilder digested = new StringBuilder();
                int index = 1;
                for (AppTables.Column column : table.columns()) {
                    Object value = row.get(column.name());
                    bind(statement, index++, column.kind(), value);
                    if (!notContent.contains(column.name())) {
                        // \u001f between values, \u001e after a row; null is not the text "null"
                        digested.append(value == null ? "\u0000" : value.toString()).append('\u001f');
                    }
                }
                content.update(digested.append('\u001e').toString().getBytes(StandardCharsets.UTF_8));
                statement.addBatch();
                if (++rows[0] % BATCH == 0) {
                    statement.executeBatch();
                }
            });
            statement.executeBatch();
        } catch (SQLException e) {
            throw new IllegalStateException("Writing " + table.name() + " failed", e);
        }
        return rows[0];
    }

    private static void bind(PreparedStatement statement, int index, AppTables.Kind kind, Object value) throws SQLException {
        if (value == null) {
            statement.setNull(index, kind == AppTables.Kind.TEXT ? Types.VARCHAR
                    : kind == AppTables.Kind.REAL ? Types.DOUBLE : Types.BIGINT);
            return;
        }
        switch (kind) {
            case TEXT -> statement.setString(index, (String) value);
            case REAL -> statement.setDouble(index, (Double) value);
            default -> statement.setLong(index, (Long) value);
        }
    }

    private void writeMeta(Connection sqlite, PackName name, String version, Instant builtAt,
                           Map<String, String> sourceReleases, Map<String, Long> rowCounts) throws SQLException {
        try (PreparedStatement statement = sqlite.prepareStatement("""
                INSERT INTO pack_meta (name, version, built_at, source_releases, row_counts, licence, licence_url,
                                       licence_notice, attribution, min_app_schema_version)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)""")) {
            statement.setString(1, name.id());
            statement.setString(2, version);
            statement.setLong(3, builtAt.toEpochMilli());
            statement.setString(4, json.writeValueAsString(new TreeMap<>(sourceReleases)));
            statement.setString(5, json.writeValueAsString(rowCounts));
            statement.setString(6, name.licence().id());
            statement.setString(7, name.licence().url());
            statement.setString(8, name.licence().notice());
            statement.setString(9, name.licence().attribution());
            statement.setInt(10, PackSchema.MIN_APP_SCHEMA_VERSION);
            statement.executeUpdate();
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Gzips {@code source} into {@code target}; returns the SHA-256 of the gzip file. */
    static String gzip(Path source, Path target) throws IOException {
        MessageDigest digest = sha256();
        try (InputStream in = Files.newInputStream(source);
             OutputStream file = Files.newOutputStream(target);
             DigestOutputStream hashed = new DigestOutputStream(file, digest);
             GZIPOutputStream out = new GZIPOutputStream(hashed, 1 << 16)) {
            in.transferTo(out);
        }
        return HexFormat.of().formatHex(digest.digest());
    }

    /** SHA-256 of a file, lower-case hex. */
    public static String sha256(Path file) throws IOException {
        MessageDigest digest = sha256();
        try (InputStream in = Files.newInputStream(file)) {
            byte[] buffer = new byte[1 << 16];
            for (int read; (read = in.read(buffer)) > 0; ) {
                digest.update(buffer, 0, read);
            }
        }
        return HexFormat.of().formatHex(digest.digest());
    }

    private static MessageDigest sha256() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
