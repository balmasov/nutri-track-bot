# USDA FoodData Central (FDC) and Open Food Facts mapping

How the importer (`--import-fdc`, `--import-off`; code in `nutri-track-bot/src/main/java/com/nutritrack/bot/food/`)
maps the source files to the `nutri_bot.food*` tables, and what to keep in mind when reading the numbers.

## Verification

Checked on 2026-12-02 against:

- FDC "Download & API Field Descriptions" (`/docs/Download_Field_Descriptions_Oct2020.pdf` on the download page,
  and the `Download API Field Descriptions.xlsx` shipped inside each zip);
- the real CSV headers and `nutrient.csv` of these releases, which were also imported end to end into
  PostgreSQL 16:

| Release (zip) | Data type | `food.csv` rows of that type | Imported | Skipped |
|---|---|---|---|---|
| `FoodData_Central_sr_legacy_food_csv_2018-04.zip` | `sr_legacy_food` | 7,793 | 7,793 | 0 |
| `FoodData_Central_survey_food_csv_2024-10-31.zip` (FNDDS 2021–2023) | `survey_fndds_food` | 5,432 | 5,431 | 1 (no nutrient rows) |
| `FoodData_Central_foundation_food_csv_2026-10-29.zip` | `foundation_food` | 498 | 429 | 69 (no energy or incomplete macros) |
| `FoodData_Central_branded_food_csv_2026-10-29.zip` | `branded_food` | 2,010,212 (2,010,195 with a numeric GTIN) → 443,279 GTINs after deduplication | 432,856 | 10,423 (no energy, or implausible values) |

Trimmed copies of real rows of each release are the test fixtures in
`nutri-track-bot/src/test/resources/fdc/` (`FoodDatabaseIT`).

## Files and columns used

| File | Columns | Used for |
|---|---|---|
| `food.csv` | `fdc_id`, `data_type`, `description` | one `food` row per food of the dataset's data type (`food.source_ref = fdc_id`, `fdc_data_type`, `name_en`); other data types in the same file (e.g. Foundation `sub_sample_food`, `market_acquisition`) are ignored |
| `food_nutrient.csv` | `fdc_id`, `nutrient_id`, `amount` (per 100 g), `derivation_id` | nutrient values (only the nutrients below) and provenance |
| `nutrient.csv` | `id`, `nutrient_nbr` | maps `food_nutrient.nutrient_id` to the nutrient (see FNDDS caveat) |
| `food_nutrient_derivation.csv` (SR Legacy zip only) | `id`, `code`, `description` | `fdc_nutrient_derivation`; derivation ids are global, so the codes also resolve Foundation/Branded rows once SR Legacy was imported |
| `food_portion.csv` + `measure_unit.csv` | `amount`, `measure_unit_id` → `measure_unit.name`, `portion_description`, `modifier`, `gram_weight`, `seq_num` | `food_portion` (see below) |
| `sr_legacy_food.csv`, `foundation_food.csv` | `fdc_id`, `NDB_number` | `food.ndb_number`; a Foundation food supersedes the SR Legacy food with the same NDB number |
| `branded_food.csv` | `brand_owner`, `brand_name`, `gtin_upc`, `serving_size`, `serving_size_unit`, `household_serving_fulltext`, `package_weight`, `modified_date`, `available_date`, `discontinued_date` | `food.brand`, `food_barcode`, `branded_serving` (incl. `package_size`), GTIN deduplication |
| `survey_fndds_food.csv` | — | only marks the archive as FNDDS |

## Nutrients

All ids are `nutrient.id`; names/units as in `nutrient.csv` of all four releases (identical except "Sugars, Total"
in SR Legacy vs "Total Sugars" elsewhere).

