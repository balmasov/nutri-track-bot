# S5-01 notes: release readiness

> Work in progress. The morning summary at the top is written last; everything below is updated after every phase.

## Pull requests

Nothing is merged. Server PRs go into `master` in this order; each contains the ones before it, so its diff shrinks as
they are merged.

| Order | PR | What |
|---|---|---|
| 1 | [#62](https://github.com/balmasov/nutri-track-bot/pull/62) | `GET /api/app/v1/status`: supported app versions |
| 2 | [#63](https://github.com/balmasov/nutri-track-bot/pull/63) | Docker Compose for a small VPS: limits, health checks, log rotation, profile `https`, no bot |
| 3 | [#65](https://github.com/balmasov/nutri-track-bot/pull/65) | Daily backups and the restore script |
| 4 | [#66](https://github.com/balmasov/nutri-track-bot/pull/66) | `deploy/check.sh`, status line of the refresh, safer refresh |
| 5 | [#67](https://github.com/balmasov/nutri-track-bot/pull/67) | Privacy policy at `/privacy` (draft), no barcodes in the log |

App PRs go into `mobile-app`:

| Order | PR | What |
|---|---|---|
| 1 | [#64](https://github.com/balmasov/nutri-track-bot/pull/64) | Goal from the coach's plan, template delete with Undo |
| 2 | [#68](https://github.com/balmasov/nutri-track-bot/pull/68) | Which app versions the server supports: update required, new version, notice |
| 3 | [#70](https://github.com/balmasov/nutri-track-bot/pull/70) | Release build: R8, HTTPS only, signing key outside the repository, a check of the finished APK |

## Only you can do these

1. **Create the Play developer account and find 12 testers now.** A new personal account must run a closed test with at
   least 12 people for 14 days in a row before Google lets it publish. This is the longest wait of the release.
2. Buy a VPS and a domain, then follow `docs/deploy/RUNBOOK.md`.
3. Read the privacy policy (EN and RU), then set the contact address and the date on the server.
4. Back up the upload key and its passwords.
5. Choose a licence for the code (question 1 below).
6. The camera checks on the phone.

## Open questions, most important first

1. **Which licence?** The app and the UX document say "open source", but the repository has no licence file, so legally
   nobody may reuse the code. Decided: the store text says only "The source code is public", because that is true today.
   Choose one (for example GPL-3.0 if copies must stay open, Apache-2.0 if not) and the texts can say more.
2. **Data safety form, "account".** Coach features make a random ID with keys. Google's page doesn't say whether that is
   an account. Decided: "no account", because the user never creates or enters anything, and deletion works anyway.
   Confirm or change.
3. **Audience 18+.** Decided: because calorie goals and coaching are meant for adults and a younger audience brings extra
   rules. Confirm or change.
4. **Barcode counter.** The server counts how often each barcode is asked for, without who asked (since the bot's
   barcode feature). Decided: keep it and say so in the policy, because it shows which products are missing. It could also
   go. Confirm or change.

## Phase 1: the server

### Decisions

- **Decided: Compose 2.21 or newer, with the short `env_file: .env`,** because the long form fails before 2.24. Tested
  with 2.21.0, 2.23.3 and 5.8.1. A `.env` must exist, even an empty one. Confirm or change.
- **Decided: production starts the weekly refresh from cron, in a container of its own** (`DATA_REFRESH_ENABLED=false`),
  because a refresh that runs out of memory can then not take the API down. Confirm or change.
- **Decided: the deploy job is skipped until the repository variable `DEPLOY_ENABLED` is `true`,** because every push to
  `master` failed there without a server. It now also writes the exact image into `.env`, so that cron uses the same one.
  Confirm or change.
- **Decided: the backup is its own container, and its log line is in `docker compose logs backup`,** not in the app's log
  as the brief said, because a stopped app must not stop the backups. Confirm or change.
- **Decided: the USDA foods are in the backup, Open Food Facts and the packs are not.** A new import would give the foods
  other ids, and the apps and packs refer to the ids. Confirm or change.
- **Decided: the status endpoint works without the app key, and the server refuses to start when the latest version is
  below the minimum,** because that mistake would lock out every app. Confirm or change.
- **Decided: the profile is called `https` and the variable `PUBLIC_DOMAIN`;** `miniapp` and `MINIAPP_DOMAIN` still work.

### Found and fixed on the way

- **A dropped connection failed the whole refresh, a silent one hung it for ever.** The Open Food Facts file is 14 GB and
  is imported while it is downloaded. Now it goes on where it stopped.
- **After a restore the server would have published an empty product database,** and the apps would have replaced their
  full one with it. A pack without rows is no longer published.
- **The log named every barcode that was looked up live at Open Food Facts.** The README allowed it, `CLAUDE.md` forbids
  it. Now it doesn't, so the policy can say so.

### What was proven, and how

Test server: an Ubuntu 24.04 container with Docker from the official repository, set up with the runbook's own commands.

| Check | Result |
|---|---|
| SSH: keys only, no root | A login without the key and one as root are refused, although the provider's file allowed passwords |
| Backup copied off the server over SSH | Same SHA-256 on both sides |
| Everything deleted (`down -v`), then restored from that file | 16 s; both test phones log in with their old keys, the waiting message and the open invite are unchanged |
| 40 simulated days of backups | 7 daily and 4 weekly copies stay |
| Rollback to an older image while the database is newer | Starts and is healthy, one warning in the log |
| `check.sh`: failed, killed and old refresh, full disk, stopped backup, stopped Caddy | Each is reported in the first lines, exit code 1 |
| Mail from cron | Arrives at a local test mail server, through `msmtp` as in the runbook |
| Stopping only the relay in Caddy | Relay answers 503, food search goes on |

## Phase 2: the app

### Decisions

- **Decided: the list of open-source licences is made in every build by the Gradle plugin AboutLibraries, shown by our own
  screen,** because a hand-kept list goes stale. None of the plugin's code is in the app. A new library under a licence
  other than Apache-2.0, MIT, BSD or ISC stops the build. Confirm or change.
- **Decided: JNA is used under Apache 2.0.** Its authors offer that or the LGPL, and Apache asks less of an app in a store.

### Found and fixed on the way

- **On the accept-invite screen and in the change-access, new-plan and copy-day dialogs, rows were 40 to 44 dp high;**
  now 48 dp. Found by the new accessibility test.
- **The time of a switched-off reminder was too pale to read** (contrast 4.27, the minimum is 4.5).

### What was proven, and how

| Check | Result |
|---|---|
| Accessibility test framework of Android on 44 previews and 6 coach screens, each in light, dark and at 200 % font | Passes on the emulator (API 35), about 25 s: `AccessibilityTest` |
| Licences and About in Russian, and in English at 200 % | Checked by eye on the emulator |

## Disk

Free space on C: at the start (11:29): **619.4 GB**.
