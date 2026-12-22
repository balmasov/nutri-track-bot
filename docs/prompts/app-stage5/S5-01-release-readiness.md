# S5-01: Everything before release that can be done without a VPS or a Play Console account

Long unattended run. **Do not ask me anything and do not wait for answers.** Work through the phases in order until
all are done or you truly cannot continue. We still have no VPS, no domain and no Google Play developer account:
everything here is done and proven on this computer, and what needs those accounts ends as a ready-to-follow
runbook.

Read first: the repo `CLAUDE.md` (with its "Personal project" section), `docs/prompts/00-conventions.md`,
`nutri-track-app/docs/ux/UX-FOUNDATION.md` (6.6 store declarations, 8.4–8.5), `nutri-track-app/docs/p2/P2-DESIGN.md`,
`docs/cutover.md`, `docker-compose.yml`, `deploy/Caddyfile`, `.github/workflows/`.

## Ground rules

- **Notes:** `nutri-track-app/docs/S5-01-NOTES.md`, starting with a morning summary:
  - PR links and CI state;
  - what was proven, and how;
  - what I must do (accounts, payments, decisions);
  - open questions, most important first.
  When something is unclear, choose what fits the docs and the existing code, write "Decided: X, because Y. Confirm or
  change." and go on. Update the notes after every phase.
- **Git:**
  - App PRs into `mobile-app`, stacked, one per part.
  - Server and deploy PRs into `master`, one per part.
  - Never merge, never push to `master` or `mobile-app`, never force-push. Post nothing outside GitHub.
- **Done means:**
  - the full app CI and `mvn verify` pass locally with 0 skipped tests, and the PR CI is green;
  - each change is checked on a device: the emulator, and the phone where it makes sense;
  - screens are checked in RU, and in EN at 200 % font.
- **Phone (stricter than before):**
  - Use only our app and the system Settings app. Never open, tap or read any other app (messages, mail, photos,
    browser, Wallet). If a share sheet or picker opens, cancel it.
  - Don't print or log any recovery phrase. Use test identities only, and delete them afterwards.
  - Before installing: an in-app backup, pulled outside the repo. Install with `adb install -r` only. Never
    uninstall and never clear data.
  - Restore every setting you change. If the phone is locked, don't try to get around it: do the rest.
- **Disk and resources:**
  - Before you start, measure free space on C: and write it down.
  - Everything Docker, the emulators or Gradle create tonight is removed when it is no longer needed and at the end:
    `docker compose down -v`, `docker system prune -af --volumes`, compact the WSL disk, stop the emulators and
    delete their snapshots, `gradlew --stop`, delete build outputs and temp files.
  - Keep one x86_64 API 35 system image and at most two AVDs.
  - Write the free space at the end.
- **No secrets in the repo.** A signing key, passwords and tokens live outside the repo and are only described in
  the notes.

## Phase 0: finish what is open

