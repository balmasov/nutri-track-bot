# NutriTrack app (Kotlin Multiplatform)

The mobile app version of the Telegram bot: the same purpose (food logging with raw vs cooked weight of home-cooked
dishes, EN/RU, grams + oz), free and open source. Android first, iOS later.

Three modules:

| Module | What it is |
|---|---|
| `shared` | The bot's domain logic ported to Kotlin Multiplatform, with an offline-first local database. |
| `composeApp` | The UI in Compose Multiplatform (Material 3), all in `commonMain`. For now the foundation: theme (light, dark, system; optional wallpaper colours), navigation shell with four placeholder destinations (five with coach mode), formatting, EN/RU strings, shared components (top bar, FAB, date navigation, week strip, goal bars, rows, amount field, Undo snackbar). |
| `androidApp` | A thin Android application: `MainActivity` and the manifest. |

Before building a screen read [`docs/UI-CONVENTIONS.md`](docs/UI-CONVENTIONS.md).

## Build and test

```sh
cd nutri-track-app
./gradlew :shared:jvmTest                 # domain tests, any OS with JDK 17+
./gradlew :composeApp:testAndroidHostTest # UI foundation tests (formatting, strings, component logic)
./gradlew :androidApp:assembleDebug       # the Android app; needs the Android SDK
./gradlew :androidApp:installDebug        # onto a running emulator or device
./gradlew :shared:iosSimulatorArm64Test   # macOS with Xcode only
```

The Android build needs the Android SDK (`ANDROID_HOME` or `sdk.dir` in `local.properties`) with its licenses
accepted. It compiles against API 37.2 (required by the current AndroidX libraries); `targetSdk` is 36, `minSdk` 26.
The iOS targets of `shared` and `composeApp` are declared but build on macOS only; there is no iOS app yet.

## What is in `shared/`

Everything lives in `commonMain` (no platform code except the SQLite driver factory: `jvmMain`, `androidMain`,
`iosMain`), entry point `NutriCore`:

| Package | From the bot | What it does |
|---|---|---|
| `food.model`, `food.product` | `food/model`, `food/product` | Nutrients (null = unknown), sources and confidence, prep states, GTIN normalization and UPC-E, plausibility, products and label servings |
| `food.search` | `food/search`, `diary/FoodMatchPicker` | Search: user recipes first, generic FDC foods by name and RU/EN alias, state words ("cooked", "варёная") as ranking, qualifiers, near-duplicate collapse, raw+cooked on page one, branded only for a brand word, trigram fallback for typos |
| `food.rawcooked`, `yields` | `food/rawcooked`, `yields` | Raw ↔ cooked conversion: measured (median of last 3) → manual → reference yield; "70 g dry rice → cooked", "мой рис ×2.8" parser |
| `diary` | `diary` | Logging with nutrient snapshots, label servings, quick add, undo (5 min), edit amount/meal, soft delete, repeat, copy day/meal, saved meals, Recent/Frequent, day totals, profile (language, zone, g/oz, lite mode), input parser ("oatmeal 60g", "+350 p20") |
| `recipe` | `recipe` | Batch recipes in immutable versions (draft → cooking → ready), cookware tare, raw-equivalent / cooked / fraction portions, weight-only recipes, measured yields, weight parser |
| `barcode`, `food.off`, `label` | `food/search/BarcodeLookupService`, `food/off`, `barcode/label` | Barcode lookup: FDC Branded → own products → cached Open Food Facts → live OFF API (rate limited, Ktor); add a product from its label with the Atwater check |
| `lite` | `lite` | Energy-dense rule and the lite-mode offer rule |
| `goals` | (app only) | One daily goal: kcal and macros in grams or percent (the other form derived, "adds up to" kcal); `DaySummary`/`GoalProgress` for the diary bars (neutral over-goal geometry, "at least" when values are missing, lite = kcal + protein) |
| `app` | (app only) | `AppState` in the database so it survives a restore: onboarded, goal card answered, first-scan notice, Open Food Facts lookup switch, theme, off-phone copy offer; `hasAnyEntry`, `daysWithEntries`, `datesWithEntries` for first-run cards and the week strip |
| `backup` | (app only) | Versioned JSON backup of the whole user database (`exportJson`, `read` → preview, `restore` in one transaction); reference foods it points at travel with it and are matched by `source`/`source_ref` |

