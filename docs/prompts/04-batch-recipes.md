# Prompt 04 — Batch recipes on top of raw→cooked (the differentiator)

> Prerequisites: prompts 01–03 merged. Read `docs/prompts/00-conventions.md` first.

## Goal
Upgrade the bot's original feature (raw weight → cooked weight of a dish) into full multi-ingredient batch recipes with calories and macros. A user cooks a pot of food once, and then logs portions from it all week — by cooked grams, by raw-equivalent grams, or as a fraction of the pot — without doing any arithmetic.

## Why
Mainstream apps make home cooks re-weigh the dish and divide by hand; editing a recipe often silently rewrites past logs. No mainstream app stores a raw-to-cooked ratio per dish. This is the product's moat.

## Requirements

### 1. Data model (Flyway)
- `recipe(id, user_id, name, created_at, archived_at NULL)`
- `recipe_version(id, recipe_id, version_no, raw_total_g, cooked_weight_g NULL, cookware_id NULL, gross_weight_g NULL, kcal_total, protein_total, fat_total, carbs_total, kcal_100g_cooked, protein_100g_cooked, fat_100g_cooked, carbs_100g_cooked, status [draft|cooking|ready], created_at)`
- `recipe_ingredient(id, recipe_version_id, food_id, raw_grams, note)` — `food_id` refers to the prompt-02 `food` table (raw/dry state preferred).
- `cookware(id, user_id, name, tare_g)` — pots/pans the user owns.
- Add the FK `diary_entry.recipe_version_id → recipe_version.id` (column created in prompt 03).
- Versions are immutable once `ready`. Editing ingredients or cooking again creates a new version.

### 2. Calculations (pure, unit-tested service)
- Totals = Σ ingredient raw grams × ingredient values per 100 g.
- Cooked weight = gross weight − cookware tare (if a cookware item is chosen), or entered directly.
- Per 100 g cooked = totals ÷ cooked weight × 100.
- Raw-equivalent: logging `R` grams "as raw" = `R / raw_total_g` of the pot = `R × cooked_weight_g / raw_total_g` cooked grams (this is the original bot's formula; keep its answer visible: "you need X g of cooked food").
- Fraction: logging `1/4` of the pot = 25% of totals.
- Assume ~100% retention of energy and macros during cooking (water loss/gain only). Show a one-line note on the recipe card that added oil must be listed as an ingredient.
- Round only for display; keep full precision in storage.

### 3. Telegram flows
- **New recipe**: name → add ingredients one by one (reuse prompt-03 parser and `FoodSearchService`; "raw or dry?" defaulting to raw state) → "Done" → choose cookware (or "no pot / I'll enter net weight") → enter gross or net cooked weight → recipe card.
- **Recipe card**: kcal and macros per 100 g cooked; total yield; buttons: **Log portion** (cooked g / raw-equivalent g / fraction ¼ ⅓ ½ 1), **Cook again**, **Edit**, **Archive**.
- **Cook again**: clones the last version's ingredients; the user only adjusts amounts if needed and enters the new cooked weight. Repeat cooking should take ≤ 3 interactions.
- **Cookware**: `/cookware` to add a pot with its empty weight; remembered for next time.
- Recipes appear in **Recent**, **Frequent** and in search results ranked first for their owner (plug into prompt-02 search and prompt-03 recent/frequent).
- Diary entries from recipes snapshot values from the specific `recipe_version`.

### 4. Learned yield per ingredient (feeds prompt 07)
- When a single-ingredient recipe is marked ready (e.g. only buckwheat + water), record the measured yield `cooked/raw` into a `user_yield(user_id, food_id, method NULL, factor, measured_at)` table. Prompt 07 will use it.

### 5. Migrate existing data
- Each existing row in the legacy `nutri_bot.foods` table (name, raw_weight, cooked_weight) becomes a `recipe` with one `recipe_version` in status `ready`, `raw_total_g = raw_weight`, `cooked_weight_g = cooked_weight`, and **no ingredients**, flagged `weight_only = true`.
  - Weight-only recipes keep working with the original raw→cooked gram answer, and show "Add ingredients to get calories" on the card.
- Retire the old Cooking/Eating step services and `FoodState` once the new flows cover them; keep `/cancel` behavior. Remove legacy steps from `UserStep` only after a Flyway data migration maps any user currently in a legacy step back to the idle step.

## Tests
- Unit: all formulas above, including tare subtraction, fraction logging, raw-equivalent logging, and versioning (editing creates a new version, old diary entries unchanged).
- Integration: create recipe → cook → log three ways → cook again → historic entries unchanged; legacy data migration.

## Acceptance criteria
- A user can create "Buckwheat with chicken" from 3 ingredients, weigh the pot, and log 250 g cooked with correct kcal/macros.
- "Cook again" with a new cooked weight produces a new version; last week's diary entries keep their old values.
- Logging "70 g raw" of a recipe gives the same result as the original bot's formula, now with calories.
- Legacy dishes are preserved and usable.
