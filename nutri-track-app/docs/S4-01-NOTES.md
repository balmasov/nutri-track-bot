# S4-01 notes: coach and student (P2), end-to-end encrypted

## Morning summary (2026-12-22)

**The machine is clean, hand tests 1–20 passed except the real-camera part of test 9, which needs your hand. One bug
was found and fixed with a test, and CI is green on all ten PRs.** Test 20 ran on emulators only. Nothing was merged,
nothing was pushed to `master` or `mobile-app`, nothing was posted outside GitHub. Free space on C: went from 120 GB to
570 GB, most of it through your other session (below).

**Please look at these first:**

1. **I opened one of your SMS threads by accident.** A tap at the left edge of the phone's screen landed on the
   floating chat bubble of Messages. Nothing was typed or sent, I went back at once and deleted that screenshot, but
   the thread may now be marked as read. After that my script refused to tap near the bubble or in any other app.
2. **Two things need your hand** (test 9): scan the invite QR code with a real phone camera, and with the phone's own
   camera app.
3. **One test food stays in the phone's food cache:** "Oats, dry" (id 880000001, from my local test server). The app
   has no way to remove a cached food, and I did not edit the phone's database by hand. The database also keeps one
   undone test meal and one withdrawn test plan, which the app does not show. Your 25 diary entries are unchanged.
4. **Two of the 12 words** of the phone's test phrase were printed once in my session's own output. They are not in the
   notes, the repo or a screenshot. That identity was deleted when coach features were turned off, so the phrase is
   worthless now.
5. **The phone keeps the #60 debug build** with database schema 12, as planned. It talks to `http://localhost:8080`,
   so online search does nothing without the local server.

### Clean-up

Free space on C:

| When | Free |
|---|---|
| Dec 18 (last run) | 0.25 GB |
| Dec 22, before this run | 120 GB |
| After the clean-up (07:58, both sessions) | 485.8 GB |
| After my part of the clean-up | 507 GB |
| End of the run | 569.6 GB |

This is far above 40 GB, so nothing more has to go. What else could go is listed below the table.

**Done by this run:**

| Path | Before | After | What |
|---|---|---|---|
| `~\.android\avd\Pixel_API_26.avd` | 12.80 GB | 0 | AVD deleted |
| `~\.android\avd\Pixel_API_31.avd` | 13.48 GB | 0 | AVD deleted |
| `~\.android\avd\Pixel_7_API_35.avd` | 6.54 GB | 0.02 GB | Snapshot removed, data wiped again at the end; kept for the coach |
| `~\.android\avd\Student_API_35.avd` | – | 0.02 GB | New, for the student, from the same API 35 image; wiped at the end, and it still boots |
| `Sdk\system-images\android-26` | 3.14 GB | 0 | Deleted |
| `Sdk\system-images\android-31` | 4.22 GB | 0 | Deleted |
| `Sdk\system-images\android-35` | 3.50 GB | 3.50 GB | Kept (the one x86_64 image) |
| 10 merged worktrees `nutri-track-bot-*` (s2-01 to s2-04, s3-01, s3-01-server, s3-02, stage1, ui-foundation, ux) | 1.75 GB | 0 | `git worktree remove`; every commit is merged |
| `~\.gradle` 8.14.3: cache and distribution | 0.43 GB | 0 | Deleted, with the daemon logs of eight old versions |
| Build outputs in the three nutri-track-bot checkouts | 0.65 GB | 0.19 GB | Deleted, again at the end |
| Docker: this run's container, image and volume, then `docker system prune -af --volumes` | 8.98 GB | 0.07 GB | Removed, the Testcontainers images too; then `docker-desktop-data` was reset and Docker started again. It is empty |

**Done by your other session, "Docker full cleanup", at the same time** (its own numbers; you had asked it for these,
I did not do them):

| What | Freed |
|---|---|
| Docker: 19 containers, 84 images, 274 volumes, build cache, then `docker-desktop-data` unregistered | 167 GB |
| Clipchamp data reset | 128.6 GB |
| 4 VirtualBox VMs | about 99 GB |
| WSL Ubuntu unregistered (SSH keys and matrix inventory saved in `~\ubuntu-backup`) | 45.5 GB |
| `%TEMP%` files older than 2 days | about 12 GB |
| Ollama | about 9.4 GB |
| Vagrant `.vagrant.d` | 6.6 GB |

Free space rose by about 40 GB more while I was testing. I did not do that. That session had said it would turn
hibernation off and remove old worktrees of your work projects, and hibernation is off now.

**What else could go** (listed only, not touched): JetBrains caches and settings 17.1 GB (`AppData\Local` and
`Roaming`), `.gradle` 8.6 GB (two versions are in use), npm cache 3.3 GB, `.jdks` 2.6 GB, Playwright browsers
1.6 GB, pip 1.1 GB, NuGet 1.1 GB, `.m2` 1.1 GB, uv 1.0 GB, and the worktrees of your work projects.

