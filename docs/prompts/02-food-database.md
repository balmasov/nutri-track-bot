# Prompt 02 — Food database (USDA FoodData Central + Open Food Facts fallback)

> Prerequisite: prompt 01 is merged. Read `docs/prompts/00-conventions.md` first.

## Goal
Give the bot a local, reliable, searchable food database of **US foods** with kcal, protein, fat and carbs per 100 g, raw/cooked awareness, portion sizes and barcode lookup. Data is imported in bulk into PostgreSQL; **no runtime dependency on third-party APIs** for normal lookups.

## Decisions (already made — do not revisit)
| Purpose | Source | Notes |
|---|---|---|
| Generic foods (raw and cooked) | **USDA FDC SR Legacy** (~7.8k foods, frozen 2018) + **FNDDS 2021–2023** (~5.4k foods, 100% complete profiles, ~22k portion weights) | Base layer. CC0 / public domain. |
| Precision override | **USDA FDC Foundation Foods** | Lab-analyzed but few foods and incomplete profiles; use its values only where its macros are complete, otherwise keep SR/FNDDS values. |
| Packaged products by barcode | **USDA FDC Branded Foods** (450k+ GTINs, monthly) | Manufacturer label data. |
| Barcode fallback | **Open Food Facts** (ODbL) | Lower confidence. Keep in a separate schema/table; show attribution. |
| Not allowed as a stored base | Nutritionix, FatSecret, Edamam | Their terms forbid building a permanent copy. Do not integrate them in this prompt. |
| Optional paid upgrade (not now) | NCCDB (Univ. of Minnesota) | Leave an extension point only. |

## Requirements