| Key (`food_nutrient_source.nutrient`) | `food` column | Nutrient id | `nutrient_nbr` | Name | Unit |
|---|---|---|---|---|---|
| energy | `kcal_100g` | **1008** | 208 | Energy | KCAL |
| energy | `kcal_100g` | **2048** | 958 | Energy (Atwater Specific Factors) | KCAL |
| energy | `kcal_100g` | **2047** | 957 | Energy (Atwater General Factors) | KCAL |
| protein | `protein_100g` | 1003 | 203 | Protein | G |
| fat | `fat_100g` | 1004 | 204 | Total lipid (fat) | G |
| carbs | `carbs_100g` | 1005 | 205 | Carbohydrate, by difference | G |
| fiber | `fiber_100g` | 1079 | 291 | Fiber, total dietary | G |
| sugars | `sugars_100g` | 2000 | 269 | Sugars, Total / Total Sugars | G |
| sodium | `sodium_mg_100g` | 1093 | 307 | Sodium, Na | MG |
| water | `water_100g` | 1051 | 255 | Water | G (used for raw/cooked yields) |

**Energy normalization** (`EnergyNormalizer`): `kcal_100g` = 1008 if present, else 2048, else 2047;
`food.energy_nutrient_id` records which one. Observed: SR Legacy and FNDDS always have 1008; of the 429 imported
Foundation foods 135 use 1008, 215 use 2048 and 79 use 2047. kJ (1062) is not used.

Missing values stay `NULL`; a reported `0` stays `0`.

**Negative values are stored as they are.** FDC computes "carbohydrate, by difference" (1005) as
100 − water − protein − fat − ash; with measurement error the result can be slightly below 0. Example (Foundation):
"Chicken, breast, meat and skin, raw" has carbohydrate −0.43 g per 100 g. The importer keeps the number (data
rules: never invent or correct values), so do `food_nutrient_source`, the app API and the packs
(`docs/api/README.md`). Whatever displays a value shows anything below 0 as 0: the bot's weekly chart, the Mini App
(`frontend/src/app.ts`) and the mobile app. Diary snapshots keep the stored number.

`food_nutrient_source` keeps, per food, the chosen energy row and the other keys above with the FDC
`nutrient_id`, `derivation_id` and the derivation code (e.g. `A` analytical, `NC` calculated, `LCCS`
"calculated from value per serving size measure").

## Data types

- **SR Legacy** (frozen 2018) and **FNDDS 2021–2023**: base layer, confidence tier 4.
- **Foundation**: tier 5, used only when energy, protein, fat and carbohydrate (1005) are all present
  (429 of 498); otherwise skipped so the SR Legacy/FNDDS values stay in use. A Foundation food sets
  `superseded_by` on the SR Legacy food with the same `NDB_number` (197 SR foods), which then no longer
  appears in search but keeps its data.
- **Branded**: tier 3, `state = as_sold`, never in generic search (only for brand words / "packaged").

`food.confidence`: foundation 5 > sr_legacy = fndds 4 > branded 3 > off 2 > user 1.

## Preparation state

`FoodStateParser` derives `food.state` from the description: a cooking method ("boiled", "roasted",
"fried", "cooked", …) → `cooked` (FNDDS "…, from raw" means cooked from raw; "NS as to cooking method" is
cooked); "unprepared" → `as_sold`; "prepared" → `prepared`; "raw"/"uncooked" → `raw`; "dry" → `dry`
("Buckwheat groats, roasted, dry" is `dry`, "dry roasted" nuts are cooked); otherwise `unknown`
(most FNDDS foods, e.g. "Kefir", "Milk, whole").

## Portions

- FNDDS: `portion_description` ("1 cup"); `modifier` is a numeric portion code and ignored.
- SR Legacy: `amount` + `modifier` ("1" + "cup, chopped") — `measure_unit_id` is 9999 "undetermined".
- Foundation: `amount` + `measure_unit.name` + `modifier` ("1 cup drained").
- Default portion: the first by `seq_num`, preferring anything over FNDDS "Quantity not specified".
- Branded: one portion from the label serving when `serving_size` is in g, the default. A serving in ml gets no
  portion (a portion is a weight; the weight of a volume is unknown): it stays a label serving in `branded_serving`
  (V10 removed the ml portions written before).

