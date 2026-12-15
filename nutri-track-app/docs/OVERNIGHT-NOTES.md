# Overnight notes (2026-12-13 → 14)

## Morning summary

_Updated after each part. Latest update: Part 5.6 (typed shortcuts) done; that is the last part of the list. All ten PRs (#22–#31) are open, unmerged and green._

### PRs (all into `mobile-app`, none merged)

| Part | PR | Branch | Depends on | CI |
|---|---|---|---|---|
| 1. S2-04 scanner + amount sheet fix | [#22](https://github.com/balmasov/nutri-track-bot/pull/22) | `feature/app-scanner-and-label` | — | green |
| 2. Copy and saved meals | [#23](https://github.com/balmasov/nutri-track-bot/pull/23) | `feature/app-copy-and-saved-meals` | #22 | green |
| 3. Weekly report | [#24](https://github.com/balmasov/nutri-track-bot/pull/24) | `feature/app-weekly-report` | #23 | green |
| 4. My products and My yields | [#25](https://github.com/balmasov/nutri-track-bot/pull/25) | `feature/app-my-data` | #24 | green |
| 5.1 Settings | [#26](https://github.com/balmasov/nutri-track-bot/pull/26) | `feature/app-settings` | #25 | green |
| 5.2 Privacy | [#27](https://github.com/balmasov/nutri-track-bot/pull/27) | `feature/app-privacy` | #26 | green |
| 5.3 Export CSV | [#28](https://github.com/balmasov/nutri-track-bot/pull/28) | `feature/app-csv-export` | #27 | green |
| 5.4 Reminders | [#29](https://github.com/balmasov/nutri-track-bot/pull/29) | `feature/app-reminders` | #28 | green |
| 5.5 Crash reports | [#30](https://github.com/balmasov/nutri-track-bot/pull/30) | `feature/app-crash-reports` | #29 | green |
| 5.6 Typed shortcuts | [#31](https://github.com/balmasov/nutri-track-bot/pull/31) | `feature/app-search-shortcuts` | #30 | green |

### Running for the morning
- Local server on port 8080 (health 200), its Postgres container `nutri-s204-pg` (127.0.0.1:55440) and the
  Pixel 7 API 35 emulator are running. The emulator has the latest APK (part 5.6), `adb reverse tcp:8080`, the RU
  app language, font 100 %, no reminders on, no crash report. To continue the phone test: plug in the phone, then
  `adb reverse tcp:8080 tcp:8080` and install `androidApp/build/outputs/apk/debug/androidApp-debug.apk` (built with
  `-PAPP_API_BASE_URL=http://127.0.0.1:8080`).
- The latest branch is `feature/app-search-shortcuts` (PR #31); it holds every part, and this file.

### What was done
- **Part 1:** the scanner PR is open. Since the phone was not connected, an instrumented decoder test was added. It
  changed two camera settings (1280×720 analysis frames, a downscaled retry); see "Decoder results" below. Local CI:
  499 tests, 0 skipped. PR CI green (the first run failed on a Gradle plugin portal timeout; the rerun passed).
- **Part 2:** copy a meal, a day or chosen entries to any date, move and delete several entries, saved meals
  (Meals tab in Add food, the Saved meals list in Recipes), all with Undo. Local CI: 503 tests, 0 skipped. Checked
  on the emulator in RU and in EN at 200 %; screenshots in `docs/screenshots/stage3/` (01–15).
- **Part 3:** the Report tab shows the week: kcal bars with the goal line, averages on logged days, "Days with
  entries: N of 7", the days as a list, a bar opens the day. Week start from the phone's region and the Android 14
  preference. Local CI: 507 tests, 0 skipped. Screenshots 16–19.
- **Part 4:** the Recipes tabs My products (edit in the label form, saved in place; delete is soft) and My yields
  (each food's factor with its source; type a factor; forget a food's factors), all with Undo. Recipe detail,
  versions, Edit, Archive and weight-only results were already there (S2-03). Local CI: 516 tests, 0 skipped.
  Screenshots 20–30.
- **Part 5.1 Settings:** language (System default / English / Русский, Android per-app language), units, calories
  eaten or left, theme, wallpaper colours, diary time zone. The theme was stored but never applied before; now it
  is. Local CI: 522 tests, 0 skipped. Screenshots 31–41. Part 5 is split into one PR per item, stacked.
- **Part 5.2 Privacy:** what leaves the phone in the current mode, the online search state (switch in Food
  databases), the backup state, and a memory-only log of the requests since the app started with what each
  carried. Local CI: 526 tests, 0 skipped. Screenshots 42–45.
- **Part 5.3 Export CSV:** More → Backup and export → Export CSV: 7 days / 30 days / everything or two dates, the
  number of entries, Share CSV through the Android share sheet. The bot's diary columns; an empty cell is unknown.
  Local CI: 532 tests, 0 skipped. Screenshots 46–51.
- **Part 5.4 Reminders:** More → Reminders: a switch and "around 13:00" per meal, all off; "Skip if I already
  logged this meal" on; notifications asked on the first switch-on; inexact alarms set again after a reboot; the
  notification is "Ужин?" / "Dinner?". Migration 4. Local CI: 537 tests, 0 skipped. Screenshots 52–58.
- **Part 5.5 Crash reports:** the last crash's report stays on the phone; the next start offers it once; About
  keeps it with Share, Copy, Save and Delete. Privacy now links the source code. Local CI: 539 tests, 0 skipped.
  Screenshots 60–66.
- **Part 5.6 Typed shortcuts:** "oatmeal 60g" searches "oatmeal" and opens the sheet on 60 g (5 oz on 5 oz);
  "+350 p20" offers a filled-in quick add. The source label was already there. Also fixed: the "Add food" button had
  no TalkBack name. Local CI: 543 tests, 0 skipped. Screenshots 67–73.
- **Emulator note:** around 21:25 the emulator's display went black (the graphics stopped drawing, the app was
  fine). I restarted the emulator; it booted from its saved quick-boot snapshot, so the emulator's app data went
  back to an earlier state of the evening (test data only: some diary entries, the Granola edit and the yields
  from the part 4 checks are gone). The current APK is installed again, `adb reverse tcp:8080` is set, and the
  screen now stays on.

### What you must test by hand on the phone
1. The scanner: see "Real-phone test script" below (about 20 minutes, with me driving over adb).
2. Copy and saved meals with TalkBack on (the emulator check read the labels from the screen, not by ear):
   1. On a diary row, swipe up/down for actions: Edit, Repeat, Delete, **Select**. Choose Select.
   2. TalkBack should say "Selected: 1" and, on each row, "Selected" / "Not selected".
   3. In the top bar: Copy, Move, Save as meal, Delete, and Cancel selection. Try Move → another day → Undo.
   4. Breakfast menu → Copy from yesterday; the snackbar should be read out.
3. The week with TalkBack: swipe through the bars; each should say the day and its kilocalories, or "No entries".
   Check that the week starts on the day your phone's region uses.
4. My products with TalkBack: on a product row, swipe up/down for Edit and Delete; Delete → the snackbar is read
   out → Undo. Edit a product you logged today → the diary entry keeps its old kcal; log it again → the new kcal.
5. Settings on the phone: Language → System default (the app follows the phone's language), then Русский; Theme →
   Dark with Wallpaper colours on (check the status bar icons are light); Calories → Left on a day under the goal.
6. Privacy on the phone: scan a product online → More → Privacy lists "Barcode: …"; switch to Only offline in
   Food databases → the text says nothing leaves the phone, and a new search adds nothing to the log.
7. Export CSV on the phone: More → Backup and export → Export CSV → Share CSV → send it to Drive or Gmail, and
   open it in Google Sheets and in Excel (check the Cyrillic and that unknown values are empty cells).
8. Reminders on the phone: turn on Lunch → allow notifications → set it a few minutes ahead → the "Lunch?"
   notification comes within about 10 minutes. Log lunch, set it ahead again → no notification. Restart the phone
   → the reminder still comes the next day.
9. Crash report: there is no button to crash the app; with the phone on USB run `adb shell am crash
   com.nutritrack.app`, open the app → "See the report" → Share it to yourself.
10. Typed shortcuts: Add food → type "oatmeal 60g" → pick a food → the sheet says 60 g. Type "+350 p20" → tap the
   row → Log → Undo. With TalkBack on, the Diary's "Add food" button is now read as "Add food".

### Open questions (most important first)
1. **Found: the app does not use your cooking factors when logging yet.** My yields shows and edits them, and a
   one-ingredient recipe saves one ("We'll use it next time you log this food"), but no app screen converts a
   single food between raw and cooked (the bot's "70 g dry rice → cooked"). The shared `YieldConversionService`
   is ready. Decide whether this is a later part; I did not build it tonight.
2. **Decided: editing a product of yours changes it in place**, not as a new version (the prompt left this to
   me). Diary entries keep their snapshots and cooked recipe versions their totals, so no logged day changes; a
   new row per edit would leave old rows that search, scans and Recent must hide. Delete is soft (`active = 0`),
   so saved meals and recipes that use the product keep working. Confirm or change.
3. **Decided: Settings has no lite-mode switch yet**, although UX 3.12 lists one. The app has no lite-mode screens
   (no offer, no energy-dense filter in Add food), so a switch would only hide fat and carbs. Confirm, or tell me to
   add the switch alone.
4. **Decided: the time zone follows the phone by default** and is stored only when you choose one (so diary days
   move with you when you travel). Confirm or change.
5. **Decided: the activity log is in memory only** (last 100 requests, gone when the app closes or on Clear), so
   no search text outlives the log, as the prompt asked. UX Revision 2 had made the log P3; the prompt asked for it,
   so it is built. The source code link is on the screen since part 5.5 (I had missed that About already has the
   address); the privacy policy link is not, because there is no published policy. Give me its URL, or confirm.
6. **Decided: the CSV uses the bot's format** (comma separated, dot decimals, English column names, UTF-8 with a
   BOM). Google Sheets and LibreOffice open it as it is; Russian Excel may expect semicolons and decimal commas and
   then puts everything in one column (Data → From Text fixes it). The alternative is a semicolon file for Russian.
   Confirm or change. I also renamed the More row to "Backup and export", as in UX 2.3.
7. **Decided: reminders are not in the backup** (they are settings of this phone, and a new phone must ask for the
   notification permission again anyway); the skip switch is. The notification uses Android's own reminder icon,
   because the app has no icon of its own yet. Confirm or change.
8. **Decided: in search, only a typed weight unit makes an amount** ("oatmeal 60g", "5 oz"). "oatmeal 60" is
   searched as typed, because "молоко 3,2" or "сыр 45" name products; "2 eggs" and "milk 250 ml" too, because the
   app may not assume the weight of a piece or a millilitre. Confirm, or tell me to treat a bare number over 10 as
   grams, as the bot does.
9. **Decided: Open Food Facts products are refused as recipe ingredients**, and Add from label is offered
   instead, prefilled. Reason: a recipe ingredient is a `food` row with a food id, and an OFF product lives in
   `off_product`, so the recipe domain can't hold it. Confirm or change. The alternative is to copy the OFF product
   into a user food automatically when it is picked.
10. **Decided: the user's own label product is looked up before FDC Branded** on the phone. Confirm or change.
11. **Decided: a copy keeps the source snapshot, but a saved meal is logged with current values** (like a
    repeat). Reason: the prompt asks copies to keep snapshots like the bot's diary; the bot's saved meals
    recompute, and the shared `logSavedMeal` already did. Confirm or change.
12. **Decided: Move asks for a day and a meal in one dialog**, Copy too; "Same meals" is the default for several
    entries. Copy goes to today by default, or to tomorrow when the day shown is today. Confirm or change.
13. **Decided: count texts read "Copied: 2" / "Скопировано: 2"** instead of English plurals, because the
    app's string test reserves plurals for spoken units. Confirm or change (the test could allow count plurals).
14. **Decided: Add food got the Meals tab only**; its Recipes tab (UX 3.2) is left for later, since the user's
    recipes come first in search already.
15. **Decided: the week starts as the phone's region says, not as the app language says** (UX 3.7: "follows the
    locale; Android 14 lets users override it"). So a Russian app on an en-US phone starts on Sunday, and the Diary's
    week strip changed with it. Confirm or change.
16. **Decided: a 2,000 kcal goal is set on the emulator** (for the goal-line screenshot). Remove it in Goals if it
    gets in the way.
17. **Decided: the decoder test is not in the CI command** (it needs an emulator). Confirm, or I add
    `:androidApp:assembleDebugAndroidTest` to `app-ci.yml` so it at least compiles in CI.

---

## Part 5.6: Typed shortcuts and the source label

**Already present:** the domain parser (`DiaryInputParser`, stage 1) and the source label on the food sheet
(`DiaryTexts.source`: "USDA SR Legacy", "Этикетка (USDA Branded)", "Open Food Facts", own product, recipe).

**Built:** `TypedShortcut` and its wiring in Add food (search text, the amount line, the typed amount and unit
passed to the sheet, the quick add row and the prefilled `QuickAddSheet`). Details: README "Typed shortcuts in
search".

**Decided:** only a typed weight unit makes an amount. "oatmeal 60" (bare number) is searched as typed, because "молоко
3,2" or "сыр 45" name products; "2 eggs" and "milk 250 ml" are searched as typed, because a piece or a millilitre
has no weight the app may assume (no hard-coded numbers). Confirm or change. *(Shown in the open questions too.)*

**Fixed on the way:** the Diary's "Add food" button had no accessibility name (its label is in an animated
container that the accessibility tree did not show; uiautomator listed an unnamed button). The icon now carries the
name.

**Checked on the emulator:** RU "oatmeal 60g" → 60 g sheet with the source label; "+350 p20" → row → sheet → logged
(fat NULL) → Undo; EN at 200 % "chicken breast 5 oz" → 5 oz sheet, quick add row. The diary is unchanged.

---

## Part 5.5: Crash reports

**Already present:** nothing (no crash handler, no About row).

**Built:** `CrashReports` / `CrashReportText` (common), `AndroidCrashLog` (uncaught exception handler, one file),
`CrashOffer` (next start, once), `CrashReportScreen` and its route from About; `FileSaver` and `TextCopier` next to
`FileSharer`. Also: Privacy links the source code. Details: README "Crash reports".

**Checked on the emulator:** a real crash (`am crash`), the offer in RU, the report, Copy, Share, Save picker, no
second offer, the About row, Delete; EN at 200 %. The test report is deleted.

---

## Part 5.4: Reminders

**Already present:** nothing in the app (the bot has reminders, not ported). WorkManager is in the build for packs;
reminders use `AlarmManager.setWindow` instead, as UX 5.4 asks (inexact, re-registered after reboot).

**Built:** migration `4.sqm` (`meal_reminder`, `app_state.reminder_skip_logged`) with the `4.db` snapshot;
`ReminderService`; `ReminderAlarms` in `AppCore` (set again after every change); `AndroidReminderAlarms`,
`ReminderReceiver` (notification, boot, update, time and zone changes), `NotificationAccess`; the screen and its
More row. Details: README "Reminders".

**Checked on the emulator:** RU screen; permission asked on the first switch-on; the alarm (21:45, 10-minute
window) brought "Ужин?" at 21:47 and set the next one; set again after a reboot; the "notifications off" line in EN
at 200 %; switching off cancels the alarm. Not checked on a device: "skip if logged" when the alarm goes off (unit
tested) and Android 8–12. The test reminder is off again.

---

## Part 5.3: Export CSV

**Already present:** the Backup screen (its "Save a copy to a file" writes the JSON backup, not a spreadsheet).
Nothing exported a spreadsheet.

**Built:** `shared/export/DiaryCsvExport` (format, count, first day; queries `exportEntries`,
`countEntriesBetween`, `firstEntryDay` in `Diary.sq`, no schema change); `ExportRange`; the Export screen and its
row in Backup; `FileSharer` (expect/actual) with a `FileProvider` in `androidApp` for `cache/shared/`. Details:
README "Export CSV".

**Checked on the emulator:** RU count, presets, date picker, share sheet with the file, the file's content; EN at
200 %. Not checked: opening the file in a spreadsheet app (no Google account on the emulator); hand test 7.

---

## Part 5.2: Privacy

**Already present:** the offline-only mode with its switch in Food databases and its guarantee tests
(`OfflineOnlyModeTest`, `NoOtherHostsTest`), the backup state, Auto Backup of `files/autobackup/` only.

**Built:** `shared/net/RequestLog` (memory only, 100 requests) recorded by `FoodApi` for search, food details,
barcode, pack list and pack files; the Privacy screen and its More row. Details: README "Privacy screen".

**Checked on the emulator:** RU online with a search and two barcodes (one found on the phone, not listed);
offline-only text, row and More state, and no log entry for an offline search; Clear; EN at 200 %.

---

## Part 5.1: Settings

**Already present:** the profile's language, units and zone (with "follow the device" when no zone is stored), the
`app_state.theme` column and the theme code (`AppearanceSettings`, dynamic colour), but no screen, and the stored
theme was never passed to `NutriApp`.

**Built:** migration `3.sqm` (`dynamic_color`, `kcal_display`) with the `3.db` snapshot; `AppState` fields and setters;
backup fields (optional, no format bump: format-2 readers ignore unknown keys); `AppCore.appearance`; the Settings
screen; `currentAppLanguage()` and System default in `setAppLanguage`; the "left" headline on the day summary;
`SystemBarsAppearance`. Details: README "Settings".

**Found on the emulator and fixed:** the status bar icons stayed dark in the app's dark theme on a light phone.

**Not done:** lite mode (open question 3).

---

## Part 4: My products and My yields

**Already present (S2-03):** recipe detail with versions, Edit (a new version), Archive, weight-only recipes with
their own result state. Nothing to fix there.

**Built:** `MyProductsService` (`shared/barcode`, 4 tests) and `MyYieldsService` (`shared/food/rawcooked`, 3
tests); the My products and My yields tabs in place of "Coming in a later version"; the edit route reuses the
label form, which opens per serving with the values as typed (`LabelFormState(asTyped = true)`, 1 test);
`BarcodeText.printed` shows a stored code as printed on the pack (1 test). Details: README "My products and My
yields".

**Found on the emulator and fixed:** at 200 % the barcode wrapped in the middle of the code (no-break spaces now);
a duplicate `snackbar_updated` string (the existing one is reused).

**Not done:** the factors are not used by any logging screen yet (open question 1).

---

## Part 3: weekly report

**Already present:** `DiaryService.dayTotals(from, to)` (days without entries absent), the goals, the formatters'
first day of the week (from the app language until now). The Report tab was a placeholder.

**Built:** `WeeklyReportService` in `shared/report` (4 tests), the Week screen, the day request from Report to
the Diary (`AppCore.openDay`), `regionalFirstDayOfWeek()`. Details: README "Weekly report".

**Found on the emulator and fixed:** the week started on Monday on an en-US phone because `Resources.getSystem()`
already had the per-app language (now `LocaleManager.systemLocales`); the weekday names under the bars broke at
200 % (capped at 1.3×).

**Not done:** a changed "First day of week" preference is picked up when the app restarts, not live.

---

## Part 2: copy and saved meals

**Already present** (stage 1 and 2, not rebuilt): `DiaryService.repeat`, `copyToToday`, `saveMeal`,
`logSavedMeal` (today only), `savedMeals`, `deleteSavedMeal` (no undo); the saved-meal tables (`saved_meal`,
`saved_meal_item`) and their backup; the Undo snackbar; the entry sheet's Repeat and "Undo log"; the calendar
behind the date title (now also "Go to date" in the day menu).

**Gaps filled:**
- *Domain* (`shared`, no schema change): `copy(from, meal, to, toMeal)` to any date; `copyEntries`, `move`,
  `delete` for chosen entries and `revert(list)` (revert now also puts back the day); `saveAsMeal(ids, name)`;
  `logSavedMeal(…, date)`; `savedMealTotals`; `renameSavedMeal`; `deleteSavedMeal` returns what it was and
  `restoreSavedMeal` brings it back with the same id. Tests: `CopyAndSavedMealsTest` (4).
- *UI:* meal menu, day menu, multi-select with "Select" as a TalkBack action, a Meals tab in Add food, and the
  Saved meals tab of Recipes. Details and the manual check: README "Copy and saved meals".
- *Defects found on the emulator and fixed:* the name field kept its suggestion while typing; the meal menus stayed
  during multi-select.

---

## Part 1: S2-04 without the phone

- **Merge of `origin/mobile-app`:** nothing to merge. `origin/mobile-app` is still `cb895bb` (the #21 merge, which
  includes #19), the exact commit the scanner branch started from.
- **Decoder test:** `androidApp/src/androidTest/.../DecoderRobustnessTest` generates the symbols itself
  (`RetailBarcodeEncoder`) and feeds them to `RetailBarcodeDecoder`, the class the camera uses for every frame.
  Run on the Pixel 7 API 35 emulator (x86_64 build of zxing-cpp 3.2.2).
  - First run, with CameraX's default 640×480 analysis frames: UPC-A and EAN-13 at 20 % of the frame width were
    **not read**, and a "phone-like" mix (40 % wide, tilted 8°, slight blur, faint, sensor noise) was **not read**
    by any reader option. An experiment showed that the binarizer option makes no difference for 1D codes, and
    that 1280×720 frames with `tryDownscale` read the faint, blurred mixes that 640×480 never reads.
  - **Decided: the scanner asks CameraX for 1280×720 analysis frames (16:9) and turns on `tryDownscale`**,
    because that reads everything a phone meets every day down to 15 % of the frame width. CPU cost: zxing-cpp
    takes a few ms a frame, and only the newest frame is analysed. Confirm on the phone that scanning feels instant.
    On the emulator, CameraX chose 1280×720 for the analysis and bound without error. The emulator's camera
    shows no picture, so no live scan was possible there.
- **Decoder results** (1280×720 frame for the "small" and "phone-like" rows; the other rows are the picture
  itself, 4 px a bar):

| variant | UPC-A | EAN-13 | EAN-8 | UPC-E |
|---|---|---|---|---|
| clean | read | read | read | read |
| turned 90° | read | read | read | read |
| upside down | read | read | read | read |
| tilted 10° | read | read | read | read |
| tilted 20° | read | read | read | read |
| tilted 30° | **not read** | **not read** | read | read |
| tilted 45° | **not read** | **not read** | **not read** | **not read** |
| blur 1 px | read | read | read | read |
| blur 2 px (half a bar) | **not read** | **not read** | **not read** | **not read** |
| blur 3 px | **not read** | **not read** | **not read** | **not read** |
| blur 4 px (a whole bar) | **not read** | **not read** | **not read** | **not read** |
| low contrast 150 on 210 | read | read | read | read |
| low contrast 180 on 215 | read | read | read | read |
| low contrast 195 on 215 | **not read** | **not read** | **not read** | **not read** |
| dark 40 on 90 | read | read | read | read |
| glare 60 % in the middle | read | read | read | read |
| glare 90 % in the middle | read | read | read | read |
| perspective 15 % | read | read | read | read |
| perspective 35 % | read | read | **not read** | **not read** |
| curved, 90° of a can | read | read | read | read |
| curved, 150° of a can | read | read | **not read** | **not read** |
| small: half the frame width | read | read | read | read |
| small: 30 % of the frame width | read | read | read | read |
| small: 20 % of the frame width | read | read | read | read |
| small: 15 % of the frame width | read | read | read | read |
| small: 10 % of the frame width | **not read** | **not read** | read | read |
| sensor noise σ 20 | read | read | read | read |
| phone-like: 40 % wide, tilted 8°, blur 1, 160 on 220, noise σ 8 | read | read | read | read |
| phone-like: 25 % wide, tilted 8°, blur 1, 160 on 220, noise σ 8 | **not read** | **not read** | **not read** | read |
| phone-like: 40 % wide, blur 2, 160 on 220, noise σ 8 | read | **not read** | read | read |
  **Not read, and why it is acceptable:**
  - **Tilts of 30–45°** for the long symbols: the user straightens the phone. 90° and 180° are read.
  - **Box blur of 2 px or more on a 4 px bar:** wider than half a bar. Autofocus prevents this, unless the
    phone is closer than its minimum focus distance.
  - **Bars barely darker than the paper** (195 on 215).
  - **35 % perspective and 150° of a can** for the short symbols.
  - **UPC-A and EAN-13 at 10 % of the frame width.**
  - **A 25 % wide faint, blurred, noisy, tilted symbol.**
  
  Watch for these on the phone: a barcode on a curved can or bottle, and a small barcode seen from far away.

## Real-phone test script (for the morning)

The local server (port 8080, real FDC Branded release, live Open Food Facts lookup), its Postgres container
`nutri-s204-pg` and the emulator are left running. You plug in the phone; I run everything else.

**Setup (I run these):**
```sh
ADB=/c/Users/ivanb/AppData/Local/Android/Sdk/platform-tools/adb.exe
$ADB devices -l                                   # the phone's serial, e.g. R5CT...
cd nutri-track-app
JAVA_HOME="/c/Program Files/Java/jdk-17" ./gradlew :androidApp:assembleDebug -PAPP_API_BASE_URL=http://127.0.0.1:8080
$ADB -s <serial> install -r androidApp/build/outputs/apk/debug/androidApp-debug.apk
$ADB -s <serial> reverse tcp:8080 tcp:8080          # the phone's 127.0.0.1:8080 → this computer's server
curl -s localhost:8080/actuator/health              # {"status":"UP"}
$ADB -s <serial> exec-out screencap -p > docs/screenshots/stage2/NN-phone-....png   # each screenshot
```
**Products to have at hand:**
- **A big brand.** Any General Mills, Kraft or Coca-Cola item is almost surely in FDC Branded.
- **A store brand.** Great Value, Kirkland or a regional chain; with luck it is only in Open Food Facts.
- **An unknown barcode.** A store-printed price label, a non-US product, or a code you generate.

**Steps** (you hold the phone; I tap over adb and read the server's access log):
1. Diary → scan icon → the explanation → "Turn on the camera" → the system dialog → **While using the app**.
2. Point at the **big-brand** barcode. Expected: the amount sheet within a second, with the source line "Label (USDA
   Branded)", 1 serving, "1 serving = … · … g". Tap **Log**. Expected: "Logged: …" with Undo, and the scanner stays
   open. That is the two-tap log.
3. Keep pointing at the same product. Expected: nothing new happens (no second sheet).
4. Point at the **store-brand** barcode. Expected: either FDC Branded, or "Open Food Facts" as the source (the server
   asked OFF live). If it is "not found", it counts as the unknown product.
5. Point at the **unknown** barcode. Expected: "We couldn't find 0 …". **Add from label**: fill it in from the
   package, then **Save and log**, then Log.
6. **Scan again** and point at the unknown barcode again. Expected: your product, and **no new line** in the server
   access log.
7. **Torch**: tap the flashlight icon (it lights), and scan in a dim corner. Then turn it off.
8. **Denied permission**: I run `$ADB -s <serial> shell pm revoke com.nutritrack.app android.permission.CAMERA`, then
   reopen the scanner. Expected: the explanation again; Turn on the camera → **Don't allow** twice. Expected:
   "Camera is off for this app" → **Type the barcode** → type the big-brand digits → the same product. **Open
   settings** opens the app's system settings; allowing the camera there and coming back starts scanning.
9. **Airplane mode**: turn it on, then I remove the tunnel with `$ADB -s <serial> reverse --remove tcp:8080`. The
   USB tunnel would otherwise still reach the server. Scan a product not scanned before. Expected: "Couldn't reach
   the server" with Add from label. Then I run `$ADB -s <serial> reverse tcp:8080 tcp:8080` and you turn airplane mode
   off.
10. **Offline-only**: More → Food databases → Only offline → "Turn on without them". Scan a new product. Expected:
    "The app is offline only…", **no notice** and no server log line. The products from steps 2 and 6 are still found.
    I run `$ADB -s <serial> shell dumpsys netstats detail | grep -A3 <app uid>` before and after; it must stay
    unchanged. Switch back to Online search.
11. **Recipe**: Recipes → New recipe → Add ingredient → scan icon → the big-brand product → Add.
12. **Curved and far away**: a can or bottle barcode, and a small barcode from 40 cm. Note what is read.
13. Screenshots of steps 2, 5, 7, 8 and 9 go into `docs/screenshots/stage2/` (67 onwards). I add a "Real phone"
    paragraph to the README and update PR #22.
