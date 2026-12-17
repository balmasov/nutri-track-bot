# S4-01 notes: coach and student (P2), end-to-end encrypted

## Morning summary

_In progress. This section is rewritten after every part._

### Devices

- **The phone (Pixel 10) is connected but locked with a PIN/password.** At the start `adb devices` was empty; later
  the phone appeared, but its lock screen is up and `adb shell locksettings verify` answers "User has a lock
  credential". The prompt said there is no screen lock, so I did not try to get around it. Because the prompt requires
  an in-app backup before the first install of the new schema, and that needs the app open, **nothing was installed on
  the phone and no phone setting was changed**. Its diary is untouched (app 0.1, installed 2026-12-15). Every phone
  check is in "Hand tests" below.
- Coach: emulator `Pixel_7_API_35` (emulator-5554, RU). Student: emulator `Pixel_API_31` (emulator-5556), used from
  Part 4 on. Both use `adb reverse tcp:8080 tcp:8080` and a debug build made with
  `-PAPP_API_BASE_URL=http://localhost:8080`.
- Local server: `feat/relay-server` (PR #52) on port 8080, Postgres 16 in Docker container `nutri-s401-pg`
  (127.0.0.1:55441, database `nutri_bot`).
- Emulator settings changed for the EN 200 % screenshots (font scale 2.0, app language EN) were set back (1.0, RU).

### PRs (merge order)

Server first, then the app stack from top to bottom. Each app PR's base is the one above it.

| # | Part | PR | Branch | Base | CI |
|---|---|---|---|---|---|
| 1 | Server relay + design copy | [#52](https://github.com/balmasov/nutri-track-bot/pull/52) | `feat/relay-server` | `master` | green |
| 2 | Design doc + these notes | [#51](https://github.com/balmasov/nutri-track-bot/pull/51) | `feat/app-p2-design` | `mobile-app` | green |
| 3 | App crypto core, relay client, real-server test | [#53](https://github.com/balmasov/nutri-track-bot/pull/53) | `feat/app-p2-crypto-core` | `feat/app-p2-design` | green |
| 4 | Coach opt-in + recovery phrase | see below | `feat/app-p2-coach-optin` | `feat/app-p2-crypto-core` | see PR |

#53 merges `feat/relay-server` into the app stack (the real-server test builds the relay from the checkout), so
**merge #52 into `master` and `master` into `mobile-app` before #53**, or the server code arrives in `mobile-app`
through the app PR.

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

### Hand tests for you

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

### Open questions (most important first)

1. **Binding the student's keys to the invite.** Decided: the coach opens `invite_accept` with the box key the
   server reports for the sender and accepts it only with a valid `proof` keyed by the invite token
   (`P2-DESIGN.md` §2.3), because `crypto_box_easy` needs the sender's key before the coach can know it, and without
   the proof a server could swap keys at that moment. Confirm or change.
2. **Reading an invite before consent.** Decided: opening a link fetches the encrypted invite from the server
   (`GET /invites/{id}`) to show "Maria wants to be your coach", before "Start sharing"; that request carries only the
   token's hash and no device id, and the device registers only on "Start sharing". Because the accept screen
   (3.11) must show the coach's name. Confirm or change.
3. **Turning off while offline-only is on.** Decided: refused with "Offline-only mode is on. To turn coach features
   off, switch to online search in Food databases first …", and nothing changes, because turning off promises that the server deletes this
   phone's ID and waiting messages, and that needs a request. A setup that never reached the server turns off
   without one. Confirm or change.
4. **Phrase screens block screenshots** (FLAG_SECURE, also hidden in recent apps). Decided: yes, because the 12
   words are the whole identity, and a screenshot ends up in the photo backup. Copy and Save as file stay as the ways
   to keep them. Confirm or change.
5. **Polling.** Decided: on app start and when the app comes to the front, plus WorkManager periodic work every 15
   minutes (Android's minimum) with network, only while coach mode is on or a coach is connected, because there is
   no push service. Confirm or change.
6. **Request size.** Decided: the server takes at most 6 MiB per request and the app sends at most 4 MB of envelopes
   per request (the rest goes in the next one), because Base64 and JSON add about a third. Confirm or change.
7. **Phrase re-check.** Decided: every 30 days a card on the Students tab asks to check 3 words; "Later" snoozes it
   for 7 days; it can be switched off in the coach settings. Confirm or change.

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