**Kept for you in `myAPP\kept\`:** the phone's in-app backup and a raw copy of its app data (`phone-backup-2026-12-22`),
and `UX-FOUNDATION-from-nutri-track-bot-ux.md`, an untracked file from a removed worktree that differs from the tracked
one. The same in-app backup is also in the phone's Downloads (`nutritrack-backup-2026-12-22.json`).

Commit `03b7eb0` ("Add the Android app …") in the main checkout, branch `claude/project-thread-8lvlwd`, exists only on
this machine. I left it alone.

### Hand tests

Phone = Pixel 10 (your diary, upgraded in place from app 0.1), the other person = an API 35 emulator. Roles were
switched once. Screenshots: `docs/screenshots/stage4/p9-*.png`. On phone shots the status bar is cropped, and the grey
box covers the chat bubble.

| # | Test | Result |
|---|---|---|
| 1 | Backup, then `install -r` | Pass. Schema 8 → 12, integrity ok, all tables kept their rows |
| 2 | Turn on, 12 words, name | Pass |
| 3 | Screenshot of the phrase, recent apps | Pass: black, and blank in recent apps |
| 4 | Copy the phrase | Pass: preview shows dots; still there after 14 s, gone after 68 s |
| 5 | Save as file | Pass: 12 words in the file; the file was deleted |
| 6 | Only offline | Pass: banner, turning off refused with the reason |
| 7 | 200 % font, English, settings | Pass |
| 8 | Invite with QR code and link | Pass |
| 9 | Scan the QR code | Pass with an emulator's virtual camera. **Not run: a real camera, and the phone's own camera app** |
| 10 | Daily totals and the preview | Pass: the coach sees totals only |
| 11 | Change, stop, share again, leave | Pass: the coach's list follows each |
| 12 | Remove a student, cancel an invite, share sheet | Pass; the share sheet was closed, nothing sent |
| 13 | "No entries for 2+ days" | Pass. The rule counts from the last entry, so I logged one meal three days back instead of changing a clock |
| 14 | A meal arrives within seconds | Pass |
| 15 | New plan, targets, copy day, send | Pass: "waiting", then "received" |
| 16 | Ate as planned, edit, skip, undo, goals | Pass |
| 17 | Edit a sent plan, template, delete a draft | Pass |
| 18 | 200 % font, English, plan screens | Pass |
| 19 | "Invite again" hint | Pass (read, not tapped) |
| 20 | Move to a new phone | Pass, **on emulators only**, so your diary was not copied to another device |
| 21 | Withdraw and send again | Pass |
| – | Roles switched: phone as student | Pass, with one bug (below) |

**The emulator flow with the final #60 code** also passed: a moved identity with a plan sent in between (the plan
arrived after the claim), withdraw and send again, and the copied phrase cleared at the next start after the app was
killed 0.7 s after Copy.

### Fixed

- **An old coach's plan was shown as the new coach's** (#60,
  [`8d9665a`](https://github.com/balmasov/nutri-track-bot/commit/8d9665a)). After you leave one coach and accept
  another, "Plan from your coach" still showed the first coach's plan. The card now shows only the current coach's
  plan. A plan you already received stays in your diary, as designed.
  - Test: `P2PlansTest.aPlanOfTheCoachTheStudentLeftStaysInTheDiaryButIsNotTheNewCoachsPlan`. It failed before the fix.
  - Rechecked on the phone with the fixed build: the old plan is gone from the card, and on the emulator the current
    coach's plan shows. Screenshots `p9-fix-old-coach-plan-*.png`.
- Nothing failed on the server, so #52 has no new commit.

**Not fixed, your call** (both work as built, but read oddly):

- The diary asks "Want a daily calorie goal?" even on days when a coach's plan already sets the target.
- Deleting a plan template happens at once, without a question or an Undo. Deleting a draft asks first.

### CI

| PR | State | Head |
|---|---|---|
| #52 | green (`mvn verify` with all ITs, Mini App) | `043fbae` |
| #51, #53, #54, #55, #56, #57, #58, #59 | green, unchanged by this run | `47ece2f`, `a552904`, `ed38e67`, `faa120a`, `098d512`, `a6c8b69`, `f618349`, `d31c350` |
| #60 | green on the fix `8d9665a`, on the second attempt | `8d9665a`, then this notes commit |

The first attempt on `8d9665a` failed before it compiled anything: the runner could not download the SQLDelight plugin.
The same job passed when it was run again. All ten PRs are open and mergeable.

Locally the app's CI set passed too: 492 shared tests, this time with `RealRelayTest` (Docker works again), and 272
host tests, 0 failures, 0 skipped.

### Settings, changed and restored

| Where | Setting | During the run | Now |
|---|---|---|---|
| Phone | Font size | 200 % for tests 7 and 18 | 100 %, restored |
| Phone | Food databases | Only offline for test 6 | Online search, restored |
| Phone | Coach features | On, name "Coach" | Off, as before. The test student, plan and template were deleted first |
| Phone | `adb reverse` on port 8080 | On | Removed, restored |
| Phone | Test meal | One, logged with "Ate as planned" | Undone; your 25 entries are the same as before |
| Windows | Emulator clipboard sharing | Off | On (`true`), restored |

How the clipboard sharing was turned off: registry value `clipboardSharing` in
`HKCU\Software\Android Open Source Project\Emulator\set`, set to `false` before the emulators started.

### Decided in this run

46. **The "new phone" of the moved-identity check.** Decided: a second Android user on Anna's emulator, because a third
    emulator would have left under 3 GB of memory. It is a separate installation with its own data. Confirm or change.
47. **The local Postgres.** Decided: plain `docker run` instead of the repo's compose file, because that file fails on
    this machine's Compose 2.23.3. Confirm or change.
48. **Gradle 9.4.1 stays.** Decided: keep it next to 9.9.3, because about 90 of your work checkouts use it. Confirm or
    change.
49. **Test foods.** Decided: four foods with ids 880000001–880000004 in the local test database only, because it has no
    food data. One of them reached the phone's cache (see above). Confirm or change.
50. **Plans of a former coach.** Decided: they stay in the diary and leave only the "Plan from your coach" card, because
    a received plan is part of the student's record. Confirm or change.

### Merge steps for you

Use **"Create a merge commit"** everywhere, not squash.

1. **You merge #52 → `master`** (bypass). A push to `master` deploys nothing yet, because the deploy secrets are not set.
2. **Tell me, and I do the rest in order, with merge commits:** `master` → `mobile-app`, then #51, #53, #54, #55, #56,
   #57, #58, #59, #60. Each one gets its base changed to `mobile-app`, and I wait for its CI before merging.

## Earlier summary (2026-12-18)

**Everything on the re-check list is fixed, with tests, and CI is green on #52 and #60. Hand tests 1–20 were not run,
because the phone is locked again.** Nothing was merged, nothing was installed or changed on the phone, nothing was
posted outside GitHub.

### What is fixed

- **#52, three new commits** (`c0ad175`, `a044abf`, `043fbae`):
  - A sender may have at most 64 MiB **waiting**, sent but not acked, in all mailboxes together. Beyond that it gets
    the per-item error `sender_full`. This sits next to the 64 MiB daily quota: `RELAY_SENDER_WAITING_BYTES`, in
    `.env.example`, with the index in `V14`.
  - The rate limiter looks for idle clients in a full map at most once a second. Before, it scanned the whole map
    on every request.
  - Tests: `RelayLimitsIT` covers the waiting cap and the daily and relay-wide caps together with it;
    `AppApiRateLimiterTest` +1.
  - §3.2 and §3.4 of P2-DESIGN.md now state how long `relay_full` can last. Filling 2 GiB needs at least 64 devices
    that have logged in (64 mailboxes of 32 MiB, and 32 senders with 64 MiB waiting each). From one IPv4 address
    that takes until the fourth day; with many IPv6 /64s, minutes. It stays full for as long as the attacker keeps
    re-sending, and ends at the latest 30 days after it stops.
  - **Correction** to my re-check comment on #52: it said one IPv4 address fills the cap "in under two days". It
    forgot the 32 MiB per-mailbox cap. The fourth day is right, and it was already true before the waiting cap. What
    the waiting cap changes is that one device can no longer pile up 30 days × 64 MiB ≈ 1.9 GiB on its own.
- **#60, three new commits plus a merge of #52** (`361c3b1`, `1f17013`, `4cea7b8`):
  - **Your rule 4.** A message is dropped and acked only when its body is invalid: it doesn't open, doesn't decode
    or validate (`IllegalArgumentException`, which includes `SerializationException`), or has an unknown type. On a
    database error or any other exception the handler is rolled back and the message is **not** acked. That page
    stops there, so the message comes again at the next poll. If it fails 5 polls in a row it is dropped and counted
    (`p2_failing`, schema 12). The poll reports such a message as `held`.
  - **Replay.** A message stamped more than 10 minutes ahead of the phone's clock is dropped. Processed ids are
    pruned 60 days after the later of their processing and their `sent`.
  - **`plans_request`** is answered at most once every 6 hours per student (`p2_plans_answer`, schema 12). A request
    within that time is not thrown away: it waits and is answered when the 6 hours are over. So a move back within
    6 hours loses no plan; the plans arrive up to 6 hours later. This is a test, and it is in §3.4.
  - **The copied phrase.** The clip's system stamp is kept in the app's preferences (no backup holds them). When the
    app has focus again at the next start (the only time it may read the clipboard), the phrase is cleared if it is
    still there. Only that copy is cleared, never a later one.
  - **Tests:** `P2SecurityTest` +4 (invalid body; retried at the next poll; dropped after 5 polls; future stamp and
    pruning), `P2MovedTest` +1 and one changed (claim back within 6 hours), `SecretClipTest` (6). Schema 12 is
    `11.sqm`, checked by `verifySqlDelightMigration`.
  - P2-DESIGN.md §2.2, §3.4 (three rows), §4, §5 and §6 are updated.

### Checks

- **GitHub CI is green.** #52 `mvn verify` passed: unit tests plus all Testcontainers ITs, including `RelayLimitsIT`
  and `RelayApiIT`. #60's "App" job passed, including `RealRelayTest` against the relay built from the checkout.
- **Local checks.**
  - Server: `mvn test` passed, 401 tests.
  - App: the CI task set passed, with 489 shared JVM tests and 272 host tests, 0 failures. Only `RealRelayTest`
    was left out locally; it ran in CI.
  - The Testcontainers ITs could not run locally (see "This machine" below).
- **One emulator only.** A second emulator cannot start: the disk is full, see below. Maria (emulator-5554) runs
  the new build against the new relay (V14, on a fresh database).
  - Her app moved to schema 12 without errors, re-registered with the relay by itself, and polls.
  - Copy on her phrase screen, then killing the app within 2 s: the stamp was stored (`shared_prefs/secret_clip.xml`)
    and the phrase was still on the clipboard 77 s later, since no process was left to clear it.
  - At the next start the app read the stamp and forgot it, but left the clip. That is because the emulator's
    clipboard sharing with Windows had put the clip back within a second, with a new stamp. Logcat shows three
    clipboard sets for one Copy. So the app was right to leave it: it was no longer the app's own copy.
  - This can't happen on a phone. The rule itself is covered by `SecretClipTest`. Turning sharing off is a global
    emulator setting (registry) and needs an emulator restart, which the full disk might not allow, so I left it
    on. The Windows clipboard was cleared afterwards.
- **Not done:** the two-emulator flow, because the disk is full. On the 17th it passed with the code of #60 before
  these commits: a plan sent in between arrived after the claim. The new behaviour is covered by the shared tests
  above.

### Hand tests 1–20: not run

The phone is locked again. Its lock screen is up behind the screen saver, and `locksettings verify` answers "User has
a lock credential" (checked at 20:38 and at 21:49). I did not try to get around it. So no in-app backup was made and
nothing was installed: its app is still 0.1 from 2026-12-15, and no setting was changed.

To run them: unlock the phone and set it to stay unlocked, then say so. Each test needs the phone plus one emulator
(the second person) and the local relay. Free disk space first (below), or the emulator cannot start.

### This machine (needs you)

- **Drive C: is full**: 0.25 GB free of about 952 GB.
  - Very little of that is from this work: emulator overlays of a few GB, and the scratchpad's 0.2 GB.
  - Because of it the WSL VM hangs, holding about 16 GB of memory. With it, Docker's engine API has hung since
    19:44: 333 `docker stats` calls from something on this machine, probably an IDE's Docker panel, wait forever.
    The commit charge was at 73.7 of 74.2 GB.
  - Containers no longer answer either: Postgres on 55441 accepts a connection but never replies.
  - I did not restart Docker or WSL, because that would stop things that are not mine.
  - Suggested: free disk space, then `wsl --shutdown` (or restart Docker Desktop).
  - I also wanted to delete the old quick-boot snapshots (2 GB each) of my two AVDs, `Pixel_API_26` and
    `Pixel_API_31`, which are cold-booted anyway. Auto mode blocked it, so they are still there.
- **What I left running:**
  - the relay: jar `%TEMP%\s401-server.jar`, port 8080, log `%TEMP%\s401-server.log`;
  - a private Postgres 16 that does not need Docker, port 55451, binaries from Maven Central
    (`io.zonky.test.postgres`), data in the session scratchpad
    (`C:\Users\ivanb\AppData\Local\Temp\claude\s\349309878609\scratchpad\pg16`); stop it with
    `pg_ctl -D <that>\data stop`;
  - emulator-5554.
  - The old container `nutri-s401-pg` is unreachable while Docker hangs. The four dev foods are not in the new
    database.

### Merge steps for you

Use **"Create a merge commit"** everywhere, not squash: the app branches contain #52's commits and each other's, and
squashing would make the later PRs conflict.

1. **#52 → `master`.** CI on #52 is green. Merging `master` is yours.
2. **`master` → `mobile-app`:** `git fetch && git checkout mobile-app && git merge origin/master && git push` (or a PR
   `master` → `mobile-app`). #53, #59 and #60 merge `feat/relay-server`, and this brings the same commits first.
3. **#51 → `mobile-app`.**
4. **For #53, #54, #55, #56, #57, #58, #59, #60 in this order:**
   - change the PR's base to `mobile-app`. GitHub does this by itself if you delete the merged PR's branch.
   - wait for CI, then merge.

## Earlier summary (2026-12-17)

**All seven parts are done, and so are the owner's answers of 2026-12-17:** one server PR and nine stacked app PRs,
all open, none merged, CI green (table below). Every "Decided" is confirmed; 38 (one identity on two installations)
and 24 (withdrawing a sent plan) were changed and are built in the new #59 (app) plus a new commit
in #52 (server, migration `V12`); see "Owner's answers" below. The only gap is the phone: it is locked, so every phone check is a hand test (below). Nothing was installed
or changed on it.

### Devices

- **The phone (Pixel 10) is connected but locked with a PIN/password.** At the start `adb devices` was empty; later
  the phone appeared, but its lock screen is up and `adb shell locksettings verify` answers "User has a lock
  credential". The prompt said there is no screen lock, so I did not try to get around it. Because the prompt requires
  an in-app backup before the first install of the new schema, and that needs the app open, **nothing was installed on
  the phone and no phone setting was changed**. Its diary is untouched (app 0.1, installed 2026-12-15). Every phone
  check is in "Hand tests" below.
- **State now:** coach "Maria" on emulator `Pixel_7_API_35` (emulator-5554, RU), student "Anna" on emulator
  `Pixel_API_31` (emulator-5556, RU), connected with "Full diary", one plan sent and received. Both run the debug
  build of the last PR (`-PAPP_API_BASE_URL=http://localhost:8080`) with `adb reverse tcp:8080 tcp:8080`. Both
  emulators' apps were wiped and restored from their own backups in Part 7 (emulators only, as the prompt allows).