Rows with no gram weight or with nothing but a number are dropped. Foundation unit 1010 "paired cooked w"
only occurs on non-Foundation sample rows and is not used.

## Branded specifics

- **GTIN**: `gtin_upc` is stored without leading zeros (`food_barcode.gtin`), so UPC-A `041143051603`,
  EAN-13 `0041143051603` and GTIN-14 `00041143051603` are the same product. 94 values contain non-digits
  and are skipped.
- **Deduplication**: FDC publishes a new record per product update (2,010,195 records, 443,279 GTINs in
  2026-10-29). Per GTIN the winner is: not discontinued, then latest `modified_date`, then latest
  `available_date`, then highest `fdc_id`. Only winners are imported.
- **Serving units**: `g`, `GRM`, `GM` → g; `ml`, `MLT` → ml; others (`MG`, `IU`, `MC`, empty; ~1.5% of rows)
  have no measurable serving, so no per-serving values.
- **Per 100 ml**: when the serving is in ml, FDC's values are per 100 ml; `food.basis_unit = 'ml'`.
- **Label values per serving**: the CSV release has no per-serving columns. Branded per-100 values are
  calculated by FDC from the label's per-serving values (energy derivation in 2026-10-29: LCCS 410,602,
  LCSA 20,101, LCGA 4,509 "given per 100 unit", LCSE 435, LCSL 346), so `branded_serving` restores them as
  `value_100 × serving_size / 100` (rounded to 0.01). This is approximate because FDC itself rounds the
  per-100 values: Coca-Cola 20 fl oz `0049000000443` gives 41 kcal/100 ml × 591 ml = 242 kcal vs 240 on the
  label. The JSON release has the exact `labelNutrients`; switching to it is a possible follow-up.
- **Package size** (`branded_serving.package_size`, for "whole package"): parsed from the free-text
  `package_weight` ("15 OZ/425 g", "425 GRM", "6 ONZ", "12 FOZ", "2 x 355 ml") by `PackageSize` into the
  food's basis unit; a metric amount wins over a US one; oz → g for foods per 100 g, (fl) oz → ml for foods per
  100 ml; counts ("1 EA") and volumes of foods per 100 g give NULL.
- **Plausibility**: rows with more than 900 kcal/100 g (pure fat is ~900) or more than 105 g
  protein+fat+carbohydrate per 100 g are data-entry errors and are skipped (3,228 GTINs in 2026-10-29;
  836 had > 900 kcal, 2,766 too many macros).
- Result: 432,856 branded foods / barcodes, 430,587 with per-serving label values, 56,888 per 100 ml.

## Open Food Facts (fallback)

- Source: JSONL dump `https://static.openfoodfacts.org/data/openfoodfacts-products.jsonl.gz`
  (302 → `openfoodfacts-ds.s3.eu-west-3.amazonaws.com`, ~14 GB gzipped). The Parquet export is not used
  (no extra dependency needed for JSONL).
- Fields: `code`, `product_name_en` (else `product_name`), `brands`, `countries_tags`, `serving_size`,
  `serving_quantity` (g), `last_modified_t`, `nutriments.energy-kcal_100g` (else `energy-kj_100g` / 4.184),
  `proteins_100g`, `fat_100g`, `carbohydrates_100g`, `fiber_100g`, `sugars_100g`, `sodium_100g` (g → mg),
  `product_quantity` (+ `product_quantity_unit` g/ml; package size, `off_product.package_quantity`).
- Kept: barcode + energy present, plausible values (same limits as Branded), and `countries_tags` contains
  `en:united-states` or the barcode is in `barcode_request` (asked by one of our users).
- Stored only in `off_product` (never merged into `food`; ODbL share-alike). Each complete dump import
  replaces the previous dump rows. Live API rows (`origin = 'api'`) come from
  `/api/v2/product/<code>.json`, max 10/min, "not found" cached for 7 days (`barcode_request.off_live_checked_at`).
