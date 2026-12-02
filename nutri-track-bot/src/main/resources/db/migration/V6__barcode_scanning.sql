-- Prompt 05: barcode scanning from a photo, loggable Open Food Facts products, products added from the label.
-- user_id columns hold the Telegram user id (no FK to nutri_bot.users, see V4).

-- Package size (whole package logging), in the food's basis unit (g, or ml when basis_unit = 'ml').
-- FDC: parsed from branded_food.package_weight; user products: not asked (NULL).
ALTER TABLE nutri_bot.branded_serving ADD COLUMN package_size NUMERIC CHECK (package_size IS NULL OR package_size > 0);
ALTER TABLE nutri_bot.stg_fdc_food ADD COLUMN package_size NUMERIC;

-- OFF product_quantity (g or ml), for "whole package".
ALTER TABLE nutri_bot.off_product ADD COLUMN package_quantity NUMERIC CHECK (package_quantity IS NULL OR package_quantity > 0);

-- Diary entries and saved-meal items can point at an Open Food Facts product. OFF data stays in
-- off_product (ODbL, never copied into food); the entry keeps its own snapshot as always. No FK: a
-- dump re-import may drop and re-add a product, and an entry must survive that (repeat then falls back
-- to the entry's snapshot).
-- servings: the amount was logged as label servings (values = per-serving label values × servings);
-- a repeat logs the same number of servings again.
ALTER TABLE nutri_bot.diary_entry ADD COLUMN off_code VARCHAR(14);
ALTER TABLE nutri_bot.diary_entry ADD COLUMN servings NUMERIC CHECK (servings IS NULL OR servings > 0);
CREATE INDEX idx_diary_entry_off ON nutri_bot.diary_entry (off_code) WHERE off_code IS NOT NULL;

ALTER TABLE nutri_bot.saved_meal_item ADD COLUMN off_code VARCHAR(14);
ALTER TABLE nutri_bot.saved_meal_item ADD COLUMN servings NUMERIC CHECK (servings IS NULL OR servings > 0);
ALTER TABLE nutri_bot.saved_meal_item DROP CONSTRAINT saved_meal_item_check;
ALTER TABLE nutri_bot.saved_meal_item
    ADD CONSTRAINT saved_meal_item_item_check
        CHECK (food_id IS NOT NULL OR recipe_version_id IS NOT NULL OR off_code IS NOT NULL);

-- A product a user added from its label (food.source = 'user'), linked to the barcode for that user only.
-- user_confirmed: the label numbers failed the Atwater check and the user saved them anyway.
CREATE TABLE nutri_bot.food_barcode_user (
    user_id        BIGINT      NOT NULL,
    gtin           VARCHAR(14) NOT NULL,
    food_id        BIGINT      NOT NULL REFERENCES nutri_bot.food (id) ON DELETE CASCADE,
    user_confirmed BOOLEAN     NOT NULL DEFAULT false,
    created_at     TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (user_id, gtin)
);
CREATE INDEX idx_food_barcode_user_food ON nutri_bot.food_barcode_user (food_id);

-- Dialog context of "add a product from the label" and of "enter grams/oz" on a scanned product.
CREATE TABLE nutri_bot.barcode_pending (
    user_id      BIGINT PRIMARY KEY,
    gtin         VARCHAR(14),
    -- Product whose amount is being typed: a food id or 'o<code>' (Open Food Facts).
    product_ref  VARCHAR(20),
    name         TEXT,
    serving_size NUMERIC,
    -- 'g' or 'ml' (oz and fl oz are converted when typed)
    serving_unit VARCHAR(2),
    -- the serving as typed ("1/4 cup (40g)")
    serving_text TEXT,
    -- 'serving' (US label, default) or '100' (values per 100 g/ml)
    basis        VARCHAR(8),
    kcal         NUMERIC,
    protein      NUMERIC,
    fat          NUMERIC,
    carbs        NUMERIC,
    updated_at   TIMESTAMPTZ NOT NULL DEFAULT now()
);
