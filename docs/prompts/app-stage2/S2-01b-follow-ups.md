# S2-01b — Follow-ups found during S2-01 and S2-02

> Repo: `nutri-track-bot`. Two independent parts; do each in its own PR:
> **Part A (server)** → feature branch from `master`, PR into `master`.
> **Part B (app)** → feature branch from `mobile-app`, PR into `mobile-app`.
> Read `CLAUDE.md`, `README.md`, `nutri-track-app/README.md`, `nutri-track-app/docs/UI-CONVENTIONS.md` first.
> Every fix gets a test that fails without it. Can run in parallel with S2-03 (recipes); keep Part B away from
> `ui/recipes` to avoid conflicts.

## Part A — Server

1. **FDC Foundation download is refused by the weekly refresh.** The USDA host announced `Content-Length:
   1,127,612` for a file that is 4,209,875 bytes (likely the compressed transfer size, or a stale CDN header). The
   refresh rejected it twice and published nothing. Fix the download/verification in `FdcSourceResolver` / release
   discovery: do not treat `Content-Length` as the truth when the response is compressed or when it disagrees with
   the bytes received; verify the zip instead (opens, has the expected CSV files, row counts > 0) and compare with the
   previous release by name + size of the downloaded file. Keep refusing truncated or corrupt zips. Test with a fixture
   server that sends a wrong `Content-Length` and with a truncated zip.
2. **`off` key in `docs/api/app-food-api.yaml` examples** is read as the boolean `false` by YAML 1.1 parsers (same bug
   class as the `application.yml` fix in PR #17). Quote it everywhere in the OpenAPI file; add a test that parses the
   file with a YAML 1.1 parser (SnakeYAML) and checks the key is the string `"off"`. Grep the repo for other unquoted
   `off:`, `on:`, `yes:`, `no:` keys in YAML that is parsed by code.
3. **Startup failure:** passing `--off.import-job.enabled=false` together with `--refresh-data` fails because the
   argument ends up duplicated. Make `ImportCommand` / `ImportRunner` merge or de-duplicate properties instead of
   appending; test both orders.
4. **Negative nutrient values from USDA** (e.g. carbohydrate by difference −0.43 g for "Chicken, breast, meat and
   skin, raw"). Keep the stored value (data rules: never invent numbers), but the API must document it, and add a
   `docs/data/fdc-mapping.md` note. Display clamping happens in the app (Part B).

## Part B — App

1. **Negative values shown as negative.** Show macros below 0 as 0 in every place the app displays nutrients (diary,
   amount sheet, search rows, recipe totals), like the Mini App does; never change stored data or snapshots. One
   formatting function, tested.
2. **The user's own products are not found by local search** (stage 1 gap). Products added from a label
   (`source = user`) must appear in Add food search right after the user's recipes, offline and online, and in the
   recipe ingredient picker. Test with `FoodSearchService` and the coordinator from S2-02.
3. **"Today" goes stale after midnight.** The diary keeps showing yesterday as "Today" until the app is reopened.
   Recompute the current day from the injected `Clock` and the user's time zone when the app returns to the
   foreground and at local midnight while it is open; if the user was looking at "today", move to the new today, if
   they were looking at another date, keep it. Test with a fake clock crossing midnight and a time-zone change.
4. **Language choice on the Welcome screen does nothing on Android 8–12.** Per-app language
   (`AppCompatDelegate.setApplicationLocales`) needs the AndroidX AppCompat locale service on API < 33
   (`autoStoreLocales` in the manifest, an `AppCompatActivity` or an equivalent) — find the cause and fix it. Verify
   on emulators API 26 and API 31 (and 33+ still works); Robolectric test where possible.

## Acceptance criteria

- A weekly refresh with the real USDA Foundation release downloads, verifies and imports it.
- No YAML key parsed by code is silently turned into a boolean.
- `--refresh-data --off.import-job.enabled=false` starts.
- The app never shows a negative gram value; own products are found by search; "Today" is right after midnight;
  the Welcome language choice works on Android 8–12.
- CI green on both PRs.
