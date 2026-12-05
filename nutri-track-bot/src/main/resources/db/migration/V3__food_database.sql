-- Prompt 02: local food database (USDA FoodData Central + Open Food Facts fallback).
-- Reference data is loaded by the importer (`--import-fdc`, `--import-off`), not by this migration.
-- See docs/data/fdc-mapping.md for the field and nutrient mapping.

-- pg_trgm is a trusted extension (PostgreSQL 13+): the database owner can install it. It lands in the
-- first schema of the search path (nutri_bot) unless it is already installed elsewhere (e.g. public);
-- the application connects with search_path "nutri_bot, public", so both cases work.
SET search_path TO nutri_bot, public;
CREATE EXTENSION IF NOT EXISTS pg_trgm;

-- One row per food (generic FDC food, branded product, later: user foods). Values per 100 g
-- (per 100 ml when basis_unit = 'ml', e.g. branded drinks labelled in ml). Missing values are NULL.
CREATE TABLE nutri_bot.food (
    id                 BIGSERIAL PRIMARY KEY,
    source             VARCHAR(32) NOT NULL
        CHECK (source IN ('fdc_foundation', 'fdc_sr_legacy', 'fdc_fndds', 'fdc_branded', 'off', 'user',
                          'label_ocr', 'ai_estimate')),
    -- The source's own id (FDC fdc_id).
    source_ref         VARCHAR(64) NOT NULL,
    fdc_data_type      VARCHAR(32),
    -- SR/NDB number; links Foundation foods to the SR Legacy food they supersede.
    ndb_number         VARCHAR(16),
    name_en            TEXT        NOT NULL,
    brand              TEXT,
    state              VARCHAR(16) NOT NULL DEFAULT 'unknown'
        CHECK (state IN ('raw', 'dry', 'cooked', 'as_sold', 'prepared', 'unknown')),
    cooking_method     VARCHAR(32),
    basis_unit         VARCHAR(2)  NOT NULL DEFAULT 'g' CHECK (basis_unit IN ('g', 'ml')),
    kcal_100g          NUMERIC,
    protein_100g       NUMERIC,
    fat_100g           NUMERIC,
    carbs_100g         NUMERIC,
    fiber_100g         NUMERIC,
    sugars_100g        NUMERIC,
    sodium_mg_100g     NUMERIC,
    water_100g         NUMERIC,
    -- FDC nutrient the energy value came from: 1008 (Energy), 2048 (Atwater specific) or 2047 (general).
    energy_nutrient_id INTEGER,
    -- Ordered tier, higher is better: foundation 5 > sr_legacy = fndds 4 > branded 3 > off 2 > user 1.
    confidence         SMALLINT    NOT NULL,
    is_generic         BOOLEAN     NOT NULL,
    -- Calorie-dense foods (oils, nuts, butter): small weighing errors matter more.
    energy_dense       BOOLEAN GENERATED ALWAYS AS (kcal_100g >= 400) STORED,
    -- Set on SR Legacy foods replaced by a Foundation food with complete macros (same NDB number).
    superseded_by      BIGINT REFERENCES nutri_bot.food (id) ON DELETE SET NULL,
    -- False when the latest import of this source no longer contains the food (kept for history).
    active             BOOLEAN     NOT NULL DEFAULT TRUE,
    updated_at         TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT uq_food_source_ref UNIQUE (source, source_ref)
);

CREATE INDEX idx_food_name_trgm ON nutri_bot.food USING gin (name_en gin_trgm_ops);
CREATE INDEX idx_food_generic_fts ON nutri_bot.food USING gin (to_tsvector('english', name_en))
    WHERE is_generic;
CREATE INDEX idx_food_branded_fts ON nutri_bot.food
    USING gin (to_tsvector('english', coalesce(brand, '') || ' ' || name_en))
    WHERE source = 'fdc_branded';
CREATE INDEX idx_food_ndb ON nutri_bot.food (ndb_number) WHERE ndb_number IS NOT NULL;

