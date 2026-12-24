# App food API

The public food API the NutriTrack mobile app talks to (app stage 2, S2-01). The contract is
[`app-food-api.yaml`](app-food-api.yaml) (OpenAPI 3): the app client and its mock tests (S2-02) are written
against that file, and `AppApiIT` fails when the server's responses and the file disagree.

- Base URL: the server's public HTTPS address, which the app is built with as `APP_API_BASE_URL`
  (e.g. `https://bot.example.com`: the `PUBLIC_DOMAIN` behind the Caddy proxy). All paths start with
  `/api/app/v1`. The manifest gives pack files as paths relative to the base URL.
- Version 1 only changes additively (new optional fields, endpoints, enum values). A breaking change means
  `/api/app/v2`. Clients ignore fields they do not know.
- No accounts and no user data: see [Privacy](#privacy).

| Endpoint | Answer |
|---|---|
| `GET /api/app/v1/foods/search?q=&lang=en\|ru&limit=` | `{ "foods": [food, …] }`, the bot's ranking; `q` 2–100 characters, `limit` 1–50 (default 20) |
| `GET /api/app/v1/foods/{id}` | `{ food, food_portion[], branded_serving, food_alias[], food_barcode[], raw_cooked_pair[], pair_foods[] }` |
| `GET /api/app/v1/barcodes/{gtin}` | `{ gtin, source, food \| off_product, licence, licenceUrl, attribution }`; `404` with `reason` |
| `GET /api/app/v1/packs/manifest` | The published packs: name, version, path, sizes, sha256, row counts, source releases, licence. `signed` is the same list without `path`, with an Ed25519 signature; an app that checks signatures reads the packs from there ([pack-signing.md](../deploy/pack-signing.md)) |
| `GET /api/app/v1/packs/{name}/{version}.sqlite.gz` | The pack file (`Range`, `ETag`, immutable) |
| `GET /api/app/v1/status` | `{ minSupportedVersionCode, latestVersionCode, noticeKey }`: which app versions the server supports. No app key needed; the request says nothing about the app |

Errors are `{ "error": "<code>" }` (plus `reason` and `gtin` on a barcode `404`): `bad_query`, `bad_lang`,
`bad_limit`, `bad_barcode`, `bad_request` (400), `app_key` (401), `not_found` (404), `body_not_allowed`
(413), `uri_too_long` (414), `rate_limited` (429, with `Retry-After` in seconds), `server` (500).

## Field mapping

Objects named after a table are **rows of the app's local database**: the same field names, order and value
domains as the app's SQLDelight tables (`nutri-track-app/shared/src/commonMain/sqldelight/…/Food.sq`,
`Off.sq`), so the app stores them without translation. The same rows are in the packs. One class on the
server defines them for both (`appapi/AppTables`), which is why the API and the packs cannot drift apart.

| App table (API object, pack table) | Server table (`nutri_bot`) | Differences from the server column |
|---|---|---|
| `food` | `food` | `search_name` is not stored on the server: it is computed as the app computes it (`SearchQuery.normalize(brand + " " + name_en)`: lower case, `ё` → `е`, punctuation to spaces, single spaces). `is_generic`, `energy_dense`, `active`: `0`/`1`. Server-only columns (NDB number, import timestamps, search vectors) are not sent. Only FDC reference foods (`source` = `fdc_foundation`, `fdc_sr_legacy`, `fdc_fndds`, `fdc_branded`) are ever sent; products typed in by bot users are not. |
| `food_portion` | `food_portion` | `is_default`: `0`/`1`. |
| `branded_serving` | `branded_serving` | none (label serving, values per serving). |
| `food_alias` | `food_alias` | none. |
| `food_barcode` | `food_barcode` | none (`gtin` without leading zeros, as the server stores it). |
| `raw_cooked_pair` | `raw_cooked_pair` | none. The API sends only pairs whose two foods are active and not superseded; a pack holds the pairs between its foods. |
| `brand_word` | `brand_word` | packs only. |
| `off_product` | `off_product` | `fetched_at`: epoch milliseconds. |

Rules that hold everywhere:

- Nutrition values are per 100 g, or per 100 ml when `basis_unit` is `ml`. `null` means unknown and is never
  replaced by 0.
- **Values are the source's numbers, unchanged, and can be slightly negative.** FDC computes some values "by
  difference" (carbohydrate = 100 − water − protein − fat − ash), and the measurement error can put them below 0:
  "Chicken, breast, meat and skin, raw" has −0.43 g carbohydrate. The server stores and sends them as they are
  (data rules: never invent numbers); clients show a value below 0 as 0 and never change the stored value or a
  diary snapshot. See `docs/data/fdc-mapping.md`.