- Local server: `feat/relay-server` (PR #52) on port 8080, started from a copy of its jar
  (`%TEMP%\s401-server.jar`, logs `%TEMP%\s401-server.log`) so `mvn clean` can run; Postgres 16 in Docker
  container `nutri-s401-pg` (127.0.0.1:55441, database `nutri_bot`). Four dev foods were added to that local database
  only (oats, bananas, chicken breast, rice), because it had no food data for the plan editor's search.
- Owner’s answers (#59): a third emulator `Pixel_API_26` (emulator-5558) played "the other phone" of
  Maria: her in-app backup was restored there and her phrase entered. It was shut down afterwards; Maria on
  emulator-5554 is the active installation again (she claimed it back), and Anna got the plan sent again.
- Emulator settings changed for the EN 200 % screenshots (font scale 2.0, app language EN) were set back (1.0, RU).

### PRs (merge order)

Server first, then the app stack from top to bottom. Each app PR's base is the one above it.

| # | Part | PR | Branch | Base | CI |
|---|---|---|---|---|---|
| 1 | Server relay + design copy | [#52](https://github.com/balmasov/nutri-track-bot/pull/52) | `feat/relay-server` | `master` | green |
| 2 | Design doc + these notes | [#51](https://github.com/balmasov/nutri-track-bot/pull/51) | `feat/app-p2-design` | `mobile-app` | green |
| 3 | App crypto core, relay client, real-server test | [#53](https://github.com/balmasov/nutri-track-bot/pull/53) | `feat/app-p2-crypto-core` | `feat/app-p2-design` | green |
| 4 | Coach opt-in + recovery phrase | [#54](https://github.com/balmasov/nutri-track-bot/pull/54) | `feat/app-p2-coach-optin` | `feat/app-p2-crypto-core` | green |
| 5 | Invites + the student side | [#55](https://github.com/balmasov/nutri-track-bot/pull/55) | `feat/app-p2-invites` | `feat/app-p2-coach-optin` | green |
| 6 | Day sync, student list and detail | [#56](https://github.com/balmasov/nutri-track-bot/pull/56) | `feat/app-p2-day-sync` | `feat/app-p2-invites` | green |
| 7 | Plans: editor, templates, planned meals | [#57](https://github.com/balmasov/nutri-track-bot/pull/57) | `feat/app-p2-plans` | `feat/app-p2-day-sync` | green |
| 8 | Restore with and without the phrase | [#58](https://github.com/balmasov/nutri-track-bot/pull/58) | `feat/app-p2-restore` | `feat/app-p2-plans` | green |
| 9 | Owner's answers: moved to another phone (38), withdrawing a plan (24) | [#59](https://github.com/balmasov/nutri-track-bot/pull/59) | `feat/app-p2-moved-and-withdraw` | `feat/app-p2-restore` | green |
| 10 | Security review fixes (app; the server's are new commits on #52) | [#60](https://github.com/balmasov/nutri-track-bot/pull/60) | `feat/app-p2-security-fixes` | `feat/app-p2-moved-and-withdraw` | green |

#53 merges `feat/relay-server` into the app stack (the real-server test builds the relay from the checkout), so
**merge #52 into `master` and `master` into `mobile-app` before #53**, or the server code arrives in `mobile-app`
through the app PR. #59 merges `feat/relay-server` again (its new commit `V12`, the installation rule), so the
same holds for it: #52 has to be merged (with that commit) before #59. #60 merges it once more (the security fixes:
v1 login removed), so #52 with commits `2b674c4` and `a14043b` comes before #60.

### What was checked, and where

Part 3 on the coach emulator (RU, and EN at 200 % font):
- More shows "Тренер и доступ — Не подключено"; the server log had **no relay request** before turning on.
- Turn-on screen: what the server sees / cannot see, "Не сейчас" and "Включить" the same size; "Подробнее" dialog.
- Phrase: 12 words; Copy puts them on the clipboard marked sensitive (the clipboard preview shows dots); Save as file
  writes `nutritrack-recovery-phrase.txt` to the chosen folder (words + a warning); screenshots of the phrase screens
  come out black (FLAG_SECURE).
- Check: 3 random words; a wrong word shows an error; a prefix offers BIP-39 suggestions; then the name step.
- After "Готово": the device registers (`POST /devices`, `auth/challenge`, `auth/token`, `GET /messages`), the
  Students tab appears with its empty state, Privacy shows the relay paragraph and the coach rows.
- The server's access log has method, path template, status and latency only, no ids.
- Offline-only on: banner on the coach screen; "Выключить функции тренера" is refused with a message; no request
  reaches the server; nothing changes.
- Online turn-off: `DELETE /devices/me` 204, all `relay_*` tables empty afterwards, Students tab gone, More shows "Не
  подключено". Turned on again (in EN at 200 %) so the coach is ready for Part 4.
- EN at 200 %: two bugs found and fixed: the "What our server sees" dialog was cut off and could not scroll, and its
  close button said "Details". Dialogs now scroll and the button says "Close".

Screenshots: `docs/screenshots/stage4/p3-*.png`. None of them shows phrase words.

Part 4 with the coach (emulator-5554, "Maria") and the student (emulator-5556, "Anna"), RU and EN at 200 %:
- Invite: QR + link + "valid once, until …". The QR decoded from a screenshot (ZXing) equals the link.
- The link (VIEW intent, as a camera app would open it) opens the accept screen. Before "Start sharing" the only
  request was `GET /invites/{inviteId}`. "Nothing" is preselected; the preview shows the real day at the chosen level
  (totals: 450 kcal and macros, "without the list of foods").
- An empty name is refused; "Start sharing" with a name: `auth/token`, `invites/{id}/use` 204, one message; the coach
  fetches the sender's keys and lists "Anna · Daily totals".
- Student changes to Full diary → the coach shows "Full diary" after its next poll; Stop sharing → the student sees
  "Sharing stopped on … · plans still arrive", the coach "Stopped sharing on …"; Share again at totals.
- Coach removes the student (one confirmation) → the student sees "Maria ended the connection on …" and "Remove
  connection"; removing it turns P2 off (the server then had only the coach's device).
- Coach cancels an open invite → the student opening that link sees "already used, cancelled or expired".
- **Roles reversed:** the student phone turned on coach features (phrase, check, name) and invited; the first coach
  (still a coach) accepted it as a student, then left: the new coach sees "Left on …", the first coach keeps its coach
  features and its server registration.
- Bug found and fixed: Russian short dates end with a dot ("23 дек."), so "до 23 дек.." had two. The two new texts
  that end with a date no longer add a period.
- Not checked on a device: scanning the QR code inside the app (the emulator camera shows a virtual room). Hand test 9.

Screenshots: `docs/screenshots/stage4/p4-*.png`.

Part 5 with the coach (emulator-5554) and the student (emulator-5556), RU and EN at 200 %:
- The student accepted with "Full diary": the coach's list showed "Весь дневник · сегодня 450 ккал" right away (the
  accept and the first day went out in one request).
- A quick add logged for yesterday on the student went out when the student app went to the background (one more
  `POST /messages` in the server log); the coach saw it under "Вчера" with "Обед · Быстрое добавление · 620 ккал".
- Changed to "Daily totals": the coach's day lost its food list and says "Anna делится только итогами дня …".
- Stop sharing: the row says "Закрыл(а) доступ …", the Day tab "… сейчас не делится дневником"; Share again: the days
  came back in full.
- Search by name; Access tab; the arrow to the next day is disabled on today.
- Bugs found and fixed: the quick add showed as "Quick add" in English on a Russian coach phone (the diary stores a
  fixed name and translates it on screen); an unknown macro showed as "жиры – г"; the arrow to tomorrow did nothing.
- Not seen on a device: the "No entries for 2+ days" flag (needs two days without entries); `InviteScreensTest`
  checks it, and hand test 13 covers it.

Screenshots: `docs/screenshots/stage4/p5-*.png`.

Part 6 with the coach (emulator-5554, "Maria") and the student (emulator-5556, "Anna"), RU and EN at 200 %:
- Plan tab empty state → New plan (name follows the start date, 7 days, from Empty) → the editor.
- Day 1: day target 1800 kcal / 130 / 60 / 185 g; breakfast Oats 60 g + Bananas 120 g from the food search ("Planned:
  335 kcal", updates at once); lunch as targets (600 kcal, protein 45 g); Copy day to Thu and Fri.
- Send: "Sent … · waiting for the student's phone"; after the student's next poll "· received".
- Student: the diary shows "Plan: Oats, dry 60 g · Bananas, raw 120 g" in breakfast with Ate as planned / Edit / Skip;
  lunch shows its targets and "Log what you eat as usual"; the day's goal is 1800 kcal; Goals is read-only, "set by
  your coach in the current plan".
- Ate as planned logged both foods in one action (785 kcal) with a "Logged as planned" snackbar; Undo took both back;
  Edit with 80 g oats and no banana logged one entry; Skip shows "Skipped" with Undo.
- The coach's Day tab for Anna shows the plan of that day under a Show/Hide toggle.
- Editing the sent plan (day target 1700) made a new draft: "Changes not sent yet", Send again; the student's goal
  became 1700 and the meal she had eaten stayed "Eaten as planned".
- Save as template "Week 1" → New plan from the template copies its days (the start defaults to the day after the
  current plan) → Delete draft (now asks first) → the Plan tab shows the sent plan again.
- Coach and sharing on the student shows "Plan from your coach: <name> · <dates>".
- **Roles reversed:** Anna (also a coach) invited Maria, Maria accepted with "plans only", Anna made a plan with a chicken
  lunch and sent it, Maria's diary showed it with the three buttons (screenshot in EN at 200 %). Then Maria left, Anna
  removed her, Maria invited Anna again with "Full diary": back to coach Maria and student Anna.
- Bugs found and fixed: the food picker's title said "Add ingredient"; Delete draft / Discard changes acted without a
  question; the editor's status line did not say "Changes not sent yet"; the editor menu was labelled "Day menu"; the
  student's plan line said "Plan: План с …"; **a coach's own student could accept that coach's invite** (one row per
  device, so it would have turned the existing connection around); now the accept screen says "<name> is already your
  student …" and the coach ignores such an accept (test in `P2PlansTest`).
- Local server only: the server had no foods, so four foods (oats, bananas, chicken breast, rice) were added to the
  local Postgres for the picker. Nothing was added to any migration.

Screenshots: `docs/screenshots/stage4/p6-*.png`.

Part 7, restore on a new installation, **emulators only** (the phone's app was never touched):
- **Coach with the phrase (emulator-5554, Maria):** in-app backup to a file in Downloads, then `pm clear` of the
  emulator's app, then "Restore from a backup" on the welcome screen. More said "Recovery phrase needed", the Students
  tab was gone, and nothing went to the relay. Coach and sharing showed the card; a wrong phrase was refused with a
  message; the real phrase restored the keys (same device id). The student list came back with "nothing logged today"
  (the students' days are not in the backup); once Anna's app polled (answering `resync_request` with a complete day
  sync), Maria's list showed "Full diary · today 754 kcal" again. The plan came back as "Sent … · received".
- **Student without the phrase (emulator-5556, Anna; she also has coach features, so she was asked):** backup, `pm
  clear`, restore, "I don't have it" → confirmation → "The connection with Maria can't continue on this phone … Ask
  Maria to invite you again" with "Remove the connection"; the diary and the received plan ("Eaten as planned") stayed.
  Maria: Access → Invite again (the new hint says when to use it) → Anna opened the link: no warning (same coach),
  accepted with "Full diary" → Maria's list had one Anna again, with today's 754 kcal and the plan moved over to the
  new connection.
- Checked in tests, not on a device: a coach without the phrase (`P2RestoreTest`: plans and templates stay, every
  student broken, a new invite carries `renew`, the student's phone warns and replaces the old coach); the warning on
  the accept screen and the broken texts (`RestoreScreensTest`).
- Found while testing: wiping the app also drops its language choice (it is kept by Android, not in the app's data or
  the backup). Both emulators were set back to Russian.

**Phone-lost table (UX 6.5), cell by cell:**

| Who | With backup and phrase | With backup, no phrase | With nothing |
|---|---|---|---|
| Student | Same path as the coach row (`restoreWithPhrase`); its days go as a complete sync because `p2_day_sent` is not in the backup (`P2DaysTest`) | Device (Anna) + `P2RestoreTest`: broken at once when no phrase was ever confirmed; diary and plans stay; Invite again mends it | A fresh install: the coach uses Invite again (now offered for every student) |
| Coach | Device (Maria) + `P2RestoreTest`: same id, connections resume, students re-send | `P2RestoreTest`: plans, templates and the student list stay, all broken; after a new phrase, Invite again; the student is warned and the old coach replaced | A fresh identity and plain invites: each student must leave the old coach first (no student list, so no Invite again) |
| Regular user | Not affected by P2 (backup tests of stage 3) | same | same |

Screenshots: `docs/screenshots/stage4/p7-*.png` (none shows phrase words; the phrase screen blocks screenshots).

### Hand tests for you

Run on 2026-12-22; results are in the morning summary at the top. Still open: the real camera in test 9.

1. **Phone, before anything else:** open the app, More → Backup and export → make a backup to a file. Then install the
   debug build from the last PR with `adb install -r` (never uninstall; never clear data).
2. Phone: More → Coach and sharing → turn on, write the 12 words down, check them, set your name. The Students tab
   appears.
3. Phone: try a screenshot on the phrase screen: it must be black, and the app must be blank in recent apps.
4. Phone: Copy the phrase, then look at the clipboard preview (it must show dots). Paste it somewhere private to
   check, then clear the clipboard.
5. Phone: Save as file into Downloads, open the file, then delete it.
6. Phone: Food databases → Only offline → Coach and sharing shows the banner and refuses to turn off. Switch back.
7. Phone at 200 % font in English: the turn-on screen, the details dialog and the coach settings are readable and
   scroll.
8. Phone as coach, emulator (or a second phone) as student: Students → Invite a student. The QR code and link show,
   with "Works once, until …".
9. **QR scan with a real camera:** on the student device, Coach and sharing → Scan an invite QR code → point it at the
   phone's QR code. The accept screen opens. Also try the phone's own camera app on the QR code: it offers to open
   NutriTrack.
10. Accept with "Daily totals", tap "See exactly what … will get" first: it shows your last days with totals only.
11. On the student: Change → Full diary, Stop sharing, Share again, Stop and leave; the coach's list follows each
    (open the app again to poll at once).
12. On the coach: Remove a student, Cancel an open invite; tap Share link once and check the share sheet text (do not
    send it anywhere real).

13. Coach with a student who shares totals or the full diary: if the student logs nothing for two days, the student
    moves under "No entries for 2+ days" with a flag. Log something on the student: after the next poll (open the coach
    app again) the flag is gone.
14. Student: log a meal, leave the app at once; coach: open the student: the meal is there within a few seconds.

15. Phone as coach: open your student → Plan → New plan. Set a day target, add two foods to breakfast, set targets for
    lunch, Copy day to the next two days, Send. The status says "waiting for the student's phone", then "received".
16. Student: Diary for that day shows the plan in breakfast. Ate as planned → both foods logged, Undo in the snackbar
    takes them back; Edit with other grams; Skip and Undo. More → Goals is read-only for the plan's days and your own
    goals come back after the plan's last day.
17. Phone: edit the sent plan → "Changes not sent yet" → Send. Save as template, then New plan from it, then delete
    that draft (it asks first).
18. Phone at 200 % font in English: the Plan tab, the editor with a long food name, and the targets dialog are
    readable and scroll.
19. On the coach phone, open a student → Access: the "Invite again" hint reads well. Do not tap it unless you mean it
    (the student would get a new invite to accept).
20. Only when you really move to a new phone: restore the backup there, then Coach and sharing → Enter recovery
    phrase. The old phone then shows "Your coach connection moved to another phone" at its next start and stops
    syncing (checked on emulators, see "Owner's answers"). "Use it on this phone instead" takes it back after a
    warning; tap it only on the phone you keep.
21. Phone as coach with a student: Plan → Withdraw plan → Withdraw. The student's diary keeps what was eaten or
    skipped today and earlier, and shows "Withdrawn by the coach on …" there; later days lose the plan. Then Send
    again on the coach.

### Open questions (most important first: see the next line)

**Owner's answers (2026-12-17):** 1, 35 and every other "Decided" of 1–37 are confirmed; 24 and 38 were changed and
are built (#59). With the security review fixes, 40 and 42–45 are confirmed, and 39 (v1 login removed) and 41 (plans
heal themselves after a move) were changed and are built; see "Security review fixes" below. Nothing is open.

They are numbered in the order they came up.

1. **Binding the student's keys to the invite.** Decided: the coach opens `invite_accept` with the box key the
   server reports for the sender and accepts it only with a valid `proof` keyed by the invite token
   (`P2-DESIGN.md` §2.3), because `crypto_box_easy` needs the sender's key before the coach can know it, and without
   the proof a server could swap keys at that moment. Confirmed.
2. **Reading an invite before consent.** Decided: opening a link fetches the encrypted invite from the server
   (`GET /invites/{id}`) to show "Maria wants to be your coach", before "Start sharing"; that request carries only the
   token's hash and no device id, and the device registers only on "Start sharing". Because the accept screen
   (3.11) must show the coach's name. Confirmed.
3. **Turning off while offline-only is on.** Decided: refused with "Offline-only mode is on. To turn coach features
   off, switch to online search in Food databases first …", and nothing changes, because turning off promises that the server deletes this
   phone's ID and waiting messages, and that needs a request. A setup that never reached the server turns off
   without one. Confirmed.
4. **Phrase screens block screenshots** (FLAG_SECURE, also hidden in recent apps). Decided: yes, because the 12
   words are the whole identity, and a screenshot ends up in the photo backup. Copy and Save as file stay as the ways
   to keep them. Confirmed.
5. **Polling.** Decided: on app start and when the app comes to the front, plus WorkManager periodic work every 15
   minutes (Android's minimum) with network, only while coach mode is on or a coach is connected, because there is
   no push service. Confirmed.
6. **Request size.** Decided: the server takes at most 6 MiB per request and the app sends at most 4 MB of envelopes
   per request (the rest goes in the next one), because Base64 and JSON add about a third. Confirmed.
7. **Phrase re-check.** Decided: every 30 days a card on the Students tab asks to check 3 words; "Later" snoozes it
   for 7 days; it can be switched off in the coach settings. Confirmed.

8. **One coach at a time.** Decided: a student with a coach who opens another coach's invite is told to leave the first
   coach first, because two coaches would mean two plans and two access levels for one diary, which UX 3.11 does not
   cover. Confirmed.
9. **The student's name on the accept screen.** Decided: a name field ("Your name, as Maria will see it"), prefilled
   from the coach name if this phone is also a coach, required, sent only inside the encrypted accept, because the
   coach needs to tell students apart and the student has no other place to set it. Confirmed.
10. **"Also my recipes".** Decided: the checkbox is shown with "(sent in a later version)", stored, and not sent yet,
    because recipes are not part of this stage's messages. Confirmed.
11. **Creating and cancelling an invite need the server at that moment.** Decided: yes; creating uploads the
    encrypted invite at once (else the link would not work), and Cancel tells the server first (410 = the student
    already accepted, shown as such), because a link that still works after "Cancel" would be a broken promise.
    Confirmed.
12. **Link form.** Decided: the QR code and the shared link are `nutritrack://invite/<token>`; the
    `https://…/invite/<token>` form is understood when scanned or pasted but has no intent filter, because there is no
    web host to verify for Android App Links yet. Confirmed.
13. **Polling while an invite is open.** Decided: the invite screen asks the relay every 5 s while it is shown, and
    the app every 15 minutes in the foreground besides app start and resume, because the coach is usually looking at
    the screen while the student accepts. Confirmed.
14. **A student without coach features who leaves.** Decided: "Stop and leave" also turns P2 off (`DELETE
    /devices/me`), and so does removing a connection the coach ended, because the server should not keep a device that
    has no connection. A phone with coach features keeps its registration. Confirmed.
15. **When the coach removes a student.** Decided: the student's phone shows "… ended the connection on …" with
    "Remove connection" until the student taps it, because a coach that silently vanishes would look like a bug.
    Confirmed.
16. **Changing access while offline-only.** Decided: Change and Stop sharing are allowed; they apply on the phone at
    once and the message goes out when online search is back on. Stop and leave on a phone without coach features is
    refused with a message, because it turns P2 off and the server must be told to delete the device. Narrowing access
    must never wait for the network. Confirmed.
17. **More row for a phone that is both.** Decided: the row says "Coach features on" when coach features are on, even
    if the phone also has a coach; the screen shows both parts, because one line cannot say both. Confirmed.

18. **What day sync sends.** Decided: the last 30 days at each poll, only the days whose content changed (a digest
    per day on the student's phone), and a complete re-send after an access change, sharing again or a restore,
    because UX 3.9 needs today and recent days and the prompt caps it at 30 days. Older days the coach already has
    stay until a complete sync or the student stops sharing. Confirmed.
19. **When the student's phone sends.** Decided: at every poll (app start, coming forward, going to the background,
    every 15 minutes in the foreground, WorkManager), so a meal reaches the coach within minutes, without a push
    service. Confirmed.
20. **The flag.** Decided: exactly the MVP rule, no entries for 2 or more days (counted from the connection date when
    nothing came yet), for students who share at least daily totals; a flag icon plus text. Confirmed.
21. **Plan target in the list row.** Decided: the row still shows today's kcal without "/ target" and without a bar,
    also with a plan, because the plan's target is per day and the Day tab shows it next to the intake; a bar in the row
    is P3. Confirmed.

22. **One current plan per student.** Decided: the coach's Plan tab shows the plan made last; a new plan for later
    dates is a new plan, older ones stay on the student's phone (each still covers its own dates), and plan history is P3,
    because 3.10 MVP has no history. Confirmed.
23. **Overlapping plans on the student.** Decided: for a date covered by two plans, the one with the later start date
    wins (then the one received last), because a new plan from a given day replaces the old one from that day on.
    Confirmed.
24. **Editing and withdrawing a sent plan.** Confirmed: the edit is a new draft version; the student keeps the sent
    version until Send; "Discard changes" goes back to the sent one. **Changed by the owner, built in #59:**
    `plan_withdraw {planId, version}` goes from coach to student. The student removes the planned meals of that plan
    from today on that are not eaten or skipped; past and done ones stay, and the plan shows "Withdrawn by the coach
    on …" (in the diary under a kept meal and in Coach and sharing). The coach sees "Withdrawn on …" and can send it
    again later (a new version). A withdrawal older than the version the student has is ignored.
25. **What the student already did stays.** Decided: "eaten" and "skipped" are kept per date and meal across plan
    versions, and the logged entries are normal diary entries, because a new version must not undo what was eaten.
    Confirmed.
26. **Amounts in a plan are grams only.** Decided: yes, also when the coach uses ounces, because the student converts
    on the phone and a plan must mean the same on both phones. Confirmed.
27. **Meals given as targets.** Decided: the student sees the targets and "Log what you eat as usual", with no button,
    because there is nothing to log in one action. Confirmed.
28. **Goals from the plan.** Decided: on a date whose plan day has a target, Goals shows that target read-only ("set by
    your coach"); on other dates the student's own goals apply and stay editable, because the prompt asks for
    read-only goals when the plan sets them. Confirmed.
29. **Removing a student.** Decided: deletes that student's plans on the coach's phone; templates stay, because
    templates are snapshots that belong to the coach. Confirmed.
30. **A pair connects one way only.** Decided: a coach's student cannot also become that coach's coach (the accept
    screen explains it), because each phone keeps one connection per other phone. Confirmed.
31. **Logging "as planned".** Decided: the entries are stored as the coach's food name with the plan's macros per 100 g
    (source "user"), not linked to the food database, because the student's phone may not have that food. Confirmed.

32. **When the app checks for missing keys.** Decided: after every restore and at every start, because Android's own
    backup can bring the database back without the Keystore key, which looks exactly like a restore. Nothing goes to
    the relay while the keys are missing. Confirmed.
33. **A restored student without a phrase.** Decided: a phone that never confirmed a phrase (a student without coach
    features) is marked broken at once, without a card, because there is no phrase it could enter. Confirmed.
34. **"Invite again" for every student.** Decided: shown on Access for every student, with "Use Invite again if Anna
    has a new phone or the connection stopped working", because a student who lost the keys still looks connected on
    the coach's side, and the UX 6.5 table needs the coach to re-invite. Confirmed.
35. **A new connection that replaces a coach on another device.** Decided: an "Invite again" invite carries `renew`; a
    student whose coach is on another device (broken, or `renew` set) sees a red warning, "… check with Maria outside
    the app before you accept. Accepting replaces your connection with …", and accepting moves the received plans to
    the new connection and sends `leave_coach` to the old device, because UX 6.5 says the student must be told to
    confirm outside the app. Without `renew` a second coach still has to wait until the student leaves. Confirmed.
36. **A coach who starts with nothing.** Decided: a fresh identity and plain invites; each student must leave the old
    coach first, because without the student list the app cannot know which connection an invite replaces. Confirmed.
37. **Lost devices on the server.** Decided: a device whose keys were lost stays registered (id, public keys,
    last-seen date) and its mailbox empties after 30 days; nobody can sign in as it. A cleanup of devices unseen for,
    say, 180 days is P3. Confirmed.
38. **The same identity on two installations** (restored with the phrase on a new phone while the old one still runs).
    **Changed by the owner, built in #59 and #52 (`V12`):** each installation makes a random 16-byte installation id
    (not in any backup) and signs it into `POST /auth/token`. The server keeps the active installation per device:
    the first one is set; another one gets `409 superseded` unless the request is a signed claim, which restore with
    the phrase sends once. A superseded phone stops polling and shows "Your coach connection moved to another phone"
    with "Use it on this phone instead" (a claim, after a warning). The installation id is in "what the server sees".
39. **The first login format.** **Changed by the owner (security review):** the v1 login is gone entirely, because no
    released app uses it and #59 sends v2. A token request without an installation id is `400 bad_request`; the
    code path is removed from #52 and `RelayApiIT` checks the refusal.
40. **Turning off a superseded phone.** Decided: it only forgets the identity on that phone (no messages to contacts,
    no `DELETE /devices/me`), because the identity now lives on the other phone and deleting it on the server would
    break that one. Confirmed.
41. **What the other installation already took.** **Changed by the owner (security review): it heals itself.** After
    any claim or restore with the phrase, a student phone sends `plans_request` to its coach and a `plan_received`
    for every plan it holds; the coach re-sends the last sent (not withdrawn) version of each plan for that student,
    and `plan_withdraw` for a withdrawn one. A coach phone sends `resync_request` as before; the students now also
    confirm their plans with it. No plan is lost after a move (`P2MovedTest`, and the emulator check below).
42. **A withdrawn plan and the dates it covered.** Decided: from the withdrawal day on, the plan covers only the dates
    where a meal was eaten or skipped; another plan that also covers those dates shows again there, because the
    student should see what still applies. Confirmed.
43. **"Send again".** Decided: sends a new version (sent version + 1), with any unsent edits, because the student must
    see it as newer than the withdrawn one. Confirmed.
44. **Backup format.** Decided: stays at format 3; the two withdrawal fields are optional (older backups restore as
    "not withdrawn"), and the installation id is never in a backup. Confirmed.
45. **Where the moved card shows.** Decided: at the top of Coach and sharing, the Students tab and a student's detail,
    plus the More row "Moved to another phone"; nothing else in the app changes, because the diary is local and still
    works. Confirmed.


## Log per part

### Part 1: design doc + server relay

- `docs/p2/P2-DESIGN.md`: identity, envelopes, message types, server tables and endpoints, threat model, what the
  server sees, retention. A copy is in the server PR.
- Server (PR #52): package `appapi/relay/`, migration `V11__relay.sql` (V10 is taken on `master`), contract
  `docs/api/app-relay-api.yaml` checked by `RelayApiIT`, cleanup job, own guard (no body, header, id or address in
  any log line). `mvn clean verify`: 399 unit + 126 integration tests, 0 failures, 0 skipped (with
  `-Dnutritrack.app.sqldelight.dir=…` so `PackSchemaTest` runs).
- Differences from the first design, now in the doc: 6 MiB request limit and `Content-Length` required; pages of about
  4 MiB; a malformed batch is refused whole; an expired invite answers 410 once, then 404; the server does not check
  that a device id is the hash of its key (clients do).

### Part 2: app crypto core (PR #53)

- libsodium (ionspin bindings), BIP-39, key derivation, device id, envelopes (sign then box, padded to 1 KiB steps,
  256 KiB cap), relay client with token cache, outbox with backoff, poller, dedupe, migration `8.sqm`, backup format
  without the seed.
- Privacy tests: no relay call with coach mode off and no invite; offline-only blocks the relay.
- `RealRelayTest`: builds the server from this checkout and runs it with Postgres in Testcontainers (register, invite,
  accept with proof, messages both ways, turn off). Runs in CI, not skipped.
- Local CI: 420 shared JVM tests and 245 app host tests, 0 skipped.

### Part 3: coach opt-in + recovery phrase

- Screens: turn on (6.3), phrase (show, Copy, Save as file), check 3 words, name, coach settings (turn off, see
  again, re-check), offline banner, Students empty state, Privacy rows.
- `P2OptInTest`: no request until coach mode is on after the phrase; word check accepts prefixes and capitals;
  turning off a setup that never reached the server needs no server; offline-only turn-off changes nothing; re-check
  timing.
- Local CI: 425 shared JVM tests and 245 app host tests, 0 skipped.

### Part 4: invites + the student side (PR #55)

- Coach: invite screen (QR from the app's own encoder, link, Copy, Share, Cancel), open invites in the Students list,
  student rows by state, Remove, Invite again.
- Student: accept screen (3.11) from the link or the in-app QR scan, preview from real days, student part of Coach and
  sharing (change, stop, share again, leave, coach gone).
- `P2InvitesTest` (11), `QrCodeTest` (5, ZXing reads every version back; ZXing is a test-only dependency),
  `InviteScreensTest` (5, Robolectric).
- Local CI: 441 shared JVM tests and 250 app host tests, 0 skipped.

### Part 5: day sync + student list and detail (PR #56)

- Shared: `P2Days` (student: queue changed days before each poll; coach: keep them, never above the agreed level),
  migration `9.sqm` (`p2_day_sent`), poll hook in `P2Sync`.
- App: Students list with the flag, search and today's intake; student detail with Day and Access tabs.
- `P2DaysTest` (7), `InviteScreensTest` (6).
- Local CI: 448 shared JVM tests and 251 app host tests, 0 skipped.

### Part 6: plans (PR #57)

- Shared: `PlanEdits` (editor rules and `sanitize` for incoming plans), `P2Plans` (coach: drafts, versions, send,
  templates; student: plans in the diary, Ate as planned with Undo, skip, goals for a date), plan queries in `P2.sq`,
  `GoalService.forDate`, removing a student deletes its plans; a coach ignores an accept from its own coach.
- App: Plan tab on the student detail, New plan dialog (from Empty or a template), plan editor (day tabs, totals, day
  and meal targets, add food, grams, copy day, settings, Send, Save as template, Discard / Delete draft with a
  question), the plan on the coach's Day tab, planned meals in the diary, read-only Goals, the plan line in Coach and
  sharing.
- `P2PlansTest` (10), `PlanScreensTest` (3).
- Local CI: 458 shared JVM tests and 254 app host tests, 0 skipped.

### Part 7: restore (PR #58)

- Shared: `P2Service.checkKeys` (after a restore and at start), `restoreWithPhrase` (`resync_request` to every active
  student; the student answers with a complete day sync in the same poll), `withoutPhrase` (everything broken, the
  identity cleared, plans, templates and the student list kept); `renew` in the invite payload; a replaced coach or
  student hands its plans to the new connection; removing a broken coach connection works without an identity.
- App: "Recovery phrase needed" card in Coach and sharing and in the More row, the phrase screen (one field, blocks
  screenshots), "Continue without the phrase?", the broken text for a student, the warning on the accept screen,
  "Invite again" for every student.
- `P2RestoreTest` (6), `RestoreScreensTest` (4), `InviteScreensTest` updated.
- Design doc: restore rules and `renew` (also copied to the server PR).
- Local CI: 464 shared JVM tests and 258 app host tests, 0 skipped.

### Owner's answers: moved to another phone (38) and withdrawing a plan (24) (#59, #52 commit `V12`)

- Server (#52, new commit): `V12__relay_installation.sql` (`relay_device.installation_id`), `/auth/token` v2 signature
  `nt-relay-auth-v2` over device id, nonce, installation id and `claim`/`login`; one active installation per device
  under a row lock; a claim deletes the other installation's tokens; `409 superseded`; OpenAPI, README, API README.
  `RelayApiIT` +3 tests. `mvn clean verify`: 399 unit + 129 IT, 0 failures, 0 skipped.
- Shared: `P2Installation` (`p2_installation`, not in the backup), the claim in `RelaySession`, `movedAt`,
  `useOnThisPhone`; `plan_withdraw`, `P2Plans.withdraw`, `Status.Withdrawn`, `ReceivedPlan`. Schema 10 (`10.sqm`).
  `P2MovedTest` (5), `P2WithdrawTest` (5), `P2BackupTest` updated, `RealRelayTest` +1 (a claim against the real
  server supersedes the first installation and back).
- App: the moved card (Coach and sharing, Students, a student's detail) with its warning, the More row, the
  installation bullet in "What our server sees", Withdraw plan (Plan tab and editor menu) with a question, Send again,
  "Withdrawn by the coach on …" for the student. `MovedCardTest` (2), `PlanScreensTest` +3.
- Local CI: 475 shared JVM tests and 263 app host tests, 0 failures, 0 skipped; `verifySqlDelightMigration`, assemble
  and androidTest assemble green.
- Emulators (RU, plus EN at 200 %): Maria withdrew the plan Anna had (Dec 16–22): Anna's today kept the skipped
  breakfast with "Отозван тренером 17 дек.", lost the planned lunch and the plan's targets, Dec 16 kept everything,
  Dec 18 shows nothing; Coach and sharing showed the withdrawal; Maria saw "Отозван 17 дек.", then "Отправить
  снова" → "получен", and Anna's plan row lost the withdrawal. Then Maria's backup was restored on a third emulator
  (B, API 26) with her phrase while Maria's emulator (A) still ran: the server took B's claim, A's next login got
  `409 superseded`, and A showed "Связь тренера и ученика теперь на другом телефоне" (card and More row). A claimed it
  back ("Пользоваться здесь"): B then showed the card and made no relay call at all at the next two starts; Anna
  re-sent her days to A. Screenshots `docs/screenshots/stage4/p8-*.png` (no phrase words anywhere).

### Security review fixes (#52 commits `2b674c4`, `a14043b`; app #60 on top of #59)

Findings of the review comments on #52 and #53, fixed as the owner asked. Questions 39 and 41 changed (above); 40,
42–45 confirmed.

- Server (#52, two new commits, migration `V13__relay_limits.sql`):
  - a relay-wide cap on stored bytes, `RELAY_MAX_TOTAL_BYTES` (2 GiB). It is a counter kept by statement triggers
    and locked like the mailbox, and gives the per-item error `relay_full`.
  - a per-sender daily byte quota, `RELAY_SENDER_DAILY_BYTES` (64 MiB), with the error `daily_quota`.
  - new devices per client address per day, `RELAY_REGISTRATIONS_PER_DAY` (20), on top of the per-minute limit.
  - `relay-cleanup` deletes devices unseen for 180 days, and registered devices that never logged in after 7 days.
  - the rate limiter fails closed: only idle buckets are evicted, and a new client gets `429` while the map is full.
  - login v1 is removed (`400`).
  - `RelayLimitsIT` checks that a flood from one address stops at each limit. `mvn clean verify`: 400 unit tests
    and 134 ITs, 0 failures.
- App:
  - The seed vault tells "no seed file" from "cannot decrypt". On a decrypt error the keys are marked missing and
    everything stops. The file stays, `KeystoreCipher` never makes a key while decrypting, and every start tries
    again. No identity is created over an identity row or a seed file.
  - A message is marked processed in one transaction with its handler's writes. A failing handler is rolled back,
    counted as dropped and acked.
  - One state gate covers every message: `left`, `gone`, `broken` and unknown senders may send only `invite_accept`.
  - Replay window: a message older than 59 days, or older than the contact's `since` (with 1 h for clock skew), is
    dropped. The coach's `since` for a student is now the accept's `sent`.
  - `openPayload` checks the coach id against the signing key.
  - Invite tokens are no longer in the backup. Restored open invites come back expired and are cancelled on the
    server at the next poll.
  - `plans_request`: after a claim or a restore with the phrase, nothing is lost. The coach re-sends each plan's
    last sent version (or its withdrawal), and both sides confirm the plans held.
  - The phrase screens clear the clipboard 60 s after Copy. The phrase inputs set
    `IME_FLAG_NO_PERSONALIZED_LEARNING`. `FLAG_SECURE` and the sensitive clipboard stay.
  - Tests: `P2SecurityTest` (9), `P2MovedTest` +3, `AndroidSeedVaultTest` (3).
- Local CI: 487 shared JVM tests (with `RealRelayTest` against the new relay) and 266 app host tests, 0 failures,
  0 skipped; `verifySqlDelightMigration`, assemble and androidTest assemble green.
- Emulators: the AVD of Maria's emulator booted from its Dec 13 snapshot, so Maria (5554) turned coach features on
  again with a new identity. Anna (5556) turned coach features on too, to get a phrase, and confirmed it. She left
  the stale coach and accepted Maria's new invite. Anna's backup was saved to a file. Maria then sent a plan
  (lunch 650 kcal), and Anna's phone received it and acked it. On the third emulator (5558, app data cleared), Anna's
  backup was restored and her phrase entered. That claimed the identity and sent `plans_request`. Maria's next
  poll re-sent the plan, and 5558 showed "Plan: 650 kcal · protein 48 g". The old phone showed "Связь тренера и
  ученика теперь на другом телефоне", and Maria showed "получен".
  - Checked on the same run: the phrase screen cannot be captured (empty screencap). Copy, then a paste within
    60 s, gives the words; after the clear, a paste gives nothing and the host clipboard is empty. `dumpsys
    input_method` shows `imeOptions=0x3000005` on the confirm fields and `0x3000006` on the restore field, both
    with `IME_FLAG_NO_PERSONALIZED_LEARNING`.
  - The emulator mirrors its clipboard to the Windows clipboard; one copy re-arrived from the host with a new stamp
    and was rightly left alone. That cannot happen on a phone.

### Re-check of the review: what was left (#52 `c0ad175`, `a044abf`, `043fbae`; #60 `361c3b1`, `1f17013`, `4cea7b8`)

See the earlier summary of 2026-12-18 for what changed and the checks. Notes from the work:
- The failing-message rule needs a per-message count that survives the app being killed between polls, so it is a
  table (`p2_failing`, keyed by the relay's message id, pruned with the processed ids), not a counter in memory.
  `IllegalArgumentException` is the "invalid body" signal: kotlinx `SerializationException` is one, and so is
  `require(...)` in a handler's validation. A database error is an `SQLException` or `IllegalStateException`, so it
  is retried.
- A `plans_request` that arrives within 6 hours of the last answer is kept (`pending`) and answered before a later
  flush, not dropped. Otherwise a student who moves back within 6 hours would lose the plans of the second move.
- The relay-cap IT first flooded "over two days" from one address. The registration budget runs on real time, not
  the test clock, so the second day's registrations got `429`. Fixed by flooding from two addresses (`043fbae`).
- Docker's engine API hung at 19:44, so no Testcontainers test could run here: the server ITs and `RealRelayTest`
  were run by GitHub CI. The local relay now runs on a private Postgres 16 started from Maven Central binaries.

