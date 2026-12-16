# S3-02 notes: overnight run on the Pixel 10 (checks of #39 and #32, fixes, rest of P1)

## Morning summary

_Updated after each phase. Latest update: phase 1 in progress (#39 sections 0–2 done in RU; fixes for the first
failures are in PR "sheets" below, checked on the phone)._

### PRs

| What | PR | Branch | Base | CI |
|---|---|---|---|---|
| Server: no gram portion for an ml serving | [#34](https://github.com/balmasov/nutri-track-bot/pull/34) | `fix/fdc-ml-serving-portion` | `master` | green; **not merged** (see "Phase 0") |
| Sheets scroll, Back hides the keyboard first, Add food tabs scroll | (this branch) | `fix/app-sheets-scroll-and-back` | `mobile-app` | local green (605 tests, 0 skipped) |

### What you must do by hand

1. **Merge #34** (it needs a review, or your administrator override). See "Phase 0".

### Open questions (most important first)

1. **#34 is not merged** (see Phase 0). Decided: left for you. Confirm or change.
2. **My yields → Delete forgets both your measured cooks and your typed factor** of a food (check 7 of #39 asks to
   delete only the measured one and see the typed one used). The order itself is right (measured → typed →
   reference, screenshot 114). Decided: keep one Delete per food, because the row is one food and "forget my
   factors" is how S2 named it. Confirm or change (the alternative: Delete offers "the measured cooks" / "my factor").
3. **USDA's current Foundation zip (2026-10-29) has no `food.csv`** (15 files, 1.1 MB; the importer fails with
   "food.csv not found"). The local server got SR Legacy and FNDDS only. The weekly data refresh of a real server
   would fail on it the same way. Not fixed tonight (server side). Please look at the download page.