- **Food ids are the server's `food.id`**: stable, identical in every endpoint and in every pack, and always
  below 1 000 000 000 000, where the app starts numbering the user's own products (`USER_ID_BASE`). The
  server checks this at startup and when it builds a pack. An FDC food's id is 10 000 000 000 + its FDC id in
  every database that imported it since 2026-12-24 (`FoodIdRange.FDC_ID_BASE`), so the packs of the weekly
  GitHub build and the answers of this API name the same food by the same id. A database filled earlier keeps
  its own numbers; see "Releases, the weekly refresh and the app packs" in `docs/data/fdc-mapping.md`.
- **One block of 1 000 000 000 ids per source** (`FoodIdRange.Block`): a food's id is its source's block + the
  source's own key of the food. FDC is block 10 (10 000 000 000 to 10 999 999 999; the key is the FDC id, and an
  import with an FDC id of ten digits stops). Blocks 0 to 9 are the ids of the database's own sequence (foods
  imported before 2026-12-24, and the bot users' own products, which this API never serves). The next sources
  take the next blocks, one line each in `FoodIdRange.Block`: 11 CoFID, 12 AUSNUT, 13 TFDA, 14 MEXT, 15 computed
  recipes (planned, S5-04). A block that was released never changes: phones and published packs hold its ids.
- **Child rows have no stable ids.** The server re-creates portions, aliases and raw/cooked pairs on an
  import, so their ids change. The API therefore sends `food_portion`, `food_alias` and `raw_cooked_pair`
  **without `id`**; in a pack their `id` is only unique within that file. The app replaces the child rows of a
  food (delete by `food_id`, insert), it never updates them by id.
- `raw_cooked_pair` rows come with the other food of each pair in `pair_foods`, so a pair can be stored
  without a second request.
- `energy_dense` is the server's flag (`LITE_ENERGY_DENSE_KCAL`, default 250 kcal per 100 g). The app has its
  own threshold and recomputes the flag when it stores a row.
- `source` of a barcode answer says who knew the product: `fdc_branded` (then `food` is a food detail),
  `off_dump` or `off_live` (then `off_product` is the row). Open Food Facts answers always carry `licence`
  `ODbL-1.0` and the attribution text to show next to the product.

## Packs

Three gzipped SQLite files, so the app can work offline after one download:

| Pack | Contents | Licence |
|---|---|---|
| `generic` | `food` (Foundation, SR Legacy, FNDDS), their `food_portion`, `food_alias`, `raw_cooked_pair`, and `brand_word` | CC0 1.0 (USDA FoodData Central) |
| `branded` | `food` (FDC Branded), their `food_portion`, `food_barcode`, `branded_serving`, `food_alias` | CC0 1.0 |
| `off_us` | `off_product` (Open Food Facts products sold in the US, plus products the server looked up live) | **ODbL 1.0**: a file of its own, never mixed with the FDC data |

- **Schema.** Every pack has all the app tables (a pack fills only its own) and one more, `pack_meta` (one row:
  `name`, `version`, `built_at`, `source_releases`, `row_counts`, `licence`, `licence_url`, `licence_notice`,
  `attribution`, `min_app_schema_version`). The DDL exists once, in
  [`nutri-track-bot/src/main/resources/packs/pack-schema.sql`](../../nutri-track-bot/src/main/resources/packs/pack-schema.sql)
  (inside the server module because the Docker build does not copy `docs/`). It is a copy of the app's `.sq`
  tables and cannot be generated from them on `master`, where the app sources are absent, so tests guard it:
  `PackSchemaTest` compares it with the app's `Food.sq`/`Off.sq` whenever `nutri-track-app/` is in the
  checkout (or `-Dnutritrack.app.sqldelight.dir=<dir>`), `DataRefreshIT` checks that built packs have exactly
  these tables and columns, and S2-02 adds the matching test on the app side.
- **A pack is a snapshot, not a delta.** Foods that left a release stay in the pack with `active = 0`, so
  diary entries that point to them keep working; the app upserts `food` by id and replaces the child rows.
