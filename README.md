# [nutri-track-bot](https://t.me/NutriTrackBot)

This project is designed to help count calories: a fast food diary (log "food + amount", daily totals,
one-tap repeat; see [Food diary](#food-diary)), barcode scanning from a photo (see
[Barcode scanning](#barcode-scanning)) and batch recipes built on raw ↔ cooked weights of home-cooked
dishes (see [Batch recipes](#batch-recipes)), plus opt-in reminders and a weekly food report (see
[Reminders and weekly report](#reminders-and-weekly-report)), raw ↔ cooked conversion of single foods with the
user's own measured factor and an optional lite mode (see [Lite mode and raw ↔ cooked
conversion](#lite-mode-and-raw--cooked-conversion)) and a free data export to Excel/CSV (see
[Data export](#data-export)).

## Calculate Raw Weight from Cooked Weight:
**Example:** Bob cooked rice. He started with 150 grams of raw rice, and after cooking, the weight changed to 370 grams. Bob saved this as a recipe in NutriTrackBot. Whenever Bob wants to eat, he can use the bot to determine how much cooked rice he needs to consume to match 45 grams of raw rice. (In this case, he needs to take 111 grams of cooked rice.) With the ingredients of the dish, the bot also logs the calories and macros of that portion.

Now you might be wondering: "Why the hell would Bob count all this?" The short explanation is that calorie counting is most accurate with raw food weights. The long explanation about nutrients and other details is here: [article in english](https://dev.to/ivanbalmasov/why-losing-weight-is-only-possible-with-programming-4ifo), [article in russian](https://habr.com/ru/articles/826814/).

## How to Launch This Project

You need [Docker](https://docs.docker.com/get-docker/) with Docker Compose 2.21 or newer and a bot token. (To run
only the server of the mobile app, without the Telegram bot: `BOT_MODE=none`, no token needed.)

1. **Register your bot** with [@BotFather](https://core.telegram.org/bots#6-botfather) and copy the token.
2. **Configure:**
   ```sh
   cp .env.example .env
   # edit .env and set BOT_TOKEN=<your token>; everything else has working defaults
   ```
3. **Run:**
   ```sh
   docker compose up --build
   ```
   This starts PostgreSQL 16 and the bot. On startup the bot creates/updates the database schema
   (Flyway), deletes any webhook set for the token and starts long polling, so no public URL, HTTPS
   or ngrok is needed. Write to your bot in Telegram.

Health check: `curl http://localhost:8080/actuator/health` (includes the database).
Stop with `docker compose down` (add `-v` to also delete the database volume).

If `BOT_TOKEN` is missing the app stops at startup with a short explanation. `BOT_MODE=none` starts it
without connecting to Telegram (replies are only logged).

### Food database

The bot has a local food database (USDA FoodData Central: Foundation, SR Legacy, FNDDS and Branded; Open
Food Facts as barcode fallback). It is loaded by a one-off importer, not on every app start:

```sh
docker compose run --rm importer                       # downloads and imports FDC_IMPORT_SOURCES
docker compose run --rm importer --import-off          # optional: Open Food Facts dump (~14 GB download)
docker compose run --rm importer --refresh-data        # everything that changed + the mobile app's packs
```

After the first import the **weekly data refresh** keeps the database current by itself (new FDC releases,
the Open Food Facts dump) and publishes the offline packs of the mobile app: see [App API](#app-api).

- The importer is the same image started with `--import-fdc`: it reads the FDC CSV zips (URLs are
  downloaded once into the `import-cache` volume; local paths and extracted directories work too), loads
  them into staging tables and upserts the app tables. It is idempotent. A new release (e.g. the monthly
  Branded one) is picked up by the weekly data refresh; to load one by hand, set `FDC_IMPORT_SOURCES` (or
  `--import-fdc=<url>`) to the new zip from https://fdc.nal.usda.gov/download-datasets. Foods missing from a
  new release are deactivated, not deleted.
- A full import (SR Legacy + FNDDS + Foundation ≈ 15 s, Branded ≈ 4–7 min on 4 cores) needs ~2 GB RAM for the Branded
  GTIN deduplication; the Branded zip is ~450 MB (3 GB unzipped, read directly from the zip).
- Result of the current releases: 7,793 SR Legacy, 5,431 FNDDS, 429 Foundation foods (197 SR foods
  superseded by Foundation), 432,856 Branded products (443,279 GTINs before dropping implausible rows),
  911 raw/cooked pairs, 1,936 Russian aliases; ~1.3 GB of database. [docs/data/fdc-mapping.md](docs/data/fdc-mapping.md)
  documents the verified field and nutrient mapping and caveats (label rounding, Foundation gaps, OFF
  confidence, ODbL attribution).
- Open Food Facts: the weekly data refresh imports the dump (`DATA_REFRESH_OFF_ENABLED`); alternatively
  `OFF_IMPORT_ENABLED=true` runs the dump import nightly (`OFF_IMPORT_CRON`; leave it off when the weekly
  refresh is on). A barcode in neither FDC nor the dump is looked up live as a last resort (max 10/min, cached).
- Russian search uses `src/main/resources/db/seed/food_alias_ru.csv` (generated with
  `nutri-track-bot/tools/alias-seed/`, **needs human review**), loaded by every import.

In the bot: `/food chicken breast` (or `/food куриная грудка`) lists up to 8 foods with kcal per 100 g and a
state tag; a button opens the card (kcal, protein, fat, carbs per 100 g and per default portion, source and
confidence). In the main menu, a photo of a barcode or a message of 8, 12 or 13 digits is looked up as a
barcode (see [Barcode scanning](#barcode-scanning)). Without an import these features simply find nothing.

### Food diary

The main menu (reply keyboard) has **Today**, **Log**, **Recent**, **Recipes**, and above them up to three
`↻ <food> <amount>` buttons with the latest foods: one tap logs that food again with the same amount.

- **Logging by text** (deterministic parser, no AI): `oatmeal 60`, `oatmeal 60g`, `овсянка 60 г`,
  `chicken breast 5 oz`, `150 g rice`, `2 eggs` / `banana 1` (a number ≤ 10 without a unit is a count of the
  food's default portion), `milk 250 ml` (1 ml counted as 1 g, marked "≈"), `+350` / `+350 p20 f10 c40`
  (quick add: calories and optional macros without a food). One confident match → a draft card
  (✅ Log, ±10/±50 g or ±0.5/±2 oz, meal buttons, change food); several matches → result buttons; a food with
  raw and cooked variants and no state in the text → "raw (dry) or cooked?"; no amount → portion buttons
  ("1 cup — 158 g"). The food chosen for a text is remembered (`food_choice`), so the same text later goes
  straight to the draft.
- **Meals**: default from the user's local time (before 10:30 breakfast, before 15:00 lunch, before 21:00
  dinner, otherwise snack); always changeable by a button.
- **Recent**: the most frequent foods of the last 30 days (★) and the last 10 distinct foods with their last
  amount, "↻ Same as yesterday: <meal>", saved meals (📌); one tap logs to the selected meal.
- **Undo**: every confirmation has ↩ Undo for 5 minutes (soft delete).
- **/today** (or Today): one message edited in place: entries by meal with amount and kcal, totals of kcal,
  protein, fat and carbs (sums of the entries' snapshots; no targets), ◀ ▶ days, ✏️ Edit (amount ±, meal,
  delete), 📌 Save meal (asks for a name), and for past days "Copy meal/day to today".
- **/settings**: language (EN/RU; default follows Telegram), time zone (US zones as buttons or any IANA id),
  display unit g/oz (also used by `/food` cards).
- **Recipes**: batch recipes, see below.

Entries store grams and a snapshot of kcal/macros (`diary_entry`, Flyway `V4`), so later changes to the food
database never rewrite history; the day of an entry is the user's local date (`user_profile.tz`, default
`America/New_York`).

### Barcode scanning

Send a **photo of a barcode** (or the image as a file, or type its 8/12/13 digits in the main menu) and log the
product in two taps: **1 serving** → ✅ Log. Free, no Mini App needed (works on every Telegram client).

- **Decoding** (`barcode/BarcodeImageDecoder`, ZXing `MultiFormatReader`, `TRY_HARDER`, EAN-13/EAN-8/UPC-A/UPC-E):
  the largest photo size is downloaded into memory (`getFile`; images are never stored), then tried as is and,
  if needed, with another binarizer, rotated by 90/180/270°, contrast-stretched, center-cropped, downscaled,
  rotated by ±15/30/45° and sharpened (unsharp mask). UPC-E is expanded to UPC-A; all forms normalize to one
  GTIN (UPC-A `012345678905` = EAN-13 `0012345678905`). An 8-digit read (EAN-8/UPC-E) only counts if no 12/13-digit
  symbol is found and two variants agree (ZXing can misread a skewed UPC-A as EAN-8). No barcode → tips (closer,
  horizontal, good light) and ⌨️ Type the digits.
- **Lookup**: FDC Branded (`food_barcode`) → the user's own products → Open Food Facts table → live OFF call
  (rate limited, cached). A typed 8-digit code is tried as EAN-8, then as UPC-E.
- **Product card**: name, brand, per serving (label values) and per 100 g, barcode, source and confidence; Open
  Food Facts products are tagged "lower confidence" and end with "Data: Open Food Facts (ODbL)" (also on the
  draft card). Buttons: **1 serving / ½ serving / 2 servings** (draft card logged with the stored per-serving
  label values, ±½ serving), **✏️ Enter g / oz** (`45 g`, `1.5 oz`, `250 ml`, `8 fl oz`), **📦 Whole package**
  (when the package size is known: FDC `package_weight`, OFF `product_quantity`). Scanned products appear in
  Recent / `↻` like any food; repeating a servings entry logs the same servings again.
- **Open Food Facts products are loggable** without copying them into `food`: diary entries (and saved-meal
  items) reference `off_code` with `source = 'off'` and keep their own snapshot (ODbL data stays in `off_product`).
- **Unknown product** → ✍️ Add it from the label: name → serving size as printed (`1/4 cup (40g)`, `1 oz`,
  `240 ml`) → Calories, Total Fat, Total Carbohydrate, Protein per serving in label order (`230 8 37 3`, or
  labelled `230 kcal fat 8 carbs 37 protein 3`; a button switches to per 100 g). Atwater check
  |4P + 4C + 9F − kcal| ≤ max(15 % of kcal, 20 kcal); on failure the user corrects the numbers or taps
  ✅ Save as typed (`user_confirmed`). Saved as `food(source = user, confidence = 1)` with its label serving and a
  barcode link for that user only (`food_barcode_user`); the next scan by the same user finds it. Contributing
  products to Open Food Facts is an extension point (`ProductContribution`), disabled.
- Robustness on the generated fixtures (`src/test/resources/barcodes`, made by `BarcodeFixtureGenerator`):
  sharp, rotated 90°/180°, tilted up to 75°, blurred (Gaussian radius ≤ 6 px on ~5 px modules), dim, very noisy,
  small UPC-E, EAN-8, off-center in a 2560×1920 photo and PNG documents decode; blur radius ≥ 8 does not.
  Most photos decode in 20–100 ms; hard ones and photos without a barcode take up to ~1.3 s.

### Batch recipes

Cook a pot once, log portions from it all week without arithmetic. **Recipes** (main menu) lists the
user's recipes (kcal per 100 g cooked) with ➕ New recipe and 🍳 Cookware.

- **New recipe**: name → ingredients one by one with the weight put in (`buckwheat 200 g`, `chicken breast 10 oz`,
  same parser and food search as logging; without a state word the raw/dry variant is taken, `↔ It was cooked`
  switches it) → ✅ Done → weigh: send the gross weight in a chosen pot (its empty weight is subtracted) or the
  net weight → recipe card. Ingredients can be changed (± amount, raw/cooked, remove) until the weight is sent.
  Done without ingredients makes a weight-only dish (raw weight, then cooked weight: the original bot).
- **Recipe card**: kcal/protein/fat/carbs per 100 g cooked, cooked and raw weight of the pot, whole-pot totals,
  ingredients, and the note that cooking is assumed to keep energy and macros (only water changes), so added oil
  must be an ingredient. Buttons: 🍽 Log portion, 🔁 Cook again, ✏️ Edit, 🗄 Archive.
- **Log portion**: ¼ ⅓ ½ 1 of the pot (one tap), *Cooked grams…*, or *Raw-equivalent grams…* (`R` g raw =
  `R × cooked / raw` g cooked, the original formula; the answer "you need X g of cooked …" is shown with the
  logged calories). Free text with the recipe's name works too: `buckwheat with chicken 250` (cooked grams) or
  `buckwheat with chicken raw 70` → draft card. Weight-only dishes show ⚖️ Raw → cooked (answer, nothing logged)
  and "Add ingredients to get calories".
- **Cook again**: a new version with the last ingredients and pot; just send the new weight (2 interactions);
  ✏️ Ingredients adjusts amounts. **Edit** starts a new version as well ("Same as last time" reuses the weight).
- **Versions**: a ready `recipe_version` is immutable (database trigger); diary entries reference and snapshot
  the version they were logged from, so cooking again or editing never changes past entries. Repeating an entry
  (Recent, `↻`, saved meals) logs the recipe's latest version with the same cooked grams.
- **Search, Recent, Frequent**: the user's recipes come first in `/food` and free-text results (`🍲`), and appear
  in Recent/Frequent and on the `↻` buttons. Archived recipes are hidden everywhere (diary entries stay).
- **/cookware**: pots with their empty weight (`Big pot 1250 g`, `Skillet 2.5 lb`), also addable while weighing.
- **Learned yield**: a recipe of one food plus zero-calorie ingredients (e.g. buckwheat + water) records
  cooked/raw of that food in `user_yield` (used by the raw ↔ cooked conversion below). Zero-calorie ingredients do not count toward the raw
  weight of a pot.
- **Migration** (Flyway `V5`): every finished legacy dish (`foods` rows with raw and cooked weight) became a
  weight-only recipe with one ready version; unfinished ones are not migrated and the `foods` table is left as is.
  Users in a retired Preparing/Eating/delete step are back in the main menu. "Preparing"/"Eating" from old
  keyboards open a new recipe / the recipe list; `/delete` explains Archive.

### Reminders and weekly report

Everything here is **opt-in** and about logging food only: no weight, no targets, no streaks, no judgment.

- **/reminders**: 🔔 on/off; meal reminders at local times (buttons offer 8:00–10:00 breakfast, 11:30–13:30
  lunch — default 12:30 —, 18:00–20:00 dinner — default 19:30 —, or ⌨️ any typed time like `12:45` / `7:30 pm`;
  Off per meal); evening summary (default 21:00); weekends on/off (off: no meal reminders or summary on
  Saturday/Sunday); weekly report day and time (default Sunday 18:00, off until chosen). Choosing a meal time
  switches reminders on. Times are in the user's time zone (`/settings`); changing the zone moves them.
- **Rules**: a meal reminder is **skipped if that meal is already logged today**; at most **3 bot-initiated
  messages per user and local day** (reminders, snoozes, summary, weekly report; whatever comes first that day
  wins); nothing during the quiet hours (22:00–08:00 local, configurable; such times cannot be chosen); a
  reminder more than 30 min late (downtime) or planned for an old time zone is skipped; the summary and the
  weekly report are not sent when there is nothing to show.
- **Reminder message**: "🍽 Lunch time? Log it whenever you're ready." with **↻ Repeat yesterday's lunch** (when
  there was one), **🕘 Recent** (the Recent screen for that meal), **⏰ Snooze 30 min**, **🔕 Turn off** (that
  reminder).
- **Evening summary**: today's entries by meal and totals (as `/today`), and "Dinner isn't logged yet. Log
  dinner?" with a button when dinner is empty.
- **/week** (and the scheduled report): the last 7 local days — days logged and **days with 2+ meals**, average
  kcal/protein/fat/carbs per logged day, top 5 most logged foods/recipes (all versions of a recipe together;
  Open Food Facts products and servings entries included), top 5 calorie sources with their share, recipes
  cooked (versions weighed) in the week, then a PNG chart: daily kcal stacked from protein, fat and carbs
  (Atwater 4/9/4) plus "other" (kcal without macros, e.g. quick adds). Computed from the entries' snapshots.
- **Blocked bot**: when Telegram answers 403 (the user blocked the bot) to a scheduled send, all reminders and
  the weekly report of that user are switched off (turning them on again re-enables).
- **Daily aggregates**: `user_day_stats(user_id, local_date, meals_logged, entries, kcal)` is maintained by a
  database trigger on `diary_entry` in the same transaction as every change (logging, repeat, copy, amount and
  meal edits, undo, delete), whatever code path makes it. The report's day counts and the metrics use it.
- **Metrics** (operator only, aggregates, no per-user data): `GET localhost:8080/actuator/foodlog` (active users
  7/30 days, week-over-week retention, share of active users averaging ≥ 2 meals per logged day, share of
  logged days with ≥ 2 meals) and the same as a daily log line (`Food log metrics: …`, `METRICS_LOG_CRON`).

**Scheduler.** Jobs live in PostgreSQL ([db-scheduler](https://github.com/kagkarlsson/db-scheduler), table
`nutri_bot.scheduled_tasks`, Flyway `V7`): one `reminder` row per user and active kind (`<userId>-l`), which
after each run reschedules itself to the next occurrence of the local time (computed from the date and time in
the user's zone, so DST is handled), plus one-time `reminder-snooze` rows. Jobs survive restarts; due rows are
claimed with `SELECT … FOR UPDATE SKIP LOCKED` and version checks, so with several app instances each job runs
once (`SchedulerClusterIT` runs two instances on one database). A job takes a permit of the global send rate
limiter (`REMINDERS_SENDS_PER_SECOND`, default 20/s) on its own thread and then runs on the user's lane of
`ChatOrderedExecutor`, so it never interleaves with the user's own updates. Each send is recorded in
`bot_message_log` (daily cap; a kind at most once per local day).

### Lite mode and raw ↔ cooked conversion

**Lite mode** (`user_profile.tracking_mode` = `full` | `lite`) keeps lapsing users logging by letting them log
less: only the energy-dense foods.

- **Energy-dense**: `food.energy_dense` = kcal ≥ `LITE_ENERGY_DENSE_KCAL` (default 250) per 100 g (100 ml).
  Flyway `V8` replaced the old generated column (kcal ≥ 400, unused) with a plain flag computed from the
  placeholder `energy_dense_kcal` (= `LITE_ENERGY_DENSE_KCAL`); the FDC importer sets it for every new/updated
  row and recomputes it for all foods at the end of each import (so a changed threshold applies after the next
  import); products added from a label get it on insert. Open Food Facts products count by their kcal/100 g,
  recipes by the kcal per 100 g cooked of their latest ready version.
- **What changes**: `/today` (and the evening summary) shows kcal and protein only (`· 🪶 lite` in the title);
  draft cards and the entry editor show kcal and protein; Recent/Frequent and the `↻` quick row list only
  energy-dense foods, products and recipes; meal reminders add "🪶 Lite mode: the energy-dense parts are
  enough." (their Recent button opens the lite list). Logging vegetables is optional and never asked for.
  Diary entries still snapshot all values.
- **Offer** (once, dismissible): "Want a lighter way to log? …" with **🪶 Try lite mode** / **No thanks**,
  appended to `/today` (command or Today button) or to a meal reminder / the evening summary (no extra
  message), when `user_day_stats` shows the first logged day ≥ 7 days ago and ≥ 3 of the 7 days before today
  without entries (`LITE_OFFER_*`). Showing it sets `user_profile.lite_offered_at` atomically, so it appears at
  most once; the answer is kept in `lite_offer_answer` (`accepted`/`dismissed`). Switching the mode in
  `/settings` also counts as offered.
- **/settings**: Tracking: Full / 🪶 Lite, switch any time (the main menu is re-sent: its quick row changes).

**Raw ↔ cooked for single foods** ("I have 70 g dry buckwheat — how much cooked is that?"):

- **Ask in text**: `70 g dry rice → cooked`, `200 g cooked rice to dry`, `гречка 70 г в готовую`,
  `рис 200 варёный в сухой` (`→`, `->`, `=>`, `to`, `into`, `в`; the target word decides the direction;
  a number without a unit is in the display unit). Or tap **⚖️ Convert raw ↔ cooked** on a `/food` card of a
  food with a raw/cooked pair (100 g each way).
- **Factor priority** (cooked weight ÷ raw weight, stored for the raw/dry food): (1) the user's measured yields
  from single-ingredient recipes (`user_yield`, `source = measured`, median of the last 3); (2) the user's own
  factor — `my rice ×2.8`, `мой рис х2,8`, `rice × 2.8` or **✍️ My factor** (`source = manual`, latest wins);
  (3) the reference yield of `raw_cooked_pair` (USDA); otherwise "Weigh it once". Every answer names the
  factor: "Factor: your buckwheat groats, measured Dec 2: ×2.8", "your factor for rice (set Dec 2): ×2.8",
  "USDA reference: ×2.6", or "median of your last 3 measurements (latest …)".
- **🍲 Weigh it once**: asks the raw weight, starts a single-ingredient recipe of that food and continues the
  normal recipe dialog (add water, ✅ Done, weigh); finishing it records the measured factor.
- **Logging by raw weight**: **✅ Log 196 g cooked** stores an entry of the *cooked* food with the converted
  grams; energy and macros are those of the raw amount (only water changes), and the factor is in the
  description: "Buckwheat groats, roasted, cooked (from 70 g dry, ×2.8 your measurement)". A food without a
  cooked variant (only the user's factor) is logged as the raw food with "(≈ 196 g cooked, ×2.8 …)".
- Storage: manual factors are rows of `user_yield` with `source = 'manual'` and no recipe version (a check
  constraint), so measured and typed factors are never mixed up; `yield_pending` holds the food of the
  "My factor" / "Weigh it once" dialogs (steps `YIELD_FACTOR`, `YIELD_RAW_WEIGHT`). Callback feature `yld`
  (`yld:conv|set|weigh:<foodId>`, `yld:log:<rawFoodId>_<rawGrams>`); lite offer: `lite:on|no`; settings
  `set:mode:full|lite`.

### Inline mode (search from any chat)

Type `@<bot username> rice cooked` in any chat (also groups and chats with friends) to look a food up without
leaving it. Up to 10 results: the user's own recipes first (🍲, per 100 g cooked of the latest cooking), then
generic foods (branded ones only for brand words or "packaged", like `/food`). Each result shows
`129 kcal · P 2.7 g · F 0.3 g · C 28 g per 100 g · cooked`; choosing one posts a short card into the chat:

```
Rice, white, cooked, no added fat · cooked
Per 100 g: 129 kcal · protein 2.7 g · fat 0.3 g · carbs 28 g
Source: USDA FoodData Central, FNDDS
```

(plus `Per 1 oz (28.35 g): …` for users who chose oz). Language and unit come from the user's profile if they
have used the bot, otherwise from the Telegram app language. Queries shorter than 2 characters get an empty
answer without searching. Answers are `is_personal` (they contain the user's recipes) and cached for
`INLINE_CACHE_SECONDS` (default 30). Inline mode logs nothing and does not touch the chat dialog (step), user or
profile rows.

**Enable it once in BotFather** (otherwise Telegram never sends inline queries): `/setinline` → choose the bot
→ send the placeholder, e.g. `food, e.g. rice cooked` (RU users see it too). Optional: `/setinlinefeedback` is
not needed (chosen results are ignored). Long polling receives `inline_query` updates by default; nothing else
to configure.

### Data export

**/export** (free forever) sends your data as a file: choose the diary period (**Last 30 days** · **This year** ·
**All time**, by local date in your time zone) and the format (**Excel (XLSX)** · **CSV (zip)**); the screen shows
"⏳ Preparing your export…", the file arrives as a document (`sendDocument`) with a caption like
`📤 nutri-track export · Last 30 days (2026-11-03 – 2026-12-02) / Diary entries: 5 · recipes: 1 · products: 1`, then
"✅ Export sent". With no entries, recipes or products the answer is "Nothing to export … yet" and no file.

| Table | One row per | Columns |
|---|---|---|
| `diary` | diary entry of the period (deleted ones excluded) | `date`, `time` (local), `meal`, `item`, `type` (`food`, `recipe`, `off_product`, `user_product`, `quick_add`), `grams`, `ounces` (only for users who display oz), `servings`, `kcal`, `protein_g`, `fat_g`, `carbs_g`, `source`, `fdc_id`, `off_code`, `recipe_id`, `recipe_version`, `entry_id` |
| `recipes` | recipe version (cooking), all recipes incl. archived | `recipe_id`, `recipe`, `version`, `status`, `created`, `cooked`, `archived`, `weight_only`, raw/cooked/gross weight, `tare_g`, `cookware`, pot totals and per 100 g cooked |
| `recipe_ingredients` | ingredient of a version | `recipe_id`, `recipe`, `version`, `ingredient`, `state`, `raw_grams`, `source`, `fdc_id`, `note` |
| `products` | product added from a label | `product_id`, `barcode`, `name`, label serving and values per serving, values per 100 g/ml, `saved_as_typed`, `added`, `source` |

- Diary values are the entries' **snapshots** with their `source` (provenance); grams are canonical, values are rounded
  to 2 decimals, empty cell = unknown (`NULL`). Column names are stable English identifiers in both languages; the
  about text is in the user's language. Recipes and products are always exported in full.
- **XLSX**: one workbook, a sheet per table (bold frozen header, real date cells) plus an `about` sheet. **CSV**: a zip
  with `diary.csv`, `recipes.csv`, `recipe_ingredients.csv`, `products.csv` (UTF-8 with BOM, comma, CRLF, header row,
  ISO dates, decimal point) and `README.txt` (the same about text).
- **Attribution** (in `about` / `README.txt`): USDA FoodData Central is public domain (CC0 1.0), always noted; when a
  file contains Open Food Facts rows (`source = off`) it carries the ODbL 1.0 / DbCL attribution and the caption says
  "Includes Open Food Facts data (ODbL)".
- **Large histories** are streamed: one read-only repeatable-read transaction (consistent snapshot) reads the rows
  through a PostgreSQL cursor (`EXPORT_FETCH_SIZE` rows per round trip) straight into Apache Commons CSV / Apache POI
  SXSSF (a 200-row window in memory, compressed temp files, inline strings). Before each row the writer adds an upper
  bound of its size (its uncompressed CSV text / sheet XML; both formats are deflated) to the current file; when the
  file would pass `EXPORT_MAX_FILE_SIZE` (default 45 MB, Telegram allows bots 50 MB) the file is closed and the table
  continues, with its header row, in the next file (`…-part2of3.xlsx`, caption "File 2 of 3"); a sheet also never
  passes Excel's 1,048,576 rows. In practice a file holds decades of entries, so splitting is rare.
- Files are written to the temp directory and deleted right after sending. The export runs on the user's lane of
  `ChatOrderedExecutor` (their next message waits for it). Callback data: `exp:menu`, `exp:period:<30d|year|all>`,
  `exp:<xlsx|csv>:<period>`.

### Mini App (optional companion)

A Telegram Mini App adds bigger screens next to the chat: a **diary calendar** (month grid with daily kcal, a
"calories per day" bar chart, the day's entries with totals and delete), a **recipe editor** (versions, ingredients
table, cooked weight), a **live barcode scanner** and **settings**. The chat stays the primary path: every core
action (logging, barcode, recipes, export, settings) works without the Mini App, and the bot shows "Open app"
buttons only when `MINIAPP_URL` is set.

- **Diary**: month calendar (Sunday-first for English, Monday-first for Russian) with each day's kcal; a single-series
  bar chart (tap a bar or a day to select it); the selected day's totals (`P/F/C`; kcal and protein only in lite
  mode) and entries by meal. Days are the user's local days; amounts in g or oz as chosen.
  **➕ Add food** on the selected day (today or up to a year back): pick the meal, type a food and the list updates as
  you type (your recipes first, then USDA foods and branded products; recently logged foods while the field is
  empty), choose one, enter the amount (or 1 label serving) and log. The panel stays open to add several foods.
  API: `GET /api/miniapp/foods/search?q=`, `/foods/recent`, `/foods/product?ref=`; `POST /diary/entries` takes
  `date` and `recipeId` (cooked grams).
- **Recipes**: list, versions of a recipe (ready versions are read-only; open one to see its ingredients and
  weights). **Edit** creates a new **draft version** with the latest ingredients (`RecipeService.edit`, the same
  unfinished version the chat dialog uses, one per user), whose amounts can be changed, ingredients removed or added
  (reference-food search preferring raw/dry variants, like the chat). **Done** with the cooked weight (net, or gross
  in a pot from `/cookware`, tare subtracted) computes the version with `RecipeMath` and marks it ready. A ready
  `recipe_version` is never changed (the API only reaches the unfinished version; the DB trigger enforces it too). A
  recipe without ingredients is weight-only (raw + cooked weight). New recipes can be started here too.
- **Scanner**: the camera stream is decoded in the browser with **zxing-wasm** (ZXing-C++ in WebAssembly, EAN-13/8,
  UPC-A/E; a code is accepted after two identical reads; the decoder and its `.wasm` are self-hosted and loaded only
  on this tab). Fallbacks: **take/choose a photo** (downscaled to ≤ 2048 px JPEG and decoded on the server by the
  same `BarcodeImageDecoder` as chat photos) or type the digits. The product card (FDC → own label products → Open
  Food Facts, with the ODbL attribution for OFF) logs **1 serving** or an amount in g/oz to today's diary. Unknown
  barcodes point to the chat ("send a photo of the label").
- **Settings**: language, time zone (US zones or any IANA id), g/oz, full/lite tracking — the same profile fields as
  `/settings` (changing the zone reschedules reminders).
- Texts: every `miniapp_*` key of `messages.properties` / `messages_ru.properties`, sent to the SPA by `GET /me`
  (language: profile override, else Russian for a Russian Telegram app, else English). Colors follow the Telegram
  theme (`--tg-theme-*` CSS variables); Telegram popups, back button and haptics are used when available.

**API** (`/api/miniapp/**`, JSON, amounts in grams). Every request carries `Authorization: tma <initData>` (the raw
`Telegram.WebApp.initData`); `MiniAppAuthInterceptor` validates it on **every call** (`InitDataValidator`): fields
sorted into the data-check-string, `hash` = HMAC-SHA256 with key = HMAC-SHA256("WebAppData", `BOT_TOKEN`),
compared in constant time; missing hash, other bot's token, tampered fields, `auth_date` older than
`MINIAPP_AUTH_MAX_AGE` (default 24h) or in the future, or no `user` → `401 {"error":"unauthorized"}` (the reason
is only logged). The user id comes only from the validated data. Changes run on the user's `ChatOrderedExecutor`
lane, so they never interleave with the user's chat updates.

| Endpoint | |
|---|---|
| `GET /me`, `PUT /settings` | profile, today, texts; change lang / timeZone / unit / trackingMode |
| `GET /diary/month?month=YYYY-MM`, `GET /diary/day?date=YYYY-MM-DD` | daily totals of a month; one day's entries and totals |
| `POST /diary/entries` (`ref` = food id or `o<barcode>`, `grams` or `servings`, `meal`), `DELETE /diary/entries/{id}` | log a product (snapshot via `DiaryService`), delete an entry |
| `GET /recipes`, `POST /recipes`, `GET /recipes/{id}`, `GET /recipes/{id}/versions/{versionId}`, `POST /recipes/{id}/edit` | list (+ unfinished version), new recipe, versions, one version with ingredients, new draft version |
| `GET/DELETE /recipes/draft`, `POST /recipes/draft/ingredients`, `PUT/DELETE /recipes/draft/ingredients/{id}`, `POST /recipes/draft/cook` | the unfinished version: ingredients, cooked weight (`weightGrams`, `cookwareId`, `rawGrams`) → ready |
| `GET /recipes/cookware`, `GET /recipes/foods?q=` | pots with tare; ingredient search |
| `GET /barcode/{digits}`, `POST /barcode/decode` (multipart `image`) | lookup; photo fallback (422 `no_barcode`/`unreadable`) |

Errors are `{"error":"<code>"}` (400/404/409/413/422/429), translated by the SPA (`miniapp_error_<code>`).

**Frontend build.** The SPA is plain TypeScript built with Vite (`nutri-track-bot/frontend`, about 25 KB of JS plus
the lazily loaded decoder). Its build output is **committed** to `src/main/resources/static/app` and served by Spring
Boot under `/app/` (hashed assets cached for a year, `index.html` revalidated), so `mvn verify` and the Docker build
need no Node or network. After changing the frontend:

```sh
cd nutri-track-bot/frontend
npm ci
npm run build        # tsc --noEmit (type-check) + vite build → ../src/main/resources/static/app (commit it)
npm run dev          # dev server on :5173 proxying /api to a local app on :8080 (open it via a Telegram test bot
                     # or the smoke test's stub; outside Telegram the app only says "open it from the bot")
```

CI's `miniapp` job runs `npm ci && npm run build` and fails when the committed build differs from the sources.

**Smoke test** (Chromium + Playwright, not part of `mvn verify`): `frontend/e2e/smoke.cjs` opens the SPA against a
running app with a stubbed `Telegram.WebApp` (signed initData, dark theme) and checks a refused foreign signature,
the calendar, chart and totals, OFF product + attribution + logging, the photo fallback, the **live scanner with
zxing-wasm** (Chromium's fake camera plays a barcode fixture photo as MJPEG), creating a recipe, cooking it, editing
it into version 2 with version 1 unchanged, and switching to Russian + oz. Screenshots go to `e2e/screenshots/`.

```sh
# app with BOT_MODE=none BOT_TOKEN=<any token> MINIAPP_URL=... on :8080, FDC fixtures imported
#   (java -jar target/nutri-track-bot.jar --import-fdc=src/test/resources/fdc/sr_legacy,...) and the OFF rows
#   70000000031 and 41143051603 inserted into nutri_bot.off_product
APP_URL=http://localhost:8080 BOT_TOKEN=<same token> npm run smoke
```

**HTTPS (required by Telegram).** Mini Apps must be served over HTTPS from a public domain. Docker Compose has an
optional **Caddy** reverse proxy (profile `https`, formerly `miniapp`: the old name still works, [`deploy/Caddyfile`](deploy/Caddyfile)) that gets and renews a
Let's Encrypt certificate and exposes **only** `/app/*` and `/api/miniapp/*` (actuator and everything else stay on the
localhost-only port):

1. Point a DNS record (e.g. `bot.example.com`) at the server; open ports 80 and 443.
2. In `.env`: `PUBLIC_DOMAIN=bot.example.com`, `MINIAPP_URL=https://bot.example.com/app/` and
   `COMPOSE_PROFILES=https` (so `docker compose up -d`, also in the deploy job, starts Caddy; the deploy job copies
   `deploy/Caddyfile` next to `docker-compose.yml`).
3. `docker compose up -d`, then check `https://bot.example.com/app/` (it says "open it from the bot" in a normal
   browser) and `https://bot.example.com/api/miniapp/me` (401 without initData).

Any other TLS proxy works the same way: forward `/app` and `/api/miniapp` to the app's port (keep the `Host` header,
allow request bodies up to `MINIAPP_MAX_UPLOAD_SIZE`, default 10 MB).

**BotFather setup.** With `MINIAPP_URL` set, the bot itself sets its **menu button** (next to the input field) to
"Open app" at startup (`setChatMenuButton`, all private chats) and `/settings` shows an "Open app" button. Without
`MINIAPP_URL` neither appears and the menu button is left as it is. Optionally, in @BotFather:

- `/mybots` → the bot → *Bot Settings* → *Configure Mini App* → enable it with the same URL (adds the "Open" button
  in the bot's profile and the direct link `https://t.me/<bot>?startapp`), or `/newapp` to create a named Mini App
  (`https://t.me/<bot>/<short_name>`) with title, description and a 640×360 photo.
- *Menu Button* in BotFather does the same as the automatic menu button; the bot overwrites it at each start while
  `MINIAPP_URL` is set.
- The app's domain does not need `/setdomain` (that is for the Login Widget only).

**Client compatibility checklist — to be verified on real devices.** Nothing below has been tested on a real
Telegram client yet (only Chromium with a stubbed `Telegram.WebApp` and a fake camera). Fill in the results and
list every client where the camera does not work:

| Client | Opens, theme, back button | Live camera (zxing-wasm) | Photo fallback | Notes |
|---|---|---|---|---|
| Telegram iOS (WKWebView) | to be verified | to be verified (getUserMedia needs iOS 14.3+; Telegram may ask for camera permission) | to be verified (HEIC photos are converted to JPEG by the picker or the canvas) | |
| Telegram Android (WebView) | to be verified | to be verified (Android System WebView must grant the camera permission to Telegram) | to be verified | |
| Telegram Desktop (Windows/macOS/Linux) | to be verified | to be verified (webcams are often poor at barcodes; may be unavailable on Linux builds) | to be verified (file chooser) | |
| Telegram Web (web.telegram.org, A/K) | to be verified | to be verified (iframe; browser camera permission) | to be verified | |
| Telegram macOS (native app) | to be verified | to be verified | to be verified | |

If the camera fails on a client, the scanner shows "The camera is not available here" and the photo and digits
fallbacks still work; the chat's photo scanning is always available.

### App API

The mobile app (`nutri-track-app`) has no food database after a clean install and talks only to this server.
The server gives it the same food data the bot uses through a public, read-only API under `/api/app/v1`,
keeps that data current with a weekly job, and publishes it as downloadable offline packs. There are **no
accounts and no user data** behind this API. Contract: [docs/api/app-food-api.yaml](docs/api/app-food-api.yaml)
(OpenAPI 3; version 1 only changes additively); field mapping and pack contents:
[docs/api/README.md](docs/api/README.md).

| Endpoint | What it returns |
|---|---|
| `GET /api/app/v1/foods/search?q=&lang=en\|ru&limit=` | Foods ranked as in the bot (`q` 2–100 characters, `limit` up to 50) |
| `GET /api/app/v1/foods/{id}` | One food with portions, label serving, aliases, barcodes and raw ↔ cooked pairs (with the other food of each pair) |
| `GET /api/app/v1/barcodes/{gtin}` | FDC Branded → Open Food Facts dump → live Open Food Facts lookup; says which source answered; Open Food Facts results carry the ODbL attribution; `404` with a JSON reason |
| `GET /api/app/v1/packs/manifest` | The published packs (version, size, sha256, row counts, source releases, licence), and the same list signed (`signed`) |
| `GET /api/app/v1/packs/{name}/{version}.sqlite.gz` | A pack file (`Range`, `ETag`, cacheable forever) |
| `GET /api/app/v1/status` | The oldest supported and the newest app version (`versionCode`) and an optional notice key, from `APP_MIN_SUPPORTED_VERSION_CODE`, `APP_LATEST_VERSION_CODE` and `APP_NOTICE_KEY`. No app key, no identity |

```sh
curl "http://localhost:8080/api/app/v1/foods/search?q=гречка&lang=ru"
curl  http://localhost:8080/api/app/v1/barcodes/041143051603
curl  http://localhost:8080/api/app/v1/packs/manifest
```

(The query text is UTF-8, percent-encoded, as every HTTP client library sends it. A Windows console may turn
the Cyrillic letters into `?` before `curl` sees them; there use `q=%D0%B3%D1%80%D0%B5%D1%87%D0%BA%D0%B0`.)

- **Signed packs, and a second place to download them.** The manifest carries a signed copy of the pack list
  (Ed25519, `APP_PACKS_SIGNING_KEY`; `appapi/packs/PackSigner`). The app takes a pack only when that signature is
  valid for one of the two public keys built into it (`src/main/resources/packs/signing-keys.txt`) and the file has
  the SHA-256 the signed list names. That makes a pack trustworthy whichever host hands it out, so the workflow
  [`.github/workflows/packs.yml`](.github/workflows/packs.yml) builds the same packs every Sunday with this
  server's refresh and publishes them as assets of the GitHub release `packs-latest` (and `packs-YYYY-MM-DD`, kept
  four weeks; [`deploy/packs-release.sh`](deploy/packs-release.sh)): the app asks there when this server cannot
  be reached. Setting the key, and replacing it when it leaked: [docs/deploy/pack-signing.md](docs/deploy/pack-signing.md).
  A server without the key answers `"signed": null`; `docker compose run --rm importer --sign-packs` signs the
  manifest that is there once the key is set.
- Values are per 100 g (or ml); `null` means unknown, never 0. Rows have the shape of the app's local tables,
  and food ids are the server's `food.id` (always below 1 000 000 000 000, checked at startup: the app numbers
  the user's own products from there). Products that bot users typed in from a label are never served.
- **Abuse protection.** Per client address a token bucket: `APP_API_RATE_LIMIT_PER_MINUTE` (300) with bursts of
  `APP_API_RATE_LIMIT_BURST` (60); over the limit the answer is `429` with `Retry-After`. Requests with a body
  get `413`, query strings over 2048 characters `414`. No CORS headers (the client is a native app).
  `APP_API_KEY` (empty by default) makes the server require that string in the `X-App-Key` header: it ships
  inside the app, so it only filters casual scraping. **It is not a secret and not authentication.**
- **Public URL.** The app is built with the server's public HTTPS address as its `APP_API_BASE_URL`, e.g.
  `https://bot.example.com`. That is the `PUBLIC_DOMAIN` of the Caddy proxy (compose profile `https`, see
  [Mini App](#mini-app-optional-companion)), which publishes `/api/app/*` next to the Mini App. Behind the
  proxy the app takes the client address from `X-Forwarded-For`; it believes that header only when the
  connection comes from a local or private address (the proxy), never from a public one.

**Packs.** Three gzipped SQLite files in exactly the app's local schema, plus a `pack_meta` table:
`generic` (Foundation, SR Legacy, FNDDS foods with portions, Russian aliases, raw ↔ cooked pairs and brand
words) and `branded` (FDC Branded with label servings and barcodes) are CC0; `off_us` (Open Food Facts) is
ODbL and therefore a separate file with the licence notice and attribution inside the pack and in the
manifest. Ids are the same as in the API; foods that left a release stay in the pack with `active = 0`. A
pack gets a new version (`YYYY-MM-DD.N`) only when its content changed; the previous version is kept for
downloads in flight (`APP_PACKS_KEEP_VERSIONS`). A new pack becomes visible atomically: built under a
temporary name, verified (size, sha256, SQLite integrity, row counts), moved into place, then the manifest is
switched. Files live in `APP_PACKS_DIR` (compose: the `packs` volume). The application serves them itself;
behind Caddy the pack files are served straight from the volume and only the manifest comes from the
application.

**Data refresh.** A job in the app runs once a week (`DATA_REFRESH_CRON`, default Sunday 03:00 UTC):

1. It reads the FDC download page and takes the newest release of each dataset. A release whose file name,
   `ETag` and size are unchanged is skipped; if the page cannot be read, `FDC_IMPORT_SOURCES` is used. An
   older release than the loaded one is never imported.
2. Changed FDC releases are downloaded, checked and imported with the importer described above; then the
   Open Food Facts dump, if it changed (`DATA_REFRESH_OFF_ENABLED`); it is imported while it is downloaded, and a
   connection that breaks off or goes silent is picked up where it stopped (`ResumableDownload`). The check reads the zip: it must open, hold
   the dataset's files (`food.csv`, `food_nutrient.csv` and the dataset's own file) with rows, and read to the end
   without a damaged entry; a cut-off or damaged download is refused and deleted, then fetched again (4 attempts
   before the run fails). What the HEAD request said only decides whether to download: fdc.nal.usda.gov sits
   behind a load balancer whose servers can hold different copies of a release under the same name (December
   2026: one server had a 1 127 612-byte Foundation zip without `food.csv` and `food_nutrient.csv`, another the
   complete 4 209 875-byte file, and a HEAD and the following GET could reach different servers). The run
   therefore records the downloaded file (the GET's `ETag` and `Last-Modified`, the size on disk). When a
   download has the name and size of the loaded release, it is the same file and nothing is imported (the
   record keeps the newer copy's `ETag` and date); an older copy under the same name never replaces the loaded one, and a HEAD
   answer with an older `Last-Modified` than the loaded copy's (a server with a stale copy) or with the loaded
   file's size is not downloaded (Branded, 450 MB, exists with two dates). A HEAD from a server whose copy is newer
   and of another size is downloaded and compared that way.
3. The packs are rebuilt, and published only if their content changed.
4. The run is recorded in `nutri_bot.data_refresh_run` (per dataset: source file, `ETag`, size, rows new /
   updated / deactivated) and ends with one summary log line.

A failed run publishes no pack and leaves the published ones as they were. Each FDC dataset is merged in its
own transaction: it is loaded completely or not at all. Open Food Facts products are written in batches while
the dump is read (the existing importer): an import that breaks off leaves products of the new dump next to
products of the previous one, each row a complete product, and removes nothing; the `off_us` pack is not
rebuilt from it. The next run starts again from what is loaded.

```sh
docker compose run --rm importer --refresh-data   # the same run on demand (exit code 1 if it failed)
curl http://localhost:8080/actuator/datarefresh   # last run, its datasets, the published packs
```

The importer (`--import-fdc`, `--import-off`, `--refresh-data`, `--sign-packs`) always runs with `--bot.mode=none
--off.import-job.enabled=false --scheduler.enabled=false`. Giving one of these again is harmless (it counts once);
another value for them is ignored with a warning.

A second run without new releases changes nothing (status `unchanged`, same manifest). **Resources:** a new
Branded release needs about 2 GB of RAM for a few minutes, and a changed Open Food Facts dump is a ~14 GB
download that is streamed, not stored. On a small server set `DATA_REFRESH_ENABLED=false` and start the
on-demand command above from the host's cron instead, so the import runs in a container of its own and not
inside the bot.

#### Privacy

The app's privacy policy is a page of this server, `GET /privacy` (English or Russian: `?lang=en|ru`, else by
`Accept-Language`), made from `nutri-track-bot/src/main/resources/privacy/policy_en.md` and `policy_ru.md`. **When you
change what the app sends or how long the server keeps something, change both texts too.** The same files are in
`nutri-track-app/docs/release/` for the store listing. What the code does:

- The app sends no user id, device id or account to the food API; no food endpoint asks for, reads or stores
  any identity. There are no cookies or sessions. (The [coach relay](#coach-relay) under `/api/app/v1/relay` is
  separate: it knows random device ids, nothing else about a person.)
- Search text and barcodes are never logged together with a client address. The access log of `/api/app/**`
  keeps only the method, the **path template** (e.g. `/api/app/v1/barcodes/{gtin}`, without the value and
  without the query string), the status and the latency:
  `… com.nutritrack.bot.appapi.access … - GET /api/app/v1/foods/search 200 7 ms`.
- The client address is used only as the key of an in-memory rate-limit bucket (IPv6: the /64 prefix). It is
  not logged and not written to the database. The Caddy proxy is configured without an access log.
- An unknown barcode may be looked up at Open Food Facts by the server (rate-limited, cached): Open Food
  Facts sees the server and the barcode, never the app's user. The log says that such a lookup happened, not for
  which barcode (`BarcodeLookupLogTest`).
- **When this server cannot be reached**, the app has two other places, and uses them only then (app stage 5,
  S5-02): it downloads a pack the user asked for from the GitHub release `packs-latest`, and it looks a barcode or a
  food name up at Open Food Facts itself, unless the user switched that off. GitHub or Open Food Facts then sees the
  phone's IP address and that one thing; this server sees nothing of it. The policy says so in "When our server
  can't be reached". In the app's offline-only mode neither happens.
- `barcode_request` counts how often each barcode was asked for and when last, without who asked.

### Coach relay

The app's coach and student features (a coach sends meal plans, a student shares diary days if they want) go
**phone to phone, end-to-end encrypted**. This server is only a mailbox relay under `/api/app/v1/relay`: it stores
opaque, padded ciphertext until the recipient fetches and acknowledges it, and can read none of it. There are
still no accounts: a phone registers a random device id with two public keys (Ed25519 for signatures, X25519 for
encryption) and logs in by signing a challenge, which gives a bearer token valid for an hour. Invites are encrypted
with a token that only travels in the coach's QR code or link, never to the server. Contract:
[docs/api/app-relay-api.yaml](docs/api/app-relay-api.yaml); endpoints and rules:
[docs/api/README.md](docs/api/README.md#coach-relay-api); design and threat model:
[nutri-track-app/docs/p2/P2-DESIGN.md](nutri-track-app/docs/p2/P2-DESIGN.md).

- **What the server keeps:** device ids and public keys until the phone turns coach features off
  (`DELETE /devices/me` deletes the device with its mailbox, tokens and invites), or until the device has not been
  seen for `RELAY_DEVICE_RETENTION` (180 days; a device registered but never logged in: `RELAY_UNUSED_DEVICE_RETENTION`,
  7 days), how many bytes each device stored **today** (for its daily quota; earlier days are deleted), each message until it is
  acknowledged (at most `RELAY_MESSAGE_RETENTION`, 30 days), invites until used or expired (7 days), the SHA-256 of
  tokens, the **day** (a date, not a time) a device was last active, and the random id of the device's active
  installation of the app: a login signs it, so the same identity restored on a second phone is noticed
  (`409 superseded` for the other one, until a signed claim moves the device back).
- **Limits:** a message is at most 256 KiB, a mailbox holds at most `RELAY_MAILBOX_MAX_MESSAGES` (1 000) messages and
  `RELAY_MAILBOX_MAX_SIZE` (32 MiB), a request at most `RELAY_MAX_REQUEST_SIZE` (6 MiB). All mailboxes together hold at
  most `RELAY_MAX_TOTAL_BYTES` (2 GiB, `relay_full` beyond), so a flood cannot fill the database the relay shares with
  the bot; a device stores at most `RELAY_SENDER_DAILY_BYTES` (64 MiB) a day (`daily_quota` beyond) and has at most
  `RELAY_SENDER_WAITING_BYTES` (64 MiB) waiting, not acked yet (`sender_full` beyond). Rate limits:
  calls without a token (register, challenge, token, read invite) per client address,
  `RELAY_RATE_LIMIT_PUBLIC_PER_MINUTE` (30) with bursts of `RELAY_RATE_LIMIT_PUBLIC_BURST` (10), and at most
  `RELAY_REGISTRATIONS_PER_DAY` (20) new devices per address a day; calls with a token per device,
  `RELAY_RATE_LIMIT_DEVICE_PER_MINUTE` (240) with bursts of `RELAY_RATE_LIMIT_DEVICE_BURST` (60). When too many clients
  are tracked at once, a new one gets `429` (the limiter never forgets a client that still owes). `APP_API_KEY` applies
  as for the food API.
- **Retention** runs as the db-scheduler recurring task `relay-cleanup` (one run per cluster, every
  `RELAY_CLEANUP_INTERVAL`, 1 hour): devices unseen or never used (above), old messages, expired invites, tokens and
  challenges, earlier days' send counts. `RELAY_CLEANUP_ENABLED=false`
  turns it into a no-op.
- **Privacy:** the access log of `/api/app/v1/relay/**` has the method, the path template, the status and the
  latency only: `… com.nutritrack.bot.appapi.relay.access … - POST /api/app/v1/relay/messages 200 12 ms`. Never a
  body, a header, a device id, a token, an invite id or the client address (which is only the key of an in-memory
  rate-limit bucket). The Caddy proxy forwards `/api/app/*`, the relay included, without an access log.

```sh
curl -X POST http://localhost:8080/api/app/v1/relay/auth/challenge \
     -H 'Content-Type: application/json' -d '{"deviceId":"MFRGGZDFMZTWQ2LKNNWG23TPOA"}'
# {"error":"unknown_device"} until that device registered
```

### Development without Docker for the app

Requirements: Java 21, Maven 3.9+, Docker (for PostgreSQL and the Testcontainers tests).

```sh
cd nutri-track-bot
mvn verify                      # unit tests + Testcontainers integration tests (*IT)
```

To run the app from the IDE or with `mvn spring-boot:run`, start only the database
(uncomment the `ports` of `postgres` in `docker-compose.yml`, then `docker compose up postgres`) and
set `BOT_TOKEN` and `DB_URL=jdbc:postgresql://localhost:5432/nutri_bot`. For debugging, use a normal
"Application"/"Spring Boot" run configuration with main class `com.nutritrack.bot.NutriTrackBotApplication`.

### Configuration

All settings come from environment variables (`.env` with Docker Compose); see
[`.env.example`](.env.example) for the full list:

| Variable | Default | Meaning |
|---|---|---|
| `BOT_TOKEN` | — (required, except with `BOT_MODE=none`) | Token from @BotFather |
| `BOT_USERNAME` | looked up via `getMe` | Bot username |
| `BOT_MODE` | `polling` | `polling`, `webhook` (reserved, not implemented yet) or `none` |
| `DB_URL`, `DB_USER`, `DB_PASSWORD` | compose postgres | JDBC connection (`DB_NAME` also names the compose database) |
| `BOT_EXECUTOR_THREADS` | `8` | Parallel processing lanes |
| `SHUTDOWN_TIMEOUT` | `30s` | How long shutdown waits for in-flight updates |
| `SPRING_PROFILES_ACTIVE=json-logs` | off | JSON log lines |
| `FDC_IMPORT_SOURCES` | current FDC zips | What `docker compose run --rm importer` imports |
| `FDC_IMPORT_CACHE_DIR` | temp dir (`/data/import` in compose) | Download cache of the importer |
| `OFF_IMPORT_ENABLED`, `OFF_IMPORT_CRON` | `false`, `0 30 3 * * *` | Nightly Open Food Facts dump import |
| `OFF_LIVE_LOOKUP_ENABLED` | `true` | Last-resort live OFF lookup of unknown barcodes |
| `SCHEDULER_ENABLED`, `SCHEDULER_THREADS`, `SCHEDULER_POLLING_INTERVAL` | `true`, `4`, `10s` | Job scheduler of this instance (polling interval = reminder precision) |
| `REMINDERS_SENDS_PER_SECOND` | `20` | Global rate of scheduled sends |
| `REMINDERS_MAX_PER_DAY` | `3` | Bot-initiated messages per user and local day |
| `REMINDERS_QUIET_START`, `REMINDERS_QUIET_END` | `22:00`, `08:00` | Quiet hours in each user's local time (equal = none) |
| `REMINDERS_MAX_LATENESS`, `REMINDERS_SNOOZE` | `30m`, `30m` | Skip reminders later than this; snooze delay |
| `METRICS_LOG_CRON` | `0 5 6 * * *` | Daily aggregate metrics log line (UTC) |
| `LITE_ENERGY_DENSE_KCAL` | `250` | Energy-dense threshold, kcal per 100 g (lite mode; V8 migration and imports) |
| `LITE_OFFER_MIN_DAYS_OF_USE`, `LITE_OFFER_WINDOW_DAYS`, `LITE_OFFER_MIN_MISSED_DAYS` | `7`, `7`, `3` | When the one-time lite-mode offer is due |
| `INLINE_CACHE_SECONDS` | `30` | `cache_time` of inline-mode answers |
| `EXPORT_MAX_FILE_SIZE`, `EXPORT_FETCH_SIZE` | `45MB`, `500` | Largest exported file (bigger exports are split; max 50MB); rows per DB round trip |
| `MINIAPP_URL` | empty | Public HTTPS URL of the Mini App (`https://<domain>/app/`); set → "Open app" menu button and /settings button |
| `PUBLIC_DOMAIN` | `localhost` | Domain of the Caddy proxy (compose profile `https`); `MINIAPP_DOMAIN` is the old name and still works |
| `BACKUP_TIME`, `BACKUP_KEEP_DAILY`, `BACKUP_KEEP_WEEKLY` | `02:15` (UTC), `7`, `4` | The `backup` service: when the daily dump is made, how many copies stay |
| `CADDY_TLS` | empty | Empty: a Let's Encrypt certificate. `tls internal`: Caddy's own CA, for a rehearsal without a real domain |
| `POSTGRES_MEMORY`, `APP_MEMORY`, `IMPORTER_MEMORY`, `CADDY_MEMORY` | `1g`, `3g`, `3g`, `256m` | Memory limit of each container; the JVM uses 70 % of it for its heap. `APP_MEMORY=1g` is enough when the weekly refresh runs in the importer (`DATA_REFRESH_ENABLED=false`) |
| `MINIAPP_AUTH_MAX_AGE` | `24h` | Oldest accepted `auth_date` of Telegram initData |
| `MINIAPP_MAX_UPLOAD_SIZE`, `MINIAPP_DECODE_CONCURRENCY` | `10MB`, `2` | Scanner photo fallback: max upload; photos decoded at once |
| `APP_API_RATE_LIMIT_PER_MINUTE`, `APP_API_RATE_LIMIT_BURST` | `300`, `60` | App API: requests per client address (refill per minute, burst); `429` + `Retry-After` beyond |
| `APP_API_KEY` | empty (no check) | App API: static `X-App-Key` the app must send; filters casual scraping, **not** authentication |
| `APP_MIN_SUPPORTED_VERSION_CODE`, `APP_LATEST_VERSION_CODE` | `1`, the minimum | App API status: apps older than the minimum ask for an update and stop their food and relay calls; apps older than the latest show one line. The latest must not be below the minimum (the server refuses to start) |
| `APP_NOTICE_KEY` | empty | App API status: key of a notice text the app knows (`maintenance`) |
| `PRIVACY_CONTACT_EMAIL`, `PRIVACY_POLICY_DATE` | empty | The privacy policy page `/privacy`: contact address, and the day the reviewed policy takes effect (`YYYY-MM-DD`). The page is marked as a draft while one is empty |
| `APP_PACKS_DIR` | temp dir (`/data/packs` in compose) | Where the app's offline packs and their manifest live |
| `APP_PACKS_KEEP_VERSIONS`, `APP_PACKS_FETCH_SIZE` | `2`, `2000` | Versions kept per pack; rows per DB round trip while building a pack |
| `RELAY_MAX_REQUEST_SIZE`, `RELAY_PAGE_MAX_SIZE` | `6MB`, `4MB` | Coach relay: largest request body; ciphertext per page of `GET /messages` |
| `RELAY_MAILBOX_MAX_MESSAGES`, `RELAY_MAILBOX_MAX_SIZE` | `1000`, `32MB` | Coach relay: quota per mailbox (`mailbox_full` beyond) |
| `RELAY_MAX_TOTAL_BYTES`, `RELAY_SENDER_DAILY_BYTES`, `RELAY_SENDER_WAITING_BYTES` | `2GB`, `64MB`, `64MB` | Coach relay: ciphertext in all mailboxes together (`relay_full` beyond); bytes one device may store per day, UTC (`daily_quota` beyond); bytes one device may have waiting, not acked yet (`sender_full` beyond) |
| `RELAY_DEVICE_RETENTION`, `RELAY_UNUSED_DEVICE_RETENTION` | `180d`, `7d` | Coach relay: devices not seen for this long, and registered devices that never logged in, are deleted |
| `RELAY_MESSAGE_RETENTION`, `RELAY_INVITE_LIFETIME` | `30d`, `7d` | Coach relay: unacked messages deleted after; invites expire after |
| `RELAY_TOKEN_LIFETIME`, `RELAY_CHALLENGE_LIFETIME` | `1h`, `5m` | Coach relay: bearer token and login challenge lifetimes |
| `RELAY_CLEANUP_ENABLED`, `RELAY_CLEANUP_INTERVAL` | `true`, `1h` | Coach relay: recurring task `relay-cleanup` that applies the retention |
| `RELAY_RATE_LIMIT_PUBLIC_PER_MINUTE`, `RELAY_RATE_LIMIT_PUBLIC_BURST` | `30`, `10` | Coach relay: calls without a token per client address |
| `RELAY_RATE_LIMIT_DEVICE_PER_MINUTE`, `RELAY_RATE_LIMIT_DEVICE_BURST` | `240`, `60` | Coach relay: calls with a token per device |
| `RELAY_REGISTRATIONS_PER_DAY` | `20` | Coach relay: new devices per client address (IPv6: per /64) per day |
| `DATA_REFRESH_ENABLED`, `DATA_REFRESH_CRON` | `true`, `0 0 3 * * SUN` | Weekly data refresh inside the app (cron with seconds, UTC) |
| `FDC_DISCOVERY_URL` | FDC download page | Where new FDC releases are found (empty: only `FDC_IMPORT_SOURCES`) |
| `DATA_REFRESH_OFF_ENABLED` | `true` | The refresh also imports the Open Food Facts dump |
| `MANAGEMENT_ENDPOINTS` | `health,foodlog,datarefresh` | Actuator endpoints on the localhost-only port |

### Deployment

**From an empty VPS to a running service: [docs/deploy/RUNBOOK.md](docs/deploy/RUNBOOK.md)**, with
[`deploy/production.env.example`](deploy/production.env.example) as the `.env`. Production runs without the Telegram
bot (`BOT_MODE=none`); the bot can be turned on later.

GitHub Actions ([`.github/workflows/ci.yml`](.github/workflows/ci.yml)) runs `mvn verify` and the Mini App build
check on every pull request. On a push to `master` it builds the image and pushes it to GHCR; when the repository
**variable** `DEPLOY_ENABLED` is `true` it also deploys it to the VPS over SSH (`docker compose pull && docker compose
up -d`). The server needs Docker, a directory with `.env` and these repository **secrets**: `VPS_HOST`, `VPS_USER`,
`VPS_SSH_KEY`, `VPS_DEPLOY_PATH`, optionally `GHCR_READ_TOKEN`. Every service has a memory limit, a healthcheck (the
one-off importer has none) and log rotation (5 files of 10 MB).
The one-time move from AWS Lambda is described in [docs/cutover.md](docs/cutover.md).

#### Backups

The service `backup` ([`deploy/backup.sh`](deploy/backup.sh)) dumps the database every day into the `backups` volume,
keeps 7 daily and 4 weekly copies and logs one line per run (`docker compose logs backup`). It is a container of its
own, so a stopped or broken app does not stop the backups. [`deploy/restore.sh`](deploy/restore.sh) puts a dump back.

- **What it protects:** the coach relay (device ids, public keys, waiting ciphertext, open invites), the bot's users
  with their diaries and recipes if the bot is ever turned on, the state of the weekly refresh, and the food table with
  its ids (the apps and the offline packs refer to them; a new import would number the foods differently).
- **What is left out:** the rows of `off_product` (Open Food Facts) and the importer's staging tables, and the offline
  packs. One `--refresh-data` after a restore loads and builds them again.
- The copies are on the server's own disk. Fetch them to another computer too: [RUNBOOK, "Backup and
  restore"](docs/deploy/RUNBOOK.md).

#### Checks

[`deploy/check.sh`](deploy/check.sh) prints the health of every service, the certificate's remaining days, the disk use
of every volume, the last refresh, the published packs, the last backup and the relay's devices and bytes. When
something needs attention it says so in the first lines and exits with 1; with `--quiet` it prints only then, which is
what a cron job wants. It needs nothing outside the server ([RUNBOOK, "Checks"](docs/deploy/RUNBOOK.md)).

#### Weekly data refresh on the server

**After a deploy the weekly data refresh is on by default** (`DATA_REFRESH_ENABLED=true`): every Sunday at
03:00 UTC (`DATA_REFRESH_CRON`) it runs **inside the bot's container** ([App API](#app-api)). Plan for what
it costs:

- **Open Food Facts: a download of about 14 GB whenever the dump changed.** Open Food Facts regenerates the
  dump daily, so in practice that is every week. It is streamed and not stored on disk, but it is 14 GB of
  traffic and a long import, running next to the bot's normal work.
- **FDC Branded: about 2 GB of RAM for a few minutes when a new Branded release is out** (roughly monthly),
  for the GTIN deduplication, plus a ~450 MB download kept in the `import-cache` volume (the previous release
  is deleted). The other FDC datasets and the pack build are small (the packs are built with bounded memory).
  The image runs Java with `-XX:MaxRAMPercentage=75 -XX:+ExitOnOutOfMemoryError`: on a server with too little
  memory the bot's container is killed and restarted in the middle of the import. The Branded data stays
  as it was and no pack is published, but the bot is down for that moment. The refresh is not repeated at
  once, only at its next scheduled time.

On a small server, **move the refresh out of the bot into the importer container**, started by the host's
cron. The importer is a separate, short-lived container with the same image; it shares the `import-cache`
and `packs` volumes with the bot, so the packs it publishes are served at once.

1. In `.env` on the server: `DATA_REFRESH_ENABLED=false` (then `docker compose up -d`). The job in the bot
   now does nothing.
2. In the crontab of the deploy user (`crontab -e`), with `VPS_DEPLOY_PATH` as the directory:
   ```cron
   # Sunday 03:00 (the host's time zone): new FDC releases, Open Food Facts dump, app packs
   0 3 * * 0  cd /path/to/deploy && docker compose run --rm -T importer --refresh-data >> refresh.log 2>&1
   ```
   The command exits with a non-zero code when the run failed (or another refresh is still running) and
   logs the same summary line as the scheduled job. `-T` is needed because cron has no terminal.
3. Check the result at any time: `curl http://localhost:8080/actuator/datarefresh` on the server (last run,
   its datasets, the published packs), or the table `nutri_bot.data_refresh_run`.

Every run ends with one status line in the log, however it was started:
`data-refresh status=success run=12 trigger=manual duration_s=4210 imported=fdc_branded,off downloaded_bytes=…
packs=branded:2026-12-27.1:…,off_us:… database_bytes=…` (`status` is `success`, `unchanged` or `failed`; a failed run has
`error="…"` at the end).

To leave Open Food Facts out of the refresh altogether (FDC and the packs only): `DATA_REFRESH_OFF_ENABLED=false`.
Only one refresh runs at a time, whichever way it was started.

## How to Contribute to This Project
Find a task in the GitHub list of issues, code it, push it, and wait for approval. If you find something else you want to improve or fix, create an issue and code it.

## Architecture Explanation

The bot is a Spring Boot 3 application (Java 21) that receives Telegram updates by **long polling** and
stores data in PostgreSQL (schema `nutri_bot`, migrations in
`nutri-track-bot/src/main/resources/db/migration`, applied by Flyway at startup).

```
Telegram ──getUpdates──▶ NutriTrackPollingBot ──▶ UpdateDispatcher ──▶ ChatOrderedExecutor (lane = chatId mod N)
                                                                              │
                                                                              ▼
                     CountCaloriesBot ◀── reply ── StepService ◀── StepFactory ◀── UpdateProcessor
```

**Transport-agnostic core — `UpdateProcessor`.** For every update it does three things:

- **Request parsing:** the Telegram `Update` is turned into `CustomUpdate` (user, chat, text or button data, locale).
- **User identification:** the user and their current step (`UserStep`, stored in `users.step`) are loaded.
- **Service invocation:** the `StepService` for that step runs and returns the reply, which is sent through
  `CountCaloriesBot`. User mistakes are answered with a hint, other errors with a server error message;
  nothing escapes into the polling loop.

**Per-user ordering.** A step reads and then writes the user's state, so two updates of the same chat must
never run at the same time. `UpdateDispatcher` puts every update on `ChatOrderedExecutor`: `N` single-thread
lanes, the lane chosen by `chatId mod N`. Updates of one chat run one after another in arrival order;
different chats run in parallel. Anything else that messages a user (e.g. future reminders) must use the same
executor. On shutdown polling stops first, then in-flight updates finish, then the database pool closes.

**Steps.** A "step" is every available function in this bot, whether a command like `/start` or a keyboard
button like `Preparing`. Each step is a `StepService` bean that declares its `UserStep` via `step()`;
`StepFactory` maps steps to services. Each step can lead to a complete action and a message to the user, or
to another step, creating a sequence. For example:

- **Complete Step:** Command `/start`. The user receives the start message based on their chatId and language
  settings from the `CustomUpdate#locale` field. No need to save the step or anything in the database.
- **Multi-step:** New recipe. The bot guides the user through naming, ingredients and weighing, saving the
  necessary information in the database and updating the user's step. The next interaction continues from
  the previous step: `STEEPLES` → `SteplessServiceImpl`, `RECIPE_NAMING` → `RecipeNamingStep`,
  `RECIPE_INGREDIENTS` → `RecipeIngredientStep`, `RECIPE_WEIGHT` → `RecipeWeightStep`, and so on.

Commands (`/start`, `/help`, `/cancel`, `/delete`, `/food`, `/today`, `/settings`, `/cookware`, `/reminders`,
`/week`, `/export`) are `CommandHandler` beans selected by `CommandHandlerFactory`.

**Food diary** (`diary` package): `DiaryInputParser` (text → food request or quick add), `FoodMatchPicker`
(confident match or result list), `DiaryService` (logging with nutrient snapshots, repeat, copy, saved meals,
undo, edits) on `DiaryRepository` (`JdbcTemplate`), `UserProfileService` (`user_profile`: language override,
time zone, g/oz; created on the first update by `UpdateProcessor`, which also applies the language). Telegram
screens live in `diary/bot`: the main menu routing is in `SteplessServiceImpl` (photo → barcode → menu buttons →
Preparing/Eating of old keyboards → `↻` recent foods → free text), inline buttons use the features `log` (draft card), `diary`
(today screen, editor, undo, copy, save), `rep` (Recent) and `set` (settings); the text-input steps are
`SETTINGS_TIMEZONE` and `SAVED_MEAL_NAMING`.

**Batch recipes** (`recipe` package): `RecipeMath` (pure formulas: totals, tare, per 100 g cooked,
raw-equivalent, fractions, yield), `RecipeService` (versions draft → cooking → ready, cook again, edit, cancel,
portions; logs through `DiaryService.logRecipe`), `RecipeRepository` (`JdbcTemplate`; `recipe`,
`recipe_version`, `recipe_ingredient`, `cookware`, `user_yield`, `recipe_pending`), `RecipeSearchProvider`
(the `UserFoodSearchProvider` that puts the user's recipes first), `WeightInput` (typed weights in g/oz/kg/lb).
Telegram screens in `recipe/bot`: callback features `rcp` (recipes) and `ckw` (cookware), steps
`RECIPE_NAMING`, `RECIPE_INGREDIENTS`, `RECIPE_RAW_WEIGHT`, `RECIPE_WEIGHT`, `RECIPE_PORTION`,
`COOKWARE_INPUT`, `RECIPE_COOKWARE_INPUT`.

**Barcode scanning** (`barcode` package): `BarcodeImageDecoder` + `ImageVariants` (ZXing, in memory),
`TelegramFileDownloader` (`BotApiFileDownloader` via `getFile`; tests use a fake with local bytes; nothing to
download with `bot.mode=none`), `BarcodeRepository` (`barcode_pending`, user products), `label/` (`AtwaterCheck`,
`LabelInput`, `ServingInput`, `UserProductService`, `ProductContribution`), `bot/` (`BarcodeBotService`: photo →
card; callback feature `bc`; steps `BARCODE_DIGITS`, `BARCODE_AMOUNT`, `PRODUCT_NAME`, `PRODUCT_SERVING`,
`PRODUCT_VALUES`). Products of any source are logged through `food/product` (`ProductRef` = food id or
`o<barcode>`, `ProductCatalog`, `Product` with label serving and package size) and the diary draft card
(`log:d:<item>_<amount>[s]_<meal>`, `s` = servings). Flyway `V6`.

**Reminders and weekly report** (`scheduler`, `reminder`, `report`, `stats` packages): `JobScheduler` (db-scheduler
on `scheduled_tasks`, a `SmartLifecycle` that stops before the chat executor), `SendRateLimiter`;
`ReminderJobs` (task `reminder` per user and kind, one-time `reminder-snooze`: rate limiter → user's lane →
`ReminderService.fire` → reschedule via `ReminderPlanner`/`ReminderTimes`), `ReminderPolicy` (pure skip rules:
off, quiet hours, stale, weekend, once per day, daily cap, meal logged, nothing to show), `ReminderScheduling`
(syncs a user's jobs after every settings or time-zone change), `ReminderRepository` (`reminder_settings`,
`bot_message_log`); Telegram screens in `reminder/bot` (callback feature `rem`, step `REMINDER_TIME`);
`report/` (`WeeklyAggregator` pure, `ReportRepository`, `WeeklyChart` with XChart, `WeeklyReportService`, `/week`);
`stats/` (`FoodLogMetrics` over `user_day_stats`, actuator endpoint `foodlog`, daily `food-log-metrics` job).
`CountCaloriesBot` sends photos and throws `BotBlockedException` for Telegram 403.

**Lite mode and yields** (`lite`, `yields`, `food/rawcooked` packages): `LiteProperties`, `LiteOfferRule` (pure
offer rule), `LiteModeService` (mode switch, atomic one-time offer claim over `user_day_stats`), `LiteBotService`
(offer appended to /today, reminders and the summary), `LiteCallbackHandler` (`lite`); lite lists come from
`DiaryRepository` (`energy_dense` per repeat candidate) via `DiaryService.recent/frequent(userId, lite)`.
`YieldFactors` (pure priority and median), `YieldConversionService` (target raw/cooked foods, factor, arithmetic),
`UserYieldRepository`; `YieldTextParser` (pure), `yields/bot` (`YieldBotService`, `YieldCallbackHandler` `yld`,
steps `YieldFactorStep`, `YieldRawWeightStep`). Flyway `V8`.

**Food database** (`food` package): `fdc/` imports FDC CSV releases (`FdcImporter`: CSV → `stg_fdc_*` via COPY
→ upsert into `food`, `food_nutrient_source`, `food_portion`, `food_barcode`, `branded_serving`; then
Foundation overrides, `raw_cooked_pair`, aliases, brand words); `off/` the Open Food Facts dump, nightly job
and rate-limited live client; `search/` `FoodSearchService` (user foods via `UserFoodSearchProvider` — plugged
in by prompts 03/04 — then generic foods, branded only for brand words or "packaged") and
`BarcodeLookupService` (FDC → user products → OFF table → live OFF → not found); `rawcooked/` `RawCookedService`; `bot/` the
`/food` command, `food:card:<id>` buttons and the card texts used by barcode replies. These use `JdbcTemplate` with SQL in the
repository classes.

**Inline mode** (`inline` package): `UpdateProcessor` hands `inline_query` updates straight to
`InlineSearchService` (no parsing into `CustomUpdate`, no user/step/profile writes; the profile is only read via
`UserProfileService.find`) and sends the `answerInlineQuery` (`InlineQueryResultArticle` per result, ids
`r<recipeId>`/`f<foodId>`). They still run on `ChatOrderedExecutor`, on the lane of the user id (an inline query
has no chat), i.e. ordered with the user's private chat. `chosen_inline_result` updates are ignored.

**Inline buttons of new features** use namespaced callback data `<feature>:<action>:<id>` (max 64 bytes, see
`CallbackData`) and are handled by a `CallbackHandler` bean for that feature; other callback data goes to the
step machine as before.

**Packages:** `core` (processor, dispatcher, executor, callbacks), `telegram` (long polling, startup, config),
`service` (steps, commands, messages, keyboards), `repository` (users; SQL in `resources/sql/queries.sql`,
HikariCP connections), `food` (food database, see above), `diary` (food diary, see above), `recipe` (batch
recipes, see above), `barcode` (scanning, see above), `config`.
