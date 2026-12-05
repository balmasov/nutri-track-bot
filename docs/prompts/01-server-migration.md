# Prompt 01 — Migration Plan: AWS Lambda → Standalone Server

> Run this prompt first. All later prompts in `docs/prompts/` assume the server architecture produced here. Before starting, read `docs/prompts/00-conventions.md`.

## Context
`nutri-track-bot` is a Telegram bot (Java 17, Dagger, plain JDBC, PostgreSQL). Today it runs on AWS Lambda behind API Gateway (SAM, `template.yaml`) and receives Telegram updates via webhook at `/cch`. Business logic is a step-based state machine: `UserStep` → `StepFactory` → `StepService` implementations. That logic is independent of Lambda and must be preserved as is.

## Goal
Run the bot as a long-running server application, deployable with Docker on any VPS, with **no behavior change for users**.

## Non-goals
- No new user-facing features (separate plan).
- No rewrite of step/business logic, SQL queries or message texts.

## Target stack
- **Java 21 (LTS)** and **Spring Boot 3.x**. They give DI, configuration, profiles, scheduling, Actuator health checks, and Flyway/HikariCP integration.
- **Telegram updates via long polling** by default. It needs no public HTTPS endpoint and no ngrok for local development. Keep `telegrambots` 6.9.x during the migration; its upgrade is listed under optional follow-ups.
- **PostgreSQL 16**, schema managed by **Flyway**, connections pooled by **HikariCP**.
- **Docker + docker compose** (app + postgres).

## Steps

### 0. Safety net first
- `AbstractTest` reads `events/event.json` from a hardcoded Windows path (`C:\Users\ivanb\...`). Move the fixture to `src/test/resources` and load it from the classpath.
- Make `CookingProcessTest` and `EatingProcessTest` pass on the current code before changing anything else.

### 1. Extract a transport-agnostic core
- Create `UpdateProcessor.process(Update update)` from the body of `LambdaHandler.handleRequest`: parse → resolve user → `stepFactory.getService(step).doStep(...)` → send. Keep the same exception handling (`UnknownMessageType` is logged only; other exceptions go through `ExceptionService`).
- Change `UpdateParser.parse` to accept a Telegram `Update` object instead of the API Gateway JSON string. Delete `WebHookBodyRequest`.
- Remove `okToTelegram`, which is Lambda/API Gateway–specific.

### 2. Build
- Switch `pom.xml` to the Spring Boot parent and `spring-boot-maven-plugin` (executable jar).
- Remove `aws-lambda-java-core`, `aws-lambda-java-events`, `maven-shade-plugin` and `dependency-reduced-pom.xml`.
- Bump to Java 21.

### 3. Dependency injection: Dagger → Spring
- Turn the `@Module` classes into `@Configuration`/`@Component` classes. Constructor injection is already used everywhere, so this is mostly mechanical.
- Replace the Dagger map multibindings (`@UserStepKey`, `@CommandKey`, `ParamSetter`, SQL queries) with `List<StepService>` injection, and build an `EnumMap` keyed by `step()` / command.
- **Circular dependency:** `SteplessServiceImpl` → `StepFactory` → `SteplessServiceImpl`. Resolve it with `ObjectProvider<StepFactory>` or `@Lazy`.
- Replace the `@Development`/`@Production` qualifiers with Spring profiles.
- Delete `config/dagger_config`, `AppComponent` and `TestAppComponent`.

### 4. Configuration
- Add `application.yml` with values from environment variables: `BOT_TOKEN`, `BOT_USERNAME`, `DB_URL`, `DB_USER`, `DB_PASSWORD`.
  - The current names (`CCH_URL`/`CCH_USER`/`CCH_PASS`, `BOT_NAME`) are read through `System.getenv` in `DatabaseModule` and `CountCaloriesBotImpl`. Remove those direct calls.
- Add `.env.example`. No secrets in the repo.
- Replace programmatic `LogbackConfig` with `logback-spring.xml`.

### 5. Database
- Replace `DatabaseConnectorImpl` (a new `DriverManager` connection per call) with a HikariCP `DataSource`.
- Audit `SQLServiceImpl` so every `Connection`/`Statement`/`ResultSet` is closed with try-with-resources. Leaks that Lambda hid will surface on a long-running server.
- Add Flyway:
  - `V1__init.sql` = the current schema from the README (`nutri_bot.users`, `nutri_bot.foods`).
  - Set `baselineOnMigrate=true` so it applies cleanly to the existing production DB.