- **Manifest** (`/packs/manifest`): per pack `name`, `version` (`YYYY-MM-DD.N`, the build date and a counter),
  `path`, `builtAt`, `size` and `sha256` of the `.sqlite.gz`, `uncompressedSize`, `rowCounts`,
  `sourceReleases` (dataset → release file), `licence`, `licenceUrl`, `licenceNotice`, `attribution`,
  `minAppSchemaVersion` (the app skips a pack that needs a newer app schema than it has).
- **Download.** Check `size` and `sha256` from the manifest after the download; the `ETag` is opaque. A
  version never changes once published and the previous version stays downloadable, so a download in flight
  can finish (`Range` resumes it). A new version appears only when the data changed.
- **Who serves the files.** The application serves them itself (`AppPackController`: `Range`, `ETag`,
  `Cache-Control: public, max-age=31536000, immutable`), which is all local development and the tests need.
  In production Caddy serves the same path straight from the shared `packs` volume
  ([`deploy/Caddyfile`](../../deploy/Caddyfile)), so a large download does not occupy an application thread;
  the manifest always comes from the application.

## Privacy

- The app sends no user id, device id or account to the food API, and no food endpoint asks for one. There are
  no cookies and no sessions; the API only reads reference data. (The coach relay below is a separate API with
  random device ids; the food API never sees them.)
- Search text and barcodes are never logged together with a client address. The access log line of
  `/api/app/**` holds the method, the path **template** (e.g. `/api/app/v1/barcodes/{gtin}`), the status and
  the latency, and nothing else. Caddy is configured without an access log.
- The client address is used only as the key of an in-memory rate-limit bucket (IPv6: the /64); it is not
  written to the log or the database.
- `X-App-Key` (off by default) is a static string shipped inside the app: a filter against casual scraping,
  not a secret and not authentication.
- A barcode that neither FDC nor the Open Food Facts dump knows is looked up at Open Food Facts by the
  server (rate-limited, cached). Open Food Facts sees the server and the barcode, not the app's user; the
  server's log line of such a lookup names the barcode, without any client address.

# Coach relay API

The end-to-end-encrypted mailbox relay behind the app's coach and student features (app stage 4, S4-01).
Contract: [`app-relay-api.yaml`](app-relay-api.yaml) (OpenAPI 3; `RelayApiIT` fails when the server's endpoints
or responses and the file disagree). Design (crypto, envelopes, invites, threat model):
`nutri-track-app/docs/p2/P2-DESIGN.md` §2–3. Phones exchange padded ciphertext phone to phone; the server stores
it until the recipient acknowledges it and cannot read it.

All paths start with `/api/app/v1/relay`. JSON; binary values are base64url **without padding**; times are
epoch milliseconds; errors `{ "error": "<code>" }`.

