# Stage 1: handoff for the local build

`stage1-integration` holds all of stage 1 (UX foundation §8.1 step 1 and most of step 2): `mobile-app` + PR #14
(`ui/foundation`) + four parallel sessions (domain, UI shell, backup and first run, the lead's diary and add-food
screens) + the Goals screen and the More tab. It was written in a cloud environment without Google Maven, so
**`shared` is tested (174 jvm tests green) but `composeApp` and `androidApp` were never compiled.** Expect a round
of compile errors on the first build.

## Local build (2026-12-07)

Built and run on Windows (JDK 17, emulator Pixel 7, API 35). The first build had four compile errors, all in
`ui/addfood`; `FileBackupStorage` failed one test on Windows (replacing an existing file). All fixed: 174 `shared`
and 75 `composeApp` tests pass, `assembleDebug` builds. The manual check below was walked through on the emulator;
screenshots are in [`screenshots/stage1`](screenshots/stage1). Search was checked with three foods inserted into the
emulator database by hand, because no food database is bundled.

## Build and run

```sh
cd nutri-track-app
./gradlew :shared:jvmTest :composeApp:testAndroidHostTest :composeApp:compileCommonMainKotlinMetadata
./gradlew :androidApp:assembleDebug
./gradlew :androidApp:installDebug   # emulator or phone
```

Files most likely to need compile fixes (never compiled): `core/AppCore.kt`, `ui/diary/*`, `ui/addfood/*`,
`ui/onboarding/*`, `ui/backup/*` (`BackupPlatform.kt`: `LocalLifecycleOwner` import), `ui/goals/*`, `ui/more/*`,
`ui/components/DateNavigation.kt`, `ui/components/TopBarAndFab.kt`, `ui/theme/Appearance*.kt`,
`androidApp/.../NutriTrackApplication.kt`.

## Manual check (P0 path of this stage)

1. Clean install → Welcome (language, units, Restore) → Start.
2. Diary shows the first-log card; "Just the calories" → quick add → entry appears, Undo snackbar works.
3. Goal card after the first entry → Save 2000 → calorie bar with goal mark; macros without goals as plain totals.
4. Add food: Recent tab with "+" (logs the last amount, Undo), Frequent, search, amount sheet (g/oz, live values,
   meal), "Done (n)".
5. Tap an entry → change amount/meal → Save (Undo); Repeat; Delete (Undo); "Undo this log" within 5 minutes.
6. Date arrows, swipe, week strip dots, calendar.
7. More → Goals (grams/percent), Backup (Back up now, Restore with preview), About.
8. Russian UI; dark theme; 200 % font size on the diary.

## Known gaps (not in this stage)

- ~~No reference food database on the device~~ Solved in stage 2 (S2-02): search and barcodes go through our
  server, and the databases can be downloaded in More → Food databases (README "Food data").
- Scanner and Add from label (Scan buttons are hidden), raw/cooked switch and recipes (step 3), Settings and
  Privacy screens, "Copy off this phone" folder copy, Recipes and Meals tabs in Add food.
- No LICENSE file and no privacy-policy URL yet (About shows neither).

## The PR

One PR `stage1-integration` → `mobile-app` (it also contains PR #14). Workers did not open their own PRs.
