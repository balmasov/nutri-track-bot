# S4-01 notes: coach and student (P2), end-to-end encrypted

## Morning summary

_In progress (Parts 1–5 done). This section is rewritten after every part._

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
| 4 | Coach opt-in + recovery phrase | [#54](https://github.com/balmasov/nutri-track-bot/pull/54) | `feat/app-p2-coach-optin` | `feat/app-p2-crypto-core` | green |
| 5 | Invites + the student side | [#55](https://github.com/balmasov/nutri-track-bot/pull/55) | `feat/app-p2-invites` | `feat/app-p2-coach-optin` | green |
| 6 | Day sync, student list and detail | [#56](https://github.com/balmasov/nutri-track-bot/pull/56) | `feat/app-p2-day-sync` | `feat/app-p2-invites` | see PR |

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

8. **One coach at a time.** Decided: a student with a coach who opens another coach's invite is told to leave the first
   coach first, because two coaches would mean two plans and two access levels for one diary, which UX 3.11 does not
   cover. Confirm or change.
9. **The student's name on the accept screen.** Decided: a name field ("Your name, as Maria will see it"), prefilled
   from the coach name if this phone is also a coach, required, sent only inside the encrypted accept, because the
   coach needs to tell students apart and the student has no other place to set it. Confirm or change.
10. **"Also my recipes".** Decided: the checkbox is shown with "(sent in a later version)", stored, and not sent yet,
    because recipes are not part of this stage's messages. Confirm or change.
11. **Creating and cancelling an invite need the server at that moment.** Decided: yes; creating uploads the
    encrypted invite at once (else the link would not work), and Cancel tells the server first (410 = the student
    already accepted, shown as such), because a link that still works after "Cancel" would be a broken promise.
    Confirm or change.
12. **Link form.** Decided: the QR code and the shared link are `nutritrack://invite/<token>`; the
    `https://…/invite/<token>` form is understood when scanned or pasted but has no intent filter, because there is no
    web host to verify for Android App Links yet. Confirm or change.
13. **Polling while an invite is open.** Decided: the invite screen asks the relay every 5 s while it is shown, and
    the app every 15 minutes in the foreground besides app start and resume, because the coach is usually looking at
    the screen while the student accepts. Confirm or change.
14. **A student without coach features who leaves.** Decided: "Stop and leave" also turns P2 off (`DELETE
    /devices/me`), and so does removing a connection the coach ended, because the server should not keep a device that
    has no connection. A phone with coach features keeps its registration. Confirm or change.
15. **When the coach removes a student.** Decided: the student's phone shows "… ended the connection on …" with
    "Remove connection" until the student taps it, because a coach that silently vanishes would look like a bug.
    Confirm or change.
16. **Changing access while offline-only.** Decided: Change and Stop sharing are allowed; they apply on the phone at
    once and the message goes out when online search is back on. Stop and leave on a phone without coach features is
    refused with a message, because it turns P2 off and the server must be told to delete the device. Narrowing access
    must never wait for the network. Confirm or change.
17. **More row for a phone that is both.** Decided: the row says "Coach features on" when coach features are on, even
    if the phone also has a coach; the screen shows both parts, because one line cannot say both. Confirm or change.

18. **What day sync sends.** Decided: the last 30 days at each poll, only the days whose content changed (a digest
    per day on the student's phone), and a complete re-send after an access change, sharing again or a restore,
    because UX 3.9 needs today and recent days and the prompt caps it at 30 days. Older days the coach already has
    stay until a complete sync or the student stops sharing. Confirm or change.
19. **When the student's phone sends.** Decided: at every poll (app start, coming forward, going to the background,
    every 15 minutes in the foreground, WorkManager), so a meal reaches the coach within minutes, without a push
    service. Confirm or change.
20. **The flag.** Decided: exactly the MVP rule, no entries for 2 or more days (counted from the connection date when
    nothing came yet), for students who share at least daily totals; a flag icon plus text. Confirm or change.
21. **Plan target in the list row.** Decided: the row shows today's kcal without "/ target" and without a bar until
    plans exist (Part 6). Confirm or change.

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
