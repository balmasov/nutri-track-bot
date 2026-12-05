# Prompt 03 — Food diary with one-tap repeat logging

> Prerequisites: prompts 01–02 merged. Read `docs/prompts/00-conventions.md` first.

## Goal
Turn the bot into a fast daily food diary: log "food + amount" into meals, see running daily totals of kcal/protein/fat/carbs, and repeat previous logs in one tap. Logging speed is the main product metric: the target is **2+ logged meals per day per active user**, so every extra tap matters.

## Requirements

### 1. User profile
- Flyway: `user_profile(user_id PK, lang, tz, display_unit [g|oz], tracking_mode [full|lite], created_at)`. Create lazily on first interaction; `tz` defaults to `America/New_York`.
- `/settings` — inline buttons for language (EN/RU), time zone (common US zones as buttons: Eastern, Central, Mountain, Pacific, Alaska, Hawaii + "other" text input of an IANA id), display unit (g / oz).
- No body metrics, goals or targets (see conventions).

### 2. Diary data model
- `diary_entry(id, user_id, local_date, meal [breakfast|lunch|dinner|snack], food_id NULL, recipe_version_id NULL, saved_meal_id NULL, description, grams, kcal, protein, fat, carbs, source, created_at, deleted_at NULL)`.
  - Snapshot nutrients on the entry (conventions). `recipe_version_id` column is created now; the FK target arrives in prompt 04 (create the FK there).
  - Soft delete for undo.
- `saved_meal(id, user_id, name)` + `saved_meal_item(saved_meal_id, food_id, recipe_version_id, grams)`.
- `quick_add` entries: kcal (and optional macros) without a food, `source = user`.
- Meal default from the user's local time (before 10:30 breakfast, before 15:00 lunch, before 21:00 dinner, otherwise snack); always changeable by a button.

### 3. Logging input (no AI)
Parse free text with deterministic rules (regex + search), e.g.:
- `oatmeal 60`, `oatmeal 60g`, `овсянка 60 г`, `chicken breast 5 oz`, `2 eggs`, `banana 1` (count → default portion from `food_portion`), `+350` (quick add kcal), `гречка варёная 200`.
- Flow: parse → `FoodSearchService` → if one confident match, show a **draft card** with ✅ Log / change food / ±10 g / ±50 g / change meal; if ambiguous, show top results as buttons.
- Amount in oz → converted to grams for storage; display in the user's unit.
- When the matched food has both raw and cooked variants and the input does not say which, ask "raw/dry or cooked?" with two buttons (this is the most common logging error — don't silently guess).
- Portion buttons from `food_portion` ("1 cup — 158 g") when no amount is given.

### 4. One-tap repeat (the speed features)
- Main menu reply keyboard: **Today**, **Log**, **Recent**, **Recipes** (Recipes placeholder until prompt 04).
- **Recent**: last 10 distinct foods/recipes with the last-used amount; one tap logs them again to the current meal.
- **Frequent**: top foods by count in the last 30 days, shown alongside Recent.
- **Repeat meal**: "Repeat yesterday's breakfast" button and "copy meal" / "copy day" to today.
- **Saved meals**: save the current meal under a name; one tap logs all items.
- Each logged entry shows an **Undo** button for 5 minutes.

### 5. `/today` screen
- One message, edited in place: entries grouped by meal, each with grams and kcal; totals for kcal, protein, fat, carbs; buttons ◀ previous day / next day ▶, edit entry (grams ±, change meal, delete).
- No targets, no "remaining" numbers, no red/green coloring.
- Totals are computed from the snapshot values on entries.

### 6. Keep the existing raw→cooked feature working
- The current "Cooking" / "Eating" flows must keep working unchanged until prompt 04 replaces them. Put them under the Recipes button for now.

## Tests
- Unit: text parser (EN/RU, g/oz, counts, quick add), meal defaulting by local time, unit conversion, day boundary across time zones (e.g. 23:30 Pacific).
- Integration: log → today → repeat → undo; copy yesterday's meal; saved meal logging.

## Acceptance criteria
- Logging a previously used food takes one tap from the main menu.
- Free text "chicken breast 5 oz" produces a correct draft in ≤ 2 taps to confirm.
- `/today` shows correct per-meal and daily totals in the user's time zone and display unit.
- Editing a food in the DB does not change historic diary entries.
