# S4-01: Coach and student (P2), end-to-end encrypted, on the local server

Long unattended run. **Do not ask me anything and do not wait for answers.** Work through the parts in order until
all are done or you truly cannot continue. We stay on the local server (no VPS yet): the phone and an emulator talk
to the server on this computer through `adb reverse`.

Start only when PRs #42–#49 are merged into `mobile-app` (finish that first if it is not done; same rules as
before: in order, merge commits, CI green).

Read first:
- `nutri-track-app/docs/ux/UX-FOUNDATION.md`: the constraints at the top; 3.1 (the planned meals in the diary);
  3.8–3.12; 6.3–6.5; 8.4 (the P2 backlog, which is the scope of this prompt).
- `docs/prompts/00-conventions.md`.
- The repo `CLAUDE.md`, including its "Personal project" section.

## Ground rules

- **Notes:** `nutri-track-app/docs/S4-01-NOTES.md`, which starts with a morning summary:
  - PR links and their CI state;
  - what was checked on the phone and on the emulator;
  - hand tests for me, as numbered steps;
  - open questions, most important first.
  When something is unclear, choose what fits UX-FOUNDATION and the design below, and write "Decided: X, because Y.
  Confirm or change." Update the notes after every part.
- **Git:**
  - App work: stacked PRs into `mobile-app`, one per part, not merged.
  - Server work: PRs into `master`, not merged. Run the local server from the server branch.
  - Never push to `master` or `mobile-app` directly and never force-push.
- **Done means:**
  - The full app CI and `mvn verify` pass locally with 0 skipped tests, and the PR CI is green.
  - Each part is checked end to end with two devices: the phone (coach) and an emulator (student), both
    `adb reverse tcp:8080 tcp:8080`. Also check the reverse roles once.
  - Screens are checked in RU, and in EN at 200 % font.
  - Screenshots go to `nutri-track-app/docs/screenshots/stage4/`.
- **The phone has my real test diary:**
  - Never uninstall the app and never clear its data. Install with `install -r`.
  - Back up in the app before the first install of a new schema.
  - Never share anything through my accounts.
  - Restore every system setting you change.
  - A second app identity on the phone is not needed: the emulator is the second person.
- **Privacy rules that must hold, each with a test:**
  - With coach mode off and no invite accepted, the app never calls the relay endpoints. This extends the existing
    `NoOtherHostsTest` and offline-only tests.
  - Offline-only mode also blocks the relay, with a clear message on coach screens.
  - The server never receives a name, a food, a number from the diary or a plan in readable form.
  - No push service and no third-party SDK: the phones poll.

## The design (decided; implement it, don't redesign it)

Write it down first as `nutri-track-app/docs/p2/P2-DESIGN.md`, with message schemas, tables, the threat model and the
list of what the server sees, and commit it in the first PR. If you find a real flaw, write the alternative in the
notes and implement the design as given unless it cannot work.

**Crypto: libsodium only, no home-made primitives.**
- Use `com.ionspin.kotlin:multiplatform-crypto-libsodium-bindings` in `shared` (Android and JVM).
- The server needs only Ed25519 verification: use the JDK's built-in EdDSA.
- **Identity per installation:**
  - A 128-bit seed, shown as **12 BIP-39 English words** (the recovery phrase; the standard word list is a resource,
    with its checksum).
  - Keys derived with libsodium KDF from the seed, with fixed context strings: an Ed25519 signing key pair and an
    X25519 box key pair.
  - The seed is stored in the Android Keystore-wrapped storage, never in the backup file in plain form.
- **Device id** = base32 of the first 16 bytes of BLAKE2b(signing public key).
- **Envelopes:**
  - Each envelope is `crypto_box_easy` from the sender's box key to the recipient's box key, with a random nonce.
  - The plaintext is JSON with the type, the sender device id, the message id (a random UUID), the sent time and a
    body, signed inside with the sender's Ed25519 key.
  - Envelopes are padded to the next 1 KiB to hide exact sizes. Max 256 KiB; larger syncs are split.

**Server: a mailbox relay, `/api/app/v1/relay/**` in the existing Spring app.** It gets a Flyway migration and its own
rate limits, and it logs no bodies and no IPs.
- **Registration:** `POST /devices` with both public keys. It is idempotent.
- **Auth:**
  - `POST /auth/challenge` returns a random nonce; `POST /auth/token` takes the signature and returns a bearer
    token.
  - The token is random and valid for 1 hour, and the server stores only its hash.
- **Mailboxes:**
  - `POST /messages` takes a batch of `{to, ciphertext}`.
  - `GET /messages?after=` lists messages; `POST /messages/ack` deletes them.
  - Unacked messages are deleted after 30 days. There is a quota per mailbox.