1. If the P2 stack (#53–#60) is not merged into `mobile-app` yet, finish it the way it was planned: in order, merge
   commits, CI green.
2. **Two P2 oddities, as one PR:**
   - When a coach's plan sets targets for a day, the diary doesn't ask for a goal. It shows "Goal from your coach's
     plan", read-only. The user's own goal comes back on days without plan targets.
   - Templates are deleted at once, with an Undo snackbar like every other delete. No dialog.

## Phase 1: the server, ready for production (PRs into `master`)

The server works but is not ready to operate. Make it so and prove it with a rehearsal on this computer.

1. **Compose:**
   - `env_file` with `path`/`required` fails on Compose 2.23. Either state a minimum Compose version and check it in
     the runbook, or use syntax that works on 2.20+. Decide and test both the old and the current Compose if you can.
   - Production runs **without the Telegram bot**: `BOT_MODE=none` is the production default in the runbook and
     needs no `BOT_TOKEN`. The bot stays available as an option, and nothing in the bot code is removed.
   - Rename the Caddy profile from `miniapp` to something that says what it is now (for example `https`), keep the
     old name working, and update the deploy job and the docs.
   - Set limits for a small VPS: JVM memory (`-XX:MaxRAMPercentage`), container memory limits, Docker log rotation
     (`json-file` with max-size and max-file) for every service.
2. **Backups of Postgres:**
   - Add a `backup` service or a scheduled job: a daily `pg_dump --format=custom` into a volume, keeping 7 daily and
     4 weekly copies, with the size and the result written to the app log as one line.
   - The food data can be re-imported, so say what the backup protects: the relay, the bot's users if it is ever
     turned on, the refresh state. Exclude what can be rebuilt if that makes it much smaller.
   - **Restore runbook, and a rehearsal:** take a dump of the running stack, wipe the stack, restore it, and show
     that the relay mailboxes and the pack manifest come back. Write the exact commands in the runbook.
3. **App versions:**
   - Add `GET /api/app/v1/status`, with no auth and no identity. It returns `minSupportedVersionCode`,
     `latestVersionCode` and an optional notice key, from env vars.
   - The app checks it with its normal food API calls (no extra request in offline-only mode). Below the minimum it
     shows "Please update the app" with a link to the store listing, and its food and relay calls stop. Above the
     minimum but below the latest it shows one dismissible line in More.
   - Tests on both sides, an OpenAPI update and the env vars in `.env.example`.
4. **Health and alerts that need no third party:**
   - The Docker healthcheck for every service.
   - A `status` line in the log for the weekly refresh: success or failure, sizes, duration.
   - A script `deploy/check.sh` that prints health, disk use of every volume, the last refresh, the last backup, and
     the relay's bytes and devices. The runbook explains how to run it from cron and mail the output, using the VPS's
     own tools.
5. **Full production rehearsal on this computer:**
   - Run the whole stack with `docker compose`, with Caddy using `tls internal` for a local name (a hosts entry, for
     example `api.nutritrack.test`) and the bot off.
   - Run a **full weekly refresh** once (FDC, OFF, packs) and measure the time, peak disk, final disk and peak memory.
   - Point a release-like build of the app on the emulator at it, through `adb reverse` or the emulator's host
     address, with the local CA installed in the emulator only. Search, scan through "123", download a pack, use the
     relay between two emulators, and open the status endpoint.
   - Write the measured numbers into the runbook as the sizing for the VPS: disk, RAM and CPU, with headroom.
6. **`docs/deploy/RUNBOOK.md`:** one document, from an empty VPS to a running service, written for me. It covers:
   - choosing a VPS by the measured sizing;
   - DNS records;
   - SSH keys only, a firewall (22, 80, 443), unattended security upgrades, a non-root user, Docker from the
     official repository;
   - the `.env` for production, every variable explained, with nothing secret in the repo;
   - the GitHub secrets for the deploy job;
   - the first data import, the first refresh, backups and restore, the check script and cron;
   - updating the app version numbers in the status endpoint;
   - rollback to the previous image;
   - what to watch in the first week.
   Update `docs/cutover.md` to say the bot cutover is optional now.
7. Clean up every container, volume, image and the WSL disk after the rehearsal.

## Phase 2: the Android app, ready for the store (PRs into `mobile-app`)

1. **Release build:**
   - R8 minify and resource shrinking on, with keep rules for libsodium, zxing-cpp, Ktor, kotlinx.serialization and
     SQLDelight. Run the whole release build on the emulator through every main flow to prove nothing is stripped
     that is needed.
   - An AAB, `versionCode`/`versionName` from one place, and the target SDK that Google Play requires now (check
     the current Play requirement and write it down with its date).
   - **Signing:**
     - Generate an upload keystore **outside the repo**.
     - The build reads its path and passwords from env vars or `~/.gradle/gradle.properties`.
     - Write in the notes where the keystore is and that I must back it up. With Play App Signing, a lost upload key
       can be reset, but it costs time.
   - `APP_API_BASE_URL`: the release build has no localhost default and fails to build without a real https URL.
     Cleartext only in debug, through the network security config.
   - Debug-only things stay out of the release build: "Pad texts", test hooks, test foods, logging. Add a test or a
     CI check that proves it.
2. **App identity:**
   - Design a simple app icon as an adaptive icon: a vector foreground, a monochrome layer for themed icons, and a
     background, in the app's colours. Use no third-party art, avoid a look like any existing brand, and make it
     easy to replace later.
   - Replace Android's reminder icon in notifications with a monochrome version of ours.
   - The app name stays "NutriTrack" in both languages unless the code says otherwise; note it.
3. **Legal and store texts** (EN for the US first, RU too). Put them in `nutri-track-app/docs/release/`, and the
   privacy policy also as a page our server serves at `/privacy`, linked from the app (Privacy and About) and from
   the listing:
   - **The privacy policy**, true to the code:
     - what leaves the phone: search text, barcodes and pack downloads to our server, nothing in offline-only mode;
     - the relay only after an explicit opt-in, with what it sees;
     - Android Auto Backup;
     - no account, no analytics, no ads, no third-party SDKs;
     - retention on the server, how to delete (Turn off), and contact by an email placeholder I will fill in.
     Mark it as a draft for me to review, and add no legal claims the code doesn't back.
   - The **Data safety** form, answered question by question with the reason from the code for each answer. The
     **health apps declaration** and anything else UX 6.6 lists.
   - The **store listing**: a short and a full description, without health claims or claims of medical accuracy, and
     feature graphic text.
   - **Store screenshots** from the emulator with real-looking demo data, never my data: phone, 7-inch and 10-inch
     tablet, EN and RU.
   - **Open-source licences** in About: every dependency through a licence plugin, the Inter font (OFL), USDA FDC (public
     domain, with the citation it asks for) and Open Food Facts (ODbL, with the attribution).
4. **Quality before release:**
   - **Monkey test:** `adb shell monkey` on the release build on the emulator, at least 30 minutes, several seeds.
     Fix every crash and ANR it finds.
   - **Performance:**
     - Measure cold start; add a baseline profile if it helps.
     - Measure the APK/AAB size and memory on the main screens.
     - Run StrictMode in debug and fix what it reports on the main flows.
     - Write the numbers in the notes.
   - **Accessibility:** one TalkBack pass over every screen through the accessibility tree, plus contrast and touch
     target checks with Android's accessibility test framework in instrumented tests.
   - **Updates:** install the previous build from `mobile-app` (before tonight), add data, then install the release
     candidate over it. Everything survives, including P2 contacts and the backup/restore round trip.
   - **The full regression on the phone:** every check in issues #32 and #39 and in the S4-01 hand tests, on the
     release candidate. Mark camera checks as morning tests. Tick the issues and comment the results. Fix what
     fails.
5. **The last P2 item, device sync, only if everything above is done:** link a second device by QR (UX 6.5), with the
   screen-lock check and the history choice, and the devices list with Remove. Same crypto rules as P2-DESIGN.md: a
   design section first, then the code, then tests and the two-emulator flow.

## Morning state

- Every PR is open and green.
- The notes are pushed, with the runbook and the release folder.
- The issues are updated.
- Everything is cleaned up, with the free space written down.
- A short list of what only I can do: buy a VPS and a domain, create the Play developer account, back up the upload
  key, review the privacy policy and fill in the contact email, do the camera checks.
