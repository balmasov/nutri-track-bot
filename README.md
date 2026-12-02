# [nutri-track-bot](https://t.me/NutriTrackBot)

This project is designed to help count calories. It currently has two main functions:

## Track Your Food:
**Format:**
- name: "your name"
- raw weight: "weight in grams"
- cooked weight: "weight in grams"

## Calculate Raw Weight from Cooked Weight:
**Example:** Bob cooked rice. He started with 150 grams of raw rice, and after cooking, the weight changed to 370 grams. Bob saved this information in NutriTrackBot. Whenever Bob wants to eat, he can use the bot to determine how much cooked rice he needs to consume to match 45 grams of raw rice. (In this case, he needs to take 111 grams of cooked rice)

Now you might be wondering: "Why the hell would Bob count all this?" The short explanation is that calorie counting is most accurate with raw food weights. The long explanation about nutrients and other details is here: [article in english](https://dev.to/ivanbalmasov/why-losing-weight-is-only-possible-with-programming-4ifo), [article in russian](https://habr.com/ru/articles/826814/).

## How to Launch This Project

You need [Docker](https://docs.docker.com/get-docker/) with Docker Compose and a bot token.

1. **Register your bot** with [@BotFather](https://core.telegram.org/bots#6-botfather) and copy the token.
2. **Configure:**
   ```sh
   cp .env.example .env
   # edit .env and set BOT_TOKEN=<your token>; everything else has working defaults
   ```
3. **Run:**
   ```sh
   docker compose up --build
   ```
   This starts PostgreSQL 16 and the bot. On startup the bot creates/updates the database schema
   (Flyway), deletes any webhook set for the token and starts long polling, so no public URL, HTTPS
   or ngrok is needed. Write to your bot in Telegram.

Health check: `curl http://localhost:8080/actuator/health` (includes the database).
Stop with `docker compose down` (add `-v` to also delete the database volume).

If `BOT_TOKEN` is missing the app stops at startup with a short explanation. `BOT_MODE=none` starts it
without connecting to Telegram (replies are only logged).

### Development without Docker for the app

Requirements: Java 21, Maven 3.9+, Docker (for PostgreSQL and the Testcontainers tests).

```sh
cd nutri-track-bot
mvn verify                      # unit tests + Testcontainers integration tests (*IT)
```

To run the app from the IDE or with `mvn spring-boot:run`, start only the database
(uncomment the `ports` of `postgres` in `docker-compose.yml`, then `docker compose up postgres`) and
set `BOT_TOKEN` and `DB_URL=jdbc:postgresql://localhost:5432/nutri_bot`. For debugging, use a normal
"Application"/"Spring Boot" run configuration with main class `com.nutritrack.bot.NutriTrackBotApplication`.

### Configuration

All settings come from environment variables (`.env` with Docker Compose); see
[`.env.example`](.env.example) for the full list:

| Variable | Default | Meaning |
|---|---|---|
| `BOT_TOKEN` | — (required) | Token from @BotFather |
| `BOT_USERNAME` | looked up via `getMe` | Bot username |
| `BOT_MODE` | `polling` | `polling`, `webhook` (reserved, not implemented yet) or `none` |
| `DB_URL`, `DB_USER`, `DB_PASSWORD` | compose postgres | JDBC connection (`DB_NAME` also names the compose database) |
| `BOT_EXECUTOR_THREADS` | `8` | Parallel processing lanes |
| `SHUTDOWN_TIMEOUT` | `30s` | How long shutdown waits for in-flight updates |
| `SPRING_PROFILES_ACTIVE=json-logs` | off | JSON log lines |

### Deployment

GitHub Actions ([`.github/workflows/ci.yml`](.github/workflows/ci.yml)) runs `mvn verify` on every pull
request. On a push to `master` it builds the image, pushes it to GHCR and deploys it to the VPS over SSH
(`docker compose pull && docker compose up -d`). The server needs Docker, a directory with `.env`
(`BOT_TOKEN`, a strong `DB_PASSWORD`, `APP_IMAGE=ghcr.io/<owner>/nutri-track-bot:latest`) and these
repository secrets: `VPS_HOST`, `VPS_USER`, `VPS_SSH_KEY`, `VPS_DEPLOY_PATH`, optionally `GHCR_READ_TOKEN`.
The one-time move from AWS Lambda is described in [docs/cutover.md](docs/cutover.md).

## How to Contribute to This Project
Find a task in the GitHub list of issues, code it, push it, and wait for approval. If you find something else you want to improve or fix, create an issue and code it.

## Architecture Explanation

The bot is a Spring Boot 3 application (Java 21) that receives Telegram updates by **long polling** and
stores data in PostgreSQL (schema `nutri_bot`, migrations in
`nutri-track-bot/src/main/resources/db/migration`, applied by Flyway at startup).

```
Telegram ──getUpdates──▶ NutriTrackPollingBot ──▶ UpdateDispatcher ──▶ ChatOrderedExecutor (lane = chatId mod N)
                                                                              │
                                                                              ▼
                     CountCaloriesBot ◀── reply ── StepService ◀── StepFactory ◀── UpdateProcessor
```

**Transport-agnostic core — `UpdateProcessor`.** For every update it does three things:

- **Request parsing:** the Telegram `Update` is turned into `CustomUpdate` (user, chat, text or button data, locale).
- **User identification:** the user and their current step (`UserStep`, stored in `users.step`) are loaded.
- **Service invocation:** the `StepService` for that step runs and returns the reply, which is sent through
  `CountCaloriesBot`. User mistakes are answered with a hint, other errors with a server error message;
  nothing escapes into the polling loop.

**Per-user ordering.** A step reads and then writes the user's state, so two updates of the same chat must
never run at the same time. `UpdateDispatcher` puts every update on `ChatOrderedExecutor`: `N` single-thread
lanes, the lane chosen by `chatId mod N`. Updates of one chat run one after another in arrival order;
different chats run in parallel. Anything else that messages a user (e.g. future reminders) must use the same
executor. On shutdown polling stops first, then in-flight updates finish, then the database pool closes.

**Steps.** A "step" is every available function in this bot, whether a command like `/start` or a keyboard
button like `Preparing`. Each step is a `StepService` bean that declares its `UserStep` via `step()`;
`StepFactory` maps steps to services. Each step can lead to a complete action and a message to the user, or
to another step, creating a sequence. For example:

- **Complete Step:** Command `/start`. The user receives the start message based on their chatId and language
  settings from the `CustomUpdate#locale` field. No need to save the step or anything in the database.
- **Multi-step:** The `Preparing` button. The bot guides the user through the cooking process, saving the
  necessary information in the database and updating the user's step. The next interaction continues from
  the previous step: `STEEPLES` → `SteplessServiceImpl`, `COOKING` → `CookingServiceImpl`, and so on.

Commands (`/start`, `/help`, `/cancel`, `/delete`) are `CommandHandler` beans selected by `CommandHandlerFactory`.

**Inline buttons of new features** use namespaced callback data `<feature>:<action>:<id>` (max 64 bytes, see
`CallbackData`) and are handled by a `CallbackHandler` bean for that feature; other callback data goes to the
step machine as before.

**Packages:** `core` (processor, dispatcher, executor, callbacks), `telegram` (long polling, startup, config),
`service` (steps, commands, messages, keyboards), `repository` (SQL in `resources/sql/queries.sql`,
HikariCP connections), `config`.
