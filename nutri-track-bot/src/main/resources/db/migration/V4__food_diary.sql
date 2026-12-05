-- Prompt 03: food diary with one-tap repeat logging.
-- user_id columns hold the Telegram user id. They have no foreign key to nutri_bot.users because
-- commands (/start, /today, ...) do not create a users row (existing behavior).

-- Per-user preferences, created lazily on the first interaction.
CREATE TABLE nutri_bot.user_profile (
    user_id       BIGINT PRIMARY KEY,
    -- Manual language override; NULL = follow the Telegram language (ru → Russian, otherwise English).
    lang          VARCHAR(2) CHECK (lang IN ('en', 'ru')),
    -- IANA time zone id; day boundaries and the default meal use it.
    tz            VARCHAR(64) NOT NULL DEFAULT 'America/New_York',
    display_unit  VARCHAR(2)  NOT NULL DEFAULT 'g' CHECK (display_unit IN ('g', 'oz')),
    tracking_mode VARCHAR(8)  NOT NULL DEFAULT 'full' CHECK (tracking_mode IN ('full', 'lite')),
    created_at    TIMESTAMPTZ NOT NULL DEFAULT now()
);

-- A named set of foods logged together in one tap.
CREATE TABLE nutri_bot.saved_meal (
    id         BIGSERIAL PRIMARY KEY,
    user_id    BIGINT      NOT NULL,
    name       TEXT        NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX idx_saved_meal_user ON nutri_bot.saved_meal (user_id);

CREATE TABLE nutri_bot.saved_meal_item (
    id                BIGSERIAL PRIMARY KEY,
    saved_meal_id     BIGINT  NOT NULL REFERENCES nutri_bot.saved_meal (id) ON DELETE CASCADE,
    food_id           BIGINT REFERENCES nutri_bot.food (id) ON DELETE CASCADE,
    -- FK to the recipe version table is added by prompt 04.
    recipe_version_id BIGINT,
    grams             NUMERIC NOT NULL CHECK (grams > 0),
    CHECK (food_id IS NOT NULL OR recipe_version_id IS NOT NULL)
);
CREATE INDEX idx_saved_meal_item_meal ON nutri_bot.saved_meal_item (saved_meal_id);

-- Entries logged together (one confirmation, one Undo) share a batch id.
CREATE SEQUENCE nutri_bot.diary_batch_seq;

-- Diary entries snapshot kcal and macros at logging time: later edits of foods/recipes never change them.
-- A quick add (kcal without a food) has no food_id and grams NULL, source 'user'.
CREATE TABLE nutri_bot.diary_entry (
    id                BIGSERIAL PRIMARY KEY,
    user_id           BIGINT      NOT NULL,
    -- The user's local date (time zone of the profile) at logging time, or the day copied to.
    local_date        DATE        NOT NULL,
    meal              VARCHAR(16) NOT NULL CHECK (meal IN ('breakfast', 'lunch', 'dinner', 'snack')),
    food_id           BIGINT REFERENCES nutri_bot.food (id) ON DELETE SET NULL,
    -- FK to the recipe version table is added by prompt 04.
    recipe_version_id BIGINT,
    saved_meal_id     BIGINT REFERENCES nutri_bot.saved_meal (id) ON DELETE SET NULL,
    description       TEXT        NOT NULL,
    grams             NUMERIC CHECK (grams IS NULL OR grams > 0),
    kcal              NUMERIC,
    protein           NUMERIC,
    fat               NUMERIC,
    carbs             NUMERIC,
    source            VARCHAR(32) NOT NULL
        CHECK (source IN ('fdc_foundation', 'fdc_sr_legacy', 'fdc_fndds', 'fdc_branded', 'off', 'user',
                          'label_ocr', 'ai_estimate')),
    batch_id          BIGINT      NOT NULL,
    created_at        TIMESTAMPTZ NOT NULL DEFAULT now(),
    -- Soft delete (Undo, delete from /today).
    deleted_at        TIMESTAMPTZ
);
CREATE INDEX idx_diary_entry_day ON nutri_bot.diary_entry (user_id, local_date) WHERE deleted_at IS NULL;
CREATE INDEX idx_diary_entry_recent ON nutri_bot.diary_entry (user_id, created_at DESC) WHERE deleted_at IS NULL;
CREATE INDEX idx_diary_entry_batch ON nutri_bot.diary_entry (batch_id);

-- What a user picked for a typed food name ("oatmeal" → food 123): next time the same text logs that
-- food directly (draft card without the result list).
CREATE TABLE nutri_bot.food_choice (
    user_id BIGINT      NOT NULL,
    query   TEXT        NOT NULL,
    food_id BIGINT      NOT NULL REFERENCES nutri_bot.food (id) ON DELETE CASCADE,
    used_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (user_id, query)
);

-- Context of the user's dialog in progress: the last typed food query and amount (used when a result
-- button is chosen) and the meal being saved under a name.
CREATE TABLE nutri_bot.diary_pending (
    user_id     BIGINT PRIMARY KEY,
    log_query   TEXT,
    log_amount  NUMERIC,
    log_unit    VARCHAR(8),
    save_date   DATE,
    save_meal   VARCHAR(16),
    updated_at  TIMESTAMPTZ NOT NULL DEFAULT now()
);