-- Provenance of the key nutrient values copied into food.
CREATE TABLE nutri_bot.food_nutrient_source (
    food_id            BIGINT      NOT NULL REFERENCES nutri_bot.food (id) ON DELETE CASCADE,
    nutrient           VARCHAR(16) NOT NULL,
    value              NUMERIC     NOT NULL,
    source_nutrient_id INTEGER     NOT NULL,
    derivation_id      INTEGER,
    derivation_code    VARCHAR(8),
    PRIMARY KEY (food_id, nutrient)
);

-- FDC food_nutrient_derivation (codes such as A = analytical, NC = calculated, LCCS = label per serving).
CREATE TABLE nutri_bot.fdc_nutrient_derivation (
    id          INTEGER PRIMARY KEY,
    code        VARCHAR(8) NOT NULL,
    description TEXT
);

CREATE TABLE nutri_bot.food_portion (
    id                BIGSERIAL PRIMARY KEY,
    food_id           BIGINT  NOT NULL REFERENCES nutri_bot.food (id) ON DELETE CASCADE,
    description       TEXT    NOT NULL,
    gram_weight       NUMERIC NOT NULL CHECK (gram_weight > 0),
    is_default        BOOLEAN NOT NULL DEFAULT FALSE,
    seq               INTEGER,
    source_portion_id BIGINT
);
CREATE INDEX idx_food_portion_food ON nutri_bot.food_portion (food_id);

-- Normalized GTIN (digits without leading zeros, so UPC-A 012345678905 = EAN-13 0012345678905).
CREATE TABLE nutri_bot.food_barcode (
    gtin    VARCHAR(14) PRIMARY KEY,
    food_id BIGINT NOT NULL REFERENCES nutri_bot.food (id) ON DELETE CASCADE
);
CREATE INDEX idx_food_barcode_food ON nutri_bot.food_barcode (food_id);