- **Invites:**
  - The coach's phone makes a random 128-bit token, which goes into the QR code and the link:
    `nutritrack://invite/<token>`, plus an https form for later.
  - It uploads `SHA-256(token)` → `{coach device id, secretbox(payload)}`. The payload holds the coach's public keys
    and the display name, and its key is derived from the token with the KDF.
  - The server never sees the token, so it can't read the name.
  - The invite is used once and expires after 7 days. The coach can cancel it.
- **Turn off:** `DELETE /devices/me` deletes the device, its mailbox, its tokens and its pending invites.
- **Tests:** unit and Testcontainers ITs, an OpenAPI addition in `docs/api/`, and a test that no endpoint logs a
  body.

**Messages (types in the plaintext):**
- `invite_accept`: the student's keys, display name and access level (`plans_only` | `totals` | `full`), plus
  `recipes: bool`.
- `access_change`, `stop_sharing` and `leave_coach`.
- `remove_student`, from the coach.
- `day_sync`:
  - With `totals`: per day kcal, protein, fat, carbs and the incomplete flag.
  - With `full`: also the entries, with their names and amounts as logged.
  - Sent for the changed days, at most 30 days back.
  - Re-sent in full after an access change or a restore.
- `plan`: a plan id, version, start date, and per day and per meal either dishes (a food snapshot with name,
  nutrients per 100 g and grams) or targets. Plus `plan_received`, from the student.
- Message ids are processed once (dedupe table). Order comes from the sent time and the plan version.

**Sync:** no push service. The app polls:
- when it opens;
- every 15 minutes in the foreground on coach screens;
- through WorkManager periodic work (the 15-minute minimum, network required) while coach mode is on or a coach is
  connected.
Outgoing messages go into a local outbox table, which retries with backoff.

**Storage on the phone (SQLDelight migrations, with migration tests; the backup format is extended):**
- New tables: own identity state, contacts (students and coach, with their keys, names, access levels and states),
  the outbox, processed message ids, received student days (a separate table, never mixed with the user's own
  diary), plans and plan versions, templates, and planned meals.
- **Backup:**
  - It includes the coach's plans, templates and student list, and the student's received plans.
  - It excludes students' synced days and the seed. Keys come back only from the phrase.
  - A restore with the phrase resumes the connections and asks the students' phones to re-send their days.
  - A restore without the phrase marks the connections as broken, with "Invite again".

## Parts (one stacked PR each)

1. **Design doc and the server relay.** Write `P2-DESIGN.md` and the relay API with its tests. This is a PR into
   `master`, plus a small app PR that adds only the design doc if you prefer to keep it on `mobile-app` too.
2. **App crypto core and identity** in `shared`:
   - keys, the phrase (generate, validate, checksum), envelopes, the relay client, the outbox and polling, as UI-free
     services with unit tests;
   - test vectors for the KDF and the envelopes, and a JVM test against a real server (Testcontainers or the
     server's test app).
3. **Server opt-in and the recovery phrase:**
   - the "Turn on coach features" screen (6.3);
   - the phrase flow: show, Copy, Save as file, confirm three words, "see again", and a snoozable re-check;
   - "Turn off", which deletes the ID from the server;
   - the Privacy screen states for coach mode;
   - the coach mode toggle, which adds the Students destination only after the phrase is confirmed.
4. **Invites and the student side:**
   - the coach's invite: QR code and link, pending invites, cancel, "Invite again";
   - the student opens the link (deep link) or scans the QR with the existing scanner (a QR code reader added to
     zxing-cpp's formats);
   - the accept screen from 3.11: the least access preselected, equal buttons, the server disclosure in short form,
     and "See exactly what … will get" built from real recent days;
   - More → Coach and sharing: change, stop sharing, stop and leave.
5. **Student days to the coach:**
   - `day_sync` at each access level;
   - the coach's student list from 3.8: "no entries for 2+ days" first, flagged with text, rows by access level,
     search, empty state;
   - the student detail from 3.9: Day (read-only, with date navigation) and Access, with locked tabs explained;
   - "stale data" labels;
   - remove a student (deletes their data on the coach's phone), and "Stopped sharing on …".
6. **Plans:**
   - the plan editor on the phone, from 3.10 (MVP subset): days, meals as dishes or targets, live totals, copy a day
     inside the plan;
   - templates as snapshots;
   - the send states draft, sent, received and waiting; editing a sent plan makes a new draft;
   - on the student side: planned meals in the diary with "Ate as planned" (undoable), edit and skip, and read-only
     goals when the plan sets them.
7. **Restore with the phrase** on a new installation (the emulator: wipe the emulator's app, not the phone's):
   connections resume and the students re-send. Also restore without the phrase (broken, Invite again) and the
   phone-lost table in 6.5.

Device sync between one person's devices is **not** in scope (it comes after the coach MVP).

## Morning state

- The notes are pushed on the last branch, and every PR is open and green.
- The local server is running from the server branch, with Postgres and `adb reverse` on, and the phone and the
  emulator are connected to each other as coach and student, so I can try it at once.
- All system settings are restored, and my diary on the phone is untouched apart from the new features' data.
