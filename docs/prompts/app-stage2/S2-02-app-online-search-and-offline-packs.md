# S2-02 — App: online food search through our server, offline packs, offline-only mode

> Repo: `nutri-track-bot`, app in `nutri-track-app/`. Base branch: `mobile-app` (first merge `master` into it so the
> server code and `docs/api/app-food-api.yaml` from S2-01 are present). Work on a feature branch, PR into `mobile-app`.
> Read `CLAUDE.md`, `nutri-track-app/README.md`, `nutri-track-app/docs/UI-CONVENTIONS.md`,
> `nutri-track-app/docs/STAGE1-HANDOFF.md` and `docs/api/README.md` + `docs/api/app-food-api.yaml` first.
> If `docs/ux/UX-FOUNDATION.md` exists in a local worktree (`nutri-track-bot-ux`) but not in the repo, commit it to
> `nutri-track-app/docs/ux/UX-FOUNDATION.md` in this PR as a separate first commit; follow it for screen details.
> Prerequisite: S2-01 merged and the server runs somewhere reachable (locally: `docker compose up`, emulator URL
> `http://10.0.2.2:8080`).

## Goal

A clean install has no food database, so search finds nothing today. Fix it without making the app heavy:

1. **Online (default):** search and barcode lookups go to **our server only** (`/api/app/v1/**`). The app never calls
   USDA, Open Food Facts or any other host.
2. **Offline packs:** in Settings the user can download food databases (`generic`, `branded`, `off_us`) to the phone,
   update and delete them.
3. **Offline-only mode:** a switch that makes the app use only the on-device data and **make no network requests at
   all**.

## Architecture (in `shared`, `commonMain`)

- `FoodDataSource` abstraction used by search and barcode lookup:
  - `LocalFoodSource`: the existing local tables (user's recipes and products, foods cached from the server, installed
    packs) via the existing `FoodSearchService` / repositories.
  - `RemoteFoodSource`: a Ktor client for `docs/api/app-food-api.yaml` (search, food detail, barcode). Base URL from
    build config (`APP_API_BASE_URL`, debug default `http://10.0.2.2:8080`), timeouts, no user identifiers in requests,
    `User-Agent: NutriTrack/<version>`.
- `FoodSearchCoordinator` (or extend `FoodSearchService`) decides per mode:
  - Online: local results first (user's recipes and products, then local foods), then remote results merged and
    de-duplicated by food id; local results show immediately, remote ones append when they arrive (debounce typing
    ~250 ms, cancel stale requests). Network failure → local results + a quiet "Offline — showing foods on this phone"
    line, never an error dialog.
  - Offline-only: local only.
- **Cache-on-use:** when the user opens or logs a remote food, upsert it locally with the full detail from
  `GET /foods/{id}` (food, portions, branded serving, aliases, raw↔cooked pairs) so Recent, Frequent, the diary,
  recipes and offline mode keep working. Server ids are used as-is (they are below `USER_ID_BASE`).
- **Barcode lookup:** replace the direct Open Food Facts call: `BarcodeLookupService` order becomes local
  (`food_barcode`, user products, `off_product`) → `RemoteFoodSource.barcode` (online only) → not found. Remove
  `OffApiClient` from the default wiring (keep the parser if the server payload reuses it; delete dead code).
  Replace the `offLookupEnabled` setting by the online/offline mode (Flyway-like SQLDelight migration of `AppState`;
  keep old backups restorable).
- **Packs:** `PackManager`:
  - reads `GET /packs/manifest`; shows name, size, version date, row counts, licence; installed version per pack.
  - downloads with resume (HTTP Range) to app storage, verifies `sha256`, checks `minAppSchemaVersion`, then
    imports in one transaction: `ATTACH` the pack, upsert rows into the local tables by id, mark local rows of that
    pack's sources that are missing from the pack as `active = 0` (never delete rows the diary or recipes reference),
    `DETACH`, delete the file. Interrupted import leaves the previous data intact.
  - update when the manifest has a newer version; delete a pack = remove its rows that nothing references, deactivate
    the rest.
  - downloads run off the main thread with progress; on Android use WorkManager so a download survives leaving the
    screen; "Wi-Fi only" option (default on for `branded` and `off_us`).
  - shows OFF attribution and ODbL licence for `off_us`.

## UI (Compose, follow UI-CONVENTIONS)

- **More → Food databases** (new screen; a state line on the More row, e.g. "Online · 1 pack on this phone"):
  - Mode: **Online search** (default) / **Offline only — the app never connects to the internet**. Switching to
    offline-only when no `generic` pack is installed asks to download it first (allowed only while still online).
  - Pack list: name, short description ("Basic foods, 15 000+, 4 MB"), size, version date, status (not installed /
    downloading n % / installed / update available), actions Download, Update, Delete; "Wi-Fi only" toggle;
    "Check for updates" (online only); last check time.
  - Footer: data sources and licences (USDA FoodData Central public domain; Open Food Facts ODbL).
- **Add food search:** results grouped as today (own items, foods, branded); a small source chip for results that
  came from the server and are not on the phone yet; the offline line above when the server can't be reached.
- **Welcome / first run:** no new screen; one line under the search on a clean install: "Searching our server. You can
  download the database in More → Food databases to use the app offline."
- EN and RU strings for everything (both files), plural forms where counts appear.

## Hard rules

- In offline-only mode **no code path may open a network connection** (search, barcode, manifest check, OFF, crash
  reports, anything). Enforce it in one place (the HTTP client factory returns a client that fails immediately) and
  test it.
- No host other than `APP_API_BASE_URL` anywhere in the app. Add a test/lint that greps the code for hard-coded URLs.
- Nutrition numbers only from server/pack data; `null` stays `null`.

## Also in this PR: CI for the app

Add a GitHub Actions workflow for `nutri-track-app/**` (runs on PRs into `mobile-app` and `master`): JDK 17,
`:shared:jvmTest`, `:composeApp:testAndroidHostTest`, `:composeApp:compileCommonMainKotlinMetadata`,
`:androidApp:assembleDebug`, Gradle cache. Stage 1 code was never built in CI.

## Tests

- `shared` (jvmTest): coordinator merge/dedupe/ordering, debounce and cancellation, network failure fallback,
  offline-only never calls the remote source, cache-on-use upsert (all related rows), barcode order, pack import
  (fixture pack built with the app's own schema: upsert, deactivate missing, keep referenced rows, interrupted import
  rolls back), sha256 mismatch rejected, schema-version gate, AppState migration and backup restore of old backups.
- Ktor `MockEngine` for the remote source against the OpenAPI examples.
- `composeApp`: Food databases screen state logic (mode switch rules, statuses, Wi-Fi only).
- Manual on the emulator with the local server: search "chicken breast" and "гречка" online; log a remote food; turn
  on airplane mode → the logged food is still in Recent and search; download `generic`, switch to offline-only, verify
  with the network inspector / logcat that no requests are made; update and delete a pack. Screenshots into
  `nutri-track-app/docs/screenshots/stage2/`.

## Acceptance criteria

- Clean install + server running: search finds USDA foods (EN and RU queries) without any download.
- After downloading `generic` and turning on offline-only, search works in airplane mode and the app makes zero
  network requests.
- The app contacts no host except our server.
- CI green.
