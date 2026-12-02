-- Prompt 04: multi-ingredient batch recipes on top of raw → cooked weights.
-- user_id columns hold the Telegram user id (no FK to nutri_bot.users, see V4).

-- Pots and pans the user weighs cooked food in; tare = empty weight.
CREATE TABLE nutri_bot.cookware (
    id         BIGSERIAL PRIMARY KEY,
    user_id    BIGINT      NOT NULL,
    name       TEXT        NOT NULL,
    tare_g     NUMERIC     NOT NULL CHECK (tare_g >= 0),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX idx_cookware_user ON nutri_bot.cookware (user_id);

CREATE TABLE nutri_bot.recipe (
    id             BIGSERIAL PRIMARY KEY,
    user_id        BIGINT      NOT NULL,
    name           TEXT        NOT NULL,
    created_at     TIMESTAMPTZ NOT NULL DEFAULT now(),
    archived_at    TIMESTAMPTZ,
    -- The legacy nutri_bot.foods row this recipe was migrated from (traceability only).
    legacy_food_id BIGINT
);
CREATE INDEX idx_recipe_user ON nutri_bot.recipe (user_id) WHERE archived_at IS NULL;

-- One cooking of a recipe. draft: ingredients being entered; cooking: waiting for the cooked weight;
-- ready: weighed, values computed. A ready version never changes (trigger below); editing or cooking
-- again creates a new version, so diary entries pointing at an old version keep their meaning.
-- weight_only: raw and cooked weight without ingredients (migrated "Preparing" dishes): the
-- raw → cooked gram answer works, the nutrient columns stay NULL.
CREATE TABLE nutri_bot.recipe_version (
    id                  BIGSERIAL PRIMARY KEY,
    recipe_id           BIGINT      NOT NULL REFERENCES nutri_bot.recipe (id) ON DELETE CASCADE,
    version_no          INT         NOT NULL,
    -- Sum of the ingredients' weights as weighed (zero-calorie ingredients such as water excluded).
    raw_total_g         NUMERIC CHECK (raw_total_g IS NULL OR raw_total_g > 0),
    cooked_weight_g     NUMERIC CHECK (cooked_weight_g IS NULL OR cooked_weight_g > 0),
    cookware_id         BIGINT REFERENCES nutri_bot.cookware (id) ON DELETE SET NULL,
    gross_weight_g      NUMERIC CHECK (gross_weight_g IS NULL OR gross_weight_g > 0),
    -- Tare used for gross → net (the cookware may change or be deleted later).
    tare_g              NUMERIC,
    kcal_total          NUMERIC,
    protein_total       NUMERIC,
    fat_total           NUMERIC,
    carbs_total         NUMERIC,
    kcal_100g_cooked    NUMERIC,
    protein_100g_cooked NUMERIC,
    fat_100g_cooked     NUMERIC,
    carbs_100g_cooked   NUMERIC,
    weight_only         BOOLEAN     NOT NULL DEFAULT false,
    status              VARCHAR(8)  NOT NULL CHECK (status IN ('draft', 'cooking', 'ready')),
    created_at          TIMESTAMPTZ NOT NULL DEFAULT now(),
    ready_at            TIMESTAMPTZ,
    UNIQUE (recipe_id, version_no),
    CHECK (status <> 'ready' OR (raw_total_g IS NOT NULL AND cooked_weight_g IS NOT NULL))
);
CREATE INDEX idx_recipe_version_ready ON nutri_bot.recipe_version (recipe_id, version_no DESC) WHERE status = 'ready';

-- raw_grams: the amount as weighed, in the state of the food (raw/dry preferred).
CREATE TABLE nutri_bot.recipe_ingredient (
    id                BIGSERIAL PRIMARY KEY,
    recipe_version_id BIGINT  NOT NULL REFERENCES nutri_bot.recipe_version (id) ON DELETE CASCADE,
    food_id           BIGINT  NOT NULL REFERENCES nutri_bot.food (id),
    raw_grams         NUMERIC NOT NULL CHECK (raw_grams > 0),
    note              TEXT
);
CREATE INDEX idx_recipe_ingredient_version ON nutri_bot.recipe_ingredient (recipe_version_id);

CREATE FUNCTION nutri_bot.recipe_version_immutable() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF OLD.status = 'ready' THEN
        RAISE EXCEPTION 'recipe_version % is ready and cannot be changed', OLD.id;
    END IF;
    RETURN NEW;
END $$;
CREATE TRIGGER trg_recipe_version_immutable BEFORE UPDATE ON nutri_bot.recipe_version
    FOR EACH ROW EXECUTE FUNCTION nutri_bot.recipe_version_immutable();

CREATE FUNCTION nutri_bot.recipe_ingredient_immutable() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE
    version_id BIGINT := CASE WHEN TG_OP = 'DELETE' THEN OLD.recipe_version_id ELSE NEW.recipe_version_id END;
BEGIN
    IF EXISTS (SELECT 1 FROM nutri_bot.recipe_version WHERE id = version_id AND status = 'ready') THEN
        RAISE EXCEPTION 'ingredients of ready recipe_version % cannot be changed', version_id;
    END IF;
    RETURN CASE WHEN TG_OP = 'DELETE' THEN OLD ELSE NEW END;
END $$;
CREATE TRIGGER trg_recipe_ingredient_immutable BEFORE INSERT OR UPDATE OR DELETE ON nutri_bot.recipe_ingredient
    FOR EACH ROW EXECUTE FUNCTION nutri_bot.recipe_ingredient_immutable();

-- Measured yield (cooked / raw) of one food, from single-ingredient recipes; used by prompt 07.
CREATE TABLE nutri_bot.user_yield (
    id                BIGSERIAL PRIMARY KEY,
    user_id           BIGINT      NOT NULL,
    food_id           BIGINT      NOT NULL REFERENCES nutri_bot.food (id) ON DELETE CASCADE,
    method            TEXT,
    factor            NUMERIC     NOT NULL CHECK (factor > 0),
    measured_at       TIMESTAMPTZ NOT NULL DEFAULT now(),
    recipe_version_id BIGINT REFERENCES nutri_bot.recipe_version (id) ON DELETE SET NULL
);
CREATE INDEX idx_user_yield_user_food ON nutri_bot.user_yield (user_id, food_id, measured_at DESC);

-- Dialog context of the recipe flows (like diary_pending): the version being built, the chosen pot,
-- what a typed portion means, whether a new pot was started from the recipe flow.
CREATE TABLE nutri_bot.recipe_pending (
    user_id           BIGINT PRIMARY KEY,
    recipe_version_id BIGINT REFERENCES nutri_bot.recipe_version (id) ON DELETE SET NULL,
    cookware_id       BIGINT REFERENCES nutri_bot.cookware (id) ON DELETE SET NULL,
    portion_recipe_id BIGINT REFERENCES nutri_bot.recipe (id) ON DELETE SET NULL,
    portion_mode      VARCHAR(8),
    updated_at        TIMESTAMPTZ NOT NULL DEFAULT now()
);

-- The FKs prompt 03 left for this prompt.
ALTER TABLE nutri_bot.diary_entry
    ADD CONSTRAINT fk_diary_entry_recipe_version
        FOREIGN KEY (recipe_version_id) REFERENCES nutri_bot.recipe_version (id) ON DELETE SET NULL;
ALTER TABLE nutri_bot.saved_meal_item
    ADD CONSTRAINT fk_saved_meal_item_recipe_version
        FOREIGN KEY (recipe_version_id) REFERENCES nutri_bot.recipe_version (id) ON DELETE CASCADE;
CREATE INDEX idx_diary_entry_recipe_version ON nutri_bot.diary_entry (recipe_version_id)
    WHERE recipe_version_id IS NOT NULL;

-- Legacy "Preparing" dishes (nutri_bot.foods: name, raw_weight, cooked_weight) become weight-only
-- recipes with one ready version. Unfinished rows (no cooked weight yet) are not migrated; the table
-- itself is kept untouched.
WITH legacy AS (
    SELECT id, user_id, name, raw_weight, cooked_weight
    FROM nutri_bot.foods
    WHERE user_id IS NOT NULL AND raw_weight > 0 AND cooked_weight > 0
), recipes AS (
    INSERT INTO nutri_bot.recipe (user_id, name, legacy_food_id)
    SELECT user_id, coalesce(nullif(btrim(name), ''), 'dish ' || id), id FROM legacy ORDER BY id
    RETURNING id, legacy_food_id
)
INSERT INTO nutri_bot.recipe_version (recipe_id, version_no, raw_total_g, cooked_weight_g, weight_only, status,
                                      ready_at)
SELECT r.id, 1, l.raw_weight, l.cooked_weight, true, 'ready', now()
FROM recipes r JOIN legacy l ON l.id = r.legacy_food_id;

-- The Preparing/Eating/delete steps are gone: users in the middle of one go back to the main menu.
UPDATE nutri_bot.users SET step = 'STEEPLES'
WHERE upper(step) IN ('COOKING', 'RAW_FOOD_WEIGHING', 'COOKED_FOOD_WEIGHING', 'COOKING_CALCULATION', 'EATING',
                      'EATING_NAMING', 'EATING_CALCULATION', 'DELETION');
