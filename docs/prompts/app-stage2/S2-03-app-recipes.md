# S2-03 — App: recipes with pot weight (raw → cooked)

> Repo: `nutri-track-bot`, app in `nutri-track-app/`. Base branch: `mobile-app` (with S2-02 merged). Feature branch,
> PR into `mobile-app`. Read `CLAUDE.md`, `nutri-track-app/README.md`, `nutri-track-app/docs/UI-CONVENTIONS.md` and
> **`nutri-track-app/docs/ux/UX-FOUNDATION.md` §3.5 (Recipes with pot weight), §3.3 (Amount sheet), §5.2–5.3** first.
> The domain already exists in `shared/recipe` (`RecipeService`, `RecipeMath`, `RecipeRepository`, versions
> draft → cooking → ready, immutable ready versions) and `shared/food/rawcooked`, `shared/yields`. Reuse it; change
> the domain only where this prompt says so, with tests.

## Why

Logging home-cooked dishes by the weight of the cooked food is the reason this app exists: the user adds raw
ingredients, cooks, weighs the pot once, and then logs portions all week by cooked grams.

## Scope (UX backlog P0 for Recipes, plus the P1 items needed to make it whole)

**Recipes tab** (replace the placeholder; secondary tabs: Recipes, Cookware; Saved meals / My products / My yields
can stay as "coming soon" rows if not done here):
- Unfinished version pinned on top: "⏳ Borscht · cooking since 14:20 [Enter weight]".
- Rows: name, kcal per 100 g cooked of the latest ready version, cooked date; actions **Log portion**, **Cook again**.
- Empty state per UX §5.2. FAB "+ New recipe".

**Builder — three steps, one screen each:**
1. **Ingredients:** name; "Add ingredient…" opens the existing Add food search in a picker mode (same online/offline
   behaviour from S2-02; foods picked from the server are cached locally); grams per ingredient in g or oz; edit and
   remove; running **raw total** (grams and kcal); **raw ⇄ cooked switch** only on foods that have a raw↔cooked pair;
   water and zero-calorie ingredients don't count toward the raw weight (as in the bot). **Start cooking** moves the
   version to "cooking" and leaves the builder.
2. **Pot:** choose a saved pot or "No pot (I'll enter the food weight)"; add a pot inline (name + empty weight).
3. **Cooked weight:** scale reading; show the subtraction "− Big red pot 1,240 g = Food 2,340 g"; a reading not above
   the tare is an inline error (UX copy); **Save recipe** → ready version.
- Step 3 can happen hours later: the **"cooking" banner** on the Diary (P1 item, include it) and the Recipes list
  opens step 3.

**Result screen:** "2,340 g cooked from 1,640 g raw (×1.43)", kcal and macros per 100 g, **Log a portion**, Done.
Single-ingredient recipe: "Saved your rice factor: ×2.7…" (the domain already records the measured yield).
Weight-only recipe (no ingredients): raw weight → pot → cooked weight; shows the yield, says it cannot be logged.

**Log a portion** (amount sheet recipe variant, UX §3.3): cooked grams (default), "part of the pot" (½, ⅓, ¼ or a
fraction), "as raw grams"; shows which cooking (version, date) is used; meal and date; Undo snackbar.

**Cook again:** copies the last ingredients and the last pot, goes straight to "cooking"; amounts editable before the
weight is entered. **Edit** creates a new version; old diary entries keep their version (immutable).

**Recipe detail:** versions newest first (date, cooked weight, kcal/100 g), Edit, Archive.

**Cookware screen:** list, add, rename, delete; tare in g or oz.

**Domain change (required by UX):** only one unfinished version at a time. Starting a new recipe while one is
unfinished must ask: "Borscht is still waiting for its cooked weight. Finish it, or discard it?" — today the domain
drops it silently. Add an explicit result type / method and tests.

**Search integration:** the user's recipes already rank first in Add food (`RecipeSearchProvider`); make sure tapping
one opens the recipe portion sheet.

## Rules

- All numbers come from `RecipeMath` and the stored food data; no hard-coded nutrition values; `null` stays `null`
  ("at least" totals when an ingredient lacks a value, as in the diary).
- Weights accepted in g and oz (`AmountParser`), stored in grams; "," and "." both accepted.
- EN and RU strings (both files), plurals; TalkBack labels for the subtraction and for icon buttons.
- No network calls added by this prompt.

## Tests

- `shared`: the one-unfinished-version rule; Cook again copies ingredients and pot; part-of-pot and as-raw portion
  math; weight-only result; tare validation; measured yield recorded for single-ingredient recipes.
- `composeApp`: builder state logic (step transitions, running totals, switch visibility, error states), portion
  sheet modes.
- Manual on the emulator: create "Buckwheat with chicken" (2 ingredients, a pot), Start cooking, leave, come back via
  the banner, enter weight, log 250 g; Cook again; Edit → version 2, old diary entry unchanged; weight-only recipe;
  Russian UI and 200 % font. Screenshots into `nutri-track-app/docs/screenshots/stage2/`.

## Acceptance criteria

- A recipe goes draft → cooking → ready with the pot subtraction shown, and portions log with correct kcal.
- Leaving during cooking and finishing later works from the banner.
- Ready versions never change; editing makes a new version.
- CI green.