Also app-only: the dry/cooked switch remembered per food (`food.rawcooked.WeighPreferences`), and a barcode
`NotFound` carries its reason (not found, offline, lookup off). Recipes never drop an unfinished version silently:
`start`/`edit`/`cookAgain` throw `UnfinishedRecipeException` unless called with `discardUnfinished = true`.
Cookware can be renamed and deleted (soft delete; ready versions keep their tare).

The schema has no migrations yet (nothing is released): tables are edited in place. From the first release on,
schema changes go into `.sqm` migration files and, when they add user data, into the backup format.

Telegram-specific parts (bot dialogs, keyboards, callback data, reminders/scheduler, weekly chart, export, Mini App)
were not ported: the app will do those in its UI or with platform APIs.

## Automatic backup and the first run

UX foundation 5.1 (onboarding), 3.12 and 6.5 (backup). The backup format and restore are `shared/backup/BackupService`;
`shared/backup/AutomaticBackup` decides when and where copies are written:

| Copy | Where | When | Leaves the phone |
|---|---|---|---|
| Local snapshots, last 7 | `files/snapshots/`, gzip, AES-GCM with an Android Keystore key | First start of a day with changed data; before every restore; "Back up now" | No |
| System copy, 1 file | `files/autobackup/`, gzip JSON, not encrypted by the app | With the snapshot, and when the app goes to the background with changed data | Android Auto Backup (end to end encrypted with the screen lock) |
| Saved copy | Where the user picks (system file picker) | "Save a copy to a file" | Only where the user puts it |

Only `files/autobackup/` is in Android Auto Backup (`androidApp/src/main/res/xml/*_rules.xml`): the databases with the
reference foods are reinstalled with the app, which keeps the backup far below the 25 MB limit. Nothing that leaves
the phone is sealed with a device-bound key, so every copy restores on a new phone.

Wiring (Android): `AndroidBackup.automatic(context, core)` → `BackupController(automatic, core.backup, scope,
onRestored = firstRun::restored)` and `FirstRunController(core, scope)`. At start, off the main thread:
`backup.restoreSystemCopyIfEmpty()` (a reinstalled phone gets its diary back), then `firstRun.refresh()`.
`AutomaticBackupEffect(backup)` once near the root runs the daily snapshot and the system copy with the app's
lifecycle. `FirstRunGate(firstRun, backup) { shell }` shows Welcome until Start (or a restore); the diary puts
`FirstRunCard(firstRun.stage, …)` in place of its summary and calls `firstRun.refresh()` after logging. More →
Backup is `BackupScreen(backup.state, …)` with `rememberBackupFileActions` for the file picker; the More row text
is `backupRowState(backup.state)`.

## Differences from the bot

- **One user per device**: no `user_id` columns; the profile is one row.
- **SQLite instead of PostgreSQL** (SQLDelight, `shared/src/commonMain/sqldelight`). The schema mirrors the bot's
  tables; the "ready recipe version is immutable" rule is kept as SQLite triggers.
- **Search without PostgreSQL full text / pg_trgm**: candidates come from a `LIKE` lookup, then `TextMatch` (English
  plural and Russian ending stripping, stop words) and `FoodRanker` (the bot's `ORDER BY` in Kotlin) decide the match
  bucket and order; `similarity`/`word_similarity` are reimplemented like pg_trgm for the typo fallback.
- **Day boundaries follow the phone's time zone** until the user picks one (the bot defaulted to America/New_York
  because Telegram does not tell a bot the user's zone).
- **Barcode lookup is `suspend`** (network); the rest is synchronous database work, to be called off the main thread.
- No Kotlin `!!` anywhere.

## Open question for the next step: the reference food database

The bot imports USDA FDC (and optionally the Open Food Facts dump) into PostgreSQL on the server. The app needs these
foods on the device: `ReferenceDataWriter` is the API to fill them in, but building and shipping the data (a prebuilt
SQLite asset generated from the bot's importer, or a download on first start) is still to be decided. Branded FDC is
large (~400k foods); generic foods (Foundation + SR Legacy + FNDDS, ~15k) with the Russian aliases are small enough to
bundle.