4. The server logs the barcode of every Open Food Facts live lookup (`OffLiveClient`: "Open Food Facts live lookup
   of 2952601815904"), also for requests from the app. The app API's own access log never logs barcodes. Decided:
   not changed tonight (server, outside the app). Confirm whether the bot's log may keep them.

## Checks

Legend: **pass** (screenshot numbers in `docs/screenshots/stage3/`), **fail** (what happened; fixed in the PR named),
**morning** (needs you), **n/a** (cannot happen with the data on this phone). RU = app in Russian, font 100 %;
EN 200 % = app in English, system font size 200 %.

### #39 (S3-01)

| # | Check | RU | EN 200 % | Notes |
|---|---|---|---|---|
| 0.1 | Update keeps all data | pass 100–102 | – | 4 entries, 640 kcal, the same after the update; schema 5 → 8 |
| 0.2 | Maple "60" → "60 ml", second "1 serving (60 ml)" | pass 102 | | |
| 0.3 | Old OFF entries keep "g" | pass 102 | | no OFF drink on the phone; the flour entry still says 30 g, 110 kcal |
| 1 | Dry rice | pass 103–105 | fail → pass 124, 129 | EN 200 %: Log was off the screen (fixed: sheets) |
| 2 | Cooked rice | pass 106 | | 246 kcal from 65.8 g raw at ×3.04 |
| 3 | Switching keeps the number | pass | | |
| 4 | Change → My yields, both weights | pass 107–109 | 126 | ×7 refused; 100/250 saved; back on the sheet with "×2,5 · ваш замер" |
| 5 | Type a factor | pass 110 | | 0.1 and 6 refused, 2.5 saved |
| 6 | No factor | pass 111–113 | | squid (raw → fried has no factor) |
| 7 | Factor order | pass 114 | | see open question 2 |
| 8 | oz mode | pass 115 | | "3 унц. сухого", 318 kcal |
| 9 | Recent and repeat | pass 116, 117 | | |
| 10 | Edit raw ↔ cooked, Undo | pass 118 | | there are no +/− buttons on the entry sheet; a changed amount scales with the same factor |
| 11 | Saved meal with a cooked entry | pass 119, 120 | | same kcal; logged as the dry food, "65,8 г" (open question 15 of S3-01) |
| – | Recent row of that saved-meal entry | **fail** 123 | | opened on "65.8 g cooked" (81 kcal instead of 246); fixed in PR "recent state" |
| 12 | TalkBack labels | pass (tree) | | chips are checkable with their state; Change has "Change the cooking factor of …"; heard by ear: morning |
| 13 | **First scan of a server ml product opens on 1 serving** | **pass** 130 | | Adirondack Pure Maple Syrup (FDC Branded, 60 ml, not on the phone before), typed with "123": 1 serving, ml · serving (no package size on its label), "1 порция = 4 Tbsp · 60 мл", logged "1 порция (60 мл)" |
| 14 | Scan again; Recent; "+" | pass 131–133 | | no new server request on the second scan; Butternut (the phone's first maple) too: 1 serving, ml · serving · package |
| 15 | ml amounts | pass 134–137 | | 30 ml = 105 kcal; entry sheet edits in ml; oz mode still says ml |
| 16 | Opening rule | pass 138, 139 | | 2 servings logged → next scan 1 serving; never-logged food → 3,53 oz; "oatmeal 60g" → 60 g |
| 17 | Recipe with maple syrup | pass 140–143 | | Add off until "Ввести вес одной порции" 80 g; 80 g = 210 kcal; the food sheet then offers g/oz |
| 18 | Old drafts with an ml product | n/a | | no recipes on the phone from before the update |
| 19 | Label form "1 tbsp (15 g / 14 ml)" | pass 146, 147 | | serving weight kept; ml, g, oz, serving offered |

### #32 (stage 2 and 3)

| Check | Result | Notes |
|---|---|---|
| Unknown barcode → not found → Add from label → Save and log → Log | pass 145–147 | an in-store number (29…); a first random one timed out at Open Food Facts (server 404 after 5 s, the app said "couldn't reach the server") |
| Same unknown barcode again → your product, no new server line | pass 148 | 5 `barcodes/{gtin}` lines before and after |

### Found on the phone, not in the issues

| What | Status |
|---|---|
| Back (key or gesture) with the keyboard up closed the amount sheet and lost the typed amount | fixed (sheets), checked on the phone |
| At 200 % font the amount sheet could not scroll to Log; with the keyboard up Log was under it | fixed (sheets), checked on the phone 129 |
| At 200 % font the Add food tab "Frequent" broke into "Frequen / t" (121) | fixed (sheets), checked 128 |
| A recipe ingredient line shows an FDC Branded name without its brand (142) | open |

## Phase 0: server and install

- **#34 is not merged.** GitHub blocks the merge (`REVIEW_REQUIRED`), and the only way through tonight was
  `gh pr merge --admin`. Your global instructions say "Never merge with `--admin`", and the S3-02 prompt says to use
  it if protection blocks the merge; I followed the stricter rule. Decided: leave #34 open for you to merge (one click
  with "Merge without waiting for requirements"), because an admin merge can't be undone cleanly and is easy for you
  to do. Confirm or change.
- `master` → `mobile-app`: skipped. #34 changes only the server (`nutri-track-bot/`, `docs/data/`), nothing the app
  builds or tests against, and it is not merged anyway.
- **Local server:** built from `fix/fdc-ml-serving-portion` (d13a68a = `master` + #34), not from `master`, because
  check 13 of #39 and section 6 need #34's data change. Jar copy and run script: `C:\Users\ivanb\nutri-local-server\`
  (`run.sh`, log in `server.log`), port 8080, Postgres `nutri-s204-pg` (127.0.0.1:55440). Flyway applied V10 to that
  database on start.
- **The local database had only FDC Branded foods** (no raw rice, no raw/cooked pairs). I imported SR Legacy and FNDDS
  from USDA (`--import-fdc` with the two zips, ~15 s): 911 raw/cooked pairs, 1,742 Russian aliases. Foundation
  failed (open question 3).
- **Backup before anything else** (outside the repo, `C:\Users\ivanb\nutri-phone-backup\`):
  `nutritrack-backup-before-s3-02-update.json` (More → Backup and export → Save a copy to a file, pulled with
  `adb pull`), a raw copy of the app database (`db-before-nutri_track.db`, schema 5) and `original-settings.txt` (the
  phone's settings before the run). The phone's data: 4 diary entries on 2026-12-15 (640 kcal), 2 FDC foods, 1 Open
  Food Facts product; no recipes, saved meals, reminders, yields or My products.
- App built from `mobile-app` (8b014c7) with `-PAPP_API_BASE_URL=http://127.0.0.1:8080`, `adb reverse tcp:8080
  tcp:8080`, installed with `adb install -r` (no uninstall). The database went from schema 5 to 8 (migrations 5–7).

## Test data added to the phone tonight

All on 2026-12-15 (dinner and snack), so you can tell them apart from your own: rice (dry/cooked), squid, Adirondack
and Butternut maple syrup, "S3-02 test honey" (a label product with the in-store barcode 2983016613182), the saved
meal "S3-02 test rice", the recipe draft "S3-02 test pancakes", a measured factor for squid (My yields). Butternut
maple syrup now has a serving weight of 80 g. Decided: leave them, so you can look at them; delete them when you like
(Diary → select → Delete; Recipes → My products / My yields → Delete).
