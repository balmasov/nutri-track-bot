# P2 design: coach and student, end-to-end encrypted

Status: implemented in S4-01 (server relay + app parts 2–7). The UX is in `docs/ux/UX-FOUNDATION.md` (3.1, 3.8–3.12,
6.3–6.5, 8.4); this file is the cryptographic and protocol design behind it. Changes to anything on the wire are
additive (new message types, new optional fields) or bump `v`.

## 1. Goals and non-goals

- A coach and a student exchange plans and (if the student allows it) diary data **phone to phone**. Our server only
  stores and forwards opaque, padded ciphertext. There is still no account: a phone is a random key pair.
- Nothing contacts the server until the user turns coach features on, or opens/accepts an invite.
- Offline-only mode blocks the relay like every other request (`AppHttp`).
- No push service and no third-party SDK: the phones poll.
- Not in scope: groups, chat, the coach's recipes inside plans. Sync between one person's devices came with S5-01: §7.
- Two people can be coach and student of each other (S5-03): one pair of phones, two **connections**, each with its
  own access level, plans and end. And a coach can share its own diary with a student, read-only (§4.3).

## 2. Crypto (libsodium only)

App: `com.ionspin.kotlin:multiplatform-crypto-libsodium-bindings` in `shared` (Android, JVM; iOS has the same API).
Server: the JDK's built-in EdDSA (`Signature.getInstance("Ed25519")`) to verify signatures, `SecureRandom`, SHA-256.
No other primitive and nothing home-made.

Encodings used below:
- `b64(x)`: base64url **without padding** (RFC 4648 §5). All binary values in JSON use it.
- `b32(x)`: base32 (RFC 4648 §6) upper case, no padding.
- Strings are UTF-8.

### 2.1 Identity per installation

| Item | Definition |
|---|---|
| Seed | 16 random bytes (`randombytes_buf`). |
| Recovery phrase | The seed as **12 BIP-39 English words** (128 bits + 4-bit SHA-256 checksum). The standard word list is a resource; a test checks its SHA-256 (`2f5eed53a4727b4bf8880d8f3f199efc90e58503646d9ff8eff3a2ed3b24dbda`). The BIP-39 passphrase/PBKDF2 step is **not** used: the 16 bytes themselves are the seed. |
| KDF master key | `M = crypto_generichash(32, seed, key = none)` (BLAKE2b-256). `crypto_kdf` needs a 32-byte key; the seed is 16. |
| Signing key pair | `crypto_sign_seed_keypair(crypto_kdf_derive_from_key(32, 1, "NTsign01", M))` (Ed25519) |
| Box key pair | `crypto_box_seed_keypair(crypto_kdf_derive_from_key(32, 2, "NTbox001", M))` (X25519) |
| Device id | `b32(first 16 bytes of crypto_generichash(32, signPk))`: 26 characters, `^[A-Z2-7]{26}$`. |
| Installation id | 16 random bytes made by this installation of the app the first time it logs in (`p2_installation`, never in a backup, never derived from the phrase). It tells two installations of one identity apart (§3.2, §6). |

The seed is kept only in storage wrapped by the Android Keystore (an AES-GCM key that never leaves the Keystore,
the same `KeystoreCipher` the backup uses), **outside** the database, so it is never in a backup file. Keys come back
only from the phrase. The database holds the public half (device id and both public keys).

### 2.2 Envelopes

```
plaintext P = JSON { "v": 1, "type": "...", "from": <sender device id>, "to": <recipient device id>,
                     "id": <random UUID v4>, "sent": <epoch ms>, "body": { ... } }
frame       = crypto_sign_detached(P, senderSignSk)  (64 bytes)  ||  P
padded      = sodium_pad(frame, 1024)                 ISO/IEC 7816-4: 0x80 then zeros, to a multiple of 1 KiB
nonce       = randombytes_buf(24)
wire        = nonce || crypto_box_easy(padded, nonce, recipientBoxPk, senderBoxSk)
```

- The size the server sees is `1024·k + 40` bytes. **Max wire size 256 KiB** (262 144 bytes); a `day_sync` that
  would be larger is split into parts (§4.4). Nothing else comes close to the limit; a plan that does not fit is
  refused on the coach's phone with a message.
- Receiving: look up the sender in the contacts by the `from` the **server** reports, open the box with the
  contact's box key, unpad, verify the signature with the contact's signing key, and check that the inner `from`
  equals that sender and `to` equals this device. Any failure drops the message (it is acked, logged locally as a
  count only).
- `to` inside the signed part stops a recipient from replaying a message to someone else as if from the sender.
- Dedupe: every processed `id` goes into a table; a repeat is acked and ignored. Ids are pruned 60 days after the
  later of their processing and their `sent`.