### 1. Import pipeline
- A Spring Boot command (`--import-fdc=<path-or-url>`, or a separate `ImportApplication` profile) that downloads or reads the FDC bulk CSV zips (download page: https://fdc.nal.usda.gov/download-datasets) for Foundation, SR Legacy, FNDDS and Branded, and loads them into staging tables, then upserts into the app tables. It must be idempotent and re-runnable (monthly Branded refresh).
- Before writing the loader, **open the FDC "Download & API Field Descriptions" document** and verify every column and code used below (nutrient ids, `food_nutrient_derivation`, branded fields). Record the verified mapping in `docs/data/fdc-mapping.md`.
- Nutrient ids to map (verify): energy kcal `1008`, Atwater general `2047`, Atwater specific `2048`; protein `1003`; total fat `1004`; carbohydrate by difference `1005`; fiber `1079`; total sugars `2000`; sodium `1093`.
- **Energy normalization:** produce one `kcal_100g` column. Prefer `1008`; if absent (typical for Foundation), use `2048`, then `2047`. Store which one was used.
- **Branded specifics:**
  - Deduplicate by normalized GTIN (strip leading zeros, keep EAN-13/UPC-A equivalence: a UPC-A `012345678905` equals EAN-13 `0012345678905`). Keep the record with the latest `modified_date` / `available_date`; drop discontinued duplicates.
  - Keep the label serving (`serving_size`, `serving_size_unit`, `household_serving_fulltext`) and per-serving label values in addition to per-100 g values. Label rounding (calories to 5/10 kcal, macros <0.5 g shown as 0) inflates errors when scaled to 100 g; when a user logs "1 serving", compute from the per-serving values.
- Keep FDC's `food_portion` data (gram weight + description, e.g. "1 cup", "1 large") for portion buttons.
- Run the import in Docker Compose as a one-off service (`docker compose run --rm importer`), not on every app start. Document it in the README.

### 2. Open Food Facts fallback
- Nightly job (configurable, off by default in dev) that downloads the OFF dump (Parquet or JSONL; see https://world.openfoodfacts.org/data) and loads only products with a barcode and energy present, filtered to `countries_tags` containing `en:united-states` **plus** any barcode already requested by our users.
- Store in a separate table `off_product` with `last_modified_t`; never merge OFF rows into the FDC-derived tables (ODbL share-alike). Show "Data: Open Food Facts (ODbL)" wherever an OFF value is displayed.
- Respect OFF etiquette: custom `User-Agent` (generic app name, no personal data), no live API calls in the hot path. A live single-product API call is allowed only as a last resort for a barcode not in the dump, max 10/min, cached.

### 3. Data model (Flyway)
Suggested shape — adjust names if needed, keep the semantics:
- `food(id, source, source_ref, fdc_data_type, name_en, brand, state, kcal_100g, protein_100g, fat_100g, carbs_100g, fiber_100g, sugars_100g, sodium_mg_100g, energy_nutrient_id, confidence, is_generic, energy_dense, updated_at)`
  - `state`: `raw | dry | cooked | as_sold | prepared | unknown` — derive from FDC descriptions ("raw", "cooked", "boiled", "dry", "uncooked", etc.) with a tested parser; unknown when unclear.
  - `confidence`: ordered tiers `foundation > sr_legacy = fndds > branded > off > user`.
- `food_nutrient_source(food_id, nutrient, value, derivation_code, source_nutrient_id)` for provenance of key nutrients (at least energy and macros).
- `food_portion(id, food_id, description, gram_weight, is_default)`.
- `food_barcode(gtin, food_id)` — normalized GTIN, unique.
- `branded_serving(food_id, serving_size, serving_unit, household_text, kcal, protein, fat, carbs)`.
- `food_alias(food_id, lang, alias)` — search synonyms; see section 5.
- `raw_cooked_pair(raw_food_id, cooked_food_id, method, yield_factor, source)` — see section 6.
- Indexes: `pg_trgm` GIN on names/aliases, full-text (`english` and `russian` configs) on aliases.

### 4. Search service
- `FoodSearchService.search(userId, query, lang, limit)`:
  1. the user's own recent/frequent foods and recipes (tables arrive in prompts 03/04 — design the interface so they plug in later),
  2. generic FDC foods ranked by text match, then confidence tier, then shorter/simpler description ("Rice, white, cooked" beats "Rice, white, long-grain, regular, enriched, cooked, with salt"),
  3. branded foods only when the query contains a brand word or when the user explicitly asks for packaged products.
- Collapse near-duplicates between SR Legacy and FNDDS (same normalized name and kcal within 3%) and prefer the higher-confidence one.
- Lookup by barcode: `food_barcode` → `off_product` → (last resort) live OFF call → "not found".

### 5. Russian-language search
FDC names are English only. Add a synonym layer:
- Seed `food_alias` with Russian names for the ~1,500 most common generic foods (grains, dairy, meat, fish, vegetables, fruits, eggs, oils, bread, common prepared dishes).
- Produce the seed as a reviewed CSV committed to `src/main/resources/db/seed/food_alias_ru.csv`. You may generate the first draft offline with any tool, but the committed file is plain data loaded by Flyway/import — no AI at runtime. Mark it for human review in the PR description.
- Make sure CIS staples present in USDA are findable in Russian: гречка (buckwheat groats), творог (cottage cheese / farmer cheese), кефир (kefir), сметана (sour cream), пельмени (dumplings), овсянка (oats), etc.

### 6. Raw ↔ cooked reference data
- Build `raw_cooked_pair` from SR Legacy / FNDDS pairs (same base food with "raw"/"dry" and "cooked/boiled/roasted" variants) and compute a reference yield where both weights are derivable; otherwise store the pair without a yield.
- Import the USDA Cooking Yields table (meat and poultry) if available as CSV; skip with a TODO if not reachable.
- Expose `RawCookedService.convert(foodId, grams, fromState, toState)` returning grams + kcal/macros and the source of the factor. Formula: cooked value per 100 g = raw value per 100 g ÷ yield, where yield = cooked weight ÷ raw weight (assume ~100% retention for energy and macros; do not model fat drip/oil uptake here).
- This prompt only builds the service; prompts 04 and 07 use it.

### 7. Telegram UX (minimal, to prove the data works)
- `/food <query>` — shows top 8 results as inline buttons with kcal/100 g and a state tag ("cooked", "raw", "packaged"); tapping shows the full card: kcal, protein, fat, carbs per 100 g and per default portion, source and confidence.
- Sending a bare number sequence of 8, 12 or 13 digits looks it up as a barcode.
- No diary yet (prompt 03).

### 8. Migration of existing data
- The existing `nutri_bot.foods` table (user dishes with raw/cooked weights) stays untouched in this prompt; prompt 04 migrates it into recipes.

## Tests
- Unit: energy normalization, state parser, GTIN normalization, near-duplicate collapse, `RawCookedService` math.
- Integration (Testcontainers): import a small fixture subset of each FDC data type (commit trimmed CSV fixtures), then search "rice cooked", "гречка", and a barcode.

## Acceptance criteria
- Full FDC import completes from a clean DB via `docker compose run --rm importer` and is re-runnable.
- `/food chicken breast` and `/food куриная грудка` both return sensible generic results with raw and cooked variants.
- A US barcode present in Branded returns the product with per-serving and per-100 g values.
- `docs/data/fdc-mapping.md` documents verified field/nutrient mappings and known caveats (label rounding, Foundation incompleteness, OFF confidence, ODbL attribution).
