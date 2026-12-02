# Prompt 07 — Lite mode and raw↔cooked conversion for single foods

> Prerequisites: prompts 01–04 and 06 merged. Read `docs/prompts/00-conventions.md` first.

## Part A — Lite mode

### Goal
Keep lapsing users logging by letting them log less instead of quitting. Evidence: in a pilot trial, simplified tracking (only high-calorie foods) was logged on 97% vs 49% of days with comparable results to full tracking.

### Requirements
- `user_profile.tracking_mode`: `full` (default) or `lite`.
- Lite mode:
  - Logging asks only for kcal-relevant info; the `/today` screen shows kcal and protein only.
  - Foods get an `energy_dense` flag (kcal ≥ 250 per 100 g, configurable; computed in a Flyway data migration and on import). In lite mode, the recent/frequent lists and reminders focus on energy-dense foods and recipes; logging low-calorie vegetables is optional and never nagged about.
- Offer lite mode (once, dismissible) when `user_day_stats` shows ≥ 3 days without logging in the last 7 after at least 7 days of use. Neutral wording: "Want a lighter way to log?"
- Switch back any time in `/settings`.

## Part B — Raw ↔ cooked conversion for single foods

### Goal
Answer "I have 70 g dry buckwheat — how much cooked is that?" and the reverse, and let users log a cooked single food by its raw weight (and vice versa) — the bot's core idea applied to everyday staples.

### Requirements
- Use `RawCookedService` from prompt 02 with this factor priority:
  1. the user's own measured yield for that food (`user_yield`, from prompt-04 single-ingredient recipes, latest or median of the last 3);
  2. the user's manually entered factor ("my rice ×2.8");
  3. reference yield from `raw_cooked_pair` / USDA cooking yields;
  4. otherwise ask the user to weigh once (offer to create a single-ingredient recipe).
- Always show which factor was used ("your buckwheat, measured Nov 12: ×2.7").
- Commands/buttons: on a food card with raw/cooked variants, show **Convert raw ↔ cooked**; text input like `70 g dry rice → cooked` or `рис 200 варёный в сухой`.
- Logging by raw weight of a cooked food stores the cooked-food entry with grams converted and the factor recorded in `description`.

## Tests
- Unit: factor priority, conversions both ways, energy-dense threshold, lite-mode offer trigger.
- Integration: cook buckwheat as a single-ingredient recipe → factor learned → conversion uses it.

## Acceptance criteria
- Lite mode can be offered, enabled and disabled; `/today` adapts.
- A user who cooked buckwheat once gets conversions using their own measured factor.
