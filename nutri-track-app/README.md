# NutriTrack app (Kotlin Multiplatform)

The mobile app version of the Telegram bot: the same purpose (food logging with raw vs cooked weight of home-cooked
dishes, EN/RU, grams + oz), free and open source. Android first, iOS later.

Three modules:

| Module | What it is |
|---|---|
| `shared` | The bot's domain logic ported to Kotlin Multiplatform, with an offline-first local database. |
| `composeApp` | The UI in Compose Multiplatform (Material 3), all in `commonMain`. For now the foundation: theme (light, dark, system; optional wallpaper colours), navigation shell with four placeholder destinations (five with coach mode), formatting, EN/RU strings, shared components (top bar, FAB, date navigation, week strip, goal bars, rows, amount field, Undo snackbar). |
| `androidApp` | A thin Android application: `MainActivity`, the manifest, the build's server address (`APP_API_BASE_URL`) and the release build (R8, signing). |

Before building a screen read [`docs/UI-CONVENTIONS.md`](docs/UI-CONVENTIONS.md).

## Build and test

```sh
cd nutri-track-app
./gradlew :shared:jvmTest                              # domain tests, any OS with JDK 17+
./gradlew :shared:verifySqlDelightMigration            # the .sqm migrations against the schema snapshots
./gradlew :composeApp:testAndroidHostTest              # UI tests (formatting, strings, component and screen logic)
                                                       # and the Android database driver (Robolectric)
./gradlew :composeApp:compileCommonMainKotlinMetadata  # the common code uses nothing that exists on the JVM only
./gradlew :androidApp:assembleDebug                    # the Android app; needs the Android SDK
./gradlew :androidApp:assembleDebugAndroidTest         # the instrumented tests compile (they run on a device)
./gradlew :androidApp:installDebug                     # onto a running emulator or device
./gradlew :androidApp:assembleRelease :androidApp:bundleRelease -PAPP_API_BASE_URL=https://…   # see "Release build"
./gradlew :shared:iosSimulatorArm64Test                # macOS with Xcode only
```

The Android build needs the Android SDK (`ANDROID_HOME` or `sdk.dir` in `local.properties`) with its licenses
accepted. It compiles against API 37.2 (required by the current AndroidX libraries); `targetSdk` is 36, `minSdk` 26.
The iOS targets of `shared` and `composeApp` are declared but build on macOS only; there is no iOS app yet.

CI: [`.github/workflows/app-ci.yml`](../.github/workflows/app-ci.yml) runs the first six commands on every pull
request, whatever its base (stacked PRs too), that touches the app, the API contract or the pack schema. It also
builds an unsigned release (APK and app bundle, for a made-up address) and looks into the APK (see "Release build"). One step
prints the number of tests and **fails when a test was skipped** (see "Tests against the server's files").

`composeApp/src/androidHostTest/.../data/AndroidDriverFactoryTest` tests the Android `DriverFactory` of `shared`
with Android's own database helper and a real SQLite on the host JVM (Robolectric, which downloads the Android
classes it runs on first use, about 150 MB): a pack file with a version number above the app's own is read and
not refused as a downgrade, and the app's database answers queries while a long transaction writes. The tests of
`shared` run on the desktop driver and cannot see that code, which is why this test lives in `composeApp`.

### Accessibility tests

`androidApp/src/androidTest/.../accessibility` runs Android's accessibility test framework on the emulator: labels for screen
readers, touch targets of 48 dp, contrast of texts and icons, each in the light and the dark theme and at 200 % font size.

- `AccessibilityTest` shows every function named `…Preview` in `composeApp` and the coach screens. A new screen with a
  preview is checked without any extra code.
- `AccessibilityWalkTest` taps through the running app with two weeks of made-up data (`assets/demo-en.json`). It uses a
  database of its own, so the installed app's data stays as it is.
- `AccessibilityActionsTest` reads the tree TalkBack reads: the actions of a diary and a product row, what is selected,
  and that "Deleted", "Logged" and "Copied" are announced.
- `LeavingTest`: a double tap on Back leaves one screen. Every screen is left with `navController.leave(entry)`
  (`ui/navigation/Leaving.kt`), never with a bare `popBackStack()`.

```sh
./gradlew :androidApp:connectedDebugAndroidTest \
  -Pandroid.testInstrumentationRunnerArguments.package=com.nutritrack.app.accessibility
```

The task removes the app from the device afterwards: use an emulator, never a phone with a diary on it. CI only compiles
these tests, because it has no emulator. A debug build also reports slow work on the main thread in the log (`StrictMode`).

### The server address

The app talks to one host, our server with the app food API (`/api/app/v1`, contract:
[`docs/api/app-food-api.yaml`](../docs/api/app-food-api.yaml)), and to two others only while that one cannot be
reached: GitHub for a pack download, Open Food Facts for a lookup. The addresses are settings of the build, not of
the code:

| Setting | Default | Meaning |
|---|---|---|
| `APP_API_BASE_URL` | Debug: `http://10.0.2.2:8080`, a server on the developer's machine as the emulator sees it. Release: none; the build fails without it and with anything that is not the `https` address of a public host name (no IP address, `localhost`, `.test`, `.local`, no path). | Scheme, host and port of the server. Gradle property (`-PAPP_API_BASE_URL=…` or `~/.gradle/gradle.properties`) or environment variable. |
| `APP_API_KEY` | empty | Only when the server has `APP_API_KEY` set: sent as `X-App-Key`. It ships inside the app, so it is not a secret. |
| `PACK_MIRROR_URL` | `https://github.com/balmasov/nutri-track-bot/releases/download/packs-latest` | The second place pack files are downloaded from, only while our server cannot be reached ("Signed packs and the second download place" below). A release build takes a release folder on `github.com` over HTTPS or an empty value (no second place) and fails with anything else; a debug build takes any address, for a stand-in on the developer's machine. |
| `OFF_DIRECT_URL` | `https://world.openfoodfacts.org` | Where a barcode or a food name is looked up while our server cannot be reached ("Open Food Facts asked by the phone" below). A release build takes this address or an empty value (the app then never asks Open Food Facts) and fails with anything else; a debug build takes any address. |
| `PROJECT_URL` | empty | **A placeholder to fill in:** the public page of the project. It goes into the `User-Agent` of a request to Open Food Facts, `NutriTrack/<version> (Android; +<page>)`, so that they can find who runs the app; without it the header is `NutriTrack/<version> (Android)`. A release build takes an `https` address without `@` (never an email address) or nothing. |

Plain HTTP is allowed in debug builds only: `res/xml/network_security_config.xml` of `androidApp/src/debug` allows it and
trusts certificate authorities the user installed (for a local HTTPS server); the one of `src/main` allows HTTPS with the
system's authorities and nothing else. To try the app against a local server: start the server from the repository root (`docker compose
up`, see the root README), fill it and build the packs with `docker compose run --rm importer --refresh-data`, then
`./gradlew :androidApp:installDebug` on the emulator. For a phone on the same network pass your machine's address
as `APP_API_BASE_URL`.

### Release build

```sh
./gradlew :androidApp:bundleRelease   -PAPP_API_BASE_URL=https://<server>   # the app bundle for Google Play
./gradlew :androidApp:assembleRelease -PAPP_API_BASE_URL=https://<server>   # an APK, to install by hand
python3 tools/check_release.py androidApp/build/outputs/apk/release/androidApp-release.apk --url https://<server>
```

**Version.** `version.properties` is the only place of `versionCode` and `versionName`. Google Play takes every
`versionCode` once, so raise it with each upload; the server compares it with its minimum ("App versions the server
supports").

**R8.** Code and resources are shrunk (`androidApp/proguard-rules.pro`): 10.4 MB instead of 32 MB for the APK. Names are
kept (`-dontobfuscate`): the source is public, and the crash report a user shares can be read without a mapping file. Only
the libsodium bindings and JNA need keep rules, since native code looks them up by name; the other libraries bring theirs.

**What must not be in it.** `tools/check_release.py` reads the finished APK: application id and version, not debuggable, no
plain HTTP, only the system's certificate authorities, no permission and no exported component that is not on its list, no
"Pad texts", preview tools or test code, no debug address, the native libraries of 64-bit phones aligned to 16 KB pages,
and the basic food pack as the file its description names, with nothing else beside it.
CI runs it on the unsigned release, and with `--must-fail` on the debug APK, to prove that it finds these things.
A new permission or exported component, also one of a library, goes on the list in that file with its reason.

**Signing.** The upload key is not in the repository. The build takes it from four settings, as Gradle properties (in
`~/.gradle/gradle.properties`) or environment variables; without all four a release is built unsigned, as in CI.

| Setting | Meaning |
|---|---|
| `NUTRITRACK_UPLOAD_STORE_FILE` | Path of the PKCS12 key store, outside the repository |
| `NUTRITRACK_UPLOAD_STORE_PASSWORD`, `NUTRITRACK_UPLOAD_KEY_PASSWORD` | Its password (the same for both in a PKCS12 store) |
| `NUTRITRACK_UPLOAD_KEY_ALIAS` | `nutritrack-upload` |

Back up the key store **and** its password in a place that is not this computer, for example a password manager. With Play
App Signing Google keeps the key that signs the app for the users, and this one only proves who uploads: a lost upload key
can be reset in the Play Console, but that costs time in which no update can be published. An APK that was installed by hand
is signed with the upload key itself, so without the key it cannot be updated, only removed and installed again.

**Google Play's target API** (checked 2026-12-22,
[target API level requirements](https://developer.android.com/google/play/requirements/target-sdk)): since August 31, 2026
new apps and updates must target Android 16 (API 36). `targetSdk` is 36.

**Rehearsal.** `:androidApp:assembleRehearsal -PAPP_API_BASE_URL=https://<any host>` is the release build for a test
server: the same code after R8, but it takes any `https` address and trusts certificate authorities the user installed.
It is signed with the debug key, is called "NutriTrack R" and has its own application id, so it installs beside the app
and cannot go to the store. `-PREHEARSAL_SAME_ID` keeps the application id, to test an update over a debug build.

### Name and icon

The app is called **NutriTrack** in both languages: the label is a manifest placeholder (`androidApp/build.gradle.kts`), not
a string resource, and is not translated. The icon is a cooking pot whose body is the dial of a kitchen scale, drawn for this
app ([screenshot](docs/screenshots/stage5/09-icon-launcher-themed-notification.png)).

| File | Used for |
|---|---|
| `androidApp/src/main/res/drawable/ic_launcher_foreground.xml` | The drawing, a vector. Also the one-colour layer of themed icons (Android 13): the scale is cut out of the pot. |
| `androidApp/src/main/res/values/colors.xml` | The background, `primary` of the light theme |
| `androidApp/src/main/res/mipmap-anydpi/ic_launcher.xml` | The adaptive icon made of the two; `minSdk` 26 needs no bitmaps |
| `composeApp/src/androidMain/res/drawable/ic_notification.xml` | The status bar and the meal reminders: the same paths at 24 dp |
| `docs/release/graphics/icon-512.png` | The store's icon (512 x 512), drawn from the first two by `python3 tools/store_icon.py` (needs Pillow) |

To replace the icon, change the first two files, copy the paths into the fourth and run the script. Keep the drawing inside
the middle circle of 66 of 108: launchers cut off the rest.

### Long texts (debug builds)

A debug build has More → About → **Pad texts**: every text from the string resources is put in brackets and padded
with filler words to the length a translation can reach (`ui/text/PseudoLength`: 200 % up to 10 characters, down to
130 % above 70; placeholders do not count). It checks layouts for long languages without switching the language, and
a text on the screen without brackets does not come from the resources. Android's `en-XA` pseudolocale does not
reach Compose Multiplatform resources. UI code therefore imports `stringResource`, `getString` and
`pluralStringResource` from `com.nutritrack.app.ui.text`, never from the resource library (`LayoutConventionsTest`
checks it). The setting lives in `PadTexts`, which only `androidApp/src/debug` uses; the release source set passes
null, and R8 then removes the row, its texts and the padding from the build.

### Tests against the server's files

`ApiContractTest` and `PackSchemaDriftTest` (`shared/src/jvmTest/.../contract`) compare the app with the server's
side of the repository: the examples and field names of `docs/api/app-food-api.yaml`, and the tables of
`nutri-track-bot/src/main/resources/packs/pack-schema.sql`. Both files are in this repository, so the tests run
in every build. They are **skipped** only in a checkout without these files (a branch from before the server's
app API was merged); `-Pnutritrack.server.checkout=<path>` points them at another checkout. CI does not accept a
skipped test. `NoOtherHostsTest` fails on any URL, HTTP client or phone-home library in the app's code that is
not on its short list, and on anything written to the system log.

## What is in `shared/`

Everything lives in `commonMain` (no platform code except the SQLite driver factory: `jvmMain`, `androidMain`,
`iosMain`), entry point `NutriCore`:

