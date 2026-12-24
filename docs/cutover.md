# Cutover runbook: AWS Lambda → Docker server

> **Optional.** The server for the mobile app runs without the Telegram bot (`BOT_MODE=none`) and needs nothing from
> this document: set it up with [deploy/RUNBOOK.md](deploy/RUNBOOK.md). Do this move only if you want the bot to run on
> the same server. The Lambda bot and its database are independent of the new server and can also simply be switched off
> ([step 6](#6-retire-lambda-keep-it-for-about-a-week)); then the old users' dishes stay in the old database.
>
> On a server that already runs for the app, the database is in use: **do not run `docker compose down -v` and do not
> restore the old dump into it as step 3 says**, because the schema and the relay's data are already there. Take a backup
> first and move the old users and foods in with a migration of their own; that step is not written yet.

One-time move of the production bot from AWS Lambda (webhook) to the Docker Compose server
(long polling), including the data. It has not been rehearsed against production; the
Flyway part is rehearsed by `LegacyDatabaseBaselineIT` (a pre-Flyway schema with data is baselined at V1,
only V2 runs, existing users keep their food).

**Idea:** deleting the webhook stops delivery to Lambda, but Telegram keeps new updates queued for up to
24 hours for `getUpdates`. So: delete the webhook → the old database stops changing → copy it → start the
server, which picks up the queued updates. Users see a delay of a few minutes, and no message is lost.

Expected downtime: the time to dump and restore the database (minutes for this data size).

## 0. Prerequisites (any time before)

- A VPS with Docker Engine and the Compose plugin, outbound HTTPS to `api.telegram.org`.
- PostgreSQL 16 client tools (`pg_dump`, `pg_restore`, `psql`) on a machine that can reach the old
  database. `pg_dump` must be at least the major version of the old server.
- The old database connection data: the Lambda's `CCH_URL`, `CCH_USER`, `CCH_PASS`
  (`CCH_URL` is a JDBC URL, `jdbc:postgresql://<host>[:port]/<db>`).
- The production `BOT_TOKEN` (the Lambda's `BOT_TOKEN`).
- Automatic deploys, if wanted: the secrets and the variable `DEPLOY_ENABLED`
  ([RUNBOOK, section 12](deploy/RUNBOOK.md#12-automatic-deploys)).

Shell variables used below (set them in your terminal, do not commit them):

```sh
export BOT_TOKEN='123456:ABC...'                       # production token
export OLD_DB='postgresql://USER:PASS@HOST:5432/DB'    # old database, from CCH_URL/CCH_USER/CCH_PASS
export DEPLOY=/opt/nutri-track-bot                      # = VPS_DEPLOY_PATH
```

## 1. Prepare the server (no user impact)

```sh
sudo mkdir -p "$DEPLOY" && cd "$DEPLOY"
# copy docker-compose.yml from the repository (the deploy job also does this)
cat > .env <<EOF
BOT_TOKEN=$BOT_TOKEN
DB_NAME=nutri_bot
DB_USER=nutri
DB_PASSWORD=$(openssl rand -base64 24)
APP_IMAGE=ghcr.io/balmasov/nutri-track-bot:latest
EOF
chmod 600 .env
docker login ghcr.io            # only while the package is private
docker compose pull
docker compose up -d postgres   # database only; do NOT start the app yet
```

Merge the migration PR to `master` first, so CI has pushed `ghcr.io/balmasov/nutri-track-bot:latest`.
The deploy job will start the app; if it ran before step 3, stop it: `docker compose stop app`, then
reset the database: `docker compose down -v && docker compose up -d postgres`
(otherwise Flyway has already created an empty schema and the restore below conflicts).

Optional dry run now: do steps 3–4 without step 2 (the data will be slightly stale), check the counts,
then `docker compose down -v` and start again from `docker compose up -d postgres`.

## 2. Stop delivery to Lambda

Record the current webhook (needed for rollback), then delete it **without** dropping pending updates:

```sh
curl -s "https://api.telegram.org/bot$BOT_TOKEN/getWebhookInfo" | tee webhook-info.json
# note "url", e.g. https://xxxx.execute-api.<region>.amazonaws.com/Prod/cch
curl -s "https://api.telegram.org/bot$BOT_TOKEN/deleteWebhook?drop_pending_updates=false"
```

From now on Lambda receives nothing; updates queue at Telegram. Wait ~30 s so a running Lambda invocation
can finish its database writes.

## 3. Copy the data

```sh
pg_dump "$OLD_DB" --format=custom --no-owner --no-privileges --schema=nutri_bot --file=nutri_bot.dump

# copy nutri_bot.dump to the server if you dumped elsewhere, then on the server:
docker compose exec -T postgres pg_restore -U nutri -d nutri_bot --no-owner --no-privileges --exit-on-error \
  < nutri_bot.dump
```

Verify that counts match:

```sh
psql "$OLD_DB" -Atc "select (select count(*) from nutri_bot.users), (select count(*) from nutri_bot.foods)"
docker compose exec -T postgres psql -U nutri -d nutri_bot -Atc \
  "select (select count(*) from nutri_bot.users), (select count(*) from nutri_bot.foods)"
# the id sequence must be past the highest id
docker compose exec -T postgres psql -U nutri -d nutri_bot -Atc \
  "select (select last_value from nutri_bot.foods_id_seq) >= coalesce((select max(id) from nutri_bot.foods), 0)"
```

## 4. Start the server

```sh
docker compose up -d app
docker compose logs -f app
```

Expect in the log: Flyway `Successfully baselined schema "nutri_bot" with version: 1`, then
`Migrating schema "nutri_bot" to version "2 - indexes"`, `Webhook deleted`, `Registered 4 bot commands`,
`Long polling started for @<bot>`. Then the queued updates are processed.

```sh
curl -fsS http://127.0.0.1:8080/actuator/health          # {"status":"UP",...}
docker compose exec -T postgres psql -U nutri -d nutri_bot -c \
  "select version, type, success from nutri_bot.flyway_schema_history order by installed_rank"
# expect: 1 BASELINE t, 2 SQL t
```

## 5. Smoke test (from a Telegram account)

1. `/start` → greeting and the *Preparing* / *Eating* keyboard.
2. *Preparing* → name `cutover test` → raw `100` → cooked `250` → summary with 100.0 / 250.0 gr.
3. *Eating* → your existing dishes plus `cutover test` are listed → pick `cutover test` → `40`
   → "You need 100.0 grams of prepared cutover test".
4. `/cancel` → "You can start over now!".
5. `/delete` → pick `cutover test` → it is deleted, other dishes remain. `/cancel`.
6. `/help` → help text.

Check that an existing user's dishes are still there (step 3), and that the log shows `update_id=` /
`user_id=` on each processing line and no `ERROR`.

## 6. Retire Lambda (keep it for about a week)

- Disable without deleting: set the function's reserved concurrency to 0
  (`aws lambda put-function-concurrency --function-name telegramBotHandler --reserved-concurrent-executions 0`),
  or remove the API Gateway trigger. The webhook is already gone, so this only guards against someone
  setting it again.
- After a week without issues: delete the function, the API Gateway API, the SAM/CloudFormation stack and
  its IAM role, the old database (after a final backup), and the `AWS_*` secrets in GitHub.

## Rollback

Possible until Lambda is deleted.

1. Stop the server so it stops polling: `docker compose stop app`.
2. If the server has already handled real updates and you want to keep that data, copy it back
   (otherwise skip; changes made on the new server are lost):

   ```sh
   docker compose exec -T postgres pg_dump -U nutri -d nutri_bot --data-only --format=custom \
     --table=nutri_bot.users --table=nutri_bot.foods --table=nutri_bot.foods_id_seq > back.dump
   psql "$OLD_DB" -c "truncate nutri_bot.foods, nutri_bot.users"
   pg_restore -d "$OLD_DB" --data-only --no-owner --no-privileges --disable-triggers back.dump
   ```

   (`--disable-triggers` needs a superuser; without it restore `users` before `foods`.)
3. Re-enable Lambda (remove the reserved concurrency of 0) and point Telegram back to it, using the URL
   recorded in step 2:

   ```sh
   curl -s "https://api.telegram.org/bot$BOT_TOKEN/setWebhook" --data-urlencode "url=<old webhook url>"
   curl -s "https://api.telegram.org/bot$BOT_TOKEN/getWebhookInfo"
   ```

   Do not start the server again while the webhook is set: on startup it deletes the webhook.
