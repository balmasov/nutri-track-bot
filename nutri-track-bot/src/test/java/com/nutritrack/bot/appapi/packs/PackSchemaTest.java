package com.nutritrack.bot.appapi.packs;

import com.nutritrack.bot.appapi.AppTables;
import org.junit.jupiter.api.Test;
import org.sqlite.SQLiteDataSource;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * The pack schema ({@code packs/pack-schema.sql}) is the one server-side copy of the app's reference-food
 * tables. These tests keep it honest from the server side:
 * <ul>
 *     <li>it creates exactly the tables and columns {@link AppTables} writes (what the API returns and what
 *     the pack builder inserts);</li>
 *     <li>it equals the app's SQLDelight schema ({@code Food.sq}, {@code Off.sq}) table by table, whenever
 *     the app sources are in the checkout (they live on the {@code mobile-app} branch; elsewhere this test
 *     is skipped). Another directory can be given with {@code -Dnutritrack.app.sqldelight.dir=...}.</li>
 * </ul>
 */
class PackSchemaTest {

    private static final String APP_SCHEMA_PROPERTY = "nutritrack.app.sqldelight.dir";
    private static final Path APP_SCHEMA_DEFAULT =
            Path.of("..", "nutri-track-app", "shared", "src", "commonMain", "sqldelight", "com", "nutritrack", "shared", "db");

    /** A column as SQLite reports it: name, declared type, NOT NULL, default, primary-key position. */
    record ColumnInfo(String name, String type, boolean notNull, String defaultValue, int primaryKey) {
    }

    @Test
    void schemaFileHoldsTheAppTablesAndPackMeta() {
        List<String> statements = PackSchema.statements();

        assertThat(statements).hasSize(AppTables.ALL.size() + 1).allMatch(statement -> statement.startsWith("CREATE TABLE "));
        assertThat(statements).noneMatch(statement -> statement.contains("--"));
        assertThat(PackSchema.digest()).matches("[0-9a-f]{12}");
        assertThat(PackSchema.MIN_APP_SCHEMA_VERSION).isEqualTo(1);
    }

    @Test
    void packTablesHaveExactlyTheColumnsTheServerWrites() throws SQLException {
        try (Connection pack = database(PackSchema.statements())) {
            for (AppTables.Table table : AppTables.ALL) {
                List<ColumnInfo> columns = columns(pack, table.name());
                assertThat(columns).as(table.name()).extracting(ColumnInfo::name).containsExactlyElementsOf(table.columnNames());
                for (int i = 0; i < columns.size(); i++) {
                    AppTables.Column column = table.columns().get(i);
                    String expectedType = switch (column.kind()) {
                        case TEXT -> "TEXT";
                        case REAL -> "REAL";
                        default -> "INTEGER";
                    };
                    assertThat(columns.get(i).type()).as(table.name() + "." + column.name()).isEqualTo(expectedType);
                }
            }
            assertThat(columns(pack, PackSchema.META_TABLE)).extracting(ColumnInfo::name).containsExactly(
                    "name", "version", "built_at", "source_releases", "row_counts", "licence", "licence_url",
                    "licence_notice", "attribution", "min_app_schema_version");
            assertThat(tables(pack)).hasSize(AppTables.ALL.size() + 1);
        }
    }

    @Test
    void packSchemaEqualsTheAppSchema() throws SQLException, IOException {
        Path appSchema = Path.of(System.getProperty(APP_SCHEMA_PROPERTY, APP_SCHEMA_DEFAULT.toString()));
        assumeTrue(Files.isRegularFile(appSchema.resolve("Food.sq")) && Files.isRegularFile(appSchema.resolve("Off.sq")),
                "The app's SQLDelight schema is not in this checkout (" + appSchema.toAbsolutePath().normalize()
                        + "); it is on the mobile-app branch");

        List<String> appTables = new ArrayList<>();
        for (String file : List.of("Food.sq", "Off.sq")) {
            PackSchema.statements(Files.readString(appSchema.resolve(file), StandardCharsets.UTF_8)).stream()
                    .filter(statement -> statement.toUpperCase(Locale.ROOT).startsWith("CREATE TABLE"))
                    .forEach(appTables::add);
        }

        try (Connection pack = database(PackSchema.statements()); Connection app = database(appTables)) {
            for (AppTables.Table table : AppTables.ALL) {
                assertThat(tables(app)).as("the app has the table " + table.name()).contains(table.name());
                assertThat(columns(pack, table.name())).as("columns of " + table.name())
                        .containsExactlyElementsOf(columns(app, table.name()));
                // the whole definition, constraints included, whatever the formatting
                assertThat(definition(pack, table.name())).as("definition of " + table.name())
                        .isEqualTo(definition(app, table.name()));
            }
        }
    }

    private static Connection database(List<String> createStatements) throws SQLException {
        SQLiteDataSource source = new SQLiteDataSource();
        source.setUrl("jdbc:sqlite::memory:");
        Connection connection = source.getConnection();
        try (Statement statement = connection.createStatement()) {
            for (String create : createStatements) {
                statement.execute(create);
            }
        }
        return connection;
    }

    private static List<ColumnInfo> columns(Connection connection, String table) throws SQLException {
        List<ColumnInfo> columns = new ArrayList<>();
        try (Statement statement = connection.createStatement();
             ResultSet rs = statement.executeQuery("PRAGMA table_info(" + table + ")")) {
            while (rs.next()) {
                columns.add(new ColumnInfo(rs.getString("name"), rs.getString("type").toUpperCase(Locale.ROOT),
                        rs.getInt("notnull") != 0, rs.getString("dflt_value"), rs.getInt("pk")));
            }
        }
        return columns;
    }

    private static List<String> tables(Connection connection) throws SQLException {
        List<String> tables = new ArrayList<>();
        try (Statement statement = connection.createStatement();
             ResultSet rs = statement.executeQuery("SELECT name FROM sqlite_master WHERE type = 'table'")) {
            while (rs.next()) {
                tables.add(rs.getString(1));
            }
        }
        return tables;
    }

    private static String definition(Connection connection, String table) throws SQLException {
        try (Statement statement = connection.createStatement();
             ResultSet rs = statement.executeQuery("SELECT sql FROM sqlite_master WHERE type = 'table' AND name = '" + table + "'")) {
            rs.next();
            return rs.getString(1).replaceAll("\\s+", "").toLowerCase(Locale.ROOT);
        }
    }
}
