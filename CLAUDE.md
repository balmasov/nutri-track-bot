# CLAUDE.md

Telegram bot for food logging (raw vs cooked weight of home-cooked dishes). Read
[`docs/prompts/00-conventions.md`](docs/prompts/00-conventions.md) before any change: product scope (food
logging only, EN/RU, grams + oz), data rules (Flyway-only schema changes, no hard-coded nutrition numbers,
NULL for missing values, provenance, diary snapshots) and engineering rules. Feature work follows the
numbered prompts in `docs/prompts/`.

## Commands

```sh
cd nutri-track-bot && mvn verify   # unit tests (surefire) + Testcontainers ITs (*IT.java, failsafe); needs Docker
cd nutri-track-bot && mvn test     # unit tests only, no Docker needed
cp .env.example .env               # set BOT_TOKEN
docker compose up --build          # postgres 16 + bot (long polling); health: localhost:8080/actuator/health
docker compose run --rm importer   # one-off food database import (FDC; `--import-off` for Open Food Facts)
```

Tests never need a real `BOT_TOKEN`: they run with `bot.mode=none` and the capturing fake sender
`support/CapturingTelegramBot` (imported via `support/TestTelegramConfig`).

## Architecture

- Java 21, Spring Boot 3.5, PostgreSQL 16, Flyway (`src/main/resources/db/migration`, schema `nutri_bot`),
  HikariCP, `telegrambots` 6.9 long polling. Config only from env vars via `application.yml`; every new
  variable goes into `.env.example`.
- `telegram/`: `TelegramPollingRunner` (getMe → deleteWebhook → setMyCommands → poll), `TelegramConfig`
  (`bot.mode=polling|webhook|none`), `BotProperties`. A missing token fails fast via
  `BotConfigurationFailureAnalyzer`.
- `core/`: `UpdateDispatcher` → `ChatOrderedExecutor` (per-chat ordered lanes) → `UpdateProcessor`
  (parse → user → `CallbackHandler` or `StepService` → send; never throws; MDC `update_id`, `user_id`).
  **Anything that messages a user or changes their state (including scheduled jobs) must run through
  `ChatOrderedExecutor.execute(chatId, ...)`.**
- `service/step/`: the dialog state machine. A new dialog step = new `UserStep` value + a `@Component`
  implementing `StepService` whose `step()` returns it (`StepFactoryImpl` fails at startup if a step has no
  service). Commands: `CommandHandler` beans keyed by `Command`.
  `users.step` stores step names, so renaming a `UserStep` needs a Flyway data migration.
- Inline buttons for new features: callback data `CallbackData.of("<feature>", "<action>", id)` →
  `feature:action:id`, max 64 bytes; handle them with a `CallbackHandler` bean for that feature. Legacy
  callback data (bare food id, `delete all:<id>` of retired keyboards) still goes to the step machine
  (the main menu answers it).
- `repository/`: hand-written SQL in `resources/sql/queries.sql` via `SQLService` (one per entity,
  `PersistenceConfig`). Close every JDBC resource with try-with-resources. Note `StringSetter` lower-cases
  all string parameters (existing behavior).
- User-facing texts: `messages.properties` (EN) and `messages_ru.properties` (RU); add both.
- `food/`: reference food database (prompt 02). Importer (`--import-fdc`/`--import-off` → `ImportCommand`,
  no bot), `FoodSearchService`, `BarcodeLookupService`, `RawCookedService`, `/food` + `food:card:<id>`.
  Uses `JdbcTemplate` (not `SQLService`, which lower-cases strings); connections use
  `search_path nutri_bot, public` for pg_trgm. Mapping and caveats: `docs/data/fdc-mapping.md`.
- `diary/`: food diary (prompt 03). `user_profile` (language override, tz, g/oz; created lazily in
  `UpdateProcessor`), `diary_entry` with nutrient snapshots and soft delete, saved meals, `DiaryInputParser`,
  main menu (Today/Log/Recent/Recipes + `↻` recent foods) routed in `SteplessServiceImpl`; callback features
  `log`, `diary`, `rep`, `set`. Inject `java.time.Clock` for "now" (tests use a fixed clock).
- `recipe/`: batch recipes (prompt 04). `RecipeMath` (pure formulas), `RecipeService` (versions
  draft → cooking → ready; a ready `recipe_version` is immutable, enforced by a DB trigger), `RecipeRepository`,
  `RecipeSearchProvider` (user's recipes first in search), `/cookware`; callback features `rcp`, `ckw`.
  Legacy `foods` rows were migrated to weight-only recipes (V5); the old Preparing/Eating steps are gone.

## Rules of thumb

- Never edit an applied migration; add `V<n>__*.sql`.
- New logic gets unit tests; each feature flow gets a Testcontainers IT (see `flow/BotFlowIT`).
- Update README when behavior, setup or architecture changes. No secrets in the repo (`.env` is ignored).
- Production cutover/rollback notes: `docs/cutover.md`.