| Package | From the bot | What it does |
|---|---|---|
| `food.model`, `food.product` | `food/model`, `food/product` | Nutrients (null = unknown), sources and confidence, prep states, GTIN normalization and UPC-E, plausibility, products and label servings |
| `food.search` | `food/search`, `diary/FoodMatchPicker` | Search: user recipes first, then the user's own products (added from a label), generic FDC foods by name and RU/EN alias, state words ("cooked", "варёная") as ranking, qualifiers, near-duplicate collapse, raw+cooked on page one, branded only for a brand word, trigram fallback for typos |
| `food.rawcooked`, `yields` | `food/rawcooked`, `yields` | Raw ↔ cooked conversion: measured (median of last 3) → manual → reference yield; "70 g dry rice → cooked", "мой рис ×2.8" parser; My yields (`MyYieldsService`: each food's factor in use and its source, a typed factor, forget a food's factors, Undo) |
| `diary` | `diary` | Logging with nutrient snapshots, label servings, quick add, undo (5 min), edit amount/meal, soft delete, repeat, copy a day/meal/chosen entries to any date (snapshots kept), move and delete several entries with undo, saved meals (save from chosen entries, log on any date, rename, delete with undo), Recent/Frequent, day totals, profile (language, zone, g/oz, lite mode), input parser ("oatmeal 60g", "+350 p20") |
| `recipe` | `recipe` | Batch recipes in immutable versions (draft → cooking → ready, with the time each state began), cookware tare, raw-equivalent / cooked / fraction portions on any diary day, weight-only recipes, measured yields, weight parser |
| `barcode`, `label` | `food/search/BarcodeLookupService`, `barcode/label` | Barcode lookup: the phone (own products → FDC Branded → stored Open Food Facts products) → our server (online mode) → not found, or, while our server is not there, the offer of the databases and then Open Food Facts (`direct`); add a product from its label with the Atwater check; My products (`MyProductsService`: list, edit in place, soft delete, Undo) |
| `net` | (app only) | The app's one HTTP client (`AppHttp`: our server, and the two marked exceptions; nothing in offline-only mode, nothing when the server needs a newer app), the client of the app food API (`FoodApi`), of the pack mirror (`PackMirrorApi`) and of Open Food Facts (`OpenFoodFactsApi`, `OffJson`), and the supported app versions (`AppStatusStore`, `AppStatusCheck`) |
| `direct` | `food/off` (`OffLiveClient`, `OffProductParser`) | `DirectLookup`: a barcode or a food name looked up in Open Food Facts by the phone itself while our server is not there; `LookupFallback`: what follows a lookup our server could not answer (the offer, Open Food Facts, nothing) |
| `food.source` | (app only) | `FoodDataSource` with `LocalFoodSource` and `RemoteFoodSource`; `FoodSearchCoordinator` merges them per mode; cache-on-use |
| `packs` | (app only) | `PackManager`: the manifest, download with resume, sha256 and schema checks, import, update, delete of the offline packs; the basic pack that comes inside the app (`installBundled`) |
| `lite` | `lite` | Energy-dense rule and the lite-mode offer rule |
| `goals` | (app only) | One daily goal: kcal and macros in grams or percent (the other form derived, "adds up to" kcal); `DaySummary`/`GoalProgress` for the diary bars (neutral over-goal geometry, "at least" when values are missing, lite = kcal + protein) |
| `report` | `report` (`WeeklyAggregator`) | The week: day totals or nothing for an empty day, averages over the days with entries, the kcal goal for the chart line, week start for any first day |
| `app` | (app only) | `AppState` in the database so it survives a restore: onboarded, goal card answered, first-scan notice, food mode (online / offline only), theme, off-phone copy offer; `hasAnyEntry`, `daysWithEntries`, `datesWithEntries` for first-run cards and the week strip |
| `backup` | (app only) | Versioned JSON backup of the whole user database (`exportJson`, `read` → preview, `restore` in one transaction); reference foods it points at travel with it and are matched by `source`/`source_ref` |

Also app-only: the dry/cooked switch remembered per food (`food.rawcooked.WeighPreferences`), and a barcode
`NotFound` carries its reason (not found, server unreachable, offline-only mode). Recipes never drop an unfinished
version silently: `start`/`edit`/`cookAgain` throw `UnfinishedRecipeException` unless called with
`discardUnfinished = true`. Cookware can be renamed and deleted (soft delete; ready versions keep their tare).

**Schema changes are migrations.** The schema version is 8: `sqldelight/migrations/1.sqm` takes a stage 1 database
(version 1, snapshot in `sqldelight/databases/1.db`) to version 2, `2.sqm` adds `recipe_version.cooking_at` (when
"Start cooking" was tapped; snapshot `2.db`), `3.sqm` two Settings columns, `4.sqm` meal reminders, `5.sqm` how a
food logged by dry/raw or cooked weight was weighed (snapshot `5.db`), `6.sqm` the unit of an entry's amount and the
weight of an ml serving (snapshot `6.db`), `7.sqm` where a product of the user's came from (snapshot `7.db`), and `verifySqlDelightMigration` checks that
the result equals a fresh database. A change of a table goes into the `.sq` file **and** a new `<n>.sqm`; when it adds user data, also into
the backup format (`BackupFormat.VERSION`, now 2; backups of format 1 still restore). A new nullable column needs
no new format version: `cooking_at` is in the backup, and a backup without it restores with `null`.
Offline packs carry the app's tables, so a change of `food`, `food_portion`, `branded_serving`, `food_alias`,
`raw_cooked_pair`, `food_barcode`, `brand_word` or `off_product` must be made on the server's
`pack-schema.sql` too (`PackSchemaDriftTest`), and raises `minAppSchemaVersion` of the packs when old apps cannot
read the new form.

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
- **Barcode lookup, the online search, `cacheFood` and the pack functions are `suspend`** (network); the rest is
  synchronous database work, to be called off the main thread.
- No Kotlin `!!` anywhere.

## Food data: our server, offline packs, offline-only mode

A clean install has the basic foods (13 653 USDA foods, "The pack inside the app" below), so search works at the
first start with no network. Everything else comes from our server (the bot's PostgreSQL with USDA FDC and Open
Food Facts, see the root README "App API"), in two ways, and the user chooses in **More → Food databases**:

| Mode (`AppState.foodMode`) | Search and barcodes | Network |
|---|---|---|
| **Online** (default) | The phone first, then our server; while it cannot be reached, Open Food Facts | Our server. While it cannot be reached: GitHub for a pack download, Open Food Facts for a lookup (unless switched off in Privacy) |
| **Offline only** | The phone only | None at all |

**One host, and two exceptions.** `net/AppHttp` is the only place where an HTTP client is created. It sends a
request only to the host of `APP_API_BASE_URL` (anything else fails with `ForeignHostException`, redirects are not
followed) and fails with `OfflineOnlyException` before a connection is opened when the mode is offline-only. The
exceptions are a pack download from the mirror, described under "Signed packs and the second download place", and a
lookup in Open Food Facts while our server is not there, described under "Open Food Facts asked by the phone". Each
is a request that carries a mark of its own, and neither is possible in offline-only mode. Going offline-only
(`NutriCore.setFoodMode`, or `applyFoodMode()` after a restore) also closes the connections that the online mode
left open, so that not even the closing of an idle connection is exchanged later (Android and JVM; not yet on
iOS). Requests carry no user
identifier: `User-Agent: NutriTrack/<version>`, the optional `X-App-Key`, and the search text or barcode. The app
never calls USDA; our server has their data. It calls Open Food Facts only as the last step of a lookup that our
server could not answer because it is not there; otherwise the server does that too. A build without `APP_API_BASE_URL` has no
server at all (`NutriCore.hasServer` is false) and works on the phone's own data.