- Add `V2__indexes.sql` with an index on `foods(user_id)`.

### 6. Telegram integration
- Implement a long-polling bot (`TelegramLongPollingBot`) whose `onUpdateReceived` delegates to `UpdateProcessor`.
- On startup:
  1. Call `deleteWebhook`. The production bot currently has a webhook set, and `getUpdates` returns 409 until it is removed.
  2. Register commands from `commands.json`.
- Replace the static `SENDER` in `CountCaloriesBotImpl` with an injected bean.
- Keep a config switch (`bot.mode=polling|webhook`) so a webhook controller can be added later without touching the core.

### 7. Concurrency (important)
- Lambda effectively processed one update at a time per invocation. A server receives batches.
- Updates **from the same user must be processed sequentially**, otherwise the step state machine races. Use a per-chat ordered executor (for example N single-thread executors, picked by `chatId % N`). Different users still run in parallel.
- A failure on one update must never stop the polling loop.
- Implement graceful shutdown: finish in-flight updates, then stop.

### 8. Observability
- Spring Actuator `/actuator/health` (includes DB health).
- Structured logs with `update_id` and `user_id` on every line (MDC).

### 9. Packaging
- Multi-stage `Dockerfile` (Maven build → `eclipse-temurin:21-jre`, non-root user).
- `docker-compose.yml`: `postgres` with a named volume and healthcheck, and `app` depending on healthy postgres, with env from `.env`.
- Result: `docker compose up` runs the whole bot locally. This also solves the "Docker launch" issue mentioned in the README.

### 10. CI/CD
- Replace `.github/workflows/sam-pipeline.yml` with:
  - **On PR:** `mvn verify`, including Testcontainers integration tests.
  - **On merge to `master`:** build the image, push it to GHCR, then deploy to the VPS over SSH (`docker compose pull && docker compose up -d`).
- Delete `template.yaml`, `samconfig.toml`, `events/` and `LambdaHandler`.

### 11. Tests
- Port `CookingProcessTest` and `EatingProcessTest` to call `UpdateProcessor` with a fake Telegram sender that captures outgoing messages, and assert on the replies (not just "not null").
- Add one Testcontainers PostgreSQL integration test that runs Flyway and a full cooking → eating flow.

### 12. Data migration and cutover
1. `pg_dump` the current production DB and restore it into the new Postgres. Flyway baselines the existing schema.
2. Start the server (its startup deletes the webhook) and smoke-test `/start`, cooking, eating and `/delete`.
3. Disable the Lambda function, but keep it for about a week.
4. **Rollback:** stop the server and `setWebhook` back to the Lambda URL.

### 13. Docs
- Rewrite the README "How to launch" section around `docker compose up`.
- Update the "Architecture" section (no Lambda, `UpdateProcessor`, per-user ordering).
- Create a `CLAUDE.md` at the repo root that summarizes the architecture, build/test commands (`mvn verify`, `docker compose up`), and points to `docs/prompts/00-conventions.md`, so later Claude Code sessions pick up the rules automatically.

### 14. Prepare for the next prompts (no feature work)
- Package layout that later prompts will extend: keep the existing `service/step/...` state machine, and make it easy to add new step services and inline-keyboard callback handlers (callback data must be namespaced, e.g. `diary:edit:123`, and stay within Telegram's 64-byte limit).
- Add a `user_profile` table only if trivial; otherwise leave it to prompt 03.
- Keep the per-user ordered executor (step 7) generic: later prompts add scheduled jobs (reminders) that also send messages and must not race with update processing for the same chat.

## Optional follow-ups (separate PRs)
- Upgrade `telegrambots` to the current major version (API changed: `telegrambots-longpolling` / `telegrambots-client`).
- Rename `UserStep.STEEPLES` → `IDLE`. Step names are stored in `users.step`, so this needs a Flyway data migration.
- Move the hand-written `SQLService`/`ParamSetter` layer to `JdbcClient` / Spring Data JDBC.

## Acceptance criteria
- `docker compose up` starts the bot locally with only `BOT_TOKEN` set in `.env`.
- All existing flows behave identically: `/start`, `/help`, `/cancel`, `/delete`, cooking, eating.
- No AWS/Lambda/SAM code or config remains in the repo.
- `mvn verify` is green in CI, including the Testcontainers test.
- Production data has been migrated and the bot runs on the new server.