- Replay: a message whose `sent` is more than 59 days old (the dedupe window minus a day) is dropped, and so is one
  stamped more than 10 minutes ahead of this phone's clock, so every message that can still be accepted has its id
  remembered. So is one stamped before the contact's `since` (allowing
  1 hour for the two phones' clocks): on the coach's phone `since` is the `sent` of the student's `invite_accept`
  (the student's clock), on the student's phone the moment of the accept.
- State gate, in one place before any handler: an unknown sender may send only `invite_accept`; a contact that is
  `left`, `gone` or `broken` (or was removed, so is unknown) may send only `invite_accept` (a new invite is the way
  back); everything else from it is dropped.
- Applying: the processed id, the contact's "last received" and the handler's writes commit in **one** transaction.
  A handler that fails (a body that does not decode, a bug) rolls all of it back; the message is counted as dropped
  and acked, so one bad message never blocks the mailbox. A crash before the commit leaves the message unacked, and it
  is applied at the next poll.
- Order: per contact, state messages apply in `sent` order (a message older than the stored state for the same
  thing is ignored); plans by `(planId, version)`.

### 2.3 Invites

```
T        = randombytes_buf(16)                 the invite token (only on the coach's phone, in the QR and the link)
link     = nutritrack://invite/<b32(T)>        26 characters; https form: https://<server>/invite#<b32(T)>
                                               (a fragment, never sent to any server)
inviteId = b64(SHA-256(T))                     what the server knows
IM       = crypto_generichash(32, T)
Kpay     = crypto_kdf_derive_from_key(32, 1, "NTinvite", IM)
Kproof   = crypto_kdf_derive_from_key(32, 2, "NTinvprf", IM)
payload  = nonce(24) || crypto_secretbox_easy(JSON { "v":1, "coach": <device id>, "signKey": b64, "boxKey": b64,
                                              "name": <display name>, "created": <epoch ms>,
                                              "renew": <bool> }, nonce, Kpay)
```

`renew` is true for "Invite again": the coach says the invite is a new connection that replaces a lost one. A student
whose coach is on another device normally has to leave that coach first; with `renew`, or when that connection is
already `broken`, the accept screen instead warns that the app cannot prove it is the same person and that accepting
replaces the old connection (its received plans move to the new one, and the old device gets `leave_coach`).

The coach uploads `{inviteId, payload}`. The server never sees `T`, so it cannot read the name or the keys.

**Binding the student's keys to the invite (addition to the brief, see the notes).** The coach learns the student's
public keys from the `invite_accept` message itself; but `crypto_box_easy` needs the sender's public key to open it,
and the coach does not know it yet. So:
- `invite_accept` is opened with the box key the **server** reports for the sender (`GET /devices/{id}`), then the
  coach checks: device id = `b32(BLAKE2b(signPk))[0..16]`, the signature, and
  `proof = crypto_generichash(32, studentDeviceId || signPk || boxPk, key = Kproof)` from the body.
- Only someone who holds `T` can compute `proof`, so a server that swaps in its own keys is detected and the
  accept is dropped. After this, the coach uses the keys from its contacts table only.

Opening the payload, the student's app also checks `coach` = `b32(BLAKE2b(signKey))[0..16]`; an invite whose id and
keys do not belong together is shown as gone, so such a pair never reaches the accept screen or a contact row.

Lifetime: used once (`POST /invites/{id}/use` by the accepting student), expires after 7 days, cancellable by the
coach. "Invite again" makes a new token. `T` is never in a backup (§6).

## 3. Server: mailbox relay

`/api/app/v1/relay/**` in the existing Spring app (package `appapi.relay`), contract in
`docs/api/app-relay-api.yaml`. The food API's guard (no bodies, no identity) does not apply under `/relay`; the
relay has its own guard with the same logging rule.

### 3.1 Tables (Flyway `V11__relay.sql`, schema `nutri_bot`; `V10` is taken on `master`)

| Table | Columns |
|---|---|
| `relay_device` | `device_id` text PK, `sign_key` bytea(32), `box_key` bytea(32), `created_at`, `last_seen_on` **date**, `installation_id` bytea(16), the active installation (`V12__relay_installation.sql`; NULL before the first login with one) |
| `relay_challenge` | `nonce` bytea PK, `device_id` FK, `expires_at` (5 min, single use) |
| `relay_token` | `token_hash` bytea PK (SHA-256 of the token), `device_id` FK, `expires_at` (1 h) |
| `relay_message` | `id` bigserial PK, `recipient` FK, `sender` text, `body` bytea, `size` int, `created_at` |
| `relay_invite` | `invite_id` text PK, `coach_device_id` FK, `payload` bytea (NULL once used), `created_at`, `expires_at`, `used_at` |
| `relay_usage` | one row: `total_bytes` waiting in all mailboxes, kept by statement triggers on `relay_message` (`V13__relay_limits.sql`) |
| `relay_sender_day` | `device_id` FK, `day` date (UTC), `bytes` stored that day: the per-sender daily quota; earlier days are deleted |

All FKs `ON DELETE CASCADE` from `relay_device`. `sender` is not an FK: a message stays deliverable after its sender
turned off.

### 3.2 Endpoints

All JSON. Errors: `{"error": "<code>"}`. Authenticated calls send `Authorization: Bearer <token>`.

| Method and path | Auth | Request → response |
|---|---|---|
| `POST /devices` | proof | `{deviceId, signKey, boxKey, sig}` → `201` new, `200` same keys again (idempotent), `409 device_conflict` other keys. `sig` = Ed25519 over `"nt-relay-register-v1\n" + deviceId + "\n" + signKey + "\n" + boxKey`. |
| `POST /auth/challenge` | – | `{deviceId}` → `{nonce, expiresAt}`; `404 unknown_device` |
| `POST /auth/token` | proof | `{deviceId, nonce, installationId, claim, sig}`, `sig` over `"nt-relay-auth-v2\n" + deviceId + "\n" + nonce + "\n" + installationId + "\n" + ("claim" or "login")` → `{token, expiresAt}`; `401 bad_signature` / `401 bad_challenge`; `409 superseded` (another installation is active) |
| `GET /devices/{deviceId}` | bearer | `{deviceId, signKey, boxKey}`; `404 unknown_device` |
| `DELETE /devices/me` | bearer | `204`; deletes the device, its mailbox, tokens, challenges and invites |
| `POST /messages` | bearer | `{messages: [{to, body}]}` (≤ 50, each `body` ≤ 256 KiB decoded) → `{results: [{to, id}` or `{to, error: unknown_recipient / mailbox_full / too_large}]}` |
| `GET /messages?after=<id>&limit=<n>` | bearer | own mailbox, ascending id, `limit` ≤ 100 (default 50) → `{messages: [{id, from, body, receivedAt}], more}` |
| `POST /messages/ack` | bearer | `{ids: [...]}` (≤ 500) → `{deleted}`; only the caller's own messages |
| `POST /invites` | bearer | `{inviteId, payload}` (payload ≤ 4 KiB) → `201 {expiresAt}`; `409 invite_exists` |
| `GET /invites/{inviteId}` | – | `{payload, expiresAt}`; `404 unknown_invite` (never existed or cancelled), `410 invite_gone` (used or expired) |
| `POST /invites/{inviteId}/use` | bearer | `204` the first time (payload deleted, `used_at` set); `410 invite_gone` after |
| `DELETE /invites/{inviteId}` | bearer | `204` (the coach who created it only; else `404`) |

Rules:
- **Tokens** are 32 random bytes, valid 1 hour; only `SHA-256(token)` is stored. Challenges: 32 random bytes,
  5 minutes, deleted when used.
- **One active installation per device:** the first login with an installation id makes it the active one. A
  login from another installation is `409 superseded`, unless it is a **claim** (`claim: true`, signed): then that
  installation becomes the active one and every token of the device is deleted, so the other installation's next
  call is `401` and its next login `409`. The app sends a claim once, after "restore with the phrase" and after
  "Use it on this phone instead". A login without an installation id (the first format, `nt-relay-auth-v1`) is
  refused with `400`: no released app used it.
- **Quota per mailbox:** 1 000 messages and 32 MiB; beyond that `mailbox_full` for that recipient only.
- **Storage caps** (the relay shares its database with the bot): all mailboxes together hold at most 2 GiB
  (`RELAY_MAX_TOTAL_BYTES`; beyond it `relay_full`), and one device stores at most 64 MiB a day, UTC
  (`RELAY_SENDER_DAILY_BYTES`; beyond it `daily_quota`; acking does not give the day's bytes back) and has at most
  64 MiB waiting, sent but not acked yet, in all mailboxes together (`RELAY_SENDER_WAITING_BYTES`; beyond it
  `sender_full`). All three are per-item errors; the app keeps the message in its outbox and retries with backoff.
- **Rate limits** (in memory, never logged): per client address for the calls without a token (register,
  challenge, token, read invite) 30/min, burst 10, and at most 20 **new** devices per address a day
  (`RELAY_REGISTRATIONS_PER_DAY`; registering a known device again costs nothing); per device for authenticated
  calls 240/min, burst 60. `429` with `Retry-After`. The limiter fails closed: when it tracks too many clients at
  once, it forgets only idle ones (looking for them at most once a second), and a new client gets `429` until some
  budget refills.
- **Retention** (db-scheduler recurring task `relay-cleanup`, hourly): devices not seen for 180 days
  (`RELAY_DEVICE_RETENTION`) and devices registered but never logged in after 7 days (`RELAY_UNUSED_DEVICE_RETENTION`),
  with their mailbox, tokens, challenges, invites and counts (cascade); unacked messages after 30 days, invites after
  their expiry (7 days), expired tokens and challenges, earlier days' send counts. `last_seen_on` is a date only.
- **Request size:** a request body is at most 6 MiB (`413 request_too_large`) and must carry `Content-Length`
  (`411 length_required`), so the size is checked before the body is read. 50 messages of the largest size do not
  fit: the client sends at most 4 MB of raw envelopes per request. A page of `GET /messages` also ends after about
  4 MiB of ciphertext (always at least one message) with `more: true`.
- **Other errors:** `400 bad_request` (malformed JSON, field, parameter; base64 with `=` padding), `400 too_large`
  (invite payload), `401 unauthorized` (missing or bad token, `WWW-Authenticate: Bearer`), `401 bad_signature`,
  `414 uri_too_long`, `429 rate_limited`. A malformed send is refused whole with `400`; per-item errors are only
  `unknown_recipient`, `mailbox_full`, `too_large`, `relay_full`, `daily_quota` and `sender_full`. An expired invite answers `410` until the hourly cleanup,
  `404` after it. A challenge is used up by any token attempt.
- **Not checked by the server:** that a device id is the BLAKE2b hash of its sign key (the JDK has no BLAKE2b);
  clients check it (§3.4).
- **Logging:** method, path template, status and latency. Never a body, a header, a device id, a token or an
  address. A test checks the log output of a full relay flow for bodies, ids and tokens.

### 3.3 What the server sees and stores

| Sees | Stores | Never sees |
|---|---|---|
| a random device id and two public keys | them, until "Turn off", or until the device was not seen for 180 days (7 days if it never logged in) | names, foods, amounts, numbers from a diary, plans, goals |
| a random installation id per installation of the app, signed into each login | the active one per device, as long as the device | which phone or person it is; it is not derived from anything |
| who sends to whom, when, and the padded size (1 KiB steps) | per message until acked (≤ 30 days) | the invite token, so not the coach's name in an invite |
| the IP address while connected | nothing (not logged, rate-limit bucket in memory only) | the recovery phrase or any private key |
| how many invites a device made and when they are used | until used or 7 days | |
| the day a device was last active | the date | |
| how many bytes a device stored today (UTC) | the count of the current day only (deleted the next day) | |
| how many bytes wait in all mailboxes | one number | |

S5-03 part 3 (connections both ways, the coach's own diary, copies) changes nothing in this table: the messages
are the same envelopes between the same two device ids, the relay cannot tell a direction, a role or a type, and a
copy sends nothing.

S5-03 part 4 (a coach edits a student's diary, §4.4) changes nothing in this table either, and nothing on the
server: `diary_edit` and `diary_edit_result` are two more types inside the same envelopes, which the relay cannot
tell from a `day_sync`. What it sees is what it saw: that two ids exchange messages, when, and their padded sizes.
A copy to several students is one envelope per student (several for a big batch), so the relay sees a coach send
to several ids at about the same time, as it does when a coach sends plans.

### 3.4 Threat model

| Threat | Mitigation | Residual |
|---|---|---|
| Server operator or a database leak reads data | E2E encryption; only ciphertext, public keys, dates | Metadata: the social graph (which ids talk), timing, sizes in 1 KiB steps |
| Server swaps keys (MITM) at invite time | Keys of the coach travel inside the token-encrypted payload; the student's keys are bound by `proof` (§2.3) | None while the invite token stays between the two people |
| Server swaps keys later | Keys are pinned in the contacts table after the invite | – |
| Someone intercepts the invite link or QR | They can accept in the student's place (the coach sees the name the acceptor typed and the accept screen says to check) | Same as any invite link: share it in person or over a channel you trust |
| Replay of an old message | Dedupe table (60 days after the later of processing and `sent`); anything older than 59 days, more than 10 minutes ahead or older than the connection (`since`) is dropped; `to` is signed; state applies in `sent` order | After a restore the dedupe table is empty (not in the backup): a message of the same connection from the last 59 days can be replayed once; state messages older than the stored state and plans not newer than the stored version change nothing |
| A contact that ended the connection keeps sending (the lost phone still has the seed, or a removed student) | One state gate before every handler: `left`, `gone`, `broken` and unknown senders may send only `invite_accept` | – |
| A malformed or hostile message from a contact (valid signature, body that breaks a handler) | Processed id and the handler's writes in one transaction. An invalid body (does not decode or validate, unknown type) is rolled back, counted as dropped and acked; any other failure (a database error, a bug) is rolled back and **not** acked, the page stops there and the message comes again at the next poll; after 5 failed polls in a row it is dropped and counted | An invalid message is lost (it was broken); one that keeps failing holds up the messages behind it for up to 5 polls |
| A student phone that asks for its plans again and again (`plans_request`; each answer re-sends every plan and counts against the coach's daily quota on the relay) | The coach answers at most once every 6 hours per student; a request within that time waits and is answered when it is over | A student who moves twice within 6 hours gets the plans of the second move up to 6 hours later |
| A phone claims a role it does not have (a student's app sends `plan` or `remove_student`; a coach's app sends its days as a student's) | The receiver takes the sender's role from the message type or `role` and needs a connection (device id, role) for it; without one the message is dropped and acked. A student cannot act as its coach's coach unless that coach accepted an invite from it | – |
| A student's modified app asks for more of the coach's diary than the coach shares | The coach's phone decides what it sends (the per-student level); nothing is sent for "not shared" and no items with "daily totals". A `resync_request` only makes the coach send again what it shares now | – |
| A coach's modified app keeps sending its diary after "not shared", or sends more than it said | The student's phone stores at most the level of the last `access_change` and nothing after "not shared"; the days are read-only and never enter the student's own diary unless the student copies them | A coach can show a student anything it likes as "its diary" (names of foods are free text, capped at 200 characters and shown as text) |
| A copied entry carries something harmful from the other phone | A copy takes only name (trimmed to 200 characters), grams and the four numbers; an unknown meal, a blank name, a negative or non-finite number is left out; the copy is the user's own entry, with Undo | The numbers are the other person's and can be wrong; they are shown before the copy |
| A coach with edit access writes into the student's diary (S5-03 part 4; that is the feature, and it is the first message that changes the receiver's **own** data) | Off by default and given by the student: a separate switch, only together with the full diary, never ticked for the student, with what it allows said in plain words where it is given. Every entry a coach added or last changed carries the coach's id (`author`, `added_by`) and says "Added by Maria" or "Changed by Maria"; each day says "Maria changed 3 entries" with one Undo for that coach's changes; the student edits and deletes such entries like their own. Turning the switch off, stopping sharing, leaving the coach and a narrower level end it at once on the student's phone | Until the student looks, the diary, its totals and the goal progress contain what the coach wrote. The coach's phone holds the entry ids and the days ahead while the permission is on |
| A coach's modified app sends `diary_edit` without the permission, or after it was taken away | The **student's** phone decides, when it applies the message and not when the coach sent it: permission on, level `full`, connection active. Otherwise nothing is applied and every operation is answered `permission_off`. What the coach's app believes does not matter | – |
| A hostile `diary_edit` body from a coach who has the permission (huge numbers, strange dates, a flood of entries) | Per message at most 200 operations and a UUID batch id, else the message is dropped. Per operation: a UUID entry id; a date from 30 days back to 366 days ahead; a known meal; a name of 1–200 characters; grams over 0 and at most 100 000; values finite, not negative, at most 1 000 000. An operation that fails is skipped with its reason and the others are applied. Entries are snapshots without a food reference, so nothing in the student's foods, recipes or goals is touched | A coach with the permission can fill days with entries up to the relay's quotas. Each batch has its Undo, and the permission can be taken away |
| The coach changes an entry the student changed meanwhile, or that is gone | Operations name entries by UUID. A deleted or unknown entry is skipped (`entry_gone`), never recreated. Otherwise the later change wins, as with one's own two phones. "Undo Maria's changes" puts back only entries that are still as the coach left them: one the student changed since stays as it is | – |
| A `diary_edit` is delivered twice, or replayed | The envelope rules (dedupe by message id, the replay window, `sent` order). An `add` whose entry id already exists is skipped, so a batch sent again adds nothing twice; `change` and `delete` are idempotent | – |
| A student's modified app answers "applied" and applies nothing (or the opposite) | The coach's view of the day is replaced by the student's next `day_sync`: it shows what the student's phone says the diary holds, not what the coach sent | A student can show a coach anything, as before |
| The recovery phrase leaks from its screens | `FLAG_SECURE` (no screenshot, blank in recent apps); keyboards told not to learn the inputs (`IME_FLAG_NO_PERSONALIZED_LEARNING`, no autocorrect); Copy marks the clip sensitive and clears it after 60 s, or at the next start when the app was closed before (only that copy, matched by its system stamp) | An app that reads the clipboard in that time (since Android 10 only the keyboard and the app in front may) |
| A Keystore read error on the phone (OS update, keystore service restart) | "No seed file" and "cannot decrypt" are told apart: on a decrypt error `keys_missing` is set and everything stops; the seed file stays, no new Keystore key is made while it exists, and no new identity is made while an identity row or a seed file exists; every start tries to read it again | Until it reads again (or the phrase is entered) the phone does not sync; only the user's choice ("I don't have the phrase", turning off) starts over |
| Someone reads a backup file (Google account copy, "Export backup") while an invite is open | Invite tokens are not in the backup; restored open invites come back expired and are cancelled on the server at the next poll | – |
| Squatting a device id (registering another phone's id with other keys) | Ids are random 128-bit; `409` on conflict; clients check id = hash(signKey) | Denial of service for that id only |
| Lost phone | Phrase (required for coaches) restores the keys; see the table in UX 6.5 | Without phrase: connections break, "Invite again" |
| One identity restored on a second phone while the first still runs (two installations reading one mailbox, each acking what the other never sees) | Installation id signed into each login; one active installation per device; the other gets `409 superseded`, stops polling and says "Your coach connection moved to another phone". After a claim or a restore with the phrase the phone asks for everything again: a coach sends `resync_request` (the students re-send their days and confirm their plans), a student sends `plans_request` (the coach re-sends each plan's last sent version, or its withdrawal) and confirms the plans it holds | Other messages the other installation took before the claim (for example a `stop_sharing` or an `access_change`) are not delivered again; the student's own re-sent days already carry the current level |
| Stolen unlocked phone | Out of scope (the diary is on it anyway) | – |
| Abuse of the relay as storage, or a flood that fills the database it shares with the bot | Per mailbox quota (32 MiB); relay-wide cap (2 GiB, `relay_full`); per sender 64 MiB a day and 64 MiB waiting; new devices per address per day (20); size limits, 30-day expiry; devices unseen 180 days or never used after 7 days are deleted; rate limiter fails closed | The relay can be held at `relay_full`, and then everyone's sends wait (retried). Filling 2 GiB takes at least 64 devices (64 mailboxes of 32 MiB, 32 senders with 64 MiB waiting each), logged in, or they are deleted after 7 days: from one IPv4 address that is the fourth day (20 new devices a day); with many addresses (IPv6 /64s), minutes. Once full it stays full for as long as the attacker keeps re-sending what expires (each sender can store its 64 MiB again every day); when it stops, it ends at the latest 30 days later, when its unacked messages expire. The operator can end it sooner by deleting the flooding devices (their messages go with them) or by raising `RELAY_MAX_TOTAL_BYTES`. The bot and its database are never affected |

## 4. Messages (the `type` and `body` inside the envelope)

| Type | From → to | Body |
|---|---|---|
| `invite_accept` | student → coach | `{inviteId, proof, name, signKey, boxKey, level, recipes, edit}`; `level` = `plans_only` / `totals` / `full`; `recipes` bool (stored, not used by the MVP); `edit` bool (S5-03 part 4, default false): the coach may edit the diary, counts only with `full` (§4.4) |
| `access_change` | student → coach | `{level, recipes, edit}`; a narrower level deletes the data above it on the coach's phone at once; `edit` false or absent takes the permission to edit away and deletes the student's days ahead there (§4.4) |
| `access_change` | coach → student (S5-03) | `{level, role: "coach"}`: what the coach shares of **its own** diary with this student (§4.3); a narrower level deletes the data above it on the student's phone at once |
| `stop_sharing` | student → coach | `{}`; coach deletes the student's days; the student stays connected for plans (`plans_only`), shown as "Stopped sharing on …" |
| `leave_coach` | student → coach | `{}`; coach deletes the student's days and plans' sent state; row shows "Left on …" |
| `remove_student` | coach → student | `{}`; student drops the coach contact (its received plans stay in the diary history) |
| `resync_request` | coach → student | `{}`; sent after the coach restores with the phrase or claims the identity; the student answers with an `access_change` that says what it shares and allows now (S5-03 part 4), a complete `day_sync` and a `plan_received` for every plan it holds from this coach |
| `resync_request` | student → coach (S5-03) | `{role: "student"}`; sent after the student restores or claims; the coach answers with an `access_change` that says what it shares now and a complete `day_sync` of its own diary (§4.3) |
| `plans_request` | student → coach | `{}`; sent after the student restores with the phrase or claims the identity, with a `plan_received` for every plan it holds; the coach re-sends the last sent version of each plan for this student (`plan`), or `plan_withdraw` for a withdrawn one; drafts stay. At most once every 6 hours per student: a request within that time waits and is answered when it is over |
| `day_sync` | student → coach | below |
| `day_sync` | coach → student (S5-03) | the same body with `role: "coach"`: the coach's own days (§4.3) |
| `plan` | coach → student | below |
| `plan_received` | student → coach | `{planId, version}` |
| `plan_withdraw` | coach → student | `{planId, version}`: the coach takes the plan back (below) |
| `diary_edit` | coach → student (S5-03 part 4) | `{batchId, part, parts, ops}`: entries to add, change or delete in the student's diary (§4.4) |
| `diary_edit_result` | student → coach (S5-03 part 4) | `{batchId, part, results}`: for each operation of that message, applied or skipped and why (§4.4) |

Who a message is from **as a role** matters since S5-03, because one phone can be both the coach and the student
of another. The type says it: `invite_accept`, `stop_sharing`, `leave_coach`, `plans_request`, `plan_received` and
`diary_edit_result` come from a student; `remove_student`, `plan`, `plan_withdraw` and `diary_edit` from a coach. The three types that go both ways
carry the optional body field `role` (the role of the **sender** in the connection the message is about); without
it they mean what they meant before S5-03 (`day_sync` and `access_change` from a student, `resync_request` from a
coach). The receiver looks up the connection (sender's device id, sender's role); a message for a connection this
phone does not have is dropped, except `invite_accept`, which makes one. An app from before S5-03 ignores the
field and, because its handlers check the sender's role, ignores the coach → student `day_sync` and
`access_change` and the student → coach `resync_request` altogether.

### 4.1 `day_sync`

```json
{ "level": "totals", "complete": false, "syncId": "uuid", "part": 1, "parts": 1,
  "days": [ { "date": "2026-12-16", "kcal": 1450.0, "protein": 92.0, "fat": 48.0, "carbs": 160.0,
              "incomplete": false, "entries": 6,
              "items": [ { "meal": "breakfast", "name": "Oatmeal, dry", "grams": 60.0, "kcal": 228.0,
                           "protein": 8.0, "fat": 4.1, "carbs": 40.0, "loggedAt": 1765900000000 } ] } ] }
```

- `items` only with `full`; values are the diary's snapshots, `null` stays `null`.
- Sent for the days that changed, at most 30 days back, batched by the outbox.
- `complete: true` = a full re-send of the last 30 days (after an access change, a restore, a `resync_request` or
  the invite): the coach replaces that student's days with what the parts of this `syncId` carry.
- With `plans_only` nothing is sent.
- `role` (optional, S5-03): `"coach"` when these are the days of the coach, sent to a student (§4.3). Same body,
  same 30 days, same parts and size limits.
- For a coach who may edit the diary (S5-03 part 4, §4.4), and only then: each item also carries `id`, the entry's
  UUID in the student's diary, and the days **ahead** that have entries are sent too, up to 366 days after today
  (what the coach planned there, and what the student did). A day ahead whose last entry is deleted is sent once
  more as an empty day. When the permission ends the student's phone sends a complete sync without ids and without
  days ahead, and the coach's phone deletes the days ahead at once.

### 4.2 `plan`

```json
{ "planId": "uuid", "version": 3, "name": "December", "startDate": "2026-12-21",
  "days": [ { "day": 1, "targets": { "kcal": 1800, "protein": 130, "fat": 60, "carbs": 185 },
              "meals": [ { "meal": "breakfast", "kind": "dishes",
                           "dishes": [ { "name": "Oatmeal, dry", "grams": 60,
                                         "per100g": { "kcal": 380, "protein": 13.2, "fat": 6.9, "carbs": 67.7 } } ] },
                         { "meal": "lunch", "kind": "targets",
                           "targets": { "kcal": 600, "protein": 45, "fat": null, "carbs": null } } ] } ] }
```

- Day `n` is `startDate + n - 1`. A plan has 1–14 days. `targets` on a day = the student's read-only goals on that
  date (UX 8.4); dishes are food snapshots (name and nutrients per 100 g), never references into a database.
- A higher `version` of the same `planId` replaces the older one on the student's phone.

**`plan_withdraw`** `{planId, version}`: the coach withdraws a sent plan. On the student's phone, if `version` is at
least the received one, the plan's planned meals from the student's today on that were neither eaten nor skipped
disappear, and so do its targets for those dates; earlier days and the meals already eaten or skipped stay. The plan
shows "Withdrawn by the coach on <date>" and no longer covers those dates (an earlier plan that does shows again).
A later `plan` with a higher version undoes it. On the coach's phone the plan is "Withdrawn on <date>"; "Send
again" sends it as a new version (with any draft changes).

### 4.3 The coach's own diary, and copies (S5-03)

- **Sharing.** A coach can share its own diary with a student: per student, the same three levels, **off**
  (`plans_only`) until the coach turns it on in the student's Access tab. The coach's phone sends
  `access_change {level, role: "coach"}` and then its days as `day_sync` with `role: "coach"`, by the rules of
  §4.1. The student's phone keeps them in the same tables as a coach keeps students' days, under the connection
  (coach's device id, role `coach`), read-only, never mixed with the own diary and not in the backup.
- **What the receiver enforces.** The student's phone stores at most the level the coach last told it
  (`min(level of the message, stored level)`), and drops a `day_sync` sent before the last `access_change` it
  applied (the `sent` time of the envelope), so days that were on their way when the coach lowered the level do not
  come back. A coach → student `day_sync` without `role` is taken for a student's and dropped, because that phone is
  not this phone's student.
- **Ends.** "Not shared" deletes the coach's days on the student's phone when the change arrives. `remove_student`,
  `leave_coach` and turning coach features off delete them at once on the phone that does it, and on the other
  when the message arrives. A student who stopped sharing (still connected for plans) keeps getting the coach's
  days: the two directions are independent. A new accept ("Invite again") and a student who left start at "not
  shared" again.
- **Mutual connections.** When A is B's coach and B is A's coach, each phone has two contact rows for the other
  (role `student` and role `coach`), with the same keys. Each connection has its own level, state, plans and
  waiting messages; ending one leaves the other. Accepting the invite of one's own student is allowed and the
  accept screen says that both connections will exist.
- **Copies.** "Copy to my diary" (an entry, a meal, a day or a week of a day the other phone shared with the full
  diary) writes ordinary entries into the copier's own diary: snapshots of name, grams and nutrients, with no food
  reference and no author. **Nothing is sent**: the other phone does not learn that something was copied. A copy
  is one batch with one Undo, by the rules of the day templates (add or replace, at most 366 days). A week lands on
  the same weekdays of the chosen weeks; a day the source week has nothing for leaves its target day alone, also
  with "Replace".

### 4.4 Editing a student's diary (S5-03 part 4)

**The permission.** "Can edit my diary" is the student's, a switch of its own beside the level: `edit` in
`invite_accept` and `access_change`, `p2_contact.can_edit` on both phones. It counts only with the level `full`
and an active connection, is off by default, is offered unticked on the accept screen and can be changed in Coach
and sharing at any time. It ends with: the switch, a level below `full`, "Stop sharing", leaving the coach, the
coach removing the student, a new accept ("Invite again" starts without it). The student's phone checks it when
it applies a message, so taking it away works at once, also for edits that are already on their way.

**The message.**

```json
{ "batchId": "uuid", "part": 1, "parts": 2,
  "ops": [ { "op": "add", "id": "uuid", "date": "2026-12-24", "meal": "lunch", "name": "Chicken soup",
             "grams": 300.0, "unit": "ml", "kcal": 210.0, "protein": 18.0, "fat": 6.0, "carbs": 21.0 },
           { "op": "change", "id": "uuid", "set": ["grams"], "grams": 125.0 },
           { "op": "change", "id": "uuid", "set": ["meal", "values"], "meal": "dinner",
             "kcal": 500.0, "protein": 20.0, "fat": 10.0, "carbs": 60.0 },
           { "op": "change", "id": "uuid", "set": ["food"], "name": "Rice, cooked", "grams": 150.0,
             "kcal": 195.0, "protein": 4.0, "fat": 0.4, "carbs": 42.3 },
           { "op": "delete", "id": "uuid" } ] }
```

- `add`: a new entry with the UUID the coach's phone made for it, and the snapshot: day, meal, name, and either an
  amount with the values for it or values alone (a quick add). `unit` is `"ml"` for a liquid, absent for grams.
  Never a reference into a food database: the coach's phone works out the snapshot from its own foods.
- `change`: `set` lists what changes. `meal`: another meal. `grams`: a new amount; the student's phone scales the
  entry's own values, exactly as when the student changes the amount. `values`: calories and macros typed by hand
  (the entry is then marked "edited"). `food`: another food in the entry's place, as a snapshot of name, amount
  and values. When it was logged, its day and its UUID never change.
- `delete`: the entry is deleted as the student would delete it (it can come back with Undo).
- **Answer.** `diary_edit_result {batchId, part, results: [{i, skip?}]}`: one result for each operation of that
  message, by its index. `skip` absent = applied. Reasons: `entry_gone` (the entry is not there or is deleted),
  `permission_off` (the student does not allow editing now; then for every operation of the message),
  `date_too_far` (the day is more than 30 days back or 366 days ahead of the student's today), `invalid` (the
  operation does not validate, or an `add` names an entry that exists). A newer app may send other reasons; an
  unknown one is shown as "could not be applied".
- **One transaction.** All operations of a message, the answer, and the mark that the message was processed are
  one database transaction on the student's phone. An operation that is skipped does not stop the others.
- **Big batches.** A batch (one user action: an edit, "Clear this meal", a copy, a template on 26 days) has one
  `batchId`. It goes in messages of at most **100 operations**, numbered `part` of `parts`, in order; the receiver
  takes up to 200. Each message is applied and answered on its own, so a batch can be applied in part while its
  later messages wait in the mailbox. 100 operations are far below the 256 KiB of an envelope.
- **Ordering, dedupe, replay.** By the envelope rules of §2.2 and §3.4, like every message: each message id is
  processed once, state is applied in `sent` order, and what is older than the replay window or the connection is
  dropped. The operations themselves are safe to meet twice (see the threat model).
- **Size and quota.** Ordinary messages for the relay's limits (§3.2): the daily and waiting quotas of the sender
  apply, and a message that does not fit waits in the outbox with the usual backoff.

**The coach's phone.** With the permission the student's Day is editable: tap an entry (amount, another food,
calories and macros, the meal), delete it with the bin button of its row, add by search or quick add, clear a meal, "Copy a day from my
diary", "Apply a template". A change is **staged** first (`p2_edit_sent`, state `staged`): it shows on the day at
once, and the Undo of the screen takes it back without anything having left the phone. When the Undo is gone it is
sent (`sending`); a change staged by an app that was closed meanwhile goes by itself with the first poll a minute
later. Until the student's phone answers, the entry says "Sending…". An operation that was skipped stays on the
day as "Not deleted: Porridge (the entry is no longer there)" until the coach closes it (kept 7 days). Once the
student has turned editing off, the coach's view of the day is read-only and lists the skipped operations of every
day with their dates, so an answer `permission_off` is never lost with the editable day. What was
applied is shown from the student's next `day_sync` for that day, which the student's phone sends in the same
poll as the answer; the coach's own overlay for the day is dropped when it arrives.

**Several students.** The coach's own entries, a meal, a day, a week or a day template go to several students at
once: "Which students?" (with search; a student who has not allowed editing is shown and cannot be chosen), then
the days with the picker of the day templates and "add" or "replace", at most 366 days. One batch per student.
The screen says how many of the chosen days already have entries; for several students a day counts when at least
one of them has entries on it (from the days their phones shared, so a day outside that window counts as empty).
"Replace" deletes the entries the coach's phone knows on those days (by their UUIDs) before it adds; what the
student logged since and has not sent yet is not touched. The Students list then says "Copied to 3 students ·
waiting for the phone of Anna" until it is closed (`p2_edit_group`).

**The student's phone.** Entries a coach added or last changed say "Added by Maria" or "Changed by Maria". The day
says "Maria changed 3 entries today" with "Undo changes by Maria" (`p2_edit_applied`: for each applied operation
the entry as it was before). Undo takes back every batch of that coach that touched the day, whole, newest first;
when those batches also changed other days it asks first and says how many entries on how many days. What the
coach added is deleted, what was changed is as before, what was deleted is back; an entry the student has changed
since is the student's and stays. The coach's phone gets the days again. The banner can be closed without undoing.
In offline-only mode nothing is fetched, so the edits wait in the mailbox (30 days) and are applied when the phone
is online again.

**Older apps.** An app from before part 4 acks and ignores `diary_edit` (an unknown type), never sets `edit`, and
ignores the field when it receives it: a coach on an older app cannot edit, and a student on an older app cannot
be edited.

## 5. Sync

- The app polls (`RelayPoller`): when it opens; every 15 minutes in the foreground on coach screens; and through a
  WorkManager periodic job (15 minutes, network required) while coach mode is on or a coach is connected.
- A poll: cancel invites restored from a backup on the server (§6) → queue changed days → flush the outbox →
  `GET /messages` until `more` is false → process each (open, state gate, replay window, then dedupe and apply in one
  transaction, §2.2) → ack every message of the page, applied or dropped. A message whose handler fails for a
  reason other than an invalid body is not acked and ends that poll's processing (it and the rest of the page come
  again at the next poll); after 5 such polls in a row it is dropped and acked. Before the flush, a coach also answers
  the `plans_request`s that waited 6 hours (§4).
- Outgoing messages are encrypted into the `p2_outbox` table at once and sent with backoff (30 s doubling to 1 h);
  `unknown_recipient` ends a message and marks the contact as gone; `relay_full`, `daily_quota` and `sender_full` are
  retried with the same backoff.
- The token is cached in memory; a `401` gets a new one once.
- A login answered `409 superseded` marks this installation superseded: polling stops (also the WorkManager job)
  until the user chooses "Use it on this phone instead", which sends a claim with the next login.

## 6. Storage on the phone (SQLDelight, schemas 8–12; connections: schema 20)

| Table | Role | In the backup |
|---|---|---|
| `p2_identity` | own device id, public keys, coach mode, phrase confirmed/re-check state, server on/off | yes (public only) |
| `p2_contact` | students and the coach: keys, name, level, recipes, state, dates. Since schema 20 a row is a **connection**, keyed by (device id, role), so one phone can be there twice; `coach_level` = what the coach of the connection shares of its own diary, `coach_level_sent` = the `sent` of the last such `access_change` applied (student's phone) | yes (backup format 5; an older backup restores with nothing of the coach's diary shared) |
| `p2_invite` | the coach's invites: token, dates, state | yes, **without the token**: an open invite comes back expired and is cancelled on the server at the next poll |
| `p2_outbox` | encrypted envelopes waiting to be sent; `role` = the recipient's role in the connection the message belongs to (null: a phone of one's own), so ending one connection deletes only its own waiting messages | no |
| `p2_processed` | processed message ids | no |
| `p2_failing` | relay messages whose handler failed (not for an invalid body), with the number of failed polls | no |
| `p2_plans_answer` | coach: when each student's `plans_request` was last answered, and whether one waits | no |
| `p2_student_day`, `p2_student_item` | days received from students, and since schema 20 the days a coach shared of its own diary: keyed by the connection (device id, role), never mixed with the own diary | **no** |
| `p2_day_sent` | what was last sent of each own day to each connection (device id, role), so only changed days go out | no |
| `p2_plan`, `p2_plan_version` | plans (coach: drafts and sent; student: received); `withdrawn_at`/`withdrawn_on` when withdrawn | yes |
| `p2_template` | the coach's templates (snapshots) | yes |
| `p2_planned_meal` | the student's state per planned meal: eaten (with entry ids) / skipped | yes |
| `p2_installation` | this installation's id, superseded flag, a claim to send with the next login | **no** (a restore on a new installation makes a new id) |
| `p2_edit_sent`, `p2_edit_group` (schema 21) | coach: the changes made to students' diaries that are staged, on their way, or were skipped (§4.4), and what became of a copy to several students | no |
| `p2_edit_applied` (schema 21) | student: what a coach's edits changed, with each entry as it was before, for the banner and its Undo; kept 60 days | no (the entries themselves are in the diary, and so in the backup) |

Schema 21 also adds `p2_contact.can_edit` (in the backup, format 6; restored only together with the level
`full`), `p2_student_item.entry_uid` (the entry's UUID, for a coach who may edit) and `diary_entry.added_by` (who
added the entry, when a coach did; in the backup).

The wrapped seed is a file next to the database, outside the backup.

**Restore** (UX 6.5):
- After a restore and at every start the app checks that this installation can produce the keys of the identity in
  the database (the backup never has the seed; Android's own backup can bring the database without the Keystore key).
  If it cannot, `keys_missing` is set and nothing goes to the relay. Two cases differ: no seed file (a restore,
  handled below) and a seed file that does not decrypt (the Keystore key failed or is gone). In the second case the
  file is kept, nothing is broken or sent, the Keystore never makes a new key for it, and every start tries to read
  it again; entering the phrase, "I don't have the phrase" or turning off are the ways out. No new identity is ever
  made while an identity row or a seed file exists, unless the user chose to start over (which forgets both first).
- With the phrase: the keys are derived; the device id must equal the one in the backup. Connections resume (the
  server kept the device, its keys and its mailbox). A coach sends `resync_request` to every active student; a
  student answers with a complete `day_sync` in the same poll. A restored student sends a complete `day_sync` anyway,
  because `p2_day_sent` is not in the backup.
- The restore with the phrase also **claims** the device (§3.2): if the old phone still runs the same identity, it
  gets `409 superseded` at its next login and shows "Your coach connection moved to another phone" with "Use it on
  this phone instead" (a claim back, after a warning). The claiming phone of a coach sends `resync_request` to its
  students, as after a restore, because the other phone may have taken messages meanwhile; the claiming (or
  restored) phone of a student sends `plans_request` to its coach and confirms the plans it holds, so no plan or
  withdrawal is lost after a move.
- On the phone that made the backup the keys are still there and nothing has to be entered. The connections run on,
  but the students' days are gone and so are plans and answers newer than the backup: the app sends the same
  `resync_request`, `plans_request` and complete `day_sync` with the next poll, without a claim.
- Without the phrase: the identity is cleared, every connection is marked `broken` ("Invite again" for a coach,
  "Ask your coach to invite you again" for a student). Coach features stay off until a new phrase is confirmed. A
  phone that never confirmed a phrase (a student) has none to enter, so this happens at once.
- "Invite again" (`replaces` on the coach's invite row): when the new device accepts, the old student row is replaced
  and the coach's plans for it move to the new device id. The coach can use it for any student, because a student who
  lost the keys looks connected from the coach's side.
- A device that lost its keys stays registered on the server (id, public keys, last-seen date) until the cleanup
  deletes it, 180 days after it was last seen; nobody can sign in as it. After that a send to it is
  `unknown_recipient`, so its contacts mark it gone; a phone that comes back later registers again.

## 7. Device sync: one person's phones

One diary on several phones of one person, over the same relay, envelopes and outbox (§2.2, §3, §5). **The server
needs no change** and cannot tell a linked phone from a coach. UX: 6.3 (turning on), 6.5 (linking, devices list).

### 7.1 Model

- Every phone keeps its own identity (§2.1). No seed or key is shared or copied, so removing a phone means that the
  others stop sending to it; nothing has to be re-keyed.
- Each phone holds a row per other phone (`p2_device`): id, both public keys, name, dates. At most 5 phones together.
- Off until the user links a phone. Linking makes an identity if there is none, without a recovery phrase (UX 6.5: the
  second phone is itself a copy). A phone is either a contact (§2.3) or a linked phone, never both.
- **Synced:** diary entries, saved meals, day templates with their history (S5-03), finished recipes with their
  versions, cookware, the user's own products with barcodes, dry/cooked factors, serving weights, the user's own goals. **Not synced:** the coach connection, students,
  plans, goals set by a coach, reminders, settings, a dish still being cooked.

### 7.2 Linking

```
T       = randombytes_buf(16)              made by the new phone, in memory only: dropped after 5 minutes and when the
                                           screen is left
QR      = "nutritrack://link/" || b32(signPk || boxPk || T)      80 bytes, 128 characters
Klink   = crypto_kdf_derive_from_key(32, 1, "NTdevlnk", crypto_generichash(32, T))
proof   = b64(crypto_generichash(32, "offer" || offererId || offererSignPk || offererBoxPk || newId, key = Klink))
```

1. **New phone:** "Show a code on this phone" → what the server will see (6.3) → it registers and shows the QR code.
2. **Existing phone:** "Link a phone" → the same disclosure while no phone is linked yet → **screen lock** (the system's own
   screen; a phone without a screen lock is told to set one first) → scanner with "Only scan a code shown on your own
   device" → name of the new phone → history: "Everything" or "Only from today".
3. It stores the new phone under the keys **from the QR code** (the server is not asked for them) and sends
   `link_offer`, then its rows (7.4).
4. **New phone:** a `link_offer` from an unknown sender is opened only while the code is shown, with the box key the
   server reports. It is believed only if id = hash(signing key), the keys in the body are the ones the server
   reported, and `proof` (compared in constant time) covers them and this phone's id. Then the code is spent, the
   offering phone and the ones it lists are stored, and `link_done` answers.
5. The existing phone tells its other phones `device_added`; every phone shows "<name> was linked on <date>" in its
   list.

The lock is asked on every visit. That it was passed is kept in memory only, so after a rotation, after the app was left
and after the process ended it is asked again before the scanner is there. The identity of a new phone that leaves the
code screen without being linked is deleted at once, on the server too; after a killed app, at the next start.

`T` goes only from screen to camera. The scanning phone knows the new phone's real keys from the QR code; the new
phone knows that the offer comes from whoever read its screen. The link form is **not** registered with the system
and the invite scanner refuses it, so opening a link or a web page never links anything.

| Threat | Answer |
|---|---|
| A QR code of an attacker's phone (MITRE T1676) | Linking needs the app's own scanner behind the screen lock and a sentence on the scanner; the code cannot be opened as a link; every linked phone shows the new one in its list; Remove |
| Someone with the unlocked phone in hand | The screen lock before the scanner |
| The server swaps keys | QR keys on one side, `proof` on the other |
| An old photo of the code | `T` lives 5 minutes and is spent by the first valid offer |
| A stolen, linked phone | Remove on any other phone. What it already has stays on it: said in the dialog |

### 7.3 Messages

| Type | Body |
|---|---|
| `link_offer` | `{proof, signKey, boxKey, name, yourName, historyFrom, devices: [{id, signKey, boxKey, name, added}]}`; `historyFrom` = `null` for everything, else the first diary date |
| `link_done` | `{}` |
| `device_added` | `{device: {id, signKey, boxKey, name, added}, historyFrom}`; believed from a linked phone only, id = hash(signing key) |
| `device_removed` | `{id}`; `id` = the receiver: it drops all linked phones, keeps its data and says "This phone was removed from your devices" |
| `own_rows` | `{syncId, part, parts, foods: [...], rows: [...]}` (7.4) |
| `rows_request` | `{}`: "send me everything again" (after a restore, or when this phone has not polled for 25 days: the relay keeps messages for 30) |

Handled by the same gate as every message (§5): replay window, dedupe, `sent` not before the phone was linked. A phone
that was removed is an unknown sender. The five types are refused from coaches and students, and coach messages are
refused from linked phones.

### 7.4 Rows

`sync_row (kind, uid, local_id, digest, stamp, by_device, deleted)` gives every synced row a name that is the same on
all phones, because the tables themselves have only local ids. It is in the backup, so a restore keeps the names.

- **uid** of a row this phone sees for the first time = `b64(crypto_generichash(16, kind || its unchanging fields))`
  (creation time and what it was made of; the n-th equal row gets the suffix n). Two phones restored from one backup
  therefore give the same row the same uid, and nothing doubles when they are linked. Rows made after the phone was
  linked also have its id in the hash, so two phones never give two rows one uid. The names stay when the sync is stopped
  or a phone is removed, so linking the same phones again doubles nothing.
- **Finding changes:** before every poll the synced rows are read and their digests compared with `sync_row`, as
  `day_sync` does for days (§4.1). No trigger and no change in the repositories: whatever writes a row is noticed. A
  new or changed row gets a new `stamp`, a row that is gone is kept as `deleted`.
- **Merging:** the higher `(stamp, by_device)` wins, per row; a deletion is a stamped row like any other. The order in
  which messages arrive does not matter. A change gets `stamp` = the later of now and one more than the row's last
  stamp, so it wins over what it changed even when the other phone's clock is ahead. Changes made here since the last
  look are recorded before a message is applied.
- **References** between rows go by uid. Server foods go by id, source and reference, with the food itself in `foods`,
  so an entry can be shown and logged again offline; Open Food Facts products go by code. When a reference cannot be
  resolved the entry stays, with its own numbers (the diary's snapshot, as everywhere).
- A finished recipe version cannot change (its trigger), so versions are only added. When both phones finished
  "version 2", each keeps its content and the later arrival gets the next free number.
- **Who sends what:** a phone sends the rows it changed itself, to every linked phone. A newly linked phone gets
  everything from the phone that linked it, and from the others what they changed themselves. Nothing is forwarded,
  so nothing goes round in circles. A new phone that still holds rows of phones it was linked with before sends all it has.
- Goals and serving weights take the time the user last set them as their stamp when a phone sees them for the first time,
  so after a time apart the later setting wins and not the phone that was linked last.
- `historyFrom` limits diary entries only. Recipes, products and cookware always go, or the entries would lose them.
- **A diary entry also has a name of its own**, `diary_entry.uid` (a random UUID, schema 18, S5-03), next to its
  `sync_row` name: it is part of the row, it is what a copy or a coach's edit points at, and it must be the same on
  all of one person's phones. It travels in the row with `author` and `edited`. A row from a phone with an older app
  has none; the receiving phone keeps the one it has. The update to schema 18 gives old entries a random UUID on each
  phone separately, so their rows count as changed once: the first sync after the update sends every entry again and
  the higher stamp wins, uid included. Until all phones are updated an older phone can send a row back without the
  uid; that changes nothing here, since the local one is kept.
- **A batch has a name too**, `diary_entry.batch_uid` (a random UUID, schema 19, S5-03 part 2): every entry written
  by one "apply a template" (and, from part 3 on, by one copy to several days) carries the same one, on every phone.
  It is what the template's history and its "Remove these entries" go by. The local `batch_id` stays what it was: a
  number of this phone only, for the 5-minute Undo. An entry from a phone with an older app has no `batch_uid`; the
  receiving phone keeps the one it has, as with `uid`.
- **Day templates** are the row kind `template` (schema 19): one row is the whole template, that is its name and
  description, its items (meal, food by reference as for an entry, grams, the weighed state, the values, `edited`,
  the order) and its history (`batch_uid`, when, how many days, first and last day, "replaced", "removed"). The later
  change of a template wins as a whole; two phones that edit different items of one template at the same time keep
  the later phone's version of it. A deleted template takes its history with it; the entries it wrote stay, since
  they are diary rows of their own. A phone with an older app skips rows of a kind it does not know
  (`OwnRows`: the row is left out, the rest of the message is applied). After its update it gets a template the next
  time that template changes, and all of them when it asks for everything again (`rows_request`, §7.3).
- Parts of at most 160 KiB, each applied in one transaction with its "processed" mark (§5).

### 7.5 Removing and turning off

- **Remove** (devices list): asks first, sends `device_removed` to all phones including that one, deletes its row and
  what waits for it in the outbox. The dialog says that the removed phone keeps what it has.
- **Stop syncing this phone:** tells the others `device_removed` with its own id and forgets them. Without coach
  features and a coach, the whole identity goes, on the server as well (`P2Service.stopDeviceSync`).
- **Independent of coach features:** `p2_identity.sync_only` marks an identity that only the sync uses. The coach screens
  treat it as none (nothing asks to "finish the setup"); turning coach features on, or accepting an invite, clears the
  mark. Turning coach features off or leaving the coach while phones are linked tells and forgets the contacts and sets the
  mark: the ID stays, because the other phones know this one by it. When the last phone is removed, or stops
  its own sync (`P2Service.poll` looks after each regular poll), an identity that only the sync used goes as well.
- A phone whose identity is gone on the relay (`unknown_recipient`) is shown as "No longer reachable" until removed.
- After a restore without the keys the linked phones are forgotten and the screen says to link again; the uids in the
  backup make sure that this doubles nothing.

### 7.6 Decisions

- *Own identity per phone, no shared account key.* A shared key would make "Remove" worthless without re-keying
  everything, and the relay allows one active installation per identity (§3.2).
- *Rows with last-writer-wins, no CRDT.* One person rarely edits the same entry on two phones at the same minute; the
  later edit is what they expect.
- *Entries deleted on one phone come back on neither:* deletions are kept as rows and win over an older copy, also
  after an old backup was restored.
