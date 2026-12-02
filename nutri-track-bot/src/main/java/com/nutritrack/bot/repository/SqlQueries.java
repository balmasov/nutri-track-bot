package com.nutritrack.bot.repository;

import org.springframework.stereotype.Component;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.EnumMap;
import java.util.Map;

/**
 * SQL statements loaded from {@code classpath:sql/queries.sql} ({@code KEY = statement;} per line).
 */
@Component
public class SqlQueries {

    private static final String QUERIES_FILE = "/sql/queries.sql";

    private final Map<SqlQuery, String> queries = new EnumMap<>(SqlQuery.class);

    public SqlQueries() {
        try (InputStream is = getClass().getResourceAsStream(QUERIES_FILE)) {
            if (is == null) {
                throw new IllegalStateException("SQL queries file not found: " + QUERIES_FILE);
            }
            BufferedReader reader = new BufferedReader(new InputStreamReader(is, StandardCharsets.UTF_8));
            String line;
            while ((line = reader.readLine()) != null) {
                line = line.trim();
                if (line.isEmpty() || line.startsWith("--")) {
                    continue;
                }
                String[] parts = line.split("=", 2);
                if (parts.length == 2) {
                    String key = parts[0].trim();
                    String query = parts[1].trim();
                    if (query.endsWith(";")) {
                        query = query.substring(0, query.length() - 1);
                    }
                    queries.put(SqlQuery.valueOf(key), query);
                }
            }
        } catch (IOException e) {
            throw new RuntimeException("Failed to load SQL queries", e);
        }
        for (SqlQuery query : SqlQuery.values()) {
            if (!queries.containsKey(query)) {
                throw new IllegalStateException("Missing SQL query " + query + " in " + QUERIES_FILE);
            }
        }
    }

    public String get(SqlQuery query) {
        return queries.get(query);
    }
}
