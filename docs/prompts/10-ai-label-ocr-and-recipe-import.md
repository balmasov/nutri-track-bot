# Prompt 10 — AI: Nutrition Facts label reading and recipe import

> Prerequisites: prompts 01–05 and 09 merged. Read `docs/prompts/00-conventions.md` first.

## Part A — Nutrition Facts label photo → product

### Goal
When a barcode is not found (prompt 05) or a product has no barcode, the user photographs the **US Nutrition Facts label** and the bot creates the product. This is the most reliable AI feature because the ground truth is printed.

### Requirements
- Entry points: "Scan the label instead" button on the barcode-not-found screen; any photo where no barcode is decoded and the user taps "It's a nutrition label".
- Image handling: downscale to a long edge of ~1568 px, JPEG; send as an image content block via the `ClaudeClient` from prompt 09.
- Structured output schema `LabelExtraction { serving_size_text, serving_size_g|null, serving_size_ml|null, servings_per_container|null, per: "serving"|"100g"|"100ml", calories, total_fat_g, saturated_fat_g|null, carbs_g, fiber_g|null, total_sugars_g|null, protein_g, sodium_mg|null, product_name|null, confidence, unreadable_fields: [string] }`.
- Validation in code:
  - Atwater check |4P + 4C + 9F − kcal| ≤ max(15%, 20 kcal); on failure ask for a re-shoot or manual fix.
  - If the serving size in grams is missing, ask the user.
  - Show all extracted values in an editable confirmation card before saving.
- Save as a user product (`source = label_ocr`) with per-serving values and computed per-100 g; link to the barcode if one is known (`food_barcode_user`).
- Also support Russian-language labels ("Пищевая ценность на 100 г"), but test US labels first.

## Part B — Recipe import

### Goal
Create a prompt-04 recipe from pasted text, a URL of a recipe page, or a photo of a written recipe. The user still weighs the cooked dish — the raw→cooked mechanic stays the source of truth.

### Requirements
- Inputs: text message starting with "recipe:" or via the Recipes menu → "Import"; a URL (fetch the page server-side, extract JSON-LD `schema.org/Recipe` first, fall back to visible text; obey robots and size limits); a photo of a handwritten/printed recipe.
- Model output schema: `{ name, servings|null, ingredients: [{ text, name, amount|null, unit|null, state }] }` (no nutrition from the model).
- Resolve ingredients with the prompt-09 resolution logic; US units (cups, tbsp, tsp, oz, lb, sticks of butter) converted via `food_portion` or a small unit table (1 lb = 453.592 g; 1 stick butter = 113 g; volume units require the food's portion data — ask if unknown).
- Show the ingredient list as an editable draft → save as a draft recipe version → normal prompt-04 flow (cook, weigh, ready).

## Tests
- Unit: Atwater validation, per-serving ↔ per-100 g math, unit conversions, JSON-LD extraction.
- Integration with stubbed model responses: label photo → confirmed product → logged; URL → recipe draft → cooked.
- Eval (opt-in, like prompt 09): 30+ real US label photos with ground truth → field accuracy report in `docs/ai/eval-results.md`.

## Acceptance criteria
- A clear photo of a US Nutrition Facts label yields a correct product after one confirmation tap.
- A recipe URL with JSON-LD becomes a recipe draft with resolved ingredients.