| Endpoint | Auth | Answer |
|---|---|---|
| `POST /devices` | signature | `{deviceId, signKey, boxKey, sig}` → `201` new / `200` same keys / `409 device_conflict` / `401 bad_signature` |
| `POST /auth/challenge` | – | `{deviceId}` → `{nonce, expiresAt}` (5 min, single use); `404 unknown_device` |
| `POST /auth/token` | signature | `{deviceId, nonce, installationId, claim, sig}` → `{token, expiresAt}` (1 h); `401 bad_challenge` / `401 bad_signature`; `409 superseded` when another installation of the identity is the active one (a signed `claim` moves it, and the other installation's tokens go); `400 bad_request` without `installationId` (the first login format is refused) |
| `GET /devices/{deviceId}` | bearer | `{deviceId, signKey, boxKey}`; `404 unknown_device` |
| `DELETE /devices/me` | bearer | `204`: the device, its mailbox, tokens, challenges and invites are deleted |
| `POST /messages` | bearer | `{messages: [{to, body}]}` (1–50) → `{results: [{to, id} \| {to, error}]}`, `error` = `unknown_recipient` / `mailbox_full` / `too_large` / `relay_full` / `daily_quota` / `sender_full` |
| `GET /messages?after=&limit=` | bearer | own mailbox, ascending ids, `limit` 1–100 (default 50) → `{messages: [{id, from, body, receivedAt}], more}` |
| `POST /messages/ack` | bearer | `{ids}` (≤ 500) → `{deleted}`; only the caller's own messages |
| `POST /invites` | bearer | `{inviteId, payload}` (≤ 4096 bytes) → `201 {expiresAt}` (7 days); `409 invite_exists`; `400 too_large` |
| `GET /invites/{inviteId}` | – | `{payload, expiresAt}`; `404 unknown_invite` (never existed, cancelled), `410 invite_gone` (used, expired) |
| `POST /invites/{inviteId}/use` | bearer | `204` the first time (payload deleted), then `410 invite_gone` |
| `DELETE /invites/{inviteId}` | bearer | `204` for the coach who made it; `404 unknown_invite` for anyone else |

Signed texts (UTF-8, the base64url values exactly as sent): registration
`"nt-relay-register-v1\n" + deviceId + "\n" + signKey + "\n" + boxKey`; login
`"nt-relay-auth-v2\n" + deviceId + "\n" + nonce + "\n" + installationId + "\n" + ("claim" | "login")`. Keys are raw 32-byte Ed25519 / X25519 public keys, signatures
64 bytes; the server verifies with the JDK's EdDSA. The server does not check that a device id is the hash of its
signing key (no BLAKE2b in the JDK); the clients do.

Limits and errors common to all endpoints: request body ≤ 6 MiB (`413 request_too_large`; a body needs a
`Content-Length`, else `411 length_required`, so a client sends a long outbox in several requests), query string
≤ 256 characters (`414`), malformed JSON / field / parameter `400 bad_request`, missing or expired token
`401 unauthorized` (with `WWW-Authenticate: Bearer`; get a new token once), `X-App-Key` as in the food API
(`401 app_key`), unknown path `404 not_found`, rate limit `429 rate_limited` with `Retry-After`. A page of
`GET /messages` also ends after about 4 MiB of ciphertext (`more` is then `true`).

| Rule | Default | Variable |
|---|---|---|
| Message body (decoded) | ≤ 262 144 bytes | fixed (contract) |
| Mailbox quota | 1 000 messages and 32 MiB | `RELAY_MAILBOX_MAX_MESSAGES`, `RELAY_MAILBOX_MAX_SIZE` |
| All mailboxes together (`relay_full`) | 2 GiB | `RELAY_MAX_TOTAL_BYTES` |
| Bytes one device stores per day, UTC (`daily_quota`) | 64 MiB | `RELAY_SENDER_DAILY_BYTES` |
| Bytes one device has waiting, sent but not acked, in all mailboxes (`sender_full`) | 64 MiB | `RELAY_SENDER_WAITING_BYTES` |
| Devices kept without being seen / registered but never logged in | 180 days / 7 days | `RELAY_DEVICE_RETENTION`, `RELAY_UNUSED_DEVICE_RETENTION` |
| Unacked messages kept | 30 days | `RELAY_MESSAGE_RETENTION` |
| Invite / token / challenge lifetime | 7 days / 1 hour / 5 minutes | `RELAY_INVITE_LIFETIME`, `RELAY_TOKEN_LIFETIME`, `RELAY_CHALLENGE_LIFETIME` |
| Calls without a token, per client address | 30 per minute, bursts of 10 | `RELAY_RATE_LIMIT_PUBLIC_PER_MINUTE`, `RELAY_RATE_LIMIT_PUBLIC_BURST` |
| New devices per client address (IPv6: per /64) | 20 a day | `RELAY_REGISTRATIONS_PER_DAY` |
| Calls with a token, per device | 240 per minute, bursts of 60 | `RELAY_RATE_LIMIT_DEVICE_PER_MINUTE`, `RELAY_RATE_LIMIT_DEVICE_BURST` |

A request with a missing or bad token costs its client address one call of the "without a token" budget.
`relay_full`, `daily_quota` and `sender_full` are per message and temporary: the app keeps the message in its outbox and retries
with backoff. A rate limiter that tracks too many clients at once refuses a new one with `429` (it fails closed).
Retention runs as the db-scheduler task `relay-cleanup` (hourly, `RELAY_CLEANUP_INTERVAL`): devices not seen for the
device retention or never logged in (with their mailbox, tokens, challenges and invites), messages older than the
retention, invites after their expiry (used or not), expired tokens and challenges, earlier days' send counts.

## Relay privacy

- Stored: random device ids, public keys, ciphertext with sender, recipient, size and time until acked, invite
  payloads (encrypted with a key the server never sees) until used, SHA-256 of tokens, and the **day** a device
  was last active (`last_seen_on`, a date, written at most once a day).
- The access log line holds the method, the path template (`/api/app/v1/relay/invites/{inviteId}`), the status
  and the latency: never a body, a header, a device id, a token, an invite id or the client address. Error
  handlers do not log exception messages (a parse error quotes the body, a database error a key). `RelayApiIT`
  checks the log of a whole flow for all of these.
- The client address is the key of an in-memory rate-limit bucket and nothing else.