- Every screen showing OFF data ends with "Data: Open Food Facts (ODbL)".
- Logging (prompt 05): OFF products are logged without being copied into `food`: `diary_entry.off_code` /
  `saved_meal_item.off_code` point at the product (no FK, so a dump re-import that drops and re-adds a row does
  not break entries), `source = 'off'`, and the entry keeps its own snapshot. "1 serving" of an OFF product is
  per 100 g × `serving_quantity` (OFF has no separate per-serving values in our table).
- Verified on the first 100,000 lines of the live dump (2026-12-02): 60,503 US products kept, 0 unreadable
  lines; before the plausibility check 14% of those US rows had > 900 kcal/100 g, mostly per-serving values
  typed in as per 100 g (e.g. olives `0041190047864`: 176.71 kcal per 15 g serving stored as 1180 kcal/100 g).
  The full dump was not imported in this environment.

## Raw ↔ cooked pairs

`raw_cooked_pair` pairs, within one source, the raw/dry and cooked variants of the same base food
(description segments without state/method words and salt remarks: "Rice, white, long-grain, regular, raw,
enriched" ↔ "Rice, white, long-grain, regular, enriched, cooked"). 911 pairs from the releases above.
`yield_factor` (cooked/raw weight) is derived from the water balance, assuming dry matter is retained:
`(100 − water_raw) / (100 − water_cooked)` (rice 2.80, pasta 2.38, chicken breast grilled 0.77), kept within
0.2–5, and left `NULL` for fried/battered/breaded foods. The USDA Table of Cooking Yields for Meat and Poultry
is only published as a PDF, so it is not imported (TODO in `RawCookedPairBuilder`).

## Russian aliases

`nutri-track-bot/src/main/resources/db/seed/food_alias_ru.csv` (`source, fdc_id, alias_ru, name_en`):
1,941 rows, 1,454 foods, 651 distinct Russian names. Generated offline from rules in
`nutri-track-bot/tools/alias-seed/concepts.txt` (Russian name → regular expression over FDC descriptions)
with `gen.py` against the imported releases, then spot-checked. **Needs human review** before production
(e.g. "пельмени" has no exact FDC equivalent and points to pierogi/dumplings/meat ravioli). Loaded after
every import (matched by FDC id, or by exact English name within the source if a new release changed ids).

## Releases, the weekly refresh and the app packs

App stage 2 (S2-01) keeps the data current without a manual step and hands it to the mobile app.

- **Release discovery.** The FDC download page (`https://fdc.nal.usda.gov/download-datasets/`, checked
  2026-12-12) lists the CSV downloads as plain links `/fdc-datasets/FoodData_Central_<type>_csv_<date>.zip`
  with `<type>` = `foundation_food`, `sr_legacy_food`, `survey_food` (FNDDS) or `branded_food`; older releases
  are listed too. Per dataset the newest date wins (SR Legacy is final: `2018-04`). Only links to
  `/fdc-datasets/` on the page's own host are accepted; the "all data types" zip and the JSON downloads are
  ignored. A dataset the page does not give falls back to `FDC_IMPORT_SOURCES`, and a release older than the
  loaded one is never imported.
- **Change detection.** A source is loaded again when its file name differs from the one loaded last time
  (a new release) or, under the same name, when the strongest evidence both sides have differs: `ETag`, else
  size, else `Last-Modified` (FDC has replaced a release under its old name before). The Open Food Facts dump
  has one fixed name, so `ETag`/size/`Last-Modified` decide. What was loaded is recorded per run in
  `data_refresh_run` / `data_refresh_dataset`.
- **Packs.** The same rows the app API serves are published as three SQLite packs: `generic` (Foundation,
  SR Legacy, FNDDS) and `branded` are CC0; `off_us` holds `off_product` only and is a separate file because
  Open Food Facts is ODbL (share-alike): the licence notice and the attribution are stored inside the pack
  (`pack_meta`) and in the manifest. Field mapping and pack contents: [`docs/api/README.md`](../api/README.md).
- Food ids in the API and the packs are `nutri_bot.food.id`. They must stay below 1 000 000 000 000 (the app
  numbers the user's own products from there); the server refuses to start otherwise.
- **The same food has the same id in every database.** The importer gives a food that is new to its database the
  id 10 000 000 000 + its FDC id (`FoodIdRange.FDC_ID_BASE`), whatever the order or the day of the import. The
  packs are built in two places, on our server and every week on GitHub from an empty database, and a phone holds
  foods from both. Without one numbering, the same food would have two ids on a phone, or one id would name two
  foods.
- FDC foods have the block of ids from 10 000 000 001 to 10 999 999 999 (`FoodIdRange.Block.FDC`); every other
  source gets its own block of 1 000 000 000 ids when it is added (`docs/api/README.md`). The merge stops, before
  it writes a food, on an FDC id that does not fit the block: its id would be a food of the next source.
- A food that is already in the database keeps the id it has. **A database that was filled before this rule
  (2026-12-24) therefore still has its own numbers**, from its sequence, and its packs and API answers do not fit
  the packs from GitHub. Fill an empty database to get the common numbers. Decided on 2026-12-24: the production
  server starts from an empty database (`docs/deploy/RUNBOOK.md`), so the server has no migration that renumbers
  foods, and none is planned.
- A phone that holds a food under an older number is put right by the app itself: when a pack or an answer of
  this API names the food (the same `source` and `source_ref`) by its id of today, the app moves its own row and
  everything that refers to it to that id (`FoodIdMover` in the app, "Foods under old ids" in
  `nutri-track-app/README.md`).
- The import runs `ANALYZE` on its staging tables after they are filled and on `food` after it wrote the foods,
  inside the merge. Without it the statistics know of no food of the new source while 430 000 Branded foods have
  just been written, and the planner expects one row. For the joins of the staged Branded rows with `food` it then
  prices a hash join and a nested loop the same (measured on PostgreSQL 16: 11 162 and 11 166) and takes the
  nested loop, which reads all 440 000 staged rows once for each of the 430 000 foods. With statistics on the
  staging table alone it already takes the hash join, so whether an import crawled depended on the moment
  autovacuum happened to analyze that table. The build on GitHub for pull request #77 made no progress after
  "BRANDED: staged" and was cancelled after five hours; the same import took 90 seconds on a computer where
  autovacuum analyzed the staging table twice during the run. The plan of the run on GitHub itself was not
  recorded: that it was this one is concluded from the two facts above.

## Caveats

- **Label rounding**: US labels round calories to 5/10 kcal and show < 0.5 g as 0. FDC scales these
  per-serving numbers to 100 g, which multiplies the rounding error for small servings (a 15 g serving
  rounded by 5 kcal is ±33 kcal/100 g). Use `branded_serving` for "1 serving"; per-100 g branded values are
  approximate. Since prompt 05 the barcode card's serving buttons log `branded_serving` values × servings
  (`diary_entry.servings`); grams typed by the user use the per-100 values. Products users add from the label
  (`food.source = 'user'`) store the label values exactly in `branded_serving` and derive per 100 g from them.
- **Foundation incompleteness**: many Foundation foods lack carbohydrate by difference or any energy value
  (69 of 498 skipped); Atwater energies (2047/2048) differ from 1008 by a few percent.
- **FNDDS nutrient ids**: `food_nutrient.nutrient_id` in the FNDDS 2024-10-31 release holds the legacy
  `nutrient_nbr` (e.g. 208 for energy), as documented in the field descriptions ("Based on
  nutrient.nutrient_nbr"). The importer accepts both; the two value sets do not overlap in `nutrient.csv`.
- **FNDDS descriptions** describe foods as eaten; most have no explicit state (`unknown`).
- **Discontinued products** are kept when no current record exists for the GTIN.
- **OFF confidence**: community data, tier 2, plausibility-filtered only; always shown with attribution.
- **Attribution / licences**: FDC is public domain (CC0). Open Food Facts data is ODbL: keep it in
  `off_product`, show "Data: Open Food Facts (ODbL)", and do not merge it into FDC-derived tables.
