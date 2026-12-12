# S2-01 — Server: food API for the app, weekly data refresh, downloadable offline packs

> Repo: `nutri-track-bot` (Spring Boot server in `nutri-track-bot/`). Base branch: `master`; work on a feature branch and
> open a PR into `master`. Read `CLAUDE.md`, `docs/prompts/00-conventions.md`, `README.md` and `docs/data/fdc-mapping.md`
> first. Also read `nutri-track-app/README.md` and `nutri-track-app/shared/src/commonMain/sqldelight/com/nutritrack/shared/db/*.sq`
> on the `mobile-app` branch (`git show origin/mobile-app:<path>`): the offline packs must match the app's local schema.

## Why

The mobile app (Kotlin Multiplatform, branch `mobile-app`) is a small download. It must talk **only to our server**:
never to USDA, Open Food Facts or anyone else directly. The server already has the full USDA FoodData Central import,
the Open Food Facts tables, the EN/RU search and the barcode lookup used by the Telegram bot. This prompt exposes them
to the app, keeps them fresh automatically, and publishes offline packs that the app can download so it can work with
no network at all.

## Part A — Public food API for the app (`/api/app/v1/**`)

New package `appapi/`. No user accounts, no user data on the server for this feature.

Endpoints (JSON, UTF-8, values per 100 g / 100 ml, `null` = unknown, never 0):

- `GET /api/app/v1/foods/search?q=&lang=en|ru&limit=` → ranked foods, using the existing `FoodSearchService` ranking
  (generic foods, branded when the query has a brand word, RU/EN aliases, state words, typo fallback). Min query
  length 2, max 100 chars, `limit` ≤ 50.
- `GET /api/app/v1/foods/{id}` → one food with everything the app needs to store it locally: the `food` row, its
  portions, branded serving, aliases, raw↔cooked pairs it belongs to (with the other food of the pair).
- `GET /api/app/v1/barcodes/{gtin}` → the existing barcode lookup order on the server: FDC Branded → OFF dump table →
  live OFF lookup (the existing rate-limited, cached `OffLiveClient`). Response says which source answered;
  OFF results carry the ODbL attribution text. 404 with a JSON reason when not found.
- `GET /api/app/v1/packs/manifest` → the offline packs (Part C).
- `GET /api/app/v1/packs/{name}/{version}.sqlite.gz` → a pack file (supports HTTP Range for resumable downloads,
  `ETag`, long cache headers; may be served as static files by Caddy instead, document the choice).

Contract:
- Write the contract first as **OpenAPI 3** in `docs/api/app-food-api.yaml` (+ a short `docs/api/README.md`); the app
  prompt (S2-02) implements its client against this file. Version the path (`v1`); additive changes only within v1.
- Food ids are the server's `nutri_bot.food.id` (stable across imports because the importer upserts by
  `source + source_ref`). They must stay **below 1 000 000 000 000** (the app's `USER_ID_BASE` for user products).
  Add a startup check and a test.
- Payloads mirror the app's local tables (`food`, `food_portion`, `branded_serving`, `food_alias`,
  `raw_cooked_pair`, `food_barcode`, `off_product`) so the app can upsert them without translation. Write the
  field mapping in `docs/api/README.md`.

Privacy and abuse protection (hard rules):
- The app sends no user id, device id or account. Do not log query text or barcodes together with IP addresses;
  access logs for `/api/app/**` keep only path template, status and latency. Document this in README "Privacy".
- Per-IP rate limit (e.g. Bucket4j or a small token bucket; config via env, defaults documented), 429 with
  `Retry-After`. Request size limits. CORS not needed (native app).
- Optional static app key header (`X-App-Key`, env `APP_API_KEY`, off by default) only to filter casual scraping;
  it is not a secret and must not be treated as auth.

## Part B — Weekly automatic data refresh

A scheduled job (existing db-scheduler `JobScheduler`, cluster-safe) that runs **once a week** (cron via env, default
Sunday 03:00 UTC) and on demand (`--refresh-data` CLI flag for the importer container):