**Search** (`NutriCore.foodSearch`, a `FoodSearchCoordinator`): the phone's results come first, without waiting
for the server (the user's recipes, then local foods); in online mode the server is asked 250 ms after the last
keystroke and its foods are appended without those already listed (same food id). The phone is searched 200 ms
after the last keystroke, as before this stage: the search of the phone cannot be stopped once it runs, so a
query that is replaced while it waits costs nothing, and fast typing starts one search, not one per key. A newer
query cancels the request to the server. When the server gives no answer the list stays and the state says
`UNREACHABLE`: the screen shows one quiet line, never a dialog.

**Cache-on-use** (`NutriCore.cacheFood(id)`, `data/ServerFoodStore`): a server food the user opens is stored on
the phone with its portions, label serving, aliases, barcodes and raw/cooked pairs before the amount sheet shows it,
so Recent, Frequent, the diary, recipes and the offline mode work without the server afterwards. Server ids are
used as they are (they are below `USER_ID_BASE`). A `food` row is updated or inserted, never replaced, and a row
whose id belongs to another food on this phone is refused. Every barcode answer of the server is stored too; a
barcode the server does not know is not asked again for a day.

- A food that is on the phone already but incomplete (a bare row after a restored backup, a food kept after its
  pack was deleted) can be logged as it is, so the server gets 2 seconds to complete it
  (`RemoteFoodSource.REFRESH_TIMEOUT`); the amount sheet does not wait for a slow connection. A food the server
  cannot complete is asked for once per app start, not on every opening.
- An answer the local tables do not take (a value the app's schema does not allow, say from a newer server) is a
  `ServerDataException`: nothing of it is stored and the sheet says "not loaded". An alias in a language other
  than EN and RU is simply left out.

**`energy_dense` is the app's.** The server marks foods energy-dense from 250 kcal per 100 g, the app from 400
(`EnergyDensity.DEFAULT_KCAL`). The flag is recomputed with the app's threshold whenever a server row is stored
and when a pack is imported; the server's value is never used. All other numbers are stored as they came, and
`null` stays `null`.

### Offline packs

`NutriCore.packs` (`packs/PackManager`) handles the three packs of `GET /packs/manifest`:

| Pack | Contents | "Wi-Fi only" by default |
|---|---|---|
| `generic` | Foundation, SR Legacy and FNDDS foods with portions, RU/EN aliases, raw/cooked pairs, brand words | off |
| `branded` | USDA Branded foods with label servings and barcodes | on |
| `off_us` | Open Food Facts products (ODbL; the attribution of the pack is shown with it) | on |

Install and update are the same steps: read the manifest → download to `files/packs/` (continues a partial file
with an HTTP `Range` request; a download that stops early keeps what it has) → check size and `sha256` → gunzip →
check that the file is this pack and that `minAppSchemaVersion` is not above the app's schema version → import →
delete the files. The import is **one transaction of the app's database**: rows are upserted by id, rows of the
pack's sources that the pack no longer has become `active = 0` (nothing is deleted, the diary and recipes may refer
to them), child rows of the pack's foods are rewritten. Any failure rolls the whole import back and leaves the
previous data as it was. Deleting a pack deletes its foods that nothing refers to and deactivates the rest.

### Signed packs and the second download place

**Every pack list is signed, and the app installs nothing without the signature.** The server's manifest carries
`signed`: the list as a small JSON document (`format`, `generatedAt`, the packs without their addresses) and an
Ed25519 signature over the line `nutritrack-pack-manifest-v1` followed by the exact bytes of that document.
`packs/PackSignature` checks it against the two public keys built into the app (`packs/PackSigningKeys`: the key
in use and the one a rotation would bring) and reads the packs **from the signed bytes**, not from the fields
beside them. A pack file is then accepted only with the SHA-256 of that list. So a host that is taken over, or
anything between it and the phone, can keep a pack back and nothing else; it cannot make one.

| The list | What the app does |
|---|---|
| Signed with a pinned key | Uses it |
| Not signed, signed with another key, or changed after signing | Installs nothing: "This download couldn't be confirmed as coming from NutriTrack" (`PackFailure.NOT_VERIFIED`) |
| Signed, in a `format` this app does not know | "This database needs a newer version of the app" |
| Empty and unsigned (a server before its first pack build) | "The server doesn't have this database yet"; what the phone knew stays |
| Signed, and its pack is older than the one on the phone | Keeps the pack on the phone: an older pack is never installed over a newer one, so a list that was signed once cannot bring old data back |

The private key is a GitHub Actions secret and a setting of the server, never in the repository; the public keys
have one copy in the server's `packs/signing-keys.txt`, and `PackSigningKeysTest` fails when the app pins
anything else. `PackSignatureTest` includes a list the server's own code signed with the real key, so the two
sides (the JDK there, libsodium here) are proven to agree on the bytes. Rotation: `docs/deploy/pack-signing.md`
in the repository root.

**The second place.** `.github/workflows/packs.yml` builds the same packs every week and publishes them, with the
signed list, as assets of the GitHub release `packs-latest`. The app asks our server first, always. Only when the
server **cannot be reached** (no connection to it, a timeout, or a 5xx answer; not "not found", not "too many
requests", not a refused app key) and only for **a download the user started**, `net/PackMirrorApi` fetches
`manifest.signed.json` and `<pack>-<version>.sqlite.gz` from `PACK_MIRROR_URL`. Looking for updates never goes
there. The list and the file always come from the same place: our server and GitHub build their own files, which
can have the same version and different bytes, so the downloaded part carries the start of its checksum in its
name and is never continued with the other place's file.

What makes this safe to allow in `AppHttp`:

- A request reaches another host only when it carries the mark `AppHttp.PACK_MIRROR`, which one class sets
  (`PackMirrorApi`, two requests: the list and a file). A marked request may go to the folder of `PACK_MIRROR_URL`
  (same scheme, host and port, a path inside the folder) and, over HTTPS, to the two hosts GitHub redirects a
  download to (`release-assets.githubusercontent.com`, `objects.githubusercontent.com`). Everything else is still
  a `ForeignHostException`, our own server included. `NoOtherHostsTest.thePackMirrorIsOnlyForPackDownloads` reads
  the sources and fails when the mark, the class or a GitHub host name shows up anywhere else.
- The client still follows no redirect by itself. `PackMirrorApi` follows **one**, and the address it leads to
  passes `AppHttp` like the first.
- The other hosts get `User-Agent: NutriTrack/<version>` and the name of the file. No app key, no cookie, nothing
  about the user. They do see the phone's IP address, as any host does; Privacy says so in one sentence, and the
  request log lists these downloads as "from GitHub".
- Offline-only mode and "update required" refuse these requests like all others.

A build with an empty `PACK_MIRROR_URL` has no second place and behaves as before this change.

**To try it without GitHub**, serve a server's pack folder the way GitHub serves a release (a redirect to a
one-time address, `Range`), build a debug app against it, stop the server and start a download in Food databases:

```sh
python3 tools/pack_mirror.py --packs-dir <APP_PACKS_DIR>            # prints every request with its headers
./gradlew :androidApp:installDebug -PPACK_MIRROR_URL=http://10.0.2.2:8090/packs-latest
```

A local server signs its packs only with `APP_PACKS_SIGNING_KEY` set (root README); with any other key than the
two the app pins, the app refuses the list, which is the point.

### The pack inside the app

The basic pack (`generic`) comes inside the app, in `composeApp/src/commonMain/composeResources/files/packs`:
`generic.pack` is the `.sqlite.gz` file a server published, byte for byte, and `generic.json` is its entry of that
manifest. (Not named `.gz`: the Android build unpacks an asset with that ending and renames it.)
At start `AppCore` hands them to `PackManager.installBundled` (`core/BundledPacks`), which checks the file against
the entry (size, SHA-256) and imports it with the steps of a downloaded pack. No request is made: it works in
offline-only mode and in a build without a server address.

- **Once per version.** `bundled_pack` (schema 15) records the version this phone has dealt with. A new install
  imports the pack; an app update imports its pack only when that is newer (by build time) than the basic pack on
  the phone, so a newer downloaded pack is never replaced by an older one.
- **A deleted pack stays deleted.** After "Delete" in Food databases the pack is not put back at the next start, nor
  by an app update. "Download" on that screen brings it back from the server.
- **Updates are the ordinary ones.** In Food databases the pack shows its version like a downloaded one; when the
  server has a newer version the screen says so and "Update" replaces the pack.
- **A failed import** (no space, for example) leaves the foods as they were, shows on the Food databases screen and
  is tried again at the next start.
- **One numbering for every source of foods.** A food has one id on the phone, and the pack inside the app, the
  packs from our server, the packs from the GitHub release and the answers of the food API must all use it. The
  server numbers an FDC food as 10 000 000 000 + its FDC id for that reason (server PR #77), and the pack in the
  app is built that way. A pack from a database with other numbers is refused whole ("Couldn't save the
  database"), and nothing on the phone changes. This also happens on a phone that already holds foods from such a
  database, for example a test phone that used a development server before 2026-12-24.

The file is 2.2 MB (13 653 foods, 36 673 portions, 1 936 RU/EN names, 46 184 brand words) and the APK grows by that
much: the release APK went from 10.56 MB to 12.75 MB (10 564 540 → 12 754 546 bytes, measured 2026-12-23 with the
same unsigned build before and after). On an emulator the pack is imported 3 seconds after the app's process starts,
while the first-start screen is still open; the banner of "Known limit" below shows meanwhile on a slower phone.
`tools/check_release.py` checks every release APK: the pack is in it, it is the file `generic.json` describes, and
nothing else is in that folder.

To replace the pack with a newer one, from a server's pack folder or from a manifest and a file:

```sh
python3 tools/update_bundled_pack.py --packs-dir <APP_PACKS_DIR>
python3 tools/update_bundled_pack.py --manifest manifest.json --file generic-2026-12-27.1.sqlite.gz
```

The tool refuses a file that does not fit its manifest entry or is larger than 4 MB. `BundledPackFileTest` then
installs the committed file with this version of the app and searches it in English and in Russian, so a pack this
app cannot read fails in CI, not on a phone.

### The offer to download databases

When a lookup fails because our server is not there (no connection to it, a timeout, a 5xx answer; not "not found",
and not a refusal such as 429) and a database that could have answered is not on the phone, the app offers the
databases right there, in search, in the scanner and in a recipe's ingredient picker (`ui/fooddb/PackOfferSheet`):

- **The sheet.** One checkbox per database that is not on the phone, with what it adds and its size, a "Wi-Fi only"
  switch (on), and "Not now" and "Download" as the same button twice. Nothing is ticked beforehand. The size is the
  one of the last pack list the phone saw; a phone that never saw one shows the sizes that came with the app as
  "about 61 MB" (`PackOffers.APPROXIMATE_SIZE`). A pack the last list does not have is not offered.
- **"Download"** queues the chosen databases with `AppCore.packDownloads`, the same WorkManager job, notification
  and banner as on the Food databases screen, so it goes on when the sheet, the screen or the app is left. The sheet
  shows the progress and closes by itself when everything chosen is on the phone; the scanner then looks the same
  barcode up again, and the search list is filled again by itself.
- **Which databases count.** A barcode: Packaged products and More barcodes. A search by name: Basic foods and
  Packaged products (`PackOfferFor`). When these are on the phone, nothing is offered.
- **In search the sheet comes up by itself only when the phone found nothing** for the text, and only after the
  typing has rested for 700 ms. With results on the screen there is only the line.
- **"Not now" is remembered** (`PackOffers`, table `pack_offer`, schema 16, not in the backup): the sheet comes up
  by itself at most once in 14 days and at most 3 times in all, whatever was tapped in it. After that, and under
  every such failed lookup, the line "Download databases to search without internet" opens the same sheet; that is
  never counted.
- **The first scan.** The first barcode lookup while no database with barcodes is on the phone brings the sheet up
  once, also when the server answered. It waits until the product is dealt with: it never covers the amount sheet,
  the label form or the "123" dialog. It counts as one of the three times.
- **Never** in offline-only mode, in a build without a server, or when the server needs a newer app: nothing could
  be downloaded then.

A known limit: Packaged products are found by name only while Basic foods is on the phone too, because the list of
brand names that tells search a brand from a food is part of the basic pack. A phone whose basic pack was deleted
finds packaged products by barcode only. The sheet offers both.

Tests: `PackOffersTest` (the memory), `LookupOrderTest` (the order of a lookup in every combination of databases,
server, mode and earlier offers), `PackOfferMigrationTest`, `PackOfferStateTest`, `ScannerStateTest`.

### Open Food Facts asked by the phone

The whole order of a lookup: **the phone → our server (online mode) → the offer above → Open Food Facts, asked by the
phone itself** (`direct/DirectLookup`, `net/OpenFoodFactsApi`). The last step is taken only while our server is not
there: no connection to it, a timeout, a 5xx answer. "Not found" from our server is an answer and ends the lookup, and
so does a refusal (429). `direct/LookupFallback` decides what follows a lookup our server could not answer; the
scanner, the search and a recipe's ingredient picker all ask it:

| Our server is not there, and … | What follows |
|---|---|
| a database that could answer is not on the phone and the sheet may come up | The sheet. **"Not now"**, or a download that cannot start (it waits for Wi-Fi) → Open Food Facts. **"Download"** and waiting → the same lookup again; if it ends the same way → Open Food Facts. The sheet closed while the download runs → nothing more |
| the sheet has been up lately ("Not now" is remembered), or the databases are on the phone | Open Food Facts at once; the line "Download databases to search without internet" stays where it was |
| the switch in Privacy is off, the app is offline-only, or the build has no `OFF_DIRECT_URL` | "Couldn't reach the server", as before this part |

- **Two requests and nothing else.** A barcode: `GET /api/v2/product/<13 digits>?fields=…`. A name:
  `GET /cgi/search.pl?search_terms=…&search_simple=1&action=process&json=1&page_size=20&fields=…` (their v2 API has no
  search by text). `AppHttp` lets a request reach that host only when it carries the mark `AppHttp.OPEN_FOOD_FACTS`,
  only on these two paths, and without the `X-App-Key` of our server.
- **User-Agent:** `NutriTrack/<version> (Android; +<PROJECT_URL>)`: the app, its version, the platform and the
  project's page. No email address and nothing about the user or the phone. `PROJECT_URL` is empty until the project
  has a public page ("The server address" above).
- **Their limits.** Open Food Facts allows one IP address 15 product reads and 10 searches a minute, counts a phone
  app per user, and asks not to search on every key
  ([API introduction](https://openfoodfacts.github.io/openfoodfacts-server/api/), read 2026-12-23). The app keeps to
  **8 product reads and 5 searches a minute** (`OpenFoodFactsApi.PRODUCTS_PER_MINUTE`, `SEARCHES_PER_MINUTE`), sends
  **one request at a time**, and after a 429 or a 503 asks nothing for a minute. A search goes out when the typing
  has rested for 700 ms (not less than `DirectLookup.TYPING_PAUSE_MS`, 600 ms) or at once with the keyboard's Search
  key, never on each key; a search that is replaced meanwhile is cancelled on the wire. A lookup over the budget is
  not sent, and the screen says "Too many lookups in a minute for Open Food Facts. Try again in a minute."
- **The same mapping as our server's.** `OffJson` follows `OffProductParser` of the server field by field: energy
  from kcal or else from kJ, sodium in mg, the English name first, a package size only in g or ml. A product without
  energy or with values no food can have is not used. The check of the food sheet ("These values look wrong") applies
  as to any Open Food Facts product.
- **A product that is used is on the phone.** A barcode's product is stored at once, so the next scan of it never
  leaves the phone. A search result is stored when it is opened. It is an ordinary `off_product` row (origin `api`),
  so the diary, recipes and the backup treat it like one our server answered with.
- **"Open Food Facts (direct)"** is the source on the food sheet and the title of the group of such results in
  search, below the foods of the phone. The table `off_direct` (schema 17, not in the backup) marks the product; when
  our server or a database later brings the same barcode, that row replaces it and the mark no longer counts.
- **The notice.** The first direct lookup shows one line, not a dialog: "Our server is unavailable, so this lookup
  went directly to Open Food Facts. They see your IP address and what you looked up." Once per install
  (`app_state.direct_notice_shown_at`). In the scanner it is shown with that lookup, as a card and inside the
  product's sheet (the sheet opens by itself and covers the card), and goes with the next product. In search it
  stands above the results until the screen is left.
- **Privacy** has the switch "Look up Open Food Facts directly when our server is down", on by default, with what
  Open Food Facts then sees. It is in the backup; a backup from before it restores it as on. The request log of
  Privacy lists direct lookups like those to our server: "Barcode, to Open Food Facts: 3017620422003".
- **Offline-only mode never makes a direct lookup**: `DirectLookup.allowed()` is false, and `AppHttp` refuses the
  request before a connection is opened.
- **When Open Food Facts can't be reached either**, that is the end of the road. The scanner shows "We couldn't
  reach our server or Open Food Facts." with **Add from label**, **Quick add** and **Try again** ("Try again" is
  the whole lookup again, the phone first). In search the same sentence stands in the place of "Nothing found", with
  Scan a barcode (search has no barcode, so the label form is reached through the scanner), Quick add and Try again.
  A recipe's ingredient picker has no Quick add: an ingredient needs a food.
- **"Not found" from Open Food Facts** is the ordinary "Not found" with Add from label. Our server is not told, and
  the barcode is not remembered as unknown: the server may know it when it is back.

Tests: `OpenFoodFactsApiTest` (the two requests, what they carry, the budget, the minute of silence, one at a
time, cancelling), `OffJsonTest` (the mapping), `AppHttpTest` (the mark, the two paths), `DirectLookupTest`,
`LookupOrderTest` (every combination: databases on the phone or not; server answers, not found, down, broken,
refuses; "Download", "Not now", cannot start, closed; the switch on or off; offline-only; earlier offers),
`DirectLookupMigrationTest`, `OldBackupRestoreTest`, `ScannerStateTest`, `NoOtherHostsTest`.

### Installing a pack: what is kept, and known limits

What is kept and what is not:

- An install that is **stopped** (the user cancels, the system ends the background work, the app is closed) keeps
  what was downloaded, the complete file included: the next run checks it again and imports it without a new
  download. Only the unpacked copy is removed.
- A file that **failed to install** (damaged, not this pack, needs a newer app, does not fit the foods on the
  phone) is deleted.
- Changing "Wi-Fi only" while a download waits or runs queues it again under the new rule: turned on during a
  download on mobile data, the download stops there and waits for Wi-Fi with what it has.

**Known limit: the import holds the database's write transaction until it is done.** For the basic pack that is a
few seconds. A made-up `branded` pack of 450 000 products (26 MB to download, 145 MB unpacked; the real pack's
size was not available for the test) took 23 to 36 seconds to import on the emulator of a desktop computer, and
deleting it took about 40; a phone will need longer. In that time the screens go on reading, because the Android
database is opened with **write-ahead logging** (`DriverFactory.android.kt`; without it every query waited and
the diary stayed blank until the import was done). A write waits: a food logged during the import was saved when
the import had finished, about 15 seconds later. So that such an entry does not look lost, **a banner above every
screen** says "Updating the food database — new entries will appear in a few seconds" for as long as a pack is
imported or removed (`PacksState.changingFoods`, `ui/components/DatabaseBusyBanner`, placed by `NutriAppShell`).
The wait itself follows from "one transaction, all or nothing"; importing into staging tables and swapping them
in would remove it and is not done.
The write-ahead log file keeps the size of the last import or delete (up to the pack's size) until the next
write to the database, then it is cut back to 0.5 MB.

SQLite before 3.32 (Android 8 to 11) takes at most 999 parameters in a statement, the desktop SQLite of the tests
32 766. The JVM test database is therefore opened with the limit of 999 (`support/TestDatabase.jvm.kt`), so a list
that is too long for an old phone fails in the tests too; lists of ids are passed in chunks of 500.

Two deliberate differences from the prompt of this stage:

- **No `ATTACH`.** The pack is opened as a second, read-only database (`DriverFactory.openPack`) and read in pages
  while the rows are written inside the app database's transaction. `ATTACH` cannot run inside a transaction on
  the SQLite of older Android versions, and the Android driver gives no way to attach on the connection that holds
  the transaction. The guarantees are the same: one transaction, all or nothing.
- **A pack never changes what a food is.** If a pack's food id is already used on the phone by a food of another
  source or source reference, that one food of the pack (with its portions, aliases, barcodes and pairs) is left
  out and the rest of the pack is installed; the phone's food stays as it is.

**Foods under old ids.** The server gives a food the same id everywhere (10 000 000 000 + the FDC id for USDA
foods). A phone can hold the same food under another id, from a database that numbered them differently. The same
food means the same `source` and `source_ref`, never the same name. When a pack or a server answer brings such a
food, the app moves the phone's food to the new id by itself, without a question:

- `PackImporter.renumber` runs first, inside the import's transaction: every reference follows the food
  (`FoodIdMover` with `FoodMove.sq`: diary entries, saved meals, recipe ingredients, day templates, the user's
  yields, weigh preferences, serving weights, the user's barcodes, the sync row of a serving weight, the "before"
  of a coach's change, and the reference rows). `FoodIdMoverTest` asks the schema which columns point at a food,
  so a table added later cannot be forgotten. Ingredients of a ready recipe version, which a trigger keeps from
  being updated, are deleted and inserted again with their own ids under `restore_lock`.
- Foods that hold each other's ids move in the order that works; a ring is opened by one food stepping aside to
  an id below zero for a moment.
- A food whose new id is taken by a food that stays keeps its old id, and is not switched off as "dropped by the
  source". The pack still installs.
- A failure anywhere rolls the whole import back, the moves included (`OldFoodIdsTest`).
- `ServerFoodStore.upsert` does the same for one food of a server answer. An answer whose id belongs to another
  food here is still refused, as before.

**Why an install failed.** `PackManager.onThisPhone` names the phone's free space (`PackFailure.NO_SPACE`) only
when that is the reason: the system refused a write as "full" (`ENOSPC`, `SQLITE_FULL`), or the folder for pack
files (`PackFiles.freeBytes`, the file system's own count) had less room than the failed step had still to write,
or less than 16 MiB. Otherwise a file that could not be written or unpacked is `STORAGE`, and foods that could not
be saved in the app's database are `NOT_SAVED` (the import was rolled back). `PackFailureReasonTest` covers each.
"Try again" (and "Download") on Food databases first tries the basic foods that came inside the app, without the
network (`AppCore.startPack` → `PackManager.retryBundled`): when that install was what failed, a download would
only wait for a connection. For the same reason "Try again" is offered in offline-only mode when the phone was the
reason the basic foods did not install.

**Diagnostics notes.** What the app handles by itself and what a failed install really was is written as one line
to `files/crash/notes.txt` (`Diagnostics`, on Android `AndroidCrashLog`): the time, the app version, ids and counts,
the error's class and message. Never a food's name, a query, a barcode or anything else the user ate, typed or
scanned. The file stays below about 64 KB, is on the phone only (not in Auto Backup, sent nowhere) and is not shown
by itself; its newest 8 KB are added to the next crash report, which the user reads before sharing it. A note about
a full phone is written after the files of the failed install are deleted, and a line that still cannot be written
waits in memory for the next one.

On Android the installs run in WorkManager (`composeApp/androidMain/.../packs/PackDownloadWorker`): the work needs
a network (an unmetered one with "Wi-Fi only"), survives leaving the screen and the app, and is retried with a
growing pause when the server cannot be reached. There is no foreground service and no notification: the system may
stop a long download after about ten minutes, and the next run continues the file where it stopped. Pack files are
not part of Android's Auto Backup (only `files/autobackup/` is). On other platforms `InAppPackDownloads` runs the
install in the app's scope; **the iOS unpacking of a pack (`gunzip`) is not written yet** and throws, so packs
cannot be installed on iOS, and the iOS code of this stage has not been compiled (it needs macOS).

### Privacy

- Online mode sends to our server what the user types into the food search, the barcodes they look up, and the
  names of the packs they download. Nothing identifies the user or the phone; the server does not log query text
  (root README "App API").
- While our server cannot be reached, a pack the user downloads comes from GitHub: GitHub's hosts then see the
  phone's IP address, `User-Agent: NutriTrack/<version>` and the name of the pack file, and nothing else ("Signed
  packs and the second download place").
- While our server cannot be reached, a barcode or a food name the user looks up goes to Open Food Facts, unless
  the switch in Privacy is off: Open Food Facts then sees the phone's IP address, `User-Agent: NutriTrack/<version>
  (Android; +<project page>)` and that barcode or text, and nothing else. The first time the app says so in one line
  ("Open Food Facts asked by the phone").
- With the first food request after a start, and then at most every 6 hours, the app asks which app versions the
  server supports (`GET /status`). That request carries nothing, not even the app's version.
- Offline-only mode makes no network request of any kind. `OfflineOnlyModeTest` and `AppHttpTest` hold this for the
  domain, `PlatformHttpTest` for the open connections of the real engine; the app has no other network code
  (`NoOtherHostsTest`).
- The diary, recipes, goals and backups never leave the phone through this code.

`docs/ux/UX-FOUNDATION.md` was written before this stage. Its barcode and privacy parts were brought up to date in
S2-04 (the server lookup, offline-only mode instead of a Privacy switch); where anything else differs, this section is
the current behaviour.

### Manual check (emulator, 2026-12-12)

Pixel 7, API 35, against a local server filled by `--refresh-data` with the real SR Legacy, FNDDS and Foundation
releases (13 653 basic foods, a 1.3 MB pack) and the server's small test sets for Branded and Open Food Facts.
Screenshots: [`docs/screenshots/stage2`](docs/screenshots/stage2).

1. A stage 1 install was updated in place: the database went from schema 1 to 2, the mode became `online`.
2. Clean install: the line under the search; "chicken breast" and «гречка» find USDA foods from the server
   ("Online" on each row); a server food opens (one `GET /foods/{id}`) and logs.
3. Airplane mode: the logged food is in Recent and in search, with the quiet "Offline" line.
4. More → Food databases: `generic` downloads (WorkManager), imports and shows its version date; the pack files
   are gone from `files/packs` afterwards; `energy_dense` is set from 400 kcal only.
5. Offline only: search (EN and RU), the amount sheet and logging work, also in airplane mode. From the switch
   on, the app's traffic counters (`dumpsys netstats`, the app's uid) stayed exactly the same over 4.5 minutes of
   use, and the server's access log got no line.
6. A second refresh on the server published newer `generic` and `branded` packs: "Check for updates" → "Update
   available" → Update; a product that the new pack no longer has stayed on the phone as inactive.
7. Delete `generic`: the three foods in the diary stayed (inactive), everything else of it was removed; choosing
   Offline only then asks to download the basic foods first.
8. Russian UI (plural forms, dates, sizes).
9. A large pack (a made-up `branded` pack of 450 000 products, published in the test server's folder): installed,
   updated twice and deleted. While it was imported the diary stayed readable, and a food logged in that time was
   saved when the import ended. After the delete the database file went from 176 MB back to 6 MB.
10. An interrupted download, with the emulator's network marked as metered and the download slowed to 1 MB/s:
    started with "Wi-Fi only" off, the switch was turned on at 18 % → the download stopped there, the row said
    "Waiting for Wi-Fi" and stayed so; with the network unmetered again the download went on from where it was
    (one request with `Range: bytes=5795561-`) and the pack was installed.
11. The app was stopped by force while the pack was being imported: the system started the work again, which
    read the manifest, did not download the file a second time, imported it and left `files/packs` empty.

12. A pack whose file carries a version number above the app's own (`PRAGMA user_version = 5`, 450 000 made-up
    products) was downloaded and installed: Android's helper did not refuse it as a downgrade.
13. The banner "Updating the food database — new entries will appear in a few seconds" was on the Food databases
    screen, the diary and Add food while that pack was imported, and went when the import ended. A food logged
    under the banner was in the diary afterwards (396 → 492 kcal). In Russian the banner was seen while the pack
    was deleted.

Not checked by hand: barcode lookups (the scanner screen does not exist yet; the lookup order has unit tests), a
real phone (speed of a large import, a real mobile network), Android 8 to 11 (the limit of 999 parameters is held
by the tests only), and the real `branded` and `off_us` packs (the test server had small test sets and the made-up
pack).

## Recipes with pot weight

UX foundation 3.5, 3.3 (the recipe variant of the amount sheet) and 5.2 (empty states). The domain is
`shared/recipe` (`RecipeService`, `RecipeMath`); the screens are in `composeApp/.../ui/recipes` and are opened by
`recipesGraph` (`RecipesNavigation.kt`).

| Screen | File | What it does |
|---|---|---|
| Recipes tab | `RecipesScreen` | Tabs Recipes, Saved meals, My products, Cookware, My yields (Saved meals is described under "Copy and saved meals", My products and My yields under "My products and My yields"). The unfinished version is on top: "cooking since 14:20" with Enter weight, or a draft with Continue. A row has kcal per 100 g cooked, the date of the latest cooking, Log portion and Cook again |
| Step 1, ingredients | `RecipeBuilderScreen` | Add ingredient (Add food as a picker), the amount in g or oz, raw ⇄ cooked for a food that has a pair, remove with Undo, the running raw total and kcal, Start cooking. The same screen changes the amounts while the recipe cooks |
| Step 2, pot | `PotScreen` | A saved pot or "No pot (I'll enter the food weight)", add a pot in place. "Later, it's still cooking" leaves the builder |
| Step 3, cooked weight | `CookedWeightScreen` | The scale reading, "− Big red pot 1,240 g = Food 2,340 g" (one sentence for a screen reader), the error when the reading is not above the empty pot, Save recipe |
| Result | `RecipeResultScreen` | "2,340 g cooked from 1,640 g raw (×1.43)", the values per 100 g, the cooking factor saved by a single-ingredient recipe; for a weight-only recipe the yield and that it cannot be logged |
| Recipe | `RecipeDetailScreen` | The latest ingredients, the versions newest first, Log portion, Cook again, Edit (a new version), Archive |
| Portion | `RecipePortionSheet` | Cooked weight, a part of the pot (½, ⅓, ¼ or typed: "1/5", "0.2") or the weight "as raw"; meal, date, Undo |
| Cookware | `CookwareTab` | The pots: add, rename, change the empty weight, delete |

How the parts work together:

- **One unfinished version at a time.** `RecipeStarter` begins a new recipe, a Cook again or an Edit. When the domain
  refuses (`UnfinishedRecipeException`) it asks "Borscht is still waiting for its cooked weight. Finish it, or
  discard it?" and does what the user chooses; nothing is dropped silently.
- **Step 3 can come hours later.** Start cooking stores the time in `recipe_version.cooking_at`, and the version
  waits in the database. The card on top of the Recipes list and `CookingBanner` on the Diary
  (`diaryGraph(onEnterCookedWeight = …)`) open step 3; closing the app in between changes nothing.
- **A ready version never changes.** Cook again copies the latest ingredients and the pot into a new version that is
  cooking at once; Edit makes a draft from them. Diary entries keep the version they were logged from.
- **Ingredient search is Add food.** `IngredientPickerScreen(IngredientPicker { foodId, grams -> … })` in
  `ui/addfood` is the screen of `AddFoodScreen` with another purpose: the same Recent, Frequent and search, online
  and offline, and a food from the server is stored on the phone when it is opened. Recipes, scanned products and
  quick add are not offered, and the amount sheet says "Add".
- **The user's recipe in Add food** (a search result or a Recent row) opens `RecipePortionSheet` for its latest
  cooking, not the plain amount sheet.
- **Weights** are typed in g or oz on every field (`WeightInput`, two unit chips) and stored in grams. Changing the
  unit shows the same weight and keeps it exact (`WeightFieldState`): 300 g shown as 10.58 oz is still 300 g.
- **Numbers** come from `RecipeMath` and the stored versions. A value that is not known stays `null`: the running
  total says "at least", a missing value is "–".

The logic of the screens is in plain classes with tests in `composeApp/src/commonTest/.../ui/recipes`:
`BuilderStep` and `RecipeBuilderState` (steps, running totals, where the raw ⇄ cooked switch is shown),
`CookedWeightForm` (the pot subtraction and its error), `PortionForm` (the three ways to say a portion),
`RecipesState`, `CookwareForm`, `WeightFieldState`.

Differences from the prompt of this stage:

- **The pot is chosen after Start cooking**, not before: ingredients → Start cooking → pot → leave or go on to the
  weight. This way "Enter weight" on the banner opens step 3 directly, with "Change the pot" on it.
- **A schema change** (`cooking_at`), because "cooking since 14:20" needs the time of Start cooking and the
  version only had the time it was created.
- **The error about the empty pot appears when Save is asked for**, not while typing: "358" on the way to "3,580"
  is not a mistake.
- Not in this stage: the scanner in the ingredient search, the contents of Saved meals, My products and My yields
  (all three built in stage 3), renaming a recipe, taking a recipe out of the archive.

### Manual check (emulator, 2026-12-12)

Pixel 7, API 35, against a local server with the real SR Legacy release (7 793 foods). Screenshots 31 to 53 in
[`docs/screenshots/stage2`](docs/screenshots/stage2).

1. The install of the previous stage was updated in place: the database went from schema 2 to 3 and opened with
   its data.
2. Cookware: "Big red pot", 1,240 g. A second pot was added from inside the builder, renamed, shown in ounces
   (31.39 oz, still 890 g afterwards) and deleted.
3. "Buckwheat with chicken": 300 g dry buckwheat, 600 g raw chicken breast and 900 g water, found through the
   server in the picker → "Raw total 900 g · 1,758 kcal", the water "not in the raw weight". Dry ⇄ cooked was
   switched and switched back. Start cooking → the pot → "Later, it's still cooking".
4. The card on the Recipes list and the banner on the Diary said "cooking since 8:37 PM", also after the app was
   stopped and started again. Enter weight on the Diary banner: 900 g → "That is less than the empty pot
   (1,240 g). Check the scale or the pot."; 3,040 g → "− Big red pot 1,240 g = Food 1,800 g" → Save → "1,800 g
   cooked from 900 g raw (×2)", 98 kcal per 100 g.
5. Log a portion: 250 g → 244 kcal; ¼ of the pot → 450 g; "1/5" → 360 g; 90 g as raw → 180 g cooked. 250 g was
   logged to Dinner and is in the Diary with 244 kcal.
6. Cook again went straight to "cooking" with the same ingredients and pot. New recipe in that state asked
   "Buckwheat with chicken is still waiting for its cooked weight. Finish it, or discard it?"; Finish → 2,990 g
   → version 2 (1,750 g, 100 kcal per 100 g).
7. Edit with 700 g chicken → version 3 (1,910 g cooked from 1,000 g raw). The Diary entry of version 1 stayed
   250 g · 244 kcal. In Add food the search "buckwheat" lists the recipe first; tapping it opens the portion sheet
   of version 3 (250 g → 246 kcal), logged to Snack.
8. A weight-only recipe: 400 g raw, no pot, 920 g → "×2.3" and "this recipe can't be logged"; its row has no Log
   portion. It was archived and left the list.
9. A single-ingredient recipe: 200 g raw rice → 540 g → "Saved your cooking factor for Rice, white, long-grain,
   regular, raw, enriched: ×2.7."
10. A draft that was left shows as "draft" with Continue; Discard removes it after a question.
11. Airplane mode: the picker finds the foods that are already on the phone, under "Offline — showing foods on
    this phone".
12. Russian UI, and Russian at 200 % font size: the list, the ingredients, the cooked weight, the portion sheet.

Two defects were found by this check and fixed: g → oz → g turned 300 g into 299.9 g (the rounded ounces were read
back), and at 200 % font the list row broke a Russian word in the middle (kcal and date now share one line under
the name, as in the UX drawing).

Not checked by hand: TalkBack by ear (the spoken texts were read from the accessibility tree), a real phone, iOS
(the iOS code cannot be compiled here).

## Barcode scanner and Add from label

UX foundation 3.4 (scanner and label), 3.3 (amount sheet) and 5.3 (privacy wording). The domain is `shared/barcode`
(`ScanLookup`, `TypedBarcode`, `BarcodeText`, `BarcodeLookupService`, `UserProductService`) and `shared/label`
(`LabelLayout`, `LabelInputs`); the screens are in `composeApp/.../ui/scanner`.

**Where the scanner opens:** the scan action in the Diary top bar and in Add food, "Scan a barcode" under Nothing
found, the first-log card on an empty Diary, and the scan action of a recipe's ingredient picker (`IngredientPickerScreen`).

| Part | File | What it does |
|---|---|---|
| Camera | `ScannerPlatform.kt` (+ `.android.kt`, `.ios.kt`) | CameraX preview and frame analysis, decoded by zxing-cpp (EAN-13, EAN-8, UPC-A, UPC-E); torch; the camera permission with its three states. iOS reports no camera, so only typing is offered there |
| Scanner | `ScannerScreen`, `ScannerState` | One line of explanation before the system dialog; "Camera is off for this app" with Open settings and Type the barcode; a code counts when it is read twice in a row (`StableRead`); "123" types it; the result sheet, Not found, Unreachable, the final state when Open Food Facts gave no answer either (Add from label, Quick add, Try again), Offline only, Implausible ("These values look wrong": Enter from label / Use anyway; `ImplausibleValues`: physical limits, plus the Atwater check for Open Food Facts data) |
| Label | `AddFromLabelScreen`, `LabelFormState` | Name, serving as printed, values per serving (EN default) or per 100 g (RU default), the four values in the order of the label (US: calories, fat, carbs, protein; RU: белки, жиры, углеводы, ккал), the Atwater warning (never a block), Save and log |
| Amount sheet | `ui/addfood/AmountSheet.kt` | g, oz, the label serving and the package when known, then USDA household portions of a generic food ("1 cup = 158 g", `HouseholdPortions`; stored as grams); "1 serving = 3/4 cup (28g) · 28 g"; "These values look wrong" for implausible data, with Enter from label in Add food; live values; meal and date; Log ("Logged · Undo", the scanner stays open) |

How the parts work together:

- **Lookup order:** the phone (the user's own products, then FDC Branded, then stored Open Food Facts products), then
  our server, then not found. The user's own product comes first so that a product entered from its label (also
  over values that looked wrong) is what the next scan finds, without the network.
- **The first-scan notice** ("To find this product, the app sends the barcode number to the NutriTrack server.
  Nothing else is sent.") is shown inline once, right before the first request that leaves the phone. A product found
  on the phone, and every scan in offline-only mode, never shows it. It informs; it does not ask.
- **Typed codes** take 8, 12 or 13 digits (spaces and dashes are dropped) and a correct check digit; 8 digits are
  tried as EAN-8, then as UPC-E. A wrong digit is caught before any lookup.
- **A label product is saved on the phone only** (`food` with source `user`, its barcode in `food_barcode_user`). A
  label with no serving printed (common on Russian labels) is saved per 100 g with no serving, so the sheet offers
  only g and oz.
- **In a recipe** an Open Food Facts product is not a food the recipe can hold, so the scanner says so and offers Add
  from label prefilled with its name and values. "Save and add" adds it to the recipe.
- **Amounts** use `ui/components/UnitAmountState` (moved from the recipes' `WeightFieldState`, which is now an alias of
  it): changing the unit shows the same amount and keeps it exact. This fixed the stage 1 amount sheet, where
  g → oz → g turned 300 g into 299.9 g.

**Why zxing-cpp and not ML Kit:** ML Kit's bundled barcode model uploads usage logs to Google
(firebaselogging.googleapis.com) and has no switch to turn that off, and the app may talk to no host but our server.
zxing-cpp (`io.github.zxing-cpp:android`, Apache-2.0) decodes on the phone and pulls in only CameraX and the Kotlin
library. Its manifest asks for no permission; the release runtime classpath has no Firebase, Play services, ML Kit or
data-transport artifact (checked with `:androidApp:dependencies`), and `NoOtherHostsTest` fails if Firebase, Play
services or ML Kit appears in the sources or build files.

**Decoder test** (`androidApp/src/androidTest/.../DecoderRobustnessTest`, needs a device or emulator; CI only compiles
it): generated UPC-A, EAN-13, EAN-8 and UPC-E pictures, turned, blurred, faint, under glare, skewed, curved and
small in a 1280×720 frame, fed to `RetailBarcodeDecoder` (the camera's exact settings). Everything a phone meets every
day is read, down to 15 % of the frame width; not read: tilts of 45°, blur wider than half a bar, bars barely darker
than the paper (195 on 215). It led to the 1280×720 analysis frames and the downscaled retry. Run it with
`./gradlew :androidApp:assembleDebug :androidApp:assembleDebugAndroidTest`, install both APKs, then
`adb shell am instrument -w com.nutritrack.app.test/androidx.test.runner.AndroidJUnitRunner`; the table is in logcat
under `DecoderRobustness`.

The logic of the screens is in plain classes with tests in `composeApp/src/commonTest/.../ui/scanner` (`ScannerState`,
`StableRead`, `LabelFormState`) and `.../ui/addfood/AmountUnitTest`; the domain tests are `ScanLookupTest`,
`LabelLayoutTest` and `BarcodeLookupServiceTest` in `shared`.

Differences from the prompt of this stage:

- **The user's own product is looked up before FDC Branded** on the phone (the prompt says phone → server, and the
  shared code had FDC first). Otherwise "Enter from label" over wrong FDC values would never be found again.
- **Save and log opens the amount sheet** for the new product rather than logging a fixed amount, so the amount, meal
  and date are chosen as for any product.
- **The Atwater example of the UX text** (104 kcal computed, 120 on the label) passes the existing check
  (within max(15 %, 20 kcal)), so it shows no warning; the thresholds were not changed.
- Two more scan entries than the prompt lists: the Diary top bar and the first-log card.

### Manual check (emulator, 2026-12-13)

Pixel 7, API 35, against a local server with the real FDC Branded release (432 856 products) and its live Open Food
Facts lookup. The emulator has no camera to scan with, so codes were typed. Screenshots 54 to 66 in
[`docs/screenshots/stage2`](docs/screenshots/stage2).

1. Diary top bar → the scanner: the explanation, Turn on the camera, refused twice → "Camera is off for this app"
   with Type the barcode and Open settings.
2. Typed 0 12345 67890 6 → "it looks like one digit is wrong"; 0 12345 67890 5 with the server stopped → the
   one-time notice and "Couldn't reach the server". Add from label: the Russian order (белки, жиры, углеводы, ккал),
   per 100 g; 10 / 15 / 60 / 600 → "these numbers come to 415 kcal, the label says 600", Save and log still works.
3. With the server: 0 16000 13725 7 (FDC Branded) → the sheet with "1 serving = 3/4 cup (28g) · 28 g", 110 kcal;
   300 g → 10.58 oz → 300 g, 1 179 kcal throughout; Log → "Logged: …" with Undo, the scanner stays open.
4. 0 12345 67890 5 again → the label product, found with no request to the server (its access log unchanged).
5. 4 006381 333931 → an Open Food Facts product through the server; 0 99999 99999 0 → "We couldn't find
   0 99999 99999 0." → Add from label without a serving → the sheet offers only g and oz, 100 g.
6. Offline-only mode: an unknown code → "The app is offline only…", no notice, no request to the server; the
   Branded product and the label product logged before are found on the phone.
7. A recipe's ingredient picker → scan → the Open Food Facts product: "can't be an ingredient", Add from label
   prefilled with its name and values → Save and add → in the recipe with 100 g.
8. English at 200 % font size: Nothing found with "Scan a barcode", the scanner, the label form (calories, fat,
   carbs, protein; per serving).

Four defects were found by this check and fixed: a code typed without the camera showed its result over a black
camera area; the system Back key on the label form closed the scanner; a label without a serving got a made-up
"1 serving = 100 g"; and "1 serving = 30 g · 30 g" repeated the weight.

Not checked yet: scanning with a real camera, the torch, airplane mode and a real phone (see
`docs/OVERNIGHT-NOTES.md` for the script); TalkBack by ear; iOS.

## Tablets

UX foundation 2.1 and 2.2. The tabs are a navigation bar on a phone and a rail where the window is not compact
(`NavigationSuiteScaffold` in `NutriAppShell`). From 840 dp wide (Material's expanded width: a tablet in landscape)
the Diary shows the day and Add food side by side (`ui/diary/DiaryPanes.kt`). A meal's "+", the FAB and the first-log
card open that meal in the right pane, which logs to the day on the left. Done starts it afresh at the meal for the
time of day. Each pane shows its own snackbars. Narrower windows open Add food as a screen of its own, and the
pane's state survives a resize or a rotation. Checked on the emulator with `adb shell wm size 2560x1600` and
`wm density 320` (no tablet AVD); not checked on a real tablet.

## Copy and saved meals

UX foundation 8.3 "Copy and repeat" (U8, U9). Everything here can be undone from the snackbar.

| Where | What |
|---|---|
| Meal header ⋮ | Copy from yesterday (the day before the one shown, into the same meal), Copy to… (a day and a meal), Save as meal |
| Diary top bar ⋮ (day menu) | Select (multi-select, nothing selected yet), Copy day from… (a calendar; every meal into the same meal of the day shown), Go to date |
| Long-press a row, its TalkBack action "Select", or "Select" in the day menu | Multi-select: a tap selects, the top bar shows "N selected" with Delete (one Undo for all) and a menu: Copy to…, Move to…, Save as meal, Save as template; Back or ✕ ends it. Copy and Move ask for a day and "Same meals" or one meal |
| Add food → Recipes | The recipes that can be logged (not weight-only ones), with kcal per 100 g cooked and the day of the latest cooking; a tap opens the portion sheet (U12). Not while picking an ingredient |
| Add food → Meals | Each saved meal with its items and what it adds up to now; "+" logs it into the meal chosen at the top, in one tap (U9) |
| Recipes → Saved meals | The list: "+" asks for the day and the meal (today and the meal for the time of day preset), ⋮ → Rename, Delete |

Rules (in `DiaryService`):

- A copy keeps the nutrient snapshot of the entry it copies, as the bot's diary does: yesterday's 420 kcal stay
  420 kcal even if the food changed since. A **saved meal** is logged like a repeat: with the current values of its
  foods and the latest cooking of its recipes.
- Copy, a logged saved meal and Save as meal are one batch each, so one Undo takes all of it back (copy and log
  within the usual 5 minutes). Move and Delete of several entries return the entries as they were; Undo puts back
  their day, meal, amount and snapshot.
- Save as meal keeps only foods, products and recipes with an amount. A quick add has no food to log again; when
  nothing is left the app says so and saves nothing.
- Deleting a saved meal keeps the diary entries logged from it. Undo brings the saved meal back with the same id,
  so those entries point at it again.
- No schema change: new queries only (`updatePlace`, `renameSavedMeal`, `restoreSavedMeal`, …), so backups and
  the migration stay as they are.

The Recipes tab of Add food that UX foundation 3.2 lists is not built yet (the user's recipes are found by search).

### Manual check (emulator, 2026-12-13)

Pixel 7 emulator, API 35, Russian; then English at 200 % font size. Screenshots are in
[`docs/screenshots/stage3`](docs/screenshots/stage3).

1. Breakfast ⋮ → Copy from yesterday with an empty breakfast yesterday → "Yesterday: nothing in Breakfast", nothing
   changes. Day menu → Copy day from… → the 12th → "Copied: 2 · Today", the day total grows by 490 kcal.
2. Long-press a dinner row, tap a second → "Selected: 2", meal menus and Add buttons step aside; Save as meal →
   the name field is selected, typing replaces it → the meal is in Recipes → Saved meals with "2 items" and kcal.
3. Rename (Undo restores the old name), "+" → day and meal → logged to Snack, Delete → the empty state with Undo →
   the meal is back.
4. Add food → Meals → "+" → "Logged: …", Done (1).
5. Select a row → Move → Dinner today; select → Copy → calendar → the 12th → "Copied: 1 · Yesterday" → Undo →
   yesterday is back to 490 kcal.
6. English at 200 %: the meal menu, the selection bar ("1 selected" wraps, actions stay), the copy dialog, the Meals
   tab and the Saved meals list.

Two defects were found by this check and fixed: the name field kept its suggestion when typing (now selected on
open), and the meal menus stayed during multi-select.

## Weekly report

UX foundation 3.7, 8.3 "Report" (U17). The Report tab shows one week:

- **Kcal bars** with a dashed line at the kcal goal. An empty day is a dot, never a zero bar; days after today
  show nothing. The bars have one colour: over the goal is not "bad" (no verdicts, UX foundation 7).
- **Average on logged days**: kcal, protein, fat and carbs (lite mode: kcal and protein), over the days with
  entries only. If some logged entries lack a value, a note says the real averages are higher.
- **Days with entries: N of 7**, a count, not a streak.
- **Days**: the seven days as rows with their kcal or "No entries". This is the chart's text equivalent; each
  bar also speaks "Saturday, December 12: 490 kilocalories".
- A bar or a day row opens that day in the Diary tab. ‹ › move between weeks; › stops at the current week.
  No body-weight chart.

**Week start** comes from the phone, not from the app language: the Android 14+ regional preference "First day
of week" (the `-u-fw-` extension of the system locale, read through `LocaleManager.systemLocales` so a per-app
language does not hide it), otherwise the custom of the region (ICU: Sunday in the US, Monday in Russia); iOS
uses `NSCalendar`. The Diary's week strip follows the same rule. A changed preference is picked up when the app
restarts.

Domain: `WeeklyReportService.week(start)` in `shared/report`; tests in `WeeklyReportTest`.

### Manual check (emulator, 2026-12-13)

Pixel 7 emulator, API 35, Russian app language, system locale en-US. Screenshots 16–19 in
[`docs/screenshots/stage3`](docs/screenshots/stage3).

1. Report → the current week starts on Sunday (en-US region), although the app is in Russian. Previous week:
   one bar (Saturday, 490 kcal), six dots, average 490 kcal, "Дней с записями: 1 из 7".
2. Settings → Regional preferences → First day of week → Wednesday; after a restart the week starts on
   Wednesday. Back to "Use default".
3. With a 2,000 kcal goal: the dashed line and "Цель 2 000 ккал".
4. Tapping Saturday's bar opens the Diary on Saturday ("Вчера", 490 kcal).
5. English at 200 %: the range, the bars, the averages and the day list. Found and fixed: the weekday names
   under the bars broke in the middle ("Mo/n"); their font scale is now capped at 1.3× like the navigation labels.
6. Found and fixed: the week first started on Monday on an en-US phone because `Resources.getSystem()` already
   carried the per-app language; `LocaleManager.systemLocales` gives the real one.

## My products and My yields

UX foundation 8.3 "Recipes and my data". Two tabs of Recipes that said "Coming in a later version" until now.

**My products** lists the products added from a label after a scan, newest first: name, kcal per 100 g, the
label serving and the barcode as printed on the pack.

- **Edit** (tap the row, or ⋮ → Edit) opens the label form with the product's values. A product with a label serving
  opens per serving with the values as typed, so nothing is rounded through per-100 values. The values check warns
  as when the product was added and never blocks. Saving shows "Updated: …" with Undo.
- **Edit changes the product in place**, not as a new version. Diary entries keep their own nutrient snapshots and
  cooked recipe versions keep their totals, so no logged day changes. What changes is the next log, a repeat, a
  saved meal and a recipe still being built. A new row per edit would leave old rows that search, scans and
  Recent must hide.
- **Delete** (⋮ → Delete) is soft: the product leaves search, scans and this list, and the diary keeps its entries.
  Undo brings it back.

**My yields** lists every food with a cooking factor of the user's (cooked weight ÷ raw weight), latest change
first. Each row shows the factor in use and where it comes from:

- "Measured when cooked · Dec 12 · cooks counted: 2": the median of the latest three one-ingredient cooks.
- "Typed by you · Dec 2": a factor the user typed.
- **Edit** types a factor, from 0.2 to 5. Measured cooks still come first, as everywhere in the app. A row whose
  typed factor is not used says so: "Your typed ×2.9 is used only when there are no cooks."
- **Delete** forgets all of the food's factors (the app then uses the reference yield, or asks to weigh once).
  Undo puts the same rows back.

Domain: `MyProductsService` (`shared/barcode`), `MyYieldsService` (`shared/food/rawcooked`); tests in
`MyProductsServiceTest`, `MyYieldsServiceTest` and `LabelFormStateTest`.

### Manual check (emulator, 2026-12-13)

Pixel 7 emulator, API 35. Screenshots 20–30 in [`docs/screenshots/stage3`](docs/screenshots/stage3).

1. Recipes → My products (Russian): three products with kcal per 100 g, serving and barcode.
2. Granola test → the form opens per serving with the typed values and the values-check warning; 600 → 415 kcal
   → Save → "Изменено: Granola test" with Undo; Undo restored 600 kcal, a second edit kept 415.
3. Tvorog 5 → ⋮ → Delete → "Удалено: Tvorog 5"; the row is hidden (`active = 0` in the database); Undo brought it back.
4. My yields: rice ×2.7, "Измерено при готовке · 12 дек. · учтено готовок: 1". Edit → 2.9 → the row keeps ×2.7
   and says the typed ×2.9 is used only without cooks. 40 → the range error, Save off.
5. ⋮ → Delete → the empty state, Undo → the row is back.
6. English at 200 %: both lists, the edit form and the factor dialog. Found and fixed: the barcode wrapped in the
   middle of the code; its groups are now joined with no-break spaces.

## Settings

UX foundation 3.12. More → Settings; the More row shows the language and the units ("English · grams").

- **Language:** System default, English, Русский. It is the Android per-app language (the same as system
  Settings → Apps → NutriTrack → Language; AppCompat stores it on Android 8–12). System default clears it, and the
  row then reads "System default (English)". The profile keeps the choice too (`profiles.setLanguage`, null for
  the system).
- **Units:** grams or ounces.
- **Calories in the day's summary:** what was eaten ("1,450 of 2,000 kcal", the default) or what is left ("550 kcal
  left", "140 kcal over", or "up to 550 kcal left" when some entries have no calories). Either way the other number
  follows in smaller text, and TalkBack reads both.
- **Theme:** as in the system, light or dark. The theme was stored before but never applied; `NutriApp` now
  reads it from `AppCore.appearance`, and the status and navigation bar icons follow the app's theme.
- **Wallpaper colours:** dynamic colour, off by default, shown only on Android 12 and later.
- **Diary time zone:** as on the phone (the default: diary days follow the phone when you travel) or a chosen
  zone, found by typing part of its name ("mosc", "new york").

Lite mode is not in Settings yet: the app has no lite-mode screens to switch to.

Storage: `app_state.dynamic_color` and `app_state.kcal_display` (migration `3.sqm`, schema snapshot `3.db`). A
backup carries both as optional fields, so older backups restore the defaults. Tests: `AppStateRepositoryTest`,
`BackupServiceTest`, `DiaryServiceTest` (zone), `AppLanguageTest` (System default on API 26, 31 and 34),
`ZoneSearchTest`.

### Manual check (emulator, 2026-12-13)

Pixel 7 emulator, API 35. Screenshots 31–41 in [`docs/screenshots/stage3`](docs/screenshots/stage3).

1. More → "Настройки · Русский · граммы" → Settings shows the current values.
2. Calories → Left: today (over the goal) reads "Сверх цели 3 422 ккал", then "5 422 из 2 000 ккал"; yesterday
   reads "Осталось 1 510 ккал".
3. Theme → Dark, Wallpaper colours on: the whole app turns dark with the wallpaper's blue. Found and fixed: the
   status bar icons stayed dark on the dark bar, because edge-to-edge follows the system's mode; they now follow
   the app's theme. The theme survives a restart.
4. Time zone → "mosc" → Europe/Moscow is stored; "As on the phone" sets it back to NULL (follow the phone).
5. Language → System default → the app turns English, with "System default (English)" (`get-app-locales` is
   empty); → Русский → back in Russian.
6. English at 200 %: Settings, the choice dialog and the day summary in dark mode.

## Privacy screen

UX foundation 3.12 and 6. More → Privacy. The More row shows what leaves the phone right now: "Food search: the
NutriTrack server only" in online mode, "Nothing leaves this phone" in offline-only mode (or in a build without a
server).

- **What leaves this phone**, in sentences that change with the mode. Online: the food names and barcode numbers
  you look up, and the databases you download, go to the NutriTrack server; nothing else. Offline-only: nothing.
  The diary stays on the phone and in the phone's own backup (Android Auto Backup of `files/autobackup/` is on).
  "No account. No analytics. No ads. No crash reports unless you send one yourself."
  In online mode two more sentences name the two other hosts: "If our server can't be reached, a food database you
  download comes from GitHub instead. GitHub then sees your IP address and which database you download." and, while
  the switch below is on, "If our server can't be reached, a barcode or food name you look up goes to Open Food
  Facts instead, unless you turn that off below."
- **The switch "Look up Open Food Facts directly when our server is down"**, on by default, with its explanation
  under it: "Open Food Facts then sees your IP address and the barcode or food name you looked up. Nothing else is
  sent. Off: such a lookup ends with 'couldn't reach the server'." In offline-only mode it is shown off and
  disabled ("Off while the app works offline only"); the stored choice is kept. A build without `OFF_DIRECT_URL`
  has no switch. The More row gets a second line while it is on: "If it is down: food search asks Open Food Facts".
- **Online search** shows the mode and opens Food databases, where the switch is (UX 6.2, 7: controls live where
  the explanation is). **Copy of my diary** shows the backup state and opens Backup.
- **Requests since the app started**: every request the app sent, newest first, with what it carried ("Search:
  oatmeal", "Barcode: 4006381333948", "Food details: no. 3", the pack file name), its time and its outcome (answered,
  not found, no answer). A request that went to GitHub says so: "Food database download from GitHub:
  branded-2026-12-27.1.sqlite.gz", and so does one that went to Open Food Facts: "Barcode, to Open Food Facts:
  3017620422003", "Search, to Open Food Facts: oat bites". `shared/net/RequestLog` keeps at most 100 requests **in memory only**, so a search text
  lives exactly as long as the log can show it: until the app is closed, or Clear. `FoodApi` records every request;
  one refused in offline-only mode never left the phone and is not listed. Tests: `RequestLogTest`,
  `PrivacyStateTest`.

- **Coach and sharing** and **Sync between my devices** show their real state and open their screens. While phones are
  linked, the first section also names the encrypted messages between them.

The UX foundation had moved the activity log to P3 (Revision 2); it is built here because stage 3 asked for it.
The policy and the source code are linked from here and from About ([Licences and the privacy policy](#licences-and-the-privacy-policy)).

### Manual check (emulator, 2026-12-13)

Screenshots 42–45 in [`docs/screenshots/stage3`](docs/screenshots/stage3) (42 and 43 still show the earlier row
name "Поиск в интернете", now "Поиск онлайн" as in Food databases).

1. RU, online: search "kefir" and look up 5449000000996 → Privacy lists "Штрихкод: 5449000000996 · ответ получен"
   and "Поиск: kefir". A barcode of my own product was found on the phone and is not listed (no request).
2. Online search → Food databases → Only offline → back: the text reads "Сейчас: ничего не покидает телефон", the
   row "Выключен", the More row "Ничего не покидает телефон". Searching "milk" adds nothing to the log.
3. Clear empties the log ("С момента запуска запросов не было.").
4. EN at 200 %: an unknown barcode reads "Barcode: 4006381333948 · 9:19 PM · not found"; nothing is cut off.

## Licences and the privacy policy

More → About → **Open-source licences** lists the food data with the attribution each source asks for (USDA FoodData
Central, Open Food Facts), the Inter font, and every library in the build. A tap shows the full licence.

- The library list is made **in every Android build** from the libraries that are really in it, by the Gradle plugin
  [AboutLibraries](https://github.com/mikepenz/AboutLibraries) (`res/raw/aboutlibraries.json`). None of the plugin's code
  is in the app: `licences/LibraryLicences` reads the file, `ui/more/LicencesScreen` shows it.
- **A new dependency under another licence than Apache-2.0, MIT, BSD or ISC stops the build** (`aboutLibraries` in
  `androidApp/build.gradle.kts`). Read the licence, then add it to the list or choose another library. The full texts are
  in `androidApp/licences/licenses/`; a library whose licence has its own copyright line (MIT, BSD) also gets a file in
  `androidApp/licences/libraries/`.
- What the plugin can't see is added by hand in `MoreNavigation` (`rememberLicensed`): the font and libsodium, which is
  inside the crypto bindings as machine code. Their texts are in `composeResources/files/licences/`.

**Privacy policy:** More → About and More → Privacy open our server's page `/privacy?lang=<the app's language>` in the
browser; the app itself doesn't load it. The text lives on the server
(`nutri-track-bot/src/main/resources/privacy/`), with copies for reading in [`docs/release/`](docs/release).

**Store texts, forms and screenshots:** [`docs/release/`](docs/release/README.md). `ReleaseTextsTest` checks Google Play's
length limits and that the policy copies equal the server's texts.

## Export CSV

U19, UX foundation 3.12. More → Backup and export (the row was "Backup") → Export CSV.

- **Range:** Last 7 days, Last 30 days (the default) or Everything (from the first entry), or two dates picked
  by hand; a start after the end moves the end along (`ExportRange`). The screen shows how many entries the range
  has; Share is off for none.
- **Share CSV** builds the file from the entries' snapshots (`shared/export/DiaryCsvExport`) and opens the Android
  share sheet. The file is written to `cache/shared/` (replaced at the next share) and handed over through a
  `FileProvider` (`<package>.files`, `res/xml/shared_files.xml`) with a read-only grant. The app sends nothing.
- **Format:** the bot's `/export` diary table, so both files read the same way: UTF-8 with a BOM (Excel shows
  Cyrillic), comma separated, CRLF, a header row with English column names (`date, time, meal, item, type, grams,
  [ounces,] servings, kcal, protein_g, fat_g, carbs_g, source, food_id, off_code, recipe_id, recipe_version,
  entry_id`), numbers with a dot and at most two decimals. An unknown value is an empty cell, never 0. `ounces` is
  there when the units are ounces. The time is in the diary's time zone. A quick add is named in the app's
  language. File name: `nutritrack-diary-2026-11-14-to-2026-12-13.csv`.
- XLSX is P3 (UX 8.3). iOS: the share sheet is not wired yet (`SharePlatform.ios.kt` does nothing).

Tests: `DiaryCsvExportTest` (format, the range, unknown values, ounces, empty range, escaping) and
`ExportRangeTest`.

### Manual check (emulator, 2026-12-13)

Screenshots 46–51 in [`docs/screenshots/stage3`](docs/screenshots/stage3).

1. RU: Backup and export → Export CSV: "С: 14 ноября 2026 г.", "По: 13 декабря 2026 г.", "Записей: 4"; the From
   picker opens on the day.
2. Поделиться CSV → the share sheet offers `nutritrack-diary-2026-11-14-to-2026-12-13.csv`. The file in
   `cache/shared/` starts with the BOM, has two recipe rows and two quick adds named "Быстрое добавление", with
   empty protein, fat and carbs for the quick adds.
3. EN at 200 %: the chips wrap, Everything gives December 12 to 13, nothing is cut off; the Backup screen shows
   the Export CSV row.

## Reminders

UX foundation 5.4. More → Reminders (the row reads "Off", or the meals: "Lunch, dinner").

- **One row per meal** with a switch and its time, "around 13:00" (default times 08:00, 13:00, 19:00, 16:00). All
  off by default. "Change the time" opens a time picker; picking a time turns that reminder on.
- **Skip if I already logged this meal**, on by default: when the alarm goes off, the notification is shown only
  if the meal has no entry that day (`ReminderService.shouldNotify`).
- **Notification permission** is asked when a reminder is first turned on (Android 13 and later), never at start.
  If notifications are off for the app while a reminder is on, the screen says so, with "Open notification
  settings".
- **Text:** the meal as a question ("Lunch?"), nothing else, no actions; it opens the app. There is no reminder
  about a gap and no streak (UX 5.4, 7).
- **Alarms:** one inexact alarm per enabled meal (`AlarmManager.setWindow`, RTC_WAKEUP, 10-minute window from the
  chosen time), so no exact-alarm permission is needed, which is why the screen says "around". The time is in the
  diary's time zone. `ReminderReceiver` shows the notification and sets the next alarm; on `BOOT_COMPLETED`,
  `MY_PACKAGE_REPLACED`, `TIMEZONE_CHANGED` and `TIME_SET` it sets all alarms again. `AppCore.changed()` sets them
  again after every change, so a new diary zone in Settings moves them.
- **Storage:** table `meal_reminder` and `app_state.reminder_skip_logged` (migration `4.sqm`, schema snapshot
  `4.db`). The reminders are settings of this phone and are not in the backup; the skip switch is (optional field).
- The notification uses the system's reminder icon until the app has its own icon. iOS: not scheduled yet
  (`ReminderAlarms.None`).

Tests: `ReminderServiceTest` (off by default, skip a logged meal, next time today or tomorrow in the diary's zone,
the spring DST gap) and `AndroidReminderAlarmsTest` (Robolectric: one window alarm per enabled meal at its next
time, cancelled when off).

### Manual check (emulator, 2026-12-13)

Screenshots 52–59 in [`docs/screenshots/stage3`](docs/screenshots/stage3).

1. RU: More → "Напоминания · Выключены"; all four off, "около 08:00" and so on.
2. Change the time of dinner to 21:45 → Android asks for notifications (the first switch-on) → Allow. `dumpsys alarm`:
   RTC_WAKEUP at 21:45 with a 10-minute window.
3. At 21:47 the notification "Ужин?" came (channel "Напоминания о еде", category reminder), and the next alarm was
   set for 21:45 the next day.
4. Reboot (`adb reboot`): the alarm is set again after `BOOT_COMPLETED`.
5. EN at 200 % with the permission revoked: "Notifications are off for NutriTrack, so reminders can't appear." and
   "Open notification settings"; times read "around 8:00 AM".
6. Turning dinner off cancels its alarm.

## Crash reports

UX foundation 5.3. There is no crash SDK and the app sends nothing.

- `crash/AndroidCrashLog`, installed first thing in `NutriTrackApplication.onCreate`, writes the report of an
  uncaught exception to `files/crash/last-crash.txt` (the last one only; not in Auto Backup), then lets the crash
  go on as before. The text (`CrashReportText`): app version, Android version and device model, the time in UTC,
  the thread and the stack trace, cut at 64 KB. Nothing from the diary is added.
- **The next start** asks once: "Something went wrong last time. See the report? It stays on this phone unless you
  share it." Either answer marks it seen.
- **The report** (also More → About → "Last crash report", shown only when there is one): the full text,
  selectable, with Share (the share sheet), Copy (the clipboard), Save (the system file picker, `.txt`) and Delete.
  It says: "The app sends nothing. Read the report before you share it: it may contain a food name or another bit
  of text from the app."
- Privacy now also links the source code (the address About already showed).
- iOS: no crash recording yet (`CrashReports.None`).

Tests: `CrashReportTextTest`.

### Manual check (emulator, 2026-12-13)

Screenshots 60–66 in [`docs/screenshots/stage3`](docs/screenshots/stage3).

1. `adb shell am crash com.nutritrack.app` → `files/crash/last-crash.txt` (886 bytes) → the next start offers the
   report (RU) → "Посмотреть отчёт" shows the text with `CrashedByAdbException`.
2. Copy → "Скопировано"; Share → the share sheet with `nutritrack-crash-2026-12-14-03-52-36.txt`; Save → the file
   picker with the same name.
3. The next start does not ask again; About shows "Последний отчёт о сбое · 13 дек., 21:52 · только на этом
   телефоне"; Delete removes the file and the row.
4. EN at 200 %: the offer, the report and its buttons; Privacy shows the source code row.

## Typed shortcuts in search

UX foundation 3.2 ("Typed shortcut"). `ui/addfood/TypedShortcut` reads the search text with the domain's
`DiaryInputParser`:

- **A name with a typed weight** ("oatmeal 60g", "150 g rice", "овсянка 60 г", "chicken breast 5 oz"): the name is
  searched, a line says "Pick a food: it opens on 60 g.", and the amount sheet (or a recipe's portion sheet) opens on
  that amount, in the unit typed (5 oz opens on 5 oz, not 141.7 g).
- **"+350", "+350 p20 f10 c30"** (also "б/ж/у"): nothing is searched; a "Quick add calories" row shows the values,
  with "–" for the ones not typed, and opens the quick-add sheet filled in. Not offered in the ingredient picker.
- **Anything else is searched as typed.** That includes a bare number ("молоко 3,2" and "сыр 45" name products, not
  grams), a count ("2 eggs") and a volume ("milk 250 ml"), because the app may not assume the weight of a piece or a
  millilitre.

**Already present:** the parser (`shared/diary/input/DiaryInputParser`, from stage 1) and the source label on the
food sheet ("USDA SR Legacy", "Этикетка (USDA Branded)", "Open Food Facts", "Мой продукт", "Рецепт").

**Fixed on the way:** the Diary's "Add food" button had no accessibility name, because its label sits in an
animated container that the accessibility tree did not show. The icon now carries the name, so it is also read when
the button is collapsed.

Tests: `TypedShortcutTest`.

### Manual check (emulator, 2026-12-13)

Screenshots 67–73 in [`docs/screenshots/stage3`](docs/screenshots/stage3).

1. RU, "oatmeal 60g": "oatmeal" is searched, and the line says "Выберите продукт: откроется с количеством 60 г." A
   branded result opens on 60 g (not on its label serving), with "Этикетка (USDA Branded)" under the name.
2. "+350 p20": one row, "350 ккал · Б 20 г · Ж – г · У – г"; the sheet opens filled in; Log stores 350 kcal,
   protein 20 and fat NULL; Undo removes it.
3. EN at 200 %: "chicken breast 5 oz" opens the SR Legacy food on 5 oz; the quick add row wraps cleanly.

## Log by dry or cooked weight (S3-01 part 1)

The core promise (UX foundation 3.3): weigh rice dry or cooked, and the diary gets the right calories either way.
Notes, decisions and open questions: [`docs/S3-01-NOTES.md`](docs/S3-01-NOTES.md).

- **"I weighed it: dry | cooked"** on the amount sheet, for a food with a raw/cooked pair or a cooking factor of
  the user's own. "Dry" for foods the data marks dry (grains, pasta, legumes), "raw" for the rest. It opens on the
  state of a Recent entry or of a state typed in the search, else on the one last used for the food, else on the
  food's own state. Switching changes the state, never the typed number.
- **The conversion line** follows the typed amount: "70 g dry ≈ 189 g cooked", then the factor and its source
  ("×2.7 · your measurement, Nov 12" = the median of the last three, "your factor", "USDA reference") and
  **Change**, which opens My yields for this food.
- **No factor:** "We don't have a cooking factor for this food yet." with **Enter both weights** (saves a measured
  factor) and **Type a factor**. Factors outside 0.2–5 (`YieldMath`) are refused with the range shown.
- **What is logged:** the food of the weighed state, the grams as typed, the other state's grams, the factor and
  its source (`diary_entry.weighed_as`, `other_grams`, `yield_factor`, `yield_source`, migration `5.sqm`);
  calories and macros are the raw food's values for the raw grams (`YieldConversionService`). In the backup and in
  the CSV (four columns at the end).
- **Search:** "rice 200g cooked", "рис 70 г сухого", "70 g dry rice → cooked" open the sheet on that amount and state.
- **Recent, repeat and edit:** the row says "200 g cooked"; opening it or "+" keeps the state and the grams with
  today's factor; the entry sheet changes the state and the grams (today's factor), Undo restores the entry.

Tests: `DiaryWeighedTest`, `DiaryWeighedMigrationTest`, `WeighInfoTest`, `TypedShortcutTest`, `BackupServiceTest`,
`DiaryCsvExportTest`.

### Manual check (emulator, 2026-12-15)

Screenshots 74–83 in [`docs/screenshots/stage3`](docs/screenshots/stage3).

1. RU, "rice 70g dry" → raw rice: "70 г сырого ≈ 189 г готового", "×2,7 · ваш замер, 12 дек."; logged with
   `weighed_as = raw`, `other_grams = 189`, `yield_factor = 2.7`, `yield_source = measured`, 255.5 kcal.
2. "rice 200g cooked" → opens on cooked; Change → My yields for rice; Enter both weights 100/700 is refused
   ("Получается ×7, вне диапазона от 0,2 до 5"), 100/250 is saved (median ×2.6); Back: the sheet is still open
   with 200 g and ×2.6.
3. Buckwheat with its pair's reference factor removed on the emulator: the no-factor state; cooked can't be logged;
   Enter both weights 70/182 → ×2.6 → logged; My yields lists buckwheat; Recent shows "100 g cooked" and reopens on
   cooked.
4. EN at 200 %: the cooked rice entry → raw → "200 g raw ≈ 520 g cooked", 730 kcal, Save; Undo restores it.

## Volume servings and the opening unit (S3-01 part 2)

Issue #32: FDC Branded maple syrup (values per 100 ml, a 60 ml label serving) was shown as "60 g". Notes and open
questions: [`docs/S3-01-NOTES.md`](docs/S3-01-NOTES.md).

- **An amount keeps its unit.** `diary_entry.amount_unit` is `g` or `ml` (the product's basis unit; migration `6.sqm`
  fills it for older entries, a restore of an older backup too). The diary, Recent, the entry sheet and the CSV show
  "60 ml" and "1 serving (60 ml)"; ml stays ml in oz mode. The CSV leaves `grams`/`ounces` empty for an ml entry and
  writes the amount into its last column, `ml`.
- **The sheet of a product measured by volume** offers ml, serving and package; g and oz only when the weight of a
  serving is known (`serving_weight`: printed on the label, "1 tbsp (15 g / 14 ml)", or typed by the user). The app
  never guesses a density.
- **One opening rule** for the scanner, the search, Recent and Repeat (`AmountUnit.initial`): what was logged for
  Recent and Repeat; a typed weight; 1 serving for a label product; else the last amount; else 100 g (or 100 ml).
- **Recipes add up grams:** a product without a serving weight can't be an ingredient; the sheet says so and offers
  "Type the weight of one serving". The recipe then counts it per 100 g from that weight.
- The server stops writing an ml label serving as a gram portion (PR #34 into `master`, V10).

Tests: `DiaryVolumeTest`, `DiaryVolumeMigrationTest`, `OldBackupRestoreTest`, `DiaryCsvExportTest`, `LabelInputsTest`,
`AmountUnitTest`.

### Manual check (emulator, 2026-12-15)

Screenshots 84–90 in [`docs/screenshots/stage3`](docs/screenshots/stage3).

1. The phone's maple syrup entry (60, 1 serving) became "1 порция (60 мл)" after the migration.
2. Maple syrup scanned (typed barcode) from the local server for the first time and again from the phone: both open
   on 1 serving, units "мл · порц. · упак.". Recent opens it on 1 serving (it opened on "60 г" before).
3. New recipe → maple syrup as an ingredient: the volume note, Add off; "Ввести вес одной порции" 80 g → г and унц.
   appear; 80 g is added with 210 kcal.
4. EN at 200 %: Recent "1 serving (60 ml)" wraps next to a readable name; the sheet offers ml, g, oz, serving, package.

## Open Food Facts products as recipe ingredients (S3-01 part 3)

An Open Food Facts product picked as a recipe ingredient (scanner, Recent, Frequent) is copied into My products, the
tables of Add from label: values per 100 g, label serving, package and barcode, with `food_barcode_user.origin =
'off'` (migration `7.sqm`, in the backup). Picking it again, or scanning its barcode, finds the copy. The sheet and My
products say "Open Food Facts (ODbL), copied to My products"; the copy can be edited like any product of the user's.
An Open Food Facts drink whose serving is a volume ("1 portion (330 ml)") is measured in ml and needs the weight of a
serving to be an ingredient, as in part 2. Tests: `OffIngredientTest`, `OffOriginMigrationTest`, `ScannerStateTest`,
`IngredientPickerTest`. Screenshots 91–94 in [`docs/screenshots/stage3`](docs/screenshots/stage3).

## Lite mode (S3-01 part 4)

Settings → What to track: Full, or "Lite: calories and protein". In lite mode the diary summary, Goals and the week
report show calories and protein only, and Recent and Frequent list only foods with at least the energy-dense
threshold per 100 g (a neutral note says so; the search finds everything; recipe ingredients are not filtered).
After a week of use with at least 3 of the last 7 days empty, the diary offers lite mode once ("Want a lighter way to
log?", `LiteOffer`); the mode and the offer date are in the backup. The threshold and the offer rule are build
settings with the bot's names and defaults: `-PLITE_ENERGY_DENSE_KCAL=250`, `-PLITE_OFFER_MIN_DAYS_OF_USE=7`,
`-PLITE_OFFER_WINDOW_DAYS=7`, `-PLITE_OFFER_MIN_MISSED_DAYS=3` (or environment variables). Tests: `LiteOfferTest`,
`LiteTest`. Screenshots 95–99 in [`docs/screenshots/stage3`](docs/screenshots/stage3).

## Coach and student (S4-01, S5-01)

End-to-end encrypted plans and diary sharing between a coach's and a student's phone: design in
[`docs/p2/P2-DESIGN.md`](docs/p2/P2-DESIGN.md), screens in [`docs/ux/UX-FOUNDATION.md`](docs/ux/UX-FOUNDATION.md)
(3.8–3.11), code in `shared/p2` and `composeApp/ui/coach`, `ui/students`, `ui/plans`.

- **Goal from the plan:** on a day with plan targets the diary measures against them and says so
  (`DaySummary.goalFromPlan`); nothing asks for a goal on that day (`FirstRun.card`). The user's own goal applies to
  every other day.
- **Templates** are deleted at once; "Undo" puts the same template back (`P2Plans.deleteTemplate`, `restoreTemplate`).

Tests: `P2PlansTest`, `FirstRunTest`, `PlanScreensTest`. Screenshots 01–04 in
[`docs/screenshots/stage5`](docs/screenshots/stage5).

## Devices and sync (S5-01)

One diary on up to five phones of one person, end-to-end encrypted over the same relay as coach messages: design in
[`docs/p2/P2-DESIGN.md`](docs/p2/P2-DESIGN.md) §7, screens in [`docs/ux/UX-FOUNDATION.md`](docs/ux/UX-FOUNDATION.md) (6.3,
6.5), code in `shared/p2/P2Devices`, `OwnRows` and `composeApp/ui/devices`. Off until the user turns it on; the row in
More shows only in a build with a server, or while something is linked.

- **New phone:** More → Devices and sync → Show a code on this phone → what the server will see → Turn on → QR code. It
  is good for 5 minutes and one phone, screenshots are blocked, and the phone asks every 3 seconds whether it was scanned.
  `core/LinkCodeController` keeps the code over a rotation; leaving the screen ends it and deletes the identity made for it.
- **Phone with the diary:** Link a phone → what the server will see (while no phone is linked) → Turn on → Android's own
  screen lock → scanner → names of the phones, "Everything" or "Only from today" → result. `ui/devices/LinkPhoneRoute` is one
  destination with its steps in memory, so nothing leads past the lock: it is asked again after a rotation, a restart and
  after the app was left. A phone without a screen lock is told to set one.
- **"Linked" is only said after the other phone has answered.** Without an answer in half a minute the screen says so.
- **The list** shows when each phone was linked, its last update and whether it can still be reached; Rename (only here),
  Remove (what the phone has stays on it) and "Stop syncing this phone". A removed phone says so until it is read.
- **Coach features and the sync don't depend on each other** (`p2_identity.sync_only`, schema 14): either can be turned
  off, the other goes on with the same ID.
- Platform parts are in `ui/devices/DevicesPlatform` (screen lock, the phone's name, leaving a screen for good). On iOS there
  is no lock yet, so the scanner stays shut there.

Tests: `P2DevicesTest`, `P2DeviceLifecycleTest`, `LinkCodeControllerTest`, `P2StatusTest`, `LinkPhoneFlowTest` (with Android's
lock screen as Robolectric plays it), `LinkCodeScreenTest`, `DevicesScreenTest`; `AccessibilityTest` has every state.

## App versions the server supports (S5-01)

`GET /api/app/v1/status` (contract: [`docs/api/app-food-api.yaml`](../docs/api/app-food-api.yaml)) answers with the
oldest supported and the latest `versionCode` and an optional notice key. `AppStatusCheck` asks for it along with the
food calls the app makes anyway: with the first one after a start, then at most every 6 hours, failed attempts
included; never in offline-only mode, and a food call neither waits for it nor fails because of it. The last answer is
in the database (`server_status`, schema 13, not in the backup) and is compared with this build's `versionCode` on the
phone, so an update ends a block by itself.

- **Below the minimum:** "Please update the app" with the store page (diary, More, Food databases, coach screens), and
  a line in the search and the scanner. `AppHttp` refuses every food and relay request before it is sent
  (`UpdateRequiredException`); everything on the phone keeps working. The status request itself goes on at the same
  pace, and the search that is due for it waits for the answer, so the block can end without an update.
- **Below the latest:** one line in More that opens the store page; closing it hides it until the next version.
- **Notice:** one line in More for a key the app has a text for (`noticeText`, now `maintenance`), for at most a day
  after the server last sent it. A new key needs a text in both languages; older apps ignore it.

Tests: `AppStatusTest`, `AppStatusCardsTest`, `ApiContractTest`. Checked on the API 35 emulator against a local server
with minimum 2 (no food or relay request after the first answer), then with minimum 1, latest 3 and the notice: the
first search after a restart ended the block. Screenshots 05–08 in [`docs/screenshots/stage5`](docs/screenshots/stage5).

## Fast day editing (S5-03 part 1)

UX foundation 3.1. Code: `ui/diary/DayScreen` (`MealSection`, `SelectionTopBar`, `DaySelection`),
`ui/diary/EntrySheet` (`EntryDraft`), `ui/addfood/FoodChooserScreen`, `shared/diary/DiaryService` (`EntryEdit`,
`planEdit`, `edit`, `clearMeal`, `revert`).

- **The bin button of a row** (48 dp, "Delete <food name>" for TalkBack) deletes the entry at one tap, with no
  question; the snackbar's Undo puts it back as it was. The row's TalkBack action "Delete" and the sheet's Delete do
  the same. **There is no swipe to delete** (the owner's decision of 2026-12-24, which takes back the swipe of S5-03
  part 1): a horizontal swipe anywhere on the day, rows and their buttons included, changes the day and nothing else.
- **Selecting several**: a long press on an entry (it is selected), the row's TalkBack action "Select", or "Select"
  in the day's menu (nothing selected yet). Rows show check boxes and a tap selects; the top bar says "3 selected"
  and has "Delete" (at once, one Undo for all) and a menu with "Copy to…", "Move to…", "Save as meal", "Save as
  template" (the selected entries only, `TemplateService.saveEntries`) and, for a coach with students, "Copy to
  students". Back or ✕ leaves selecting; taking the last entry out again does not. While selecting, the rows' bin
  buttons, the meals' menus and "Add" are out of the way.
- **One edit sheet** (tap a row). The amount in grams, ounces, label servings or household portions; "I weighed it:
  dry | cooked" where the food has a pair or a factor; the totals follow every change, and they are exactly what Save
  writes (`DiaryService.planEdit`, the same code as `edit`). One Save, one Undo.
- **Change food** opens the search as a chooser (no "+", no quick add, no saved meals, no scanner). The entry keeps
  its meal, its day, its time and its grams and takes the snapshot of the new food; a quick add gets the amount the
  amount sheet would open on. A recipe can be chosen as well.
- **Calories and macros by hand** ("Edit calories and macros"): the four numbers replace the food's values in this
  entry only. The entry is marked `edited`: "edited" under its name in the day, "Typed by hand" in the sheet.
  **Reset to the food's values** reads them again from the food. Typed values scale with a changed amount; another
  food or another weighed state drops them; Repeat and "copy" keep them. A quick add has no food to differ from, so
  it is never marked.
- **Meal menu → Clear this meal**, with one Undo for all its entries.
- **Storage** (schema 18, migration `17.sqm`, snapshot `17.db`): `diary_entry.uid` (a UUID that names the entry on
  every phone and in every copy of it: what a coach's edit will point at), `author` (null: the user; else the device id
  of the contact who wrote it, used from part 4 on) and `edited`. The migration gives every existing entry a random
  UUID. In the backup (format 3, additive fields): a backup from before gets new UUIDs when it is restored.
- **Linked phones** (device sync): the three fields travel with the entry. A phone that still runs an older version
  sends entries without a `uid`; the receiving phone then keeps the one it has. After the update every phone has given
  its old entries its own UUIDs, so the first sync sends each of them once more and the later change wins, as for any
  other change (`P2-DESIGN.md` §7.4).

Tests: `DiaryEditTest`, `DayEditingMigrationTest`, `OldBackupRestoreTest`, `EntryNamesSyncTest`, `EntryDraftTest`;
for deleting and selecting `DayDeleteAndSelectTest` (the real screen over a real database: the bin button and its
Undo, selecting by long press and from the menu, one Undo for all, Back and ✕, and that a swipe on a row or on its
bin button changes the day and deletes nothing), `SelectionTopBarTest` (also Russian at 200 % font),
`DaySelectionTest`, `SaveEntriesAsTemplateTest`, `NutriListRowLayoutTest`. Checked on the API 35 emulator
(2026-12-23) with an install updated in place from schema 17: the sheet with grams and a serving, raw → cooked
salmon, rice in place of a chocolate bar, typed calories with the marker, Reset, each with Undo; Clear this meal with
Undo; in Russian and in English at 200 % font. (That check was made with the swipe to delete of that day; the bin
button and selecting replaced it on 2026-12-24.)

## Day templates (S5-03 part 2)

A day kept under a name and written into the diary on many days at once. UX foundation: the S5-03 part 2 note, 3.1
(day menu) and 3.5 (Recipes tabs). Code: `shared/templates` (`TemplateService`, `TemplateSchedule`, `DayTemplate`),
`shared/diary/DiaryService.writeDays`, `ui/templates` (`TemplatesList`, `TemplateEditorScreen`, `ApplyDaysScreen`,
`DaysPicker`, `DaysChoice`).

- **Diary → day menu → Save day as template**: a name and an optional description. The template is a snapshot of
  the day's entries by meal: the food, the grams, the weighed state, the values, hand edits included. Later changes
  of the day do not change the template, and the other way round.
- **Recipes → Templates**: the list, with "+" to apply and a menu (Apply to days…, Edit template, Name and
  description, Delete with Undo).
- **Edit template** is a day: the bin button of a row deletes it, tap it for the entry sheet of part 1 (amount,
  "I weighed it", Change food, calories and macros by hand, the meal), "+ Add to lunch" for the food search, the
  meal menu for Quick add and Clear this meal. Every change has Undo.
- **Apply to days…** writes diary entries at once (no plan, nothing to tick off afterwards): to **one day**, to
  **several days** tapped in a calendar, or **by weekday** (any weekdays, from a date, for N weeks or until a date).
  "N weeks" counts from the start date: from Wednesday Dec 23 for 4 weeks, "every Monday" is Dec 28, Jan 4, 11
  and 18. If a day already has entries: **Add to them** (default) or **Replace them**. One line says what will
  happen before it does: "26 days, 2,100 kcal a day", and how many of the days have entries. **More than 366 days
  at once is refused**, with a sentence; nothing is cut short.
- **Afterwards**: "Applied to 26 days" with one Undo for the whole batch, replaced entries included. The template's
  **history** keeps "Applied to 26 days on Dec 23" with the first and last day and how many of those entries are
  still in the diary, and **Remove these entries** (with Undo) takes them out later. That does not bring back what
  "Replace them" removed.
- **Dates are calendar days**, as the diary's are: a schedule is worked out without a time zone, so a daylight
  saving change or a trip cannot move or double a day.
- **Storage** (schema 19, migration `18.sqm`, snapshot `18.db`): `day_template`, `day_template_item` (an item has
  the columns of a diary entry that matter for writing one), `template_apply` (the history) and
  `diary_entry.batch_uid`, a UUID shared by all entries of one application, the same on every phone. A food that
  only a template refers to is kept when a food database is removed, as for diary entries.
- **Backup**: format 4 (`day_templates`, `day_template_items`, `template_applies`, `batch_uid`). Backups of formats
  1 to 3 restore as before; an app from before this change refuses a format 4 file instead of dropping the
  templates silently.
- **Linked phones**: a template with its items and history is one synced row of the new kind `template`; the later
  change of a template wins as a whole. A phone with an older app skips it (`P2-DESIGN.md` §7.4).

Tests: `TemplateScheduleTest`, `TemplateServiceTest` (add and replace, the limit, Undo, history, time zones, a week
with a daylight saving change), `TemplateBackupTest`, `TemplateMigrationTest`, `TemplatesSyncTest`, `DaysChoiceTest`,
`DaysPickerTest`, `TemplateScreensTest`. Checked on the API 35 emulator (2026-12-23) with an install updated in
place from schema 18: save a day, edit the template (delete and Undo, then still by swipe; the sheet, add a food, a calories-only item,
clear a meal), apply to three days of the calendar, to Mondays and Wednesdays for 4 weeks with "Replace them" and
Undo, the refusal of 420 days, the history with "Remove these entries" and Undo, rename and delete with Undo; in
English, in Russian at 200 % font and in English at 200 % font.

## Coach and student of each other, the coach's diary, copies (S5-03 part 3)

Two people can be coach and student of each other, a coach can show a student its own diary, and what one sees of
the other can be copied into one's own diary. Design: [`docs/p2/P2-DESIGN.md`](docs/p2/P2-DESIGN.md) §4 and §4.3;
UX foundation: the S5-03 part 3 note. Code: `shared/p2` (`P2Sync.senderRole`, `P2Sharing.shareWithStudent`,
`P2Days`, `P2Invites`, `P2Copy`), `shared/diary/DiaryService.writeByDay`, `ui/coach` (`SharedDayView`,
`CoachDiaryScreen`, `CopyToDiary`), `ui/students/StudentDetailScreen`, `ui/templates` (`DaysChoice` whole weeks).

- **A contact is a connection:** a phone and the role it has here. When Anna is Maria's student and Maria accepts
  Anna's invite, each phone has two rows for the other, one per role, with their own level, state, plans and
  waiting messages. Ending one (Leave, Remove student, Stop sharing) leaves the other. The accept screen says that
  the person is one's student and will also be one's coach. Before S5-03 this invite was refused.
- **A message says which connection it is about:** by its type (a plan comes from a coach, a `plan_received` from
  a student) or, for `day_sync`, `access_change` and `resync_request`, by the optional body field `role`. A
  message for a connection this phone does not have is dropped. The server sees none of this.
- **The coach's own diary:** a student's Access tab → "Your diary" → Nothing (default) / Daily totals / Full diary,
  per student. The student's phone shows it under Coach and sharing → "Coach's diary" → Open: read-only, by meal,
  with date navigation. It is stored like students' days on a coach's phone: outside the own diary and outside
  the backup; a restore asks for it again. The student's phone keeps at most the level the coach last said and
  drops days sent before the last change.
- **Copy to my diary:** on an entry, a meal, the day and the week of any day shared with the full diary (a
  student's day on the coach's phone, the coach's day on the student's). It opens the days screen of the day
  templates: any days, add or replace, the preview line, then "Copied to 3 days" with one Undo. A week goes onto
  whole weeks, each day on the same weekday; days the copied week has nothing for are left alone, also with
  "Replace them". At most 366 days.
- **A copy is the copier's own entry:** name, grams and values as they were shared, no food reference, no author
  mark, nothing sent to the other phone. Later changes on either side do not reach the other.
- **Copying to several students** comes with part 4 (it writes into another person's diary, which needs their
  permission to edit).
- **Storage** (schema 20, migration `19.sqm`, snapshot `19.db`): `p2_contact` is keyed by (device id, role) and
  has `coach_level` and `coach_level_sent`; `p2_student_day`, `p2_student_item`, `p2_day_sent` and
  `p2_plans_answer` carry the role; `p2_outbox.role` ties a waiting message to its connection. The migration
  rebuilds the tables with foreign keys on and keeps every row.
- **Backup:** format 5 (`coach_level`, `coach_level_sent`, and two rows for one phone). Backups of formats 1 to 4
  restore as before, with nothing of the coach's diary shared; an app from before this change refuses a format 5
  file.
- **Older apps:** a student on an older app ignores what the coach shares (its handlers take `day_sync` and
  `access_change` only from a student). After it updates, the coach's days arrive when they next change or when
  the coach switches the sharing off and on.

Tests: `P2MutualTest`, `P2CoachDiaryTest`, `P2CopyTest`, `ContactRolesMigrationTest`, `P2BackupTest`,
`P2PlansTest`, `P2SecurityTest`, `DaysChoiceTest`, `DaysPickerTest`, `CoachDiaryScreensTest`.

## A coach edits a student's diary (S5-03 part 4)

A student can let the coach edit the diary. Design: [`docs/p2/P2-DESIGN.md`](docs/p2/P2-DESIGN.md) §4.4 and the
threat model in §3.4; UX foundation: the S5-03 part 4 note. Code: `shared/p2/P2Edits` (both sides), `P2Sharing`,
`P2Invites`, `P2Days` (entry ids and days ahead), `ui/students` (`StudentDayEdit`, `ToStudents`,
`StudentDetailScreen`), `ui/diary/CoachChanges`, `ui/coach` (`AcceptInviteScreen`, `StudentPart`). The server does
not change.

- **The permission is the student's:** "Can edit my diary", separate from the access level, off by default, only
  with "Full diary". Unticked on the accept screen; a switch in Coach and sharing, which asks before it turns on
  and turns off at once. The student's phone checks it when an edit is applied, so taking it away also stops
  edits that are on their way. It ends with a narrower level, "Stop sharing", leaving and removing.
- **What the coach can do** on the student's Day tab: tap an entry (amount, another food, calories and macros,
  the meal), delete it with the bin button of its row, add by search or quick add, clear a meal, copy a day of the coach's own diary in,
  apply a day template. The days ahead are open (up to 366), for planning.
- **Messages:** `diary_edit` (coach → student: a batch id and operations `add`, `change`, `delete`, at most 100 a
  message, a big batch in several messages) and `diary_edit_result` (student → coach: applied, or skipped with
  `entry_gone`, `permission_off`, `date_too_far` or `invalid`, for each operation). All operations of a message
  are applied in one transaction with the answer. Entries travel as snapshots, never as references to a food.
- **Staged, then sent:** a change shows on the student's day at once and leaves the coach's phone when its Undo
  snackbar is gone, so that Undo sends nothing. Until the answer comes the entry says "Sending…"; a skipped
  operation stays on the day with its reason until it is closed. When the student has turned editing off, the
  day is read-only again and lists what was not applied on any day, each line with its date, at most 5 lines and
  "And 2 more", with "Close all" (`P2Edits.notApplied`). The coach's view is then the student's next `day_sync`,
  which the student's phone sends with the answer.
- **Several students:** "Copy to students" (the day menu, a meal's menu, the selection), "Copy this week to
  students", and "Apply to students" in a day template: pick students (search; those who have not allowed
  editing are shown, disabled), pick days with the picker of the templates, add or replace, at most 366 days. One
  batch per student. The Students list says "Copied to 3 students · waiting for the phone of Anna".
- **On the student's phone:** "Added by Maria" / "Changed by Maria" under an entry, until the student changes it;
  a note on the day, "Maria changed 3 entries today", with "Undo changes by Maria". Undo takes back whole batches
  (and asks first when they reach other days); entries the student changed since stay. Offline-only mode leaves
  the edits on the relay until the phone is online again.
- **What a coach who may edit receives:** the entries' UUIDs and the days ahead that have entries. Both stop, and
  the days ahead are deleted on the coach's phone, when the permission ends.
- **Storage** (schema 21, migration `20.sqm`, snapshot `20.db`): `p2_contact.can_edit`, `diary_entry.added_by`,
  `p2_student_item.entry_uid`; `p2_edit_sent` and `p2_edit_group` (coach), `p2_edit_applied` (student). None of
  the three new tables is in the backup.
- **Backup:** format 6 (`can_edit` of a contact, restored only with the level "full"; `added_by` of an entry).
  Older formats restore with nobody allowed to edit; an app from before this change refuses a format 6 file.
- **Older apps** ignore `diary_edit` and the `edit` field: a coach on an older app cannot edit, a student on one
  cannot be edited.

Tests: `P2EditsTest`, `DiaryEditMigrationTest`, `P2BackupTest`, `DiaryEditScreensTest`.
