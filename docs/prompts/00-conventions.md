# 00 — Conventions for all implementation prompts

Every prompt in `docs/prompts/` is meant to be run as a separate Claude Code session on the `nutri-track-bot` repository. Read this file before starting any of them.

## Product
- `nutri-track-bot` is a Telegram bot for **food logging only**. It does not track body weight, weight goals, calorie targets, TDEE, BMI or activity. Do not add any of these, even as "small extras".
- Users live in the **USA**. The UI is bilingual: **English and Russian**, chosen from Telegram `language_code` (Russian for `ru`, English otherwise) with a manual override stored on the user profile. All new user-facing strings go into `messages.properties` and `messages_ru.properties`.
- The bot's differentiator is **raw vs cooked weight of home-cooked dishes** (log by raw-equivalent grams, cooked grams or fraction of the pot). Protect and build on it.
- Units: store everything in **grams** (and kcal). Accept and display **oz** as well (1 oz = 28.3495 g); the display unit is a user preference (`g` default, `oz` optional). Liquids may be entered in ml/fl oz, converted with the food's density if known, otherwise 1 ml = 1 g with a visible "approx." marker.

## Stack (after prompt 01)
- Java 21, Spring Boot 3.x, PostgreSQL 16, Flyway, HikariCP, `telegrambots` long polling, Docker Compose.
- Business logic stays behind `UpdateProcessor` and the step state machine (`UserStep` → `StepService`). New multi-step dialogs = new `UserStep` values + `StepService` implementations; button presses = inline keyboards with namespaced callback data (`<feature>:<action>:<id>`, max 64 bytes).
- Updates of the same chat are processed sequentially (per-chat ordered executor). Scheduled jobs that message a user must go through the same executor.

## Data rules
- **Every schema change is a new Flyway migration.** Never edit an applied migration.
- Nutrition numbers shown to users always come from the database (reference data, the user's own recipes/products, or label values). **No hard-coded nutrition numbers in code.**
- Store missing nutrient values as `NULL`, never `0`.
- Every nutrition value keeps its provenance: `source` (`fdc_foundation`, `fdc_sr_legacy`, `fdc_fndds`, `fdc_branded`, `off`, `user`, `label_ocr`, `ai_estimate`) and, when available, the source's own id and derivation code.
- Diary entries **snapshot** computed kcal/macros at logging time so later edits to foods or recipes never rewrite history.
- Day boundaries use the user's time zone (default `America/New_York` until set).

## UX rules
- Speed is the feature: the most common action (log a food again) must take **one tap**.
- Prefer editing the existing bot message (`editMessageText`) over sending new ones for screens like `/today`.
- Neutral, non-judgmental language. No "good/bad food", no shaming, no streak punishment.
- Logging, barcode scanning, recipes and export are **free forever**. Do not add paywalls. Monetization (if any) is Telegram Stars only, and only for AI features.

## AI rules (prompts 09–11)
- Use the official Anthropic Java SDK (`com.anthropic:anthropic-java`). Read the Claude API skill / official docs before writing SDK code; do not guess class or method names.
- The model is configured via property `ai.model` (default `claude-opus-5-5`). Changing to a cheaper model (e.g. `claude-haiku-5-5`) is an owner decision made through config, after the evaluation in prompt 09.
- **The LLM parses; the database supplies the numbers.** AI-only estimates are allowed only as a fallback, always flagged `ai_estimate`, and always shown as an editable draft that the user confirms.
- Use structured outputs (JSON schema) for anything the code parses. Check `stop_reason` (including `refusal`) before reading content.
- Never give medical, medication or insulin-dosing advice. Redirect requests about purging or extreme restriction to neutral, supportive messaging.

## Engineering rules
- Each prompt ends with: `mvn verify` green, new tests for new logic (unit tests for calculations/parsing, at least one Testcontainers integration test per feature flow), README updated, no secrets committed.
- Keep changes scoped to the prompt. If you find something out of scope, note it in the final summary instead of fixing it.
- Configuration comes from environment variables via `application.yml`; add every new variable to `.env.example`.
