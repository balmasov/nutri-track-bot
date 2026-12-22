package com.nutritrack.bot.food.refresh;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowCallbackHandler;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** {@code data_refresh_run} / {@code data_refresh_dataset} (V9), and what earlier imports left behind. */
@Repository
public class DataRefreshRepository {

    private static final RowMapper<SourceState> STATE = (rs, row) -> {
        Timestamp modified = rs.getTimestamp("last_modified");
        long size = rs.getLong("size_bytes");
        return new SourceState(rs.getString("source_location"), rs.getString("source_file"), rs.getString("etag"),
                rs.wasNull() ? null : size, modified == null ? null : modified.toInstant());
    };

    private final JdbcTemplate jdbc;

    public DataRefreshRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Starts a run; runs that a stopped process left as "running" are closed as failed first. */
    public long start(DataRefreshService.Trigger trigger) {
        jdbc.update("""
                UPDATE nutri_bot.data_refresh_run
                SET status = 'failed', finished_at = now(), error = 'interrupted: the process stopped during the run'
                WHERE status = 'running'""");
        return jdbc.queryForObject(
                "INSERT INTO nutri_bot.data_refresh_run (triggered_by) VALUES (?) RETURNING id", Long.class,
                trigger.dbValue());
    }

    public void dataset(long runId, DatasetResult result) {
        SourceState source = result.source();
        jdbc.update("""
                        INSERT INTO nutri_bot.data_refresh_dataset
                            (run_id, dataset, source_location, source_file, etag, size_bytes, last_modified, outcome,
                             rows_new, rows_updated, rows_deactivated, note)
                        VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)""",
                runId, result.dataset(), source.location(), source.fileName(), source.etag(), source.size(),
                source.lastModified() == null ? null : Timestamp.from(source.lastModified()),
                result.outcome().dbValue(), result.rowsNew(), result.rowsUpdated(), result.rowsDeactivated(),
                result.note());
    }

    /**
     * @param packsJson JSON array of the pack versions published by the run
     */
    public void finish(long runId, String status, String packsJson, String error) {
        jdbc.update("""
                UPDATE nutri_bot.data_refresh_run
                SET finished_at = now(), status = ?, packs = ?::jsonb, error = ?
                WHERE id = ?""", status, packsJson, error, runId);
    }

    /** The file a dataset was last loaded from (or found unchanged), as a refresh recorded it. */
    public Optional<SourceState> lastLoaded(String dataset) {
        return jdbc.query("""
                SELECT source_location, source_file, etag, size_bytes, last_modified
                FROM nutri_bot.data_refresh_dataset
                WHERE dataset = ? AND outcome IN ('imported', 'unchanged')
                ORDER BY id DESC LIMIT 1""", STATE, dataset).stream().findFirst();
    }

    /**
     * For a source whose datasets cannot be told from its name: the datasets a refresh last loaded from
     * this location, with the file as it was recorded. Empty when the location was never loaded.
     */
    public Map<String, SourceState> lastLoadedFrom(String location) {
        Map<String, SourceState> loaded = new LinkedHashMap<>();
        jdbc.query("""
                SELECT DISTINCT ON (dataset) dataset, source_location, source_file, etag, size_bytes, last_modified
                FROM nutri_bot.data_refresh_dataset
                WHERE source_location = ? AND outcome IN ('imported', 'unchanged')
                ORDER BY dataset, id DESC""",
                (RowCallbackHandler) rs -> loaded.put(rs.getString("dataset"), STATE.mapRow(rs, 0)), location);
        return loaded;
    }

    /**
     * Before the first refresh: the file the plain importer ({@code --import-fdc}) last loaded for a
     * source. Only its name is known.
     */
    public Optional<SourceState> lastImported(String foodSource) {
        return jdbc.query("""
                        SELECT location FROM nutri_bot.food_import_run
                        WHERE source = ? AND finished_at IS NOT NULL
                        ORDER BY id DESC LIMIT 1""",
                (rs, row) -> new SourceState(rs.getString(1), SourceState.fileNameOf(rs.getString(1)), null, null, null),
                foodSource).stream().findFirst();
    }

    /** Foods per source (active or not). */
    public Map<String, Long> foodCounts() {
        Map<String, Long> counts = new LinkedHashMap<>();
        jdbc.query("SELECT source, count(*) FROM nutri_bot.food GROUP BY source",
                (RowCallbackHandler) rs -> counts.put(rs.getString(1), rs.getLong(2)));
        return counts;
    }

    /** Size of the whole database on disk, for the status line. */
    public long databaseBytes() {
        return jdbc.queryForObject("SELECT pg_database_size(current_database())", Long.class);
    }

    public long offProductCount() {
        Long count = jdbc.queryForObject("SELECT count(*) FROM nutri_bot.off_product", Long.class);
        return count == null ? 0 : count;
    }

    /** The latest run with its datasets, for the operator; empty before the first run. */
    public Optional<Map<String, Object>> lastRun() {
        List<Map<String, Object>> runs = jdbc.query("""
                SELECT id, triggered_by, started_at, finished_at, status, packs::text AS packs, error
                FROM nutri_bot.data_refresh_run ORDER BY id DESC LIMIT 1""", (rs, row) -> {
            Map<String, Object> run = new LinkedHashMap<>();
            run.put("id", rs.getLong("id"));
            run.put("triggeredBy", rs.getString("triggered_by"));
            run.put("startedAt", instant(rs.getTimestamp("started_at")));
            run.put("finishedAt", instant(rs.getTimestamp("finished_at")));
            run.put("status", rs.getString("status"));
            run.put("packs", rs.getString("packs"));
            run.put("error", rs.getString("error"));
            return run;
        });
        if (runs.isEmpty()) {
            return Optional.empty();
        }
        Map<String, Object> run = runs.get(0);
        run.put("datasets", jdbc.query("""
                SELECT dataset, source_file, outcome, rows_new, rows_updated, rows_deactivated, note
                FROM nutri_bot.data_refresh_dataset WHERE run_id = ? ORDER BY id""", (rs, row) -> {
            Map<String, Object> dataset = new LinkedHashMap<>();
            dataset.put("dataset", rs.getString("dataset"));
            dataset.put("sourceFile", rs.getString("source_file"));
            dataset.put("outcome", rs.getString("outcome"));
            dataset.put("rowsNew", rs.getObject("rows_new"));
            dataset.put("rowsUpdated", rs.getObject("rows_updated"));
            dataset.put("rowsDeactivated", rs.getObject("rows_deactivated"));
            dataset.put("note", rs.getString("note"));
            return dataset;
        }, run.get("id")));
        return Optional.of(run);
    }

    private static Instant instant(Timestamp timestamp) {
        return timestamp == null ? null : timestamp.toInstant();
    }
}