1. **FDC:** discover the latest release of each dataset (Foundation, SR Legacy, FNDDS, Branded) from the FDC download
   page / datasets listing; if the file name / ETag / size is unchanged since the last run, skip it. Fall back to the
   configured `FDC_IMPORT_SOURCES` when discovery fails. Import with the existing `FdcImporter` (upsert by
   `source + source_ref`, deactivate rows no longer present — never delete rows, the app and diaries reference ids).
2. **Open Food Facts:** run the existing dump import (`OffDumpImporter`), US products as today.
3. Rebuild the offline packs (Part C) only when data changed.
4. Record each run in a `data_refresh_run` table (Flyway migration): started/finished, per-dataset source file,
   counts (new / updated / deactivated), pack versions produced, error. Expose the last run on
   `/actuator/health` details or a small admin-only endpoint; log a clear summary line.
5. A failed run never leaves half-imported data visible: keep the existing transactional/staging behaviour; packs
   are published atomically (write to a temp name, verify, then switch the manifest).

## Part C — Offline packs

Several separate packs so the user can choose (the app downloads them in S2-02):

| Pack | Contents | Licence note |
|---|---|---|
| `generic` | FDC Foundation + SR Legacy + FNDDS foods, portions, RU/EN aliases, raw↔cooked pairs, brand words | FDC is public domain (CC0) |
| `branded` | FDC Branded foods with barcodes and label servings | CC0 |
| `off_us` | Open Food Facts US products (`off_product`) | **ODbL**: separate file, attribution and licence text inside the pack and in the manifest |

Requirements:
- Each pack is a **SQLite file in exactly the app's local schema** (same table and column names/types as the app's
  `.sq` files on `mobile-app`), plus a `pack_meta` table (name, version, built_at, source releases, row counts,
  licence, attribution). Do not hand-copy the DDL in two places silently: generate the pack DDL from the app's `.sq`
  files at build time (or keep one copy under `docs/api/pack-schema.sql` with a test on each side that fails when
  they drift — choose one and document it).
- Same food ids as the API. Rows deactivated on the server are included with `active = 0` (so the app can mark
  them inactive instead of deleting rows its diary references).
- Compressed with gzip; manifest entry per pack: `name`, `version` (date-based, e.g. `2026-12-14.1`), `size`,
  `uncompressedSize`, `sha256`, `rowCounts`, `sourceReleases`, `licence`, `attribution`, `minAppSchemaVersion`.
- Keep the last 2 versions on disk for in-flight downloads; delete older ones.
- Pack building runs in the server process (or the importer container) with a JDBC SQLite driver
  (`org.xerial:sqlite-jdbc`), streaming rows from PostgreSQL (fetch size) — memory bounded.

## Part D — Deployment notes

- `docker-compose.yml`: a volume for packs; Caddy (already in the `miniapp` profile) can serve
  `/api/app/v1/packs/**` files directly. Document the public URL the app will use (`APP_API_BASE_URL`).
- New env vars go into `.env.example` with comments; README gets an "App API" section (endpoints, refresh schedule,
  packs, privacy, how to run a refresh manually).

## Tests

- Unit: release discovery parsing (fixture HTML/JSON), change detection, manifest building, sha256, rate limiter,
  id-range check, OFF attribution on OFF results.
- Integration (Testcontainers, FDC fixtures): search EN and RU ("гречка" finds buckwheat), food detail with portions
  and pairs, barcode lookup FDC/OFF/not found, 429 after the limit, refresh run with unchanged sources is a no-op,
  pack build → open the SQLite file and check tables, columns, counts, ids, `active` flags, `pack_meta`.
- A test that the pack schema equals the app schema (see Part C).
- `mvn verify` green.

## Acceptance criteria

- `curl /api/app/v1/foods/search?q=гречка&lang=ru` returns buckwheat foods from the server's DB.
- `curl /api/app/v1/barcodes/041143051603` returns a product or a 404 reason.
- A manual `--refresh-data` run produces three packs and a manifest; running it again without new releases changes
  nothing.
- No endpoint requires or stores any user identity; access logs contain no query text.
