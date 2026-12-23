# S5-01 notes: release readiness

## Morning summary (2026-12-22, updated 2026-12-23)

**The app side is merged into `mobile-app`** (December 23, on your word, after the check on your phone). The server side
goes into `master`, which is locked and needs a review, so it needs your administrator override. All of it had green CI.

| Full test runs on this computer | Tests | Failed | Skipped |
|---|---|---|---|
| Server, `mvn verify` | 423 unit, 137 integration | 0 | 0 |
| App up to #75 | 798 | 0 | 0 |
| App with #76 | 886 | 0 | 0 |

**What it can do now:** the server runs without the bot behind HTTPS, with backups, checks and a runbook with measured
sizes. The app has a signed release build, an icon, licences, store texts and pictures, and it can keep one diary on a
person's own phones.

**On your phone (December 23, 7:58 to 8:45):** it did not show up over USB on the first day; the next morning it did, and
the update and the open checks passed on it ([below](#on-the-phone)). What needs a person is in
[your list](#only-you-can-do-these).

### Pull requests

**Server, into `master`, in this order.** Each contains the ones before it, so its diff shrinks as they are merged.

| Order | PR | What | CI |
|---|---|---|---|
| 1 | [#62](https://github.com/balmasov/nutri-track-bot/pull/62) | `GET /api/app/v1/status`: supported app versions | green |
| 2 | [#63](https://github.com/balmasov/nutri-track-bot/pull/63) | Docker Compose for a small VPS: limits, health checks, log rotation, profile `https`, no bot | green |
| 3 | [#65](https://github.com/balmasov/nutri-track-bot/pull/65) | Daily backups and the restore script | green |
| 4 | [#66](https://github.com/balmasov/nutri-track-bot/pull/66) | `deploy/check.sh`, status line of the refresh, safer refresh | green |
| 5 | [#67](https://github.com/balmasov/nutri-track-bot/pull/67) | Privacy policy at `/privacy` (draft), no barcodes in the log | green |
| 6 | [#73](https://github.com/balmasov/nutri-track-bot/pull/73) | Policy: sync between your own phones. **Must be live before an app with device sync (#76) is given to anyone** | green |
| 7 | [#74](https://github.com/balmasov/nutri-track-bot/pull/74) | `docs/deploy/RUNBOOK.md` with the measured sizes | green |

**App, into `mobile-app`: merged on December 23, in this order.** The result has the same content as the tested #76.

| Order | PR | What | CI |
|---|---|---|---|
| 1 | [#64](https://github.com/balmasov/nutri-track-bot/pull/64) | Goal from the coach's plan, template delete with Undo | green |
| 2 | [#68](https://github.com/balmasov/nutri-track-bot/pull/68) | Which app versions the server supports: update required, new version, notice | green |
| 3 | [#70](https://github.com/balmasov/nutri-track-bot/pull/70) | Release build: R8, HTTPS only, signing key outside the repository, a check of the finished APK | green |
| 4 | [#71](https://github.com/balmasov/nutri-track-bot/pull/71) | Icon and reminder icon | green |
| 5 | [#72](https://github.com/balmasov/nutri-track-bot/pull/72) | Licences, privacy policy, Play Console answers, store texts and pictures | green |
| 6 | [#75](https://github.com/balmasov/nutri-track-bot/pull/75) | Quality: accessibility tests, StrictMode, fixes for restoring on the same phone and for a double tap on Back | green |
| 7 | [#76](https://github.com/balmasov/nutri-track-bot/pull/76) | Device sync | green (the first run failed because the Gradle plugin could not be downloaded; run again without a change) |

[#69](https://github.com/balmasov/nutri-track-bot/pull/69) is this file. It can be merged at any time.

## Only you can do these

1. **Create the Play developer account and find 12 testers now.** A new personal account must run a closed test with at
   least 12 people for 14 days in a row before Google lets it publish. This is the longest wait of the release.
2. **Buy a VPS (2 vCPU, 4 GB, 40 GB) and a domain,** then follow `docs/deploy/RUNBOOK.md`.
3. **Back up the upload key and its password** to a place that is not this computer. The key is
   `IdeaProjects\myAPP\kept\signing\nutritrack-upload.p12`, the password is in `.gradle\gradle.properties` in your user
   folder. With Play App Signing a lost upload key can be reset, but that takes days.
4. **Read the privacy policy** (EN and RU), then set the contact address and the date on the server.
5. Choose a licence for the code (question 1 below).
6. **On the phone, about five minutes:** scan a real barcode with the torch in a dim corner, a curved one (can, bottle) and
   a small one from 40 cm; TalkBack by ear; the CSV in Excel and Google Sheets; a reminder after a restart of the phone.
   Link a second device once under More → Devices and sync: the app asks for your screen lock, so nobody else can do it.
7. **Moving from this test version to the store version:** the store build has another signing key, so Android will not
   install it over the app that is on the phone now. Save a copy to a file first (More → Backup and export), uninstall,
   install from the store, restore.

## Open questions, most important first

1. **Which licence?** The app and the UX document say "open source", but the repository has no licence file, so legally
   nobody may reuse the code. Decided: the store text says only "The source code is public", because that is true today.
   Choose one (for example GPL-3.0 if copies must stay open, Apache-2.0 if not) and the texts can say more.
2. **Food names are English in the Russian app.** Russian words find them (1,936 aliases), but the lists show "Buckwheat
   groats, roasted, cooked". That is how it was decided in stage 2. For a Russian store listing it looks unfinished.
   Decided: listing in the US first, as the brief says. Confirm or change.
3. **Data safety form, "account".** Coach features and device sync make a random ID with keys. Google's page doesn't say
   whether that is an account. Decided: "no account", because the user never creates or enters anything, and deletion
   works anyway. Confirm or change.
4. **Audience 18+.** Decided: because calorie goals and coaching are meant for adults and a younger audience brings extra
   rules. Confirm or change.
5. **Barcode counter.** The server counts how often each barcode is asked for, without who asked (since the bot's
   barcode feature). Decided: keep it and say so in the policy, because it shows which products are missing. It could also
   go. Confirm or change.
6. **iOS:** the common code compiles, but the iOS part (screen lock, scanner) was written without ever being compiled (no Mac here).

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

- **The weekly refresh downloaded 450 MB for nothing.** USDA's servers hold the Branded file with two dates. A copy with
  the size of the loaded file is no longer fetched again.

### Measured: the whole system with the complete data

446,509 USDA foods, 537,632 products of Open Food Facts (from 4,979,518 lines).

| | First refresh | Weekly, only Open Food Facts new | After a restore |
|---|---|---|---|
| Time, without the 14.3 GB download | 22 min | 18 min, 9 of them the useless USDA download (now gone) | 30 min |
| Memory, all containers | **2.3 GB** | 1.5 GB | 1.5 GB |
| Memory, importer / database / app | 1507 / 682 / 292 MiB | 527 / 692 / 294 MiB | 672 / 512 / 311 MiB |
| CPU of the importer | 0.4 cores, at most 1.8 | 0.4 cores, at most 4.8 | 0.5 cores, at most 4.8 |
| Database on disk | 2.1 GB | 2.1 GB | 1.2 GB |
| Packs | 2.2 + 61.2 + 33.9 MB | unchanged, nothing published | the same three |

- In normal use: 0.9 GB. Images 2.0 GB, download cache 0.4 GB (0.9 GB while a file is replaced).
- Backup: 54 MB in 8 s. Restore after deleting every volume: 60 s.
- Sizing in the runbook: 4 GB of memory with 2 GB of swap, 2 vCPU, 40 GB.
- The Open Food Facts file was downloaded once and then read from disk, because this connection needs 7 to 11 hours for
  it. That a download goes on after a break was tested on its own.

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

Rehearsal with the release-like app on two emulators, over HTTPS with a local certificate authority:

| Check | Result |
|---|---|
| Status endpoint, search, a barcode typed through "123" | Work; "cottage cheese" and a pasta sauce found |
| All three food databases downloaded to the phone | 97 MB in at most 91 s, the app then takes 352 MB |
| Coach and student: invite, full diary, a plan | Both directions work |
| All volumes deleted, restored from the dump | Both apps go on; a message that was waiting arrives |
| One refresh after the restore | Open Food Facts and the three packs are back |
| Search during a refresh | 40 ms |
| The server's access log | Path templates only, no warning, no error |

## Phase 2: the app

### Decisions

- **Decided: the list of open-source licences is made in every build by the Gradle plugin AboutLibraries, shown by our own
  screen,** because a hand-kept list goes stale. None of the plugin's code is in the app. A new library under a licence
  other than Apache-2.0, MIT, BSD or ISC stops the build. Confirm or change.
- **Decided: JNA is used under Apache 2.0.** Its authors offer that or the LGPL, and Apache asks less of an app in a store.

- **Decided: no baseline profile of our own.** The one the libraries bring halves the work of the main thread at a start
  (205 → 110 ms), and compiling the whole app gives no more (115 ms). Confirm or change.
- **Decided: the name stays "NutriTrack" in both languages; the icon is a pot with a scale dial.** Confirm or change.
- **Target API 36 (Android 16).** Google Play requires it for new apps and updates since August 31, 2026 (checked on
  December 22, 2026).
- **Decided: "update required" stops search, packs and relay; the diary goes on.** A notice from the server shows for 24
  hours at most; a check happens at most every 6 hours, together with a request that is made anyway. Confirm or change.
- **Decided: the rehearsal build (`assembleRehearsal`) is the release code with its own id, name and key,** so it can be
  installed next to the real app. `-PREHEARSAL_SAME_ID` keeps the real id, only for update tests. Confirm or change.
- **Decided: the undo of a deleted template is in the dialog that lists the templates,** because a snackbar would be under
  it. Confirm or change.

### Device sync: decisions

The design is in `docs/p2/P2-DESIGN.md` §7.

- **Decided: every phone has its own keys; a phone that is removed needs no new keys on the others.** Confirm or change.
- **Decided: the later change wins, entry by entry.** Confirm or change.
- **Decided: the phone that has the diary scans, the new one shows the code,** and the screen lock is asked every time before
  the scanner. A phone without a screen lock must set one first. Confirm or change.
- **Decided: at most 5 phones, the code lives 5 minutes and works once.** Confirm or change.
- **Decided: not synced are the coach connection, plans, reminders, settings and a dish that is still cooking.** Confirm or
  change.
- **Decided: "Last update received" instead of "last active",** because the app doesn't know when the other phone was used.
  Confirm or change.

### Found and fixed on the way

- **Restoring a backup on the same phone lost what students had sent since the backup,** until they changed something. Now
  the coach's phone asks for it at once. The same for a student's newer plan.
- **A quick double tap on Back left an empty screen,** on every screen that opens from another one. The screen that was
  sliding out still took the second tap. Now every screen can be left only once; `LeavingTest` fails on the old app.
- **In offline-only mode Privacy still said that coach messages pass through our server.** Now it says "Paused". Covered by
  a unit test; the release candidate below was built just before this fix.
- **The camera picture covered the text of the invite scanner,** at normal font size too. Now it is cut to its square.
- **Two files were read on the main thread** (at the start and when the scanner opens). StrictMode is quiet now on all main
  screens, search, log, backup, restore, export, database download and scanner, except one note about the network library
  that costs nothing.
- **Device sync: foods logged together had another order on the second phone; an ID that only the sync used stayed on the
  server until the next start when the other phone stopped.** Both fixed with tests.
- **On the accept-invite screen and in the change-access, new-plan and copy-day dialogs, rows were 40 to 44 dp high;**
  now 48 dp. Found by the new accessibility test.
- **The time of a switched-off reminder was too pale to read** (contrast 4.27, the minimum is 4.5).

### What was proven, and how

| Check | Result |
|---|---|
| Accessibility test framework of Android on 44 previews and 6 coach screens, each in light, dark and at 200 % font | Passes on the emulator (API 35), about 25 s: `AccessibilityTest` |
| Licences and About in Russian, and in English at 200 % | Checked by eye on the emulator |
| The same framework on the running app: diary, sheets, recipes, report, everything under More, with two weeks of demo data | Passes: `AccessibilityWalkTest` |
| What TalkBack offers for a row, and what it reads out after it | Passes, on the debug build: `AccessibilityActionsTest`. By ear it was not tried |
| Update from the `mobile-app` of before tonight (schema 12 → 14) with diary, coach, student and plan | All 45 tables row for row the same, exchange goes on |
| Backup to a file and restore | Diary, contact and plan the same; the student's days come back by themselves |
| Device sync on two emulators, with a real camera path: the QR code hangs on a wall of the emulator's virtual room | Linked; 131 entries, recipes, cookware and saved meal the same on both; log and delete in both directions; coach features switched off, the sync goes on; Remove; link again without doubles; Stop. The server then knows neither phone |
| Device sync screens in Russian, and in English at 200 % | Checked by eye |
| A screenshot of the link code | Black |
| Monkey on the release build | 21 runs with different seeds, about 50 minutes, some with switching between apps: no crash. "Not responding" three times, see below |

**The three "not responding" of the monkey.** I found no fault of the app in them, but only a real phone can settle it.

- Twice the app waited for the graphics of the emulator while the computer was busy. Alone on a quiet computer it did not
  happen again.
- Once the app was started within milliseconds of a swipe home and its window stayed black without focus. In a repeat
  Google's Clock app froze in the same way, so it looks like Android 15's own gesture navigation.

### Measured: the app

Release build, emulator with API 35 (x86_64, 4 cores). A phone is slower.

| | |
|---|---|
| Cold start to the first frame | 0.4 s (median of 12; 0.31–0.42) |
| CPU of a cold start | 560 ms, 110 ms of it on the main thread |
| APK with all four processor types | 10.6 MB |
| App bundle for Google Play | 14.5 MB, of which the phone gets only its part |
| Memory: diary / search / recipes / report / camera | 38 / 54 / 60 / 60 / 66 MB |
| Memory after a monkey run of 3,600 events | 75 MB |

### On the phone

Pixel 10, Android 17, with your real diary. Backups first, both outside the repository, then `adb install -r` only.

| Check | Result |
|---|---|
| Update from the version of December 22 to the release candidate (R8, schema 12 → 14) | Every old row of every table is unchanged |
| Cold start | 0.1 s; the old debug version needed 0.5 s |
| 70 g dry rice by text; 200 g cooked → dry → Undo; another amount afterwards | Right amounts, the factor stays, Undo gives back the same entry |
| Recent at 200 % font | Names readable, amounts below them |
| Calories "Left" with a goal | "1,738 kcal left" |
| Offline-only: search, unknown barcode | Offline message, "No requests since the app started"; Privacy says "Paused" for coach messages |
| Torch | The camera service reports the light on, then off |
| Crash report | Offered once; Copy and Delete work, Share and Save open their system page (cancelled) |
| CSV | 18 entries, ml without grams, all columns of weighed foods filled. Share sheet cancelled |
| The lite offer of December 15 | Does not come again |
| Reminder with the new icon | "Snack?" set for 8:35 came at 8:45, inside the ten minutes Android may take. The pot icon is clear in the status bar |
| Phone as student: invite by link, daily totals, a plan | Both sides show 262 kcal; "Goal from your coach's plan"; withdrawing takes the goal away; leaving works |
| Phone as coach: invite, student with full diary, remove, turn off | The meal arrives; afterwards the server no longer knows the phone |

The coach checks used the debug version and a server on this computer, because the release build takes only an https
address on the internet. Over HTTPS the release build was tested on the emulator (phase 1).

**Restored:** calorie goal (none), "Eaten", font size, Online search, reminder off at 4:00 PM, notification permission off,
coach features off, `adb reverse` removed. Test entries are deleted. Left behind: two unknown barcodes in the list of
looked-up ones, and one withdrawn, empty test plan. **The phone now has the release candidate.** It has no server
yet, so online search finds nothing until there is one.

### Before that, on the emulator

The release candidate (R8, like the store build) on the emulator with API 35. Results are also in
[#32](https://github.com/balmasov/nutri-track-bot/issues/32) and
[#39](https://github.com/balmasov/nutri-track-bot/issues/39). What passed on the phone is ticked there.

| Check | On the emulator |
|---|---|
| Barcode by camera, from the wall of the virtual room | Found. After Log it is not read a second time while it stays in view, and it is read again after looking away |
| Coach invite by camera (hand test 9 of S4-01) | Works; "Daily totals" chosen, both sides show 1,588 kcal |
| A recipe from raw to portion, with a pot | 70 g raw, 996 g on the scale minus an 800 g pot = 196 g; the factor ×2.8 is saved, 98 g logged as 128 kcal |
| Dry rice by text; editing cooked to raw; Undo | Right amounts, Undo gives back the same row |
| Lite offer (with shorter limits), RU and EN at 200 % | Comes once, readable, "Try lite" works, stays away after a restart |
| Offline-only | Nothing sent; the server's own count did not move |
| Reminder | Came on time; still planned after a restart without opening the app |
| CSV export | The share sheet opens (cancelled). Cyrillic readable, unknown values empty |
| Crash report | Offered once; copy, share, save and delete work |

**Not tried anywhere:** a curved barcode, a small one from 40 cm, TalkBack by ear, the CSV in Excel or Google Sheets, a
draft with an ml product that was never weighed (box 18 of #39), the bot (boxes 36 and 37 of #39).

**Left as it is:** a phrase with both "raw" and "dry" and an amount ("rice raw 70g dry") is not read as an amount.

## Disk

Free space on C: at the start (11:29): **619.4 GB**.

At the end: **609.1 GB**. Of the difference, about 3 GB is the grown Gradle cache and Docker's
fresh, empty disk file. The rest is in none of the folders I used (Gradle, Android, projects, Docker, temp), so it is not
from files of this run that were left behind; what it is I don't know.

- Removed: all containers, volumes, images and the build cache of Docker; the 14 GB Open Food Facts file and all other
  temporary files; the snapshots and the data of both emulators; build outputs; the worktrees of tonight except the one
  of this file. The Gradle daemons are stopped.
- Docker's disk file was reset, because there are no admin rights here to compact it: 16.7 GB before, 1.5 GB after. That
  is the way you approved in the plan of the last run. Docker was empty before.
- Kept: one system image (API 35, x86_64) and two AVDs, `Pixel_7_API_35` and `Student_API_35`, both empty. The Gradle
  cache (8.8 GB) stays, because every build needs it.
- `IdeaProjects\myAPP\kept` holds the upload key, made tonight, and the phone backups of December 22 and 23. Do not delete it.
