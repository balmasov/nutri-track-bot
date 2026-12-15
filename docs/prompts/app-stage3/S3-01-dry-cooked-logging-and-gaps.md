# S3-01: Log by dry or cooked weight, volume servings, OFF products in recipes, lite mode

Base branch: `mobile-app` (it has everything up to #31). Open one PR per part into `mobile-app`, stacked, with merge
commits; do not merge them. Read first: `nutri-track-app/docs/ux/UX-FOUNDATION.md` (3.2, 3.3, 3.12, 8.3),
`nutri-track-app/docs/OVERNIGHT-NOTES.md`, issue #32 (open questions found on the phone), and the bot's
`docs/prompts/07-*.md` (lite mode and yields), which already define the domain rules this prompt brings into the app.

## Working mode

Work without asking me. When something is unclear, choose what fits UX-FOUNDATION and the existing code, and write
it into `nutri-track-app/docs/S3-01-NOTES.md` as "Decided: X, because Y. Confirm or change." That file starts with a
short summary: PR links, CI state, hand tests for the phone, open questions sorted by importance. Update it after
each part.

Rules carried over from earlier stages: the app talks only to `APP_API_BASE_URL`, offline-only mode makes no
network calls, no hard-coded nutrition numbers (and no hard-coded densities), "–" for unknown and never 0, EN and RU
for every string, 200 % font and TalkBack labels, no green/red judgments of food. A part is done when the full app
CI passes locally with 0 skipped tests, the PR CI is green, and the screens are checked on the emulator in RU and in
EN at 200 %. Screenshots go to `nutri-track-app/docs/screenshots/stage3/` (continue the numbering). If the phone is
connected (`adb devices`), also check there; otherwise list the checks as hand tests.

Never push to `master` or `mobile-app`, never force-push. If a part needs a server change, make it a separate PR
into `master` (do not merge it) and say so in the notes.

## Part 1: log a single food by dry or cooked weight (the core promise, P0)

Today the app stores and edits cooking factors (My yields, the "saved your factor" step after a one-ingredient
recipe) but no logging screen uses them. `YieldConversionService`, `WeighPreferences`, `YieldFactors` and
`RawCookedService` in `shared` are ready and tested. Wire them into the amount sheet as UX-FOUNDATION 3.3 says:

1. **"I weighed it: ( dry/raw ) ( cooked )"** on the amount sheet, only when the food has a raw/cooked pair or a
   factor of the user's own. Switching changes the state, never the typed number. It opens in the state last used for
   this food (`WeighPreferences`). Use "dry" for grains, pasta and legumes and "raw" for everything else; take that
   from the food data, not from a word list in the code. If the data can't tell, use "raw" and write it down.
2. **The conversion line**, which updates while typing: "70 g dry ≈ 189 g cooked", then the factor and its source:
   "×2.7 · your measurement, Nov 12" (the median of the last 3), "your factor" or "USDA reference", with **Change**,
   which opens this food in My yields.
3. **The no-factor state:** "We don't have a cooking factor for this food yet." with **Enter both weights** (dry and
   cooked; this saves a measured factor) and **Type a factor**. A factor outside the plausible range is rejected and
   the range is shown. Take the range from the existing domain validation, not from new constants.
4. **What is logged.** The diary entry stores the snapshot the bot's diary stores for a raw/cooked log: the food
   used, the grams as typed with their state, the other state's grams, the factor and its source. If the app's
   schema lacks a column for this, add a migration with a test and keep the backup format readable both ways
   (like migration 3 did). Calories and macros come from the raw food values times the raw grams, as
   `YieldConversionService` already does.
5. **Typed text in search.** "rice 200g cooked", "рис 70 г сухого" and similar fill the amount and the state. The
   app has `YieldTextParser`; use it next to `TypedShortcut`, and keep "only a typed weight unit makes an amount".
6. **Recent and repeat** keep the state: repeating a cooked-rice entry opens the sheet on cooked with the same
   grams.
7. **Edit an entry:** the state and the grams can be changed; the factor is the one current at the time of editing.
   Write down how you chose this.

Tests: shared unit tests for every path (pair with factor, own factor without a pair, no factor, out-of-range
factor, measured beats manual beats reference, oz input), a migration test, and UI state tests for the sheet.
Emulator check: rice dry 70 g → logged with its cooked equivalent; rice cooked 200 g; a food with no factor → enter
both weights → the next log uses it and My yields shows it.

## Part 2: volume servings, and which unit the sheet opens on (issue #32)

Found on the phone: an FDC Branded maple syrup with a 60 ml serving was stored as **60 g**. Calories and carbs were
right, because they come from the label serving, but the weight shown is wrong, because 60 ml of syrup is not 60 g.

1. **Find where ml turns into g.** It could be the server's FDC importer or API, the pack builder, or the app's
   mapping. Fix it at that point, and say where it was in the notes. If it is on the server, open a separate PR into
   `master` and also make the app robust to data that already has the error.
2. **A serving keeps its own unit.** Store a label serving as an amount and a unit (g or ml) plus the label's
   wording ("1/4 cup (60 ml)"). Never convert ml to g with a guessed density. If the label gives both a gram and a
   millilitre value, keep both.
3. **On the sheet**, a product with an ml serving offers "serving" and "ml" (scaled from the per-serving values) and
   no g or oz unless the data gives a gram weight. The preview, the diary row and the export show the unit that was
   logged ("60 ml", "1 serving (60 ml)"), and a weight is shown as "–" when it is unknown.
4. **Totals that need grams** (none should, since nutrients are snapshotted per entry): check the week report, CSV
   export, copy, saved meals and recipes. A product without a gram weight **cannot be a recipe ingredient**, because
   recipes work in grams. Say so on the screen and offer to type the weight in grams.
5. **The opening unit is the same everywhere.** The first scan from the server, a later find on the phone, search,
   Recent and Repeat all open on the same unit for the same product. A label product opens on "1 serving". A
   food without a serving opens on the last amount used for it, else 100 g (or the oz equivalent in oz mode). Repeat
   opens on what was logged. Find why the first maple syrup entry opened in grams and the reopened one on a serving,
   and add a test that would have caught it.

## Part 3: Open Food Facts products as recipe ingredients (open question 9)

Today the ingredient picker refuses an OFF product and asks the user to type the label. Instead, when an OFF
product is picked as an ingredient, **copy it into the user's products automatically** (the same table as Add from
label), keep its barcode, set its source to "Open Food Facts" (shown on the food sheet and in My products), and use
the copy as the ingredient. Picking the same OFF product again reuses the copy. The barcode lookup then finds the
user's copy first (the existing order: own product before FDC Branded). The ODbL attribution stays wherever OFF
data is shown. A product with only an ml serving follows part 2.4. Remove the "refused" path and its strings.

## Part 4: lite mode (open question 3, UX 8.3)

Bring in the bot's lite mode with the domain that is already in `shared/lite`:

- **The setting** in Settings ("Full" / "Lite: calories and protein").
- **The day summary** in lite mode shows kcal and protein only. The goals screen shows only those two. The
  entries are not changed, and switching back shows everything again.
- **Add food** in lite mode: Recent and Frequent list only energy-dense items (`EnergyDensity`, with the threshold
  from configuration as in the bot, not a new constant). Search still finds everything. "Energy-dense" is never
  shown as a judgment, only as a neutral filter name if it is shown at all.
- **The one-time offer** (`LiteOfferRule`): when it is due, one dismissible card on the diary, "Want a lighter way to
  log?", with Try lite and No thanks. It is shown once ever and stored in the backup. No notification, no nagging.
- The backup carries the mode. Export is unchanged.

## Part 5: small items

1. `:androidApp:assembleDebugAndroidTest` in `app-ci.yml`, if #31 did not already add it.
2. Every other item in issue #32's "Open questions found on the phone" that the parts above did not cover.
3. Update README (sections for each part), the UX-FOUNDATION changelog, and `docs/prompts/app-stage2/README.md` only
   if it describes something that changed.
