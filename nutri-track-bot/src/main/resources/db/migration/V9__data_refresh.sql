-- App stage 2 (S2-01): the weekly data refresh (USDA FoodData Central releases, Open Food Facts dump,
-- offline packs for the mobile app). One row per run, one row per dataset looked at in that run.
-- Nothing here is about users: the app API stores no user data.

CREATE TABLE nutri_bot.data_refresh_run (
    id           BIGSERIAL PRIMARY KEY,
    -- schedule: the weekly job; manual: `--refresh-data`
    triggered_by VARCHAR(16) NOT NULL CHECK (triggered_by IN ('schedule', 'manual')),
    started_at   TIMESTAMPTZ NOT NULL DEFAULT now(),
    finished_at  TIMESTAMPTZ,
    -- unchanged: no source had a new file and no pack had to be rebuilt
    status       VARCHAR(16) NOT NULL DEFAULT 'running'
        CHECK (status IN ('running', 'success', 'unchanged', 'failed')),
    -- Pack versions published by this run: [{"name": "generic", "version": "2026-12-13.1", "size": 4123456}]
    packs        JSONB       NOT NULL DEFAULT '[]'::jsonb,
    error        TEXT
);

CREATE TABLE nutri_bot.data_refresh_dataset (
    id               BIGSERIAL PRIMARY KEY,
    run_id           BIGINT      NOT NULL REFERENCES nutri_bot.data_refresh_run (id) ON DELETE CASCADE,
    -- fdc_sr_legacy | fdc_fndds | fdc_foundation | fdc_branded | off
    dataset          VARCHAR(32) NOT NULL,
    -- URL or path the file came from, and its name (FDC file names carry the release date)
    source_location  TEXT        NOT NULL,
    source_file      TEXT        NOT NULL,
    -- What the source said about the file (HTTP ETag, Content-Length, Last-Modified): the next run
    -- compares them to decide whether the file changed.
    etag             TEXT,
    size_bytes       BIGINT,
    last_modified    TIMESTAMPTZ,
    -- imported: loaded in this run; unchanged: same file as last time, skipped; failed: see note
    outcome          VARCHAR(16) NOT NULL CHECK (outcome IN ('imported', 'unchanged', 'failed')),
    rows_new         INTEGER,
    rows_updated     INTEGER,
    -- FDC: foods no longer in the release (kept, active = false); OFF: old dump rows removed
    rows_deactivated INTEGER,
    note             TEXT
);

CREATE INDEX idx_data_refresh_dataset_run ON nutri_bot.data_refresh_dataset (run_id);
-- "What did we last load for this dataset?"
CREATE INDEX idx_data_refresh_dataset_last ON nutri_bot.data_refresh_dataset (dataset, id DESC)
    WHERE outcome IN ('imported', 'unchanged');