-- Label serving of a branded food. Nutrient values are per serving (label values reconstructed
-- from FDC's per-100 values, see docs/data/fdc-mapping.md); NULL when the serving is not in g/ml.
CREATE TABLE nutri_bot.branded_serving (
    food_id        BIGINT PRIMARY KEY REFERENCES nutri_bot.food (id) ON DELETE CASCADE,
    serving_size   NUMERIC,
    serving_unit   VARCHAR(8),
    household_text TEXT,
    kcal           NUMERIC,
    protein        NUMERIC,
    fat            NUMERIC,
    carbs          NUMERIC,
    modified_date  DATE,
    available_date DATE
);

-- Search synonyms (Russian names, later also user aliases).
CREATE TABLE nutri_bot.food_alias (
    id      BIGSERIAL PRIMARY KEY,
    food_id BIGINT      NOT NULL REFERENCES nutri_bot.food (id) ON DELETE CASCADE,
    lang    VARCHAR(2)  NOT NULL CHECK (lang IN ('en', 'ru')),
    alias   TEXT        NOT NULL,
    source  VARCHAR(16) NOT NULL DEFAULT 'seed',
    CONSTRAINT uq_food_alias UNIQUE (food_id, lang, alias)
);
CREATE INDEX idx_food_alias_food ON nutri_bot.food_alias (food_id);
CREATE INDEX idx_food_alias_trgm ON nutri_bot.food_alias USING gin (alias gin_trgm_ops);
CREATE INDEX idx_food_alias_fts_ru ON nutri_bot.food_alias USING gin (to_tsvector('russian', alias));
CREATE INDEX idx_food_alias_fts_en ON nutri_bot.food_alias USING gin (to_tsvector('english', alias));

-- Raw/dry food and its cooked variant. yield_factor = cooked weight / raw weight (NULL if unknown).
CREATE TABLE nutri_bot.raw_cooked_pair (
    id             BIGSERIAL PRIMARY KEY,
    raw_food_id    BIGINT      NOT NULL REFERENCES nutri_bot.food (id) ON DELETE CASCADE,
    cooked_food_id BIGINT      NOT NULL REFERENCES nutri_bot.food (id) ON DELETE CASCADE,
    method         VARCHAR(32),
    yield_factor   NUMERIC(6, 3) CHECK (yield_factor IS NULL OR yield_factor > 0),
    source         VARCHAR(64) NOT NULL,
    CONSTRAINT uq_raw_cooked_pair UNIQUE (raw_food_id, cooked_food_id)
);
CREATE INDEX idx_raw_cooked_pair_cooked ON nutri_bot.raw_cooked_pair (cooked_food_id);

-- Words that only occur in brand names; a query containing one also searches branded foods.
CREATE TABLE nutri_bot.brand_word (
    word VARCHAR(64) PRIMARY KEY
);

-- Open Food Facts products (ODbL). Never merged into the FDC-derived tables.
CREATE TABLE nutri_bot.off_product (
    code             VARCHAR(14) PRIMARY KEY,
    product_name     TEXT,
    brands           TEXT,
    kcal_100g        NUMERIC NOT NULL,
    protein_100g     NUMERIC,
    fat_100g         NUMERIC,
    carbs_100g       NUMERIC,
    fiber_100g       NUMERIC,
    sugars_100g      NUMERIC,
    sodium_mg_100g   NUMERIC,
    serving_size     TEXT,
    serving_quantity NUMERIC,
    countries_tags   TEXT,
    last_modified_t  BIGINT,
    origin           VARCHAR(8)  NOT NULL CHECK (origin IN ('dump', 'api')),
    fetched_at       TIMESTAMPTZ NOT NULL DEFAULT now()
);

-- Barcodes our users looked up (the OFF import keeps these even outside the US filter).
CREATE TABLE nutri_bot.barcode_request (
    gtin                VARCHAR(14) PRIMARY KEY,
    first_requested_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
    last_requested_at   TIMESTAMPTZ NOT NULL DEFAULT now(),
    request_count       INTEGER     NOT NULL DEFAULT 1,
    off_live_checked_at TIMESTAMPTZ
);

CREATE TABLE nutri_bot.food_import_run (
    id             BIGSERIAL PRIMARY KEY,
    source         VARCHAR(32) NOT NULL,
    location       TEXT        NOT NULL,
    started_at     TIMESTAMPTZ NOT NULL DEFAULT now(),
    finished_at    TIMESTAMPTZ,
    foods_upserted INTEGER,
    foods_skipped  INTEGER,
    foods_inactive INTEGER,
    note           TEXT
);

-- Staging tables of the FDC importer (truncated before every dataset; content is disposable).
CREATE UNLOGGED TABLE nutri_bot.stg_fdc_food (
    fdc_id         BIGINT PRIMARY KEY,
    data_type      VARCHAR(32) NOT NULL,
    description    TEXT        NOT NULL,
    state          VARCHAR(16) NOT NULL,
    cooking_method VARCHAR(32),
    ndb_number     VARCHAR(16),
    brand          TEXT,
    gtin           VARCHAR(14),
    serving_size   NUMERIC,
    serving_unit   VARCHAR(8),
    household_text TEXT,
    basis_unit     VARCHAR(2)  NOT NULL,
    modified_date  DATE,
    available_date DATE
);

CREATE UNLOGGED TABLE nutri_bot.stg_fdc_nutrient (
    fdc_id        BIGINT  NOT NULL,
    nutrient_id   INTEGER NOT NULL,
    amount        NUMERIC NOT NULL,
    derivation_id INTEGER
);

CREATE UNLOGGED TABLE nutri_bot.stg_fdc_portion (
    source_portion_id BIGINT,
    fdc_id            BIGINT  NOT NULL,
    seq               INTEGER,
    description       TEXT    NOT NULL,
    gram_weight       NUMERIC NOT NULL
);
