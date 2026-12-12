-- Schema of an offline pack (SQLite) for the mobile app. THE ONE COPY: the pack builder creates every pack
-- from this file, and it must stay equal to the reference-food tables of the app's local database
-- (nutri-track-app/shared/src/commonMain/sqldelight/com/nutritrack/shared/db/Food.sq and Off.sq): same
-- table names, column names, order and types. PackSchemaTest fails when they drift (it compares against
-- the app's .sq files whenever the app sources are in the checkout); the app has the matching test.
-- A change here that the app cannot read needs a higher PackSchema.MIN_APP_SCHEMA_VERSION.
--
-- Every pack holds all of these tables; a pack fills only its own (see docs/api/README.md).
-- Values per 100 g (per 100 ml when basis_unit = 'ml'); NULL = unknown, never 0. Booleans are 0/1,
-- timestamps are epoch milliseconds.

CREATE TABLE food (
    id                 INTEGER PRIMARY KEY,
    source             TEXT    NOT NULL CHECK (source IN ('fdc_foundation', 'fdc_sr_legacy', 'fdc_fndds',
                                   'fdc_branded', 'off', 'user', 'label_ocr', 'ai_estimate')),
    source_ref         TEXT    NOT NULL,
    name_en            TEXT    NOT NULL,
    brand              TEXT,
    search_name        TEXT    NOT NULL,
    state              TEXT    NOT NULL DEFAULT 'unknown'
                               CHECK (state IN ('raw', 'dry', 'cooked', 'as_sold', 'prepared', 'unknown')),
    cooking_method     TEXT,
    basis_unit         TEXT    NOT NULL DEFAULT 'g' CHECK (basis_unit IN ('g', 'ml')),
    kcal_100g          REAL,
    protein_100g       REAL,
    fat_100g           REAL,
    carbs_100g         REAL,
    fiber_100g         REAL,
    sugars_100g        REAL,
    sodium_mg_100g     REAL,
    water_100g         REAL,
    energy_nutrient_id INTEGER,
    confidence         INTEGER NOT NULL,
    is_generic         INTEGER NOT NULL,
    energy_dense       INTEGER NOT NULL DEFAULT 0,
    superseded_by      INTEGER REFERENCES food (id) ON DELETE SET NULL,
    active             INTEGER NOT NULL DEFAULT 1,
    UNIQUE (source, source_ref)
);

CREATE TABLE food_portion (
    id          INTEGER PRIMARY KEY,
    food_id     INTEGER NOT NULL REFERENCES food (id) ON DELETE CASCADE,
    description TEXT    NOT NULL,
    gram_weight REAL    NOT NULL CHECK (gram_weight > 0),
    is_default  INTEGER NOT NULL DEFAULT 0,
    seq         INTEGER
);

CREATE TABLE food_barcode (
    gtin    TEXT PRIMARY KEY,
    food_id INTEGER NOT NULL REFERENCES food (id) ON DELETE CASCADE
);

CREATE TABLE branded_serving (
    food_id        INTEGER PRIMARY KEY REFERENCES food (id) ON DELETE CASCADE,
    serving_size   REAL,
    serving_unit   TEXT,
    household_text TEXT,
    kcal           REAL,
    protein        REAL,
    fat            REAL,
    carbs          REAL,
    package_size   REAL CHECK (package_size IS NULL OR package_size > 0)
);

CREATE TABLE food_alias (
    id      INTEGER PRIMARY KEY,
    food_id INTEGER NOT NULL REFERENCES food (id) ON DELETE CASCADE,
    lang    TEXT    NOT NULL CHECK (lang IN ('en', 'ru')),
    alias   TEXT    NOT NULL,
    UNIQUE (food_id, lang, alias)
);

CREATE TABLE raw_cooked_pair (
    id             INTEGER PRIMARY KEY,
    raw_food_id    INTEGER NOT NULL REFERENCES food (id) ON DELETE CASCADE,
    cooked_food_id INTEGER NOT NULL REFERENCES food (id) ON DELETE CASCADE,
    method         TEXT,
    yield_factor   REAL CHECK (yield_factor IS NULL OR yield_factor > 0),
    source         TEXT    NOT NULL,
    UNIQUE (raw_food_id, cooked_food_id)
);

CREATE TABLE brand_word (
    word TEXT PRIMARY KEY
);

CREATE TABLE off_product (
    code             TEXT PRIMARY KEY,
    product_name     TEXT,
    brands           TEXT,
    kcal_100g        REAL NOT NULL,
    protein_100g     REAL,
    fat_100g         REAL,
    carbs_100g       REAL,
    fiber_100g       REAL,
    sugars_100g      REAL,
    sodium_mg_100g   REAL,
    serving_size     TEXT,
    serving_quantity REAL,
    countries_tags   TEXT,
    last_modified_t  INTEGER,
    origin           TEXT NOT NULL CHECK (origin IN ('dump', 'api')),
    package_quantity REAL CHECK (package_quantity IS NULL OR package_quantity > 0),
    fetched_at       INTEGER NOT NULL
);

-- One row: what this file is. source_releases and row_counts are JSON objects.
CREATE TABLE pack_meta (
    name                   TEXT    NOT NULL,
    version                TEXT    NOT NULL,
    built_at               INTEGER NOT NULL,
    source_releases        TEXT    NOT NULL,
    row_counts             TEXT    NOT NULL,
    licence                TEXT    NOT NULL,
    licence_url            TEXT    NOT NULL,
    licence_notice         TEXT    NOT NULL,
    attribution            TEXT    NOT NULL,
    min_app_schema_version INTEGER NOT NULL
);
