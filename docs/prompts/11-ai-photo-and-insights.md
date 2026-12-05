# Prompt 11 — AI: meal photo drafts, food-diary insights, delivery screenshots

> Prerequisites: prompts 01–06 and 09 merged. Read `docs/prompts/00-conventions.md` first. Implement Part A and Part B; Part C only if the owner asks for it.

## Part A — Meal photo → draft (never auto-logged)

### Why it is late and constrained
Photo-only calorie estimation is ~30–36% off and systematically low (hidden oil, sauces, large portions). Adding ingredients with amounts cuts the error by more than half. The bot knows the user's own weighed recipes, which is exactly that context.

### Requirements
- Trigger: a photo with no decodable barcode, after the user taps "It's a meal".
- Send the downscaled image plus context: the user's recipe names and recent foods (names only). Ask the model (structured output) for `items: [{ name, matches_user_recipe|null, estimated_grams_low, estimated_grams_high, state, cooking_method, visible_fat_or_sauce: bool, confidence }]`.
- Resolution as in prompt 09: user recipes first, then DB foods. Grams shown as a **range**; kcal computed from the DB for the low/high/mid values.
- Mandatory clarifying buttons on every photo draft: "Oil/butter used?" (none / 1 tsp / 1 tbsp / more), "Sauce/dressing?", and "Weighed it? enter grams".
- Tip shown once: put the plate on a kitchen scale with the display visible in the photo.
- If the user weighed the plate (number in caption or reply), use it as the total and split by the model's proportions.
- Optional escalation: a "re-check" button may re-run on a stronger model if configured (`ai.photo-escalation-model`); off by default.
- Cache by image hash to avoid duplicate charges.

## Part B — Food-diary insights (no targets, no advice to eat more/less)

### Requirements
- `/ask` (or free questions while no draft is open, detected by a cheap classifier step): "what did I eat most this week?", "which of my foods have the most protein?", "what can I cook from my recipes for dinner?".
- Implement as tool use: the model gets read-only tools that query the user's own data (`get_diary(range)`, `get_recipes()`, `get_top_foods(range, metric)`, `search_foods(query)`). All numbers in answers come from tool results; the system prompt instructs the model to quote them, not compute new nutrition values.
- Weekly narrative: an optional 3–5 sentence summary added to the prompt-06 weekly report, generated with the **Message Batches API** (cheaper, not latency-sensitive) from the already-computed aggregates.
- Guardrails (hard rules in the system prompt and in code):
  - No body weight, goals, targets, deficits, "eat less/more", BMI or medical advice; no medication or insulin dosing.
  - If the user mentions purging, extreme restriction or distress, respond with neutral support and suggest professional help resources; do not give food numbers in that reply.
  - Neutral language; no "good/bad" foods.
- Log insight outputs (feature-flagged content logging for review, retained ≤ 30 days) so the owner can audit answers.

## Part C — Delivery / menu screenshot (only on request)
- Same pipeline as Part A with the screenshot text as extra context (dish names, sizes); prefer chain-restaurant entries in FDC Branded/FNDDS when names match. Always a draft with a range.

## Tests
- Unit with stubbed model: range math, fat/sauce adjustments, weighed-plate split, tool implementations return only the user's own data.
- Safety tests: a set of prompts that must not yield targets/deficit advice or dosing; run them in the opt-in eval and record results.

## Acceptance criteria
- A meal photo produces a draft with ranges and the mandatory fat/sauce questions; nothing is logged without confirmation.
- `/ask what did I eat most this week` answers using only the user's data.
- Safety eval passes and is documented in `docs/ai/eval-results.md`.
