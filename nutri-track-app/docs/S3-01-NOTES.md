# S3-01 notes: dry/cooked logging, volume servings, OFF ingredients, lite mode

## Summary

_Updated after each part. Latest update: part 5 (small items) done. Since then (2026-12-16) the five app PRs are merged into `mobile-app`; the server PR #34 is still open. The phone checks of S3-01 are in `S3-02-NOTES.md` and issue #39._

### PRs (stacked, into `mobile-app`; #33, #35–#38 merged on 2026-12-16, #34 into `master` open)

| Part | PR | Branch | Base | CI |
|---|---|---|---|---|
| 1. Log by dry or cooked weight | [#33](https://github.com/balmasov/nutri-track-bot/pull/33) | `feature/app-dry-cooked-logging` | `mobile-app` | green (PR check) |
| 2. Volume servings, opening unit | [#35](https://github.com/balmasov/nutri-track-bot/pull/35) | `feature/app-volume-servings` | #33 | green ([run](https://github.com/balmasov/nutri-track-bot/actions/runs/49582001960), started by hand) |
| 3. Open Food Facts products as ingredients | [#36](https://github.com/balmasov/nutri-track-bot/pull/36) | `feature/app-off-ingredients` | #35 | green ([run](https://github.com/balmasov/nutri-track-bot/actions/runs/49582011369), started by hand) |
| 4. Lite mode | [#37](https://github.com/balmasov/nutri-track-bot/pull/37) | `feature/app-lite-mode` | #36 | running ([run](https://github.com/balmasov/nutri-track-bot/actions/runs/49583979078), started by hand); local green |
| 5. Small items | [#38](https://github.com/balmasov/nutri-track-bot/pull/38) | `feature/app-stage3-small` | #37 | see below; local green |
| 2. Server: no gram portion for an ml serving | [#34](https://github.com/balmasov/nutri-track-bot/pull/34) | `fix/fdc-ml-serving-portion` | **`master`** | green (PR checks; `mvn clean verify` locally) |

Local app CI on every branch: BUILD SUCCESSFUL, 0 skipped tests (564 → 584 → 596 → 602). The stacked PRs show
no checks on GitHub because `app-ci.yml` only runs on PRs into `mobile-app`/`master`; their runs were started with
`workflow_dispatch` (open question 25).

### Hand tests for the phone (not connected during this run)

1. **Dry rice:** Add food → "rice 70g dry" → raw rice. The sheet shows "I weighed it: raw | cooked" on raw,
   "70 g raw ≈ 189 g cooked" (the number follows the factor in use) and the factor line with Change. Log. The diary
   row says "70 g raw".
2. **Cooked rice:** "rice 200g cooked" → cooked rice. The sheet opens on cooked: "200 g cooked ≈ … g raw"; the
   calories are those of the raw grams (about 270 kcal at ×2.7, not 260 kcal of 200 g cooked rice).
3. **Change:** on the factor line → My yields for rice → Enter both weights 100 / 700 is refused ("That makes ×7,
   outside 0.2 to 5"); 100 / 250 is saved; Back → the sheet is still open, with the typed number, and the new
   factor.
4. **No factor:** a food with a pair but no reference factor (none in the shipped data; on the emulator one pair's
   factor was set to NULL by hand) → "We don't have a cooking factor for this food yet." → cooked can't be logged
   ("To log it by its cooked weight, …") → Enter both weights 70 / 182 → the conversion line appears → Log. My
   yields lists the food.
5. **Recent and repeat:** Recent shows "200 g cooked"; tapping it opens the sheet on cooked 200 g; "+" logs 200 g
   cooked again with today's factor.
6. **Edit:** tap the cooked rice entry → switch to raw → "200 g raw ≈ 520 g cooked", Save → the entry is raw rice
   200 g; Undo brings back the cooked entry.
7. RU and EN at 200 % font for 1–6; TalkBack reads "I weighed it", the chips, and "Change the cooking factor of …".
8. **Maple syrup, first scan and again (issue #32):** with the app's server reachable and the product not on the
   phone, scan maple syrup → the sheet opens on **1 serving**, units "ml · serving · package" (no g/oz), "1 serving =
   4 Tbsp · 60 ml". Log. The diary row says "1 serving (60 ml)". Scan it again (now on the phone): 1 serving again.
   Recent: "1 serving (60 ml)"; tapping it opens on 1 serving; "+" logs 1 serving again.
9. **ml amounts:** on the maple sheet tap ml, type 30 → 105 kcal; the diary says "30 ml"; the entry sheet edits it in
   ml. In oz mode it still says ml.
10. **Recipe with maple syrup:** Recipes → New recipe → Add ingredient → maple syrup: "This label gives a volume, not
    a weight…", Add stays off; Type the weight of one serving → weigh a 60 ml serving (about 80 g) → the sheet
    offers g and oz; 80 g adds an ingredient of 80 g with about 210 kcal.
11. **Old entries:** the phone's first maple syrup entry (stored as 60 with no unit) says "60 ml" after the update
    (migration 6), the second "1 serving (60 ml)".
12. EN at 200 %: Recent rows with "1 serving (60 ml)" keep the name readable (the amount wraps).

13. **Open Food Facts product as an ingredient:** Recipes → a recipe → Add ingredient → scan a product the phone gets
    from Open Food Facts (not FDC Branded; e.g. typed `5449000000996` or `071012001385`). The sheet says "Open Food
    Facts" and "Adding it copies this Open Food Facts product to My products…"; Add → the ingredient is in the recipe;
    My products lists it with "Open Food Facts (ODbL), copied to My products" and its barcode. Scan it again: the sheet
    shows the copy (no second copy in My products). Recent: an Open Food Facts row can be added with "+".
14. **A drink from Open Food Facts** ("1 portion (330 ml)"): units ml and serving, no g; as an ingredient "Type the
    weight of one serving" (weigh a can) → g and oz appear; the diary of a logged can says "1 serving (330 ml)".
15. Edit the copy in My products (name, values) and check that the recipe's next ingredient uses the edit, and that
    the barcode still finds the copy.
16. **Lite mode:** More → Settings → What to track → "Lite: calories and protein". The diary summary shows calories
    and protein only; Goals has kcal and protein; the week report kcal and protein. Add food → Recent and Frequent
    say "Lite mode: foods with 250 kcal or more per 100 g…" and list only those; the search finds everything. A
    recipe's Add ingredient is not filtered. Switch back to Full: everything is back.
17. **The offer:** on a phone used for more than a week with 3 or more of the last 7 days empty, the diary shows
    "Want a lighter way to log?" once. Try lite → lite mode; or No thanks. It never comes back, also not after a
    restart or after restoring the backup on another phone.

### Open questions (most important first)

1. **Maple syrup's first entry in grams: root cause found for Recent and search, not reproduced for the first scan.**
   `AmountUnit.initial` put the last amount before the label serving and Recent passed only grams, so maple syrup
   opened from Recent (and the search with a last amount) on "60 g", while the first scan opened on 1 serving. On
   the phone the first entry (60, no servings) came from the scanner, 6 s before the reopened one; today's build
   opens a first server scan and a later scan both on 1 serving (screenshots `stage3/` and the emulator check). The
   only scanner path to "60 g" left is switching the unit chip to g by hand. Decided: one opening rule for every way
   in (see the opening rule below), with the test `aLabelProductOpensOnOneServingWhateverWasLoggedLast` that fails on the old rule. Please
   recheck the first scan on the phone (hand test 8).
2. **Server PR #34 changes the bot too:** maple syrup and other ml label products lose their default portion, so
   the bot's "maple syrup 2" (a count × the default portion) no longer counts 2 × 60 "g"; the label serving
   buttons stay. Confirm this is wanted for the bot as well.
3. **Three questions from the overnight notes still need you** (part 5 table): the address of a published privacy
   policy, the CSV separator for Russian Excel, and whether a bare number in search ("oatmeal 60") means grams.
4. **Open Food Facts drinks were counted in grams** (found during part 3 on the emulator: Coca-Cola's "1 portion
   (330 ml)" opened as "330 g"). Decided: an Open Food Facts product whose serving text is a volume is measured in
   ml (Open Food Facts gives a drink's values per 100 ml and its serving quantity in ml); without a serving text it
   stays in grams, because nothing says otherwise. Entries of such drinks logged before this build keep the unit g
   (migration 6 looked only at the food table; the calories are right, only the word is). Confirm, or ask for a
   one-time fix of those entries.
5. **The energy-dense threshold is 250, not 400.** The app's default was 400 (with a comment calling it the bot's
   default); the bot's `LITE_ENERGY_DENSE_KCAL` defaults to 250. Decided: 250 from the build setting
   `LITE_ENERGY_DENSE_KCAL` (Gradle property or environment, like `APP_API_BASE_URL`), and the offer rule from
   `LITE_OFFER_MIN_DAYS_OF_USE`/`_WINDOW_DAYS`/`_MIN_MISSED_DAYS` (7/7/3), the bot's names and defaults. Recent and
   Frequent now decide "energy-dense" when they are read, from kcal per 100 g, so a changed threshold applies to
   every food at once (the stored `food.energy_dense` flags were computed with the old threshold). Confirm.
6. **ml stays ml, also in oz mode** (no fl oz conversion), and a weight typed for an ml product with a known serving
   weight is logged in ml (the product's values are per 100 ml), so the diary shows "30 ml" after typing 40 g.
   Decided because the entry's snapshot and edits work in the basis unit; confirm or ask for "40 g" in the diary.
7. **Which food a cooked log stores.** Decided: the food of the state the user weighed (cooked rice when weighed
   cooked, raw rice when weighed raw), with the grams as typed, the other state's grams, the factor and its source,
   and the raw food's values for the raw grams. The bot stores the cooked food with converted grams when the user
   types raw; the app keeps what was typed, because the entry sheet edits that number. Confirm or change.
8. **Edit uses today's factor.** Decided: changing the amount or the state of a weighed entry converts it with the
   factor in use at the time of the edit (the user is correcting the entry with what the app knows now); if the
   user deleted their factors since, the factor the entry was logged with is kept. Undo restores the entry exactly.
   Plain +/− steps scale the snapshot and the other state's grams together (no new factor). Confirm or change.
9. **Foods without a pair can't start a factor from the sheet.** UX 3.3 shows the switch "only when the food has a
   raw/cooked pair" (or, per the prompt, a factor of the user's own). A raw food without a pair (salmon) therefore
   shows no switch until the user cooks it once as a one-ingredient recipe. Showing the switch on every raw food
   would put "raw | cooked" on bananas. Decided: keep the rule; confirm, or allow a switch for raw/dry foods of
   chosen kinds (that needs a food-group signal in the data, which the app does not have).
10. **The opening rule.** Decided, as the prompt says: a label product opens on 1 serving even when the user logged
    2 servings or 45 ml last time; a product without a serving on the amount logged last, else 100 g (3.53 oz in oz
    mode) or 100 ml; Recent and Repeat on what was logged, servings as servings. A weight typed in the search
    ("maple syrup 60g") for a product without a known weight opens as usual (1 serving), because the app may not
    turn grams into ml. Confirm.
11. **The copy of an Open Food Facts product** is a product of the user's (`food.source = user`) with
    `food_barcode_user.origin = 'off'` (new column, migration 7, app only, not in the packs). It is made only when
    the product is added as an ingredient (or its serving weight is typed there), not when the sheet opens. It is a
    snapshot: a later Open Food Facts update does not change it, the user can edit it in My products. Undo of the
    ingredient keeps the copy. Confirm.
12. **Draft recipes that already had an ml product as an ingredient** (allowed before, counted as grams) now show
    "–" for that ingredient until its serving is weighed; ready versions keep their stored totals. Decided because
    the old numbers were per 100 ml × "grams"; confirm.
13. **The offer is claimed when it is shown** (as the bot claims `lite_offered_at` when it sends it): if the user
    leaves the diary without answering, it does not come back. Decided because the prompt says "shown once ever";
    confirm, or ask for "until answered".
14. **The weight of a serving** is one number per product (`serving_weight`), from the label when it prints both
    ("1 tbsp (15 g / 14 ml)") or typed by the user (needed for recipes). It unlocks g/oz on the sheet everywhere, not
    only in recipes. Editing the product's serving drops a typed weight unless the serving stays the same. Confirm.
15. **Saved meals of a weighed entry** keep the raw food and the raw grams (what the values are), so the meal logs
    the same calories but appears as the raw food. Decided because a saved-meal item has no state column; confirm,
    or ask for the state to be kept in saved meals too.
16. **A product the user typed from the label with the same barcode** is reused as the ingredient (no copy), because
    the barcode lookup finds it first anyway. Confirm.
17. **Recipe ingredients are not filtered by lite mode**, because the filter is about quick logging, and a recipe
    needs every ingredient. Confirm.
18. **The lite note on Recent and Frequent** ("Lite mode: foods with 250 kcal or more per 100 g. All foods are in
    the search.") says what the list shows and where the rest is, with no judgment. The offer text says the same
    ("the foods with the most calories per 100 g"). Confirm the wording, EN and RU.
19. **Recent and Frequent in the ingredient picker** now offer Open Food Facts rows too (copied on add), not only
    foods. Confirm.
20. **A label with both a volume and a weight** keeps the unit it uses last, as before ("1 cup (250 ml / 258 g)" is a
    258 g serving); only an ml serving keeps the printed weight. Confirm.
21. **CSV:** for an ml entry the `grams` and `ounces` cells stay empty and the amount goes into a new last column
    `ml` (the bot's table has no such column). Confirm.
22. **CSV:** four columns at the end (`weighed_as`, `other_state_grams`, `yield_factor`, `yield_source`). The bot's
    table doesn't have them; columns were appended so that a reader of the old layout still works. Confirm.
23. **"Measured when cooked" for Enter both weights.** A pair of weights saves a measured factor (no recipe), and My
    yields counts it among "cooks counted". Decided: same priority as a cooked recipe (the user measured it); the
    wording is unchanged. Confirm or ask for a separate wording.
24. **The state word stays in the search text** ("rice cooked"), because "сухое молоко" (powdered milk) and "сыр"
    (cheese) contain state words; the state only matters for a food with a pair. Decided; confirm.
25. **CI of stacked PRs**: `app-ci.yml` runs only on PRs into `mobile-app` or `master`, so I ran it by hand on each
    stacked branch (part 5). Decided not to widen the trigger; confirm, or ask for all branches.

### Found and not reproduced

- Once, right after a cold start, the Add food screen opened blank (bottom bar only) after a tap that landed while
  the database was migrating; Back left the app. It did not happen again in about 20 tries. Listed in case the
  phone shows it.

## Part 1: log a single food by dry or cooked weight

**What changed**
- Amount sheet (`ui/addfood/AmountSheet.kt`, `WeighedPart.kt`): "I weighed it: dry/raw | cooked" for a food with a
  raw/cooked pair or a factor of the user's; the word comes from the food's own state (`PrepState.DRY` → "dry",
  everything else "raw", as the bot does). It opens on: a Recent/repeat entry's state, a state typed in the search,
  the state last used for this food (`WeighPreferences`, remembered on Log), else the opened food's own state.
  Switching changes the state, never the typed number. Conversion line "70 g dry ≈ 189 g cooked" (live), factor
  line "×2.7 · your measurement, Nov 12" / "your factor" / "USDA reference" with Change. No factor: "We don't have a
  cooking factor for this food yet." with Enter both weights and Type a factor; out-of-range factors and pairs are
  refused with the range from `YieldMath.MIN_YIELD/MAX_YIELD`.
- Change opens **My yields for this food** (new route `MyYieldOf`, `ui/recipes/MyYieldScreen.kt`): the factor in
  use, measured count, a typed factor that measured ones outrank, Enter both weights, Type a factor, Forget, with
  Undo. The Add food sheet survives the trip (its request is saveable now).
- Domain (`shared`): `DiaryService.weighed`, `logWeighed`, `changeWeighed`, `weighedEntry`; repeat re-converts with
  today's factor; copies keep the snapshot; `MyYieldsService.addMeasured` (a measured factor without a recipe);
  `YieldRepository.saveMeasured` takes a null recipe.
- Storage: migration `5.sqm` (schema 5 → 6) adds `diary_entry.weighed_as`, `other_grams`, `yield_factor`,
  `yield_source`; schema snapshot `5.db`. Backup: four optional fields in the entry rows (no format bump; old files
  restore as ordinary entries, older apps ignore the fields). CSV: four columns at the end.
- Search: "rice 200g cooked", "рис 70 г сухого", "70 g dry rice → cooked" open the sheet on that amount and state
  (`TypedShortcut` + `YieldTextParser`); only a typed weight unit makes an amount.
- Diary row, Recent and the entry sheet show "200 g cooked"; the entry sheet changes the state and the grams.

**Tests:** `DiaryWeighedTest` (pair with factor, cooked side, dry vs raw, own factor without pair, measured >
typed > reference, implausible pairs, oz, repeat with today's factor and without a factor, edit + Undo, steps,
copies, saved meals), `DiaryWeighedMigrationTest` (5 → 6 on the real snapshot, schema equals a new install),
`BackupServiceTest` (a weighed entry round-trips), `DiaryCsvExportTest`, `WeighInfoTest`, `TypedShortcutTest`.

**Emulator (Pixel 7 API 35, 2026-12-15):** hand tests 1–7 above, done; screenshots `stage3/74`–`83`.
Local CI: 564 tests, 0 skipped, 0 failed.

## Part 2: volume servings and the opening unit (issue #32)

**Where ml turned into g.** In the app: `DiaryService.productEntry` stored 1 serving of a per-100-ml product as
`grams = 60` with no unit, and every display, the CSV and the entry sheet showed it as "60 g" (the calories were
right). On the server: the FDC Branded importer (and the bot's label form) also wrote the 60 ml label serving as a
`food_portion` of 60 g, which reached the app's packs; the app does not use portions for amounts, so the app is
robust to that data, and PR #34 into `master` stops writing them and removes the old rows (V10).

**What changed**
- Entries keep their unit: `diary_entry.amount_unit` ('g' or 'ml'), migration `6.sqm` (schema 6 → 7) backfills it from
  the food's basis unit; a backup without it gets the same on restore. Copy, repeat and +/− keep it.
- The diary, Recent, the entry sheet and the first-run card show "60 ml" and "1 serving (60 ml)" (plural forms in RU,
  "1,5 порции" for fractions); the entry sheet edits an ml entry in ml. Week report, copy and saved meals add up
  only calories and macros (checked); saved meals log again through the product, which knows its unit.
- The amount sheet offers ml, serving and package for a product measured by volume; g and oz only when the weight
  of a serving is known (`serving_weight`: printed on the label, or typed by the user). Nothing guesses a density.
- One opening rule (`AmountUnit.initial`, `Opening`): Recent/Repeat → what was logged; typed weight → that weight
  (when the product can be weighed); label product → 1 serving; else the last amount, else 100 g / 100 ml.
- Recipes: a product without a weight can't be an ingredient; the sheet says so and offers "Type the weight of one
  serving". With it, the ingredient is added in grams and the recipe counts its values per 100 g from that weight
  (`Recipe.sq` `ingredients`); without it, its values are unknown ("–").
- Label form: "1 tbsp (15 g / 14 ml)" keeps the 15 g; an ml serving no longer gets a "1 serving" portion.
- CSV: `grams`/`ounces` empty for an ml entry, new last column `ml`.
- List rows: the trailing amount is at most 144 dp wide, so at 200 % font a long amount wraps instead of squeezing
  the name (found on the emulator with "1 serving (60 ml)"). RU "Записать ещё раз: …" (the old "Записать 1 порция
  (60 мл) ещё раз" did not read).

**Tests:** `DiaryVolumeTest` (servings and ml logged as ml, per-100-ml values, repeat/copy/steps keep the unit,
Recent, last amount, the serving weight, recipes with and without it, a label with both), `DiaryVolumeMigrationTest`
(6 → 7 on the real snapshot, schema equals a new install), `OldBackupRestoreTest` (a backup without units,
serving weights round trip), `DiaryCsvExportTest`, `LabelInputsTest`, `AmountUnitTest` (the opening rule for every
way in, with the maple regression; ml and g-of-a-volume units). Server: `MlServingPortionIT`.

**Emulator (Pixel 7 API 35, 2026-12-15), with the local server:** the old maple entry became "1 порция (60 мл)"
after the migration; a first scan from the server and a second scan both open on 1 serving; Recent opens on 1 serving
(it opened on "60 г" before); the recipe block, Type the weight (80 g) → g/oz offered → 80 g = 210 kcal; EN at 200 %.
Screenshots `stage3/84`–`90`. Local CI: 584 tests, 0 skipped, 0 failed.

## Part 3: Open Food Facts products as recipe ingredients

**What changed**
- The ingredient picker (scanner, Recent, Frequent) takes an Open Food Facts product. Adding it copies it into the
  user's products, the tables of Add from label (`UserProductService.ingredientFood`): name, brand, values per 100 g
  (fibre, sugars and sodium too), the label serving and package, the barcode in `food_barcode_user` with the new
  `origin = 'off'` (migration `7.sqm`, kept in the backup). Picking it again reuses the copy; the barcode lookup
  finds the copy first (own products come first, unchanged).
- The sheet says "Open Food Facts" and that adding copies it; the copy says "Open Food Facts (ODbL), copied to My
  products" on the sheet and in My products. The ODbL notice in Food databases is unchanged.
- The "refused" path is gone: `ScannerStep.NotAnIngredient`, `ScannerState(forIngredient)` and the string
  `scanner_not_ingredient` (EN, RU).
- Part 2 for Open Food Facts: a drink whose serving text is a volume is measured in ml (it was "330 g"); as an
  ingredient it needs the weight of a serving, typed on the sheet, which copies it first and keeps the weight on the
  copy. A printed weight ("1 tbsp (15 g / 14 ml)") is kept.
- My products and search results say "100 мл" in Russian (the unit was the literal "ml").

**Tests:** `OffIngredientTest` (copy with its values, serving, package and barcode; reuse; the lookup finds the copy;
a typed product with that barcode is used as it is; a food is its own ingredient; no serving; the copy as an
ingredient; a drink in ml that needs a weight; a printed weight; the origin in the backup), `OffOriginMigrationTest`
(7 → 8 on the real snapshot), `ScannerStateTest` (an Open Food Facts product opens the sheet), `IngredientPickerTest`.

**Emulator (2026-12-15), local server:** Coca-Cola (typed barcode) as an ingredient in RU: ml and serving only, the
volume note; 340 g typed for a can → copied (origin off, serving weight 340 g) → g and oz appear → 1 can added as
340 g, 145 kcal; scanned again → the copy, still one product; My products shows the source line. EN at 200 %:
bread flour (30 g serving) → the copy note → Add → copied with a "1 serving (30 g)" portion. Screenshots
`stage3/91`–`94`. Local CI: 596 tests, 0 skipped, 0 failed.

## Part 4: lite mode

**What changed**
- Settings: "What to track" with Full / "Lite: calories and protein" (`ProfileRepository.setTrackingMode`). The diary
  summary, Goals and the week report already showed kcal and protein only in lite mode (checked on the emulator).
- Recent and Frequent in lite mode list only energy-dense items, with a neutral note; "energy-dense" is decided when
  read, from kcal per 100 g and the configured threshold (`EnergyDensity`, default 250 = the bot's; the build setting
  `LITE_ENERGY_DENSE_KCAL`). The ingredient picker is not filtered.
- The one-time diary card "Want a lighter way to log?" with Try lite and No thanks: `LiteOffer` (shared) applies
  `LiteOfferRule` (7/7/3, build settings as the bot's) to the first day with entries and the days with entries of
  the last 7, and claims `user_profile.lite_offered_at` when shown. The backup already carried the mode and the
  offer date (`UserProfileRow`); a restored phone does not offer it again. Export is unchanged.

**Tests:** `LiteOfferTest` (due and claimed once; not before a week of use nor when the days are logged; Try lite and
the backup; the rule from the configuration; the threshold applied at once to foods stored with another one; the
default is the bot's). `ServerFoodStoreTest` and `PackManagerTest` now set 400 themselves to show that the app's
threshold, not the server's, is used.

**Emulator (2026-12-15):** an entry dated Dec 1 made the offer due; the card showed in RU and was claimed
(`lite_offered_at` set); Try lite → the summary has kcal and protein only, Recent shows the note, raw rice (365 kcal)
and maple syrup (350 kcal per 100 ml); EN at 200 %: Settings "What to track · Lite: calories and protein", the
dialog, back to Full. Screenshots `stage3/95`–`99`. Local CI: 602 tests, 0 skipped, 0 failed.

## Part 5: small items

- **`app-ci.yml`** builds `:androidApp:assembleDebugAndroidTest` too (#31 had not added it), so the instrumented
  decoder test at least compiles in CI; it still runs only on a device (README "Decoder test"). This also closes the
  overnight open question 17.
- **CI of stacked PRs.** `app-ci.yml` runs on pull requests into `mobile-app` or `master` only, so the stacked PRs
  (#35 to #38) show no checks. I ran the workflow on each branch by hand (`workflow_dispatch`); the results are in
  the table above. Decided not to widen the trigger, because the stack is one-off. Confirm, or ask for
  `branches: ['**']`.
- **`docs/prompts/app-stage2/README.md`** is not stale: it lists the stage 2 prompts only. Not changed.
- **UX-FOUNDATION:** "Implementation notes (S3-01, 15 Dec 2026)" in the changelog: the dry/cooked switch, amounts by
  volume and the opening rule, Open Food Facts ingredients, lite mode (closing the "not listed yet" note of stage 3),
  list rows at 200 %.

**Issue #32, "Open questions found on the phone":**

| Item | Status |
|---|---|
| ml servings stored as grams | Done in part 2 (#35) and the server (#34). |
| Default unit of the first sheet | Done in part 2: one opening rule; open question 1 asks for a recheck of the first scan on the phone. |
| OVERNIGHT 1: cooking factors not used when logging | Done in part 1 (#33). |
| OVERNIGHT 2: a product edit changes it in place | Unchanged, waits for your confirmation. |
| OVERNIGHT 3: no lite-mode switch in Settings | Done in part 4 (#37). |
| OVERNIGHT 4: the time zone follows the phone | Unchanged, waits for your confirmation. |
| OVERNIGHT 5: privacy policy URL | **Needs you:** the address of a published privacy policy; the link stays out until then. |
| OVERNIGHT 6: CSV separator for Russian Excel | **Needs you:** keep commas (the bot's format) or write semicolons and decimal commas for RU. |
| OVERNIGHT 7: reminders not in the backup | Unchanged, waits for your confirmation. |
| OVERNIGHT 8: bare numbers in search | **Needs you:** keep "only a typed unit makes an amount", or treat a bare number over 10 as grams like the bot. |
| OVERNIGHT 9: Open Food Facts products refused as ingredients | Done in part 3 (#36): copied into My products. |
| OVERNIGHT 10: own product before FDC Branded | Kept; part 3 relies on it (the copy is found first). |
| OVERNIGHT 11–16 | Unchanged decisions, wait for your confirmation (copy snapshots, Move dialog, count texts, Meals tab, week start, the emulator goal). |
| OVERNIGHT 17: decoder test in CI | Done here: compiled in CI. |

Local CI with the new task: 602 tests, 0 skipped, 0 failed, `assembleDebugAndroidTest` built.

