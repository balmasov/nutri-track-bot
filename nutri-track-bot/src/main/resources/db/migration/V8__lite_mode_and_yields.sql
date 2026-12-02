-- Prompt 07: lite mode and raw <-> cooked conversion of single foods.

-- energy_dense was a generated column (kcal >= 400, never read). Lite mode needs a configurable threshold, so it
-- becomes a plain flag: computed here with the Flyway placeholder energy_dense_kcal (LITE_ENERGY_DENSE_KCAL,
-- default 250 kcal per 100 g/ml), set by the FDC importer for every new or updated row and recomputed for all
-- foods at the end of each import (so a changed threshold takes effect with the next import), and set when a
-- user product is added from its label. Foods without a kcal value are not energy-dense.
ALTER TABLE nutri_bot.food DROP COLUMN energy_dense;
ALTER TABLE nutri_bot.food ADD COLUMN energy_dense BOOLEAN NOT NULL DEFAULT FALSE;
UPDATE nutri_bot.food SET energy_dense = TRUE WHERE kcal_100g >= ${energy_dense_kcal};

-- The lite-mode offer is shown at most once: lite_offered_at is set when it is shown (or when the user switches
-- the mode in /settings, so someone who knows lite mode is never offered it); lite_offer_answer keeps the answer.
ALTER TABLE nutri_bot.user_profile
    ADD COLUMN lite_offered_at   TIMESTAMPTZ,
    ADD COLUMN lite_offer_answer VARCHAR(16) CHECK (lite_offer_answer IN ('accepted', 'dismissed'));

-- user_yield holds two kinds of factors (cooked weight / raw weight of one food):
--   measured: learned from a ready single-ingredient recipe (recipe_version_id set), prompt 04;
--   manual:   typed by the user ("my rice x2.8"), no recipe.
-- Conversions use the median of the last 3 measured factors, else the latest manual one, else the reference.
ALTER TABLE nutri_bot.user_yield
    ADD COLUMN source VARCHAR(16) NOT NULL DEFAULT 'measured' CHECK (source IN ('measured', 'manual'));
ALTER TABLE nutri_bot.user_yield
    ADD CONSTRAINT chk_user_yield_manual_without_recipe CHECK (source = 'measured' OR recipe_version_id IS NULL);

-- Dialog context of "Set my factor": the food whose factor the user is typing.
CREATE TABLE nutri_bot.yield_pending (
    user_id    BIGINT PRIMARY KEY,
    food_id    BIGINT      NOT NULL REFERENCES nutri_bot.food (id) ON DELETE CASCADE,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
